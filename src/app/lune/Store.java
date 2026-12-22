package app.lune;

import android.content.Context;
import android.content.SharedPreferences;

/** The few stored values: ads, tabs, history and the open profile. */
final class Store {
    private Store() {
    }

    private static volatile boolean checked;

    /** Preferences stay in memory: before, every read called getApplicationContext + getSharedPreferences on the UI thread. */
    private static volatile SharedPreferences spCache;

    /** Settings read many times per second (layout, lists, downloads): they stay in memory and follow the writes made here. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> BOOLS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> NUMS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, String> STRS = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean cachedBool(Context c, String key, boolean def) {
        Boolean v = BOOLS.get(key);
        if (v != null) {
            return v;
        }
        boolean b = p(c).getBoolean(key, def);
        BOOLS.put(key, b);
        return b;
    }

    private static int cachedNum(Context c, String key, int def) {
        Integer v = NUMS.get(key);
        if (v != null) {
            return v;
        }
        int n = p(c).getInt(key, def);
        NUMS.put(key, n);
        return n;
    }

    private static String cachedStr(Context c, String key, String def) {
        String v = STRS.get(key);
        if (v != null) {
            return v;
        }
        String s = p(c).getString(key, def);
        if (s == null) {
            s = def;
        }
        STRS.put(key, s);
        return s;
    }

    static SharedPreferences prefs(Context c) {
        return p(c);
    }

    /** Scam and virus site warning, in memory: it's read on every resource of every page. */
    private static volatile int dangerOn = -1;

    static boolean dangerSites(Context c) {
        int v = dangerOn;
        if (v < 0) {
            v = p(c).getBoolean("danger", true) ? 1 : 0;
            dangerOn = v;
        }
        return v == 1;
    }

    static void dangerSites(Context c, boolean on) {
        dangerOn = on ? 1 : 0;
        p(c).edit().putBoolean("danger", on).apply();
    }

    private static SharedPreferences p(Context c) {
        SharedPreferences sp = spCache;
        if (sp == null) {
            sp = c.getApplicationContext().getSharedPreferences("lune", Context.MODE_PRIVATE);
            spCache = sp;
        }
        if (!checked) {
            // Values from old app versions may have another type and crash opening: whatever doesn't match is discarded.
            checked = true;
            String[] keys = {"ads", "dark", "tabs", "current", "pins", "profile", "hist", "use_ms", "blocked", "first", "sites", "dl", "homepic"};
            for (String k : keys) {
                try {
                    switch (k) {
                        case "ads":
                        case "dark":
                            sp.getBoolean(k, true);
                            break;
                        case "current":
                        case "profile":
                        case "homepic":
                            sp.getInt(k, 0);
                            break;
                        case "pins":
                            sp.getStringSet(k, null);
                            break;
                        case "use_ms":
                        case "blocked":
                        case "first":
                            sp.getLong(k, 0);
                            break;
                        default:
                            sp.getString(k, "");
                    }
                } catch (ClassCastException e) {
                    sp.edit().remove(k).apply();
                }
            }
        }
        return sp;
    }

    /** Read on every network request: it stays in memory instead of going to the preferences every time. */
    private static volatile int adsOn = -1;

    /** Forgets what was in memory (after restoring the default). */
    static void forget() {
        synchronized (Store.class) {
            adsOn = -1;
            dangerOn = -1;
            simpleOn = -1;
            favCache = null;
            favNormCache = null;
            favVer++;
            ruleVer++;
            autoTrCache = null;
            keepLoginsCache = null;
            histEntriesCache = null;
            dlCache = null;
            FilterLists.forgetEnabledCache();
            BOOLS.clear();
            NUMS.clear();
            STRS.clear();
        }
        Shield.invalidate();
    }

    static boolean ads(Context c) {
        int v = adsOn;
        if (v < 0) {
            v = p(c).getBoolean("ads", true) ? 1 : 0;
            adsOn = v;
        }
        return v == 1;
    }

    private static volatile int ruleVer;

    static int ruleVersion() {
        return ruleVer;
    }

    static void ads(Context c, boolean on) {
        adsOn = on ? 1 : 0;
        ruleVer++;
        p(c).edit().putBoolean("ads", on).apply();
    }

    /** Dark mode on all pages; on by default. */
    /** Each kind of line can be turned off separately. */
    /** Simple mode: no photos, no strips, no lines; just address, page and a few buttons. Ads stay blocked. */
    private static volatile int simpleOn = -1;

    static boolean simple(Context c) {
        int v = simpleOn;
        if (v < 0) {
            v = p(c).getBoolean("simple", false) ? 1 : 0;
            simpleOn = v;
        }
        return v == 1;
    }

    static void simple(Context c, boolean on) {
        simpleOn = on ? 1 : 0;
        p(c).edit().putBoolean("simple", on).apply();
    }

    /** Folder chosen for downloads (Android tree address), or empty for the Download folder. */
    static String downloadTree(Context c) {
        return cachedStr(c, "dl_tree", "");
    }

