package com.shiyin.audio.data;

import com.shiyin.audio.R;

/** Every audio format the in-app FFmpeg encoder can produce. */
public enum MusicFormat {
    M4A("M4A", "m4a", "audio/mp4", "M4A · 原始直取", "直接保存 B 站最高码率音频流，最快、不转码", "M4A",
            R.color.fmt_m4a, R.color.fmt_m4a_bg),
    MP3("MP3", "mp3", "audio/mpeg", "MP3 · 320K", "LAME 编码，兼容性最好，适合车载与剪辑", "MP3-320K",
            R.color.fmt_mp3, R.color.fmt_mp3_bg),
    FLAC("FLAC", "flac", "audio/flac", "FLAC · 无损封装", "内置 FLAC 编码器；AAC 音源转码不增加真实细节", "FLAC",
            R.color.fmt_flac, R.color.fmt_flac_bg),
    WAV("WAV", "wav", "audio/x-wav", "WAV · PCM 16bit", "无压缩波形，体积最大，适合后期剪辑", "WAV",
            R.color.fmt_wav, R.color.fmt_wav_bg);

    public final String label;
    public final String extension;
    public final String mime;
    public final String title;
    public final String desc;
    /** Short tag used in the saved file name, e.g. "[MP3-320K]". */
    public final String fileTag;
    public final int textColorRes;
    public final int bgColorRes;

    MusicFormat(String label, String extension, String mime, String title, String desc, String fileTag,
                int textColorRes, int bgColorRes) {
        this.label = label;
        this.extension = extension;
        this.mime = mime;
        this.title = title;
        this.desc = desc;
        this.fileTag = fileTag;
        this.textColorRes = textColorRes;
        this.bgColorRes = bgColorRes;
    }

    public static MusicFormat fromLabel(String label) {
        if (label == null) return M4A;
        for (MusicFormat f : values()) {
            if (f.label.equalsIgnoreCase(label)) return f;
        }
        return M4A;
    }
}
