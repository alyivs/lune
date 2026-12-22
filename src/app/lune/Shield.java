package app.lune;

import android.content.Context;
import android.webkit.WebSettings;

import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;
import androidx.webkit.WebViewMediaIntegrityApiStatusConfig;

import java.util.Collections;

/** The shield: the privacy and security protections, each with its own switch and a master "maximum protection". */
final class Shield {
    static final String THIRD = "sh_third", HTTPS = "sh_https", MIXED = "sh_mixed", REFERRER = "sh_ref", GPC = "sh_gpc",
            WEBRTC = "sh_rtc", WEBGL = "sh_gl", WIPE = "sh_wipe", HIST = "sh_hist", SECURE = "sh_secure", LOCK = "sh_lock",
            FINGER = "sh_finger", NAME = "sh_name", CONSENT = "sh_consent", LAN = "sh_lan",
            PING = "sh_ping", SENSOR = "sh_sensor", PERM = "sh_perm", RECENT = "sh_recent";

    static final String[] KEYS = {REFERRER, GPC, THIRD, HTTPS, MIXED, WEBRTC, WEBGL, WIPE, HIST, SECURE, LOCK, FINGER, NAME, CONSENT, LAN,
            PING, SENSOR, PERM, RECENT};
    /** Icon, name and what it does, in the order of KEYS. */
    static final String[][] TEXTS = {
            {"i:link", "hide where I came from", "sites don't see the page you were on before"},
            {"i:eye", "ask not to sell my data", "sends the do-not-sell signal to every site"},
            {"i:cookie", "block third-party cookies", "ad companies can't follow you between sites"},
            {"i:lock", "always try https", "uses the encrypted address when there is one"},
            {"!", "block insecure content", "nothing unencrypted inside a secure page"},
            {"i:globe", "hide my IP in calls", "video calls in the browser may stop working"},
            {"i:grid", "turn off WebGL", "3D maps and games stop working"},
            {"❁", "forget cookies on exit", "signs you out of every site"},
            {"i:clock", "forget history on exit", "the list starts empty every time"},
            {"◐", "protect incognito tabs", "no screenshots while one is open"},
            {"i:key", "lock the browser", "opens with fingerprint or password"},
            {"i:spark", "shuffle my fingerprint", "your device looks different every time"},
            {"i:trash", "clean the tab's name", "a hiding place some sites use to track you"},
            {"i:cookie", "refuse cookie notices", "says no and closes them for you"},
            {"i:home", "protect my home network", "sites can't look for devices on your Wi-Fi"},
            {"i:bell", "block background pings", "sites can't report your clicks or when you leave"},
            {"i:sliders", "block motion sensors", "sites can't read how the phone moves"},
            {"⊘", "refuse camera, mic and location", "says no without asking you"},
            {"i:tabs", "hide in recent apps", "the preview of open pages stays blank"}};
    /** The ones "maximum protection" does NOT turn on by itself: they break too much or require the device to have a password. */
    private static final java.util.Set<String> SOFT = new java.util.HashSet<>(java.util.Arrays.asList(WEBRTC, WEBGL, LOCK, WIPE, HIST, FINGER, LAN, PERM, RECENT));

    private Shield() {
    }

    /** Each one's default: only what almost never gets in the way starts on. */
    private static boolean def(String key) {
        return key.equals(MIXED) || key.equals(SECURE) || key.equals(REFERRER) || key.equals(GPC)
                || key.equals(NAME) || key.equals(CONSENT);
    }

    private static volatile int onMask = -1;

    /** Position of each setting in KEYS: direct lookup instead of scanning the list on every query. */
    private static final java.util.Map<String, Integer> KEY_INDEX = new java.util.HashMap<>();

    static {
        for (int i = 0; i < KEYS.length; i++) {
            KEY_INDEX.put(KEYS[i], i);
        }
    }

    private static int keyIndex(String key) {
        Integer idx = KEY_INDEX.get(key);
        return idx == null ? -1 : idx;
    }

