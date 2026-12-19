package com.shiyin.audio.ui;

import com.shiyin.audio.util.L10n;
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
import com.shiyin.audio.data.Track;
import com.shiyin.audio.util.Formats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class TrackAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public interface Listener {
        void onTrackClick(int position);

        void onTrackDownload(int position);
    }

    public static final int FOOTER_IDLE = 0;
    public static final int FOOTER_LOADING = 1;
    public static final int FOOTER_END = 2;
    private static final int TYPE_TRACK = 0;
    private static final int TYPE_FOOTER = 1;

    private final List<Track> items = new ArrayList<>();
    private final Listener listener;
    private String playingBvid = "";
    private boolean playing = false;
    private int footerState = FOOTER_IDLE;

    public TrackAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Track> tracks) {
        items.clear();
        if (tracks != null) items.addAll(tracks);
        notifyDataSetChanged();
    }

    public void setPlayback(String playingKey, boolean isPlaying) {
        String newKey = playingKey == null ? "" : playingKey;
        if (Objects.equals(playingBvid, newKey) && playing == isPlaying) return;
        playingBvid = newKey;
        playing = isPlaying;
        if (!items.isEmpty()) notifyItemRangeChanged(0, items.size());
    }

    public void setFooterState(int state) {
        if (footerState == state) return;
        footerState = state;
        if (!items.isEmpty()) notifyItemChanged(items.size());
    }

    public Track getItem(int position) {
        return items.get(position);
    }

    @Override
    public int getItemCount() {
        return items.size() + (items.isEmpty() ? 0 : 1);
    }

    @Override
    public int getItemViewType(int position) {
        return position >= items.size() ? TYPE_FOOTER : TYPE_TRACK;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_FOOTER) {
            return new FooterViewHolder(inflater.inflate(R.layout.item_footer, parent, false));
        }
        return new TrackHolder(inflater.inflate(R.layout.item_track, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof FooterViewHolder) {
            FooterViewHolder f = (FooterViewHolder) holder;
            if (footerState == FOOTER_LOADING) {
                f.progress.setVisibility(View.VISIBLE);
                f.text.setText(L10n.t("正在加载更多…"));
            } else if (footerState == FOOTER_END) {
                f.progress.setVisibility(View.GONE);
                f.text.setText(L10n.t("— 已经到底啦 · 内容来自 B 站公开接口 —"));
            } else {
                f.progress.setVisibility(View.GONE);
                f.text.setText(L10n.t("上滑加载更多"));
            }
            return;
        }
        if (position < 0 || position >= items.size()) return;
        Track track = items.get(position);
        TrackHolder h = (TrackHolder) holder;
        boolean active = !playingBvid.isEmpty() && playingBvid.equals(track.cacheKey());

        h.index.setText(String.format(Locale.CHINA, "%02d", position + 1));
        h.index.setTextColor(h.itemView.getContext().getColor(active ? R.color.accent_text : R.color.text_tertiary));
        h.card.setBackgroundResource(active ? R.drawable.bg_track_active : R.drawable.bg_track_item);
        h.title.setText(track.title);
        h.title.setTextColor(h.itemView.getContext().getColor(active ? R.color.accent_text : R.color.text_primary));

        if (active) {
            h.tag.setText(L10n.t(playing ? "播放中" : "已暂停"));
            h.tag.setBackgroundResource(R.drawable.bg_badge);
            h.tag.setTextColor(h.itemView.getContext().getColor(R.color.accent_text));
        } else if (track.isMultiPart()) {
            h.tag.setText(track.partBadge());
            h.tag.setBackgroundResource(R.drawable.bg_badge_dim);
            h.tag.setTextColor(h.itemView.getContext().getColor(R.color.text_secondary));
        } else {
            h.tag.setText(L10n.t("B站"));
            h.tag.setBackgroundResource(R.drawable.bg_badge_dim);
            h.tag.setTextColor(h.itemView.getContext().getColor(R.color.text_secondary));
        }

        StringBuilder meta = new StringBuilder();
        if (track.author != null && !track.author.isEmpty()) meta.append(track.author).append(" · ");
        meta.append(Formats.duration(track.durationSeconds));
        if (track.playCount > 0) meta.append(L10n.fmt(" · %s播放", Formats.count(track.playCount)));
        h.meta.setText(meta.toString());

        h.eqBadge.setVisibility(active ? View.VISIBLE : View.GONE);
        h.eq.setPlaying(active && playing);

        if (track.cover != null && !track.cover.isEmpty()) {
            Glide.with(h.cover).load(track.cover)
                    .placeholder(R.drawable.bg_cover_placeholder)
                    .error(R.drawable.bg_cover_placeholder)
                    .centerCrop()
                    .transition(DrawableTransitionOptions.withCrossFade(160))
                    .into(h.cover);
        } else {
            h.cover.setImageResource(R.drawable.bg_cover_placeholder);
        }

        h.card.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos >= 0 && pos < items.size()) listener.onTrackClick(pos);
        });
        h.download.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos >= 0 && pos < items.size()) listener.onTrackDownload(pos);
        });
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof TrackHolder) {
            ((TrackHolder) holder).eq.setPlaying(false);
        }
    }

    static class TrackHolder extends RecyclerView.ViewHolder {
        final View card;
        final TextView index;
        final ShapeableImageView cover;
        final View eqBadge;
        final EqualizerView eq;
        final TextView title;
        final TextView tag;
        final TextView meta;
        final ImageView download;

        TrackHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.trackCard);
            index = itemView.findViewById(R.id.trackIndex);
            cover = itemView.findViewById(R.id.trackCover);
            eqBadge = itemView.findViewById(R.id.trackEqBadge);
            eq = itemView.findViewById(R.id.trackEq);
            title = itemView.findViewById(R.id.trackTitle);
            tag = itemView.findViewById(R.id.trackTag);
            meta = itemView.findViewById(R.id.trackMeta);
            download = itemView.findViewById(R.id.trackDownload);
            L10n.apply(itemView);
        }
    }

    static class FooterViewHolder extends RecyclerView.ViewHolder {
        final ProgressBar progress;
        final TextView text;

        FooterViewHolder(@NonNull View itemView) {
            super(itemView);
            progress = itemView.findViewById(R.id.footerProgress);
            text = itemView.findViewById(R.id.footerText);
            L10n.apply(itemView);
        }
    }
}
