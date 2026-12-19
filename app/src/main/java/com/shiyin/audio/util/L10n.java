package com.shiyin.audio.util;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight in-app localisation (1.0.4).
 *
 * <p>The whole UI is authored in Simplified Chinese; for 繁體中文 and English the translated strings
 * live in {@code assets/i18n/*.tsv} (source text → translation). Static layout texts are translated
 * by walking the view tree right after inflation, dynamic texts call {@link #t(String)} /
 * {@link #fmt(String, Object...)} at the point where they are built.
 */
public final class L10n {
    public static final int LANG_ZH_CN = 0;
    public static final int LANG_ZH_TW = 1;
    public static final int LANG_EN = 2;

    private static int current = LANG_ZH_CN;
    private static Map<String, String> dict = new HashMap<>();

    private L10n() {
    }

    /** Loads the saved language; called from Application.onCreate before any UI exists. */
    public static synchronized void init(Context context) {
        apply(context, Settings.language(context));
    }

    /** Switches the language, persists it and loads the matching dictionary. */
    public static synchronized void setLanguage(Context context, int lang) {
        Settings.setLanguage(context, lang);
        apply(context, lang);
    }

    private static void apply(Context context, int lang) {
        current = (lang == LANG_ZH_TW || lang == LANG_EN) ? lang : LANG_ZH_CN;
        Map<String, String> fresh = new HashMap<>();
        if (current != LANG_ZH_CN) {
            load(context, current == LANG_ZH_TW ? "i18n/zh_tw.tsv" : "i18n/en.tsv", fresh);
        }
        dict = fresh;
    }

    private static void load(Context context, String asset, Map<String, String> into) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(context.getAssets().open(asset), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                into.put(unescape(line.substring(0, tab)), unescape(line.substring(tab + 1)));
            }
        } catch (Exception ignored) {
            // Missing dictionary -> falls back to the original Simplified Chinese text.
        }
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == 'n') {
                    sb.append('\n');
                    i++;
                    continue;
                }
                if (n == 't') {
                    sb.append('\t');
                    i++;
                    continue;
                }
                if (n == '\\') {
                    sb.append('\\');
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public static int lang() {
        return current;
    }

    public static boolean isEnglish() {
        return current == LANG_EN;
    }

    /** Translates an exact source string; unknown strings are returned unchanged. */
    public static String t(String zh) {
        if (zh == null || current == LANG_ZH_CN) return zh;
        String v = dict.get(zh);
        return v != null ? v : zh;
    }

    /** Translates a format pattern (with %s / %d placeholders) and fills in the arguments. */
    public static String fmt(String zhPattern, Object... args) {
        String pattern = t(zhPattern);
        try {
            return String.format(Locale.ROOT, pattern, args);
        } catch (Exception e) {
            return pattern;
        }
    }

    /**
     * Download phases are stored in a canonical form such as "下载音频流 45%" or "转码 MP3 320K 12%".
     * Translates the textual prefix and keeps the trailing percentage untouched.
     */
    public static String phase(String phase) {
        if (phase == null || current == LANG_ZH_CN) return phase;
        String base = phase;
        String suffix = "";
        int sp = phase.lastIndexOf(' ');
        if (sp > 0 && phase.endsWith("%")) {
            base = phase.substring(0, sp);
            suffix = phase.substring(sp);
        }
        return t(base) + suffix;
    }

    /** Translates the static texts (text, hint, contentDescription) of an inflated view tree. */
    public static void apply(View root) {
        if (root == null || current == LANG_ZH_CN) return;
        applyRecursive(root);
    }

    private static void applyRecursive(View view) {
        if (view instanceof EditText) {
            EditText edit = (EditText) view;
            CharSequence hint = edit.getHint();
            if (hint != null) {
                String tr = dict.get(hint.toString());
                if (tr != null) edit.setHint(tr);
            }
        } else if (view instanceof TextView) {
            TextView tv = (TextView) view;
            CharSequence text = tv.getText();
            if (text != null && text.length() > 0) {
                String tr = dict.get(text.toString());
                if (tr != null) tv.setText(tr);
            }
        }
        CharSequence desc = view.getContentDescription();
        if (desc != null) {
            String tr = dict.get(desc.toString());
            if (tr != null) view.setContentDescription(tr);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyRecursive(group.getChildAt(i));
            }
        }
    }
}