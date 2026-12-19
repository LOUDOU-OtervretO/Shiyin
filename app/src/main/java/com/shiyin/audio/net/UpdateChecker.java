package com.shiyin.audio.net;

import com.shiyin.audio.util.L10n;
import android.os.Handler;
import android.os.Looper;

import com.shiyin.audio.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Checks the GitHub repository for a newer release.
 *
 * <p>Primary source: the "latest release" REST endpoint. If that is unreachable or rate limited
 * (anonymous GitHub API allows 60 requests per hour per IP), it falls back to the plain
 * {@code update.json} file kept in the repository root.
 */
public final class UpdateChecker {
    public static final String OWNER = BuildConfig.GITHUB_OWNER;
    public static final String REPO = BuildConfig.GITHUB_REPO;
    public static final String REPO_URL = "https://github.com/" + OWNER + "/" + REPO;

    private static final String API_URL =
            "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    private static final String RAW_URL =
            "https://raw.githubusercontent.com/" + OWNER + "/" + REPO + "/main/update.json";
    private static final String USER_AGENT = "Shiyin/" + BuildConfig.VERSION_NAME;

    public interface Callback {
        /** Either {@code result} or {@code error} is non-null, never both. */
        void onResult(Result result, String error);
    }

    public static final class Result {
        public final String latestVersion;
        public final boolean hasUpdate;
        public final String notes;
        public final String pageUrl;
        public final String apkUrl;

        Result(String latestVersion, boolean hasUpdate, String notes, String pageUrl, String apkUrl) {
            this.latestVersion = latestVersion;
            this.hasUpdate = hasUpdate;
            this.notes = notes;
            this.pageUrl = pageUrl;
            this.apkUrl = apkUrl;
        }
    }

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateChecker() {
    }

    public static void check(Callback callback) {
        if (OWNER == null || OWNER.isEmpty() || REPO == null || REPO.isEmpty()) {
            MAIN.post(() -> callback.onResult(null, L10n.t("尚未配置更新仓库地址")));
            return;
        }
        new Thread(() -> {
            Result result = null;
            String error = null;
            try {
                result = fetchFromApi();
            } catch (Exception e) {
                error = friendly(e);
            }
            if (result == null) {
                try {
                    result = fetchFromRaw();
                    error = null;
                } catch (Exception e) {
                    if (error == null) error = friendly(e);
                }
            }
            final Result finalResult = result;
            final String finalError = result != null ? null : error;
            MAIN.post(() -> callback.onResult(finalResult, finalError));
        }, "update-check").start();
    }

    private static Result fetchFromApi() throws Exception {
        String body = get(API_URL, "application/vnd.github+json");
        JSONObject json = new JSONObject(body);
        String tag = json.optString("tag_name", "");
        if (tag.isEmpty()) throw new IllegalStateException(L10n.t("返回数据缺少版本号"));
        String notes = json.optString("body", "");
        String pageUrl = json.optString("html_url", REPO_URL + "/releases");
        String apkUrl = null;
        JSONArray assets = json.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                if (name.toLowerCase().endsWith(".apk")) {
                    apkUrl = asset.optString("browser_download_url", null);
                    break;
                }
            }
        }
        return build(tag, notes, pageUrl, apkUrl);
    }

    private static Result fetchFromRaw() throws Exception {
        String body = get(RAW_URL, "application/json");
        JSONObject json = new JSONObject(body);
        String version = json.optString("version", "");
        if (version.isEmpty()) throw new IllegalStateException(L10n.t("update.json 缺少 version"));
        String notes = json.optString("notes", "");
        String pageUrl = json.optString("page", REPO_URL + "/releases");
        String apk = json.optString("apk", "");
        return build(version, notes, pageUrl, apk.isEmpty() ? null : apk);
    }

    private static Result build(String rawVersion, String notes, String pageUrl, String apkUrl) {
        String latest = normalize(rawVersion);
        boolean newer = compare(latest, normalize(BuildConfig.VERSION_NAME)) > 0;
        return new Result(latest, newer, notes, pageUrl, apkUrl);
    }

    private static String get(String url, String accept) throws Exception {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", accept)
                .build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IllegalStateException("HTTP " + response.code());
            }
            return response.body().string();
        }
    }

    private static String normalize(String version) {
        String v = version == null ? "" : version.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        int cut = v.indexOf('-');
        if (cut > 0) v = v.substring(0, cut);
        return v;
    }

    /** Numeric, segment by segment comparison — "1.0.10" is newer than "1.0.9". */
    public static int compare(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int x = i < a.length ? parseInt(a[i]) : 0;
            int y = i < b.length ? parseInt(b[i]) : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String friendly(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isEmpty()) message = e.getClass().getSimpleName();
        if (message.contains("Unable to resolve host") || message.contains("Failed to connect")) {
            return L10n.t("网络不可用，请检查网络或代理设置");
        }
        if (message.contains("HTTP 404")) return L10n.t("仓库或 Release 还不存在");
        if (message.contains("HTTP 403")) return L10n.t("GitHub 接口访问受限，请稍后再试");
        return L10n.fmt("检测失败：%s", message);
    }
}