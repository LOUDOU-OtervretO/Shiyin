package com.shiyin.audio.data;

import org.json.JSONObject;

/** A Bilibili video used as a music track, or a downloaded local audio file. */
public class Track {
    public String bvid = "";
    public String title = "";
    public String author = "";
    public String cover = "";
    public long cid = 0L;
    public int durationSeconds = 0;
    public long playCount = 0L;

    /** Non-empty when this track is a downloaded local file. */
    public String localUri = "";
    public String localFormat = "";

    public boolean isLocal() {
        return localUri != null && !localUri.isEmpty();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("bvid", bvid);
            o.put("title", title);
            o.put("author", author);
            o.put("cover", cover);
            o.put("cid", cid);
            o.put("durationSeconds", durationSeconds);
            o.put("playCount", playCount);
            o.put("localUri", localUri);
            o.put("localFormat", localFormat);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Track fromJson(JSONObject o) {
        Track t = new Track();
        if (o == null) return t;
        t.bvid = o.optString("bvid", "");
        t.title = o.optString("title", "");
        t.author = o.optString("author", "");
        t.cover = o.optString("cover", "");
        t.cid = o.optLong("cid", 0L);
        t.durationSeconds = o.optInt("durationSeconds", 0);
        t.playCount = o.optLong("playCount", 0L);
        t.localUri = o.optString("localUri", "");
        t.localFormat = o.optString("localFormat", "");
        return t;
    }
}