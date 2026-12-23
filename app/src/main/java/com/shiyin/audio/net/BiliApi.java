package com.shiyin.audio.net;

import com.shiyin.audio.util.L10n;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.shiyin.audio.data.AudioStream;
import com.shiyin.audio.data.ResolvedMedia;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.util.Formats;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Minimal Bilibili public web API client: video search, video detail and play URL resolution.
 * Uses the public web endpoints with browser headers and a warm-up cookie from the homepage.
 *
 * Speed notes:
 *  - the cookie warm-up runs in the background at startup instead of blocking the first request;
 *  - visible search results are pre-fetched (cid / pages / duration) so a tap goes straight to
 *    the play-url request;
 *  - multi-part videos and collections ("合集") are expanded once and cached.
 */
public final class BiliApi {
    private static final String TAG = "BiliApi";
    public static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    public interface Callback<T> {
        void onSuccess(T data);

        void onError(String message);
    }

    public static final class SearchResult {
        public final List<Track> tracks;
        public final boolean hasMore;
        public final int numPages;
        /** Extra queries such as "进击的巨人 主题曲" that contributed songs (1.0.7). */
        public final List<String> expandedTerms;

        SearchResult(List<Track> tracks, boolean hasMore, int numPages, List<String> expandedTerms) {
            this.tracks = tracks;
            this.hasMore = hasMore;
            this.numPages = numPages;
            this.expandedTerms = expandedTerms == null ? new ArrayList<>() : expandedTerms;
        }
    }

    /** Raw search page before the 1.0.7 music filter and related-query expansion. */
    private static final class RawPage {
        final List<Track> tracks;
        final boolean hasMore;
        final int numPages;

        RawPage(List<Track> tracks, boolean hasMore, int numPages) {
            this.tracks = tracks;
            this.hasMore = hasMore;
            this.numPages = numPages;
        }
    }

    /** One page ("P") of a multi-part video. */
    public static final class PageInfo {
        public final long cid;
        public final String title;
        public final int durationSeconds;
        public final int page;

        PageInfo(long cid, String title, int durationSeconds, int page) {
            this.cid = cid;
            this.title = title;
            this.durationSeconds = durationSeconds;
            this.page = page;
        }
    }

    public static final class BiliException extends Exception {
        public BiliException(String message) {
            super(message);
        }
    }

    private static BiliApi instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final CopyOnWriteArrayList<Cookie> cookies = new CopyOnWriteArrayList<>();
    private final OkHttpClient client;
    private final ConcurrentHashMap<String, List<PageInfo>> pagesByBvid = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<Track>> episodesByBvid = new ConcurrentHashMap<>();
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();
    private final AtomicInteger searchSeq = new AtomicInteger();
    private volatile boolean warmed = false;
    private volatile boolean warming = false;

