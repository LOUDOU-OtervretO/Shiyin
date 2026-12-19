package com.shiyin.audio;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.player.PlaybackController;
import com.shiyin.audio.util.L10n;
import com.shiyin.audio.util.Settings;

public class ShiyinApp extends Application {
    private int startedActivities = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        // Language first: everything after this point may build localised text.
        L10n.init(this);
        Settings.applyTheme(this);
        BiliApi.init(this);
        DownloadStore.init(this);
        PlaybackController.init(this);
        registerActivityLifecycleCallbacks(new LifecycleWatcher());
    }

    /**
     * 1.0.4: "background playback" switch. When the user leaves the app (no activity visible any
     * more) and the switch is off, playback pauses instead of continuing in the background.
     */
    private final class LifecycleWatcher implements ActivityLifecycleCallbacks {
        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            startedActivities++;
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            startedActivities = Math.max(0, startedActivities - 1);
            if (startedActivities == 0 && !activity.isChangingConfigurations()
                    && !Settings.backgroundPlay(ShiyinApp.this)) {
                try {
                    PlaybackController.get().pauseIfPlaying();
                } catch (Exception ignored) {
                }
            }
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
        }
    }
}