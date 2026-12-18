package com.shiyin.audio;

import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.imageview.ShapeableImageView;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.player.PlaybackController;
import com.shiyin.audio.ui.DownloadDialogs;
import com.shiyin.audio.util.Formats;
import com.shiyin.audio.util.ShareUtils;

import java.util.Objects;

public class PlayerActivity extends AppCompatActivity {
    private PlaybackController playback;

    private ImageView playerBg;
    private ShapeableImageView playerCover;
    private ImageView playerBack;
    private TextView playerSource;
    private TextView playerTitle;
    private TextView playerAuthor;
    private TextView playerQuality;
    private SeekBar playerSeek;
    private TextView playerCurrentTime;
    private TextView playerTotalTime;
    private ImageView playerPrev;
    private View playerPlayWrap;
    private ImageView playerPlay;
    private ImageView playerNext;
    private View playerDownloadBtn;
    private ImageView playerDownloadIcon;
    private TextView playerDownloadText;
    private TextView playerHint;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean seekDragging = false;
    private boolean registered = false;
    private String boundKey = "";

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            handler.postDelayed(this, 500L);
        }
    };

    private final PlaybackController.Listener listener = new PlaybackController.Listener() {
        @Override
        public void onPlaybackChanged() {
            refreshUi();
        }

        @Override
        public void onPlaybackError(String message) {
            if (message != null && !message.isEmpty() && !isFinishing()) {
                Toast.makeText(PlayerActivity.this, message, Toast.LENGTH_SHORT).show();
            }
            refreshUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat wic =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        wic.setAppearanceLightStatusBars(!night);
        wic.setAppearanceLightNavigationBars(!night);

        playback = PlaybackController.get();
        if (playback.current() == null) {
            finish();
            return;
        }
        setContentView(R.layout.activity_player);
        bindViews();
        applyInsets();
        glassBackdrop();
        setupActions();
        refreshUi();
    }

    /** Frosted-glass backdrop: the real cover art, blurred with a hardware render effect. */
    private void glassBackdrop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && playerBg != null) {
            float radius = 44f * getResources().getDisplayMetrics().density;
            playerBg.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        }
        if (playerBg != null) playerBg.setAlpha(0.85f);
    }

    private void bindViews() {
        playerBg = findViewById(R.id.playerBg);
        playerCover = findViewById(R.id.playerCover);
        playerBack = findViewById(R.id.playerBack);
        playerSource = findViewById(R.id.playerSource);
        playerTitle = findViewById(R.id.playerTitle);
        playerAuthor = findViewById(R.id.playerAuthor);
        playerQuality = findViewById(R.id.playerQuality);
        playerSeek = findViewById(R.id.playerSeek);
        playerCurrentTime = findViewById(R.id.playerCurrentTime);
        playerTotalTime = findViewById(R.id.playerTotalTime);
        playerPrev = findViewById(R.id.playerPrev);
        playerPlayWrap = findViewById(R.id.playerPlayWrap);
        playerPlay = findViewById(R.id.playerPlay);
        playerNext = findViewById(R.id.playerNext);
        playerDownloadBtn = findViewById(R.id.playerDownloadBtn);
        playerDownloadIcon = findViewById(R.id.playerDownloadIcon);
        playerDownloadText = findViewById(R.id.playerDownloadText);
        playerHint = findViewById(R.id.playerHint);
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.playerRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            View content = findViewById(R.id.playerContent);
            content.setPadding(content.getPaddingLeft(), dp(8) + bars.top,
                    content.getPaddingRight(), dp(20) + bars.bottom);
            return insets;
        });
    }

    private void setupActions() {
        playerBack.setOnClickListener(v -> finish());
        playerPlayWrap.setOnClickListener(v -> playback.toggle());
        playerPrev.setOnClickListener(v -> {
            if (playback.canPrevious()) playback.previous();
        });
        playerNext.setOnClickListener(v -> {
            if (playback.canNext()) playback.next();
        });
        playerDownloadBtn.setOnClickListener(v -> {
            Track cur = playback.current();
            if (cur == null) return;
            if (cur.isLocal()) {
                ShareUtils.shareAudio(this, cur.localUri, cur.displayTitle());
            } else {
                DownloadDialogs.show(this, cur);
            }
        });

        playerSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                seekDragging = true;
                long duration = playback.getDuration();
                long pos = (long) (duration * (progress / 1000d));
                playerCurrentTime.setText(Formats.timeMs(pos));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                seekDragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                long duration = playback.getDuration();
                long pos = (long) (duration * (seekBar.getProgress() / 1000d));
                seekDragging = false;
                playback.seekTo(pos);
                updateProgress();
            }
        });
    }

    private void refreshUi() {
        Track cur = playback.current();
        if (cur == null) {
            if (!isFinishing()) finish();
            return;
        }

        String key = cur.cacheKey() + "|" + cur.localUri + "|" + cur.cover;
        if (!Objects.equals(boundKey, key)) {
            boundKey = key;
            playerTitle.setText(cur.displayTitle());
            playerAuthor.setText(cur.author == null || cur.author.isEmpty() ? "未知作者" : cur.author);
            String cover = cur.cover == null ? "" : cur.cover;
            if (cover.isEmpty()) {
                playerCover.setImageResource(R.drawable.bg_cover_placeholder);
                playerBg.setImageDrawable(null);
            } else {
                Glide.with(this).load(cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .transition(DrawableTransitionOptions.withCrossFade(220))
                        .into(playerCover);
                Glide.with(this).load(cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .into(playerBg);
            }
            if (cur.isLocal()) {
                playerDownloadText.setText("分享音频");
                playerDownloadIcon.setImageResource(R.drawable.ic_share);
                playerHint.setText("本地音频 · 已保存到设置里的保存位置");
                playerHint.setTextColor(getColor(R.color.text_secondary));
            } else {
                playerDownloadText.setText("下载音频");
                playerDownloadIcon.setImageResource(R.drawable.ic_download);
                playerHint.setText("M4A 直取 · MP3 320K · FLAC · WAV（内置 FFmpeg 开源插件）");
                playerHint.setTextColor(getColor(R.color.text_tertiary));
            }
        }

        PlaybackController.State state = playback.getState();
        boolean playing = playback.isPlaying();
        playerPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playerPlayWrap.setAlpha(state == PlaybackController.State.RESOLVING ? 0.55f : 1f);
        playerPrev.setAlpha(playback.canPrevious() ? 1f : 0.35f);
        playerNext.setAlpha(playback.canNext() ? 1f : 0.35f);

        String quality;
        if (state == PlaybackController.State.ERROR) {
            quality = "播放失败 · 点播放按钮重试";
            playerQuality.setTextColor(getColor(R.color.danger));
        } else {
            quality = playback.getCurrentAudioLabel();
            playerQuality.setTextColor(getColor(R.color.accent_text));
        }
        playerQuality.setText(quality);

        String source = playback.getCurrentSourceLabel();
        playerSource.setText(source == null || source.isEmpty() ? "B站音源" : source);

        updateProgress();
    }

    private void updateProgress() {
        if (playerSeek == null) return;
        long duration = playback.getDuration();
        long position = playback.getPosition();
        if (!seekDragging) {
            int progress = duration > 0 ? (int) Math.round(position * 1000d / duration) : 0;
            progress = Math.max(0, Math.min(1000, progress));
            if (playerSeek.getProgress() != progress) playerSeek.setProgress(progress);
            playerCurrentTime.setText(Formats.timeMs(position));
        }
        playerTotalTime.setText(Formats.timeMs(duration));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (playback == null) return;
        if (!registered) {
            playback.addListener(listener);
            registered = true;
        }
        refreshUi();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(ticker);
        if (playback != null && registered) {
            playback.removeListener(listener);
            registered = false;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
