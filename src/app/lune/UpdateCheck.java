package app.lune;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

/** Checks the latest GitHub release and offers the APK download when it is newer than this install. */
final class UpdateCheck {
    private UpdateCheck() {
    }

    private static final String API = "https://api.github.com/repos/alyivs/lune-browser/releases/latest";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile boolean available;
    static volatile String latestTag = "";
    static volatile String apkUrl = "";
    static volatile String releaseUrl = "";
    static final java.util.List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    static void addListener(Runnable r) {
        if (!listeners.contains(r)) {
            listeners.add(r);
        }
        if (available) {
            MAIN.post(r);
        }
    }

    static void removeListener(Runnable r) {
        if (r != null) {
            listeners.remove(r);
        }
    }
    private static volatile long lastCheck;
    /** One worker for every check instead of a fresh thread per call (the check runs on menu open and on resume). */
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "update-check");
                t.setDaemon(true);
                return t;
            });

    /** At most one network check per 10 minutes; safe to call on every menu open. */
    static void check(Context c) {
        long now = System.currentTimeMillis();
        // The window test and the stamp are one step: two callers close together used to both pass and both spawn.
        synchronized (UpdateCheck.class) {
            if (now - lastCheck < 600_000) {
                return;
            }
            lastCheck = now;
        }
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try {
                byte[] data = PageFetch.fetch(API, "lune-android", null, null, 65_536, false);
                JSONObject o = new JSONObject(new String(data, java.nio.charset.StandardCharsets.UTF_8));
                String tag = o.optString("tag_name", "");
                String remote = tag.startsWith("v") ? tag.substring(1) : tag;
                String apk = "";
                JSONArray assets = o.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a != null && a.optString("name", "").endsWith(".apk")) {
                            apk = a.optString("browser_download_url", "");
                            break;
                        }
                    }
                }
                boolean newer = !remote.isEmpty() && compare(remote, localVersion(app)) > 0;
                available = newer;
                if (newer) {
                    latestTag = tag;
                    apkUrl = apk;
                    releaseUrl = o.optString("html_url", "");
                }
            } catch (Exception ignored) {
            }
            for (Runnable r : listeners) {
                MAIN.post(r);
            }
        });
    }

    static void download(MainActivity act) {
        if (apkUrl.isEmpty()) {
            if (!releaseUrl.isEmpty()) {
                act.newTabHere(releaseUrl, true);
            }
            return;
        }
        // Remember update files already finished in the list, so polling only fires for this download.
        java.util.Set<Integer> before = new java.util.HashSet<>();
        for (Downloader.Item it : Downloader.items(act)) {
            if (it.state == 1 && "lune-update.apk".equals(it.name)) {
                before.add(it.id);
            }
        }
        act.downloadApk(apkUrl, "lune-update.apk", null, releaseUrl.isEmpty() ? null : releaseUrl);
        new Thread(() -> {
            long deadline = System.currentTimeMillis() + 300_000;
            while (System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                for (Downloader.Item it : Downloader.items(act)) {
                    if ("lune-update.apk".equals(it.name) && !before.contains(it.id)) {
                        if (it.state == 2) {
                            return;
                        }
                        if (it.state == 1 && it.uri != null && !it.uri.isEmpty()) {
                            final String doneUri = it.uri, doneName = it.name, doneMime = it.mime;
                            MAIN.post(() -> {
                                if (!act.isFinishing() && !act.isDestroyed()) {
                                    Dl.openApk(act, doneUri, doneName, doneMime);
                                }
                            });
                            return;
                        }
                    }
                }
            }
        }).start();
    }

    /** The installed version never changes while the process lives: asked from the package manager once. */
    private static volatile String localVer;

    private static String localVersion(Context c) {
        String v = localVer;
        if (v != null) {
            return v;
        }
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            v = pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            v = "";
        }
        // Only a real answer is kept: a transient failure must not stick for the whole process.
        if (!v.isEmpty()) {
            localVer = v;
        }
        return v;
    }

    private static int compare(String a, String b) {
        String[] as = a.split("\\.");
        String[] bs = b.split("\\.");
        for (int i = 0; i < Math.max(as.length, bs.length); i++) {
            int ai = i < as.length ? num(as[i]) : 0;
            int bi = i < bs.length ? num(bs[i]) : 0;
            if (ai != bi) {
                return ai < bi ? -1 : 1;
            }
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (Exception e) {
            return 0;
        }
    }
}