    static boolean on(Context c, String key) {
        int idx = keyIndex(key);
        if (idx < 0) {
            return Store.flag(c, key, def(key));
        }
        int m = onMask;
        if (m < 0) {
            m = 0;
            for (int i = 0; i < KEYS.length; i++) {
                if (Store.flag(c, KEYS[i], def(KEYS[i]))) {
                    m |= 1 << i;
                }
            }
            onMask = m;
        }
        return (m & (1 << idx)) != 0;
    }

    static void set(Context c, String key, boolean on) {
        Store.setFlag(c, key, on);
        int idx = keyIndex(key);
        int m = onMask;
        if (m >= 0 && idx >= 0) {
            onMask = on ? (m | (1 << idx)) : (m & ~(1 << idx));
        }
        cachedScript = null;
    }

    static int count(Context c) {
        int n = 0;
        for (String k : KEYS) {
            if (on(c, k)) {
                n++;
            }
        }
        return n;
    }

    static final String[] LEVELS = {"loose", "light", "strong", "max"};
    /** These are the person's choice (they wipe data or lock the app): the levels don't touch them. */
    private static final java.util.Set<String> OWN = new java.util.HashSet<>(java.util.Arrays.asList(LOCK, WIPE, HIST, RECENT));

    /** What each level turns on: nothing, the factory default, everything that doesn't break sites, everything. */
    private static boolean inLevel(String key, int level) {
        return level == 3 || level == 2 && !SOFT.contains(key) || level == 1 && def(key);
    }

    /** The level the shield is at; -1 if the person mixed it their own way. */
    static int level(Context c) {
        for (int l = 0; l < LEVELS.length; l++) {
            boolean same = true;
            for (String k : KEYS) {
                same &= OWN.contains(k) || on(c, k) == inLevel(k, l);
            }
            if (same) {
                return l;
            }
        }
        return -1;
    }

    static void setLevel(Context c, int level) {
        for (String k : KEYS) {
            if (!OWN.contains(k)) {
                set(c, k, inLevel(k, level));
            }
        }
    }

    /** Turns everything off or on (the heavy ones stay out when turning on, and are turned on by hand). */
    static void all(Context c, boolean on, boolean everything) {
        for (String k : KEYS) {
            if (!on) {
                set(c, k, false);
            } else if (everything || !SOFT.contains(k)) {
                set(c, k, true);
            }
        }
    }

    static final String[] ZONES = {"", "UTC", "America/Sao_Paulo", "America/New_York", "America/Los_Angeles", "Europe/London", "Europe/Paris", "Asia/Dubai", "Asia/Tokyo", "Australia/Sydney"};
    static final String[] ZONE_NAMES = {"off", "global (UTC)", "São Paulo", "New York", "Los Angeles", "London", "Paris", "Dubai", "Tokyo", "Sydney"};

    /** Time zone the sites see: position in ZONES; 0 is the device's own. */
    static int zone(Context c) {
        return Math.max(0, Math.min(ZONES.length - 1, Store.num(c, "fake_zone", 0)));
    }

    static void setZone(Context c, int which) {
        Store.setNum(c, "fake_zone", which);
        invalidate();
    }

    /** The same value while the app is open: changing it on every read would give the trick away. */
    private static final int SEED = new java.security.SecureRandom().nextInt();
    /** The assembled script is cached: it used to be rebuilt on every woken tab and every opened page. */
    private static String cachedScript;

    static synchronized void invalidate() {
        cachedScript = null;
        onMask = -1;
    }

    /** What gets injected into the page on open (empty if none of the JavaScript-running protections are on). */
    static synchronized String script(Context c) {
        if (cachedScript == null) {
            cachedScript = build(c);
        }
        return cachedScript;
    }

