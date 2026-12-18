package com.shiyin.audio;

import android.app.Application;

import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.player.PlaybackController;
import com.shiyin.audio.util.Settings;

public class ShiyinApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Settings.applyTheme(this);
        BiliApi.init(this);
        DownloadStore.init(this);
        PlaybackController.init(this);
    }
}