package com.shiyin.audio.download;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.provider.MediaStore;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.shiyin.audio.MainActivity;
import com.shiyin.audio.R;
import com.shiyin.audio.data.AudioStream;
import com.shiyin.audio.data.DownloadItem;
import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.data.MusicFormat;
import com.shiyin.audio.data.ResolvedMedia;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.util.Formats;
import com.shiyin.audio.util.L10n;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Foreground download service.
 *
 * Strategy:
 *  1) Prefer Bilibili DASH audio-only streams (direct extraction, M4A saves instantly).
 *  2) If an audio-only stream is unavailable, download the combined video stream instead.
 *  3) MP3 / FLAC are converted on-device by the bundled open-source FFmpegKit plugin
 *     (libmp3lame / FLAC encoder) - no external converter app is needed.
 *  4) Finished audio is exported to the system Music/Shiyin library via MediaStore.
 */
public class DownloadService extends Service {
    private static final String TAG = "DownloadService";
    public static final String ACTION_ENQUEUE = "com.shiyin.audio.action.ENQUEUE";
    public static final String ACTION_CANCEL = "com.shiyin.audio.action.CANCEL";
    public static final String EXTRA_ITEM = "extra_item";
    public static final String EXTRA_TASK_ID = "extra_task_id";

    private static final String CHANNEL_ID = "shiyin_downloads";
    private static final int NOTIF_ID = 4101;
    private static final String MUSIC_DIR = "AbuMusic";

    private static final OkHttpClient DOWNLOAD_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build();

    private final Object lock = new Object();
    private final LinkedHashMap<String, DownloadItem> pending = new LinkedHashMap<>();
    private final Set<String> cancelled = Collections.synchronizedSet(new HashSet<>());

    private ExecutorService executor;
    private NotificationManager notificationManager;

    private volatile boolean foregroundStarted = false;
    private volatile boolean processing = false;
    private volatile String processingId = "";
    private volatile Call currentCall;
    private volatile FFmpegSession currentSession;
    private long lastNotifyTime = 0L;
    private int lastNotifyProgress = -1;
    private String lastNotifyText = "";

    public static void enqueue(Context context, DownloadItem item) {
        Intent intent = new Intent(context, DownloadService.class)
                .setAction(ACTION_ENQUEUE)
                .putExtra(EXTRA_ITEM, item.toJson().toString());
        ContextCompat.startForegroundService(context, intent);
    }

