package com.shiyin.audio.data;

import org.json.JSONObject;

public class DownloadItem {
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    public String id = "";
    public String bvid = "";
    public String title = "";
    public String author = "";
    public String cover = "";
    public long cid = 0L;
    public int durationSeconds = 0;
    public String format = "M4A";
    /** Page of a multi-part video (1-based); title carries the part label when > 1. */
    public int page = 1;
    public int pageCount = 0;
    public String partTitle = "";
    public String qualityLabel = "";
    public String sourceLabel = "";
    public String status = STATUS_RUNNING;
    public int progress = 0;
    public String phase = "排队中";
    public long sizeBytes = 0L;
    public String localUri = "";
    public String displayName = "";
    public String error = "";
    public long createdAt = System.currentTimeMillis();

    public static DownloadItem create(Track track, MusicFormat fmt) {
        DownloadItem item = new DownloadItem();
        item.id = track.bvid + "_" + fmt.label + "_" + System.currentTimeMillis();
        item.bvid = track.bvid;
        item.title = track.title;
        item.author = track.author;
        item.cover = track.cover;
        item.cid = track.cid;
        item.durationSeconds = track.durationSeconds;
        item.page = Math.max(1, track.page);
        item.pageCount = track.pageCount;
        item.partTitle = track.partTitle == null ? "" : track.partTitle;
        item.format = fmt.label;
        item.createdAt = System.currentTimeMillis();
        item.status = STATUS_RUNNING;
        item.phase = "排队中";
        item.progress = 0;
        return item;
    }

    public Track toTrack() {
        Track t = new Track();
        t.bvid = bvid;
        t.title = title;
        t.author = author;
        t.cover = cover;
        t.cid = cid;
        t.durationSeconds = durationSeconds;
        t.page = Math.max(1, page);
        t.pageCount = pageCount;
        t.partTitle = partTitle == null ? "" : partTitle;
        return t;
    }

    /** Title including the part label for multi-part videos. */
    public String displayTitle() {
        if (pageCount <= 1 && page <= 1) return title;
        String head = title + " · P" + Math.max(1, page);
        String part = partTitle == null ? "" : partTitle.trim();
        return part.isEmpty() || part.equals(title) ? head : head + " " + part;
    }

    public boolean isRunning() {
        return STATUS_RUNNING.equals(status);
    }

    public boolean isFailed() {
        return STATUS_FAILED.equals(status);
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("bvid", bvid);
            o.put("title", title);
            o.put("author", author);
            o.put("cover", cover);
            o.put("cid", cid);
            o.put("durationSeconds", durationSeconds);
            o.put("format", format);
            o.put("page", page);
            o.put("pageCount", pageCount);
            o.put("partTitle", partTitle);
            o.put("qualityLabel", qualityLabel);
            o.put("sourceLabel", sourceLabel);
            o.put("status", status);
            o.put("progress", progress);
            o.put("phase", phase);
            o.put("sizeBytes", sizeBytes);
            o.put("localUri", localUri);
            o.put("displayName", displayName);
            o.put("error", error);
            o.put("createdAt", createdAt);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static DownloadItem fromJson(JSONObject o) {
        DownloadItem d = new DownloadItem();
        if (o == null) return d;
        d.id = o.optString("id", "");
        d.bvid = o.optString("bvid", "");
        d.title = o.optString("title", "");
        d.author = o.optString("author", "");
        d.cover = o.optString("cover", "");
        d.cid = o.optLong("cid", 0L);
        d.durationSeconds = o.optInt("durationSeconds", 0);
        d.format = o.optString("format", "M4A");
        d.page = Math.max(1, o.optInt("page", 1));
        d.pageCount = o.optInt("pageCount", 0);
        d.partTitle = o.optString("partTitle", "");
        d.qualityLabel = o.optString("qualityLabel", "");
        d.sourceLabel = o.optString("sourceLabel", "");
        d.status = o.optString("status", STATUS_COMPLETED);
        d.progress = o.optInt("progress", 100);
        d.phase = o.optString("phase", "");
        d.sizeBytes = o.optLong("sizeBytes", 0L);
        d.localUri = o.optString("localUri", "");
        d.displayName = o.optString("displayName", "");
        d.error = o.optString("error", "");
        d.createdAt = o.optLong("createdAt", 0L);
        return d;
    }
}