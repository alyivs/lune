package app.lune;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Decides whether a request is for an ad: fixed domains plus the lists downloaded by FilterLists. What disappears inside the page is up to Cosmetic. */
final class AdBlocker {
    private static final Set<String> BLOCKED_HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "googletagmanager.com", "google-analytics.com", "adservice.google.com",
            "pagead2.googlesyndication.com", "tpc.googlesyndication.com",
            "ads.youtube.com", "fundingchoicesmessages.google.com",
            "connect.facebook.net", "an.facebook.com", "pixel.facebook.com",
            "ads-twitter.com", "analytics.twitter.com", "ads.tiktok.com", "analytics.tiktok.com",
            "scorecardresearch.com", "quantserve.com", "taboola.com", "outbrain.com",
            "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com",
            "openx.net", "adnxs.com", "casalemedia.com", "advertising.com",
            "amazon-adsystem.com", "moatads.com", "adsafeprotected.com",
            "hotjar.com", "clarity.ms", "mixpanel.com", "amplitude.com", "segment.io", "segment.com",
            "branch.io", "appsflyer.com", "adjust.com", "kochava.com", "singular.net",
            "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "adcash.com",
            "juicyads.com", "trafficjunky.net", "tsyndicate.com", "adsterra.com", "onclickads.net",
            "mgid.com", "revcontent.com", "zedo.com", "media.net", "yieldmo.com",
            "smartadserver.com", "bidswitch.net", "sharethrough.com", "teads.tv", "33across.com",
            "chartbeat.com", "newrelic.com", "nr-data.net", "bugsnag.com", "sentry.io",
            "onesignal.com", "pushengage.com", "omtrdc.net", "demdex.net", "krxd.net",
            "rlcdn.com", "bluekai.com", "exelator.com", "mathtag.com", "mediamath.com",
            "doubleverify.com", "comscore.com", "nielsen.com", "imrworldwide.com",
            "fullstory.com", "logrocket.com", "heap.io", "heapanalytics.com",
            "liadm.com", "id5-sync.com", "crwdcntrl.net", "turn.com", "tapad.com",
            "coinhive.com", "jsecoin.com", "adcolony.com", "unityads.unity3d.com", "applovin.com"
    ));

    /** Ad networks that open as a whole page (pop-up, redirect). */
    static final Set<String> AD_PAGE_HOSTS = new HashSet<>(Arrays.asList(
            "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "adcash.com",
            "juicyads.com", "trafficjunky.net", "tsyndicate.com", "adsterra.com", "onclickads.net",
            "mgid.com", "revcontent.com", "zedo.com", "adnxs.com"
    ));

    /**
     * Same result as scanning the address once per token with contains(): a single pass looks only at the positions
     * where some token starts ('/', 'g', 'a' or 'p') and compares the literal there. The address is already lowercase.
     */
    private static boolean hasBlockedToken(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c == '/') {
                if (s.startsWith("/pagead/", i) || s.startsWith("/adserver/", i) || s.startsWith("/adsense/", i)
                        || s.startsWith("/doubleclick/", i) || s.startsWith("/pixel.", i) || s.startsWith("/beacon.", i)
                        || s.startsWith("/prebid", i) || s.startsWith("/affiliate_banner", i)) {
                    return true;
                }
            } else if (c == 'g') {
                if (s.startsWith("google_ads", i)) {
                    return true;
                }
            } else if (c == 'a') {
                if (s.startsWith("ad_banner", i)) {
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

    /** The two lists swap together: one object avoids blocking with the new list while allowing with the old one. */
    private static final class Lists {
        final Set<String> block;
        final Set<String> allow;
        final int gen;

        Lists(Set<String> block, Set<String> allow, int gen) {
            this.block = block;
            this.allow = allow;
            this.gen = gen;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger LIST_GEN = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile Lists lists = new Lists(Collections.emptySet(), Collections.emptySet(), 0);

    /**
     * Decision for each host that doesn't depend on the full address (lists, exceptions and fixed prefixes/domains):
     * the same host appears in dozens of images/scripts per page and doesn't need to redo the lookups every time.
     * Bits: 1 allowed, 2 in the block list, 4 fixed prefix or domain. The list version stays up top.
     */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> HOST_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    /** Owner domain already computed: avoids slicing the same host on every blocked request. */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> SITE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static volatile Cosmetic cosmetic = new Cosmetic();
    private static final java.util.concurrent.CountDownLatch READY = new java.util.concurrent.CountDownLatch(1);

    private AdBlocker() {
    }

    static void setCosmetic(Cosmetic rules) {
        cosmetic = rules;
        READY.countDown();
    }

    /** Waits at most a short moment for the rules (they already start loading in App). */
    static Cosmetic cosmetic() {
        if (READY.getCount() == 0) {
            return cosmetic;
        }
        try {
            READY.await(80, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return cosmetic;
    }

    static int cosmeticSize() {
        return cosmetic.size();
    }

    static void setLists(Set<String> block, Set<String> allow) {
        // Same set objects as already active (FilterLists re-publishing its merged lists on a repeat load):
        // bumping the generation and clearing the host cache would only force every host to be re-decided.
        Lists cur = lists;
        if (cur.block == block && cur.allow == allow) {
            return;
        }
        lists = new Lists(block, allow, LIST_GEN.incrementAndGet());
        HOST_CACHE.clear();
    }

    static int listSize() {
        return lists.block.size();
    }

    /** The owner domain: "accounts.google.com" becomes "google.com". */
    static String site(String host) {
        int last = host.lastIndexOf('.');
        if (last <= 0) {
            return host;
        }
        int prev = host.lastIndexOf('.', last - 1);
        if (prev < 0) {
            return host;
        }
        String sld = host.substring(prev + 1, last);
        if (sld.length() <= 3 && (sld.equals("com") || sld.equals("co") || sld.equals("net") || sld.equals("org") || sld.equals("gov") || sld.equals("edu") || sld.equals("ac"))) {
            int third = host.lastIndexOf('.', prev - 1);
            return host.substring(third + 1);
        }
        return host.substring(prev + 1);
    }

    /** Both already lowercase: avoids scanning and copying the host again on every request. */
    private static boolean sameSiteLower(String host, String pageHost) {
        return pageHost != null && !pageHost.isEmpty() && siteFor(host).equals(siteFor(pageHost));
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

    private static boolean inSet(Set<String> set, String host) {
        if (set.isEmpty()) {
            return false;
        }
        String check = host;
        while (true) {
            if (set.contains(check)) {
                return true;
            }
            int dot = check.indexOf('.');
            if (dot < 0 || dot + 1 >= check.length()) {
                return false;
            }
            check = check.substring(dot + 1);
        }
    }

    /**
     * Decides whether a whole page is an ad. Only looks at the domain and lets through companies that have
     * their own site (sentry.io, hotjar.com…), blocked only when embedded in another page.
     */
    static boolean shouldBlockPage(String url, String pageHost) {
        return shouldBlockPageHost(Tab.host(url), pageHost);
    }

    /** Same as the one above, but with the host already extracted by the caller (navigation already has it at hand). */
    static boolean shouldBlockPageHost(String host, String pageHost) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        String h = lower(host);
        String ph = lowerPage(pageHost);
        Lists L = lists;
        int f = hostFlags(L, h);
        if (sameSiteLower(h, ph) || (f & 1) != 0) {
            return false;
        }
        if (inSet(AD_PAGE_HOSTS, h)) {
            return true;
        }
        return (f & 8) == 0 && (f & 2) != 0;
    }

    /** Avoids copying the whole address on every request when it's already lowercase. */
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

    /** The page's host is the same string for every request of a page: its lowercase form is kept for the last one. */
    private static final class PageHost {
        final String raw, low;

        PageHost(String raw, String low) {
            this.raw = raw;
            this.low = low;
        }
    }

    private static volatile PageHost lastPage;

    static String lowerPage(String pageHost) {
        if (pageHost == null) {
            return null;
        }
        PageHost p = lastPage;
        if (p != null && p.raw == pageHost) {
            return p.low;
        }
        String low = lower(pageHost);
        lastPage = new PageHost(pageHost, low);
        return low;
    }

    /** Host decision regardless of path: stays cached until the list generation changes. */
    private static int hostFlags(Lists L, String h) {
        Integer hit = HOST_CACHE.get(h);
        if (hit != null && (hit >>> 8) == L.gen) {
            return hit & 0xFF;
        }
        int f = 0;
        if (inSet(L.allow, h)) {
            f |= 1;
        } else {
            if (inSet(L.block, h)) {
                f |= 2;
            }
            if (h.startsWith("ads.") || h.startsWith("ad.")
                    || h.startsWith("track.") || h.startsWith("metrics.")
                    || h.startsWith("pixel.") || h.startsWith("analytics.")) {
                f |= 4;
                if (inSet(BLOCKED_HOSTS, h)) {
                    f |= 8;
                }
            } else {
                String check = h;
                while (true) {
                    if (BLOCKED_HOSTS.contains(check)) {
                        f |= 4 | 8;
                        break;
                    }
                    int dot = check.indexOf('.');
                    if (dot < 0 || dot + 1 >= check.length()) {
                        break;
                    }
                    check = check.substring(dot + 1);
                }
            }
        }
        if (HOST_CACHE.size() > 8192) {
            HOST_CACHE.clear();
        }
        HOST_CACHE.put(h, (L.gen << 8) | f);
        return f;
    }

    /** 8 for https, 7 for http, -1 otherwise. The common lowercase scheme is one exact test; mixed case keeps the old scan. */
    private static int schemeEnd(String url) {
        if (url.startsWith("https://")) {
            return 8;
        }
        if (url.startsWith("http://")) {
            return 7;
        }
        if (url.regionMatches(true, 0, "https://", 0, 8)) {
            return 8;
        }
        if (url.regionMatches(true, 0, "http://", 0, 7)) {
            return 7;
        }
        return -1;
    }

    private static String hostOf(String url) {
        if (url == null || url.length() < 10) {
            return null;
        }
        int schemeEnd = schemeEnd(url);
        if (schemeEnd < 0) {
            return null;
        }
        int end = url.length();
        for (int i = schemeEnd; i < end; i++) {
            char c = url.charAt(i);
            if (c == '/' || c == ':' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        if (end <= schemeEnd) {
            return null;
        }
        return lower(url.substring(schemeEnd, end));
    }

    static boolean shouldBlock(String url, String pageHost) {
        String host = hostOf(url);
        return host != null && shouldBlock(url, host, pageHost);
    }

    /** Whether the last shouldBlock on this thread reached the address token scan (its tokens cover AdBlock's). */
    private static final ThreadLocal<Boolean> TOKENS_TESTED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    static boolean tokensTested() {
        return TOKENS_TESTED.get();
    }

    /** Same as the one above, but with the host the WebView already delivered (without scraping the address again). */
    static boolean shouldBlock(String url, String host, String pageHost) {
        TOKENS_TESTED.set(Boolean.FALSE);
        if (url == null || url.length() < 10) {
            return false;
        }
        if (schemeEnd(url) < 0) {
            return false;
        }
        if (host == null || host.isEmpty()) {
            host = hostOf(url);
            if (host == null || host.isEmpty()) {
                return false;
            }
        }
        String h = lower(host);
        String ph = lowerPage(pageHost);
        if (ph != null && h.equals(ph)) {
            return false;
        }
        Lists L = lists;
        int f = hostFlags(L, h);
        if ((f & 1) != 0) {
            return false;
        }
        if ((f & 2) != 0 && !sameSiteLower(h, ph)) {
            return true;
        }
        if ((f & 4) != 0) {
            return true;
        }
        TOKENS_TESTED.set(Boolean.TRUE);
        return hasBlockedTokenIn(url);
    }

    /**
     * The whole address is already lowercase almost always: single pass detects a token directly and only falls back
     * to the lowercase copy (and another pass) if an uppercase letter appears, like before.
     */
    private static boolean hasBlockedTokenIn(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                return hasBlockedToken(s.toLowerCase(Locale.ROOT));
            }
            if (c == '/') {
                if (s.startsWith("/pagead/", i) || s.startsWith("/adserver/", i) || s.startsWith("/adsense/", i)
                        || s.startsWith("/doubleclick/", i) || s.startsWith("/pixel.", i) || s.startsWith("/beacon.", i)
                        || s.startsWith("/prebid", i) || s.startsWith("/affiliate_banner", i)) {
                    return true;
                }
            } else if (c == 'g') {
                if (s.startsWith("google_ads", i)) {
                    return true;
                }
            } else if (c == 'a') {
                if (s.startsWith("ad_banner", i)) {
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
}
