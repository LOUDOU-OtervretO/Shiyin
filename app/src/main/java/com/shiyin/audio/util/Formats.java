package com.shiyin.audio.util;

import android.text.Html;

import java.util.Locale;

public final class Formats {
    private Formats() {}

    public static int parseDuration(String value) {
        if (value == null) return 0;
        value = value.trim();
        if (value.isEmpty()) return 0;
        try {
            if (value.contains(":")) {
                String[] parts = value.split(":");
                int seconds = 0;
                for (String p : parts) {
                    seconds = seconds * 60 + Integer.parseInt(p.trim());
                }
                return seconds;
            }
            return Integer.parseInt(value);
        } catch (Exception e) {
            return 0;
        }
    }

    public static String duration(int seconds) {
        if (seconds < 0) seconds = 0;
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        if (h > 0) return String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.CHINA, "%d:%02d", m, s);
    }

    public static String timeMs(long ms) {
        return duration((int) Math.max(0, ms / 1000));
    }

    public static String count(long n) {
        if (n >= 100_000_000L) {
            return trimZero(String.format(Locale.CHINA, "%.1f", n / 100_000_000d)) + L10n.t("亿");
        }
        if (n >= 10_000L) {
            return trimZero(String.format(Locale.CHINA, "%.1f", n / 10_000d)) + L10n.t("万");
        }
        return String.valueOf(n);
    }

    private static String trimZero(String s) {
        if (s.endsWith(".0")) return s.substring(0, s.length() - 2);
        return s;
    }

    public static String bytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024d;
        if (kb < 1024) return String.format(Locale.CHINA, "%.0f KB", kb);
        double mb = kb / 1024d;
        if (mb < 1024) return String.format(Locale.CHINA, "%.1f MB", mb);
        return String.format(Locale.CHINA, "%.2f GB", mb / 1024d);
    }

    /** Strips Bilibili search highlight tags and HTML entities from a video title. */
    public static String cleanTitle(String raw) {
        if (raw == null) return "";
        String s;
        try {
            s = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString();
        } catch (Exception e) {
            s = raw.replaceAll("<[^>]+>", "");
        }
        s = s.replace('\u200b', ' ').replace('\u00a0', ' ');
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    public static String sanitizeFileName(String name) {
        if (name == null) return "audio";
        String s = name.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", " ")
                .replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^[. ]+|[. ]+$", "");
        if (s.isEmpty()) s = "audio";
        if (s.length() > 70) {
            s = s.substring(0, 70).trim();
        }
        return s;
    }

    public static String normalizeCover(String pic) {
        if (pic == null) return "";
        String p = pic.trim();
        if (p.startsWith("//")) return "https:" + p;
        if (p.startsWith("http://")) return "https://" + p.substring(7);
        return p;
    }

    public static String normalizeUrl(String url) {
        if (url == null) return "";
        String u = url.trim();
        if (u.startsWith("//")) return "https:" + u;
        if (u.startsWith("http://")) return "https://" + u.substring(7);
        return u;
    }
}