    static void setDownloadTree(Context c, String tree) {
        String v = tree == null ? "" : tree;
        STRS.put("dl_tree", v);
        p(c).edit().putString("dl_tree", v).apply();
    }

    /** Custom folder for Danbooru downloads (the padlock one), or empty for the general folder. */
    /** Custom folder for what comes from Pinterest, or empty for the general folder. */
    static String pinterestTree(Context c) {
        return cachedStr(c, "pinterest_tree", "");
    }

    static void setPinterestTree(Context c, String tree) {
        String v = tree == null ? "" : tree;
        STRS.put("pinterest_tree", v);
        p(c).edit().putString("pinterest_tree", v).apply();
    }

    static String danbooruTree(Context c) {
        return cachedStr(c, "danbooru_tree", "");
    }

    static void setDanbooruTree(Context c, String tree) {
        String v = tree == null ? "" : tree;
        STRS.put("danbooru_tree", v);
        p(c).edit().putString("danbooru_tree", v).apply();
    }

    /** Name of the nhentai .cbz: 0 ID, 1 title, 2 ID and title. */
    static int nhName(Context c) {
        return cachedNum(c, "nh_name", 0);
    }

    static void nhName(Context c, int v) {
        NUMS.put("nh_name", v);
        p(c).edit().putInt("nh_name", v).apply();
    }

    static boolean talk(Context c, String kind) {
        return !simple(c) && cachedBool(c, "talk_" + kind, false);
    }

    static void talk(Context c, String kind, boolean on) {
        BOOLS.put("talk_" + kind, on);
        p(c).edit().putBoolean("talk_" + kind, on).apply();
    }

    static int noticeStay(Context c) {
        return cachedNum(c, "dl_stay", 3);
    }

    static void noticeStay(Context c, int v) {
        NUMS.put("dl_stay", v);
        p(c).edit().putInt("dl_stay", v).apply();
    }

    /** Screen orientation lock: 0 automatic, 1 portrait, 2 landscape. */
    static int orient(Context c) {
        return Math.max(0, Math.min(2, num(c, "orient", 0)));
    }

    static void setOrient(Context c, int v) {
        setNum(c, "orient", Math.max(0, Math.min(2, v)));
    }

    /** Keys already built ("f_" + setting): reading a setting is very frequent and doesn't need concatenating on every call. */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> FLAG_KEYS = new java.util.concurrent.ConcurrentHashMap<>();

    private static String flagKey(String key) {
        String k = FLAG_KEYS.get(key);
        if (k == null) {
            k = "f_" + key;
            FLAG_KEYS.putIfAbsent(key, k);
        }
        return k;
    }

    /** Simple on/off settings, with the given default. */
    static boolean flag(Context c, String key, boolean def) {
        return cachedBool(c, flagKey(key), def);
    }

    static void setFlag(Context c, String key, boolean on) {
        String k = flagKey(key);
        BOOLS.put(k, on);
        p(c).edit().putBoolean(k, on).apply();
    }

    static String trLang(Context c) {
        return cachedStr(c, "tr_lang", "pt");
    }

    static void trLang(Context c, String v) {
        String s = v == null ? "pt" : v;
        STRS.put("tr_lang", s);
        p(c).edit().putString("tr_lang", s).apply();
    }

    private static java.util.HashSet<String> autoTrCache;

    private static java.util.HashSet<String> autoTr(Context c) {
        if (autoTrCache == null) {
            autoTrCache = new java.util.HashSet<>(p(c).getStringSet("auto_translate", new java.util.HashSet<>()));
        }
        return autoTrCache;
    }

    static synchronized java.util.Set<String> autoTranslate(Context c) {
        return new java.util.HashSet<>(autoTr(c));
    }

    static synchronized void autoTranslate(Context c, java.util.Set<String> v) {
        autoTrCache = new java.util.HashSet<>(v);
        p(c).edit().putStringSet("auto_translate", new java.util.HashSet<>(v)).apply();
    }

    /** Copies into the given collection (e.g. the screen's TreeSet) without building an intermediate HashSet. */
    static synchronized void autoTranslateInto(Context c, java.util.Collection<String> out) {
        out.addAll(autoTr(c));
    }

    /** Turns a site on/off right in the cache, without copying the whole set to change one item. */
    static synchronized void autoTranslateSet(Context c, String host, boolean on) {
        java.util.HashSet<String> s = autoTr(c);
        boolean changed = on ? s.add(host) : s.remove(host);
        if (changed) {
            p(c).edit().putStringSet("auto_translate", new java.util.HashSet<>(s)).apply();
        }
    }

    static synchronized boolean autoTranslateHas(Context c, String host) {
        return autoTr(c).contains(host);
    }

    /** Kept logins stay in memory: the settings check them and the copy to the caller is still fresh each time. */
    private static java.util.HashSet<String> keepLoginsCache;

    static synchronized java.util.Set<String> keptLogins(Context c) {
        if (keepLoginsCache == null) {
            keepLoginsCache = new java.util.HashSet<>(p(c).getStringSet("keep_logins", new java.util.HashSet<>()));
        }
        return new java.util.HashSet<>(keepLoginsCache);
    }

