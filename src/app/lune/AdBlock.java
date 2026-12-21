package app.lune;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Domain blocking (fixed list + list downloaded weekly) and CSS that hides ads on the page. */
final class AdBlock {
    private static final String LIST_URL = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext";
    private static final long MAX_AGE = 7L * 24 * 60 * 60 * 1000;

    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagmanager.com",
            "google-analytics.com", "adservice.google.com", "ads.youtube.com", "fundingchoicesmessages.google.com",
            "connect.facebook.net", "an.facebook.com", "pixel.facebook.com", "ads-twitter.com", "analytics.twitter.com",
            "ads.tiktok.com", "analytics.tiktok.com", "scorecardresearch.com", "quantserve.com", "taboola.com",
            "outbrain.com", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com", "openx.net", "adnxs.com",
            "casalemedia.com", "advertising.com", "amazon-adsystem.com", "moatads.com", "adsafeprotected.com",
            "hotjar.com", "clarity.ms", "mixpanel.com", "segment.io", "branch.io", "appsflyer.com", "adjust.com",
            "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "adcash.com", "juicyads.com",
            "trafficjunky.net", "tsyndicate.com", "adsterra.com", "onclickads.net", "mgid.com", "revcontent.com",
            "zedo.com", "media.net", "yieldmo.com", "smartadserver.com", "bidswitch.net", "sharethrough.com",
            "teads.tv", "33across.com", "chartbeat.com", "nr-data.net", "onesignal.com", "omtrdc.net", "demdex.net",
            "krxd.net", "rlcdn.com", "bluekai.com", "exelator.com", "mathtag.com", "doubleverify.com", "comscore.com",
            "imrworldwide.com", "fullstory.com", "logrocket.com", "heap.io", "liadm.com", "id5-sync.com", "tapad.com",
            "coinhive.com", "adcolony.com", "applovin.com"));

    /** Same result as one contains() per token, in a single pass over the already lowercase address. */
    private static boolean hasToken(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c == '/') {
                if (s.startsWith("/pagead/", i) || s.startsWith("/adserver/", i) || s.startsWith("/doubleclick/", i)
                        || s.startsWith("/prebid", i)) {
                    return true;
                }
            } else if (c == 'p') {
                if (s.startsWith("popunder", i)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A single fixed thread to read/download the list, instead of creating a new one on every open. */
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "adlist");
        t.setDaemon(true);
        return t;
    });

    private static final class Hosts {
        final Set<String> list;
        final int gen;

        Hosts(Set<String> list, int gen) {
            this.list = list;
            this.gen = gen;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger LIST_GEN = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile Hosts hosts = new Hosts(new HashSet<>(), 0);
    /** Host already decided by the fixed/downloaded lists (bits 1 and 2): don't repeat the lookups on every request. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> HOST_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    /** Owner domain already computed (the same site shows up on many hosts per page). */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> SITE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static final String CSS = "ins.adsbygoogle,.adsbygoogle,[id^=google_ads],[id^=div-gpt-ad],[id^=aswift],"
            + "iframe[src*=doubleclick],iframe[src*=googlesyndication],iframe[src*=adnxs],"
            + "a[href*='doubleclick.net'],a[href*='/aclk?'],[class*=ad-banner],[class*=advert],[id*=advert],"
            + ".ad-container,.ad-slot,.ad-wrapper,.sponsored-ad,.taboola,.outbrain,[id^=taboola],[id^=outbrain]"
            + "{display:none!important}";

    static final String CSS_JS = "(function(){if(document.getElementById('__luneads'))return;var s=document.createElement('style');"
            + "s.id='__luneads';s.textContent=\"" + CSS + "\";(document.head||document.documentElement).appendChild(s);})()";

    private AdBlock() {
    }

    /** Reads the saved list and, if it's more than a week old, downloads it again (in the background). */
    static void load(Context context) {
        final File f = new File(context.getFilesDir(), "hosts.txt");
        IO.execute(() -> {
            if (f.exists()) {
                read(f);
            }
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > MAX_AGE) {
                File tmp = new File(f.getPath() + ".tmp");
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(LIST_URL).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[1 << 16];
                        int r;
                        long total = 0;
                        while ((r = in.read(buf)) > 0 && (total += r) < 8 * 1024 * 1024) {
                            out.write(buf, 0, r);
                        }
                    }
                    if (tmp.length() > 0 && tmp.renameTo(f)) {
                        read(f);
                    }
                } catch (Exception ignored) {
                    tmp.delete();
                }
            }
        });
    }

    private static void read(File f) {
        Set<String> out = new HashSet<>(16384);
        try (BufferedReader r = new BufferedReader(new FileReader(f), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                // Takes the second field (or the first, if there's only one) without split("\\s+") per line.
                int n = line.length();
                int start = 0;
                int end = n;
                for (int i = 0; i < n; i++) {
                    char ch = line.charAt(i);
                    if (ch == ' ' || ch == '\t') {
                        int j = i;
                        while (j < n && (line.charAt(j) == ' ' || line.charAt(j) == '\t')) {
                            j++;
                        }
                        int e = j;
                        while (e < n && line.charAt(e) != ' ' && line.charAt(e) != '\t') {
                            e++;
                        }
                        if (e > j) {
                            start = j;
                            end = e;
                        }
                        break;
                    }
                }
                String host = line.substring(start, end).toLowerCase(Locale.ROOT);
                if (host.indexOf('.') >= 0 && !host.equals("localhost")) {
                    out.add(host);
                }
            }
        } catch (Exception ignored) {
            return;
        }
        hosts = new Hosts(out, LIST_GEN.incrementAndGet());
        HOST_CACHE.clear();
    }

    private static boolean in(Set<String> set, String host) {
        String h = host;
        while (true) {
            if (set.contains(h)) {
                return true;
            }
            int dot = h.indexOf('.');
            if (dot < 0 || dot + 1 >= h.length()) {
                return false;
            }
            h = h.substring(dot + 1);
        }
    }

    /** "accounts.google.com" becomes "google.com". */
    static String site(String host) {
        int last = host.lastIndexOf('.');
        int prev = last <= 0 ? -1 : host.lastIndexOf('.', last - 1);
        if (prev < 0) {
            return host;
        }
        String sld = host.substring(prev + 1, last);
        if (sld.equals("com") || sld.equals("co") || sld.equals("net") || sld.equals("org") || sld.equals("gov") || sld.equals("edu")) {
            int third = host.lastIndexOf('.', prev - 1);
            return host.substring(third + 1);
        }
        return host.substring(prev + 1);
    }

    private static String siteFor(String host) {
        String hit = SITE_CACHE.get(host);
        if (hit != null) {
            return hit;
        }
        String s = site(host);
        if (SITE_CACHE.size() > 4096) {
            SITE_CACHE.clear();
        }
        SITE_CACHE.put(host, s);
        return s;
    }

    private static boolean same(String host, String pageHost) {
        return pageHost != null && !pageHost.isEmpty()
                && siteFor(host).equals(siteFor(AdBlocker.lowerPage(pageHost)));
    }

    private static boolean hasUpper(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                return true;
            }
        }
        return false;
    }

    private static String lower(String s) {
        return hasUpper(s) ? s.toLowerCase(Locale.ROOT) : s;
    }

    private static int hostFlags(Hosts S, String h) {
        Integer hit = HOST_CACHE.get(h);
        if (hit != null && (hit >>> 8) == S.gen) {
            return hit & 0xFF;
        }
        int f = 0;
        if (in(HOSTS, h)) {
            f |= 1;
        }
        if (in(S.list, h)) {
            f |= 2;
        }
        if (HOST_CACHE.size() > 8192) {
            HOST_CACHE.clear();
        }
        HOST_CACHE.put(h, (S.gen << 8) | f);
        return f;
    }

    /** 1 = host blocked, 0 = host clear (address tokens may still apply), -1 = never block (no host, or the page's own site). */
    static int hostVerdict(String host, String pageHost) {
        if (host == null) {
            return -1;
        }
        String h = lower(host);
        // The page's own site is never blocked, whether or not it's on the list or has a token in the address:
        // returns before lowercasing the whole address and scanning the tokens on every image/CSS/JS.
        if (same(h, pageHost)) {
            return -1;
        }
        Hosts S = hosts;
        int f = hostFlags(S, h);
        return (f & 3) != 0 ? 1 : 0;
    }

    /** Request for an image, script, frame, etc. from inside a page. */
    static boolean request(String url, String host, String pageHost) {
        int v = hostVerdict(host, pageHost);
        return v == 1 || (v == 0 && hasTokenIn(url));
    }

    /** Address tokens only: the caller has already asked about the host. */
    static boolean tokens(String url) {
        return hasTokenIn(url);
    }

    /** Same single pass as hasToken, on the raw address; only copies to lowercase when an uppercase letter shows up. */
    private static boolean hasTokenIn(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                return hasToken(s.toLowerCase(Locale.ROOT));
            }
            if (c == '/') {
                if (s.startsWith("/pagead/", i) || s.startsWith("/adserver/", i) || s.startsWith("/doubleclick/", i)
                        || s.startsWith("/prebid", i)) {
                    return true;
                }
            } else if (c == 'p') {
                if (s.startsWith("popunder", i)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whole page that is an ad: only the pop-up networks, and the ones from the list when they aren't the current site. */
    static boolean page(String host, String pageHost) {
        if (host == null) {
            return false;
        }
        String h = lower(host);
        if (same(h, pageHost)) {
            return false;
        }
        if (in(AdBlocker.AD_PAGE_HOSTS, h)) {
            return true;
        }
        int f = hostFlags(hosts, h);
        return (f & 1) == 0 && (f & 2) != 0;
    }
}
