package com.shiyin.audio.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Recent search keywords, newest first. Kept as a small JSON array in shared preferences. */
public final class SearchHistory {
    private static final String PREFS = "shiyin_history";
    private static final String KEY = "queries";
    public static final int MAX = 20;

    private SearchHistory() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<String> list(Context context) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(context).getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Adds (or moves) a keyword to the front. Returns true when the stored list changed. */
    public static boolean add(Context context, String keyword) {
        if (keyword == null) return false;
        String k = keyword.trim();
        if (k.isEmpty()) return false;
        List<String> items = list(context);
        items.removeIf(s -> s.equalsIgnoreCase(k));
        items.add(0, k);
        while (items.size() > MAX) items.remove(items.size() - 1);
        save(context, items);
        return true;
    }

    public static void remove(Context context, String keyword) {
        if (keyword == null) return;
        List<String> items = list(context);
        if (items.removeIf(s -> s.equalsIgnoreCase(keyword.trim()))) save(context, items);
    }

    public static void clear(Context context) {
        prefs(context).edit().remove(KEY).apply();
    }

    private static void save(Context context, List<String> items) {
        JSONArray arr = new JSONArray();
        for (String s : items) arr.put(s);
        prefs(context).edit().putString(KEY, arr.toString()).apply();
    }
}
