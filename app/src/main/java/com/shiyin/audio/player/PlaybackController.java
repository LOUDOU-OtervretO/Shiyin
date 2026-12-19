package com.shiyin.audio.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import com.shiyin.audio.data.AudioStream;
import com.shiyin.audio.data.ResolvedMedia;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.util.L10n;
import com.shiyin.audio.util.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Application-scoped playback controller built on Media3 ExoPlayer.
 * Resolves Bilibili DASH audio URLs on demand and streams them with the required Referer header.
 */
public final class PlaybackController {
    public enum State {IDLE, RESOLVING, PLAYING, PAUSED, BUFFERING, ENDED, ERROR}

    public interface Listener {
        void onPlaybackChanged();

        default void onPlaybackError(String message) {
        }
    }

    private static PlaybackController instance;
    private static Context appContext;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<Track> queue = new ArrayList<>();
    private final Map<String, ResolvedMedia> resolvedCache = new ConcurrentHashMap<>();
    private final Set<String> resolving = ConcurrentHashMap.newKeySet();
    private final HeaderDataSourceFactory headerFactory = new HeaderDataSourceFactory();
    private final DefaultMediaSourceFactory remoteSourceFactory;
    private final DefaultMediaSourceFactory localSourceFactory;
    private final ExoPlayer player;

    private int index = -1;
    private State state = State.IDLE;
    private String errorMessage = "";
    private ResolvedMedia currentResolved;
    private boolean usingHiRes = false;
    private boolean retryBackupUsed = false;
    private long generation = 0L;
    private int prefetchedIndex = -1;
    private final Runnable prefetchNextRunnable = this::prefetchNext;