    static synchronized boolean keptLoginsHas(Context c, String host) {
        if (keepLoginsCache == null) {
            keepLoginsCache = new java.util.HashSet<>(p(c).getStringSet("keep_logins", new java.util.HashSet<>()));
        }
        return keepLoginsCache.contains(host);
    }

    static synchronized void keptLogins(Context c, java.util.Set<String> v) {
        keepLoginsCache = new java.util.HashSet<>(v);
        p(c).edit().putStringSet("keep_logins", new java.util.HashSet<>(v)).apply();
    }

    /** Turns one kept login on/off right in the cache (same pattern as autoTranslateSet): no copies of the set to change one item. */
    static synchronized void keptLoginsSet(Context c, String host, boolean on) {
        if (keepLoginsCache == null) {
            keepLoginsCache = new java.util.HashSet<>(p(c).getStringSet("keep_logins", new java.util.HashSet<>()));
        }
        boolean changed = on ? keepLoginsCache.add(host) : keepLoginsCache.remove(host);
        if (changed) {
            p(c).edit().putStringSet("keep_logins", new java.util.HashSet<>(keepLoginsCache)).apply();
        }
    }

    /** Photo tabs (card with the tab's image). Default: thin strip (false); the old tabmode key is only migrated. */
    static boolean tabPhoto(Context c) {
        Boolean cached = BOOLS.get("tabs_photo");
        if (cached != null) {
            return cached;
        }
        SharedPreferences sp = p(c);
        if (sp.contains("tabs_photo")) {
            return cachedBool(c, "tabs_photo", false);
        }
        sp.edit().putBoolean("tabs_photo", false).apply();
        BOOLS.put("tabs_photo", false);
        return false;
    }

    static void tabPhoto(Context c, boolean on) {
        BOOLS.put("tabs_photo", on);
        p(c).edit().putBoolean("tabs_photo", on).apply();
    }

    static int num(Context c, String key, int def) {
        return cachedNum(c, key, def);
    }

    static void setNum(Context c, String key, int v) {
        NUMS.put(key, v);
        p(c).edit().putInt(key, v).apply();
    }

    static boolean videoPreview(Context c) {
        return flag(c, "video_preview", true);
    }

    static int popDice(Context c) {
        return Math.max(0, Math.min(2, num(c, "pop_dice", 0)));
    }

    static void setPopDice(Context c, int value) {
        setNum(c, "pop_dice", value);
    }

    /** How the dice button spreads the drawn periods (see PopularRange.MIX). */
    static int popMix(Context c) {
        return Math.max(0, Math.min(PopularRange.MIX.length - 1, num(c, "pop_mix", 0)));
    }

    static void setPopMix(Context c, int value) {
        setNum(c, "pop_mix", value);
    }

    /** The site icon, if it's already in memory or on disk; otherwise null. */
    static android.graphics.Bitmap loadFavicon(Context c, String host) {
        return host == null || host.isEmpty() ? null : Favicons.peek(host);
    }

    // "theme5": the theme list started over from zero, the numbers stored before are no longer valid
    static int theme(Context c) {
        return Math.max(0, Math.min(Ui.THEME_NAMES.length - 1, cachedNum(c, "theme5", Ui.FIRST_THEME)));
    }

    static void theme(Context c, int v) {
        NUMS.put("theme5", v);
        p(c).edit().putInt("theme5", v).apply();
    }

    static boolean minis(Context c) {
        return !simple(c) && cachedBool(c, "minis", false);
    }

    static void minis(Context c, boolean on) {
        BOOLS.put("minis", on);
        p(c).edit().putBoolean("minis", on).apply();
    }

    static boolean dark(Context c) {
        // each lightness keeps its own choice: in the light theme, sites are born light
        return cachedBool(c, Ui.light() ? "dark_light" : "dark", !Ui.light());
    }

    static void dark(Context c, boolean on) {
        ruleVer++;
        BOOLS.put(Ui.light() ? "dark_light" : "dark", on);
        p(c).edit().putBoolean(Ui.light() ? "dark_light" : "dark", on).apply();
    }

    /** Tab addresses, one per line. */
    static String tabs(Context c) {
        return p(c).getString("tabs", "");
    }

    static int current(Context c) {
        return p(c).getInt("current", 0);
    }

    static void tabs(Context c, String urls, int current) {
        p(c).edit().putString("tabs", urls).putInt("current", current).apply();
    }

    /** Keys of Pinterest images already requested (to mark on the page). */
    private static java.util.HashSet<String> pinCache;
    private static volatile String pinJson;

    private static synchronized java.util.HashSet<String> pinSet(Context c) {
        if (pinCache == null) {
            pinCache = new java.util.HashSet<>(p(c).getStringSet("pins", new java.util.HashSet<>()));
        }
        return pinCache;
    }

