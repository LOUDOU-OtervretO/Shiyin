package com.shiyin.audio.ui;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.shiyin.audio.R;
import com.shiyin.audio.data.DownloadItem;
import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.data.MusicFormat;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.download.DownloadService;

/** Shows the audio format picker and starts the foreground download service. */
public final class DownloadDialogs {
    public static final int REQ_STORAGE = 2002;

    private DownloadDialogs() {
    }

    public static void show(Activity activity, Track track) {
        if (activity == null || activity.isFinishing() || track == null || track.isLocal()) return;
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.sheet_download, null);
        dialog.setContentView(view);

        ImageView cover = view.findViewById(R.id.sheetCover);
        if (track.cover != null && !track.cover.isEmpty()) {
            Glide.with(activity).load(track.cover)
                    .placeholder(R.drawable.bg_cover_placeholder)
                    .error(R.drawable.bg_cover_placeholder)
                    .centerCrop().into(cover);
        }
        ((TextView) view.findViewById(R.id.sheetTitle)).setText(track.title);
        ((TextView) view.findViewById(R.id.sheetAuthor)).setText(
                track.author == null || track.author.isEmpty() ? "Bilibili" : track.author);

        view.findViewById(R.id.optionM4a).setOnClickListener(v -> {
            enqueue(activity, track, MusicFormat.M4A);
            dialog.dismiss();
        });
        view.findViewById(R.id.optionMp3).setOnClickListener(v -> {
            enqueue(activity, track, MusicFormat.MP3);
            dialog.dismiss();
        });
        view.findViewById(R.id.optionFlac).setOnClickListener(v -> {
            enqueue(activity, track, MusicFormat.FLAC);
            dialog.dismiss();
        });
        view.findViewById(R.id.sheetCancel).setOnClickListener(v -> dialog.dismiss());

        dialog.setOnShowListener(d -> {
            View sheet = (View) view.getParent();
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        dialog.show();
    }

    private static void enqueue(Activity activity, Track track, MusicFormat format) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(activity,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            Toast.makeText(activity, "请授权存储权限，然后再次点击下载", Toast.LENGTH_LONG).show();
            return;
        }
        DownloadItem item = DownloadItem.create(track, format);
        DownloadStore.get().putActive(item);
        DownloadService.enqueue(activity, item);
        Toast.makeText(activity, "已加入下载 · " + format.title + "，可在「下载」页查看进度", Toast.LENGTH_SHORT).show();
    }
}