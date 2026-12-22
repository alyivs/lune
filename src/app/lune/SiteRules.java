package app.lune;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Settings remembered for a single site. Stores only what differs from the general ones. */
final class SiteRules {
    static final String ADS = "ads";
    static final String DARK = "dark";
    static final String DESKTOP = "desktop";
    static final String JS = "js";
    static final String NOIMG = "noimg";
    // Pinterest
    static final String PIN_MARKS = "pin_marks";
    static final String PIN_DL = "pin_dl";
    static final String PIN_AUTO = "pin_auto";
    static final String PIN_SEARCH = "pin_search";
    static final String PIN_HOME = "pin_home";
    static final String PIN_CLEAN = "pin_clean";
    static final String PIN_AHEAD = "pin_ahead";

    static final String[] GENERAL = {ADS, DARK, DESKTOP, JS, NOIMG};
    static final String[] GENERAL_NAMES = {"no ads", "dark", "desktop mode", "JavaScript", "no images"};
    static final String[] GENERAL_ICONS = {"☂", "☾", "▭", "⌘", "▨"};
    static final String[] PINTEREST = {PIN_MARKS, PIN_DL, PIN_AUTO, PIN_SEARCH, PIN_HOME, PIN_CLEAN, PIN_AHEAD};
    static final String[] PINTEREST_NAMES = {"button on images", "download button", "auto scroll", "search button", "home button", "hide clutter", "load ahead"};
    static final String[] PINTEREST_NOTES = {"download a pin straight from the feed", "gathers the pins you scroll past", "the feed moves by itself",
            "floating, always at hand", "back to the feed in one tap", "takes sponsored pins out of the feed", "images are ready before you reach them"};
    static final String[] PINTEREST_ICONS = {"⇣", "⇩", "⇊", "⌕", "⌂", "⊘", "⇡"};
    private static final String PREF = "site_rules";

    private static JSONObject saved;
    private static volatile int ver;

    static int version() {
        return ver;
    }
    /** The ones changed in an incognito tab: valid until the last of them closes and never written to disk. */
    private static final Map<String, JSONObject> PRIVATE = new HashMap<>();

    private SiteRules() {
    }

    static synchronized void forget() {
        saved = null;
        ver++;
    }

    /** The same site on the phone and on the computer shares the settings. */
    static String siteOf(String urlOrHost) {
        if (urlOrHost == null) {
            return "";
        }
        String hit = SITE_CACHE.get(urlOrHost);
        if (hit != null) {
            return hit;
        }
        String host = urlOrHost.contains("://") ? Tab.host(urlOrHost) : urlOrHost;
        host = lower(host);
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }
        String out = host.startsWith("m.") && host.indexOf('.', 2) > 0 ? host.substring(2) : host;
        if (SITE_CACHE.size() > 2048) {
            SITE_CACHE.clear();
        }
        SITE_CACHE.put(urlOrHost, out);
        return out;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, String> SITE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Only pays for the lowercase copy when there is an uppercase letter. */
    private static String lower(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            if (Character.isUpperCase(s.charAt(i))) {
                return s.toLowerCase(java.util.Locale.ROOT);
            }
        }
        return s;
    }

    private static synchronized JSONObject saved(Context c) {
        if (saved == null) {
            try {
                saved = new JSONObject(Store.prefs(c).getString(PREF, "{}"));
            } catch (JSONException e) {
                saved = new JSONObject();
            }
        }
        return saved;
    }

    /** What applies to every site. */
    static boolean general(Context c, String key) {
        switch (key) {
            case ADS:
                return Store.ads(c);
            case DARK:
                return Store.dark(c);
            case DESKTOP:
            case NOIMG:
            case PIN_CLEAN:
                return false;
            default:
                return true;
        }
    }

    static synchronized boolean get(Context c, String urlOrHost, boolean incognito, String key) {
        String site = siteOf(urlOrHost);
        if (site.isEmpty()) {
            return general(c, key);
        }
        JSONObject own = incognito ? PRIVATE.get(site) : null;
        if (own != null && own.has(key)) {
            return own.optBoolean(key);
        }
        JSONObject rule = saved(c).optJSONObject(site);
        return rule != null && rule.has(key) ? rule.optBoolean(key) : general(c, key);
    }

    static synchronized void set(Context c, String urlOrHost, boolean incognito, String key, boolean on) {
        String site = siteOf(urlOrHost);
        if (site.isEmpty()) {
            return;
        }
        ver++;
        try {
            if (incognito) {
                PRIVATE.computeIfAbsent(site, k -> new JSONObject()).put(key, on);
                return;
            }
            JSONObject rule = saved(c).optJSONObject(site);
            if (rule == null) {
                rule = new JSONObject();
            }
            if (on == general(c, key)) {
                rule.remove(key);
            } else {
                rule.put(key, on);
            }
            if (rule.length() == 0) {
                saved(c).remove(site);
            } else {
                saved(c).put(site, rule);
            }
            save(c);
        } catch (JSONException ignored) {
        }
    }

    /** Some setting of this site differs from the general one. */
    static synchronized boolean custom(Context c, String urlOrHost, boolean incognito) {
        String site = siteOf(urlOrHost);
        return saved(c).has(site) || (incognito && PRIVATE.containsKey(site));
    }

    static synchronized void reset(Context c, String site) {
        PRIVATE.remove(site);
        saved(c).remove(site);
        ver++;
        save(c);
    }

    static synchronized void endPrivate() {
        PRIVATE.clear();
        ver++;
    }

    /** The sites with their own settings, in alphabetical order. */
    static synchronized List<String> sites(Context c) {
        List<String> out = new ArrayList<>();
        for (Iterator<String> it = saved(c).keys(); it.hasNext(); ) {
            out.add(it.next());
        }
        Collections.sort(out);
        return out;
    }

    /** "no ads · desktop mode · auto scroll off" */
    static synchronized String describe(Context c, String site) {
        JSONObject rule = saved(c).optJSONObject(site);
        StringBuilder out = new StringBuilder();
        if (rule == null) {
            return "";
        }
        for (int i = 0; i < GENERAL.length; i++) {
            if (rule.has(GENERAL[i])) {
                out.append(out.length() == 0 ? "" : " · ").append(rule.optBoolean(GENERAL[i]) ? "" : "no ").append(GENERAL_NAMES[i].replace("no ", ""));
            }
        }
        for (int i = 0; i < PINTEREST.length; i++) {
            if (rule.has(PINTEREST[i])) {
                out.append(out.length() == 0 ? "" : " · ").append(PINTEREST_NAMES[i]).append(rule.optBoolean(PINTEREST[i]) ? " on" : " off");
            }
        }
        return out.toString();
    }

    private static synchronized void save(Context c) {
        Store.prefs(c).edit().putString(PREF, saved(c).toString()).apply();
    }
}
