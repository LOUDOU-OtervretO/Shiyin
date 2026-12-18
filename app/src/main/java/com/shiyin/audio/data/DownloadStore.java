package com.shiyin.audio.data;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory active queue + persisted completed downloads. All state mutations are synchronized;
 * listener callbacks are dispatched on the main thread.
 */
public final class DownloadStore {
    public interface Listener {
        void onDownloadsChanged();
    }

    private static final String PREFS = "shiyin_downloads";
    private static final String KEY_COMPLETED = "completed_v1";

    private static DownloadStore instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<DownloadItem> completed = new ArrayList<>();
    private final LinkedHashMap<String, DownloadItem> active = new LinkedHashMap<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private DownloadStore(Context context) {
        this.app = context.getApplicationContext();
        load();
    }

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new DownloadStore(context.getApplicationContext());
        }
    }

    public static DownloadStore get() {
        if (instance == null) throw new IllegalStateException("DownloadStore not initialized");
        return instance;
    }

    private void load() {
        synchronized (this) {
            try {
                String raw = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_COMPLETED, "[]");
                JSONArray arr = new JSONArray(raw);
                completed.clear();
                for (int i = 0; i < arr.length(); i++) {
                    DownloadItem item = DownloadItem.fromJson(arr.optJSONObject(i));
                    if (!item.id.isEmpty() && !item.localUri.isEmpty()) completed.add(item);
                }
            } catch (Exception e) {
                completed.clear();
            }
        }
    }

    private void saveLocked() {
        try {
            JSONArray arr = new JSONArray();
            for (DownloadItem item : completed) arr.put(item.toJson());
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_COMPLETED, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void addListener(Listener l) {
        if (l != null) listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(() -> {
            for (Listener l : listeners) l.onDownloadsChanged();
        });
    }

    /** Inserts or replaces a snapshot of an active task (also used for progress and failed states). */
    public void putActive(DownloadItem item) {
        if (item == null) return;
        // Store an immutable snapshot: the worker thread keeps mutating its own instance,
        // while the UI thread reads stable copies through getActive()/findActive().
        DownloadItem copy = DownloadItem.fromJson(item.toJson());
        synchronized (this) {
            active.put(copy.id, copy);
        }
        notifyChanged();
    }

    public void removeActive(String id) {
        if (id == null) return;
        synchronized (this) {
            active.remove(id);
        }
        notifyChanged();
    }

    public DownloadItem findActive(String id) {
        synchronized (this) {
            return active.get(id);
        }
    }

    /** Moves a task from the active map into the persisted "My downloads" list. */
    public void finishActive(DownloadItem item) {
        if (item == null) return;
        synchronized (this) {
            active.remove(item.id);
            completed.removeIf(old -> old.id.equals(item.id));
            completed.add(0, item);
            saveLocked();
        }
        notifyChanged();
    }

    public List<DownloadItem> getActive() {
        synchronized (this) {
            return new ArrayList<>(active.values());
        }
    }

    public List<DownloadItem> getCompleted() {
        synchronized (this) {
            return new ArrayList<>(completed);
        }
    }

    public boolean hasDisplayName(String name) {
        synchronized (this) {
            for (DownloadItem d : completed) {
                if (name.equalsIgnoreCase(d.displayName)) return true;
            }
            return false;
        }
    }

    public void removeCompleted(String id) {
        DownloadItem removed = null;
        synchronized (this) {
            for (int i = 0; i < completed.size(); i++) {
                if (completed.get(i).id.equals(id)) {
                    removed = completed.remove(i);
                    break;
                }
            }
            saveLocked();
        }
        if (removed != null) deletePhysicalFile(removed);
        notifyChanged();
    }

    private void deletePhysicalFile(DownloadItem item) {
        try {
            Uri uri = Uri.parse(item.localUri);
            if ("content".equals(uri.getScheme())) {
                app.getContentResolver().delete(uri, null, null);
            } else if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                File f = new File(uri.getPath());
                if (f.exists()) //noinspection ResultOfMethodCallIgnored
                    f.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public Map<String, DownloadItem> snapshotMap() {
        synchronized (this) {
            return new LinkedHashMap<>(active);
        }
    }
}