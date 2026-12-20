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

    /** Search metadata (1.0.7): Bilibili category name and comma separated tags. */
    public String category = "";
    public String tags = "";

    /** Multi-part video ("多P"): 1-based page number, 0 means "not resolved yet". */
    public int page = 1;
    public int pageCount = 0;
    public String partTitle = "";

    /** Non-empty when this track is a downloaded local file. */
    public String localUri = "";
    public String localFormat = "";

    /** Runtime only: true once the other pages / episodes of this video were queued. */
    public transient boolean expanded = false;

    public boolean isLocal() {
        return localUri != null && !localUri.isEmpty();
    }

    public boolean isMultiPart() {
        return pageCount > 1;
    }

    /** Short badge shown next to the title, e.g. "P2/5". Empty for single-part videos. */
    public String partBadge() {
        if (!isMultiPart()) return "";
        return "P" + Math.max(1, page) + "/" + pageCount;
    }

    /** Title used in the player, notifications and the queue. */
    public String displayTitle() {
        if (!isMultiPart()) return title;
        String part = partTitle == null ? "" : partTitle.trim();
        // The page marker goes first: player titles are ellipsized after two lines, and a suffix
        // would be cut off on long titles.
        String head = "P" + Math.max(1, page) + "/" + pageCount + " · " + title;
        return part.isEmpty() || part.equals(title) || title.contains(part) ? head : head + " " + part;
    }

    /** Key that identifies this exact page of a video. */
    public String cacheKey() {
        return bvid + "#" + Math.max(1, page);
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
            o.put("page", page);
            o.put("pageCount", pageCount);
            o.put("partTitle", partTitle);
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
        t.page = Math.max(1, o.optInt("page", 1));
        t.pageCount = o.optInt("pageCount", 0);
        t.partTitle = o.optString("partTitle", "");
        t.localUri = o.optString("localUri", "");
        t.localFormat = o.optString("localFormat", "");
        return t;
    }
}
