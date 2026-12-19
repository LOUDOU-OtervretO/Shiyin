package com.shiyin.audio.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;

public final class ShareUtils {
    private ShareUtils() {
    }

    public static Uri shareableUri(Context context, String localUri) {
        Uri uri = Uri.parse(localUri);
        if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            return FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", new File(uri.getPath()));
        }
        return uri;
    }

    public static void shareAudio(Context context, String localUri, String title) {
        try {
            Uri uri = shareableUri(context, localUri);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("audio/*");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            if (title != null && !title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(send, L10n.t("分享音频"));
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
        } catch (Exception e) {
            Toast.makeText(context, L10n.t("无法分享该文件"), Toast.LENGTH_SHORT).show();
        }
    }
}