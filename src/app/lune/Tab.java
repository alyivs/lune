package app.lune;

import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.content.Intent;
import android.os.Message;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;

/** A tab: the WebView is only created when it shows up for the first time. */
final class Tab {
    final MainActivity act;
    WebView web;
    String url = "";
    String title = "";
    /** Title + address lowercased, for searching open tabs in the address bar: rebuilt only when one of them changed. */
    private String hayTitle, hayUrl, hayText;

    String hay() {
        String t = title, u = url;
        String hit = hayText;
        if (hit != null && hayTitle == t && hayUrl == u) {
            return hit;
        }
        hayTitle = t;
        hayUrl = u;
        return hayText = (t + " " + u).toLowerCase();
    }
    /** The page is loading (for the tab strip ring). */
    boolean loading;
    /** Address to load when the tab is woken up. */
    String pending;
    int blocked;
    /** The page looks like an article: only then the reader button appears. */
    boolean readable;
    /** Light/dark theme change: reloads when this tab has its turn (not all at once). */
    boolean darkStale;
    /** The current load came from back/forward in history: the address bar stays as it was (does not pull itself up). */
    boolean historyNav;
    /** Hidden tab, only to search for a text: does not go into history. */
    boolean quiet;
    /** Pinterest images already gathered in this tab (download button badge). */
    int pinCount;
    long pinBlurUntil;
    private String httpTried;
    String pinSearchUrl;
    int pinRetry;
    /** The Pinterest picker screen is open. */
    boolean pinSheet;
    boolean pinAuto;
    /** This tab's page has already played audio or video: only then is it worth sending the JavaScript that pauses on tab switch. */
    volatile boolean played;
    /** The board button: scrolling the whole board to gather and download everything. */
    boolean pinBoard;
    int pinBoardProgress;
    int pinBoardReady;
    private String ua = "";
    /** Which of the photos shows on this tab's card. */
    final int photo;
    private static int photos;
    /** Saves cookies off the screen thread: flush() writes to disk and was slowing down the end of every page. */
    private static final java.util.concurrent.ExecutorService COOKIE_IO = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Instant back/forward: the WebView keeps the previous page in memory, if the device's engine has the feature. */
    private static volatile int bfCache = -1;

