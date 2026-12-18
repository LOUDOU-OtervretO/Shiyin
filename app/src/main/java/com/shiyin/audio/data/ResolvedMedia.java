package com.shiyin.audio.data;

import java.util.ArrayList;
import java.util.List;

/** Result of resolving a Bilibili track: playable audio plus optional hi-res audio. */
public class ResolvedMedia {
    public AudioStream audio;
    public AudioStream hiRes;
    public long cid;
    public int durationSeconds;

    /**
     * Other parts of the same video (P2, P3, ...) or other episodes of the collection the
     * video belongs to. The player queues them right after the current track.
     */
    public List<Track> siblings = new ArrayList<>();

    public AudioStream bestFor(MusicFormat format) {
        // M4A "原始直取" must stay the plain stream so the remux is a pure copy;
        // every other format may transcode from the hi-res source when one exists.
        if (format != MusicFormat.M4A && hiRes != null && hiRes.url != null && !hiRes.url.isEmpty()) {
            return hiRes;
        }
        return audio;
    }
}