    private BiliApi(Context context) {
        this.app = context.getApplicationContext();
        client = new OkHttpClient.Builder()
                .cookieJar(new CookieJar() {
                    @Override
                    public void saveFromResponse(HttpUrl url, List<Cookie> list) {
                        for (Cookie c : list) {
                            cookies.removeIf(old -> old.name().equals(c.name())
                                    && old.domain().equals(c.domain()));
                            cookies.add(c);
                        }
                    }

                    @Override
                    public List<Cookie> loadForRequest(HttpUrl url) {
                        List<Cookie> out = new ArrayList<>();
                        for (Cookie c : cookies) {
                            if (c.matches(url)) out.add(c);
                        }
                        return out;
                    }
                })
                .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .build();
    }

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new BiliApi(context);
            // Warm the session in the background; requests no longer wait for the homepage.
            instance.warmAsync();
        }
    }

    public static BiliApi get() {
        if (instance == null) throw new IllegalStateException("BiliApi not initialized");
        return instance;
    }

    private void warmAsync() {
        io.execute(() -> {
            try {
                ensureWarm();
            } catch (Exception ignored) {
            }
        });
    }

    private void ensureWarm() {
        if (warmed) return;
        synchronized (this) {
            if (warmed) return;
            warming = true;
            try {
                Request req = new Request.Builder()
                        .url("https://www.bilibili.com/")
                        .header("User-Agent", UA)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "zh-CN,zh;q=0.9")
                        .build();
                try (Response resp = client.newCall(req).execute()) {
                    ResponseBody body = resp.body();
                    if (body != null) body.string();
                }
            } catch (Exception e) {
                Log.w(TAG, "warm-up skipped: " + e.getMessage());
            } finally {
                warmed = true;
                warming = false;
            }
        }
    }

    private void resetSession() {
        cookies.clear();
        warmed = false;
        ensureWarm();
    }

    public static Map<String, String> mediaHeaders(String bvid) {
        Map<String, String> h = new HashMap<>();
        h.put("Referer", "https://www.bilibili.com/video/" + (bvid == null ? "" : bvid));
        h.put("Origin", "https://www.bilibili.com");
        h.put("User-Agent", UA);
        h.put("Accept", "*/*");
        h.put("Accept-Language", "zh-CN,zh;q=0.9");
        return h;
    }

    // ---------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------

    private static final int MIN_SONGS_BEFORE_EXPAND = 7;
    private static final int EXPAND_TARGET = 12;
    private static final String[] EXPANSION_SUFFIXES = {" 主题曲", " 歌曲"};
    private static final long EXPAND_DELAY_MS = 350L;

    /**
     * 1.0.8: searches Bilibili, keeps only rows that look like songs. Each caller (search tab,
     * single recommendations, collection detail) guards its own stale responses, so unrelated
     * pages can request in parallel without cancelling each other.
     */
    public void searchAsync(String keyword, int page, Callback<SearchResult> callback) {
        io.execute(() -> {
            try {
                SearchResult result = searchInternal(keyword, page, -1, FILTER_SONG);
                main.post(() -> callback.onSuccess(result));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    /**
     * 1.0.8: stricter search used by "单曲" recommendation channels and "合集" details, where
     * every row should look like an actual song rather than a clip, skit or compilation.
     */
    public void searchRecommendationAsync(String keyword, int page, Callback<SearchResult> callback) {
        io.execute(() -> {
            try {
                SearchResult result = searchInternal(keyword, page, -1, FILTER_RECOMMEND);
                main.post(() -> callback.onSuccess(result));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    /** 1.0.8.1: long "one video, many songs" compilations for the 连播合集 collections. */
    public void searchCompilationsAsync(String keyword, int page, Callback<SearchResult> callback) {
        io.execute(() -> {
            try {
                SearchResult result = searchInternal(keyword, page, -1, FILTER_COMPILATION);
                main.post(() -> callback.onSuccess(result));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    /** 1.0.8: Bilibili music ranking (rid=3) filtered down to rows that look like single songs. */
    public void rankingAsync(Callback<List<Track>> callback) {
        io.execute(() -> {
            try {
                List<Track> list = fetchMusicRanking();
                main.post(() -> callback.onSuccess(list));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    private List<Track> fetchMusicRanking() throws IOException, BiliException {
        if (!warmed && !warming) ensureWarm();
        JSONObject root = getApiJson(
                "https://api.bilibili.com/x/web-interface/ranking/v2?rid=3&type=all",
                "https://www.bilibili.com/v/popular/rank/all");
        int code = root.optInt("code", -1);
        if (code != 0) {
            if (code == -412) {
                resetSession();
                root = getApiJson(
                        "https://api.bilibili.com/x/web-interface/ranking/v2?rid=3&type=all",
                        "https://www.bilibili.com/v/popular/rank/all");
                code = root.optInt("code", -1);
            }
            if (code != 0) throw new BiliException(friendlyCode(code, root.optString("message", "")));
        }
        JSONObject data = root.optJSONObject("data");
        JSONArray arr = data == null ? null : data.optJSONArray("list");
        List<Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String bvid = o.optString("bvid", "");
            if (bvid.isEmpty() || !seen.add(bvid)) continue;
            Track t = new Track();
            t.bvid = bvid;
            t.title = Formats.cleanTitle(o.optString("title", ""));
            JSONObject owner = o.optJSONObject("owner");
            t.author = owner == null ? "" : owner.optString("name", "");
            t.cover = Formats.normalizeCover(o.optString("pic", ""));
            t.durationSeconds = o.optInt("duration", 0);
            JSONObject stat = o.optJSONObject("stat");
            t.playCount = stat == null ? 0L : stat.optLong("view", 0L);
            t.category = o.optString("tname", "");
            t.tags = o.optString("desc", "");
            if (!MusicFilter.looksLikeSongRecommendation(t.title, t.category, t.tags,
                    t.durationSeconds, t.playCount)) {
                continue;
            }
            out.add(t);
        }
        return out;
    }

    public SearchResult search(String keyword, int page) throws IOException, BiliException {
        return searchInternal(keyword, page, -1);
    }

    /**
     * 1.0.7: searches Bilibili, keeps only rows that look like songs, and - when the first page
     * yields too few songs - retries up to two related queries ("主题曲" / "歌曲") on page 1.
     * Related queries are sequential and only merge new bvids; a rate-limit or network failure
     * during expansion never discards the primary results.
     */
    private static final int FILTER_SONG = 0;
    private static final int FILTER_RECOMMEND = 1;
    private static final int FILTER_COMPILATION = 2;

    private SearchResult searchInternal(String keyword, int page, int seq)
            throws IOException, BiliException {
        return searchInternal(keyword, page, seq, FILTER_SONG);
    }

    private SearchResult searchInternal(String keyword, int page, int seq, int filterMode)
            throws IOException, BiliException {
        final int safePage = Math.max(1, page);
        final String kw = keyword == null ? "" : keyword.trim();
        RawPage primary = fetchSearchPage(kw, safePage);
        List<Track> songs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        addFiltered(songs, seen, primary.tracks, filterMode);

        List<String> expandedTerms = new ArrayList<>();
        if (filterMode != FILTER_COMPILATION
                && safePage == 1 && songs.size() < MIN_SONGS_BEFORE_EXPAND && !hasMusicSuffix(kw)) {
            for (String suffix : EXPANSION_SUFFIXES) {
                if (songs.size() >= EXPAND_TARGET) break;
                if (seq >= 0 && seq != searchSeq.get()) break;
                if (kw.toLowerCase(Locale.ROOT).endsWith(suffix.trim().toLowerCase(Locale.ROOT))) continue;
                String term = kw + suffix;
                try {
                    Thread.sleep(EXPAND_DELAY_MS);
                    if (seq >= 0 && seq != searchSeq.get()) break;
                    RawPage extra = fetchSearchPage(term, 1);
                    int before = songs.size();
                    addFiltered(songs, seen, extra.tracks, filterMode);
                    if (songs.size() > before) expandedTerms.add(term);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    Log.w(TAG, "related search failed: " + term + " -> " + e.getMessage());
                    break;
                }
            }
        }

        int numPages = Math.max(primary.numPages, safePage);
        boolean hasMore = primary.hasMore && !songs.isEmpty();
        return new SearchResult(songs, hasMore, numPages, expandedTerms);
    }

    private RawPage fetchSearchPage(String keyword, int page) throws IOException, BiliException {
        if (!warmed && !warming) ensureWarm();
        HttpUrl url = HttpUrl.parse("https://api.bilibili.com/x/web-interface/search/type");
        if (url == null) throw new BiliException(L10n.t("接口地址无效"));
        HttpUrl built = url.newBuilder()
                .addQueryParameter("search_type", "video")
                .addQueryParameter("keyword", keyword)
                .addQueryParameter("page", String.valueOf(Math.max(1, page)))
                .addQueryParameter("page_size", "30")
                .build();

        JSONObject root = getSearchJson(built, keyword);
        int code = root.optInt("code", -1);
        if (code != 0) {
            // 412 / anti-bot is surfaced by HTTP status; -412 can also appear as a business code
            if (code == -412) {
                resetSession();
                root = getSearchJson(built, keyword);
                code = root.optInt("code", -1);
            }
        }
        if (code != 0) {
            throw new BiliException(friendlyCode(code, root.optString("message", "")));
        }

        JSONObject data = root.optJSONObject("data");
        List<Track> tracks = new ArrayList<>();
        if (data != null) {
            JSONArray arr = data.optJSONArray("result");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String bvid = o.optString("bvid", "");
                    if (bvid.isEmpty()) continue;
                    Track t = new Track();
                    t.bvid = bvid;
                    t.title = Formats.cleanTitle(o.optString("title", ""));
                    t.author = o.optString("author", "");
                    t.cover = Formats.normalizeCover(o.optString("pic", ""));
                    t.durationSeconds = Formats.parseDuration(o.optString("duration", "0"));
                    t.playCount = optLong(o.opt("play"));
                    t.category = o.optString("typename", "");
                    t.tags = Formats.cleanTitle(o.optString("tag", ""));
                    tracks.add(t);
                }
            }
        }
        int numPages = data == null ? 1 : data.optInt("numPages", page);
        boolean hasMore = data != null && tracks.size() > 0 && page < numPages;
        return new RawPage(tracks, hasMore, numPages);
    }

    private static void addFiltered(List<Track> out, Set<String> seen, List<Track> raw, int filterMode) {
        if (raw == null) return;
        for (Track t : raw) {
            if (t == null || t.bvid == null || t.bvid.isEmpty() || seen.contains(t.bvid)) continue;
            boolean keep;
            if (filterMode == FILTER_COMPILATION) {
                keep = MusicFilter.looksLikeCompilation(t.title, t.category, t.tags,
                        t.durationSeconds, t.playCount);
            } else if (filterMode == FILTER_RECOMMEND) {
                keep = MusicFilter.looksLikeSongRecommendation(t.title, t.category, t.tags,
                        t.durationSeconds, t.playCount);
            } else {
                keep = MusicFilter.looksLikeSong(t.title, t.category, t.tags,
                        t.durationSeconds, t.playCount);
            }
            if (!keep) {
                continue;
            }
            seen.add(t.bvid);
            out.add(t);
        }
    }

    /** Queries that already mention a song context shouldn't be expanded into "... 主题曲 歌曲". */
    private static boolean hasMusicSuffix(String kw) {
        String q = kw.toLowerCase(Locale.ROOT);
        return q.contains("主题曲") || q.contains("片尾曲") || q.contains("插曲") || q.contains("ost")
                || q.contains("bgm") || q.contains("歌曲") || q.contains("音乐") || q.contains("歌单")
                || q.contains("合集") || q.contains("原声") || q.contains("mv");
    }

    private JSONObject getSearchJson(HttpUrl url, String keyword) throws IOException, BiliException {
        for (int attempt = 0; attempt < 2; attempt++) {
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Referer", "https://search.bilibili.com/all?keyword=" + headerEncode(keyword))
                    .header("Origin", "https://www.bilibili.com")
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .build();
            try (Response resp = client.newCall(req).execute()) {
                ResponseBody body = resp.body();
                String text = body == null ? "" : body.string();
                if (resp.code() == 412 || (resp.code() == 200 && text.trim().startsWith("<"))) {
                    warmed = false;
                    if (attempt == 0) {
                        resetSession();
                        continue;
                    }
                    throw new BiliException(L10n.t("B站搜索接口暂时限制了访问，请稍后再试"));
                }
                if (!resp.isSuccessful()) {
                    throw new BiliException(L10n.fmt("B站搜索接口请求失败（HTTP %d）", resp.code()));
                }
                try {
                    return new JSONObject(text);
                } catch (Exception e) {
                    throw new BiliException(L10n.t("B站返回了无法解析的数据，请稍后再试"));
                }
            }
        }
        throw new BiliException(L10n.t("B站搜索接口暂时限制了访问，请稍后再试"));
    }

    private long optLong(Object v) {
        if (v == null) return 0L;
        if (v instanceof Number) return ((Number) v).longValue();
        try {
            return Long.parseLong(String.valueOf(v));
        } catch (Exception e) {
            return 0L;
        }
    }

    // ---------------------------------------------------------------------
    // 1.0.9: resolve a pasted Bilibili link / share text / BV number into a Track
    // ---------------------------------------------------------------------

    private static final Pattern BVID_PATTERN = Pattern.compile("(?i)BV[0-9A-Za-z]{10}");
    private static final Pattern AID_PATTERN = Pattern.compile("(?i)/video/av(\\d+)");
    private static final Pattern URL_PATTERN = Pattern.compile("(?i)https?://[^\\s\"'<>]+");
    private static final Pattern JSON_BVID_PATTERN =
            Pattern.compile("(?i)\"bvid\"\\s*:\\s*\"(BV[0-9A-Za-z]{10})\"");
    private static final Pattern PAGE_PATTERN = Pattern.compile("(?i)(?:[?&]|^)p=(\\d+)");

    /** Resolves a Bilibili video URL, short link, share text or bare BV number on a worker thread. */
    public void resolveLinkAsync(String input, Callback<Track> callback) {
        io.execute(() -> {
            try {
                Track track = resolveLink(input);
                main.post(() -> callback.onSuccess(track));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    /** Accepts full URLs, b23.tv short links, copied share text and bare BV / av numbers. */
    public Track resolveLink(String rawInput) throws IOException, BiliException {
        String input = rawInput == null ? "" : rawInput.trim();
        if (input.isEmpty()) throw new BiliException(L10n.t("请先粘贴 B 站视频链接或 BV 号"));

        int pageHint = extractPage(input);
        String bvid = extractBvid(input);
        String aid = "";
        if (bvid.isEmpty()) {
            Matcher am = AID_PATTERN.matcher(input);
            if (am.find()) aid = am.group(1);
        }
        if (bvid.isEmpty() && aid.isEmpty()) {
            String url = extractUrl(input);
            if (!url.isEmpty()) {
                if (!url.toLowerCase(Locale.ROOT).startsWith("http://")
                        && !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
                    url = "https://" + url;
                }
                Request req = new Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "zh-CN,zh;q=0.9")
                        .build();
                try (Response resp = client.newCall(req).execute()) {
                    String finalUrl = resp.request().url().toString();
                    bvid = extractBvid(finalUrl);
                    if (pageHint <= 0) pageHint = extractPage(finalUrl);
                    if (bvid.isEmpty()) {
                        Matcher am = AID_PATTERN.matcher(finalUrl);
                        if (am.find()) aid = am.group(1);
                    }
                    if (bvid.isEmpty() && aid.isEmpty() && resp.body() != null) {
                        String body = resp.peekBody(128 * 1024).string();
                        Matcher jm = JSON_BVID_PATTERN.matcher(body);
                        if (jm.find()) bvid = jm.group(1);
                    }
                }
            }
        }
        if (bvid.isEmpty() && aid.isEmpty()) {
            throw new BiliException(L10n.t("没有识别到 B 站视频链接或 BV 号"));
        }

        JSONObject data = fetchViewQuery(bvid.isEmpty() ? ("aid=" + aid) : ("bvid=" + enc(bvid)), bvid);
        String resolvedBvid = data.optString("bvid", bvid).trim();
        if (resolvedBvid.isEmpty()) throw new BiliException(L10n.t("没有找到该视频的详情"));

        Track track = new Track();
        track.bvid = resolvedBvid;
        track.title = Formats.cleanTitle(data.optString("title", ""));
        JSONObject owner = data.optJSONObject("owner");
        if (owner != null) track.author = owner.optString("name", "").trim();
        track.cover = Formats.normalizeCover(data.optString("pic", ""));
        track.durationSeconds = data.optInt("duration", 0);
        track.page = pageHint > 0 ? pageHint : 1;
        applyView(track, data);
        if (track.title.isEmpty()) track.title = L10n.t("未命名视频");
        return track;
    }

    private static String extractBvid(String text) {
        if (text == null) return "";
        Matcher m = BVID_PATTERN.matcher(text);
        return m.find() ? m.group() : "";
    }

    private static String extractUrl(String text) {
        if (text == null) return "";
        Matcher m = URL_PATTERN.matcher(text);
        String url = m.find() ? m.group() : "";
        if (url.isEmpty()) {
            Matcher bare = Pattern.compile("(?i)(?:b23\\.tv|bili2233\\.cn|(?:www\\.|m\\.)?bilibili\\.com)/[^\\s\"'<>]+")
                    .matcher(text);
            if (bare.find()) return bare.group();
        }
        while (!url.isEmpty() && ".,;!?)]}，。；！？）】".indexOf(url.charAt(url.length() - 1)) >= 0) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private static int extractPage(String text) {
        if (text == null) return 0;
        Matcher m = PAGE_PATTERN.matcher(text);
        if (!m.find()) return 0;
        try {
            return Math.max(0, Integer.parseInt(m.group(1)));
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------------
    // Video detail: pages, duration, collection ("合集") - fetched once per video
    // ---------------------------------------------------------------------

    /**
     * Background pre-fetch of the video detail so a later tap resolves with one request only.
     * Safe to call repeatedly for the same video; duplicate calls are ignored.
     */
    public void prefetchAsync(Track track) {
        prefetchAsync(track, null);
    }

    /**
     * Background pre-fetch of the video detail so a later tap resolves with one request only.
     * Safe to call repeatedly for the same video; duplicate calls are ignored. {@code onDone}
     * (optional) runs on the main thread once the track has its page count / duration filled in.
     */
    public void prefetchAsync(Track track, Runnable onDone) {
        if (track == null || track.bvid == null || track.bvid.isEmpty()) return;
        if (track.isLocal()) return;
        if (pagesByBvid.containsKey(track.bvid) && track.pageCount > 0) return;
        if (!inFlight.add("view:" + track.bvid)) return;
        io.execute(() -> {
            try {
                JSONObject data = fetchView(track.bvid);
                applyView(track, data);
                if (onDone != null) main.post(onDone);
            } catch (Exception e) {
                Log.d(TAG, "prefetch skipped for " + track.bvid + ": " + e.getMessage());
            } finally {
                inFlight.remove("view:" + track.bvid);
            }
        });
    }

    /** Applies the detail JSON to the track: cid of its page, duration, page list, collection. */
    private void applyView(Track track, JSONObject data) {
        if (track == null || data == null) return;
        String bvid = track.bvid == null ? "" : track.bvid;

        JSONArray pages = data.optJSONArray("pages");
        List<PageInfo> infos = new ArrayList<>();
        if (pages != null) {
            for (int i = 0; i < pages.length(); i++) {
                JSONObject p = pages.optJSONObject(i);
                if (p == null) continue;
                long cid = p.optLong("cid", 0L);
                if (cid <= 0L) continue;
                infos.add(new PageInfo(cid, Formats.cleanTitle(p.optString("part", "")),
                        p.optInt("duration", 0), p.optInt("page", i + 1)));
            }
        }
        if (infos.isEmpty() && data.optLong("cid", 0L) > 0L) {
            infos.add(new PageInfo(data.optLong("cid", 0L), "", data.optInt("duration", 0), 1));
        }
        if (!bvid.isEmpty()) pagesByBvid.put(bvid, infos);

        int pageCount = Math.max(1, infos.size());
        int wantPage = Math.max(1, Math.min(track.page > 0 ? track.page : 1, pageCount));
        PageInfo chosen = null;
        for (PageInfo pi : infos) {
            if (pi.page == wantPage) {
                chosen = pi;
                break;
            }
        }
        if (chosen == null && !infos.isEmpty()) chosen = infos.get(wantPage - 1);

        track.page = wantPage;
        track.pageCount = pageCount;
        if (chosen != null) {
            if (chosen.cid > 0L) track.cid = chosen.cid;
            if (!chosen.title.isEmpty()) track.partTitle = chosen.title;
            if (chosen.durationSeconds > 0) track.durationSeconds = chosen.durationSeconds;
        }
        if (track.durationSeconds <= 0) track.durationSeconds = data.optInt("duration", 0);

        // Collection ("合集") the video belongs to: queue the other episodes after it.
        List<Track> episodes = parseEpisodes(data.optJSONObject("ugc_season"));
        if (!episodes.isEmpty() && !bvid.isEmpty()) episodesByBvid.put(bvid, episodes);
    }

    private List<Track> parseEpisodes(JSONObject season) {
        List<Track> out = new ArrayList<>();
        if (season == null) return out;
        JSONArray sections = season.optJSONArray("sections");
        if (sections == null) return out;
        for (int s = 0; s < sections.length(); s++) {
            JSONArray eps = sections.optJSONObject(s) == null ? null
                    : sections.optJSONObject(s).optJSONArray("episodes");
            if (eps == null) continue;
            for (int i = 0; i < eps.length(); i++) {
                JSONObject ep = eps.optJSONObject(i);
                if (ep == null) continue;
                Track t = new Track();
                t.bvid = ep.optString("bvid", "");
                t.cid = ep.optLong("cid", 0L);
                JSONObject arc = ep.optJSONObject("arc");
                String epTitle = Formats.cleanTitle(ep.optString("title", ""));
                String arcTitle = arc == null ? "" : Formats.cleanTitle(arc.optString("title", ""));
                t.title = !epTitle.isEmpty() ? epTitle : arcTitle;
                if (t.title.isEmpty()) continue;
                if (t.bvid.isEmpty()) continue;
                if (arc != null) {
                    t.author = arc.optString("author", "").trim();
                    JSONObject author = arc.optJSONObject("author");
                    if (author != null && !author.optString("name", "").isEmpty()) {
                        t.author = author.optString("name", "").trim();
                    }
                    t.cover = Formats.normalizeCover(arc.optString("pic", ""));
                    t.durationSeconds = arc.optInt("duration", 0);
                    JSONObject stat = arc.optJSONObject("stat");
                    if (stat != null) t.playCount = stat.optLong("view", 0L);
                }
                t.page = 1;
                t.pageCount = 1;
                out.add(t);
            }
        }
        return out;
    }

    private JSONObject fetchView(String bvid) throws IOException, BiliException {
        return fetchViewQuery("bvid=" + enc(bvid), bvid);
    }

    private JSONObject fetchViewQuery(String query, String bvid) throws IOException, BiliException {
        JSONObject root = getApiJson("https://api.bilibili.com/x/web-interface/view?" + query,
                "https://www.bilibili.com/video/" + (bvid == null ? "" : bvid));
        int code = root.optInt("code", -1);
        if (code != 0) {
            throw new BiliException(friendlyCode(code, root.optString("message", "")));
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) throw new BiliException(L10n.t("没有找到该视频的详情"));
        return data;
    }

    // ---------------------------------------------------------------------
    // Resolve playable media
    // ---------------------------------------------------------------------

    public void resolveAsync(Track track, Callback<ResolvedMedia> callback) {
        io.execute(() -> {
            try {
                ResolvedMedia media = resolve(track);
                main.post(() -> callback.onSuccess(media));
            } catch (Throwable e) {
                main.post(() -> callback.onError(messageOf(e)));
            }
        });
    }

    public ResolvedMedia resolve(Track track) throws IOException, BiliException {
        if (!warmed && !warming) ensureWarm();
        boolean needDetail = track.cid <= 0L || track.page > 1 || (track.pageCount <= 0 && track.page <= 1);
        if (needDetail) {
            List<PageInfo> cachedPages = pagesByBvid.get(track.bvid);
            if (cachedPages != null && !cachedPages.isEmpty()) {
                applyView(track, minimalView(cachedPages));
            } else {
                applyView(track, fetchView(track.bvid));
            }
        }
        if (track.cid <= 0L) throw new BiliException(L10n.t("该视频没有可播放的音轨"));

        int duration = track.durationSeconds;
        ResolvedMedia media = requestPlayUrl(track.bvid, track.cid, duration);
        if (media.durationSeconds > 0) track.durationSeconds = media.durationSeconds;
        media.cid = track.cid;
        media.siblings = siblingsOf(track);
        return media;
    }

    /** Rebuilds a detail-like object from cached pages so a multi-part track can be re-applied. */
    private JSONObject minimalView(List<PageInfo> pages) {
        JSONObject data = new JSONObject();
        JSONArray arr = new JSONArray();
        try {
            for (PageInfo p : pages) {
                JSONObject o = new JSONObject();
                o.put("cid", p.cid);
                o.put("part", p.title);
                o.put("duration", p.durationSeconds);
                o.put("page", p.page);
                arr.put(o);
            }
            data.put("pages", arr);
        } catch (Exception ignored) {
        }
        return data;
    }

    /**
     * Other pages of a multi-part video, or the remaining episodes of the collection.
     * Siblings carry cid already so the player can resolve them with a single request.
     */
    private List<Track> siblingsOf(Track track) {
        List<Track> out = new ArrayList<>();
        List<PageInfo> pages = pagesByBvid.get(track.bvid);
        if (pages != null && pages.size() > 1) {
            for (PageInfo p : pages) {
                if (p.page == track.page) continue;
                Track t = Track.fromJson(track.toJson());
                t.cid = p.cid;
                t.page = p.page;
                t.pageCount = pages.size();
                t.partTitle = p.title;
                t.durationSeconds = p.durationSeconds > 0 ? p.durationSeconds : track.durationSeconds;
                t.expanded = true;
                out.add(t);
            }
            return out;
        }
        List<Track> episodes = episodesByBvid.get(track.bvid);
        if (episodes != null) {
            for (Track ep : episodes) {
                if (ep.bvid.equals(track.bvid)) continue;
                Track copy = Track.fromJson(ep.toJson());
                copy.expanded = true;
                out.add(copy);
            }
        }
        return out;
    }

    private ResolvedMedia requestPlayUrl(String bvid, long cid, int duration)
            throws IOException, BiliException {
        String url = "https://api.bilibili.com/x/player/playurl?bvid=" + enc(bvid)
                + "&cid=" + cid + "&fnval=4048&fourk=1&qn=127&try_look=1";
        JSONObject root = getApiJson(url, "https://www.bilibili.com/video/" + bvid);
        int code = root.optInt("code", -1);
        if (code != 0) {
            throw new BiliException(friendlyCode(code, root.optString("message", "")));
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) throw new BiliException(L10n.t("没有获取到可播放的音频流"));

        ResolvedMedia result = new ResolvedMedia();
        result.cid = cid;
        result.durationSeconds = duration > 0 ? duration : data.optInt("timelength", 0) / 1000;

        JSONObject dash = data.optJSONObject("dash");
        if (dash != null) {
            AudioStream best = selectBestAudio(dash.optJSONArray("audio"));
            if (best != null) {
                result.audio = best;
                result.hiRes = parseHiRes(dash.optJSONObject("flac"));
                return result;
            }
        }

        // No separate audio stream: download the combined video stream and extract audio via FFmpeg.
        result.audio = requestFallbackVideo(bvid, cid);
        return result;
    }

    /** Combined video+audio stream (fnval=1), used for playback fallback and audio extraction. */
    public AudioStream requestFallbackVideo(String bvid, long cid) throws IOException, BiliException {
        String url = "https://api.bilibili.com/x/player/playurl?bvid=" + enc(bvid)
                + "&cid=" + cid + "&qn=64&fnval=1&platform=html5&high_quality=1";
        JSONObject root = getApiJson(url, "https://www.bilibili.com/video/" + bvid);
        int code = root.optInt("code", -1);
        if (code != 0) {
            throw new BiliException(friendlyCode(code, root.optString("message", "")));
        }
        JSONObject data = root.optJSONObject("data");
        JSONArray durls = data == null ? null : data.optJSONArray("durl");
        if (durls == null || durls.length() == 0) throw new BiliException(L10n.t("没有找到可下载的视频流"));
        JSONObject first = durls.optJSONObject(0);
        if (first == null) throw new BiliException(L10n.t("没有找到可下载的视频流"));
        AudioStream s = new AudioStream();
        s.url = Formats.normalizeUrl(first.optString("url", ""));
        s.backupUrl = firstString(first.optJSONArray("backup_url"));
        s.codec = "video+audio";
        s.mimeType = "video/mp4";
        s.qualityLabel = "视频合并流";
        s.direct = false;
        if (s.url.isEmpty()) throw new BiliException(L10n.t("没有找到可下载的视频地址"));
        return s;
    }

    private AudioStream selectBestAudio(JSONArray audios) {
        if (audios == null) return null;
        AudioStream best = null;
        double bestScore = -1;
        for (int i = 0; i < audios.length(); i++) {
            JSONObject o = audios.optJSONObject(i);
            if (o == null) continue;
            AudioStream s = parseAudioStream(o, null);
            if (s == null || s.url.isEmpty()) continue;
            String c = s.codec == null ? "" : s.codec.toLowerCase(Locale.ROOT);
            double score = s.bandwidth;
            if (c.contains("mp4a")) score += 1.0e12;
            else if (c.contains("opus")) score += 2.0e11;
            else if (c.contains("flac")) score += 8.0e11;
            else if (c.contains("ec-3") || c.contains("ac-3")) score += 1.0e10;
            if (score > bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    private AudioStream parseHiRes(JSONObject flac) {
        if (flac == null) return null;
        JSONObject audio = flac.optJSONObject("audio");
        if (audio == null) return null;
        AudioStream s = parseAudioStream(audio, "Hi-Res 无损");
        if (s == null || s.url.isEmpty()) return null;
        if (s.codec == null || s.codec.isEmpty()) s.codec = "fLaC";
        s.mimeType = "audio/flac";
        return s;
    }

    private AudioStream parseAudioStream(JSONObject o, String labelOverride) {
        String base = o.optString("baseUrl", "");
        if (base.isEmpty()) base = o.optString("base_url", "");
        base = Formats.normalizeUrl(base);
        if (base.isEmpty()) return null;
        AudioStream s = new AudioStream();
        s.url = base;
        s.backupUrl = firstString(o.optJSONArray("backupUrl"));
        if (s.backupUrl.isEmpty()) s.backupUrl = firstString(o.optJSONArray("backup_url"));
        s.codec = o.optString("codecs", "");
        s.mimeType = o.optString("mimeType", "audio/mp4");
        s.bandwidth = o.optLong("bandwidth", 0L);
        s.qualityId = o.optInt("id", 0);
        s.qualityLabel = labelOverride != null ? labelOverride : labelForQuality(s.qualityId, s.bandwidth, s.codec);
        s.direct = true;
        return s;
    }

    private String labelForQuality(int id, long bandwidth, String codec) {
        switch (id) {
            case 30216:
                return "64K 标准";
            case 30232:
                return "132K 较高";
            case 30280:
                return "192K 高品质";
            case 30250:
                return "杜比全景声";
            case 30251:
            case 30252:
                return "Hi-Res 无损";
            default:
                String c = codec == null ? "" : codec.toLowerCase(Locale.ROOT);
                if (c.contains("flac")) return "FLAC 无损";
                if (bandwidth > 0) return Math.round(bandwidth / 1000d) + "K 音频";
                return "B站音源";
        }
    }

    private String firstString(JSONArray arr) {
        if (arr == null) return "";
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "");
            if (v != null && !v.isEmpty()) return Formats.normalizeUrl(v);
        }
        return "";
    }

    private JSONObject getApiJson(String url, String referer) throws IOException, BiliException {
        for (int attempt = 0; attempt < 2; attempt++) {
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Referer", referer)
                    .header("Origin", "https://www.bilibili.com")
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .build();
            try (Response resp = client.newCall(req).execute()) {
                ResponseBody body = resp.body();
                String text = body == null ? "" : body.string();
                if (resp.code() == 412) {
                    if (attempt == 0) {
                        resetSession();
                        continue;
                    }
                    throw new BiliException(L10n.t("B站接口暂时限制了访问，请稍后再试"));
                }
                if (!resp.isSuccessful()) {
                    throw new BiliException(L10n.fmt("B站接口请求失败（HTTP %d）", resp.code()));
                }
                try {
                    return new JSONObject(text);
                } catch (Exception e) {
                    throw new BiliException(L10n.t("B站返回了无法解析的数据，请稍后再试"));
                }
            }
        }
        throw new BiliException(L10n.t("B站接口暂时限制了访问，请稍后再试"));
    }

    private static String enc(String s) {
        return s == null ? "" : s;
    }

    /** HTTP header values must be ASCII; non-ASCII keywords (e.g. Chinese) are percent-encoded. */
    private static String headerEncode(String s) {
        if (s == null) return "";
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private static String friendlyCode(int code, String msg) {
        switch (code) {
            case -404:
            case -400:
            case 62002:
            case 62004:
                return L10n.t("视频不存在、已失效或暂不可见");
            case -403:
            case 62012:
                return L10n.t("该视频暂时无法访问（可能为充电专属或地区限制）");
            case -10403:
                return L10n.t("该音源需要登录或大会员权限，暂时无法获取");
            case 87007:
            case 87008:
                return L10n.t("该视频为充电专属或付费内容，无法获取音频");
            default:
                String m = msg == null ? "" : msg.trim();
                if (!m.isEmpty()) return L10n.fmt("B站接口提示：%s", m);
                return L10n.fmt("B站接口返回错误（%s）", String.valueOf(code));
        }
    }

    public static String messageOf(Throwable e) {
        if (e instanceof BiliException) {
            String m = e.getMessage();
            return m == null || m.isEmpty() ? L10n.t("操作失败，请稍后重试") : m;
        }
        if (e instanceof UnknownHostException) return L10n.t("网络不可用，请检查网络连接");
        if (e instanceof SocketTimeoutException) return L10n.t("请求超时，请检查网络后重试");
        if (e instanceof IOException) return L10n.t("网络请求失败，请检查网络后重试");
        String m = e.getMessage();
        return m == null || m.isEmpty() ? L10n.t("操作失败，请稍后重试") : m;
    }
}
