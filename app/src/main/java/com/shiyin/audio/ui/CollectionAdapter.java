package com.shiyin.audio.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.shiyin.audio.R;
import com.shiyin.audio.data.MusicCollection;
import com.shiyin.audio.util.L10n;

import java.util.List;

/** 1.0.8: two-column grid of playlist types on the "合集" tab. */
public class CollectionAdapter extends RecyclerView.Adapter<CollectionAdapter.Holder> {
    public interface Listener {
        void onCollectionClick(int position);
    }

    private final List<MusicCollection> items;
    private final Listener listener;

    public CollectionAdapter(List<MusicCollection> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    public static GradientDrawable artworkBackground(MusicCollection item, float radiusPx) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{item.startColor, item.endColor});
        g.setCornerRadius(radiusPx);
        g.setStroke(Math.max(1, Math.round(radiusPx * 0.04f)), 0x55FFFFFF);
        return g;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_collection, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        MusicCollection item = items.get(position);
        float density = h.itemView.getResources().getDisplayMetrics().density;
        GradientDrawable bg = artworkBackground(item, 15f * density);
        h.art.setBackground(bg);
        h.symbol.setText(L10n.t(item.symbol));
        h.tag.setText(L10n.t(item.tag));
        h.title.setText(L10n.t(item.title));
        h.meta.setText(L10n.t(item.subtitle));
        h.itemView.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < items.size() && listener != null) {
                listener.onCollectionClick(pos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View art;
        final TextView symbol;
        final TextView tag;
        final TextView title;
        final TextView meta;

        Holder(@NonNull View itemView) {
            super(itemView);
            art = itemView.findViewById(R.id.collectionArt);
            symbol = itemView.findViewById(R.id.collectionSymbol);
            tag = itemView.findViewById(R.id.collectionTag);
            title = itemView.findViewById(R.id.collectionTitle);
            meta = itemView.findViewById(R.id.collectionMeta);
            L10n.apply(itemView);
        }
    }
}