    private static synchronized void pinSave(Context c) {
        pinJson = null;
        p(c).edit().putStringSet("pins", new java.util.HashSet<>(pinCache)).apply();
    }

    static synchronized java.util.Set<String> pins(Context c) {
        return new java.util.HashSet<>(pinSet(c));
    }

    static synchronized int pinsCount(Context c) {
        return pinSet(c).size();
    }

    /** The JSON of the keys built once and reused while nothing changes. */
    static synchronized String pinsJson(Context c) {
        String j = pinJson;
        if (j == null) {
            j = new org.json.JSONArray(pinSet(c)).toString();
            pinJson = j;
        }
        return j;
    }

    static synchronized void pinsClear(Context c) {
        pinSet(c).clear();
        pinJson = null;
        p(c).edit().remove("pins").apply();
    }

    /** Forgets an image already downloaded: it shows up as new again. */
    static synchronized void pinRemove(Context c, String key) {
        if (pinSet(c).remove(key)) {
            pinSave(c);
        }
    }

    /** Forgets several at once: a single read and a single write. */
    static synchronized void pinsForget(Context c, java.util.Collection<String> keys) {
        if (pinSet(c).removeAll(keys)) {
            pinSave(c);
        }
    }

    static void pinAdd(Context c, String key) {
        pinsAdd(c, java.util.Collections.singletonList(key));
    }

    /** Several at once: the whole list is read and written just once. */
    static synchronized void pinsAdd(Context c, java.util.List<String> keys) {
        java.util.HashSet<String> s = pinSet(c);
        if (s.size() > 20000) {
            s.clear();
        }
        if (s.addAll(keys)) {
            pinSave(c);
        }
    }

    /** Fixed home page photo; -1 draws a different one on each open. */
    static int homePic(Context c) {
        return cachedNum(c, "homepic", -1);
    }

    static void homePic(Context c, int i) {
        NUMS.put("homepic", i);
        p(c).edit().putInt("homepic", i).apply();
    }

    static int profile(Context c) {
        return cachedNum(c, "profile", -1);
    }

    static void profile(Context c, int i) {
        NUMS.put("profile", i);
        p(c).edit().putInt("profile", i).apply();
    }

    /** History/stats writes in the background, one at a time, in the order they were requested. */
    private static final java.util.concurrent.ExecutorService SAVE_IO = java.util.concurrent.Executors.newSingleThreadExecutor();

    // History: newest first, {address, title}.
    private static java.util.ArrayList<String[]> hist;
    /** Changes on every history change: the suggestions use it to reuse the lowercased text. */
    private static int histVer;

    static synchronized int historyVersion() {
        return histVer;
    }

    static synchronized java.util.List<String[]> history(Context c) {
        if (hist == null) {
            hist = new java.util.ArrayList<>();
            for (String line : p(c).getString("hist", "").split("\n")) {
                String[] a = line.split("\t", 3);
                if (a.length >= 2 && !a[0].isEmpty()) {
                    hist.add(new String[]{a[0], a[1], a.length > 2 ? a[2] : "0"});
                }
            }
        }
        return hist;
    }

    /** Pages that change without reloading (YouTube): stores the new address, unless it is already the last one. Only another "#" is not another page. */
    static synchronized void historyVisit(Context c, String url, String title) {
        java.util.List<String[]> h = history(c);
        if (!h.isEmpty() && page(h.get(0)[0]).equals(page(url))) {
            historyTitle(c, url, title);
            return;
        }
        historyAdd(c, url, title);
    }

    /** The real title sometimes arrives after the visit was stored: replaces it, only while the visit is recent. */
    static synchronized void historyTitle(Context c, String url, String title) {
        java.util.List<String[]> h = history(c);
        String t = title == null ? "" : title.replace('\t', ' ').replace('\n', ' ').trim();
        if (t.isEmpty()) {
            return;
        }
        for (int i = 0; i < Math.min(5, h.size()); i++) {
            String[] e = h.get(i);
            if (!page(e[0]).equals(page(url))) {
                continue;
            }
            long time = 0;
            try {
                time = Long.parseLong(e[2]);
            } catch (NumberFormatException ignored) {
            }
            if (!t.equals(e[1]) && System.currentTimeMillis() - time < 60_000L) {
                h.set(i, new String[]{e[0], t, e[2]});
                saveHistory(c);
            }
            return;
        }
    }

    /** The address without the "#..." part, unless the site uses it as its path. */
    private static String page(String url) {
        int at = url.indexOf('#');
        return at < 0 || url.startsWith("#/", at) || url.startsWith("#!", at) ? url : url.substring(0, at);
    }

    static synchronized void historyAdd(Context c, String url, String title) {
        java.util.List<String[]> h = history(c);
        String t = title == null ? "" : title.replace('\t', ' ').replace('\n', ' ').trim();
        for (int i = 0; i < h.size(); i++) {
            if (h.get(i)[0].equals(url)) {
                h.remove(i);
                break;
            }
        }
        h.add(0, new String[]{url, t, String.valueOf(System.currentTimeMillis())});
        while (h.size() > 300) {
            h.remove(h.size() - 1);
        }
        histVer++;
        writeHistoryAsync(c);
    }