    private static String build(Context c) {
        StringBuilder s = new StringBuilder();
        if (on(c, GPC)) {
            s.append("try{Object.defineProperty(Navigator.prototype,'globalPrivacyControl',{get:function(){return true;},configurable:true,enumerable:true});")
                    .append("Object.defineProperty(Navigator.prototype,'doNotTrack',{get:function(){return '1';},configurable:true});}catch(e){}");
        }
        if (on(c, WEBGL)) {
            s.append("try{var g=HTMLCanvasElement.prototype.getContext;HTMLCanvasElement.prototype.getContext=function(t){if(/webgl/i.test(t))return null;return g.apply(this,arguments);};}catch(e){}");
        }
        String own = s.length() == 0 ? "" : "(function(){if(window.__lunesh)return;window.__lunesh=1;try{" + s + "}catch(e){}})();";
        return own
                + (on(c, WEBRTC) ? GuardScripts.WEBRTC_JS : "")
                + (on(c, LAN) ? GuardScripts.LAN_JS : "")
                + (on(c, FINGER) ? (GuardScripts.FINGERPRINT_JS + GuardScripts.MORE_JS).replace("__SEED__", Integer.toString(SEED)) : "")
                + (on(c, PING) ? GuardScripts.PING_JS : "")
                + (on(c, SENSOR) ? GuardScripts.SENSOR_JS : "")
                + (on(c, NAME) ? GuardScripts.NAME_JS : "")
                + (on(c, REFERRER) ? GuardScripts.REFERRER_JS : "")
                + (zone(c) > 0 ? GuardScripts.ZONE_JS.replace("__ZONE__", ZONES[zone(c)]) : "")
                + (on(c, CONSENT) ? GuardScripts.CONSENT_JS : "");
    }

    private static int hideMask = -1;
    private static volatile WebViewMediaIntegrityApiStatusConfig mediaConfig;

    /** The WebView tells every site which app this is; a browser shouldn't. */
    static void hideApp(WebSettings s) {
        if (hideMask < 0) {
            int m = 0;
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                m |= 1;
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEBVIEW_MEDIA_INTEGRITY_API_STATUS)) {
                m |= 2;
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ATTRIBUTION_REGISTRATION_BEHAVIOR)) {
                m |= 4;
            }
            hideMask = m;
        }
        if ((hideMask & 1) != 0) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, Collections.emptySet());
        }
        if ((hideMask & 2) != 0) {
            WebViewMediaIntegrityApiStatusConfig cfg = mediaConfig;
            if (cfg == null) {
                cfg = new WebViewMediaIntegrityApiStatusConfig.Builder(
                        WebViewMediaIntegrityApiStatusConfig.WEBVIEW_MEDIA_INTEGRITY_API_ENABLED_WITHOUT_APP_IDENTITY).build();
                mediaConfig = cfg;
            }
            WebSettingsCompat.setWebViewMediaIntegrityApiStatus(s, cfg);
        }
        if ((hideMask & 4) != 0) {
            WebSettingsCompat.setAttributionRegistrationBehavior(s, WebSettingsCompat.ATTRIBUTION_BEHAVIOR_DISABLED);
        }
    }

    /** Addresses on the local network don't go up to https (they have no certificate). */
    static boolean local(String host) {
        if (host == null || host.equals("localhost") || host.endsWith(".local") || host.startsWith("127.") || host.startsWith("10.")
                || host.startsWith("192.168.") || host.contains(":")) {
            return true;
        }
        // 172.16.0.0/12 without compiling a regular expression on every page.
        if (host.startsWith("172.")) {
            int dot = host.indexOf('.', 4);
            if (dot == 6) {
                char a = host.charAt(4);
                char b = host.charAt(5);
                if (a >= '0' && a <= '9' && b >= '0' && b <= '9') {
                    int v = (a - '0') * 10 + (b - '0');
                    if (v >= 16 && v <= 31) {
                        return true;
                    }
                }
            }
        }
        // Only digits and dots (an IPv4 address or similar).
        int n = host.length();
        if (n == 0) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            char c = host.charAt(i);
            if (!((c >= '0' && c <= '9') || c == '.')) {
                return false;
            }
        }
        return true;
    }
}
