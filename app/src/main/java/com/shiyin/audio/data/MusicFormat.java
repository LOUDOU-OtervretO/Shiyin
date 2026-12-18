package com.shiyin.audio.data;

public enum MusicFormat {
    M4A("M4A", "m4a", "audio/mp4", "原始直取", "直接保存 B 站最高码率音频流，速度最快，无需转码"),
    MP3("MP3", "mp3", "audio/mpeg", "MP3 320K", "内置 libmp3lame 编码，兼容性最好，适合车载与剪辑"),
    FLAC("FLAC", "flac", "audio/flac", "FLAC 无损封装", "内置 FLAC 编码器；若源为 AAC 则为转换封装，不增加真实细节");

    public final String label;
    public final String extension;
    public final String mime;
    public final String title;
    public final String desc;

    MusicFormat(String label, String extension, String mime, String title, String desc) {
        this.label = label;
        this.extension = extension;
        this.mime = mime;
        this.title = title;
        this.desc = desc;
    }

    public static MusicFormat fromLabel(String label) {
        if (label == null) return M4A;
        for (MusicFormat f : values()) {
            if (f.label.equalsIgnoreCase(label)) return f;
        }
        return M4A;
    }
}