    /** Pending history write: bursts of navigations coalesce into a single latest snapshot, serialized off the UI thread. */
    private static final Object HIST_LOCK = new Object();
    private static boolean histDirty;
    private static boolean histClearPending;
    private static boolean histWorker;

    /** Marks the history changed and wakes the single writer; called with the Store lock held. */
    private static void writeHistoryAsync(Context c) {
        final Context app = c.getApplicationContext();
        boolean start;
        synchronized (HIST_LOCK) {
            histDirty = true;
            histClearPending = false;
            start = !histWorker;
            if (start) {
                histWorker = true;
            }
        }
        if (start) {
            SAVE_IO.execute(() -> flushHistory(app));
        }
    }

    /** Runs on SAVE_IO: keeps writing while the history changes, so only the latest state reaches the preferences. */
    private static void flushHistory(Context app) {
        for (;;) {
            boolean clear = false;
            java.util.ArrayList<String[]> snap = null;
            synchronized (Store.class) {
                synchronized (HIST_LOCK) {
                    if (!histDirty && !histClearPending) {
                        histWorker = false;
                        return;
                    }
                    clear = histClearPending && !histDirty;
                    histClearPending = false;
                    if (histDirty) {
                        histDirty = false;
                        snap = new java.util.ArrayList<>(history(app));
                    }
                }
            }
            if (clear) {
                p(app).edit().remove("hist").apply();
                continue;
            }
            StringBuilder sb = new StringBuilder();
            for (String[] a : snap) {
                sb.append(a[0]).append('\t').append(a[1]).append('\t').append(a[2]).append('\n');
            }
            p(app).edit().putString("hist", sb.toString()).apply();
        }
    }

    /** Removes from history every address of this site (holding the dot on the home page). */
    static synchronized void historyForget(Context c, String host) {
        java.util.List<String[]> h = history(c);
        for (int i = h.size() - 1; i >= 0; i--) {
            if (Tab.noWww(Tab.host(h.get(i)[0])).equals(host)) {
                h.remove(i);
            }
        }
        histVer++;
        writeHistoryAsync(c);
    }

    // Favorites: only what the person chose (url \t title per line), in the order they were favorited.
    // They stay in memory: the bar, the home page and the suggestions read this all the time.
    private static java.util.List<String[]> favCache;
    /** Normalized URLs in memory: isFav stops re-normalizing every favorite on each call. */
    private static java.util.HashSet<String> favNormCache;
    private static int favVer;

    static synchronized int favVersion() {
        return favVer;
    }

    private static java.util.List<String[]> favList(Context c) {
        if (favCache == null) {
            java.util.List<String[]> out = new java.util.ArrayList<>();
            for (String l : p(c).getString("favs", "").split("\n")) {
                if (l.isEmpty()) {
                    continue;
                }
                String[] a = l.split("\t", 2);
                if (a[0].trim().isEmpty() || a[0].startsWith("about:")) {
                    continue;
                }
                out.add(new String[]{a[0], a.length > 1 ? a[1] : ""});
            }
            favCache = out;
            java.util.HashSet<String> norms = new java.util.HashSet<>(out.size() * 2);
            for (String[] f : out) {
                norms.add(norm(f[0]));
            }
            favNormCache = norms;
        }
        return favCache;
    }

    static synchronized java.util.List<String[]> favs(Context c) {
        return new java.util.ArrayList<>(favList(c));
    }

    /** Favorite count without copying the list: the size-only checks (menus, labels) paid an O(n) copy each. */
    static synchronized int favCount(Context c) {
        return favList(c).size();
    }

    private static String norm(String u) {
        String x = u == null ? "" : u.trim();
        int end = x.length();
        while (end > 0 && x.charAt(end - 1) == '/') {
            end--;
        }
        return end == x.length() ? x : x.substring(0, end);
    }

    static synchronized boolean isFav(Context c, String url) {
        favList(c);
        return favNormCache != null && favNormCache.contains(norm(url));
    }

    private static void saveFavs(Context c, java.util.List<String[]> list) {
        favCache = list;
        java.util.HashSet<String> norms = new java.util.HashSet<>(list.size() * 2);
        for (String[] f : list) {
            norms.add(norm(f[0]));
        }
        favNormCache = norms;
        favVer++;
        StringBuilder sb = new StringBuilder();
        for (String[] a : list) {
            sb.append(a[0]).append('\t').append(a[1].replace('\t', ' ').replace('\n', ' ')).append('\n');
        }
        p(c).edit().putString("favs", sb.toString()).apply();
    }

    static synchronized void favAdd(Context c, String url, String title) {
        if (isFav(c, url)) {
            return;
        }
        java.util.List<String[]> l = favList(c);
        l.add(new String[]{url, title == null ? "" : title});
        saveFavs(c, l);
    }