    private static void enableBackForwardCache(WebSettings st) {
        if (bfCache < 0) {
            bfCache = androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.BACK_FORWARD_CACHE) ? 1 : 0;
        }
        if (bfCache == 0) {
            return;
        }
        try {
            androidx.webkit.WebSettingsCompat.setBackForwardCacheEnabled(st, true);
        } catch (RuntimeException e) {
            bfCache = 0;
        }
    }

    /**
     * Warms up the connection (DNS + TLS) to the site of a held link: when the person taps "open",
     * it is almost ready. The documentation recommends calling ~1 s before it is needed.
     */
    static void preconnect(Tab t, String link) {
        if (link == null || !link.startsWith("http")) {
            return;
        }
        try {
            if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.PRECONNECT)) {
                return;
            }
            androidx.webkit.Profile p;
            if (t != null && t.incognito) {
                p = Incognito.profile();
            } else {
                p = androidx.webkit.ProfileStore.getInstance().getProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME);
                if (p == null) {
                    p = androidx.webkit.ProfileStore.getInstance().getOrCreateProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME);
                }
            }
            if (p != null) {
                p.preconnect(link);
            }
        } catch (Throwable ignored) {
            // WebView without the feature: only loses the advantage, nothing breaks.
        }
    }

    /** Releases a WebView as the docs say: removes from screen, stops the load, clears history and destroys. */
    private static void release(WebView w) {
        if (w == null) {
            return;
        }
        try {
            if (w.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) w.getParent()).removeView(w);
            }
            w.stopLoading();
            w.clearHistory();
        } catch (RuntimeException ignored) {
        }
        try {
            w.destroy();
        } catch (RuntimeException ignored) {
        }
    }

    /** Pull bridge: keeps no state, one instance serves all tabs. */
    private static final Object PULL_BRIDGE = new Object() {
        @android.webkit.JavascriptInterface
        public void inner(boolean on) {
            PullHost.innerScroll = on;
        }
    };

    /** The home screen bridge only needs the main screen: one instance serves all of its tabs. */
    private static java.lang.ref.WeakReference<MainActivity> homeAct;
    private static Home.Bridge homeBridgeInstance;

    private static synchronized Home.Bridge homeBridge(MainActivity a) {
        MainActivity prev = homeAct == null ? null : homeAct.get();
        if (homeBridgeInstance == null || prev != a) {
            homeAct = new java.lang.ref.WeakReference<>(a);
            homeBridgeInstance = new Home.Bridge(a);
        }
        return homeBridgeInstance;
    }

    /** Saves cookies to disk in the background, without blocking the screen thread (page end, pause and exit). */
    private static final java.util.concurrent.atomic.AtomicBoolean FLUSH_WANTED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicBoolean FLUSH_RUNNING = new java.util.concurrent.atomic.AtomicBoolean();
    static void flushCookiesAsync() {
        FLUSH_WANTED.set(true);
        if (!FLUSH_RUNNING.compareAndSet(false, true)) {
            return;
        }
        COOKIE_IO.execute(() -> {
            try {
                while (FLUSH_WANTED.getAndSet(false)) {
                    try {
                        CookieManager.getInstance().flush();
                    } catch (RuntimeException ignored) {
                    }
                }
            } finally {
                FLUSH_RUNNING.set(false);
                // A request that arrived between the last check and clearing the flag still gets its flush.
                if (FLUSH_WANTED.get()) {
                    flushCookiesAsync();
                }
            }
        });
    }
    private volatile String pageHost = "";
    String pageHost() {
        return pageHost;
    }
    /** Each load gets a number; scripts are injected only once per load, not twice. */
    private int loadId;
    private int injectedId = -1;
    private int pagerInjected = -1;
    /** Delayed callbacks of the current page: cancelled when a new page starts so they don't pile up across navigations. */
    private Runnable pinRetryTask;
    private Runnable readSoonTask;
    private Runnable readLateTask;
    private Runnable visitTask;
    private Runnable[] pinFocusTasks;
    private static final int[] PIN_FOCUS_MS = {150, 600, 1300, 2400};

    /** Drops the pending checks of the page on this WebView (new page, sleep, close): avoids late callbacks on a dead view. */
    private void cancelPageTasks(WebView v) {
        if (v == null) {
            return;
        }
        if (pinRetryTask != null) {
            v.removeCallbacks(pinRetryTask);
            pinRetryTask = null;
        }
        if (readSoonTask != null) {
            v.removeCallbacks(readSoonTask);
            readSoonTask = null;
        }
        if (readLateTask != null) {
            v.removeCallbacks(readLateTask);
            readLateTask = null;
        }
        if (visitTask != null) {
            v.removeCallbacks(visitTask);
            visitTask = null;
        }
        if (pinFocusTasks != null) {
            for (Runnable task : pinFocusTasks) {
                v.removeCallbacks(task);
            }
            pinFocusTasks = null;
        }
    }
    /** Since when the tab is empty (home or blank); 0 if it has a page. Used to close forgotten tabs. */
    long idleSince;
    /** This tab's cookies (the incognito ones are kept apart). */
    CookieManager cookies() {
        return isolated ? Incognito.profile().getCookieManager() : CookieManager.getInstance();
    }

    /** The tab is sleeping: it only has the saved address, the WebView does not exist. */
    boolean pendingLoad() {
        return web == null && pending != null;
    }

    /** The site's icon, if the tab already knows it. */
    android.graphics.Bitmap favicon() {
        return Favicons.peek(host(url));
    }

    int savedScrollY;

    String userAgent() {
        if (ua != null && !ua.isEmpty()) {
            return ua;
        }
        return web != null ? web.getSettings().getUserAgentString() : "";
    }

    /** Can sleep without losing anything: it is idle and silent. */
    boolean canSleep() {
        return web != null && !loading && !incognito && !pinBoard;
    }

    /** When the tab stopped being the current one; used to put it to sleep if it gets forgotten. */
    long leftAt = android.os.SystemClock.elapsedRealtime();
    /** The tab this one came from (window opened by a tap on the page); used to go back when it was an ad. */
    Tab opener;
    /** Address the person opened on purpose: never counts as an ad. */
    String typedHost = "";
    /** Hosts where the person accepted opening without encryption (http) in this session. */
    static final java.util.Set<String> PLAIN_OK = new java.util.HashSet<>();
    /** Page thumbnail (for the tabs sheet); only exists after the tab has been seen. */
    android.graphics.Bitmap snap;
    /** Desktop site: swaps the user agent and enables zoom. */
    boolean desktop;
    private String mobileUa = "";
    /** The tab should show the home screen: if the WebView falls into about:blank, it is loaded again. */
    private boolean wantHome;
    private int homeTries;

    /** Home screen (or blank tab that will become the home screen). */
    boolean isHome() {
        return url.isEmpty() || (web != null && Home.is(web.getUrl()));
    }

    void loadHome() {
        wantHome = true;
        if (web != null) {
            web.loadDataWithBaseURL(Home.BASE, Home.html(act), "text/html", "utf-8", null);
        } else {
            pending = Home.URL;
        }
    }

    private static boolean blank(String u) {
        return u == null || u.isEmpty() || u.equals("about:blank") || u.startsWith("data:");
    }

    /** Incognito tab: no history, no time counted, never saved, and (if the WebView allows) with its own cookies. */
    final boolean incognito;
    private boolean isolated;

    Tab(MainActivity act, String pending) {
        this(act, pending, false);
    }

    Tab(MainActivity act, String pending, boolean incognito) {
        this.incognito = incognito;
        this.act = act;
        this.photo = Ui.PHOTOS.length == 0 ? 0 : photos++ % Ui.PHOTOS.length;
        this.pending = pending;
        this.url = pending == null || Home.URL.equals(pending) ? "" : pending;
        this.typedHost = pending == null ? "" : host(pending);
        this.pageHost = host(this.url);
    }

    /** Ad page: the address is in the lists and is not the site we came from nor what the person typed. */
    private boolean adPage(String u) {
        return adPage(u, host(u));
    }

    private boolean adPage(String u, String h) {
        Tab base = opener != null && (pageHost == null || pageHost.isEmpty()) ? opener : this;
        if (!base.rule(SiteRules.ADS)) {
            return false;
        }
        if (h == null || h.isEmpty() || h.equals(typedHost)) {
            return false;
        }
        // The sites' own shorteners (x.com sends every link through t.co) are in the Peter Lowe list, but they only redirect.
        if (h.equals("t.co") || h.equals("lnkd.in") || h.equals("l.facebook.com") || h.equals("l.instagram.com") || h.equals("out.reddit.com")) {
            return false;
        }
        String from = pageHost != null && !pageHost.isEmpty() ? pageHost : opener != null && opener.pageHost != null ? opener.pageHost : "";
        return AdBlock.page(h, from) || AdBlocker.shouldBlockPageHost(h, from);
    }

    /** A site setting for this tab: the site's own, or the general one. */
    private final java.util.concurrent.ConcurrentHashMap<String, Boolean> ruleCache = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile String ruleHost;
    private volatile int ruleCacheVer = -1;

    boolean rule(String key) {
        String h = pageHost != null && !pageHost.isEmpty() ? pageHost : host(url.isEmpty() ? (pending == null ? "" : pending) : url);
        int ver = Store.ruleVersion() + SiteRules.version();
        if (!h.equals(ruleHost) || ver != ruleCacheVer) {
            ruleHost = h;
            ruleCacheVer = ver;
            ruleCache.clear();
        }
        Boolean hit = ruleCache.get(key);
        if (hit != null) {
            return hit;
        }
        boolean v = SiteRules.get(act, h, incognito, key);
        ruleCache.put(key, v);
        return v;
    }

    private String ruleSite;
    /** JS bridges live as long as the tab: the WebView is recreated on wake without allocating them again. */
    private final Hide hideBridge = new Hide();
    private final Pinterest.Bridge pinBridge = new Pinterest.Bridge(this);
    private final Translate.Bridge translateBridge = new Translate.Bridge(this);
    private final NhentaiSite.Bridge nhentaiBridge = new NhentaiSite.Bridge(this);

    /** Applies the settings of the site being loaded (once per site). */
    void applySite() {
        if (web == null) {
            return;
        }
        String site = SiteRules.siteOf(pageHost == null ? "" : pageHost);
        if (site.equals(ruleSite)) {
            return;
        }
        ruleSite = site;
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(rule(SiteRules.JS));
        st.setLoadsImagesAutomatically(!rule(SiteRules.NOIMG));
        dark(web);
        boolean wantDesk = rule(SiteRules.DESKTOP);
        if (wantDesk != desktop) {
            setDesktop(wantDesk);
        }
    }

    /** Changes a setting for this site only and applies it right away. */
    /** Reapplies what the shield changes in the page settings (third-party cookies and mixed content). */
    void applyShield() {
        if (web == null) {
            return;
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, !Shield.on(act, Shield.THIRD));
        web.getSettings().setMixedContentMode(Shield.on(act, Shield.MIXED) ? WebSettings.MIXED_CONTENT_NEVER_ALLOW : WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        applyGuards();
    }

    private androidx.webkit.ScriptHandler guards;

    /** The shield scripts come in before the page exists; valid from the next opened page on. */
    private androidx.webkit.ScriptHandler danbooruView;

    /** Danbooru's look applies on the open page already and, on the next ones, before they show up. */
    private static int docStartSupport = -1;

    private static boolean docStartSupported() {
        if (docStartSupport < 0) {
            docStartSupport = androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT) ? 1 : 0;
        }
        return docStartSupport == 1;
    }

    void applyDanbooru() {
        if (web == null) {
            return;
        }
        String js = DanbooruSite.view(act);
        if (docStartSupported()) {
            if (danbooruView != null) {
                danbooruView.remove();
            }
            danbooruView = androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, js, DANBOORU_ORIGINS);
        }
        if (DanbooruSite.matches(host(web.getUrl()))) {
            web.evaluateJavascript(js, null);
        }
    }

    private static final java.util.Set<String> DANBOORU_ORIGINS = java.util.Set.of(DanbooruSite.ORIGINS);
    private static final java.util.Set<String> ALL_ORIGINS = java.util.Collections.singleton("*");

    private void applyGuards() {
        if (web == null || !docStartSupported()) {
            return;
        }
        if (guards != null) {
            guards.remove();
            guards = null;
        }
        String js = Shield.script(act);
        if (!js.isEmpty()) {
            guards = androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, js, ALL_ORIGINS);
        }
    }

    void setRule(String key, boolean on) {
        SiteRules.set(act, pageHost == null || pageHost.isEmpty() ? url : pageHost, incognito, key, on);
        ruleSite = null;
        applySite();
        if (key.equals(SiteRules.ADS) || key.equals(SiteRules.JS) || key.equals(SiteRules.NOIMG)) {
            if (web != null) {
                web.reload();
            }
        } else if (key.equals(SiteRules.PIN_MARKS) && web != null) {
            web.evaluateJavascript("(function(){var s=document.getElementById('b2nomarks');if(" + on + "){if(s)s.remove();}else if(!s){s=document.createElement('style');s.id='b2nomarks';s.textContent='.b2p{display:none!important}';(document.head||document.documentElement).appendChild(s);}})()", null);
        }
        act.changed(this);
    }

    /**
     * After a search made by the app's button, Pinterest focuses its own box by itself (at any moment of the load).
     * While the window lasts, any focus that did not come from a tap is undone and the keyboard goes away.
     */
    void pinQuiet() {
        if (web == null) {
            return;
        }
        web.evaluateJavascript("(function(u){window.__luneq=u;if(window.__luneqi)return;window.__luneqi=1;"
                + "addEventListener('touchstart',function(){window.__luneq=0;},true);"
                + "document.addEventListener('focusin',function(e){if(Date.now()<window.__luneq){var a=e.target;if(a&&a.blur)a.blur();"
                + "try{document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',keyCode:27,bubbles:true}));}catch(x){}"
                + "try{NeonPin.hideKeys();}catch(x){}}},true);})(" + pinBlurUntil + ")", null);
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (im != null) {
            im.hideSoftInputFromWindow(web.getWindowToken(), 0);
        }
    }

    /** The Pinterest script, if any of its features is on for this site. */
    /** ‹ › and ↩ over the site, and swipe to change page: on or off in the settings. */
    void pagerInject() {
        if (web == null || url == null || !url.startsWith("http")) {
            return;
        }
        if (pagerInjected != loadId) {
            pagerInjected = loadId;
            // On Pinterest the script's buttons are hidden and there is no pagination from it: avoids observers and intervals on the infinite feed.
            if (Pinterest.isSite(host(url))) {
                return;
            }
            // A single evaluate: the pager script already brings the setting classes at the end.
            web.evaluateJavascript(PagerSite.JS + pagerClasses(), null);
        }
    }

    /** Classes that turn the media/pager script parts on and off. */
    private String pagerClasses() {
        int mask = pagerMask();
        return classesFor(mask);
    }

    private int pagerMask() {
        int mask = 0;
        if (!Store.flag(act, "pager_buttons", true)) {
            mask |= 1;
        }
        if (!Store.flag(act, "swipe_pages", true)) {
            mask |= 2;
        }
        if (!Store.flag(act, "media_links", true)) {
            mask |= 4;
        }
        return mask;
    }

    private static String classesFor(int mask) {
        // Mask bits mean "the feature is OFF" (see pagerMask): the "no..." class is present exactly then.
        return "(function(c){if(!c)return;c.toggle('nm-nopager'," + ((mask & 1) != 0) + ");c.toggle('nm-noswipe',"
                + ((mask & 2) != 0) + ");c.toggle('nm-nolinks'," + ((mask & 4) != 0) + ");var s=document.documentElement.style;s.setProperty('--nm-bg','" + rgb(Ui.BAR) + "');s.setProperty('--nm-fg','" + rgb(Ui.TEXT)
                + "');s.setProperty('--nm-ac','" + rgb(Ui.HONEY) + "');s.setProperty('--nm-on','" + rgb(Ui.BG)
                + "');})(document.documentElement&&document.documentElement.classList)";
    }

    private static String rgb(int c) {
        return (c >> 16 & 255) + "," + (c >> 8 & 255) + "," + (c & 255);
    }

    /** Common page (with ads to hide): notices + pager + classes in one single ready text. */
    private static final String[] ADS_PAGER_JS = new String[8];
    /** App theme the texts above were built with: they carry its colors. */
    private static int adsPagerTheme = -1;

    private static String adsPager(int mask) {
        if (adsPagerTheme != Ui.theme) {
            adsPagerTheme = Ui.theme;
            java.util.Arrays.fill(ADS_PAGER_JS, null);
        }
        String hit = ADS_PAGER_JS[mask];
        if (hit != null) {
            return hit;
        }
        String out = ADS_BASE_MOBILE_JS + ";" + PagerSite.JS + ";" + classesFor(mask);
        ADS_PAGER_JS[mask] = out;
        return out;
    }

    void applyPager() {
        if (web != null) {
            web.evaluateJavascript(pagerClasses(), null);
        }
    }

    /** The X script assembled per (lite, block, ads) combination: same text, built once instead of per page load. */
    private static final String[] X_INJECT_JS = new String[8];

    private String xInjectJs() {
        boolean lite = Store.flag(act, "x_lite", true);
        boolean block = Store.flag(act, "x_block", true);
        int mask = (lite ? 1 : 0) | (block ? 2 : 0);
        if (lite && rule(SiteRules.ADS)) {
            mask |= 4;
        }
        String hit = X_INJECT_JS[mask];
        if (hit != null) {
            return hit;
        }
        StringBuilder js = new StringBuilder(XSite.HOLD_JS);
        if (lite) {
            // Light X: no blur/transitions (and no sponsored post with the blocker on) and early connections.
            js.append(';').append(XSite.liteStyle(rule(SiteRules.ADS)));
        }
        if (block) {
            js.append(';').append(XSite.JS);
        }
        String out = js.toString();
        X_INJECT_JS[mask] = out;
        return out;
    }

    private String pinInjectedKey = "";

    /** One site script per load and address: does not resend the same block on every page return. */
    private String siteInjectedKey = "";
    /** (load,x address) of the last loadKey injection: repeat calls return without building the loadKey string just to compare it. */
    private int siteInjectedLoadId = -1;
    private String siteInjectedUrl;

    /** Re-applies the site's scripts. Repeated calls in the same load do not re-evaluate Pinterest's giant script. */
    void pinInject() {
        pinInject(false);
    }

    /** Forces re-applying even on the same load (used by the watchdog when the script disappeared from the page). */
    void pinInjectForce() {
        pinInject(true);
    }

    private void pinInject(boolean force) {
        pinInject(force, null);
    }

    private void pinInject(boolean force, String knownHost) {
        pagerInject();
        if (web == null) {
            return;
        }
        if (!force && loadId == siteInjectedLoadId && url != null && url.equals(siteInjectedUrl)) {
            return;
        }
        String loadKey = loadId + "\n" + url;
        if (!force && loadKey.equals(siteInjectedKey)) {
            return;
        }
        String h = knownHost != null ? knownHost : host(url);
        if (NhentaiSite.isSite(h)) {
            siteInjectedKey = loadKey;
            siteInjectedLoadId = loadId;
            siteInjectedUrl = url;
            web.evaluateJavascript(NhentaiSite.JS, null);
            return;
        }
        if (DanbooruSite.matches(h)) {
            siteInjectedKey = loadKey;
            siteInjectedLoadId = loadId;
            siteInjectedUrl = url;
            web.evaluateJavascript(DanbooruSite.js(act), null);
            return;
        }
        if (XSite.isSite(h)) {
            // Once per page load: changing screen inside X (post, back) does not resend the scripts (~15 KB) for nothing.
            String xKey = "x" + loadId;
            if (!force && xKey.equals(siteInjectedKey)) {
                return;
            }
            siteInjectedKey = xKey;
            web.evaluateJavascript(xInjectJs(), null);
            return;
        }
        if (RealbooruSite.matches(h) || EromeSite.matches(h)) {
            String js = SiteButtons.js(act, url);
            if (js != null) {
                siteInjectedKey = loadKey;
                siteInjectedLoadId = loadId;
                siteInjectedUrl = url;
                web.evaluateJavascript(js, null);
            }
            return;
        }
        if (h.equals("f-droid.org") || h.equals("search.f-droid.org")) {
            if (Store.flag(act, "fdroid", true)) {
                siteInjectedKey = loadKey;
                siteInjectedLoadId = loadId;
                siteInjectedUrl = url;
                web.evaluateJavascript(FDroid.JS, null);
            }
            return;
        }
        if (!Pinterest.isSite(h)) {
            return;
        }
        if (!rule(SiteRules.PIN_MARKS) && !rule(SiteRules.PIN_DL) && !rule(SiteRules.PIN_AUTO)) {
            return;
        }
        String key = String.valueOf(loadId);
        if (!force && key.equals(pinInjectedKey)) {
            return;
        }
        pinInjectedKey = key;
        // the script reads these two keys on entry (changing them requires reloading the page)
        String pre = "if(!window.__lunepin){window.__luneclean=" + rule(SiteRules.PIN_CLEAN) + ";window.__luneahead=" + rule(SiteRules.PIN_AHEAD) + ";}";
        web.evaluateJavascript(pre + ";" + Pinterest.JS, null);
        if (!rule(SiteRules.PIN_MARKS)) {
            web.evaluateJavascript("(function(){if(document.getElementById('b2nomarks'))return;var s=document.createElement('style');s.id='b2nomarks';s.textContent='.b2p{display:none!important}';(document.head||document.documentElement).appendChild(s);})()", null);
        }
    }

    /** Sites where it is worth repeating the scripts 450 ms after the end (Pinterest, boorus, X, nhentai, F-Droid). */
    private static boolean needsPinRetry(String h) {
        return Pinterest.isSite(h) || DanbooruSite.matches(h) || XSite.isSite(h) || NhentaiSite.isSite(h)
                || RealbooruSite.matches(h) || EromeSite.matches(h) || h.equals("f-droid.org") || h.equals("search.f-droid.org");
    }

    /** Dark mode: darkens pages that have no dark theme of their own (per site, or the general one). */
    @SuppressWarnings("deprecation")
    void dark(WebView w) {
        boolean on = rule(SiteRules.DARK);
        WebSettings st = w.getSettings();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            st.setAlgorithmicDarkeningAllowed(on);
        } else {
            st.setForceDark(on ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF);
        }
        w.setBackgroundColor(on ? Ui.BG : 0xFFFFFFFF);
    }

    void applyDark() {
        if (web != null) {
            dark(web);
        }
    }

    /** Takes a small snapshot of the page that is on screen. */
    private long snapAt;

    /** The tab card's thumbnail: drawing the whole WebView costs, so it only redoes it if the previous one is over 2.5 s old, and smaller. */
    private String snapUrl;
    private int snapY;

    void snapshot() {
        // Hidden tabs (no WebView on screen) are not captured: drawing them costs and nobody sees the card yet.
        if (web == null || web.getParent() == null) {
            return;
        }
        int w = web.getWidth();
        int h = web.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (snap != null && now - snapAt < 4000) {
            return;
        }
        // same page, almost in the same place: the previous thumbnail works (drawing the page slowed down tab switching)
        int y = web.getScrollY();
        if (snap != null && !loading && now - snapAt < 180000 && url.equals(snapUrl) && Math.abs(y - snapY) < h / 4) {
            return;
        }
        snapAt = now;
        snapUrl = url;
        snapY = y;
        try {
            float s = 260f / w;
            int bh = Math.max(1, Math.round(h * s));
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(260, bh, android.graphics.Bitmap.Config.RGB_565);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            c.scale(s, s);
            web.draw(c);
            snap = b;
        } catch (Throwable ignored) {
        }
    }

    void setDesktop(boolean on) {
        desktop = on;
        if (web == null) {
            return;
        }
        WebSettings st = web.getSettings();
        // The agent text and the data Chrome sends along tell the same story.
        Identity.apply(st, on);
        ua = Identity.userAgent(on);
        st.setSupportZoom(on);
        st.setBuiltInZoomControls(on);
        st.setDisplayZoomControls(false);
        web.reload();
    }

    void wake() {
        if (web != null) {
            return;
        }
        // The new WebView starts with the defaults: the site's rules have to be applied again on its first page.
        ruleSite = null;
        web = new MediaWebView(act);
        // search opens in a new tab of the same session (incognito stays incognito)
        ((MediaWebView) web).search = text -> act.newTabAfter(this, "https://www.google.com/search?q=" + android.net.Uri.encode(text));
        if (incognito) {
            Incognito.purgeOnce();
            isolated = Incognito.attach(web);
        }
        WebSettings st = web.getSettings();
        Identity.apply(st, false);
        Shield.hideApp(st);
        ua = Identity.userAgent(false);
        mobileUa = ua;
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setSupportMultipleWindows(true);
        st.setJavaScriptCanOpenWindowsAutomatically(false);
        st.setCacheMode(WebSettings.LOAD_DEFAULT);
        enableBackForwardCache(st);
        // No zoom (neither by gesture nor by buttons) and no video that starts by itself.
        st.setSupportZoom(false);
        st.setBuiltInZoomControls(false);
        st.setDisplayZoomControls(false);
        st.setMediaPlaybackRequiresUserGesture(true);
        // Right size: follows the screen width and ignores the system font scale, which made pages too big.
        st.setUseWideViewPort(true);
        st.setLoadWithOverviewMode(true);
        st.setTextZoom(Store.num(act, "textzoom", 100));
        dark(web);
        CookieManager cm = isolated ? Incognito.profile().getCookieManager() : CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, !Shield.on(act, Shield.THIRD));
        st.setMixedContentMode(Shield.on(act, Shield.MIXED) ? WebSettings.MIXED_CONTENT_NEVER_ALLOW : WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        applyGuards();
        applyDanbooru();
        web.addJavascriptInterface(hideBridge, "LuneHide");
        web.addJavascriptInterface(PULL_BRIDGE, "LunePull");
        web.addJavascriptInterface(pinBridge, "NeonPin");
        web.addJavascriptInterface(homeBridge(act), "LuneHome");
        web.addJavascriptInterface(translateBridge, "LuneTr");
        web.addJavascriptInterface(nhentaiBridge, "NeonBridge");
        web.setWebViewClient(client);
        web.setWebChromeClient(chrome);
        web.setDownloadListener((u, agent, disp, mime, len) -> {
            act.download(u, android.webkit.URLUtil.guessFileName(u, disp, mime), null, agent, url);
        });
        web.setOnScrollChangeListener((v, x, y, ox, oy) -> act.scrolled(this, y, y - oy));
        web.setOnTouchListener((v, e) -> {
            act.touchOnPage(e);
            return false;
        });
        web.setOnLongClickListener(v -> {
            if (pinSheet) {
                // on the Pinterest picker screen, holding is for marking several
                return true;
            }
            WebView.HitTestResult h = web.getHitTestResult();
            String t = h.getExtra();
            if (isHome()) {
                // Holding a favorite on the home screen: asks if it should be removed (done here, not in JavaScript, which failed).
                if (t != null && (h.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE
                        || h.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && Store.isFav(act, t)) {
                    web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    act.askUnfav(this, t);
                }
                return true;
            }
            if (t != null && (h.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE
                    || h.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE || h.getType() == WebView.HitTestResult.IMAGE_TYPE)) {
                if (h.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                    // on a photo with a link, the tap test only gives the photo: the article address comes through here
                    web.requestFocusNodeHref(new android.os.Handler(android.os.Looper.getMainLooper(),
                            m -> {
                                act.linkMenu(this, t, true, m.getData().getString("url"));
                                return true;
                            }).obtainMessage());
                } else {
                    boolean image = h.getType() == WebView.HitTestResult.IMAGE_TYPE;
                    act.linkMenu(this, t, image, image ? null : t);
                }
                return true;
            }
            // Video under the finger: the WebView does not say that in the tap test, so the page answers.
            // On X, holding the video plays it right there (XSite): no menu.
            if (web instanceof MediaWebView && !XSite.isSite(host(url))) {
                MediaWebView mw = (MediaWebView) web;
                @SuppressWarnings("deprecation")
                float sc = Math.max(0.1f, web.getScale());
                String js = "(function(x,y){var l=document.querySelectorAll('video'),v=null;"
                        + "for(var i=0;i<l.length;i++){var r=l[i].getBoundingClientRect();if(x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom){v=l[i];break;}}"
                        + "if(!v)return '';var s=v.currentSrc||v.src||'';return JSON.stringify({src:s,page:location.href,title:document.title});})("
                        + (mw.lastX / sc) + "," + (mw.lastY / sc) + ")";
                web.evaluateJavascript(js, r -> {
                    try {
                        String raw = r == null || r.equals("null") ? "" : new org.json.JSONTokener(r).nextValue().toString();
                        if (!raw.isEmpty()) {
                            org.json.JSONObject o = new org.json.JSONObject(raw);
                            web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                            act.videoMenu(this, o.optString("src"), o.optString("page"));
                        }
                    } catch (Exception ignored) {
                    }
                });
            }
            return false;
        });
        if (Home.URL.equals(pending)) {
            pending = null;
            loadHome();
        } else if (pending != null) {
            web.loadUrl(pending);
            pending = null;
        }
    }

    /** Sleeps: releases the WebView (and its memory) and keeps the address; wake() reopens the page when the tab comes back. Returns whether it slept. */
    boolean sleep() {
        if (web == null || incognito || loading || pinSheet || pinBoard || web.getParent() != null) {
            return false;
        }
        String back = saved();
        if (back == null) {
            return false;
        }
        pending = back;
        url = Home.URL.equals(back) ? "" : back;
        pageHost = host(url);
        cancelPageTasks(web);
        release(web);
        web = null;
        // The document-start handlers belong to the released WebView: dropping them avoids calling remove() on a dead one.
        guards = null;
        danbooruView = null;
        return true;
    }
    /** Deletes this site's cookies and storage (and those of the domains above it). */
    void clearSiteData(String site) {
        CookieManager cm = isolated ? Incognito.profile().getCookieManager() : CookieManager.getInstance();
        String d = site;
        while (d.indexOf('.') > 0) {
            String raw = cm.getCookie("https://" + d + "/");
            if (raw != null) {
                for (String part : raw.split(";")) {
                    int eq = part.indexOf('=');
                    String name = (eq < 0 ? part : part.substring(0, eq)).trim();
                    if (name.isEmpty()) {
                        continue;
                    }
                    String dead = name + "=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/";
                    cm.setCookie("https://" + d + "/", dead);
                    cm.setCookie("https://" + d + "/", dead + "; Domain=" + d);
                    cm.setCookie("https://" + d + "/", dead + "; Domain=." + d);
                }
            }
            android.webkit.WebStorage.getInstance().deleteOrigin("https://" + d);
            android.webkit.WebStorage.getInstance().deleteOrigin("http://" + d);
            int dot = d.indexOf('.');
            d = d.substring(dot + 1);
        }
        // The in-memory cookies are already gone; persisting the removal writes to disk, so it goes
        // through the same background flush as page end instead of blocking the sheet/reload on main.
        // The incognito manager is not the instance flushCookiesAsync() writes (and never persists anyway).
        if (!isolated) {
            flushCookiesAsync();
        } else {
            cm.flush();
        }
    }

    void destroy() {
        snap = null;
        if (web != null) {
            cancelPageTasks(web);
            release(web);
            web = null;
            guards = null;
            danbooruView = null;
        }
    }

    /** Address to save for the next opening. */
    String saved() {
        if (incognito) {
            return null;
        }
        String u = web != null && web.getUrl() != null ? web.getUrl() : url;
        if (u != null && u.startsWith("http")) {
            return u;
        }
        // Home screen or blank tab: comes back as the home screen (and not as about:blank).
        return pending != null && pending.startsWith("http") ? pending : Home.URL;
    }

    private static final String ARTICLE_JS = "(function(){var og=document.querySelector('meta[property=\"og:type\"]');"
            + "if(og&&/article/i.test(og.content||''))return true;"
            + "var a=document.querySelector('[itemprop=articleBody],article'),n=0;"
            + "var ps=a||document.body;if(!ps)return false;ps=ps.querySelectorAll('p');"
            + "for(var i=0;i<ps.length&&i<80;i++){var t=(ps[i].textContent||'').trim().length;if(t>80){n+=t;if(n>=900)return true;}}"
            + "return n>=900;})()";

    private void checkReadable(WebView v, String u) {
        // Fast navigation/redirect or a tab that slept: does not waste JS on the page that already left.
        if (v == null || v != web || u == null || !(u.equals(url) || Home.is(u))) {
            return;
        }
        v.evaluateJavascript(ARTICLE_JS, r -> {
            if (u.equals(url) || Home.is(u)) {
                boolean now = "true".equals(r);
                if (now != readable) {
                    readable = now;
                    act.changed(this);
                }
            }
        });
    }

    void reload() {
        if (web == null) {
            return;
        }
        if (isHome()) {
            loadHome();
        } else {
            web.reload();
        }
    }

    /** Assembled page scripts per (ads, simple, desktop) combination: same constants, built once instead of on every page. */
    private static final String[] INJECT_JS = new String[8];

    private static String injectJs(boolean ads, boolean simple, boolean desktop) {
        int mask = (ads ? 1 : 0) | (simple ? 2 : 0) | (desktop ? 4 : 0);
        String hit = INJECT_JS[mask];
        if (hit != null) {
            return hit;
        }
        StringBuilder all = new StringBuilder();
        if (ads) {
            all.append(AdBlock.CSS_JS).append(';').append(HIDE_JS).append(';');
        }
        all.append(PULL_JS).append(MEDIA_JS);
        if (simple) {
            all.append(STILL_JS);
        }
        if (!desktop) {
            all.append(VIEWPORT_JS);
        }
        String out = all.toString();
        INJECT_JS[mask] = out;
        return out;
    }

    private void inject(String u) {
        if (web == null || u == null || injectedId == loadId) {
            return;
        }
        injectedId = loadId;
        // New page: the previous one's media is already gone; the media notice applies again when this one plays something.
        played = false;
        String hu = host(u);
        // Pinterest does not use the page's ad hider: its observer weighed on scrolling.
        boolean ads = rule(SiteRules.ADS) && !Pinterest.isSite(hu);
        boolean simple = Store.simple(act);
        if (ads && !simple && !desktop) {
            if (url != null && url.startsWith("http")) {
                // Common case: ads + pager + classes in a single ready constant text.
                pagerInjected = loadId;
                web.evaluateJavascript(adsPager(pagerMask()), null);
            } else {
                web.evaluateJavascript(ADS_BASE_MOBILE_JS, null);
            }
            pinInject(false, hu);
            return;
        }
        String js = injectJs(ads, simple, desktop);
        if (!js.isEmpty()) {
            web.evaluateJavascript(js, null);
        }
        pinInject(false, hu);
    }

    /** What the page asks the app to hide ads (rules from the filter lists). */
    private final class Hide {
        /** The top is usually the same on every image of the page: avoids parsing the address for each one. */
        private String lastTop;
        private String lastTopHost = "";

        private String topHost(String top) {
            if (top == null) {
                return "";
            }
            if (!top.equals(lastTop)) {
                lastTop = top;
                lastTopHost = host("https://" + top);
            }
            return lastTopHost;
        }

        @android.webkit.JavascriptInterface
        public String hideBegin(String host, String top) {
            return rule(SiteRules.ADS) ? AdBlocker.cosmetic().begin(host, top) : "";
        }

        @android.webkit.JavascriptInterface
        public String hideMatch(String host, String tokens) {
            return rule(SiteRules.ADS) ? AdBlocker.cosmetic().match(host, tokens) : "";
        }

        @android.webkit.JavascriptInterface
        public boolean hideBlocked(String src, String top) {
            return rule(SiteRules.ADS) && AdBlocker.shouldBlock(src, topHost(top));
        }

        /** The page's media script notifies through here when a video or audio starts playing. */
        @android.webkit.JavascriptInterface
        public void media() {
            played = true;
        }
    }

    private static final String HIDE_JS = """
(function(){
var host=location.hostname;
if(!host||window.__neonHide||!window.LuneHide)return;
Object.defineProperty(window,'__neonHide',{value:true});
var B=LuneHide,top=host,up=location.ancestorOrigins;
try{if(up&&up.length)top=new URL(up[up.length-1]).hostname||host;}catch(e){}
var css=B.hideBegin(host,top);
if(!css)return;
var generic=css.charAt(0)==='g',sheet=new CSSStyleSheet();
sheet.replaceSync(css.slice(1));css='';
// Rules that arrive later go to another sheet: redoing the first one rereads thousands of selectors.
var extra=generic?new CSSStyleSheet():null;
function keep(){var a=document.adoptedStyleSheets;if(!a.includes(sheet))document.adoptedStyleSheets=a.concat(extra?[sheet,extra]:[sheet]);}
keep();
function gone(e){
var t=e.target,n=t&&t.tagName;
if(n!==(e.type==='error'?'IMG':'IFRAME'))return;
var s=t.currentSrc||t.src;
if(/^https?:/.test(s)&&B.hideBlocked(s,top))t.style.setProperty('display','none','important');
}
document.addEventListener('error',gone,true);
document.addEventListener('load',gone,true);
if(!generic){document.addEventListener('DOMContentLoaded',keep);return;}
var seen=new Set(),fresh=[],queue=[],timer=0;
function note(t){if(!seen.has(t)){seen.add(t);fresh.push(t);}}
function see(el){
if(el.id&&typeof el.id==='string')note('#'+el.id);
var c=el.classList;
if(c)for(var i=0;i<c.length;i++)note('.'+c[i]);
}
var soon=false;
function early(){if(soon)flush();}
function flush(){
clearTimeout(timer);timer=0;soon=false;
var q=queue;queue=[];
if(q.length>300)q=[document.documentElement];
q.forEach(function(el){if(!el||!el.isConnected)return;see(el);el.querySelectorAll('[id],[class]').forEach(see);});
if(fresh.length){
var more=B.hideMatch(host,fresh.join('\\n'));
fresh=[];
if(more)more.split('\\n').forEach(function(r){if(r)try{extra.insertRule(r,extra.cssRules.length);}catch(e){}});
if(seen.size>50000)seen.clear();
}
keep();
}
new MutationObserver(function(list){
list.forEach(function(m){
if(m.type==='attributes')see(m.target);
else m.addedNodes.forEach(function(n){if(n.nodeType===1)queue.push(n);});
});
if(!queue.length&&!fresh.length)return;
// Before each frame: nothing flickers, and the several waves of the load become a single query to the app.
if(document.readyState==='loading'){if(!soon){soon=true;requestAnimationFrame(early);setTimeout(early,120);}}
else if(!timer)timer=setTimeout(flush,40);
}).observe(document,{childList:true,subtree:true,attributes:true,attributeFilter:['class','id']});
queue.push(document.documentElement);flush();
})();
""";

    /** A page without a viewport appeared tiny (desktop width): forces the screen width, without zoom. */
    private static final String VIEWPORT_JS = "(function(){var m=document.querySelector('meta[name=viewport]');"
            + "if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);"
            + "m.content='width=device-width,initial-scale=1';}"
            + "else if(!/width=/.test(m.content)){m.content='width=device-width,'+m.content;}})();";

    // Tells the app when the finger starts inside something that scrolls by itself (audio list, menu, box): then pulling does not refresh.
    private static final String PULL_JS = "(function(){if(window.__lunepl)return;window.__lunepl=1;"
            + "var W=function(){return innerWidth},H=function(){return innerHeight};"
            // a scroller that fills the whole screen is the page itself: only blocks if it already scrolled down; smaller ones (lists, panels) always block
            + "function big(e){var r=e.getBoundingClientRect();return r.width>=W()*0.9&&r.height>=H()*0.6&&r.top<H()*0.35;}"
            + "function f(t){var d=document.scrollingElement;for(var e=t;e&&e.nodeType===1&&e!==document.body&&e!==document.documentElement;e=e.parentElement){"
            + "if(e===d)break;var o=getComputedStyle(e).overflowY;"
            + "if((o==='auto'||o==='scroll'||o==='overlay')&&e.scrollHeight>e.clientHeight+2){if(big(e)){if(e.scrollTop>0)return true;}else return true;}}return false;}"
            + "function m(){var l=document.querySelectorAll('ytm-bottom-sheet-renderer,tp-yt-paper-dialog,[role=dialog][aria-modal=true],dialog[open]');"
            + "for(var i=0;i<l.length;i++){var r=l[i].getBoundingClientRect();if(r.height>60&&r.width>60&&getComputedStyle(l[i]).visibility!=='hidden')return true;}return false;}"
            + "addEventListener('touchstart',function(ev){try{LunePull.inner(f(ev.target)||m());}catch(x){}},{capture:true,passive:true});})();";

    // Simple mode: no animation or transition on pages, so it does not weigh or distract.
    private static final String STILL_JS = "(function(){if(document.getElementById('b2still'))return;var s=document.createElement('style');s.id='b2still';"
            + "s.textContent='*,*::before,*::after{animation-duration:0s!important;animation-delay:0s!important;transition-duration:0s!important;transition-delay:0s!important;scroll-behavior:auto!important}';"
            + "(document.head||document.documentElement).appendChild(s);})();";

    /** Tells the app when the page starts playing media: tab switching only sends the pause JavaScript to tabs that need it. */
    private static final String MEDIA_JS = "(function(){if(window.__lunem)return;window.__lunem=1;"
            + "var f=function(e){var t=e.target;if(t&&(t.tagName==='VIDEO'||t.tagName==='AUDIO'))try{LuneHide.media();}catch(x){}};"
            + "document.addEventListener('play',f,true);document.addEventListener('playing',f,true);"
            + "var l=document.querySelectorAll('video,audio');for(var i=0;i<l.length;i++){if(!l[i].paused&&!l[i].ended)try{LuneHide.media();}catch(x){}}})();";

    private static final String ADS_BASE_MOBILE_JS = AdBlock.CSS_JS + ";" + HIDE_JS + ";" + PULL_JS + ";" + VIEWPORT_JS + ";" + MEDIA_JS;
    private static final byte[] EMPTY_BODY = new byte[0];
    private static final byte[] EMPTY_JSON = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private final WebViewClient client = new WebViewClient() {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            // On Pinterest, images are hundreds of their own requests: skips the filter lists (it was the biggest source of delay).
            Uri url = r.getUrl();
            String rh = url.getHost();
            String ph = pageHost;
            if (rh != null && ph != null && (rh.endsWith("pinimg.com") || rh.endsWith("pinterest.com")) && Pinterest.isSite(ph)) {
                return null;
            }
            boolean main = r.isForMainFrame();
            if (!main && Threats.blocks(act, rh)) {
                blocked++;
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(EMPTY_BODY));
            }
            // Light X: telemetry requests (jot, promoted_content/log) are of no use to the person — empty response right away.
            String asked = null;
            if (!main && ph != null && XSite.isSite(ph) && Store.flag(act, "x_lite", true)) {
                asked = url.toString();
                if (XSite.isTelemetry(asked)) {
                    return new WebResourceResponse("application/json", "utf-8", new ByteArrayInputStream(EMPTY_JSON));
                }
            }
            // The page's own host can never be ad-blocked here: AdBlocker.shouldBlock returns false for it at once
            // and AdBlock.hostVerdict is -1 (same site), so both scans always miss. Skipping them saves the address
            // string, the ADS rule lookup and the host scans on every same-host sub-resource (the majority of them).
            if (ph != null && !ph.isEmpty() && rh != null && rh.equals(ph)) {
                return null;
            }
            if (asked == null) {
                asked = main || !rule(SiteRules.ADS) ? null : url.toString();
            } else if (!rule(SiteRules.ADS)) {
                asked = null;
            }
            boolean hit = asked != null && AdBlocker.shouldBlock(asked, rh, ph);
            if (!hit && asked != null) {
                // AdBlock's address tokens are a subset of AdBlocker's: when that scan already ran here and found
                // nothing, scanning the address again for the subset only repeats the pass. Its host verdict still runs.
                int verdict = AdBlock.hostVerdict(rh, ph);
                hit = verdict == 1 || (verdict == 0 && !AdBlocker.tokensTested() && AdBlock.tokens(asked));
            }
            if (hit) {
                blocked++;
                Store.addBlocked(act);
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(EMPTY_BODY));
            }
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            String s = u.getScheme();
            if ("http".equals(s) || "https".equals(s)) {
                String us = u.toString();
                if (r.isForMainFrame() && adPage(us, host(u))) {
                    blocked++;
                    Store.addBlocked(act);
                    act.adBlocked(Tab.this, us, false);
                    return true;
                }
                return false;
            }
            if (!"about".equals(s) && r.hasGesture()) {
                act.askExternal(Tab.this, u);
            }
            return !"about".equals(s);
        }

        @Override
        public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
            // The process that draws the page died (the system killed it for memory or the page crashed).
            // Without handling it here, Android closes the whole app too: the tab is released and reopened in a new instance.
            String back = Home.URL;
            if (url != null && url.startsWith("http")) {
                back = url;
            } else if (pending != null && pending.startsWith("http")) {
                back = pending;
            }
            pending = back;
            url = Home.URL.equals(back) ? "" : back;
            pageHost = host(url);
            loading = false;
            WebView dead = web != null ? web : v;
            if (web != null) {
                cancelPageTasks(web);
            } else {
                cancelPageTasks(v);
            }
            if (dead != null) {
                if (dead.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) dead.getParent()).removeView(dead);
                }
                try {
                    dead.destroy();
                } catch (Throwable ignored) {
                }
            }
            web = null;
            guards = null;
            danbooruView = null;
            try {
                act.recoverTab(Tab.this);
            } catch (RuntimeException ignored) {
            }
            return true;
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, android.webkit.WebResourceError e) {
            Uri ru = r.getUrl();
            String ruStr = ru.toString();
            if (r.isForMainFrame() && adPage(ruStr, host(ru))) {
                blocked++;
                act.adBlocked(Tab.this, ruStr, true);
                return;
            }
            if (r.isForMainFrame() && httpTried != null && ruStr.equals("https://" + httpTried.substring(7))) {
                String plain = httpTried;
                if (e.getErrorCode() == android.webkit.WebViewClient.ERROR_HOST_LOOKUP || PLAIN_OK.contains(host(plain))) {
                    v.loadUrl(plain);
                } else {
                    act.askInsecure(Tab.this, plain);
                }
            }
        }

        @Override
        public void onPageStarted(WebView v, String u, Bitmap icon) {
            // Pending checks from the previous page are no longer useful: the new page schedules its own.
            cancelPageTasks(v);
            if (u != null && u.startsWith("http")) {
                wantHome = false;
            }
            url = Home.is(u) || (wantHome && blank(u)) ? "" : u;
            String hu = host(u);
            if (u != null && u.startsWith("http")) {
                int danger = Threats.checkHost(act, hu);
                if (danger != 0) {
                    v.stopLoading();
                    act.threat(Tab.this, u, danger);
                    return;
                }
            }
            if (u != null && u.startsWith("http") && adPage(u, hu)) {
                v.stopLoading();
                blocked++;
                Store.addBlocked(act);
                act.adBlocked(Tab.this, u, false);
                return;
            }
            // https first: tries the secure version once; if it does not open, goes back to the one it was on.
            if (u != null && u.startsWith("http://") && Shield.on(act, Shield.HTTPS) && !u.equals(httpTried) && !Shield.local(hu) && !PLAIN_OK.contains(hu)) {
                httpTried = u;
                v.stopLoading();
                v.loadUrl("https://" + u.substring(7));
                return;
            }
            // With the document start script registered, the WebView already runs it by itself on each new page.
            if (guards == null) {
                String inject = Shield.script(act);
                if (!inject.isEmpty()) {
                    v.evaluateJavascript(inject, null);
                }
            }
            readable = false;
            pinCount = 0;
            pinSheet = false;
            pinAuto = false;
            pinBoard = false;
            pinBoardProgress = 0;
            pinBoardReady = 0;
            loadId++;
            pageHost = hu;
            applySite();
            act.changed(Tab.this);
        }

        /** Pinterest changes page (search, pin) without reloading: ensures the script and updates the address. */
        @Override
        public void doUpdateVisitedHistory(WebView v, String u, boolean isReload) {
            if (u == null || Home.is(u)) {
                return;
            }
            url = u;
            pageHost = host(u);
            if (!isReload && !incognito && !quiet && u.startsWith("http")) {
                // a page that loads for real is stored when it finishes; here, the ones that only swap the address
                // Only the latest visit check stays queued: rapid SPA navigations used to stack one per address.
                if (visitTask != null) {
                    v.removeCallbacks(visitTask);
                }
                Runnable visit = () -> {
                    if (v == web && u.equals(url) && v.getProgress() == 100) {
                        Store.historyVisit(act, u, v.getTitle());
                    }
                };
                visitTask = visit;
                v.postDelayed(visit, 1200);
            }
            act.spaNav();
            pinInject();
            if (System.currentTimeMillis() < pinBlurUntil && Pinterest.isSite(pageHost) && web != null) {
                pinQuiet();
                // After a search made by the app's button, Pinterest sometimes focuses its box and opens the suggestions.
                // A new SPA address replaces the previous batch instead of stacking another set of delayed checks.
                if (pinFocusTasks != null) {
                    for (Runnable task : pinFocusTasks) {
                        web.removeCallbacks(task);
                    }
                }
                pinFocusTasks = new Runnable[PIN_FOCUS_MS.length];
                for (int i = 0; i < PIN_FOCUS_MS.length; i++) {
                    int ms = PIN_FOCUS_MS[i];
                    Runnable focusTask = () -> {
                        if (web == null || v != web) {
                            return;
                        }
                        // Removes focus from the search box, closes the suggestions (Esc) and says where the page is.
                        web.evaluateJavascript("(function(){var a=document.activeElement;if(a&&a!==document.body&&a.blur)a.blur();"
                                + "try{document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',keyCode:27,bubbles:true}));}catch(e){}"
                                + "return location.pathname;})()", r -> {
                            // If it still ended up outside the results (its searches), redoes the search once.
                            if (r != null && web != null && v == web && pinSearchUrl != null && pinRetry < 1 && !r.contains("/search/") && !r.contains("/pin/")) {
                                pinRetry++;
                                web.loadUrl(pinSearchUrl);
                            }
                        });
                    };
                    pinFocusTasks[i] = focusTask;
                    web.postDelayed(focusTask, ms);
                }
            }
            act.changed(Tab.this);
        }

        @Override
        public void onPageCommitVisible(WebView v, String u) {
            if (guards == null) {
                String shield = Shield.script(act);
                if (!shield.isEmpty()) {
                    v.evaluateJavascript(shield, null);
                }
            }
            inject(u);
        }

        @Override
        public void onPageFinished(WebView v, String u) {
            // Saves cookies to disk in the background: without that the login disappears if the app closes, but on screen it blocked the end of the page.
            flushCookiesAsync();
            act.tabsChanged();
            // The WebView sometimes ends on about:blank when reopening the app: the home screen is loaded again (up to 2 times).
            if (wantHome && !Home.is(u) && blank(u) && homeTries < 2) {
                homeTries++;
                v.loadDataWithBaseURL(Home.BASE, Home.html(act), "text/html", "utf-8", null);
                return;
            }
            if (Home.is(u)) {
                homeTries = 0;
            }
            url = Home.is(u) || (wantHome && blank(u)) ? "" : u;
            inject(u);
            String pageH = u == null ? "" : host(u);
            if (u != null && u.startsWith("http") && Store.autoTranslateHas(act, pageH)) {
                act.translateOn(Tab.this);
            }
            if (System.currentTimeMillis() < pinBlurUntil && Pinterest.isSite(pageH)) {
                pinQuiet();
            }
            // The script may have dropped on the previous page ('commit visible' arrives early): re-applies on sites that have a script.
            if (needsPinRetry(pageH)) {
                pinInject(false, pageH);
                Runnable retry = () -> {
                    if (v == web) {
                        pinInject();
                    }
                };
                pinRetryTask = retry;
                v.postDelayed(retry, 450);
            }
            if (url.startsWith("http")) {
                if (!incognito && !quiet) {
                    Store.historyAdd(act, url, v.getTitle());
                }
                checkReadable(v, u);
                // Articles that load the text later: looks again, early so the reader button shows up soon.
                Runnable soon = () -> {
                    if (!readable) {
                        checkReadable(v, u);
                    }
                };
                readSoonTask = soon;
                v.postDelayed(soon, 450);
                Runnable late = () -> {
                    if (!readable) {
                        checkReadable(v, u);
                    }
                };
                readLateTask = late;
                v.postDelayed(late, 1400);
            }
            act.changed(Tab.this);
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
            // Only the page itself can ask for an exception; third-party resources are blocked silently.
            if (!host(e.getUrl()).equals(host(url))) {
                h.cancel();
                return;
            }
            act.prompts.askCertificate(h, e, () -> { });
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView v, android.webkit.HttpAuthHandler h, String authHost, String realm) {
            // A login asked by a third-party resource would be easy to confuse with the page's.
            if (!host("https://" + authHost).equals(host(url))) {
                h.cancel();
                return;
            }
            act.prompts.askLogin(h, authHost, url.startsWith("https://"));
        }
    };

    private final WebChromeClient chrome = new WebChromeClient() {
        @Override
        public void onProgressChanged(WebView v, int p) {
            act.progress(Tab.this, p);
        }

        @Override
        public void onReceivedTitle(WebView v, String t) {
            String next = t == null ? "" : t;
            if (next.equals(title)) {
                return;
            }
            title = next;
            if (!incognito && !quiet && url != null && url.startsWith("http") && url.equals(v.getUrl())) {
                Store.historyTitle(act, url, next);
            }
            act.changed(Tab.this);
        }

        /** The WebView already downloaded the site's icon when opening the page: stores it for the tab and suggestions without going to the network again. */
        @Override
        public void onReceivedIcon(WebView v, Bitmap icon) {
            if (icon == null || incognito) {
                return;
            }
            String h = pageHost;
            if (h != null && !h.isEmpty()) {
                Favicons.store(act, Tab.noWww(h), icon);
            }
        }

        /** Only opens a new tab if the user's tap asked for it: the rest is pop-up. */
        @Override
        public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
            if (!gesture) {
                blocked++;
                Store.addBlocked(act);
                return false;
            }
            Tab t = act.newTab(null, true, incognito);
            t.opener = Tab.this;
            t.wake();
            ((WebView.WebViewTransport) msg.obj).setWebView(t.web);
            msg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView v) {
            act.close(Tab.this);
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback cb) {
            // Fullscreen video is media playing: tab switching needs to pause.
            played = true;
            act.fullscreen(view, cb);
        }

        @Override
        public void onHideCustomView() {
            act.fullscreen(null, null);
        }

        @Override
        public void onPermissionRequest(android.webkit.PermissionRequest request) {
            if (Shield.on(act, Shield.PERM)) {
                request.deny();
                return;
            }
            act.prompts.askMedia(request, incognito);
        }

        @Override
        public void onPermissionRequestCanceled(android.webkit.PermissionRequest request) {
            act.prompts.cancelMedia(request);
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
            if (Shield.on(act, Shield.PERM)) {
                callback.invoke(origin, false, false);
                return;
            }
            act.prompts.askLocation(origin, callback, incognito);
        }

        @Override
        public void onGeolocationPermissionsHidePrompt() {
            act.prompts.cancelLocation();
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            return act.chooseFile(cb, p);
        }
    };

    /** What the bar shows when not typing: the domain, or the term if it is a search. */
    static String pretty(String u) {
        if (u == null || u.isEmpty()) {
            return "";
        }
        String h = Tab.noWww(host(u));
        // about:blank, data:, mailto: and the like have no query: asking for it crashed the app.
        if (h.equals("google.com") || h.equals("duckduckgo.com")) {
            Uri x = Uri.parse(u);
            if (x.isHierarchical()) {
                String q = x.getQueryParameter("q");
                if (q != null && !q.isEmpty()) {
                    return q;
                }
            }
        }
        return h.isEmpty() ? u : h;
    }

    static String host(String u) {
        if (u == null) {
            return "";
        }
        int n = u.length();
        int s;
        if (u.regionMatches(true, 0, "https://", 0, 8)) {
            s = 8;
        } else if (u.regionMatches(true, 0, "http://", 0, 7)) {
            s = 7;
        } else {
            return host(Uri.parse(u));
        }
        int e = s;
        while (e < n) {
            char c = u.charAt(e);
            if (c == '/' || c == '?' || c == '#') {
                break;
            }
            if (c == ':' || c == '@' || c == '[') {
                return host(Uri.parse(u));
            }
            e++;
        }
        if (e == s) {
            return "";
        }
        boolean up = false;
        for (int i = s; i < e; i++) {
            char c = u.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                up = true;
                break;
            }
        }
        String h = u.substring(s, e);
        return up ? h.toLowerCase(java.util.Locale.ROOT) : h;
    }

    /** The host of an already opened Uri, without opening another. */
    static String host(Uri x) {
        String h = x == null ? null : x.getHost();
        return h == null ? "" : h.toLowerCase(java.util.Locale.ROOT);
    }

    /** Whether the signature built in {@code sig} is the same as the drawn one: compares without allocating a copy of the signature. */
    static boolean sigEq(StringBuilder sig, String drawn) {
        int n = sig.length();
        if (drawn == null || drawn.length() != n) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            if (sig.charAt(i) != drawn.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** Strips "www." without compiling a regular expression on every call. */
    static String noWww(String h) {
        if (h == null) {
            return "";
        }
        return h.startsWith("www.") ? h.substring(4) : h;
    }
}
