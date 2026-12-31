package com.shiyin.audio.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.imageview.ShapeableImageView;
import com.shiyin.audio.R;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.util.Formats;
import com.shiyin.audio.util.L10n;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Adapters for the discovery-style Recommend home (1.1.1.3). */
public final class DiscoverAdapters {

    private DiscoverAdapters() {
    }

    public static GradientDrawable gradient(int startColor, int endColor, float radiusPx) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{startColor, endColor});
        g.setCornerRadius(radiusPx);
        return g;
    }

    private static float symbolSizeSp(String symbol) {
        int n = symbol == null ? 0 : symbol.length();
        if (n >= 6) return 17f;
        if (n >= 4) return 21f;
        return 27f;
    }

    // ------------------------------------------------------------------
    // Artist poster cards
    // ------------------------------------------------------------------

    public static final class ArtistItem {
        public final String name;
        public final String shortTag;
        public final String slogan;
        public final String symbol;
        public final String query;
        public final int startColor;
        public final int endColor;

        public ArtistItem(String name, String shortTag, String slogan, String symbol,
                          String query, int startColor, int endColor) {
            this.name = name;
            this.shortTag = shortTag;
            this.slogan = slogan;
            this.symbol = symbol;
            this.query = query;
            this.startColor = startColor;
            this.endColor = endColor;
        }
    }

    public static List<ArtistItem> defaultArtists() {
        List<ArtistItem> list = new ArrayList<>();
        list.add(new ArtistItem("周杰伦", "华语", "青春与晴天", "Jay",
                "周杰伦 歌曲", 0xFF8B5CF6, 0xFF3B82F6));
        list.add(new ArtistItem("林俊杰", "华语", "行走的 CD", "JJ",
                "林俊杰 歌曲", 0xFFF472B6, 0xFF8B5CF6));
        list.add(new ArtistItem("陈奕迅", "港乐", "岁月与深情", "Eason",
                "陈奕迅 歌曲", 0xFFF59E0B, 0xFFB45309));
        list.add(new ArtistItem("邓紫棋", "华语", "铁肺爆发力", "GEM",
                "邓紫棋 歌曲", 0xFFEC4899, 0xFF7C3AED));
        list.add(new ArtistItem("薛之谦", "华语", "深情与遗憾", "Joker",
                "薛之谦 歌曲", 0xFF6366F1, 0xFF0EA5E9));
        list.add(new ArtistItem("Taylor Swift", "欧美", "从乡村到流行", "Taylor",
                "Taylor Swift 歌曲", 0xFFA855F7, 0xFFEC4899));
        list.add(new ArtistItem("五月天", "乐队", "青春大合唱", "MAYDAY",
                "五月天 歌曲", 0xFFEF4444, 0xFFF97316));
        list.add(new ArtistItem("周深", "华语", "空灵天籁现场", "ZS",
                "周深 歌曲", 0xFF14B8A6, 0xFF3B82F6));
        list.add(new ArtistItem("米津玄师", "日系", "独特创作美学", "米津",
                "米津玄师 歌曲", 0xFF475569, 0xFF1E293B));
        list.add(new ArtistItem("YOASOBI", "日系", "小说改编旋律", "YOASOBI",
                "YOASOBI 歌曲", 0xFF06B6D4, 0xFF4F46E5));
        list.add(new ArtistItem("初音未来", "虚拟", "电子歌姬之名", "Miku",
                "初音未来 歌曲", 0xFF10B981, 0xFF0891B2));
        list.add(new ArtistItem("Aimer", "日系", "夜色里的沙哑", "Aimer",
                "Aimer 歌曲", 0xFFDB2777, 0xFF6D28D9));
        return list;
    }

    public static class ArtistAdapter extends RecyclerView.Adapter<ArtistAdapter.Holder> {
        public interface Listener {
            void onArtistClick(ArtistItem item);
        }

        private final List<ArtistItem> items = new ArrayList<>();
        private final Listener listener;

        public ArtistAdapter(Listener listener) {
            this.listener = listener;
        }

        public void setItems(List<ArtistItem> data) {
            items.clear();
            if (data != null) items.addAll(data);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_discover_artist, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            ArtistItem item = items.get(position);
            float d = h.itemView.getResources().getDisplayMetrics().density;
            GradientDrawable bg = gradient(item.startColor, item.endColor, 20f * d);
            bg.setStroke(Math.max(1, Math.round(1f * d)), 0x44FFFFFF);
            h.card.setBackground(bg);
            h.tag.setText(L10n.t(item.shortTag));
            h.symbol.setText(L10n.t(item.symbol));
            h.symbol.setTextSize(symbolSizeSp(item.symbol));
            h.name.setText(L10n.t(item.name));
            h.sub.setText(L10n.t(item.slogan));

            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(0x3DFFFFFF);
            dotBg.setStroke(Math.max(1, Math.round(d)), 0x55FFFFFF);
            h.playDot.setBackground(dotBg);
            if (h.playDot.getChildCount() > 0 && h.playDot.getChildAt(0) instanceof android.widget.ImageView) {
                ((android.widget.ImageView) h.playDot.getChildAt(0)).setColorFilter(0xFFFFFFFF);
            }

            h.itemView.setOnClickListener(v -> {
                if (listener != null) listener.onArtistClick(item);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final FrameLayout playDot;
            final TextView tag;
            final TextView symbol;
            final TextView name;
            final TextView sub;

            Holder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.artistCard);
                playDot = itemView.findViewById(R.id.artistPlayDot);
                tag = itemView.findViewById(R.id.artistTag);
                symbol = itemView.findViewById(R.id.artistSymbol);
                name = itemView.findViewById(R.id.artistName);
                sub = itemView.findViewById(R.id.artistSub);
            }
        }
    }

    // ------------------------------------------------------------------
    // Top ranking poster strip
    // ------------------------------------------------------------------

    public static class RankAdapter extends RecyclerView.Adapter<RankAdapter.Holder> {
        public interface Listener {
            void onTrackClick(int position);
        }

        private final List<Track> items = new ArrayList<>();
        private final Listener listener;
        private String playingKey = "";

        public RankAdapter(Listener listener) {
            this.listener = listener;
        }

        public void setItems(List<Track> tracks) {
            items.clear();
            if (tracks != null) items.addAll(tracks);
            notifyDataSetChanged();
        }

        public void setPlayback(String playingBvidOrKey) {
            String nb = playingBvidOrKey == null ? "" : playingBvidOrKey;
            if (Objects.equals(this.playingKey, nb)) return;
            this.playingKey = nb;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_discover_rank, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Track t = items.get(position);
            float d = h.itemView.getResources().getDisplayMetrics().density;
            boolean active = !playingKey.isEmpty() && (playingKey.equals(t.cacheKey()) || playingKey.equals(t.bvid));
            h.title.setText(t.title);
            h.title.setTextColor(ContextCompat.getColor(h.itemView.getContext(),
                    active ? R.color.accent_text : R.color.text_primary));
            String meta = (t.author == null || t.author.isEmpty())
                    ? L10n.fmt("%s播放", Formats.count(t.playCount)) : t.author;
            h.author.setText(meta);

            h.badge.setText("#" + (position + 1));
            int[] colors;
            if (position == 0) colors = new int[]{0xFFFF5E8A, 0xFFFF9A5E};
            else if (position == 1) colors = new int[]{0xFF8B5CF6, 0xFF3B82F6};
            else if (position == 2) colors = new int[]{0xFF14B8A6, 0xFF3B82F6};
            else colors = null;
            if (colors != null) {
                h.badge.setBackground(gradient(colors[0], colors[1], 8f * d));
            } else {
                GradientDrawable dark = new GradientDrawable();
                dark.setCornerRadius(8f * d);
                dark.setColor(0xB31F2436);
                h.badge.setBackground(dark);
            }

            if (t.cover != null && !t.cover.isEmpty()) {
                Glide.with(h.cover).load(t.cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .transition(DrawableTransitionOptions.withCrossFade(160))
                        .into(h.cover);
            } else {
                h.cover.setImageResource(R.drawable.bg_cover_placeholder);
            }

            h.itemView.setOnClickListener(v -> {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < items.size() && listener != null) {
                    listener.onTrackClick(pos);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final ShapeableImageView cover;
            final TextView badge;
            final TextView title;
            final TextView author;

            Holder(@NonNull View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.rankCover);
                badge = itemView.findViewById(R.id.rankBadge);
                title = itemView.findViewById(R.id.rankTitle);
                author = itemView.findViewById(R.id.rankAuthor);
            }
        }
    }

    // ------------------------------------------------------------------
    // Long "one video, many songs" compilation strip (16:9 cover cards)
    // ------------------------------------------------------------------

    public static class MixAdapter extends RecyclerView.Adapter<MixAdapter.Holder> {
        public interface Listener {
            void onTrackClick(int position);
        }

        private final List<Track> items = new ArrayList<>();
        private final Listener listener;
        private String playingKey = "";

        public MixAdapter(Listener listener) {
            this.listener = listener;
        }

        public void setItems(List<Track> tracks) {
            items.clear();
            if (tracks != null) items.addAll(tracks);
            notifyDataSetChanged();
        }

        public void setPlayback(String playingBvidOrKey) {
            String nb = playingBvidOrKey == null ? "" : playingBvidOrKey;
            if (Objects.equals(this.playingKey, nb)) return;
            this.playingKey = nb;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_discover_mix, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Track t = items.get(position);
            float d = h.itemView.getResources().getDisplayMetrics().density;
            boolean active = !playingKey.isEmpty() && (playingKey.equals(t.cacheKey()) || playingKey.equals(t.bvid));
            h.title.setText(t.title);
            h.title.setTextColor(ContextCompat.getColor(h.itemView.getContext(),
                    active ? R.color.accent_text : R.color.text_primary));

            StringBuilder meta = new StringBuilder();
            if (t.author != null && !t.author.isEmpty()) meta.append(t.author).append(" · ");
            meta.append(L10n.fmt("%s播放", Formats.count(t.playCount)));
            h.meta.setText(meta.toString());
            h.duration.setText(Formats.duration(t.durationSeconds));

            GradientDrawable durBg = new GradientDrawable();
            durBg.setCornerRadius(8f * d);
            durBg.setColor(0xB31F2436);
            h.duration.setBackground(durBg);

            h.tag.setText(active ? L10n.t("正在连播") : L10n.t("连播歌单"));

            if (t.cover != null && !t.cover.isEmpty()) {
                Glide.with(h.cover).load(t.cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .transition(DrawableTransitionOptions.withCrossFade(160))
                        .into(h.cover);
            } else {
                h.cover.setImageResource(R.drawable.bg_cover_placeholder);
            }

            h.itemView.setOnClickListener(v -> {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < items.size() && listener != null) {
                    listener.onTrackClick(pos);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final ShapeableImageView cover;
            final TextView tag;
            final TextView duration;
            final TextView title;
            final TextView meta;

            Holder(@NonNull View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.mixCover);
                tag = itemView.findViewById(R.id.mixTag);
                duration = itemView.findViewById(R.id.mixDuration);
                title = itemView.findViewById(R.id.mixTitle);
                meta = itemView.findViewById(R.id.mixMeta);
                L10n.apply(itemView);
            }
        }
    }

    // ------------------------------------------------------------------
    // Two-column vertical playlist plaza (endless pagination)
    // ------------------------------------------------------------------

    public static class MixGridAdapter extends RecyclerView.Adapter<MixGridAdapter.Holder> {
        public interface Listener {
            void onTrackClick(int position);
        }

        private final List<Track> items = new ArrayList<>();
        private final Listener listener;
        private String playingKey = "";

        public MixGridAdapter(Listener listener) {
            this.listener = listener;
        }

        public void setItems(List<Track> tracks) {
            items.clear();
            if (tracks != null) items.addAll(tracks);
            notifyDataSetChanged();
        }

        public void appendItems(List<Track> tracks) {
            if (tracks == null || tracks.isEmpty()) return;
            int start = items.size();
            items.addAll(tracks);
            notifyItemRangeInserted(start, tracks.size());
        }

        public void setPlayback(String playingBvidOrKey) {
            String nb = playingBvidOrKey == null ? "" : playingBvidOrKey;
            if (Objects.equals(this.playingKey, nb)) return;
            this.playingKey = nb;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_discover_mix_grid, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Track t = items.get(position);
            float d = h.itemView.getResources().getDisplayMetrics().density;
            boolean active = !playingKey.isEmpty() && (playingKey.equals(t.cacheKey()) || playingKey.equals(t.bvid));
            h.title.setText(t.title);
            h.title.setTextColor(ContextCompat.getColor(h.itemView.getContext(),
                    active ? R.color.accent_text : R.color.text_primary));

            StringBuilder meta = new StringBuilder();
            if (t.author != null && !t.author.isEmpty()) meta.append(t.author).append(" · ");
            meta.append(L10n.fmt("%s播放", Formats.count(t.playCount)));
            h.meta.setText(meta.toString());
            h.duration.setText(Formats.duration(t.durationSeconds));

            GradientDrawable durBg = new GradientDrawable();
            durBg.setCornerRadius(8f * d);
            durBg.setColor(0xB31F2436);
            h.duration.setBackground(durBg);

            h.tag.setText(active ? L10n.t("正在连播") : L10n.t("连播歌单"));

            if (t.cover != null && !t.cover.isEmpty()) {
                Glide.with(h.cover).load(t.cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .transition(DrawableTransitionOptions.withCrossFade(160))
                        .into(h.cover);
            } else {
                h.cover.setImageResource(R.drawable.bg_cover_placeholder);
            }

            h.itemView.setOnClickListener(v -> {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < items.size() && listener != null) {
                    listener.onTrackClick(pos);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final ShapeableImageView cover;
            final TextView tag;
            final TextView duration;
            final TextView title;
            final TextView meta;

            Holder(@NonNull View itemView) {
                super(itemView);
                cover = itemView.findViewById(R.id.mixGridCover);
                tag = itemView.findViewById(R.id.mixGridTag);
                duration = itemView.findViewById(R.id.mixGridDuration);
                title = itemView.findViewById(R.id.mixGridTitle);
                meta = itemView.findViewById(R.id.mixGridMeta);
                L10n.apply(itemView);
            }
        }
    }
}
