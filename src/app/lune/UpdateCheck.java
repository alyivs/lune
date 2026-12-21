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

    private static final String API = "https://api.github.com/repos/alyivs/lune/releases/latest";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile boolean available;
    static volatile String latestTag = "";
    static volatile String apkUrl = "";
    static volatile String releaseUrl = "";
    static volatile Runnable onChecked;
    private static volatile long lastCheck;

    /** At most one network check per 10 minutes; safe to call on every menu open. */
    static void check(Context c) {
        long now = System.currentTimeMillis();
        if (now - lastCheck < 600_000) {
            return;
        }
        lastCheck = now;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                byte[] data = PageFetch.fetch(API, "lune-android", null, null, 65_536, true);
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
            Runnable r = onChecked;
            if (r != null) {
                MAIN.post(r);
            }
        }).start();
    }

    static void download(MainActivity act) {
        if (!apkUrl.isEmpty()) {
            final String url = apkUrl;
            final String ref = releaseUrl.isEmpty() ? null : releaseUrl;
            act.sassyConfirm("⇣", "Update lune browser?",
                    "Version " + latestTag + " is ready. Download it now?", "Update", "Cancel",
                    () -> act.download(url, "lune-update.apk", null, null, ref));
        } else if (!releaseUrl.isEmpty()) {
            act.newTabHere(releaseUrl, true);
        }
    }

    private static String localVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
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