    public static void cancel(Context context, String taskId) {
        if (taskId == null) return;
        Intent intent = new Intent(context, DownloadService.class)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_TASK_ID, taskId);
        try {
            context.startService(intent);
        } catch (Exception e) {
            Log.w(TAG, "cancel failed: " + e.getMessage());
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        executor = Executors.newSingleThreadExecutor();
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createChannel();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            cancelTask(intent.getStringExtra(EXTRA_TASK_ID));
            return START_NOT_STICKY;
        }
        if (ACTION_ENQUEUE.equals(action)) {
            String raw = intent.getStringExtra(EXTRA_ITEM);
            DownloadItem item = null;
            try {
                item = DownloadItem.fromJson(new JSONObject(raw == null ? "{}" : raw));
            } catch (Exception e) {
                Log.w(TAG, "bad enqueue payload", e);
            }
            if (item != null && !item.id.isEmpty()) {
                synchronized (lock) {
                    if (!pending.containsKey(item.id) && !item.id.equals(processingId)) {
                        pending.put(item.id, item);
                    }
                }
                DownloadStore.get().putActive(item);
                ensureForeground();
                updateNotification(true);
                maybeProcessNext();
            }
        }
        return START_NOT_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.download_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.download_channel_desc));
            channel.setShowBadge(false);
            channel.enableLights(false);
            channel.enableVibration(false);
            notificationManager.createNotificationChannel(channel);
        }
    }

    private void ensureForeground() {
        if (foregroundStarted) return;
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, n);
        }
        foregroundStarted = true;
    }

    private void cancelTask(String taskId) {
        if (taskId == null) return;
        boolean isCurrent;
        synchronized (lock) {
            pending.remove(taskId);
            isCurrent = taskId.equals(processingId);
            if (isCurrent) {
                cancelled.add(taskId);
                Call call = currentCall;
                if (call != null) call.cancel();
                FFmpegSession session = currentSession;
                if (session != null) session.cancel();
            } else {
                cancelled.add(taskId);
                DownloadStore.get().removeActive(taskId);
            }
        }
        updateNotification(true);
        if (!isCurrent) maybeStopIfIdle();
    }

    private void maybeProcessNext() {
        DownloadItem next = null;
        synchronized (lock) {
            if (processing) return;
            while (!pending.isEmpty()) {
                Iterator<java.util.Map.Entry<String, DownloadItem>> it = pending.entrySet().iterator();
                java.util.Map.Entry<String, DownloadItem> entry = it.next();
                it.remove();
                if (cancelled.remove(entry.getKey())) {
                    DownloadStore.get().removeActive(entry.getKey());
                    continue;
                }
                next = entry.getValue();
                break;
            }
            if (next == null) {
                processing = false;
                processingId = "";
            } else {
                processing = true;
                processingId = next.id;
            }
        }
        if (next == null) {
            maybeStopIfIdle();
            return;
        }
        next.status = DownloadItem.STATUS_RUNNING;
        next.phase = "准备中";
        next.progress = Math.max(1, next.progress);
        DownloadStore.get().putActive(next);
        updateNotification(true);
        final DownloadItem task = next;
        executor.execute(() -> processTask(task));
    }

    private void maybeStopIfIdle() {
        synchronized (lock) {
            if (processing || !pending.isEmpty()) return;
        }
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_DETACH);
            foregroundStarted = false;
        }
        if (notificationManager != null) notificationManager.cancel(NOTIF_ID);
        stopSelf();
    }

    private boolean isCancelled(String id) {
        return cancelled.contains(id);
    }

    // ---------------------------------------------------------------------
    // Worker
    // ---------------------------------------------------------------------

    private void processTask(DownloadItem item) {
        File tempDir = new File(getCacheDir(), "dl");
        //noinspection ResultOfMethodCallIgnored
        tempDir.mkdirs();
        File source = new File(tempDir, item.id + ".src");
        MusicFormat fmt = MusicFormat.fromLabel(item.format);
        File output = new File(tempDir, item.id + "." + fmt.extension);
        boolean cancelledTask = false;
        boolean keepActive = false;

        try {
            if (isCancelled(item.id)) throw new CancelledException();
            updateActive(item, 2, "解析音频流");

            Track track = item.toTrack();
            ResolvedMedia media = BiliApi.get().resolve(track);
            item.cid = track.cid;
            if (track.durationSeconds > 0) item.durationSeconds = track.durationSeconds;
            AudioStream chosen = media.bestFor(fmt);
            if (chosen == null || chosen.url == null || chosen.url.isEmpty()) {
                throw new DownloadException(L10n.t("没有找到可用的音频流"));
            }

            AudioStream stream = chosen;
            boolean direct = stream.direct;
            int downloadEnd = (fmt == MusicFormat.M4A && direct) ? 98 : 70;

            try {
                downloadStream(stream, source, item, 2, downloadEnd,
                        direct ? "下载音频流" : "下载视频流");
            } catch (CancelledException ce) {
                throw ce;
            } catch (Exception firstError) {
                if (isCancelled(item.id)) throw new CancelledException();
                if (direct) {
                    // Direct audio failed: fall back to the combined video stream.
                    updateActive(item, 12, "音频流不可用，回退下载视频");
                    deleteQuietly(source);
                    stream = BiliApi.get().requestFallbackVideo(item.bvid, item.cid);
                    direct = false;
                    downloadStream(stream, source, item, 14, 64, "下载视频流（回退）");
                } else {
                    throw firstError;
                }
            }

            if (isCancelled(item.id)) throw new CancelledException();
            if (direct) {
                String codec = stream.codecShort();
                item.sourceLabel = "音频直取";
                item.qualityLabel = stream.qualityText() + (codec.isEmpty() ? "" : " · " + codec);
            } else {
                item.sourceLabel = "视频流提取";
                item.qualityLabel = "视频合并流 · 回退提取";
            }

            File finalFile;
            if (fmt == MusicFormat.M4A && direct) {
                // Direct audio is an fMP4 stream without title/artist tags. Remux (copy, no re-encode)
                // through the bundled FFmpeg plugin so the saved M4A has standard duration metadata and tags.
                updateActive(item, 94, "写入 M4A 标签");
                boolean remuxed = runFfmpegRemuxM4a(source, output, item);
                if (isCancelled(item.id)) throw new CancelledException();
                if (remuxed && output.exists() && output.length() > 512) {
                    finalFile = output;
                } else {
                    // Fallback: keep the raw stream untouched if remuxing is unavailable for this stream.
                    deleteQuietly(output);
                    updateActive(item, 97, "正在保存原始音频");
                    finalFile = output;
                    if (!source.renameTo(output)) {
                        copyFile(source, output);
                    }
                }
            } else {
                updateActive(item, 70, "准备转码");
                runFfmpeg(source, output, fmt, item);
                finalFile = output;
            }

            if (isCancelled(item.id)) throw new CancelledException();
            if (!finalFile.exists() || finalFile.length() < 512) {
                throw new DownloadException(L10n.t("生成的音频文件为空，请重试"));
            }

            updateActive(item, 98, "保存到系统音乐");
            SavedFile saved;
            try {
                saved = saveToLibrary(finalFile, item, fmt);
            } catch (SecurityException se) {
                throw new DownloadException(L10n.t("没有存储权限，无法保存到系统音乐目录"));
            }
            item.localUri = saved.uri;
            item.displayName = saved.name;
            item.sizeBytes = finalFile.length();
            item.status = DownloadItem.STATUS_COMPLETED;
            item.progress = 100;
            item.phase = "已完成";
            item.error = "";
            DownloadStore.get().finishActive(item);

        } catch (CancelledException ce) {
            cancelledTask = true;
            Log.i(TAG, "cancelled: " + item.title);
        } catch (Throwable e) {
            keepActive = true;
            item.status = DownloadItem.STATUS_FAILED;
            item.phase = "下载失败";
            if (e instanceof DownloadException) {
                item.error = e.getMessage();
            } else {
                item.error = BiliApi.messageOf(e);
            }
            if (item.error == null || item.error.trim().isEmpty()) item.error = L10n.t("下载失败，请重试");
            Log.w(TAG, "task failed: " + item.title + " -> " + item.error, e);
            DownloadStore.get().putActive(item);
        } finally {
            deleteQuietly(source);
            deleteQuietly(output);
            if (cancelledTask) DownloadStore.get().removeActive(item.id);
            synchronized (lock) {
                currentCall = null;
                currentSession = null;
                processing = false;
                processingId = "";
                cancelled.remove(item.id);
            }
            updateNotification(true);
            maybeProcessNext();
            if (!keepActive && !cancelledTask) {
                // Completed task was already moved to the completed list by finishActive().
            }
        }
    }

    private void updateActive(DownloadItem item, int progress, String phase) {
        if (isCancelled(item.id)) return;
        item.progress = Math.max(0, Math.min(100, progress));
        item.phase = phase;
        DownloadStore.get().putActive(item);
        updateNotification(false);
    }

    private void downloadStream(AudioStream stream, File dest, DownloadItem item,
                                int startPct, int endPct, String phaseLabel)
            throws IOException, DownloadException, CancelledException {
        List<String> candidates = new ArrayList<>();
        if (stream.url != null && !stream.url.isEmpty()) candidates.add(stream.url);
        if (stream.backupUrl != null && !stream.backupUrl.isEmpty() && !candidates.contains(stream.backupUrl)) {
            candidates.add(stream.backupUrl);
        }
        if (candidates.isEmpty()) throw new DownloadException(L10n.t("没有可用的下载地址"));

        IOException lastIo = null;
        DownloadException lastBiz = null;
        for (int i = 0; i < candidates.size(); i++) {
            if (isCancelled(item.id)) throw new CancelledException();
            deleteQuietly(dest);
            Request request = new Request.Builder()
                    .url(candidates.get(i))
                    .headers(okhttp3.Headers.of(BiliApi.mediaHeaders(item.bvid)))
                    .build();
            Call call = DOWNLOAD_CLIENT.newCall(request);
            currentCall = call;
            try (Response response = call.execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("HTTP " + response.code());
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("empty response body");
                long total = body.contentLength();
                long readTotal = 0L;
                long lastUiTime = 0L;
                int lastUiProgress = -1;
                byte[] buffer = new byte[64 * 1024];
                try (InputStream in = body.byteStream();
                     FileOutputStream out = new FileOutputStream(dest)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (isCancelled(item.id)) {
                            call.cancel();
                            throw new CancelledException();
                        }
                        out.write(buffer, 0, n);
                        readTotal += n;
                        if (total > 0) {
                            double frac = Math.min(1.0, readTotal / (double) total);
                            int pct = (int) Math.round(frac * 100);
                            int progress = startPct + (int) Math.round(frac * (endPct - startPct));
                            long now = System.currentTimeMillis();
                            if (pct != lastUiProgress && (pct - lastUiProgress >= 1 || now - lastUiTime > 600)) {
                                lastUiProgress = pct;
                                lastUiTime = now;
                                updateActive(item, progress, phaseLabel + " " + pct + "%");
                            }
                        }
                    }
                }
                if (readTotal <= 0) throw new IOException("downloaded 0 bytes");
                if (total > 0 && readTotal < total * 0.98) {
                    throw new IOException("incomplete download");
                }
                updateActive(item, endPct, phaseLabel + " 100%");
                return;
            } catch (CancelledException ce) {
                throw ce;
            } catch (IOException e) {
                if (isCancelled(item.id)) throw new CancelledException();
                lastIo = e;
                Log.w(TAG, "download source " + (i + 1) + " failed: " + e.getMessage());
            } catch (Exception e) {
                if (isCancelled(item.id)) throw new CancelledException();
                lastIo = new IOException(e.getMessage());
            } finally {
                if (currentCall == call) currentCall = null;
            }
        }
        if (lastIo != null) throw lastIo;
        if (lastBiz != null) throw lastBiz;
        throw new IOException("download failed");
    }

    private boolean runFfmpegRemuxM4a(File input, File output, DownloadItem item)
            throws CancelledException {
        List<String> args = new ArrayList<>();
        args.add("-y");
        args.add("-hide_banner");
        args.add("-loglevel");
        args.add("error");
        args.add("-i");
        args.add(input.getAbsolutePath());
        args.add("-vn");
        args.add("-map");
        args.add("0:a:0");
        args.add("-c:a");
        args.add("copy");
        args.add("-movflags");
        args.add("+faststart");
        args.add("-metadata");
        args.add("title=" + item.displayTitle());
        args.add("-metadata");
        args.add("artist=" + item.author);
        args.add("-metadata");
        args.add("comment=来源: 哔哩哔哩 / 阿布音乐库");
        args.add("-f");
        args.add("ipod");
        args.add(output.getAbsolutePath());

        final CountDownLatch latch = new CountDownLatch(1);
        FFmpegSession session = FFmpegKit.executeWithArgumentsAsync(
                args.toArray(new String[0]),
                s -> latch.countDown(),
                log -> {
                },
                statistics -> {
                });
        currentSession = session;
        if (isCancelled(item.id)) {
            session.cancel();
            throw new CancelledException();
        }
        try {
            if (!latch.await(3, TimeUnit.MINUTES)) {
                session.cancel();
                return false;
            }
        } catch (InterruptedException ie) {
            session.cancel();
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (currentSession == session) currentSession = null;
        }
        if (isCancelled(item.id)) throw new CancelledException();
        try {
            ReturnCode rc = session.getReturnCode();
            if (ReturnCode.isSuccess(rc)) return true;
            String out = session.getOutput();
            Log.w(TAG, "M4A remux failed, fallback to raw stream: "
                    + (out == null ? String.valueOf(rc) : out.trim()));
            return false;
        } catch (Exception e) {
            Log.w(TAG, "M4A remux check failed: " + e.getMessage());
            return false;
        }
    }

    private void runFfmpeg(File input, File output, MusicFormat fmt, DownloadItem item)
            throws DownloadException, CancelledException {
        List<String> args = new ArrayList<>();
        args.add("-y");
        args.add("-hide_banner");
        args.add("-loglevel");
        args.add("error");
        args.add("-i");
        args.add(input.getAbsolutePath());
        args.add("-vn");
        args.add("-map");
        args.add("0:a:0");

        String phasePrefix;
        switch (fmt) {
            case MP3:
                args.add("-c:a");
                args.add("libmp3lame");
                args.add("-b:a");
                args.add("320k");
                args.add("-id3v2_version");
                args.add("3");
                phasePrefix = "转码 MP3 320K";
                break;
            case FLAC:
                args.add("-c:a");
                args.add("flac");
                args.add("-compression_level");
                args.add("5");
                phasePrefix = "转码 FLAC";
                break;
            case WAV:
                args.add("-c:a");
                args.add("pcm_s16le");
                phasePrefix = "封装 WAV";
                break;
            case M4A:
            default:
                args.add("-c:a");
                args.add("aac");
                args.add("-b:a");
                args.add("192k");
                args.add("-movflags");
                args.add("+faststart");
                phasePrefix = "封装 M4A";
                break;
        }
        args.add("-metadata");
        args.add("title=" + item.displayTitle());
        args.add("-metadata");
        args.add("artist=" + item.author);
        args.add("-metadata");
        args.add("comment=来源: 哔哩哔哩 / 阿布音乐库");
        args.add(output.getAbsolutePath());

        final long durationMs = Math.max(10_000L, item.durationSeconds * 1000L);
        final CountDownLatch latch = new CountDownLatch(1);
        final int[] lastPct = {-1};
        final long[] lastUi = {0L};

        FFmpegSession session = FFmpegKit.executeWithArgumentsAsync(
                args.toArray(new String[0]),
                s -> latch.countDown(),
                log -> {
                },
                statistics -> {
                    if (statistics == null || isCancelled(item.id)) return;
                    double ms = statistics.getTime();
                    int pct = (int) Math.max(0, Math.min(100, Math.round(ms / durationMs * 100d)));
                    long now = System.currentTimeMillis();
                    if (pct != lastPct[0] && (pct - lastPct[0] >= 2 || now - lastUi[0] > 600)) {
                        lastPct[0] = pct;
                        lastUi[0] = now;
                        int progress = 70 + (int) Math.round(pct * 0.27d);
                        updateActive(item, progress, phasePrefix + " " + pct + "%");
                    }
                });
        currentSession = session;
        if (isCancelled(item.id)) {
            session.cancel();
            throw new CancelledException();
        }
        try {
            if (!latch.await(12, TimeUnit.MINUTES)) {
                session.cancel();
                throw new DownloadException(L10n.t("转码超时，请重试"));
            }
        } catch (InterruptedException ie) {
            session.cancel();
            Thread.currentThread().interrupt();
            throw new DownloadException(L10n.t("转码被中断"));
        } finally {
            if (currentSession == session) currentSession = null;
        }
        if (isCancelled(item.id)) throw new CancelledException();

        ReturnCode returnCode = session.getReturnCode();
        if (!ReturnCode.isSuccess(returnCode)) {
            String detail = null;
            try {
                String out = session.getOutput();
                if (out != null && !out.trim().isEmpty()) detail = out.trim();
                if (detail == null) {
                    String trace = session.getFailStackTrace();
                    if (trace != null && !trace.trim().isEmpty()) detail = trace.trim();
                }
            } catch (Exception ignored) {
            }
            if (detail == null) detail = L10n.fmt("FFmpeg 返回码 %s", String.valueOf(returnCode));
            detail = detail.replace('\n', ' ');
            if (detail.length() > 160) detail = detail.substring(0, 160);
            throw new DownloadException(L10n.fmt("FFmpeg 转码失败：%s", detail));
        }
    }

    // ---------------------------------------------------------------------
    // Export to system Music library
    // ---------------------------------------------------------------------

    private static class SavedFile {
        final String uri;
        final String name;

        SavedFile(String uri, String name) {
            this.uri = uri;
            this.name = name;
        }
    }

    private String buildDisplayName(DownloadItem item, MusicFormat fmt) {
        String base = Formats.sanitizeFileName(item.displayTitle() + " - " + item.author);
        String suffix = " [" + fmt.fileTag + "]";

        String candidate = base + suffix + "." + fmt.extension;
        int n = 2;
        while (DownloadStore.get().hasDisplayName(candidate) && n < 100) {
            candidate = base + " (" + n + ")" + suffix + "." + fmt.extension;
            n++;
        }
        return candidate;
    }

    private SavedFile saveToLibrary(File source, DownloadItem item, MusicFormat fmt) throws IOException {
        String displayName = buildDisplayName(item, fmt);

        // 1) user picked folder (SAF tree) wins when it is still writable
        String tree = com.shiyin.audio.util.Settings.saveTree(this);
        if (tree != null) {
            try {
                SavedFile saved = saveToTree(Uri.parse(tree), source, displayName, fmt);
                if (saved != null) return saved;
            } catch (Exception ignored) {
                // permission revoked / folder removed — silently fall back to the music library
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, fmt.mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + MUSIC_DIR);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            values.put(MediaStore.MediaColumns.TITLE, item.title);
            values.put(MediaStore.Audio.Media.ARTIST, item.author);
            Uri uri = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException(L10n.t("无法在系统音乐库创建文件"));
            try {
                try (InputStream in = new FileInputStream(source);
                     OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException(L10n.t("无法写入系统音乐库"));
                    copy(in, out);
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
                return new SavedFile(uri.toString(), displayName);
            } catch (Exception e) {
                try {
                    getContentResolver().delete(uri, null, null);
                } catch (Exception ignored) {
                }
                if (e instanceof IOException) throw (IOException) e;
                throw new IOException(L10n.fmt("保存到系统音乐库失败：%s", e.getMessage()));
            }
        }

        // Android 8/9 fallback: public Music/Shiyin directory
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), MUSIC_DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException(L10n.t("无法创建音乐目录"));
        File dest = new File(dir, displayName);
        int n = 2;
        while (dest.exists() && n < 100) {
            String name = displayName;
            int dot = name.lastIndexOf('.');
            String alt = dot > 0 ? name.substring(0, dot) + " (" + n + ")" + name.substring(dot) : name + " (" + n + ")";
            dest = new File(dir, alt);
            n++;
        }
        try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(dest)) {
            copy(in, out);
        }
        MediaScannerConnection.scanFile(this, new String[]{dest.getAbsolutePath()}, new String[]{fmt.mime}, null);
        return new SavedFile(Uri.fromFile(dest).toString(), dest.getName());
    }

    /** Writes the finished audio into a user-chosen folder (SAF tree uri). */
    private SavedFile saveToTree(Uri treeUri, File source, String displayName, MusicFormat fmt)
            throws IOException {
        androidx.documentfile.provider.DocumentFile dir =
                androidx.documentfile.provider.DocumentFile.fromTreeUri(this, treeUri);
        if (dir == null || !dir.canWrite()) throw new IOException(L10n.t("所选文件夹不可写"));

        String name = displayName;
        int n = 2;
        while (dir.findFile(name) != null && n < 100) {
            int dot = displayName.lastIndexOf('.');
            name = dot > 0
                    ? displayName.substring(0, dot) + " (" + n + ")" + displayName.substring(dot)
                    : displayName + " (" + n + ")";
            n++;
        }
        androidx.documentfile.provider.DocumentFile file = dir.createFile(fmt.mime, name);
        if (file == null) throw new IOException(L10n.t("无法在所选文件夹创建文件"));

        OutputStream out = getContentResolver().openOutputStream(file.getUri());
        if (out == null) {
            file.delete();
            throw new IOException(L10n.t("无法写入所选文件夹"));
        }
        try (InputStream in = new FileInputStream(source); OutputStream os = out) {
            copy(in, os);
        }
        return new SavedFile(file.getUri().toString(), name);
    }

    private void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        out.flush();
    }

    private void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            copy(in, out);
        }
    }

    private void deleteQuietly(File f) {
        try {
            if (f != null && f.exists()) //noinspection ResultOfMethodCallIgnored
                f.delete();
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------------
    // Notification
    // ---------------------------------------------------------------------

    private void updateNotification(boolean force) {
        if (!foregroundStarted || notificationManager == null) return;
        DownloadItem current = processingId.isEmpty() ? null : DownloadStore.get().findActive(processingId);
        String text;
        int progress = 0;
        if (current != null) {
            progress = current.progress;
            text = current.title + " · " + L10n.phase(current.phase) + " " + current.progress + "%";
            if (current.isFailed()) {
                text = current.title + " · " + L10n.t("下载失败");
            }
        } else {
            text = L10n.t("准备下载音频…");
        }
        long now = System.currentTimeMillis();
        if (!force && text.equals(lastNotifyText) && now - lastNotifyTime < 350) return;
        if (!force && Math.abs(progress - lastNotifyProgress) < 2 && now - lastNotifyTime < 350) return;
        lastNotifyTime = now;
        lastNotifyProgress = progress;
        lastNotifyText = text;
        try {
            notificationManager.notify(NOTIF_ID, buildNotification());
        } catch (SecurityException ignored) {
        }
    }

    private Notification buildNotification() {
        DownloadItem current = processingId.isEmpty() ? null : DownloadStore.get().findActive(processingId);
        String title = current == null ? L10n.t("阿布音乐库 · 准备下载")
                : L10n.t("阿布音乐库") + " · " + L10n.t(current.isFailed() ? "下载失败" : "正在下载音频");
        String text = current == null ? L10n.t("准备下载音频…")
                : current.title + " · " + L10n.phase(current.phase) + (current.isFailed() ? "" : " " + current.progress + "%");
        int progress = current == null ? 0 : current.progress;

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setColor(getColor(R.color.notification_icon))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setOngoing(current == null || !current.isFailed())
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(100, Math.max(0, Math.min(100, progress)), current == null);

        if (current != null && !processingId.isEmpty()) {
            Intent cancelIntent = new Intent(this, DownloadService.class)
                    .setAction(ACTION_CANCEL)
                    .putExtra(EXTRA_TASK_ID, processingId);
            PendingIntent cancelPi = PendingIntent.getService(this, 7, cancelIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(R.drawable.ic_close, L10n.t("取消下载"), cancelPi);
        }
        return b.build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            if (currentCall != null) currentCall.cancel();
            if (currentSession != null) currentSession.cancel();
        } catch (Exception ignored) {
        }
        String id = processingId;
        if (id != null && !id.isEmpty()) {
            DownloadItem active = DownloadStore.get().findActive(id);
            if (active != null && active.isRunning()) {
                active.status = DownloadItem.STATUS_FAILED;
                active.phase = "已中断";
                active.error = L10n.t("下载服务被中断，请重新下载");
                DownloadStore.get().putActive(active);
            }
        }
        if (executor != null) executor.shutdownNow();
        foregroundStarted = false;
    }

    private static class CancelledException extends Exception {
    }

    private static class DownloadException extends Exception {
        DownloadException(String message) {
            super(message);
        }
    }
}