    private PlaybackController(Context context) {
        remoteSourceFactory = new DefaultMediaSourceFactory(context)
                .setDataSourceFactory(headerFactory);
        // Local downloaded files are content:// (MediaStore) or file:// URIs and must not go through
        // the HTTP data source, which only understands http/https URLs.
        localSourceFactory = new DefaultMediaSourceFactory(context);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        // Start playback quickly: short initial buffer, generous read-ahead for long videos.
        androidx.media3.exoplayer.DefaultLoadControl loadControl =
                new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15_000, 60_000, 700, 1_500)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build();
        player = new ExoPlayer.Builder(context)
                .setMediaSourceFactory(remoteSourceFactory)
                .setLoadControl(loadControl)
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (state == State.RESOLVING) return;
                if (current() == null) return;
                switch (playbackState) {
                    case Player.STATE_ENDED:
                        if (isSingleLoop()) {
                            // 1.0.4: 单曲循环 - replay the current track from the start.
                            player.seekTo(0L);
                            player.play();
                            state = State.PLAYING;
                            notifyChanged();
                        } else if (index + 1 < queue.size()) {
                            loadIndex(index + 1, true);
                        } else {
                            state = State.ENDED;
                            notifyChanged();
                        }
                        break;
                    case Player.STATE_BUFFERING:
                        state = player.getPlayWhenReady() ? State.BUFFERING : State.PAUSED;
                        notifyChanged();
                        break;
                    case Player.STATE_READY:
                        state = player.getPlayWhenReady() ? State.PLAYING : State.PAUSED;
                        notifyChanged();
                        break;
                    case Player.STATE_IDLE:
                        if (state != State.ERROR) {
                            state = State.IDLE;
                            notifyChanged();
                        }
                        break;
                }
            }

            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                if (state == State.RESOLVING || state == State.ERROR) return;
                if (player.getPlaybackState() == Player.STATE_READY) {
                    state = playWhenReady ? State.PLAYING : State.PAUSED;
                } else if (player.getPlaybackState() == Player.STATE_BUFFERING) {
                    state = playWhenReady ? State.BUFFERING : State.PAUSED;
                }
                notifyChanged();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (state == State.RESOLVING || state == State.ERROR) return;
                if (player.getPlaybackState() == Player.STATE_READY) {
                    state = isPlaying ? State.PLAYING : State.PAUSED;
                    notifyChanged();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                handlePlayerError(error);
            }
        });
    }

    public static synchronized void init(Context context) {
        appContext = context.getApplicationContext();
        if (instance == null) {
            instance = new PlaybackController(appContext);
        }
    }

    private static boolean isSingleLoop() {
        return appContext != null && Settings.playMode(appContext) == Settings.PLAY_SINGLE;
    }

    /** Re-broadcasts state after the play mode changed so open player UIs refresh. */
    public void notifyModeChanged() {
        notifyChanged();
    }

    /** Pauses playback when the app leaves the foreground and background play is switched off. */
    public void pauseIfPlaying() {
        if (!isPlaying() || current() == null) return;
        try {
            player.pause();
        } catch (Exception ignored) {
        }
        state = State.PAUSED;
        notifyChanged();
    }

    public static PlaybackController get() {
        if (instance == null) throw new IllegalStateException("PlaybackController not initialized");
        return instance;
    }

    public void addListener(Listener l) {
        if (l != null) listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(() -> {
            for (Listener l : listeners) l.onPlaybackChanged();
        });
    }

    private void notifyError(String message) {
        main.post(() -> {
            for (Listener l : listeners) l.onPlaybackError(message);
        });
    }

    @Nullable
    public Track current() {
        if (index < 0 || index >= queue.size()) return null;
        return queue.get(index);
    }

    public State getState() {
        return state;
    }

    public boolean isPlaying() {
        return state == State.PLAYING || state == State.BUFFERING;
    }

    public boolean canNext() {
        return index >= 0 && index + 1 < queue.size();
    }

    public boolean canPrevious() {
        return index > 0 || getPosition() > 3000L;
    }

    public long getPosition() {
        try {
            return Math.max(0L, player.getCurrentPosition());
        } catch (Exception e) {
            return 0L;
        }
    }

    public long getDuration() {
        try {
            long d = player.getDuration();
            if (d > 0 && d < 24L * 3600L * 1000L) return d;
        } catch (Exception ignored) {
        }
        Track t = current();
        return t == null ? 0L : t.durationSeconds * 1000L;
    }

    public String getErrorMessage() {
        return errorMessage == null ? "" : errorMessage;
    }

    public String getCurrentAudioLabel() {
        Track t = current();
        if (t == null) return "";
        if (t.isLocal()) {
            String fmt = t.localFormat == null || t.localFormat.isEmpty() ? "音频" : t.localFormat;
            return L10n.fmt("本地音频 · %s", fmt);
        }
        if (state == State.RESOLVING) return L10n.t("正在解析 B 站音源…");
        if (currentResolved == null) return L10n.t("B站音源");
        AudioStream s = usingHiRes ? currentResolved.hiRes : currentResolved.audio;
        if (s == null) return L10n.t("B站音源");
        if (!s.direct) return L10n.t("视频流回退 · AAC 音频");
        String codec = s.codecShort();
        return codec.isEmpty() ? L10n.t(s.qualityText()) : L10n.fmt("%s · %s", L10n.t(s.qualityText()), codec);
    }

    public String getCurrentSourceLabel() {
        Track t = current();
        if (t == null) return "";
        if (t.isLocal()) return L10n.t("本地文件");
        if (currentResolved == null) return state == State.RESOLVING ? L10n.t("解析中") : L10n.t("B站音源");
        AudioStream s = usingHiRes ? currentResolved.hiRes : currentResolved.audio;
        if (s == null) return L10n.t("B站音源");
        return s.direct ? L10n.t("音频直取") : L10n.t("视频流提取");
    }

    public void playQueue(List<Track> tracks, int startIndex) {
        if (tracks == null || tracks.isEmpty()) return;
        queue.clear();
        queue.addAll(tracks);
        index = Math.max(0, Math.min(startIndex, queue.size() - 1));
        loadIndex(index, true);
    }

    private AudioStream currentStream() {
        if (currentResolved == null) return null;
        return usingHiRes && currentResolved.hiRes != null ? currentResolved.hiRes : currentResolved.audio;
    }

    private void loadIndex(int newIndex, boolean play) {
        if (newIndex < 0 || newIndex >= queue.size()) return;
        index = newIndex;
        generation++;
        final long gen = generation;
        final Track track = queue.get(index);
        errorMessage = "";
        currentResolved = null;
        usingHiRes = false;
        retryBackupUsed = false;

        if (track.isLocal()) {
            headerFactory.setHeaders(Collections.emptyMap());
            state = play ? State.BUFFERING : State.PAUSED;
            notifyChanged();
            setSource(track.localUri, true);
            player.prepare();
            player.setPlayWhenReady(play);
            return;
        }

        ResolvedMedia cached = resolvedCache.get(track.cacheKey());
        if (cached != null && cached.audio != null && cached.audio.url != null) {
            insertSiblings(track, cached);
            startRemoteStream(cached, track, play, gen);
            return;
        }

        state = State.RESOLVING;
        notifyChanged();
        BiliApi.get().resolveAsync(track, new BiliApi.Callback<ResolvedMedia>() {
            @Override
            public void onSuccess(ResolvedMedia data) {
                if (gen != generation) return;
                resolvedCache.put(track.cacheKey(), data);
                insertSiblings(track, data);
                startRemoteStream(data, track, play, gen);
            }

            @Override
            public void onError(String message) {
                if (gen != generation) return;
                state = State.ERROR;
                errorMessage = message;
                notifyChanged();
                notifyError(message);
            }
        });
    }

    /**
     * Multi-part videos ("多P") and collections ("合集") arrive as one search hit. Once the
     * detail is known, the other pages / episodes are queued right after the current track so
     * the user can keep listening without going back to the list. Each video is expanded once.
     */
    private void insertSiblings(Track track, ResolvedMedia media) {
        if (media == null || media.siblings == null || media.siblings.isEmpty()) return;
        if (track.expanded) return;
        int at = queue.indexOf(track);
        if (at < 0) return;
        track.expanded = true;
        queue.addAll(at + 1, media.siblings);
    }

    private void startRemoteStream(ResolvedMedia media, Track track, boolean play, long gen) {
        if (gen != generation) return;
        AudioStream stream = media.hiRes != null && media.hiRes.url != null && !media.hiRes.url.isEmpty()
                ? media.hiRes : media.audio;
        if (stream == null || stream.url == null || stream.url.isEmpty()) {
            state = State.ERROR;
            errorMessage = L10n.t("没有获取到可播放的音频地址");
            notifyChanged();
            notifyError(errorMessage);
            return;
        }
        currentResolved = media;
        usingHiRes = stream == media.hiRes;
        retryBackupUsed = false;
        headerFactory.setHeaders(BiliApi.mediaHeaders(track.bvid));
        state = State.BUFFERING;
        notifyChanged();
        setSource(stream.url, false);
        player.prepare();
        player.setPlayWhenReady(play);
        schedulePrefetch();
    }

    /** Resolves the next remote track ahead of time so switching to it is near-instant. */
    private void schedulePrefetch() {
        main.removeCallbacks(prefetchNextRunnable);
        main.postDelayed(prefetchNextRunnable, 1500L);
    }

    private void prefetchNext() {
        int next = index + 1;
        if (next < 0 || next >= queue.size()) return;
        final Track track = queue.get(next);
        if (track == null || track.isLocal()) return;
        if (prefetchedIndex == next) return;
        String key = track.cacheKey();
        if (resolvedCache.containsKey(key)) {
            prefetchedIndex = next;
            return;
        }
        if (!resolving.add(key)) return;
        BiliApi.get().resolveAsync(track, new BiliApi.Callback<ResolvedMedia>() {
            @Override
            public void onSuccess(ResolvedMedia data) {
                resolvedCache.put(key, data);
                prefetchedIndex = next;
                resolving.remove(key);
            }

            @Override
            public void onError(String message) {
                resolving.remove(key);
            }
        });
    }

    private void setSource(String uri, boolean local) {
        MediaSource source = (local ? localSourceFactory : remoteSourceFactory)
                .createMediaSource(MediaItem.fromUri(uri));
        player.setMediaSource(source);
    }

    private void handlePlayerError(PlaybackException error) {
        if (state == State.RESOLVING) return;
        Track track = current();
        String msg;
        if (track == null) {
            state = State.ERROR;
            msg = L10n.t("播放失败，请重试");
        } else if (track.isLocal()) {
            state = State.ERROR;
            msg = L10n.t("本地文件无法播放，可能已被移动或删除");
        } else {
            AudioStream s = currentStream();
            if (!retryBackupUsed && s != null && s.backupUrl != null && !s.backupUrl.isEmpty()) {
                retryBackupUsed = true;
                headerFactory.setHeaders(BiliApi.mediaHeaders(track.bvid));
                state = State.BUFFERING;
                notifyChanged();
                setSource(s.backupUrl, false);
                player.prepare();
                player.setPlayWhenReady(true);
                return;
            }
            state = State.ERROR;
            msg = L10n.t("播放失败，音频地址可能已失效，点击播放可重新解析");
            resolvedCache.remove(track.cacheKey());
        }
        errorMessage = msg;
        notifyChanged();
        notifyError(msg);
    }

    public void toggle() {
        Track track = current();
        if (track == null) return;
        switch (state) {
            case PLAYING:
            case BUFFERING:
                player.pause();
                state = State.PAUSED;
                notifyChanged();
                break;
            case PAUSED:
                player.play();
                state = player.getPlaybackState() == Player.STATE_READY ? State.PLAYING : State.BUFFERING;
                notifyChanged();
                break;
            case ENDED:
                player.seekTo(0L);
                player.play();
                state = State.PLAYING;
                notifyChanged();
                break;
            case ERROR:
            case IDLE:
                loadIndex(index, true);
                break;
            case RESOLVING:
            default:
                break;
        }
    }

    public void next() {
        if (index + 1 < queue.size()) {
            loadIndex(index + 1, true);
        }
    }

    public void previous() {
        if (getPosition() > 3000L) {
            player.seekTo(0L);
            notifyChanged();
        } else if (index > 0) {
            loadIndex(index - 1, true);
        } else {
            player.seekTo(0L);
            notifyChanged();
        }
    }

    public void seekTo(long ms) {
        Track track = current();
        if (track == null) return;
        long duration = getDuration();
        if (duration <= 0L) return;
        long target = Math.max(0L, Math.min(ms, Math.max(0L, duration - 300L)));
        player.seekTo(target);
        notifyChanged();
    }

    private static final class HeaderDataSourceFactory implements DataSource.Factory {
        private volatile Map<String, String> headers = new HashMap<>();

        void setHeaders(Map<String, String> h) {
            headers = new HashMap<>(h);
        }

        @Override
        public DataSource createDataSource() {
            return new DefaultHttpDataSource.Factory()
                    .setUserAgent(BiliApi.UA)
                    .setDefaultRequestProperties(headers)
                    .setConnectTimeoutMs(15000)
                    .setReadTimeoutMs(30000)
                    .setAllowCrossProtocolRedirects(true)
                    .createDataSource();
        }
    }
}