package com.shiyin.audio.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/** Central place for the small set of user preferences the app keeps. */
public final class Settings {
    public static final String PREFS = "shiyin_settings";

    public static final String KEY_LAST_QUERY = "last_query";
    public static final String KEY_THEME = "theme_mode";
    public static final String KEY_SAVE_TREE = "save_tree_uri";
    public static final String KEY_SAVE_TREE_LABEL = "save_tree_label";
    public static final String KEY_LAST_SEEN_VERSION = "last_seen_version";

    public static final int THEME_SYSTEM = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_DARK = 2;

    public static final String DEFAULT_FOLDER_LABEL = "Music / Shiyin（系统音乐库）";

    private Settings() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int themeMode(Context context) {
        return prefs(context).getInt(KEY_THEME, THEME_SYSTEM);
    }

    public static void setThemeMode(Context context, int mode) {
        prefs(context).edit().putInt(KEY_THEME, mode).apply();
    }

    /** Applies the saved theme to AppCompat; safe to call from Application.onCreate. */
    public static void applyTheme(Context context) {
        applyTheme(themeMode(context));
    }

    public static void applyTheme(int mode) {
        switch (mode) {
            case THEME_LIGHT:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;
            case THEME_DARK:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;
            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }
    }

    /** Persisted SAF tree uri for a custom download folder, or null for the system music library. */
    public static String saveTree(Context context) {
        String uri = prefs(context).getString(KEY_SAVE_TREE, null);
        return uri == null || uri.trim().isEmpty() ? null : uri;
    }

    public static String saveTreeLabel(Context context) {
        String label = prefs(context).getString(KEY_SAVE_TREE_LABEL, null);
        if (saveTree(context) == null) return DEFAULT_FOLDER_LABEL;
        return label == null || label.trim().isEmpty() ? "自选文件夹" : label;
    }

    public static void setSaveTree(Context context, String uri, String label) {
        prefs(context).edit()
                .putString(KEY_SAVE_TREE, uri)
                .putString(KEY_SAVE_TREE_LABEL, label)
                .apply();
    }

    public static void clearSaveTree(Context context) {
        prefs(context).edit()
                .remove(KEY_SAVE_TREE)
                .remove(KEY_SAVE_TREE_LABEL)
                .apply();
    }
}