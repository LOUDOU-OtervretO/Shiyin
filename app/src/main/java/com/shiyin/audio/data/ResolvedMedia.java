package com.shiyin.audio.data;

/** Result of resolving a Bilibili track: playable audio plus optional hi-res audio. */
public class ResolvedMedia {
    public AudioStream audio;
    public AudioStream hiRes;
    public long cid;
    public int durationSeconds;

    public AudioStream bestFor(MusicFormat format) {
        if (format == MusicFormat.FLAC && hiRes != null && hiRes.url != null && !hiRes.url.isEmpty()) {
            return hiRes;
        }
        return audio;
    }
}