    /** Changes only the name; the place in the list stays the same. */
    static synchronized void favRename(Context c, String url, String title) {
        java.util.List<String[]> l = favList(c);
        for (String[] f : l) {
            if (norm(f[0]).equals(norm(url))) {
                f[1] = title;
            }
        }
        saveFavs(c, l);
    }

    static synchronized void favRemove(Context c, String url) {
        java.util.List<String[]> l = favList(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (norm(l.get(i)[0]).equals(norm(url))) {
                l.remove(i);
            }
        }
        saveFavs(c, l);
    }

    /** Deletes all favorites at once. */
    static synchronized void favsClear(Context c) {
        saveFavs(c, new java.util.ArrayList<>());
    }

    /** Download list (one line per item, fields separated by tab), kept in memory like the other settings. */
    private static volatile String dlCache;

    static String dl(Context c) {
        String v = dlCache;
        if (v != null) {
            return v;
        }
        v = p(c).getString("dl", "");
        dlCache = v;
        return v;
    }

    static void dl(Context c, String lines) {
        // The Downloader already coalesces saves to one every ~2s; this only drops the writes where the
        // serialized list is byte-identical to the last one, which still paid a full prefs rewrite each.
        if (lines != null && lines.equals(dlCache)) {
            return;
        }
        dlCache = lines;
        p(c).edit().putString("dl", lines).apply();
    }

    /** Clears the saved history (used in "clear traces"). */
    static synchronized void historyClear(Context c) {
        history(c).clear();
        histVer++;
        final Context app = c.getApplicationContext();
        boolean start;
        synchronized (HIST_LOCK) {
            histDirty = false;
            histClearPending = true;
            start = !histWorker;
            if (start) {
                histWorker = true;
            }
        }
        if (start) {
            SAVE_IO.execute(() -> flushHistory(app));
        }
    }

    // Stats: they stay in memory and go to the preferences from time to time.
    private static volatile java.util.HashMap<String, Long> sites;
    private static long useMs;
    /** Screen time per day (key yyyymmdd): host to ms, with "" for time outside any site. */
    private static final java.util.TreeMap<Integer, java.util.HashMap<String, Long>> days = new java.util.TreeMap<>();
    private static final int DAYS_KEPT = 30;
    /** Block counter: grows on every blocked resource (network thread); AtomicLong avoids synchronized on that path. */
    private static final java.util.concurrent.atomic.AtomicLong blockedN = new java.util.concurrent.atomic.AtomicLong();
    private static long first;

