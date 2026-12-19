package com.shiyin.audio.ui;

import com.shiyin.audio.util.L10n;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.imageview.ShapeableImageView;
import com.shiyin.audio.R;
import com.shiyin.audio.data.DownloadItem;
import com.shiyin.audio.data.MusicFormat;
import com.shiyin.audio.util.Formats;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Two view types: active/failed download cards on top, completed local tracks below. */
public class DownloadAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public interface Listener {
        void onCompletedClick(DownloadItem item);

        void onShare(DownloadItem item);

        void onDelete(DownloadItem item);

        void onRemoveActive(DownloadItem item);
    }

    private static final int TYPE_ACTIVE = 0;
    private static final int TYPE_COMPLETED = 1;

    private final List<DownloadItem> active = new ArrayList<>();
    private final List<DownloadItem> completed = new ArrayList<>();
    private final Listener listener;
    private String playingUri = "";
    private boolean playing = false;

    public DownloadAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<DownloadItem> activeItems, List<DownloadItem> completedItems,
                       String currentLocalUri, boolean isPlaying) {
        active.clear();
        completed.clear();
        if (activeItems != null) active.addAll(activeItems);
        if (completedItems != null) completed.addAll(completedItems);
        playingUri = currentLocalUri == null ? "" : currentLocalUri;
        playing = isPlaying;
        notifyDataSetChanged();
    }

    public boolean isEmpty() {
        return active.isEmpty() && completed.isEmpty();
    }

    @Override
    public int getItemCount() {
        return active.size() + completed.size();
    }

    @Override
    public int getItemViewType(int position) {
        return position < active.size() ? TYPE_ACTIVE : TYPE_COMPLETED;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_ACTIVE) {
            return new ActiveHolder(inflater.inflate(R.layout.item_active_download, parent, false));
        }
        return new CompletedHolder(inflater.inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof ActiveHolder) {
            if (position < 0 || position >= active.size()) return;
            bindActive((ActiveHolder) holder, active.get(position));
        } else {
            int index = position - active.size();
            if (index < 0 || index >= completed.size()) return;
            bindCompleted((CompletedHolder) holder, completed.get(index));
        }
    }

    private void bindActive(ActiveHolder h, DownloadItem item) {
        h.title.setText(item.title);
        boolean failed = item.isFailed();
        if (failed) {
            h.phase.setText(L10n.t("下载失败 · 点右侧移除"));
            h.phase.setTextColor(h.itemView.getContext().getColor(R.color.danger));
            h.progress.setProgressTintList(ColorStateList.valueOf(h.itemView.getContext().getColor(R.color.danger)));
            h.error.setVisibility(View.VISIBLE);
            h.error.setText(item.error == null || item.error.isEmpty() ? L10n.t("下载失败，请重试") : item.error);
        } else {
            String p = L10n.phase(item.phase == null ? "" : item.phase);
            if (!p.contains("%") && item.progress > 0) p = p + " " + item.progress + "%";
            h.phase.setText(p);
            h.phase.setTextColor(h.itemView.getContext().getColor(R.color.accent_text));
            h.progress.setProgressTintList(ColorStateList.valueOf(h.itemView.getContext().getColor(R.color.accent)));
            h.error.setVisibility(View.GONE);
        }
        h.progress.setProgress(Math.max(0, Math.min(100, failed ? 100 : item.progress)));
        loadCover(h.cover, item.cover);
        h.action.setOnClickListener(v -> listener.onRemoveActive(item));
    }

    private void bindCompleted(CompletedHolder h, DownloadItem item) {
        boolean current = !playingUri.isEmpty() && Objects.equals(playingUri, item.localUri);
        h.card.setBackgroundResource(current ? R.drawable.bg_track_active : R.drawable.bg_download_card);
        h.title.setText(item.title);
        h.title.setTextColor(h.itemView.getContext().getColor(current ? R.color.accent_text : R.color.text_primary));

        // Derive the tag from the format enum so every export format is labelled correctly.
        String fmt = L10n.t(MusicFormat.fromLabel(item.format).title).replace(" · ", " ");
        String meta = fmt + " · " + Formats.bytes(item.sizeBytes);
        if (item.author != null && !item.author.isEmpty()) meta += " · " + item.author;
        h.meta.setText(meta);
        h.path.setText("Music/AbuMusic/" + (item.displayName == null || item.displayName.isEmpty()
                ? "audio." + MusicFormat.fromLabel(item.format).extension : item.displayName));

        h.eqBadge.setVisibility(current ? View.VISIBLE : View.GONE);
        h.eq.setPlaying(current && playing);
        loadCover(h.cover, item.cover);

        h.card.setOnClickListener(v -> listener.onCompletedClick(item));
        h.share.setOnClickListener(v -> listener.onShare(item));
        h.delete.setOnClickListener(v -> listener.onDelete(item));
    }

    private void loadCover(ImageView target, String cover) {
        if (cover != null && !cover.isEmpty()) {
            Glide.with(target).load(cover)
                    .placeholder(R.drawable.bg_cover_placeholder)
                    .error(R.drawable.bg_cover_placeholder)
                    .centerCrop()
                    .transition(DrawableTransitionOptions.withCrossFade(150))
                    .into(target);
        } else {
            target.setImageResource(R.drawable.bg_cover_placeholder);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof CompletedHolder) {
            ((CompletedHolder) holder).eq.setPlaying(false);
        }
    }

    static class ActiveHolder extends RecyclerView.ViewHolder {
        final ShapeableImageView cover;
        final TextView title;
        final TextView phase;
        final TextView error;
        final ProgressBar progress;
        final ImageView action;

        ActiveHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.activeCover);
            title = itemView.findViewById(R.id.activeTitle);
            phase = itemView.findViewById(R.id.activePhase);
            error = itemView.findViewById(R.id.activeError);
            progress = itemView.findViewById(R.id.activeProgress);
            action = itemView.findViewById(R.id.activeAction);
            L10n.apply(itemView);
        }
    }

    static class CompletedHolder extends RecyclerView.ViewHolder {
        final View card;
        final ShapeableImageView cover;
        final View eqBadge;
        final EqualizerView eq;
        final TextView title;
        final TextView meta;
        final TextView path;
        final ImageView share;
        final ImageView delete;

        CompletedHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.downloadCard);
            cover = itemView.findViewById(R.id.downloadCover);
            eqBadge = itemView.findViewById(R.id.downloadEqBadge);
            eq = itemView.findViewById(R.id.downloadEq);
            title = itemView.findViewById(R.id.downloadTitle);
            meta = itemView.findViewById(R.id.downloadMeta);
            path = itemView.findViewById(R.id.downloadPath);
            share = itemView.findViewById(R.id.downloadShare);
            delete = itemView.findViewById(R.id.downloadDelete);
            L10n.apply(itemView);
        }
    }
}
