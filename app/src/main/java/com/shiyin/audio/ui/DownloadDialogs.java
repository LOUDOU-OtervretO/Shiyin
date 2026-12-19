package com.shiyin.audio.ui;

import com.shiyin.audio.util.L10n;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

/** Shows the audio format picker (built from {@link MusicFormat}) and starts the download. */
public final class DownloadDialogs {
    public static final int REQ_STORAGE = 2002;

    private DownloadDialogs() {
    }

    public static void show(Activity activity, Track track) {
        if (activity == null || activity.isFinishing() || track == null || track.isLocal()) return;
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.sheet_download, null);
        dialog.setContentView(view);
        L10n.apply(view);

        ImageView cover = view.findViewById(R.id.sheetCover);
        if (track.cover != null && !track.cover.isEmpty()) {
            Glide.with(activity).load(track.cover)
                    .placeholder(R.drawable.bg_cover_placeholder)
                    .error(R.drawable.bg_cover_placeholder)
                    .centerCrop().into(cover);
        }
        String part = track.partBadge();
        ((TextView) view.findViewById(R.id.sheetTitle)).setText(
                part.isEmpty() ? track.title : track.title + " · " + part + (track.partTitle == null || track.partTitle.isEmpty() ? "" : " " + track.partTitle));
        ((TextView) view.findViewById(R.id.sheetAuthor)).setText(
                track.author == null || track.author.isEmpty() ? "Bilibili" : track.author);

        LinearLayout container = view.findViewById(R.id.sheetOptions);
        container.removeAllViews();
        MusicFormat[] formats = MusicFormat.values();
        for (int i = 0; i < formats.length; i += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = dp(activity, 10);
            row.setLayoutParams(rowLp);
            row.addView(buildOption(activity, formats[i], track, dialog));
            if (i + 1 < formats.length) {
                View second = buildOption(activity, formats[i + 1], track, dialog);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) second.getLayoutParams();
                lp.leftMargin = dp(activity, 10);
                second.setLayoutParams(lp);
                row.addView(second);
            } else {
                row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            container.addView(row);
        }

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

    private static View buildOption(Activity activity, MusicFormat fmt, Track track,
                                    BottomSheetDialog dialog) {
        Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        card.setLayoutParams(lp);
        card.setBackgroundResource(R.drawable.bg_option);
        card.setClickable(true);
        card.setFocusable(true);
        int p = dp(c, 13);
        card.setPadding(p, p, p, p);

        FrameLayout iconWrap = new FrameLayout(c);
        iconWrap.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setShape(GradientDrawable.RECTANGLE);
        iconBg.setCornerRadius(dp(c, 12));
        iconBg.setColor(ContextCompat.getColor(c, fmt.bgColorRes));
        iconBg.setStroke(dp(c, 1), withAlpha(ContextCompat.getColor(c, fmt.textColorRes), 0.35f));
        iconWrap.setBackground(iconBg);
        TextView iconText = new TextView(c);
        iconText.setText(fmt.label);
        iconText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        iconText.setTypeface(iconText.getTypeface(), android.graphics.Typeface.BOLD);
        iconText.setTextColor(ContextCompat.getColor(c, fmt.textColorRes));
        FrameLayout.LayoutParams itLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        itLp.gravity = Gravity.CENTER;
        iconWrap.addView(iconText, itLp);
        card.addView(iconWrap);

        TextView title = new TextView(c);
        title.setText(L10n.t(fmt.title));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(c, 10);
        card.addView(title, tLp);

        TextView desc = new TextView(c);
        desc.setText(L10n.t(fmt.desc));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        desc.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        desc.setMaxLines(2);
        desc.setLineSpacing(0f, 1.15f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(c, 3);
        card.addView(desc, dLp);

        card.setOnClickListener(v -> {
            enqueue(activity, track, fmt);
            dialog.dismiss();
        });
        return card;
    }

    private static int withAlpha(int color, float factor) {
        return (color & 0x00FFFFFF) | (Math.round(Color.alpha(color) * factor) << 24);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static void enqueue(Activity activity, Track track, MusicFormat format) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(activity, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(activity,
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            Toast.makeText(activity, L10n.t("请授权存储权限，然后再次点击下载"), Toast.LENGTH_LONG).show();
            return;
        }
        DownloadItem item = DownloadItem.create(track, format);
        DownloadStore.get().putActive(item);
        DownloadService.enqueue(activity, item);
        Toast.makeText(activity, L10n.fmt("已加入下载 · %s，可在「下载」页查看进度", L10n.t(format.title)), Toast.LENGTH_SHORT).show();
    }
}