    private static synchronized void loadStats(Context c) {
        if (sites != null) {
            return;
        }
        SharedPreferences sp = p(c);
        useMs = sp.getLong("use_ms", 0);
        blockedN.set(sp.getLong("blocked", 0));
        first = sp.getLong("first", 0);
        if (first == 0) {
            first = System.currentTimeMillis();
            sp.edit().putLong("first", first).apply();
        }
        sites = new java.util.HashMap<>();
        for (String line : sp.getString("sites", "").split("\n")) {
            String[] a = line.split("\t");
            if (a.length == 2) {
                try {
                    sites.put(a[0], Long.parseLong(a[1]));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        for (String line : sp.getString("days", "").split("\n")) {
            String[] a = line.split("\t", -1);
            if (a.length == 3) {
                try {
                    days.computeIfAbsent(Integer.parseInt(a[0]), k -> new java.util.HashMap<>()).put(a[1], Long.parseLong(a[2]));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** Day key (yyyymmdd) for today, or for {@code ago} days before it. */
    static int dayKey(int ago) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_MONTH, -ago);
        return c.get(java.util.Calendar.YEAR) * 10000 + (c.get(java.util.Calendar.MONTH) + 1) * 100 + c.get(java.util.Calendar.DAY_OF_MONTH);
    }

    static synchronized java.util.HashMap<String, Long> day(Context c, int key) {
        loadStats(c);
        java.util.HashMap<String, Long> m = days.get(key);
        return m == null ? new java.util.HashMap<>() : new java.util.HashMap<>(m);
    }

    static synchronized long dayTotal(Context c, int key) {
        loadStats(c);
        long sum = 0;
        java.util.HashMap<String, Long> m = days.get(key);
        if (m != null) {
            for (long v : m.values()) {
                sum += v;
            }
        }
        return sum;
    }

    /** Daily goal in minutes. */
    static int screenGoal(Context c) {
        return p(c).getInt("goal_min", 180);
    }

    static void setScreenGoal(Context c, int minutes) {
        p(c).edit().putInt("goal_min", minutes).apply();
    }

    /** Adds usage time; an empty host counts only toward the total. */
    static synchronized void addUse(Context c, String host, long ms) {
        loadStats(c);
        useMs += ms;
        days.computeIfAbsent(dayKey(0), k -> new java.util.HashMap<>()).merge(host == null ? "" : host, ms, Long::sum);
        while (days.size() > DAYS_KEPT) {
            days.pollFirstEntry();
        }
        if (host != null && !host.isEmpty()) {
            Long old = sites.get(host);
            sites.put(host, (old == null ? 0 : old) + ms);
        }
    }

    static void addBlocked(Context c) {
        if (sites == null) {
            loadStats(c);
        }
        blockedN.incrementAndGet();
    }

    static synchronized long useMs(Context c) {
        loadStats(c);
        return useMs;
    }

    static long blockedTotal(Context c) {
        if (sites == null) {
            loadStats(c);
        }
        return blockedN.get();
    }

    static synchronized long firstRun(Context c) {
        loadStats(c);
        return first;
    }

    /** The sites I stayed on the most, from longest time to shortest. */
    static synchronized java.util.List<java.util.Map.Entry<String, Long>> topSites(Context c, int n) {
        loadStats(c);
        java.util.ArrayList<java.util.Map.Entry<String, Long>> all = new java.util.ArrayList<>(sites.entrySet());
        all.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        java.util.ArrayList<java.util.Map.Entry<String, Long>> out = new java.util.ArrayList<>();
        for (int i = 0; i < all.size() && i < n; i++) {
            out.add(new java.util.AbstractMap.SimpleEntry<>(all.get(i)));
        }
        return out;
    }

    static synchronized void clearSites(Context c) {
        loadStats(c);
        sites.clear();
        days.clear();
        flushStats(c);
    }

    /** Pending stats write: periodic flushes coalesce into one latest snapshot, built off the UI thread. */
    private static final Object STATS_LOCK = new Object();
    private static boolean statsDirty;
    private static boolean statsWorker;

    static synchronized void flushStats(Context c) {
        loadStats(c);
        final Context app = c.getApplicationContext();
        boolean start;
        synchronized (STATS_LOCK) {
            statsDirty = true;
            start = !statsWorker;
            if (start) {
                statsWorker = true;
            }
        }
        if (start) {
            SAVE_IO.execute(() -> flushStatsWorker(app));
        }
    }

    /** Runs on SAVE_IO: keeps writing while the stats change, so a burst of flushes becomes one snapshot. */
    private static void flushStatsWorker(Context app) {
        for (;;) {
            long u;
            long b;
            java.util.HashMap<String, Long> snap;
            StringBuilder dayLines = new StringBuilder();
            synchronized (Store.class) {
                synchronized (STATS_LOCK) {
                    if (!statsDirty) {
                        statsWorker = false;
                        return;
                    }
                    statsDirty = false;
                }
                loadStats(app);
                u = useMs;
                b = blockedN.get();
                snap = new java.util.HashMap<>(sites);
                for (java.util.Map.Entry<Integer, java.util.HashMap<String, Long>> d : days.entrySet()) {
                    for (java.util.Map.Entry<String, Long> e : d.getValue().entrySet()) {
                        dayLines.append(d.getKey()).append('\t').append(e.getKey()).append('\t').append(e.getValue()).append('\n');
                    }
                }
            }
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, Long> e : snap.entrySet()) {
                sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
            }
            p(app).edit().putLong("use_ms", u).putLong("blocked", b).putString("sites", sb.toString())
                    .putString("days", dayLines.toString()).apply();
        }
    }

    /**
     * Writes pending history and stats right away and waits (bounded) for the single writer thread,
     * so they are already in SharedPreferences when the app goes to the background.
     */
    static void flush(Context c) {
        final Context app = c.getApplicationContext();
        boolean startHist = false;
        synchronized (Store.class) {
            synchronized (HIST_LOCK) {
                if (hist != null) {
                    if (!(histClearPending && !histDirty)) {
                        histDirty = true;
                        histClearPending = false;
                    }
                    if (!histWorker) {
                        histWorker = true;
                        startHist = true;
                    }
                }
            }
        }
        if (startHist) {
            SAVE_IO.execute(() -> flushHistory(app));
        }
        flushStats(c);
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        try {
            SAVE_IO.execute(done::countDown);
            done.await(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
        }
    }

    /** Favorites and history in the format of the library copied from neonbrowse. */
    static final class Bookmark {
        String title;
        String url;
        String folder;
        String icon = "";

        Bookmark(String title, String url, String folder) {
            this.title = title;
            this.url = url;
            this.folder = folder == null || folder.isEmpty() ? "Favorites" : folder;
        }
    }

    static final class HistoryEntry {
        final String title;
        final String url;
        final long time;
        private String search;

        HistoryEntry(String title, String url, long time) {
            this.title = title;
            this.url = url;
            this.time = time;
        }

        /** q already lowercased. */
        boolean has(String q) {
            if (search == null) {
                search = (title + "\n" + url).toLowerCase(java.util.Locale.ROOT);
            }
            return search.contains(q);
        }
    }

    /** Built once per favorites version and reused: the library rebuilt every Bookmark on each render/search keystroke. */
    private static java.util.List<Bookmark> bookmarksCache;
    private static int bookmarksVer = -1;

    static synchronized java.util.List<Bookmark> bookmarks(Context c) {
        // favVer changes in saveFavs (add/rename/remove/clear/restore) and forget(), so the cache follows every mutation.
        // The Bookmark objects are shared while the version stands; callers only read them (audited: LibrarySheet rows/labels).
        // The list itself is still a fresh copy, as before.
        if (bookmarksCache == null || bookmarksVer != favVer) {
            java.util.List<Bookmark> out = new java.util.ArrayList<>();
            for (String[] f : favList(c)) {
                out.add(new Bookmark(f[1], f[0], "Favorites"));
            }
            bookmarksCache = out;
            bookmarksVer = favVer;
        }
        return new java.util.ArrayList<>(bookmarksCache);
    }

    static String bookmarkIconKey(Bookmark b) {
        return Tab.host(b.url);
    }

    static synchronized int bookmarkIndex(Context c, String url) {
        java.util.List<String[]> l = favList(c);
        for (int i = 0; i < l.size(); i++) {
            if (norm(l.get(i)[0]).equals(norm(url))) {
                return i;
            }
        }
        return -1;
    }

    static synchronized void restoreBookmark(Context c, Bookmark b, int at) {
        if (isFav(c, b.url)) {
            return;
        }
        java.util.List<String[]> l = favList(c);
        l.add(Math.max(0, Math.min(at, l.size())), new String[]{b.url, b.title == null ? "" : b.title});
        saveFavs(c, l);
    }

    static void removeBookmark(Context c, String url) {
        favRemove(c, url);
    }

    /** Entries built once per history version (same pattern as bookmarksCache): the library reopened/re-rendered
     *  re-parsed every timestamp to rebuild identical objects. Entries are read-only for callers; the list is copied. */
    private static java.util.List<HistoryEntry> histEntriesCache;
    private static int histEntriesVer = -1;

    static synchronized java.util.List<HistoryEntry> historyEntries(Context c) {
        if (histEntriesCache == null || histEntriesVer != histVer) {
            java.util.List<HistoryEntry> out = new java.util.ArrayList<>();
            for (String[] h : history(c)) {
                long t = 0;
                try {
                    t = Long.parseLong(h.length > 2 ? h[2] : "0");
                } catch (NumberFormatException ignored) {
                }
                out.add(new HistoryEntry(h[1], h[0], t));
            }
            histEntriesCache = out;
            histEntriesVer = histVer;
        }
        return new java.util.ArrayList<>(histEntriesCache);
    }

    private static void saveHistory(Context c) {
        histVer++;
        writeHistoryAsync(c);
    }

    static synchronized void removeHistory(Context c, String url) {
        java.util.List<String[]> h = history(c);
        for (int i = h.size() - 1; i >= 0; i--) {
            if (h.get(i)[0].equals(url)) {
                h.remove(i);
            }
        }
        saveHistory(c);
    }

    static synchronized void restoreHistory(Context c, HistoryEntry e) {
        java.util.List<String[]> h = history(c);
        int at = h.size();
        for (int i = 0; i < h.size(); i++) {
            long t = 0;
            try {
                t = Long.parseLong(h.get(i).length > 2 ? h.get(i)[2] : "0");
            } catch (NumberFormatException ignored) {
            }
            if (t <= e.time) {
                at = i;
                break;
            }
        }
        h.add(at, new String[]{e.url, e.title == null ? "" : e.title, String.valueOf(e.time)});
        saveHistory(c);
    }

    static synchronized void clearHistorySince(Context c, long from) {
        java.util.List<String[]> h = history(c);
        for (int i = h.size() - 1; i >= 0; i--) {
            long t = 0;
            try {
                t = Long.parseLong(h.get(i).length > 2 ? h.get(i)[2] : "0");
            } catch (NumberFormatException ignored) {
            }
            if (t >= from) {
                h.remove(i);
            }
        }
        saveHistory(c);
    }

    // ---- reading ----
    static boolean readerProgress(Context c) {
        return flag(c, "reader_progress", true);
    }

    static boolean readerSans(Context c) {
        return flag(c, "reader_sans", false);
    }

    static boolean readerPinch(Context c) {
        return flag(c, "reader_pinch", true);
    }

    static void setReaderPinch(Context c, boolean on) {
        setFlag(c, "reader_pinch", on);
    }

    static boolean readerAutoNext(Context c) {
        return flag(c, "reader_auto_next", true);
    }

    static void setReaderAutoNext(Context c, boolean on) {
        setFlag(c, "reader_auto_next", on);
    }

    static boolean readerAwake(Context c) {
        return flag(c, "reader_awake", false);
    }

    static int readerFontSize(Context c) {
        return Math.max(6, Math.min(20, num(c, "reader_font", 13)));
    }

    static void setReaderFontSize(Context c, int sp) {
        setNum(c, "reader_font", Math.max(6, Math.min(20, sp)));
    }

    static int readerTheme(Context c) {
        return Math.max(0, Math.min(ReaderOverlay.THEME_COUNT - 1, num(c, "reader_theme", 0)));
    }

    static void setReaderTheme(Context c, int t) {
        setNum(c, "reader_theme", Math.max(0, Math.min(ReaderOverlay.THEME_COUNT - 1, t)));
    }
}
