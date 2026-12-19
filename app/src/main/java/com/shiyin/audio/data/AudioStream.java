package com.shiyin.audio.data;

import com.shiyin.audio.util.L10n;
import java.util.Locale;

/** A resolved playable media stream. */
public class AudioStream {
    public String url = "";
    public String backupUrl = "";
    public String codec = "";
    public String mimeType = "";
    public String qualityLabel = "";
    public int qualityId = 0;
    public long bandwidth = 0L;
    public boolean direct = true;

    public String qualityText() {
        String base = qualityLabel == null || qualityLabel.isEmpty() ? L10n.t("B站音源") : L10n.t(qualityLabel);
        if (bandwidth > 0) {
            return base + " · " + Math.round(bandwidth / 1000d) + " kbps";
        }
        return base;
    }

    public String codecShort() {
        if (codec == null) return "";
        String c = codec.toLowerCase(Locale.ROOT);
        if (c.contains("flac")) return "FLAC";
        if (c.contains("ec-3") || c.contains("ac-3")) return "Dolby";
        if (c.contains("mp4a") || c.contains("aac")) return "AAC";
        if (c.contains("opus")) return "Opus";
        return codec.toUpperCase(Locale.ROOT);
    }
}