package app.lune;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Grid with the page's images; only downloads what is checked. */
final class ImagePicker {
    private static final long RESOLVE_WAIT = 90000L;
    private static final java.util.concurrent.ThreadPoolExecutor LOADER = new java.util.concurrent.ThreadPoolExecutor(
            10, 10, 30L, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.PriorityBlockingQueue<>());
    private static final java.util.concurrent.atomic.AtomicLong ORDER = new java.util.concurrent.atomic.AtomicLong();
    /** Times a thumbnail is requested before giving up. */
    private static final int TRIES = 3;
    /** How many thumbnails past the ones on the grid are already being fetched. */
    private static final int AHEAD = 24;
    /** In KB. Persists between openings of the sheet; incognito tabs use only one of them. */
    private static final LruCache<String, Bitmap> SEEN = thumbs();
    /** File sizes already asked of the server this session: reopening the sheet/sorting does not repeat the network. */
    private static final android.util.LruCache<String, Long> PROBED = new android.util.LruCache<>(4096);

    private static LruCache<String, Bitmap> thumbs() {
        // 48 MB per device: the old cap (96 MB) weighed on low-memory phones.
        return new LruCache<>(48 * 1024) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return Math.max(1, b.getByteCount() / 1024);
            }
        };
    }

    /** Separate from thumbnails, so sizes don't hold back images. */
    private static final ExecutorService SIZES = Executors.newFixedThreadPool(4);
    private static final int BOORU_AHEAD = 60;
    private static final Map<String, java.util.function.Consumer<JSONObject>> WAITING = new java.util.HashMap<>();

    private static final int TURN_STEP = 120;
    private static final int TURN_MAX = 25000 / TURN_STEP;

    private final Context context;
    /** The tab chosen in the strip; the arrows turn its page. */
    private Tab tab;
    private final Host actions;
    private final android.webkit.CookieManager cookies;
    /** Those of the visible page, or of all tabs together. */
    private List<PageImage> all = new ArrayList<>();
    /** Those from all pages seen in this sheet: going back to a page keeps what was checked on it. */
    private final Map<String, PageImage> known = new LinkedHashMap<>();
    private List<PageImage> shown = new ArrayList<>();
    private final Set<PageImage> chosen = new LinkedHashSet<>();
    private final LruCache<String, Bitmap> cache;
    private final Map<String, Thumb> loading = new java.util.HashMap<>();
    private final Map<String, Integer> failures = new java.util.HashMap<>();
    private final Dialog dialog;
    private final Reel grid;
    private final Place place;
    /** Only appears when there is nothing to show. */
    private final TextView empty;
    private final LinearLayout imagesTab;
    private final LinearLayout videosTab;
    private final BrowserIcon sortBtn;
    private final BrowserIcon largeBtn;
    private final BrowserIcon allBtn;
    private final LinearLayout download;
    private final TextView downloadText;
    /** 0 the page's order, 1 largest first, 2 smallest first. */
    private volatile int order;
    /** 0 everything, 1 images only, 2 videos only. */
    private int type;
    private int measuring;
    private boolean large;
    private boolean wantLarge = true;
    private volatile boolean closed;
    private FrameLayout prevBtn;
    private FrameLayout nextBtn;
    /** Turning the page. */
    private boolean turning;

    /** How many tabs open at once when combining all. */
    private static final int OPEN_AT_ONCE = 2;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final List<Tab> tabs = new ArrayList<>();
    /** Images of each tab already read, in the order they arrived. */
    private final Map<Tab, List<PageImage>> found = new LinkedHashMap<>();
    private final Set<Tab> collecting = new java.util.HashSet<>();
    /** Tabs that were asleep and were woken by this sheet, with the scroll they had. */
    private final Map<Tab, Integer> woken = new java.util.HashMap<>();
    private final Map<Tab, TextView> chips = new java.util.HashMap<>();
    private TextView allChip;
    /** All tabs together. */
    private boolean everything;
    /** Downloads still waiting for the originals' addresses; until then the tabs stay awake and on the same page. */
    private int resolving;

    /** What the sheet asks of the app. */
    interface Host {
        List<Tab> tabs();

        Tab activeTab();

        void downloadImages(Map<Tab, Map<String, String>> files);
    }

    static void show(Context context, Tab tab, Host actions) {
        // The sheet colors follow the current theme; without this they'd stay the last theme anyone synced (black).
        Palette.sync();
        tab.web.evaluateJavascript(ImagePickerScripts.rated(ImagePickerScripts.OPENED, context), raw -> {
            JSONObject found;
            try {
                found = new JSONObject(raw);
            } catch (JSONException e) {
                found = new JSONObject();
            }
            JSONArray list = found.optJSONArray("l");
            new ImagePicker(context, tab, actions, PageImage.parse(list != null ? list : new JSONArray(), tab), found.optJSONObject("p"));
        });
    }

    private ImagePicker(Context context, Tab tab, Host actions, Map<String, PageImage> pics, JSONObject rule) {
        this.context = context;
        this.tab = tab;
        this.actions = actions;
        cookies = tab.cookies();
        cache = tab.incognito ? thumbs() : SEEN;
        previews = Store.videoPreview(context);
        dialog = BrowserSheets.dockDialog(context);
        LinearLayout root = BrowserSheets.dockContainer(context);
        root.setPadding(dp(12), 0, dp(12), 0);

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        View handle = new View(context);
        handle.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x30), 0, 0, dp(2)));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(36), dp(4));
        handleLp.setMargins(0, dp(8), 0, dp(10));
        top.addView(handle, handleLp);

        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout kinds = new LinearLayout(context);
        kinds.setPadding(0, dp(2), dp(4), dp(2));
        kinds.setBackground(null);
        imagesTab = kindTab(kinds, BrowserIcon.IMAGES, 1);
        videosTab = kindTab(kinds, BrowserIcon.FILM, 2);
        // Cache: multi-page reads already made (1 – 20000, popular, searches), to reopen without redoing.
        BrowserIcon cacheBtn = tool(kinds, () -> showCache(kinds));
        paintTool(cacheBtn, BrowserIcon.LAYERS, false, "Page cache");
        cacheBtn.setOnLongClickListener(v -> {
            CACHE.values().removeIf(k -> k.tab == tab && crawls.get(tab) != k.crawl);
            Notice.show(context, "Cache of this tab cleared");
            return true;
        });
        // Only on Danbooru popular. Calendar: one tap rolls another consecutive period (year, month or week).
        // Dice: one tap scatters random periods between 2006 and today. Holding either one chooses how to roll.
        diceBtn = tool(kinds, () -> {
            if (turning) {
                Notice.show(context, "Wait for the page to open");
                return;
            }
            applyPopular(PopularRange.roll(context));
        });
        paintTool(diceBtn, BrowserIcon.CALENDAR, false, "Roll a year, month or week");
        diceBtn.setOnLongClickListener(v -> {
            WheelView.choose(context, "Roll by", PopularRange.DICE, Store.popDice(context), which -> {
                Store.setPopDice(context, which);
                Notice.show(context, "Now rolling " + PopularRange.DICE[which].toLowerCase(java.util.Locale.ROOT));
            });
            return true;
        });
        mixBtn = tool(kinds, () -> {
            if (turning) {
                Notice.show(context, "Wait for the page to open");
                return;
            }
            applyPopular(PopularRange.scatter(context));
        });
        paintTool(mixBtn, BrowserIcon.DICE, false, "Random images from 2006 to today");
        mixBtn.setOnLongClickListener(v -> {
            WheelView.choose(context, "Random from 2006 to today", PopularRange.MIX, Store.popMix(context), which -> {
                Store.setPopMix(context, which);
                Notice.show(context, PopularRange.MIX[which]);
            });
            return true;
        });
        diceBtn.setVisibility(View.GONE);
        mixBtn.setVisibility(View.GONE);
        bar.addView(kinds, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        bar.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout tools = new LinearLayout(context);
        tools.setPadding(dp(4), dp(2), 0, dp(2));
        tools.setBackground(null);
        bar.addView(tools, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        largeBtn = tool(tools, () -> {
            wantLarge = large = !large;
            filter();
        });
        sortBtn = tool(tools, () -> {
            order = (order + 1) % 3;
            filter();
        });
        allBtn = tool(tools, () -> {
            List<PageImage> rest = markable();
            if (chosen.containsAll(rest)) {
                shown.forEach(chosen::remove);
            } else {
                chosen.addAll(rest);
            }
            refresh();
        });
        top.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addPages(top);
        boolean several = addTabs(top);
        top.setPadding(0, 0, 0, dp(6));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        BrowserSheets.dragToClose(top, root, dialog::dismiss);

        FrameLayout stage = new FrameLayout(context);
        place = new Place();
        grid = new Reel();
        // The stage extends over the sheet's right margin, where the thread is: it doesn't cover the images.
        int gutter = dp(12);
        FrameLayout.LayoutParams gridLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gridLp.rightMargin = gutter;
        stage.addView(grid, gridLp);
        empty = BrowserSheets.label(context, "Nothing here. Scroll the page to load more.", 14, Palette.alpha(Palette.text, 0xA6), false);
        empty.setGravity(Gravity.CENTER);
        stage.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Floats over the grid and only exists when something is checked.
        download = new LinearLayout(context);
        download.setGravity(Gravity.CENTER);
        download.setPadding(dp(18), 0, dp(18), 0);
        download.setBackground(Palette.ripple(Palette.roundRect(Palette.accent, 0, 0, dp(26)), 0x44FFFFFF));
        download.setElevation(dp(8));
        
        int ink = Palette.contrastingText(Palette.accent);
        download.addView(new BrowserIcon(context, BrowserIcon.ARROW_DOWN, ink), new LinearLayout.LayoutParams(dp(26), dp(26)));
        downloadText = BrowserSheets.label(context, "", 15, ink, true);
        downloadText.setPadding(dp(8), 0, 0, 0);
        downloadText.setFontFeatureSettings("tnum");
        download.addView(downloadText);
        download.setOnClickListener(v -> start(new ArrayList<>(chosen)));
        download.setVisibility(View.GONE);
        Palette.springy(download);
        FrameLayout.LayoutParams downloadLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.BOTTOM);
        downloadLp.setMargins(dp(8), 0, dp(20), dp(14));
        stage.addView(download, downloadLp);
        stage.addView(place, new FrameLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (context.getResources().getDisplayMetrics().heightPixels * (several ? 0.62f : 0.68f)));
        stageLp.rightMargin = -gutter;
        root.setClipToPadding(false);
        root.addView(stage, stageLp);
        dialog.setOnDismissListener(d -> {
            closed = true;
            keepCrawls();
            place.flush();
            playing = null;
            dropPlayer();
            if (pagesSpin != null) {
                pagesSpin.cancel();
            }
            if (resolving == 0) {
                restAll();
            }
        });
        take(tab, pics);
        keepRule(tab, rule);
        restoreCrawls();
        view(false);
        BrowserSheets.presentDock(dialog, root, 0x59);
        frost(root);
        learnAhead(tab);
        findPages(0);
    }

    /** Keeps the tab's images; those that have been through here stay the same, with the check mark. */
    private void take(Tab from, Map<String, PageImage> pics) {
        List<PageImage> list = new ArrayList<>();
        for (Map.Entry<String, PageImage> e : pics.entrySet()) {
            PageImage before = known.putIfAbsent(e.getKey(), e.getValue());
            list.add(before != null ? before : e.getValue());
        }
        found.put(from, list);
    }

    /** Builds the grid with the chosen tab or with all of them. */
    private void view(boolean keepPlace) {
        if (everything) {
            Set<PageImage> pics = new LinkedHashSet<>();
            found.values().forEach(pics::addAll);
            all = new ArrayList<>(pics);
        } else {
            List<PageImage> list = found.get(tab);
            all = list == null ? new ArrayList<>() : new ArrayList<>(list);
        }
        int bigs = 0;
        for (PageImage p : all) {
            bigs += p.big() ? 1 : 0;
        }
        large = wantLarge && bigs > 0;
        largeBtn.setVisibility(bigs > 0 && bigs < all.size() ? View.VISIBLE : View.GONE);
        boolean busy = everything ? found.size() < tabs.size() : collecting.contains(tab);
        empty.setText(busy ? "Looking for images…" : "Nothing here. Scroll the page to load more.");
        filter(keepPlace);
        paintTabs();
        paintPages();
    }

    // ---- All pages ----

    private static final int PAGES_AT_ONCE = 6;
    private static final long PAGE_WAIT = 25000L;
    private final Map<Tab, JSONObject> rules = new java.util.HashMap<>();
    /** A saved multi-page read: stays valid while the tab exists, even with the sheet closed. */
    private static final class Cached {
        final Tab tab;
        final PageCrawl crawl;
        final String url;
        final long time = System.currentTimeMillis();
        boolean running;

        Cached(Tab tab, PageCrawl crawl, String url, boolean running) {
            this.tab = tab;
            this.crawl = crawl;
            this.url = url;
            this.running = running;
        }

        String key() {
            return System.identityHashCode(tab) + "|" + crawl.host + "|" + crawl.rule.optString("t") + "|" + crawl.from + "-" + crawl.to;
        }
    }

    private static final Map<String, Cached> CACHE = new LinkedHashMap<>();

    /** On close: what was in flight becomes "missing" and the read stays in the cache for when the sheet returns. */
    private void keepCrawls() {
        for (Map.Entry<Tab, PageCrawl> e : crawls.entrySet()) {
            PageCrawl c = e.getValue();
            if (c.pages.isEmpty() && c.next <= c.first) {
                continue;
            }
            stash(e.getKey(), c, !c.stopped && c.active());
        }
    }

    /** Stores a read in the cache. Every read that leaves the sheet (replaced, undone or closed) goes through here, so none is lost. */
    private static void stash(Tab t, PageCrawl c, boolean running) {
        if (c.pages.isEmpty() && c.next <= c.first) {
            return;
        }
        c.stopped = true;
        for (int page = c.first; page < c.next; page++) {
            if (!c.pages.containsKey(page)) {
                c.lost.add(page);
            }
        }
        c.flying = 0;
        Cached k = new Cached(t, c, t.url, running);
        CACHE.remove(k.key());
        CACHE.put(k.key(), k);
    }

    /** On open: resumes the latest read the tab already had, in the same search, and continues where it stopped. */
    private void restoreCrawls() {
        java.util.Set<Tab> alive = new java.util.HashSet<>(actions.tabs());
        CACHE.values().removeIf(k -> !alive.contains(k.tab));
        JSONObject rule = rules.get(tab);
        if (rule == null || crawls.containsKey(tab)) {
            return;
        }
        Cached best = null;
        for (Cached k : CACHE.values()) {
            if (k.tab == tab && k.crawl.rule.optString("t").equals(rule.optString("t")) && k.crawl.host.equals(Tab.host(tab.url))) {
                best = k;
            }
        }
        if (best != null) {
            adopt(best, best.running);
        }
    }

    /** Puts a saved read on the sheet; resuming means fetching again only what was missing and what hasn't arrived yet. */
    private void adopt(Cached k, boolean resume) {
        PageCrawl c = k.crawl;
        PageCrawl old = crawls.get(k.tab);
        if (old != null && old != c) {
            stash(k.tab, old, false);
        }
        rules.put(k.tab, c.rule);
        crawls.put(k.tab, c);
        c.stopped = !resume;
        MAIN.post(() -> {
            if (closed || crawls.get(k.tab) != c) {
                return;
            }
            if (resume) {
                List<Integer> again = new ArrayList<>(c.lost);
                c.lost.clear();
                c.flying += again.size();
                again.forEach(page -> fetch(c, page, 0));
            }
            pump();
            gathered();
        });
    }

    /** The cache: what is being read now and what was read other times, to open back up. */
    private void showCache(View anchor) {
        List<Cached> list = new ArrayList<>(CACHE.values());
        for (Map.Entry<Tab, PageCrawl> e : crawls.entrySet()) {
            Cached live = new Cached(e.getKey(), e.getValue(), e.getKey().url, false);
            list.removeIf(k -> k.crawl == e.getValue());
            list.add(live);
        }
        list.removeIf(k -> k.crawl.pages.isEmpty());
        java.util.Collections.sort(list, (a, b) -> Long.compare(b.time, a.time));
        if (list.isEmpty()) {
            Notice.show(context, "Nothing in the cache yet: combine several pages first");
            return;
        }
        android.app.Dialog sheet = BrowserSheets.dockDialog(context);
        LinearLayout root = BrowserSheets.dockContainer(context);
        // Header: title with the count, trash to empty everything and close.
        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(4), 0, 0, dp(10));
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(BrowserSheets.label(context, "Page cache", 20, Palette.text, true));
        TextView count = BrowserSheets.label(context, "", 12, Palette.alpha(Palette.text, 0xA6), false);
        titles.addView(count);
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        BrowserIcon wipe = round(BrowserIcon.TRASH, "Empty cache", Palette.alpha(0xFFFF453A, 0xFF));
        BrowserIcon close = round(BrowserIcon.CLOSE, "Close", Palette.text);
        close.setOnClickListener(v -> sheet.dismiss());
        head.addView(wipe, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        closeLp.leftMargin = dp(8);
        head.addView(close, closeLp);
        root.addView(head);
        BrowserSheets.dragToClose(head, root, sheet::dismiss);

        LinearLayout items = new LinearLayout(context);
        items.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(items);
        int maxH = context.getResources().getDisplayMetrics().heightPixels * 55 / 100;
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (scroll.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = maxH;
                scroll.setLayoutParams(lp);
            }
        });
        Runnable[] recount = new Runnable[1];
        recount[0] = () -> {
            int n = items.getChildCount();
            count.setText(n == 1 ? "1 saved read" : n + " saved reads");
            if (n == 0) {
                sheet.dismiss();
            }
        };
        wipe.setOnClickListener(v -> {
            CACHE.clear();
            for (Cached k : list) {
                if (crawls.get(k.tab) == k.crawl) {
                    k.crawl.stopped = true;
                    crawls.remove(k.tab);
                    found.put(k.tab, k.crawl.base);
                }
            }
            view(false);
            findPages(0);
            Notice.show(context, "Cache emptied");
            sheet.dismiss();
        });

        for (Cached k : list) {
            PageCrawl c = k.crawl;
            boolean here = k.tab == tab && crawls.get(k.tab) == c;
            int n = 0;
            for (List<PageImage> l : c.pages.values()) {
                n += l.size();
            }
            String range = c.to == 0 ? "From page " + c.from + " to the end" : c.from == c.to ? "Page " + c.from : "Pages " + c.from + " – " + c.to;
            boolean reading = c.active() && !c.stopped;
            String state = reading ? "reading" : c.done() ? "complete" : "stopped";
            int stateColor = reading ? Palette.accent : c.done() ? 0xFF34D399 : Palette.alpha(Palette.text, 0x99);

            LinearLayout card = new LinearLayout(context);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(12), dp(6), dp(12));
            card.setBackground(Palette.ripple(Palette.roundRect(here ? Palette.alpha(Palette.accent, 0x26) : Palette.alpha(Palette.text, 0x10),
                    here ? Palette.alpha(Palette.accent, 0x80) : Palette.alpha(Palette.text, 0x1F), Math.max(1, dp(1)), dp(20)), Palette.alpha(Palette.text, 0x33)));

            FrameLayout tile = new FrameLayout(context);
            tile.setBackground(Palette.roundRect(Palette.alpha(Palette.accent, 0x2E), 0, 0, dp(14)));
            BrowserIcon glyph = new BrowserIcon(context, BrowserIcon.LAYERS, Palette.accent);
            glyph.setThin();
            tile.addView(glyph, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            card.addView(tile, new LinearLayout.LayoutParams(dp(46), dp(46)));

            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(12), 0, dp(8), 0);
            TextView title = BrowserSheets.label(context, range, 16, Palette.text, true);
            title.setSingleLine();
            texts.addView(title);
            TextView where = BrowserSheets.label(context, Tab.pretty(k.url), 12, Palette.alpha(Palette.text, 0xA6), false);
            where.setSingleLine();
            where.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(where);
            LinearLayout chips = new LinearLayout(context);
            chips.setGravity(Gravity.CENTER_VERTICAL);
            chips.setPadding(0, dp(6), 0, 0);
            TextView amount = BrowserSheets.label(context, grouped(n) + " images", 11, Palette.text, true);
            amount.setPadding(dp(9), dp(3), dp(9), dp(3));
            amount.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x18), 0, 0, dp(10)));
            chips.addView(amount);
            TextView status = BrowserSheets.label(context, (here ? "open · " : "") + state, 11, stateColor, true);
            status.setPadding(dp(9), dp(3), dp(9), dp(3));
            status.setBackground(Palette.roundRect(Palette.alpha(stateColor, 0x24), 0, 0, dp(10)));
            LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            statusLp.leftMargin = dp(6);
            chips.addView(status, statusLp);
            texts.addView(chips);
            card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            BrowserIcon bin = round(BrowserIcon.TRASH, "Remove from cache", 0xFFFF6B63);
            card.addView(bin, new LinearLayout.LayoutParams(dp(42), dp(42)));
            bin.setOnClickListener(v -> {
                CACHE.remove(k.key());
                if (crawls.get(k.tab) == c) {
                    c.stopped = true;
                    crawls.remove(k.tab);
                    found.put(k.tab, c.base);
                    view(false);
                    findPages(0);
                }
                card.animate().alpha(0f).translationX(dp(60)).setDuration(160L).withEndAction(() -> {
                    items.removeView(card);
                    recount[0].run();
                }).start();
            });
            card.setOnClickListener(v -> {
                sheet.dismiss();
                if (here) {
                    return;
                }
                adopt(k, false);
                if (k.tab != tab) {
                    select(k.tab);
                }
                Notice.show(context, "Cache opened: " + range.toLowerCase(java.util.Locale.ROOT));
            });
            Palette.springy(card);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(8);
            items.addView(card, cardLp);
        }
        recount[0].run();
        BrowserSheets.presentDock(sheet, root, 0x59);
    }

    private BrowserIcon round(int kind, String description, int color) {
        BrowserIcon icon = new BrowserIcon(context, kind, color);
        icon.setThin();
        icon.setContentDescription(description);
        icon.setPadding(dp(10), dp(10), dp(10), dp(10));
        icon.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(color, 0x1A), 0, 0, dp(21)), Palette.alpha(color, 0x40)));
        Palette.springy(icon);
        return icon;
    }

    private final Map<Tab, PageCrawl> crawls = new LinkedHashMap<>();
    /** Requested in "All tabs": also applies to those still opening. */
    private boolean crawlEvery;
    private int everyFrom;
    private int everyTo;
    /** Posts of each Danbooru search already counted. */
    private final Map<String, Integer> totals = new java.util.HashMap<>();
    private LinearLayout pagesRow;
    private BrowserIcon pagesClear;
    private boolean viewSoon;
    /** The video playing in the grid, or null. */
    private PageImage playing;
    private InlineVideo video;
    private String videoHost = "";
    private boolean videoPrivate;
    private int videoState;
    private float videoAt;
    private float videoLength;
    private boolean loud;
    private final boolean previews;
    /** Taps slower than this many seconds are another check. */
    private static final long TWICE = 300L;
    private PageImage tapped;
    private long tappedAt;
    private LinearLayout pagesBtn;
    private BrowserIcon pagesIcon;
    private TextView pagesTitle;
    private TextView pagesNote;
    private FrameLayout pagesTrack;
    private View pagesFill;
    private BrowserIcon pagesAct;
    /** Rolls another popular period; only appears on them. */
    private BrowserIcon diceBtn;
    private BrowserIcon mixBtn;
    /** Shortcut: combines all pages without opening the picker. */
    private BrowserIcon pagesAll;
    private android.animation.ObjectAnimator pagesSpin;
    private android.animation.ValueAnimator pagesCount;
    /** The number shown now, which climbs gradually up to counted. */
    private int counting;
    private int counted;

    private void addPages(LinearLayout top) {
        pagesRow = new LinearLayout(context);
        pagesRow.setVisibility(View.GONE);
        pagesRow.setGravity(Gravity.CENTER_VERTICAL);
        pagesRow.setPadding(dp(6), dp(4), dp(6), dp(4));
        pagesRow.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x12), Palette.alpha(Palette.text, 0x22), Math.max(1, dp(1)), dp(26)));
        prevBtn = turnButton(pagesRow, BrowserIcon.BACK, "Previous page", -1);
        pagesBtn = new LinearLayout(context);
        pagesBtn.setGravity(Gravity.CENTER_VERTICAL);
        pagesBtn.setPadding(dp(6), 0, dp(2), 0);
        pagesIcon = new BrowserIcon(context, BrowserIcon.LAYERS, Palette.text);
        pagesIcon.setThin();
        pagesIcon.setPadding(dp(7), dp(7), dp(7), dp(7));
        pagesBtn.addView(pagesIcon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout middle = new LinearLayout(context);
        middle.setOrientation(LinearLayout.VERTICAL);
        pagesTitle = BrowserSheets.label(context, "", 16, Palette.text, true);
        pagesTitle.setSingleLine(true);
        pagesTitle.setFontFeatureSettings("tnum");
        pagesNote = BrowserSheets.label(context, "", 11, Palette.text, false);
        pagesNote.setSingleLine(true);
        pagesNote.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pagesNote.setFontFeatureSettings("tnum");
        pagesNote.setTextColor(Palette.alpha(Palette.text, 0xBF));
        middle.addView(pagesTitle);
        middle.addView(pagesNote);
        pagesTrack = new FrameLayout(context);
        pagesTrack.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x1F), 0, 0, dp(4)));
        pagesTrack.setClipToOutline(true);
        pagesFill = new View(context);
        GradientDrawable fillBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Palette.accent, Palette.glow});
        fillBg.setCornerRadius(dp(4));
        pagesFill.setBackground(fillBg);
        pagesFill.setPivotX(0f);
        pagesFill.setScaleX(0f);
        pagesTrack.addView(pagesFill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        trackLp.topMargin = dp(6);
        middle.addView(pagesTrack, trackLp);
        LinearLayout.LayoutParams middleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        middleLp.setMargins(dp(8), 0, dp(2), 0);
        pagesBtn.addView(middle, middleLp);

        pagesAll = roundAct(this::loadAllPages);
        pagesAll.setKind(BrowserIcon.CHECK_ALL);
        pagesAll.setContentDescription("Load all pages");
        pagesAct = roundAct(this::actPages);
        pagesAct.setBackground(Palette.ripple(Palette.roundRect(Palette.accent, 0, 0, dp(20)), 0x44FFFFFF));
        pagesAct.setColor(Palette.contrastingText(Palette.accent));
        pagesClear = roundAct(this::clearPages);
        pagesClear.setKind(BrowserIcon.CLOSE);
        pagesClear.setContentDescription("Back to a single page");
        pagesBtn.setOnClickListener(v -> pickPages());
        Palette.touchSoft(pagesBtn);
        pagesRow.addView(pagesBtn, new LinearLayout.LayoutParams(0, dp(54), 1f));
        nextBtn = turnButton(pagesRow, BrowserIcon.FORWARD, "Next page", 1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        top.addView(pagesRow, lp);
    }

    private BrowserIcon roundAct(Runnable run) {
        BrowserIcon icon = new BrowserIcon(context, BrowserIcon.DOWN, Palette.text);
        icon.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(Palette.text, 0x1A), 0, 0, dp(20)), Palette.alpha(Palette.text, 0x33)));
        icon.setThin();
        icon.setPadding(dp(9), dp(9), dp(9), dp(9));
        icon.setOnClickListener(v -> run.run());
        Palette.springy(icon);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.leftMargin = dp(6);
        pagesBtn.addView(icon, lp);
        return icon;
    }

    private void keepRule(Tab t, JSONObject rule) {
        if (rule == null) {
            // Danbooru popular has no pages, but combines several days, weeks or months.
            rule = everything ? null : PopularRange.rule(t.url);
        }
        if (rule == null) {
            rules.remove(t);
            return;
        }
        rules.put(t, rule);
        if (crawlEvery && !crawls.containsKey(t) && (everyFrom <= pageCount(t) || maybeMore(t))) {
            crawl(t, everyFrom, everyTo);
            pump();
        }
        countPosts(t, rule);
    }

    private void countPosts(Tab t, JSONObject rule) {
        String query = rule.optString("t");
        String key = Tab.host(t.url) + " " + query;
        if (rule.optInt("per") == 0 || totals.containsKey(key) || t.web == null) {
            return;
        }
        totals.put(key, 0);
        String token = java.util.UUID.randomUUID().toString();
        WAITING.put(token, o -> {
            totals.put(key, o.optInt("n"));
            if (!closed) {
                paintPages();
            }
        });
        t.web.evaluateJavascript(ImagePickerScripts.COUNT + "(" + JSONObject.quote(token) + "," + JSONObject.quote(query) + ")", null);
        MAIN.postDelayed(() -> {
            if (WAITING.remove(token) != null) {
                // It can try again on the next page.
                totals.remove(key);
            }
        }, PAGE_WAIT);
    }

    private int posts(Tab t) {
        return totals.getOrDefault(Tab.host(t.url) + " " + rules.get(t).optString("t"), 0);
    }

    /** How many pages the tab's list has, the way the site divides it. */
    private int pageCount(Tab t) {
        JSONObject rule = rules.get(t);
        int per = rule.optInt("per");
        int n = per > 0 ? posts(t) : 0;
        // Danbooru delivers at most a thousand batches.
        return Math.max(1, n > 0 ? Math.min((n + per - 1) / per, 1000 * PageCrawl.LOT / per) : rule.optInt("last"));
    }

    /** The site only shows neighboring pages: there may be more than you see. */
    private boolean maybeMore(Tab t) {
        JSONObject rule = rules.get(t);
        int last = rule.optInt("last");
        return rule.optInt("per") > 0 ? posts(t) == 0 : !rule.optString("k").equals("pid") && last > rule.optInt("now") && last - rule.optInt("now") <= 5;
    }

    private void crawl(Tab t, int from, int to) {
        PageCrawl old = crawls.get(t);
        if (old != null) {
            // The previous read stays in the cache: making another must not erase the first.
            stash(t, old, false);
        }
        int pages = pageCount(t);
        int begin = Math.max(1, maybeMore(t) ? from : Math.min(from, pages));
        // Choosing up to the last one counts as "to the end", if the site reveals others along the way.
        boolean open = to >= pages && (rules.get(t).optInt("per") == 0 ? to == pages : maybeMore(t) && to == pages);
        crawls.put(t, new PageCrawl(t, rules.get(t), old != null ? old.base : found.getOrDefault(t, List.of()), begin,
                open ? 0 : Math.max(begin, maybeMore(t) ? to : Math.min(to, pages))));
    }

    /** The visible tabs that have other pages. */
    private List<Tab> paged() {
        List<Tab> list = new ArrayList<>();
        for (Tab t : everything ? tabs : List.of(tab)) {
            if (rules.containsKey(t)) {
                list.add(t);
            }
        }
        return list;
    }

    /** Pauses, resumes or retries what failed; before starting, opens the picker. */
    private void actPages() {
        List<Tab> list = paged();
        boolean begun = false;
        boolean running = false;
        for (Tab t : list) {
            PageCrawl c = crawls.get(t);
            begun |= c != null;
            running |= c != null && !c.stopped && c.active();
        }
        if (!begun) {
            pickPages();
            return;
        }
        for (Tab t : list) {
            PageCrawl c = crawls.get(t);
            if (c == null) {
                continue;
            }
            if (running) {
                c.stopped = true;
            } else if (c.done()) {
                List<Integer> again = new ArrayList<>(c.lost);
                c.lost.clear();
                c.stopped = false;
                c.flying += again.size();
                again.forEach(page -> fetch(c, page, 0));
            } else {
                c.stopped = false;
                if (c.seen.size() >= c.limit) {
                    c.limit = c.seen.size() + PageCrawl.BATCH;
                }
            }
        }
        pump();
        gathered();
    }

    /** Undoes the combine: returns to the open page, with the arrows. */
    private void clearPages() {
        crawlEvery = false;
        for (Tab t : paged()) {
            PageCrawl c = crawls.remove(t);
            if (c != null) {
                stash(t, c, false);
                found.put(t, c.base);
            }
        }
        view(false);
        findPages(0);
    }

    /** Combines pages a through b (b equal to the total counts as "to the end"). */
    private void startRange(int a, int b) {
        if (closed) {
            return;
        }
        crawlEvery = everything;
        everyFrom = a;
        everyTo = b;
        for (Tab t : paged()) {
            PageCrawl old = crawls.get(t);
            if (old != null) {
                old.stopped = true;
            }
            if (everything && a > pageCount(t) && !maybeMore(t)) {
                // List too short for the range.
                if (old != null) {
                    crawls.remove(t);
                    found.put(t, old.base);
                    stash(t, old, false);
                }
                continue;
            }
            crawl(t, a, b);
        }
        // With several pages on the grid, the arrows have nothing to turn.
        arrows(false, false);
        pump();
        gathered();
    }

    /** Small button: all pages at once, without picking a range. */
    private void loadAllPages() {
        List<Tab> list = paged();
        if (turning || list.isEmpty()) {
            if (turning) {
                Notice.show(context, "Wait for the page to open");
            }
            return;
        }
        int pages = 1;
        for (Tab t : list) {
            pages = Math.max(pages, pageCount(t));
        }
        startRange(1, pages);
    }

    /** Starts combining the popular period of the rule. */
    private void applyPopular(JSONObject rule) {
        if (closed || rule == null) {
            return;
        }
        PageCrawl old = crawls.get(tab);
        if (old != null) {
            old.stopped = true;
        }
        rules.put(tab, rule);
        crawls.put(tab, new PageCrawl(tab, rule, old != null ? old.base : found.getOrDefault(tab, List.of()), 1, rule.optInt("last")));
        arrows(false, false);
        pump();
        gathered();
    }

    private void pickPages() {
        List<Tab> list = paged();
        if (!turning && !everything && PopularRange.is(rules.get(tab))) {
            PopularRange.show(context, tab.url, this::applyPopular);
            return;
        }
        if (turning || list.isEmpty()) {
            if (turning) {
                Notice.show(context, "Wait for the page to open");
            }
            return;
        }
        int pages = 1;
        int per = 0;
        boolean more = false;
        for (Tab t : list) {
            pages = Math.max(pages, pageCount(t));
            more |= maybeMore(t);
            per = Math.max(per, rules.get(t).optInt("per"));
        }
        PageCrawl c = crawls.get(list.get(0));
        int now = everything ? 1 : Math.max(1, Math.min(pages, rules.get(tab).optInt("now")));
        int from = c == null ? 1 : c.from;
        int to = c == null || c.to == 0 ? pages : c.to;
        new PageRange(context, pages, more, now, from, to, per, everything || per == 0 ? 0 : posts(tab), (a, b) -> {
            startRange(a, b);
        });
    }

    /** One list at a time, so as not to annoy the site. */
    private void pump() {
        if (closed) {
            return;
        }
        for (PageCrawl c : crawls.values()) {
            while (!c.stopped && c.seen.size() < c.limit && c.hasNext() && c.flying < (c.last == 0 ? 1 : PAGES_AT_ONCE)) {
                c.flying++;
                fetch(c, c.next++, 0);
            }
            if (c.active()) {
                return;
            }
        }
    }

    /** An awake tab of the same site: only it can request pages from it. */
    private Tab awake(String host, Tab except) {
        for (Tab t : tabs) {
            if (t != except && t.web != null && !t.pendingLoad() && !collecting.contains(t) && Tab.host(t.url).equals(host)) {
                return t;
            }
        }
        return null;
    }

    private void fetch(PageCrawl c, int page, int tries) {
        if (closed || crawls.get(c.tab) != c) {
            return;
        }
        Tab from = awake(c.host, null);
        if (from == null) {
            settle(c, page, null);
            return;
        }
        java.util.function.Consumer<JSONObject> answer = o -> {
            if (closed) {
                return;
            }
            if (!o.has("ok") && tries < 4 && !c.stopped) {
                MAIN.postDelayed(() -> fetch(c, page, tries + 1), 900L * (tries + 1));
            } else {
                settle(c, page, o.has("ok") ? o : null);
            }
        };
        String token = java.util.UUID.randomUUID().toString();
        WAITING.put(token, answer);
        from.web.evaluateJavascript(ImagePickerScripts.rated(ImagePickerScripts.FETCH, context) + "(" + JSONObject.quote(token) + "," + c.rule + "," + page + "," + (c.from - 1) * c.per + "," + c.to * c.per + ")", null);
        MAIN.postDelayed(() -> {
            if (WAITING.remove(token) != null) {
                answer.accept(new JSONObject());
            }
        }, PAGE_WAIT);
    }

    private void settle(PageCrawl c, int page, JSONObject o) {
        if (crawls.get(c.tab) != c) {
            // Another range took this one's place.
            return;
        }
        c.flying--;
        if (o == null && page == c.first && c.pages.isEmpty()) {
            // Without the first one there's no knowing how many there are: it leaves it free to try again.
            c.next = c.first;
            c.clearPages();
            c.lost.clear();
            c.stopped = true;
            Notice.show(context, "The site didn't respond");
        } else if (o == null) {
            c.lost.add(page);
            c.pageSet(page, List.of());
        } else {
            JSONArray l = o.optJSONArray("l");
            List<PageImage> list = new ArrayList<>();
            boolean fresh = false;
            for (Map.Entry<String, PageImage> e : PageImage.parse(l != null ? l : new JSONArray(), c.tab).entrySet()) {
                PageImage p = e.getValue();
                PageImage before = known.putIfAbsent(e.getKey(), p);
                if (before == null) {
                    // There are thousands: asking the server the size of each one would be too much.
                    p.measured = true;
                } else {
                    if (before.original.isEmpty() && !p.original.isEmpty()) {
                        before.original = p.original;
                        before.video = p.video;
                        before.bytes = p.bytes;
                        before.dims = p.dims;
                    }
                    p = before;
                }
                p.leaf = c.per == 0 ? page : (Math.max((page - 1) * PageCrawl.LOT, (c.from - 1) * c.per) + list.size()) / c.per + 1;
                fresh |= c.seen.add(p);
                list.add(p);
            }
            c.pageSet(page, list);
            c.lost.remove(page);
            c.dry = fresh ? 0 : c.dry + 1;
            if (c.dry >= 5) {
                c.sealed = true;
                c.last = Math.min(c.last, c.next - 1);
            } else if (!c.sealed) {
                int last = Math.max(c.last, o.optInt("last"));
                c.last = c.to > 0 && c.per == 0 ? Math.min(last, Math.max(c.first, c.to)) : last;
            }
        }
        pump();
        if (!viewSoon) {
            viewSoon = true;
            MAIN.postDelayed(() -> {
                viewSoon = false;
                if (!closed) {
                    gathered();
                }
            }, 40L + Math.min(120L, known.size() / 40L));
        }
    }

    /** Takes what has arrived to the grid, in the site's order. */
    private void gathered() {
        for (PageCrawl c : crawls.values()) {
            List<PageImage> pics = c.flatList();
            // Only the requested range; the open page holds the place until the first one arrives.
            found.put(c.tab, pics.isEmpty() && !c.done() ? c.base : new ArrayList<>(pics));
        }
        // "Check all" also applies to those still arriving.
        boolean every = !chosen.isEmpty() && shown.size() > 1 && chosen.containsAll(markable());
        view(true);
        if (every && chosen.addAll(markable())) {
            refresh();
        }
    }

    /** What "Check all" checks: what is in view and not downloaded yet, or everything, if it already was. */
    private List<PageImage> markable() {
        List<PageImage> list = new ArrayList<>();
        for (PageImage p : shown) {
            if (!p.saved) {
                list.add(p);
            }
        }
        return list.isEmpty() ? shown : list;
    }

    private void paintPages() {
        int diceShow = !everything && PopularRange.is(rules.get(tab)) ? View.VISIBLE : View.GONE;
        diceBtn.setVisibility(diceShow);
        mixBtn.setVisibility(diceShow);
        List<Tab> list = paged();
        showRow();
        if (list.isEmpty()) {
            return;
        }
        int failed = 0;
        float part = 0f;
        boolean running = false;
        boolean done = true;
        PageCrawl one = null;
        int begun = 0;
        Set<PageImage> pics = new java.util.HashSet<>();
        for (Tab t : list) {
            PageCrawl c = crawls.get(t);
            if (c == null) {
                continue;
            }
            begun++;
            one = one == null ? c : one;
            failed += c.lost.size();
            part += c.part();
            pics.addAll(c.seen);
            running |= !c.stopped && c.active();
            done &= c.done();
        }
        part /= Math.max(1, begun);
        boolean idle = one == null;
        boolean complete = !idle && done && failed == 0;
        int onAccent = Palette.contrastingText(Palette.accent);
        boolean lit = idle || complete;
        // Orb: gold and pink when ready, just a soft tone while reading.
        String iconSig = (complete ? "c" : lit ? "l" : "n") + (running ? "r" : "");
        if (!iconSig.equals(pagesIconSig)) {
            pagesIconSig = iconSig;
            if (complete) {
                if (pagesOrb == null) {
                    pagesOrb = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Palette.accent, Palette.glow});
                    pagesOrb.setCornerRadius(dp(19));
                }
                pagesIcon.setBackground(pagesOrb);
            } else {
                pagesIcon.setBackground(Palette.roundRect(Palette.alpha(Palette.accent, lit ? 0x2E : 0x40), 0, 0, dp(19)));
            }
            pagesIcon.setColor(complete ? onAccent : Palette.accent);
            pagesIcon.setKind(running ? BrowserIcon.RELOAD : complete ? BrowserIcon.CHECK : BrowserIcon.LAYERS);
        }
        pagesBtn.setBackground(null);
        boolean showAll = idle && (everything || !PopularRange.is(rules.get(tab)));
        pagesAll.setVisibility(showAll ? View.VISIBLE : View.GONE);
        pagesAct.setVisibility(complete ? View.GONE : View.VISIBLE);
        pagesClear.setVisibility(idle || running ? View.GONE : View.VISIBLE);
        pagesTrack.setVisibility(lit ? View.GONE : View.VISIBLE);
        String actSig = (idle ? "i" : "x") + (running ? "r" : "") + (done ? "d" : "") + (complete ? "c" : "");
        if (!actSig.equals(pagesActSig)) {
            pagesActSig = actSig;
            pagesAct.setKind(idle ? BrowserIcon.DOWN : running ? BrowserIcon.PAUSE : done ? BrowserIcon.RELOAD : BrowserIcon.PLAY);
            pagesAct.setContentDescription(idle ? "Choose pages" : running ? "Pause" : done ? "Retry failed ones" : "Resume");
        }

        if (running && pagesSpin == null) {
            pagesSpin = android.animation.ObjectAnimator.ofFloat(pagesIcon, View.ROTATION, 0f, 360f);
            pagesSpin.setDuration(1100L);
            pagesSpin.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pagesSpin.setInterpolator(new android.view.animation.LinearInterpolator());
            pagesSpin.start();
        } else if (!running && pagesSpin != null) {
            pagesSpin.cancel();
            pagesSpin = null;
            pagesIcon.setRotation(0f);
        }
        if (Math.abs(part - pagesPart) > 0.0005f) {
            pagesPart = part;
            pagesFill.animate().scaleX(part).setDuration(300L).start();
        }

        int pages = 1;
        boolean more = false;
        for (Tab t : list) {
            pages = Math.max(pages, pageCount(t));
            more |= maybeMore(t);
        }
        String total = grouped(pages) + (more ? "+" : "");
        JSONObject pop = everything ? null : rules.get(tab);
        if (PopularRange.is(pop)) {
            if (idle) {
                count(0, false);
                pagesTitle.setText("Multiple periods");
                pagesNote.setVisibility(View.VISIBLE);
                pagesNote.setText("Tap to choose how many days, weeks or months");
                return;
            }
            pagesNote.setVisibility(View.VISIBLE);
            count(pics.size(), running);
            String span = PopularRange.span(pop, one.to);
            pagesNote.setText(complete ? span : done ? span + "  ·  ✕ " + grouped(failed) : span + "  ·  " + (int) (part * 100) + "%");
            return;
        }
        if (idle) {
            count(0, false);
            pagesTitle.setText(everything ? total : grouped(Math.max(1, rules.get(tab).optInt("now"))) + " / " + total);
            pagesNote.setVisibility(View.GONE);
            return;
        }
        pagesNote.setVisibility(View.VISIBLE);
        count(pics.size(), running);
        String span = one.to == 0 ? grouped(one.from) + " →" : one.from == one.to ? grouped(one.from) : grouped(one.from) + " – " + grouped(one.to);
        pagesNote.setText(complete ? span + "  /  " + total
                : done ? span + "  ·  " + "✕ " + grouped(failed)
                : span + "  ·  " + (int) (part * 100) + "%");
    }

    private static String grouped(int n) {
        if (n < 1000) {
            return String.valueOf(n);
        }
        String s = String.valueOf(n);
        StringBuilder b = new StringBuilder(s.length() + 4);
        int len = s.length();
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                b.append('.');
            }
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    /** The total climbs by counting, instead of jumping on each page. */
    private void count(int to, boolean smooth) {
        if (to == counted && pagesCount != null && pagesCount.isRunning()) {
            return;
        }
        if (pagesCount != null) {
            pagesCount.cancel();
        }
        counted = to;
        pagesCount = android.animation.ValueAnimator.ofInt(smooth ? counting : to, to);
        pagesCount.setDuration(smooth ? 350L : 0L);
        pagesCount.addUpdateListener(a -> {
            counting = (int) a.getAnimatedValue();
            pagesTitle.setText(grouped(counting));
        });
        if (smooth) {
            pagesCount.start();
        } else {
            counting = to;
            pagesTitle.setText(grouped(to));
        }
    }

    // ---- Tabs ----

    /** Text search results (Google, Bing, DuckDuckGo): they have no media to grab, so they don't enter the strip. Image search does. */
    private static boolean textSearch(Tab t) {
        String host = Tab.host(t.url);
        String u = t.url == null ? "" : t.url;
        boolean engine = host.startsWith("google.") || host.contains(".google.") || host.equals("bing.com") || host.endsWith(".bing.com") || host.equals("duckduckgo.com");
        return engine && !(u.contains("tbm=isch") || u.contains("udm=2") || u.contains("/images") || u.contains("iax=images") || u.contains("ia=images"));
    }

    /** Strip with the other open tabs; incognito and normal never mix. */
    private boolean addTabs(LinearLayout top) {
        for (Tab t : actions.tabs()) {
            if (t == tab || (!t.isHome() && !textSearch(t) && t.incognito == tab.incognito)) {
                tabs.add(t);
            }
        }
        if (tabs.size() < 2) {
            return false;
        }
        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(context);
        allChip = chip(row, () -> {
            everything = true;
            arrows(false, false);
            view(false);
            collectNext();
        });
        for (Tab t : tabs) {
            TextView c = chip(row, () -> select(t));
            Bitmap icon = t.favicon() != null ? t.favicon() : Store.loadFavicon(context, Tab.host(t.url));
            if (icon != null) {
                android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(context.getResources(), icon);
                d.setBounds(0, 0, dp(16), dp(16));
                c.setCompoundDrawables(d, null, null, null);
                c.setCompoundDrawablePadding(dp(6));
            }
            chips.put(t, c);
        }
        strip.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        top.addView(strip, lp);
        // The current tab can be far from the start of the strip.
        strip.post(() -> strip.scrollTo(Math.max(0, chips.get(tab).getLeft() - allChip.getWidth() - dp(16)), 0));
        return true;
    }

    private TextView chip(LinearLayout row, Runnable run) {
        TextView c = BrowserSheets.label(context, "", 13, Palette.text, false);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(11), 0, dp(11), 0);
        c.setSingleLine(true);
        c.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        c.setMaxWidth(dp(190));
        c.setOnClickListener(v -> {
            if (turning) {
                Notice.show(context, "Wait for the page to open");
            } else {
                run.run();
            }
        });
        Palette.springy(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.rightMargin = dp(4);
        row.addView(c, lp);
        return c;
    }

    private void paintTabs() {
        if (allChip == null) {
            return;
        }
        boolean partial = found.size() < tabs.size() && (everything || found.size() > 1);
        paintChip(allChip, "All tabs  ·  " + (partial ? found.size() + "/" : "") + tabs.size(), everything);
        for (Tab t : tabs) {
            String name = t.title == null || t.title.trim().isEmpty() ? Tab.host(t.url) : t.title.trim();
            name = name.length() > 18 ? name.substring(0, 17).trim() + "…" : name;
            List<PageImage> list = found.get(t);
            paintChip(chips.get(t), name + (collecting.contains(t) ? "  …" : list != null ? "  ·  " + list.size() : ""), !everything && t == tab);
        }
    }

    private void paintChip(TextView c, String text, boolean on) {
        if (on == c.isSelected() && android.text.TextUtils.equals(c.getText(), text)) {
            return;
        }
        c.setText(text);
        c.setTextColor(on ? Palette.accent : Palette.alpha(Palette.text, 0xB3));
        c.setBackground(Palette.ripple(on ? Palette.roundRect(Palette.alpha(Palette.accent, 0x26), 0, 0, dp(18)) : null, Palette.alpha(Palette.text, 0x33)));
        c.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        c.setSelected(on);
    }

    private void select(Tab t) {
        everything = false;
        tab = t;
        arrows(false, false);
        List<PageImage> list = found.get(t);
        if (list == null || list.isEmpty()) {
            collect(t);
        }
        view(false);
        findPages(0);
    }

    /** With all tabs requested, reads the loaded ones first and then opens the sleeping ones, a few at a time. */
    private void collectNext() {
        for (int pass = 0; pass < 2; pass++) {
            for (Tab t : tabs) {
                if (closed || !everything || collecting.size() >= OPEN_AT_ONCE) {
                    return;
                }
                if (!found.containsKey(t) && !collecting.contains(t) && (pass == 1 || (t.web != null && !t.pendingLoad()))) {
                    collect(t);
                }
            }
        }
    }

    private void collect(Tab t) {
        if (!collecting.add(t)) {
            return;
        }
        if (t.web == null || t.pendingLoad()) {
            woken.putIfAbsent(t, t.savedScrollY);
            // Nobody is looking at it: no video starting to play on its own.
            t.wake();
            t.web.getSettings().setMediaPlaybackRequiresUserGesture(true);
        }
        Tab shown = actions.activeTab();
        if (t.web.getWidth() == 0 && shown.web != null && shown.web.getWidth() > 0) {
            // A tab that never went to the screen has no size, and the page would come out all at zero width.
            int w = shown.web.getWidth();
            int h = shown.web.getHeight();
            t.web.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            t.web.layout(0, 0, w, h);
        }
        paintTabs();
        read(t, 0);
    }

    private void read(Tab t, int tries) {
        MAIN.postDelayed(() -> {
            if (closed) {
                return;
            }
            // In use now: the sleep sweep must not take this tab in the middle of the collect.
            t.leftAt = android.os.SystemClock.elapsedRealtime();
            if (t.web == null || tries > TURN_MAX) {
                collected(t, new LinkedHashMap<>());
                return;
            }
            t.web.evaluateJavascript(ImagePickerScripts.rated(ImagePickerScripts.ARRIVED, context) + "(true)", raw -> {
                if (closed) {
                    return;
                }
                if (raw == null || !raw.startsWith("{")) {
                    read(t, tries + 1);
                    return;
                }
                Map<String, PageImage> pics = new LinkedHashMap<>();
                try {
                    JSONObject o = new JSONObject(raw);
                    pics = PageImage.parse(o.getJSONArray("l"), t);
                    rules.put(t, o.optJSONObject("p"));
                } catch (JSONException ignored) {
                }
                collected(t, pics);
            });
        }, tries == 0 ? 0L : TURN_STEP);
    }

    private void collected(Tab t, Map<String, PageImage> pics) {
        collecting.remove(t);
        take(t, pics);
        keepRule(t, rules.remove(t));
        learnAhead(t);
        if (everything || t == tab) {
            view(everything);
        } else {
            paintTabs();
        }
        if (!everything && t == tab) {
            findPages(0);
        }
        collectNext();
    }

    /** Puts a tab opened by this sheet back to rest, if its originals are already known. */
    private void rest(Tab t, boolean anyway) {
        Integer scroll = woken.get(t);
        if (resolving > 0 || scroll == null || collecting.contains(t) || (!closed && !everything && t == tab)) {
            return;
        }
        if (!closed && rules.containsKey(t) && awake(Tab.host(t.url), t) == null) {
            return;
        }
        if (!anyway && woken.size() <= 6) {
            for (PageImage p : found.getOrDefault(t, List.of())) {
                if (!p.post.isEmpty() && p.original.isEmpty()) {
                    return;
                }
            }
        }
        woken.remove(t);
        if (t.web == null) {
            return;
        }
        t.web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        if (t == actions.activeTab()) {
            return;
        }
        if (t.loading) {
            t.web.stopLoading();
            t.loading = false;
        }
        if (t.canSleep()) {
            t.sleep();
            t.savedScrollY = scroll;
        }
    }

    private void restAll() {
        new ArrayList<>(woken.keySet()).forEach(t -> {
            collecting.remove(t);
            rest(t, true);
        });
    }

    // ---- Page turn ----

    private FrameLayout turnButton(LinearLayout row, int icon, String name, int step) {
        FrameLayout button = new FrameLayout(context);
        button.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(Palette.text, 0x1A), 0, 0, dp(20)), Palette.alpha(Palette.text, 0x33)));
        button.addView(new BrowserIcon(context, icon, Palette.alpha(Palette.text, 0xCC)), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        button.setContentDescription(name);
        button.setTooltipText(name);
        button.setOnClickListener(v -> turn(step));
        button.setOnLongClickListener(v -> pickScale(button, step));
        button.setVisibility(View.GONE);
        Palette.springy(button);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        row.addView(button, lp);
        return button;
    }

    private void arrows(boolean prev, boolean next) {
        prevBtn.setVisibility(prev ? View.VISIBLE : View.GONE);
        nextBtn.setVisibility(next ? View.VISIBLE : View.GONE);
        showRow();
    }

    /** With no pages counted, the card just holds the place between the arrows. */
    private void showRow() {
        boolean counted = !paged().isEmpty();
        boolean arrows = prevBtn.getVisibility() == View.VISIBLE || nextBtn.getVisibility() == View.VISIBLE;
        pagesBtn.setVisibility(counted ? View.VISIBLE : View.INVISIBLE);
        pagesRow.setVisibility(counted || arrows ? View.VISIBLE : View.GONE);
    }

    /** Shows only the arrows that lead somewhere; the freshly opened page may not have the script that answers yet. */
    private void findPages(int tries) {
        Tab asked = tab;
        if (closed || turning || everything || collecting.contains(asked) || crawls.containsKey(asked) || asked.web == null) {
            return;
        }
        asked.web.evaluateJavascript("window.__neonPager?__neonPager(0):-1", raw -> {
            if (closed || turning || everything || asked != tab || crawls.containsKey(asked)) {
                return;
            }
            int ways = number(raw);
            if (ways < 0) {
                if (tries < 12) {
                    grid.postDelayed(() -> findPages(tries + 1), 120L);
                }
                return;
            }
            arrows((ways & 1) != 0, (ways & 2) != 0);
            if ((ways & 2) != 0) {
                warmNext(asked);
            }
        });
    }

    /** Next pages already fetched by this sheet. */
    private final Set<String> warmed = new java.util.HashSet<>();

    /** Reads the next page without leaving this one and fetches its thumbnails, after all of this page's. */
    private void warmNext(Tab from) {
        MAIN.postDelayed(() -> {
            if (closed || turning || everything || from != tab || from.web == null || resolving > 0) {
                return;
            }
            from.web.evaluateJavascript("window.__neonNext?__neonNext():''", raw -> {
                String next;
                try {
                    next = new JSONArray("[" + raw + "]").optString(0);
                } catch (JSONException e) {
                    return;
                }
                if (closed || turning || from != tab || from.web == null || !next.startsWith("http") || !warmed.add(next)) {
                    return;
                }
                String token = java.util.UUID.randomUUID().toString();
                WAITING.put(token, o -> {
                    JSONArray l = o.optJSONArray("l");
                    if (closed || l == null) {
                        return;
                    }
                    for (PageImage p : PageImage.parse(l, from).values()) {
                        if (p.thumb.startsWith("http") && cache.get(p.thumb) == null) {
                            request(p, true, 0L);
                        }
                    }
                });
                MAIN.postDelayed(() -> WAITING.remove(token), PAGE_WAIT);
                // The address is already the right page's: a parameter that doesn't exist makes the script use it as is.
                from.web.evaluateJavascript(ImagePickerScripts.rated(ImagePickerScripts.FETCH, context) + "(" + JSONObject.quote(token) + ",{k:'neon-none',u:" + JSONObject.quote(next) + "},1,0,0)", null);
            });
        }, 200L);
    }

    private static int number(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** On Danbooru popular, holding the arrow chooses day, week or month. */
    private boolean pickScale(View arrow, int step) {
        int now = DanbooruSite.scale(tab.url);
        if (now < 0 || turning) {
            return false;
        }
        LinearLayout menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        menu.setBackground(Palette.roundRect(Palette.surface, Palette.alpha(Palette.text, 0x29), Math.max(1, dp(1)), dp(20)));
        PopupWindow popup = new PopupWindow(menu, dp(140), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setElevation(dp(10));
        for (int i = 0; i < DanbooruSite.SCALES.length; i++) {
            int scale = i;
            TextView item = BrowserSheets.label(context, DanbooruSite.SCALE_NAMES[i], 15, i == now ? Palette.contrastingText(Palette.accent) : Palette.text, true);
            item.setGravity(Gravity.CENTER);
            item.setBackground(Palette.ripple(Palette.roundRect(i == now ? Palette.accent : 0, 0, 0, dp(14)), Palette.alpha(Palette.text, 0x33)));
            item.setOnClickListener(v -> {
                popup.dismiss();
                if (scale != now && canTurn()) {
                    setTurning(true, step);
                    tab.web.evaluateJavascript(DanbooruSite.openScale(scale), null);
                    arrive(step, 1);
                }
            });
            menu.addView(item, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        }
        popup.showAsDropDown(arrow, step > 0 ? arrow.getWidth() - dp(140) : 0, -arrow.getHeight() - dp(152));
        return true;
    }

    private boolean canTurn() {
        if (turning || tab.web == null) {
            return false;
        }
        if (resolving > 0) {
            // Turning the page now would cut off the site's answer.
            Notice.show(context, "Wait: fetching the originals");
            return false;
        }
        return true;
    }

    /** The tab itself turns the page behind the sheet, which then shows the new images. */
    private void turn(int step) {
        if (!canTurn()) {
            return;
        }
        setTurning(true, step);
        tab.web.evaluateJavascript("window.__neonPager?__neonPager(" + step + "):-1", raw -> {
            int ways = number(raw);
            if (ways < 0 || (ways & (step > 0 ? 2 : 1)) == 0) {
                setTurning(false, step);
                findPages(0);
                return;
            }
            arrive(step, 1);
        });
    }

    private void setTurning(boolean on, int step) {
        turning = on;
        prevBtn.setEnabled(!on);
        nextBtn.setEnabled(!on);
        grid.animate().alpha(on ? 0.35f : 1f).setDuration(140L).start();
        BrowserIcon icon = (BrowserIcon) (step > 0 ? nextBtn : prevBtn).getChildAt(0);
        icon.animate().cancel();
        icon.setRotation(0f);
        icon.setKind(on ? BrowserIcon.RELOAD : step > 0 ? BrowserIcon.FORWARD : BrowserIcon.BACK);
        if (on) {
            icon.animate().rotation(360f * 30).setDuration(27000L).setInterpolator(new android.view.animation.LinearInterpolator()).start();
        }
    }

    private void arrive(int step, int tries) {
        grid.postDelayed(() -> {
            if (closed) {
                return;
            }
            if (tab.web == null || tries > TURN_MAX) {
                setTurning(false, step);
                findPages(0);
                Notice.show(context, "The page didn't open");
                return;
            }
            // Some sites swap the list without opening another page: then the first image having changed counts.
            tab.web.evaluateJavascript(ImagePickerScripts.ARRIVED + "(" + (tries % 5 == 0) + ")", raw -> {
                if (closed) {
                    return;
                }
                Map<String, PageImage> pics = null;
                JSONObject rule = null;
                try {
                    if (raw != null && raw.startsWith("{")) {
                        JSONObject o = new JSONObject(raw);
                        pics = PageImage.parse(o.getJSONArray("l"), tab);
                        rule = o.optJSONObject("p");
                        if (!o.optBoolean("f") && (pics.isEmpty() || (!all.isEmpty() && known.get(pics.keySet().iterator().next()) == all.get(0)))) {
                            pics = null;
                        }
                    }
                } catch (JSONException ignored) {
                }
                if (pics == null) {
                    arrive(step, tries + 1);
                    return;
                }
                setTurning(false, step);
                take(tab, pics);
                keepRule(tab, rule);
                learnAhead(tab);
                view(false);
                grid.enter(step);
                findPages(0);
            });
        }, TURN_STEP);
    }

    /** A single query, right on open: the download starts right away and videos are identified. */
    private void learnAhead(Tab from) {
        measure();
        JSONArray danbooru = new JSONArray();
        JSONArray booru = new JSONArray();
        for (PageImage p : found.get(from)) {
            if (!p.original.isEmpty()) {
                continue;
            }
            if (p.post.startsWith("d")) {
                danbooru.put(p.post.substring(1));
            } else if (!p.post.isEmpty() && booru.length() < BOORU_AHEAD) {
                booru.put(p.post.substring(1));
            }
        }
        if (danbooru.length() + booru.length() == 0 || from.web == null) {
            rest(from, false);
            return;
        }
        String host = Tab.host(from.url);
        ask(from, danbooru, booru, true, answer -> {
            learn(answer, host);
            if (!closed) {
                grid.readySoon();
                rest(from, false);
                measure();
                resort();
            }
        });
    }

    /** Asks the server the size of what the site didn't report. */
    private void measure() {
        long until = android.os.SystemClock.uptimeMillis() + 2500L;
        for (PageImage p : all) {
            String url = p.post.isEmpty() ? p.url : p.original;
            if (p.measured || p.bytes > 0 || url.isEmpty()) {
                continue;
            }
            p.measured = true;
            measuring++;
            SIZES.execute(() -> {
                String cacheKey = p.agent + "|" + url;
                Long known = PROBED.get(cacheKey);
                long size;
                if (known != null) {
                    size = known;
                } else {
                    // Thumbnails first: the sizes would compete for the same connection. If the order depends on them, it doesn't wait.
                    while (!closed && order == 0 && LOADER.getActiveCount() > 0 && android.os.SystemClock.uptimeMillis() < until) {
                        android.os.SystemClock.sleep(40L);
                    }
                    size = closed ? 0 : PageFetch.probe(url, p.agent, p.page, cookies);
                    if (size > 0) {
                        PROBED.put(cacheKey, size);
                    }
                }
                final long found = size;
                grid.post(() -> {
                    measuring--;
                    p.bytes = Math.max(0, found);
                    if (closed) {
                        return;
                    }
                    if (measuring == 0) {
                        resort();
                    } else if (p.bytes > 0) {
                        grid.repaintSoon();
                    }
                });
            });
        }
    }

    /** Only touches the grid if the order or filter depends on what just arrived. */
    private void resort() {
        if (order != 0 || type != 0) {
            filter(true);
        } else {
            refresh();
        }
    }

    private String ask(Tab from, JSONArray danbooru, JSONArray booru, boolean quick, java.util.function.Consumer<JSONObject> answer) {
        String token = java.util.UUID.randomUUID().toString();
        WAITING.put(token, answer);
        from.web.evaluateJavascript(ImagePickerScripts.RESOLVE + "(" + JSONObject.quote(token) + "," + danbooru + "," + booru + "," + quick + ")", null);
        return token;
    }

    private void learn(JSONObject found, String host) {
        for (PageImage p : known.values()) {
            if (!p.host.equals(host)) {
                continue;
            }
            String url = p.post.isEmpty() ? "" : found.optString(p.post);
            if (url.startsWith("https://") || url.startsWith("http://")) {
                p.original = url;
                p.video = PageImage.isVideo(url);
                JSONArray info = found.optJSONArray("#" + p.post);
                if (info != null) {
                    p.bytes = Math.max(0, info.optLong(0));
                    if (info.optInt(1) > 0 && info.optInt(2) > 0) {
                        p.dims = info.optInt(1) + "×" + info.optInt(2);
                    }
                }
            }
        }
    }

    /** Glass: the page appears blurred behind. With no blur on the device, the sheet gets fuller to stay readable. */
    private void frost(LinearLayout root) {
        android.view.Window w = dialog.getWindow();
        boolean blur = false;
        // No blur: the glass behind turned the screen black now and then. Full background, always the same.
        if (false && w != null && android.os.Build.VERSION.SDK_INT >= 31) {
            blur = context.getSystemService(android.view.WindowManager.class).isCrossWindowBlurEnabled();
            if (blur) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                android.view.WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(dp(22));
                w.setAttributes(lp);
            }
        }
        int tint = (int) new android.animation.ArgbEvaluator().evaluate(0.07f, Palette.surface, Palette.accent);
        int low = Palette.alpha(Palette.bg, blur ? 0xA6 : 0xEB);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Palette.alpha(tint, blur ? 0xB3 : 0xF0), Palette.alpha(Palette.bg, blur ? 0xB0 : 0xF2), low});
        float r = dp(32);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        bg.setStroke(Math.max(1, dp(1)), Palette.alpha(Palette.text, 0x14));
        root.setBackground(bg);
        if (w != null) {
            w.setNavigationBarColor(low);
        }
    }

    private android.graphics.drawable.Drawable glass(boolean on) {
        return Palette.ripple(Palette.roundRect(on ? Palette.accent : Palette.alpha(Palette.text, 0x1A),
                on ? 0 : Palette.alpha(Palette.text, 0x29), on ? 0 : Math.max(1, dp(1)), dp(23)), Palette.alpha(Palette.text, 0x33));
    }

    /** Icon and count; tapping shows only that type, tapping again shows everything. */
    private LinearLayout kindTab(LinearLayout parent, int icon, int value) {
        LinearLayout tab = new LinearLayout(context);
        tab.setGravity(Gravity.CENTER_VERTICAL);
        tab.setPadding(dp(10), 0, dp(12), 0);
        BrowserIcon glyph = new BrowserIcon(context, icon, Palette.text);
        glyph.setThin();
        tab.addView(glyph, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView count = BrowserSheets.label(context, "", 13, Palette.text, true);
        count.setFontFeatureSettings("tnum");
        count.setPadding(dp(6), 0, 0, 0);
        tab.addView(count);
        tab.setOnClickListener(v -> {
            type = type == value ? 0 : value;
            filter();
        });
        Palette.springy(tab);
        parent.addView(tab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return tab;
    }

    private int kindImgsSig = -1, kindVidsSig = -1, largeSig = -1, sortSig = -1, allSig = -1;
    private GradientDrawable pagesOrb;
    private String pagesIconSig = "", pagesActSig = "";
    private float pagesPart = -1f;

    private static int paintKindSig(int count, boolean on) {
        return count * 2 + (on ? 1 : 0);
    }

    private void paintKind(int sig, LinearLayout tab, int count, boolean on, String name) {
        int slot = tab == imagesTab ? kindImgsSig : kindVidsSig;
        if (slot == sig) {
            return;
        }
        if (tab == imagesTab) {
            kindImgsSig = sig;
        } else {
            kindVidsSig = sig;
        }
        paintKind(tab, count, on, name);
    }

    private void paintKind(LinearLayout tab, int count, boolean on, String name) {
        int color = on ? Palette.accent : Palette.alpha(Palette.text, 0xB3);
        tab.setVisibility(count > 0 || on ? View.VISIBLE : View.GONE);
        tab.setBackground(on ? Palette.roundRect(Palette.alpha(Palette.accent, 0x26), 0, 0, dp(19)) : null);
        ((BrowserIcon) tab.getChildAt(0)).setColor(color);
        ((TextView) tab.getChildAt(1)).setTextColor(color);
        ((TextView) tab.getChildAt(1)).setText(String.valueOf(count));
        tab.setContentDescription(count + " " + name + (on ? ", showing only these" : ""));
    }

    private BrowserIcon tool(LinearLayout parent, Runnable run) {
        BrowserIcon icon = new BrowserIcon(context, BrowserIcon.CHECK, Palette.text);
        icon.setThin();
        icon.setPadding(dp(9), dp(7), dp(9), dp(7));
        icon.setOnClickListener(v -> run.run());
        Palette.springy(icon);
        parent.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(34)));
        return icon;
    }

    private void paintTool(BrowserIcon icon, int kind, boolean on, String name) {
        icon.setKind(kind);
        icon.setColor(on ? Palette.accent : Palette.alpha(Palette.text, 0xB3));
        icon.setBackground(Palette.ripple(Palette.roundRect(on ? Palette.alpha(Palette.accent, 0x26) : 0x00FFFFFF, 0, 0, dp(19)), Palette.alpha(Palette.text, 0x33)));
        icon.setContentDescription(name);
        icon.setTooltipText(name);
    }

    private void filter() {
        filter(false);
    }

    private void filter(boolean keepPlace) {
        shown = new ArrayList<>();
        for (PageImage p : all) {
            if ((!large || p.big()) && (type == 0 || p.video == (type == 2))) {
                shown.add(p);
            }
        }
        if (order > 0) {
            // Unknown size goes to the end in both orders.
            shown.sort((a, b) -> a.bytes == 0 || b.bytes == 0 ? Boolean.compare(a.bytes == 0, b.bytes == 0)
                    : order == 1 ? Long.compare(b.bytes, a.bytes) : Long.compare(a.bytes, b.bytes));
        }
        // What the filter hid can't be downloaded without the person seeing it; what's checked on other pages stays.
        if (large || type != 0) {
            Set<PageImage> hidden = new java.util.HashSet<>(all);
            shown.forEach(hidden::remove);
            chosen.removeAll(hidden);
        }
        grid.arrange(keepPlace);
        refresh();
    }

    private void refresh() {
        int images = 0;
        int videos = 0;
        for (PageImage p : all) {
            if (!large || p.big()) {
                images += p.video ? 0 : 1;
                videos += p.video ? 1 : 0;
            }
        }
        paintKind(paintKindSig(images, type == 1), imagesTab, images, type == 1, "images");
        paintKind(paintKindSig(videos, type == 2), videosTab, videos, type == 2, "videos");
        if (largeSig != (large ? 1 : 0)) {
            largeSig = large ? 1 : 0;
            paintTool(largeBtn, BrowserIcon.EXPAND, large, large ? "Large only" : "All sizes");
        }
        if (sortSig != order) {
            sortSig = order;
            paintTool(sortBtn, order == 0 ? BrowserIcon.SORT_PAGE : order == 1 ? BrowserIcon.SORT_DOWN : BrowserIcon.SORT_UP, order != 0,
                    order == 0 ? "Page order" : order == 1 ? "Largest first" : "Smallest first");
        }
        boolean every = !chosen.isEmpty() && !shown.isEmpty() && chosen.containsAll(markable());
        if (allSig != (every ? 1 : 0)) {
            allSig = every ? 1 : 0;
            paintTool(allBtn, BrowserIcon.CHECK_ALL, every, every ? "Uncheck all" : "Check all");
        }
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);

        long total = 0;
        boolean known = true;
        for (PageImage p : chosen) {
            total += p.bytes;
            known &= p.bytes > 0;
        }
        int n = chosen.size();
        if (n > 0) {
            downloadText.setText("" + n + (known ? "  ·  " + android.text.format.Formatter.formatShortFileSize(context, total) : ""));
            download.setContentDescription("Download " + n);
        }
        if ((n > 0) != (download.getVisibility() == View.VISIBLE)) {
            download.animate().cancel();
            download.setScaleX(1f);
            download.setScaleY(1f);
            download.setAlpha(1f);
            download.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            if (n > 0) {
                download.setTranslationY(dp(70));
                download.animate().translationY(0f).setDuration(160L).setInterpolator(Palette.SPRING).start();
            }
        }
        grid.repaint();
    }

    /** The rest of what is checked stays checked. */
    private void start(List<PageImage> picked) {
        if (turning) {
            Notice.show(context, "Wait for the page to open");
            return;
        }
        if (picked.isEmpty()) {
            return;
        }
        // The sheet stays open, in the same place and ready to check others.
        picked.forEach(chosen::remove);
        picked.forEach(p -> p.saved = true);
        refresh();
        // Each site answers for its own posts, through any of its tabs that is open.
        Map<String, List<PageImage>> unknown = new LinkedHashMap<>();
        for (PageImage p : picked) {
            if (!p.post.isEmpty() && p.original.isEmpty()) {
                unknown.computeIfAbsent(p.host, k -> new ArrayList<>()).add(p);
            }
        }
        resolving++;
        // In batches: with hundreds of posts, a single request would time out and lose everything.
        java.util.ArrayDeque<Runnable> lots = new java.util.ArrayDeque<>();
        int total = 0;
        for (Map.Entry<String, List<PageImage>> e : unknown.entrySet()) {
            Tab from = awake(e.getKey(), null);
            if (from == null) {
                continue;
            }
            List<PageImage> list = e.getValue();
            int size = list.get(0).post.charAt(0) == 'd' ? 400 : 40;
            for (int at = 0; at < list.size(); at += size) {
                JSONArray danbooru = new JSONArray();
                JSONArray booru = new JSONArray();
                for (PageImage p : list.subList(at, Math.min(list.size(), at + size))) {
                    (p.post.charAt(0) == 'd' ? danbooru : booru).put(p.post.substring(1));
                }
                total += danbooru.length() + booru.length();
                lots.add(() -> {
                    if (from.web == null) {
                        next(lots, picked);
                        return;
                    }
                    String token = ask(from, danbooru, booru, false, answer -> {
                        learn(answer, e.getKey());
                        next(lots, picked);
                    });
                    MAIN.postDelayed(() -> {
                        // Without an answer, it moves on with the others.
                        if (WAITING.remove(token) != null) {
                            next(lots, picked);
                        }
                    }, RESOLVE_WAIT);
                });
            }
        }
        if (total > 0) {
            Notice.show(context, total > 100 ? "Fetching " + total + " originals, this may take a while…" : "Fetching the originals…");
        }
        next(lots, picked);
    }

    /** One batch at a time; after the last one, it downloads. */
    private void next(java.util.ArrayDeque<Runnable> lots, List<PageImage> picked) {
        Runnable lot = lots.poll();
        if (lot != null) {
            lot.run();
        } else {
            finish(picked);
        }
    }

    /** Response from an ImagePickerScripts script, on the main thread. Each token counts once. */
    static void resolved(String token, String json) {
        java.util.function.Consumer<JSONObject> answer = WAITING.remove(token);
        if (answer == null) {
            return;
        }
        JSONObject found;
        try {
            found = new JSONObject(json);
        } catch (JSONException e) {
            found = new JSONObject();
        }
        answer.accept(found);
    }

    private void finish(List<PageImage> picked) {
        resolving--;
        if (closed && resolving == 0) {
            restAll();
        }
        Map<Tab, Map<String, String>> files = new LinkedHashMap<>();
        Set<String> seen = new java.util.HashSet<>();
        int missing = 0;
        int count = 0;
        for (PageImage p : picked) {
            String url = p.post.isEmpty() ? p.url : p.original;
            if (url.startsWith("https://") || url.startsWith("http://")) {
                String name = SiteButtons.named(context, p.page, PageImage.fileName(p.name, url));
                // On Danbooru videos are kept separate from images.
                if (seen.add(url)) {
                    if (p.thumb.startsWith("http")) {
                        Downloader.thumb(url, p.thumb);
                        // The sheet already has the image: the download notice shows it right away, without fetching again.
                        Bitmap shown = count < 60 ? cache.get(p.thumb) : null;
                        if (shown != null && LibrarySheet.cachedThumb(p.thumb) == null) {
                            LibrarySheet.keepThumb(p.thumb, shown, dp(80));
                        }
                    }
                    count++;
                    files.computeIfAbsent(p.tab, k -> new LinkedHashMap<>()).put(url, name != null && p.post.startsWith("d") && PageImage.isVideo(url) ? "mp4/" + name : name);
                }
            } else {
                missing++;
                p.saved = false;
            }
        }
        // With no original it doesn't download the thumbnail in its place: it warns.
        if (missing > 0) {
            Notice.show(context, missing == 1 ? "1 image has no original available" : missing + " images have no original available");
        }
        if (!files.isEmpty()) {
            actions.downloadImages(files);
            if (!closed) {
                Notice.show(context, "↓ " + grouped(count));
            }
        }
        if (!closed) {
            resort();
        }
    }

    /** A single player, reused: creating another for each video is what takes longest. */
    private InlineVideo player(PageImage p) {
        if (video != null && videoHost.equals(p.host) && videoPrivate == p.tab.incognito) {
            return video;
        }
        dropPlayer();
        videoHost = p.host;
        videoPrivate = p.tab.incognito;
        video = new InlineVideo(context, p.page, p.agent, p.tab.incognito, new InlineVideo.Listener() {
            @Override
            public void state(int state) {
                videoState = state;
                Cell c = grid.cellOf(playing);
                if (c != null) {
                    c.showState(true);
                }
            }

            @Override
            public void time(float at, float length) {
                videoAt = at;
                videoLength = length;
                Cell c = grid.cellOf(playing);
                if (c != null) {
                    c.showTime();
                }
            }
        }, () -> {
            playing = null;
            dropPlayer();
            grid.repaintSoon();
        });
        return video;
    }

    private void dropPlayer() {
        if (video == null) {
            return;
        }
        if (video.getParent() instanceof ViewGroup) {
            ((ViewGroup) video.getParent()).removeView(video);
        }
        video.destroy();
        video = null;
    }

    /** With the grid still, leaves the player created and the start of the videos in view already loaded. */
    private void readyVideos() {
        if (closed || playing != null || !previews) {
            return;
        }
        List<String> urls = new ArrayList<>();
        PageImage first = null;
        for (PageImage p : grid.onScreen()) {
            if (p.video && !p.source().isEmpty() && (first == null || p.host.equals(first.host)) && urls.size() < 6) {
                first = first == null ? p : first;
                urls.add(p.source());
            }
        }
        if (first != null) {
            player(first).near(urls);
        }
    }

    /** Plays the video inside the thumbnail, without downloading. One at a time; asking for the same one again stops it. */
    private void toggleVideo(PageImage p) {
        boolean again = playing == p;
        stopVideo();
        if (again || closed) {
            return;
        }
        InlineVideo view = player(p);
        playing = p;
        videoState = InlineVideo.WAIT;
        videoAt = 0f;
        videoLength = 0f;
        grid.repaint();
        if (!p.source().isEmpty()) {
            view.play(p.source(), loud);
            return;
        }
        // Only the thumbnail is known: it asks the site for the file.
        Tab from = awake(p.host, null);
        if (from == null) {
            failVideo(p);
            return;
        }
        JSONArray id = new JSONArray().put(p.post.substring(1));
        boolean danbooru = p.post.charAt(0) == 'd';
        String token = ask(from, danbooru ? id : new JSONArray(), danbooru ? new JSONArray() : id, false, answer -> {
            learn(answer, p.host);
            if (closed) {
                return;
            }
            if (p.original.isEmpty()) {
                failVideo(p);
            } else if (playing == p && video != null) {
                video.play(p.original, loud);
            }
            refresh();
        });
        MAIN.postDelayed(() -> {
            if (WAITING.remove(token) != null) {
                failVideo(p);
            }
        }, PAGE_WAIT);
    }

    private void failVideo(PageImage p) {
        Cell c = closed || playing != p ? null : grid.cellOf(p);
        if (c != null) {
            videoState = InlineVideo.BAD;
            c.showState(true);
        }
    }

    private void stopVideo() {
        if (playing == null) {
            return;
        }
        playing = null;
        if (video != null) {
            video.reset();
            if (video.getParent() instanceof ViewGroup) {
                ((ViewGroup) video.getParent()).removeView(video);
            }
        }
        if (!closed) {
            grid.repaint();
        }
    }

    private void load(PageImage p, ImageView into) {
        Bitmap ready = cache.get(p.thumb);
        if (ready != null) {
            if (into.getTag() == ready && into.getDrawable() != null) {
                return; // already has this thumbnail: repainting the grid doesn't reapply it to every visible cell
            }
            boolean appear = into.getDrawable() == null;
            into.setTag(ready);
            into.setImageBitmap(ready);
            if (appear) {
                into.setAlpha(0f);
                into.animate().alpha(1f).setDuration(180L).start();
            }
        } else {
            if (into.getDrawable() != null) {
                into.setTag(null);
                into.setImageBitmap(null);
            }
            request(p, false, android.os.SystemClock.uptimeMillis());
        }
    }

    /** ahead: still far from the screen, only comes after those already showing. now: the moment of the request; the newest cut in front. */
    private void request(PageImage p, boolean ahead, long now) {
        if (failures.getOrDefault(p.thumb, 0) >= TRIES) {
            return;
        }
        Thumb before = loading.get(p.thumb);
        if (before != null) {
            // It was waiting its turn further back and now it's on screen: it moves ahead.
            if (ahead || (!before.ahead && now - before.asked < 500L) || !LOADER.remove(before)) {
                return;
            }
        }
        Thumb job = new Thumb(p, ahead, now);
        loading.put(p.thumb, job);
        LOADER.execute(job);
    }

    /** A thumbnail in the queue: first those on screen, and among them the ones requested last, which are the ones being seen now. */
    private final class Thumb implements Runnable, Comparable<Thumb> {
        final PageImage pic;
        final boolean ahead;
        final long asked;
        final long number = ORDER.getAndIncrement();

        Thumb(PageImage pic, boolean ahead, long asked) {
            this.pic = pic;
            this.ahead = ahead;
            this.asked = asked;
        }

        @Override
        public int compareTo(Thumb other) {
            if (ahead != other.ahead) {
                return ahead ? 1 : -1;
            }
            // Those from the same moment follow top to bottom.
            long mine = asked / 150L;
            long theirs = other.asked / 150L;
            return mine != theirs ? Long.compare(theirs, mine) : Long.compare(number, other.number);
        }

        @Override
        public void run() {
            if (closed) {
                return;
            }
            Bitmap b = null;
            try {
                int size = dp(170);
                byte[] data = PageFetch.fetch(pic.thumb, pic.agent, pic.page, cookies, 12 * 1024 * 1024);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                o.inSampleSize = 1;
                while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= size) {
                    o.inSampleSize *= 2;
                }
                o.inJustDecodeBounds = false;
                b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            }
            if (b != null) {
                cache.put(pic.thumb, b);
            }
            boolean came = b != null;
            grid.post(() -> {
                // If it leaves memory, it can be loaded again.
                loading.remove(pic.thumb);
                if (came) {
                    // Ahead-prefetches land off screen: rebinding every live cell for those is wasted work;
                    // fill() binds the cell (cache hit) when it scrolls in.
                    if (grid.cellOf(pic) != null) {
                        grid.repaintSoon();
                    }
                    return;
                }
                int times = failures.merge(pic.thumb, 1, Integer::sum);
                if (times < TRIES && !closed) {
                    // The site may have refused for too many requests: tries again, more slowly.
                    grid.postDelayed(grid::repaintSoon, 700L * times);
                }
            });
        }
    }

    private int dp(int v) {
        return Palette.dp(context, v);
    }

    /** Almost invisible, and not entirely: so the player keeps drawing and reports the first frame. */
    private static final float HIDDEN = 0.01f;

    /** Video bar: tapping or dragging jumps to the point. */
    private final class Rail extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Cell cell;
        /** Density captured once: dp() was looking up display metrics on every point of every frame. */
        private final float density = context.getResources().getDisplayMetrics().density;
        /** Sizes used by every onDraw/touch point, precomputed: dp() was re-rounded ~8 times per frame. */
        private final int pad16 = dp(16), y17 = dp(17), edge2 = dp(2), halfDrag = dp(4), halfStill = dp(2);
        private final int knobDrag = dp(9), knobStill = dp(6), touch32 = dp(32);
        private android.graphics.LinearGradient grad;
        private int gradWidth = -1;
        float part;
        boolean dragging;

        Rail(Cell cell) {
            super(context);
            this.cell = cell;
            setContentDescription("Seek forward or back in the video");
        }

        private int dp(int v) {
            return Math.round(v * density);
        }

        void set(float part) {
            this.part = Math.max(0f, Math.min(1f, part));
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float pad = pad16;
            float end = getWidth() - pad;
            float y = getHeight() - y17;
            float half = dragging ? halfDrag : halfStill;
            float x = pad + (end - pad) * part;
            paint.setShader(null);
            // Dark outline, to show up on bright video too.
            paint.setColor(0x66000000);
            canvas.drawRoundRect(pad - edge2, y - half - edge2, end + edge2, y + half + edge2, half + edge2, half + edge2, paint);
            paint.setColor(0x80FFFFFF);
            canvas.drawRoundRect(pad, y - half, end, y + half, half, half, paint);
            paint.setColor(0xFFFFFFFF);
            if (grad == null || gradWidth != getWidth()) {
                gradWidth = getWidth();
                grad = new android.graphics.LinearGradient(pad, 0, end, 0, Palette.accent, Palette.glow, android.graphics.Shader.TileMode.CLAMP);
            }
            paint.setShader(grad);
            canvas.drawRoundRect(pad, y - half, x, y + half, half, half, paint);
            paint.setShader(null);
            canvas.drawCircle(x, y, dragging ? knobDrag : knobStill, paint);
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(android.view.MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                dragging = true;
                // Neither scrolling the grid nor turning the page during the drag.
                getParent().requestDisallowInterceptTouchEvent(true);
                grid.keepStill();
            }
            if (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_MOVE) {
                set((ev.getX() - pad16) / Math.max(1f, getWidth() - touch32));
                cell.showTime();
                if (video != null) {
                    video.seek(part);
                }
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                dragging = false;
                invalidate();
            }
            return true;
        }
    }

    /** Thread on the edge of the grid: which image you're on, out of how many, and where you stopped last time. Dragging the tip scrolls the list. */
    private final class Place extends FrameLayout {
        /** With less than this, almost everything fits on screen. */
        private static final int FEW = 10;
        private static final int KEPT = 300;

        private final android.content.SharedPreferences store = context.getSharedPreferences("picker_place", Context.MODE_PRIVATE);
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path ribbon = new android.graphics.Path();
        private final DownloadCard.Caption now = new DownloadCard.Caption(context);
        private final DownloadCard.Caption before = new DownloadCard.Caption(context);
        /** Density captured once: update/follow run on every scroll pixel and used to query display metrics each time. */
        private final float density = context.getResources().getDisplayMetrics().density;
        private final int pad = dp(14);
        /** update/follow/onDraw run on every scroll pixel: these dp() values were re-rounded ~15 times per frame. */
        private final int slack2 = dp(2), back40 = dp(40), near18 = dp(18), edge34 = dp(34), reach26 = dp(26);
        private final int line6 = dp(6), line3 = dp(3), knob4 = dp(4), knobY14 = dp(14), knobY10 = dp(10);
        /** grouped(was) for the "stopped here" label, rebuilt only when was changes: it allocated on every scroll pixel while offered. */
        private int beforeWas = -1;
        private String beforeGroup = "";

        private int dp(int v) {
            return Math.round(v * density);
        }

        /** The open page, hashed; null when nothing is saved. */
        private String key;
        /** Changes when the "stopped here" mark changes topic; the cell uses it to avoid recalculating the badge on every repaint. */
        int version;
        /** The farthest image already seen, and which one it was when the page opened. */
        private String best = "";
        private String opened = "";
        private boolean dirty;
        /** Position of best on the grid, counting from 1, or 0 if it's not on it. */
        private int was;
        /** The place it had when saved: with fewer images than that, it may still arrive. */
        private int kept;
        /** best exists, but isn't on the grid now: can't compare. */
        private boolean hidden;

        private float part;
        /** Height of the mark on the thread, from 0 to 1, or -1 for no mark. */
        private float mark = -1f;
        private boolean dragging;
        private final Runnable flush = this::flush;
        /** When the labels last followed the scroll: the fade timer reschedules itself instead of remove/post on every scroll pixel. */
        private long shownAt;
        private boolean fadePending;
        private final Runnable fade = new Runnable() {
            @Override
            public void run() {
                long wait = 2500L - (android.os.SystemClock.uptimeMillis() - shownAt);
                if (wait > 0) {
                    postDelayed(this, wait);
                    return;
                }
                fadePending = false;
                animate().alpha(0.6f).setDuration(300L).start();
            }
        };
        private String lastNow = "", lastNowB = "", lastBefore = "", lastDesc = "";
        /** Inputs of the last formatted labels/description: avoids building the same strings on every scroll pixel. */
        private int countN = -1, countTotal = -1, countLeaf = -1;
        private boolean countPlus;
        private int descN = -1, descTotal = -1, descWas = -1;
        private float nowY = Float.NaN, beforeY = Float.NaN;
        private int beforeVis = -1;
        private final android.graphics.Rect excl = new android.graphics.Rect();
        private final List<android.graphics.Rect> exclList = new ArrayList<>(1);
        private int exclY = Integer.MIN_VALUE;

        Place() {
            super(context);
            setWillNotDraw(false);
            setVisibility(GONE);
            for (View v : new View[]{before, now}) {
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
                lp.rightMargin = dp(13);
                addView(v, lp);
            }
        }

        private String id(PageImage p) {
            return Integer.toHexString((p.post.isEmpty() ? p.url : p.host + p.post).hashCode());
        }

        boolean flagged(PageImage p) {
            return !opened.isEmpty() && opened.equals(id(p));
        }

        /** The grid is about to be rebuilt: another page, another filter or more images. */
        void load() {
            String page = everything || all.isEmpty() ? null
                    : java.util.UUID.nameUUIDFromBytes(all.get(0).page.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            if (!java.util.Objects.equals(page, key)) {
                flush();
                key = page;
                String[] saved = (page == null || tab.incognito ? "" : store.getString(page, "")).split(" ");
                best = saved[0];
                try {
                    kept = saved.length > 2 ? Integer.parseInt(saved[1]) : 0;
                } catch (NumberFormatException ignored) {
                    kept = 0;
                }
                opened = best;
                version++;
            }
            was = 0;
            hidden = order != 0;
            if (best.isEmpty() || hidden) {
                return;
            }
            for (int i = 0; i < shown.size() && was == 0; i++) {
                was = best.equals(id(shown.get(i))) ? i + 1 : 0;
            }
            if (was == 0) {
                // Stopped on a page that hasn't been combined yet: the place stays saved until it arrives.
                hidden = kept > all.size();
                for (PageImage p : all) {
                    hidden |= best.equals(id(p));
                }
            }
        }

        /** How many have already passed the top part of the screen. */
        private int seen(int bottom) {
            int first = 0;
            for (int end = grid.spots.size(); first < end; ) {
                int mid = (first + end) >>> 1;
                if (grid.spots.get(mid).centerY() < bottom) {
                    first = mid + 1;
                } else {
                    end = mid;
                }
            }
            return first;
        }

        private int end() {
            return grid.area.getMinimumHeight() - grid.getHeight();
        }

        void update() {
            int total = grid.spots.size();
            int y = grid.getScrollY();
            int end = end();
            if (total < FEW || end <= 0 || total != shown.size()) {
                if (getVisibility() != GONE) {
                    setVisibility(GONE);
                }
                return;
            }
            boolean over = y >= end - slack2;
            int n = over ? total : Math.max(1, seen(y + grid.getHeight() - back40));
            // Scrolling along the thread isn't looking: it only counts where you let go.
            if (key != null && !hidden && !dragging && n > was && y > 0) {
                was = n;
                kept = n;
                best = id(shown.get(n - 1));
                dirty = true;
                removeCallbacks(flush);
                postDelayed(flush, 600L);
            }
            PageCrawl c = everything ? null : crawls.get(tab);
            int leaf = c == null ? 0 : shown.get(n - 1).leaf;
            boolean plus = c != null && !c.done();
            if (n != countN || total != countTotal || leaf != countLeaf || plus != countPlus) {
                countN = n;
                countTotal = total;
                countLeaf = leaf;
                countPlus = plus;
                String nowA = grouped(n);
                String nowB = "/" + grouped(total) + (plus ? "+" : "") + (leaf > 0 ? "  p. " + grouped(leaf) : "");
                lastNow = nowA;
                lastNowB = nowB;
                now.set(nowA, nowB);
            }
            part = Math.max(0f, Math.min(1f, y / (float) end));
            // Only marks what is well below: going up a bit to look back doesn't count.
            boolean offer = was > n && grid.spots.get(was - 1).top > y + grid.getHeight() * 3 / 2;
            mark = offer ? Math.min(1f, grid.spots.get(was - 1).top / (float) end) : -1f;
            String beforeText;
            if (!offer) {
                beforeText = "";
            } else if (was == beforeWas) {
                beforeText = beforeGroup;
            } else {
                beforeWas = was;
                beforeText = beforeGroup = grouped(was);
            }
            if (!beforeText.equals(lastBefore)) {
                lastBefore = beforeText;
                before.set(beforeText, "");
            }
            int descWas = offer ? was : -1;
            if (n != descN || total != descTotal || descWas != this.descWas) {
                descN = n;
                descTotal = total;
                this.descWas = descWas;
                String desc = "Image " + n + " of " + total + (offer ? ". Stopped at " + was : "");
                lastDesc = desc;
                setContentDescription(desc);
            }
            if (getVisibility() != VISIBLE) {
                setVisibility(VISIBLE);
            }
            follow();
            invalidate();
            if (getAlpha() != 1f) {
                animate().cancel();
                setAlpha(1f);
            }
            shownAt = android.os.SystemClock.uptimeMillis();
            if (dragging) {
                if (fadePending) {
                    fadePending = false;
                    removeCallbacks(fade);
                }
            } else if (!fadePending) {
                fadePending = true;
                postDelayed(fade, 2500L);
            }
        }

        private float at(float part) {
            return pad + (getHeight() - pad * 2) * part;
        }

        /** The labels follow the tip and the mark; the mark loses its own if the two touch. */
        private void follow() {
            float tip = at(part);
            float nextNow = tip - now.getHeight() / 2f;
            if (nowY != nextNow) {
                nowY = nextNow;
                now.setTranslationY(nextNow);
            }
            float nextBefore = at(Math.max(0f, mark)) - before.getHeight() / 2f;
            if (beforeY != nextBefore) {
                beforeY = nextBefore;
                before.setTranslationY(nextBefore);
            }
            int vis = mark >= 0f && Math.abs(at(mark) - tip) > near18 ? VISIBLE : INVISIBLE;
            if (beforeVis != vis) {
                beforeVis = vis;
                before.setVisibility(vis);
            }
            // At the edge, the back gesture would take the tip's touch; it only resends when the tip moves enough.
            int iy = Math.round(tip);
            if (Math.abs(iy - exclY) >= slack2) {
                exclY = iy;
                excl.set(getWidth() - edge34, iy - reach26, getWidth(), iy + reach26);
                exclList.clear();
                exclList.add(excl);
                setSystemGestureExclusionRects(exclList);
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            exclY = Integer.MIN_VALUE;
            follow();
        }

        private android.graphics.LinearGradient grad;
        private int gradHeight = -1;

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float x = getWidth() - line6;
            float half = line3 / 2f;
            float tip = at(part);
            paint.setShader(null);
            paint.setColor(Palette.alpha(Palette.text, 0x2E));
            canvas.drawRoundRect(x - half, at(0f), x + half, at(1f), half, half, paint);
            paint.setColor(0xFFFFFFFF);
            if (grad == null || gradHeight != getHeight()) {
                gradHeight = getHeight();
                grad = new android.graphics.LinearGradient(0, at(0f), 0, at(1f), Palette.accent, Palette.glow, android.graphics.Shader.TileMode.CLAMP);
            }
            paint.setShader(grad);
            canvas.drawRoundRect(x - half, at(0f), x + half, tip, half, half, paint);
            canvas.drawRoundRect(x - (dragging ? knob4 : line3), tip - (dragging ? knobY14 : knobY10), x + (dragging ? knob4 : line3), tip + (dragging ? knobY14 : knobY10), knob4, knob4, paint);
            paint.setShader(null);
            if (mark >= 0f) {
                float y = at(mark);
                float w = knob4;
                float h = line6;
                ribbon.reset();
                ribbon.moveTo(x - w, y - h);
                ribbon.lineTo(x + w, y - h);
                ribbon.lineTo(x + w, y + h);
                ribbon.lineTo(x, y + h / 2f);
                ribbon.lineTo(x - w, y + h);
                ribbon.close();
                paint.setColor(Palette.text);
                canvas.drawPath(ribbon, paint);
            }
        }

        private float grab;
        private boolean jumping;

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(android.view.MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                float tip = at(part);
                dragging = ev.getX() > getWidth() - dp(34) && Math.abs(ev.getY() - tip) < dp(26);
                jumping = !dragging && mark >= 0f && ev.getX() > getWidth() - dp(48) && Math.abs(ev.getY() - at(mark)) < dp(22);
                if (!dragging) {
                    // The rest of the touch belongs to the grid.
                    return jumping;
                }
                grab = ev.getY() - tip;
                grid.touching = true;
                grid.removeCallbacks(grid.snap);
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                now.setPivotX(now.getWidth());
                now.setPivotY(now.getHeight() / 2f);
                now.animate().scaleX(1.5f).scaleY(1.5f).setDuration(140L).start();
                update();
            } else if (action == android.view.MotionEvent.ACTION_MOVE && dragging) {
                float to = (ev.getY() - grab - pad) / Math.max(1f, getHeight() - pad * 2);
                now.setPivotX(now.getWidth());
                grid.scrollTo(0, Math.round(Math.max(0f, Math.min(1f, to)) * Math.max(0, end())));
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    dragging = false;
                    grid.touching = false;
                    grid.postDelayed(grid.snap, 80);
                    now.animate().scaleX(1f).scaleY(1f).setDuration(140L).start();
                    update();
                } else if (jumping && action == android.view.MotionEvent.ACTION_UP && was > 0 && was <= grid.spots.size()) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    grid.scrollTo(0, grid.spots.get(was - 1).top);
                }
                jumping = false;
            }
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(flush);
            removeCallbacks(fade);
            fadePending = false;
        }

        void flush() {
            removeCallbacks(flush);
            if (!dirty || key == null || tab.incognito) {
                return;
            }
            dirty = false;
            android.content.SharedPreferences.Editor edit = store.edit();
            Map<String, ?> old = store.getAll();
            if (old.size() >= KEPT) {
                // The oldest make room for the new ones.
                List<String> keys = new ArrayList<>(old.keySet());
                keys.sort(java.util.Comparator.comparingLong(k -> {
                    String v = String.valueOf(old.get(k));
                    try {
                        return Long.parseLong(v.substring(v.lastIndexOf(' ') + 1));
                    } catch (NumberFormatException ignored) {
                        return 0L;
                    }
                }));
                keys.subList(0, KEPT / 3).forEach(edit::remove);
            }
            edit.putString(key, best + " " + kept + " " + System.currentTimeMillis()).apply();
        }
    }

    private final class Cell extends FrameLayout {
        /** Shrinks when checked; the cell itself stays for the scroll turn. */
        final FrameLayout box = new FrameLayout(context);
        final ImageView image = new ImageView(context);
        final View frame = new View(context);
        final BrowserIcon check = new BrowserIcon(context, BrowserIcon.CHECK, Palette.contrastingText(Palette.accent));
        final FrameLayout play = new FrameLayout(context);
        /** Where the video plays, over the thumbnail. */
        final FrameLayout screen = new FrameLayout(context);
        final LoadingRing spin = new LoadingRing(context);
        final Rail rail = new Rail(this);
        /** Marks where you stopped last time. */
        final BrowserIcon flag = new BrowserIcon(context, BrowserIcon.BOOKMARK_ON, Palette.accent);
        final BrowserIcon sound = new BrowserIcon(context, BrowserIcon.VOLUME, 0xFFFFFFFF);
        final TextView badge = BrowserSheets.label(context, "", 11, 0xFFFFFFFF, true);
        final TextView info = BrowserSheets.label(context, "", 11, 0xFFFFFFFF, true);
        PageImage pic;
        private PageImage boundPic;
        private boolean boundOn, boundSaved, boundFlag;
        private PageImage flagPic;
        private int flagVer = -1;
        private long boundBytes = -1;
        private String boundSize = "";
        private PageImage infoPic;
        private boolean infoRoomy;
        private String infoSize = "";
        private String boundTag, boundInfo, boundDesc;
        /** Width from which the resolution fits next to the badge, calculated once per cell. */
        private final int roomyW = dp(200);
        private int shownAtSec = Integer.MIN_VALUE, shownLenSec = Integer.MIN_VALUE;
        /** Last values applied by Reel.turn, which runs on every scroll frame. */
        float turnPivotX = Float.NaN, turnPivotY = Float.NaN, turnRot = Float.NaN, turnScale = Float.NaN, turnAlpha = Float.NaN;

        Cell() {
            super(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x12), 0, 0, dp(10)));
            image.setClipToOutline(true);
            addView(box, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            setCameraDistance(8000 * getResources().getDisplayMetrics().density);
            box.addView(image, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            play.setBackground(Palette.roundRect(0x99000000, 0xE6FFFFFF, dp(2), dp(24)));
            play.addView(new BrowserIcon(context, BrowserIcon.PLAY, 0xFFFFFFFF), new LayoutParams(dp(30), dp(30), Gravity.CENTER));
            screen.setBackground(Palette.roundRect(0, 0, 0, dp(10)));
            screen.setClipToOutline(true);
            screen.setVisibility(GONE);
            screen.setAlpha(HIDDEN);
            box.addView(screen, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            box.addView(play, new LayoutParams(dp(48), dp(48), Gravity.CENTER));
            sound.setContentDescription("Sound");
            sound.setVisibility(GONE);
            sound.setOnClickListener(v -> {
                loud = !loud;
                if (video != null) {
                    video.sound(loud);
                }
                paintSound();
            });
            Palette.springy(sound);
            LayoutParams soundLp = new LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.END);
            soundLp.setMargins(0, dp(7), dp(7), 0);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            badge.setBackground(Palette.roundRect(0x80000000, 0, 0, dp(9)));
            LayoutParams badgeLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            badgeLp.setMargins(dp(6), dp(6), 0, 0);
            box.addView(badge, badgeLp);
            info.setPadding(dp(8), dp(3), dp(8), dp(3));
            info.setSingleLine(true);
            info.setBackground(Palette.roundRect(0x80000000, 0, 0, dp(9)));
            LayoutParams infoLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            infoLp.setMargins(dp(6), 0, 0, dp(6));
            box.addView(info, infoLp);
            box.addView(frame, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LayoutParams lp = new LayoutParams(dp(24), dp(24), Gravity.BOTTOM | Gravity.END);
            lp.setMargins(0, 0, dp(7), dp(7));
            box.addView(check, lp);
            flag.setBackground(Palette.roundRect(0xCC000000, 0, 0, dp(15)));
            flag.setVisibility(GONE);
            LayoutParams flagLp = new LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            flagLp.topMargin = dp(8);
            box.addView(flag, flagLp);
            box.addView(spin, new LayoutParams(dp(50), dp(50), Gravity.CENTER));
            spin.setVisibility(GONE);
            LayoutParams railLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), Gravity.BOTTOM);
            box.addView(rail, railLp);
            rail.setVisibility(GONE);
            box.addView(sound, soundLp);
            setOnClickListener(v -> {
                long now = android.os.SystemClock.uptimeMillis();
                // The first tap checks right away, without waiting to see if another comes; the second downloads.
                boolean twice = pic == tapped && now - tappedAt < TWICE;
                tapped = twice ? null : pic;
                tappedAt = now;
                if (twice && !turning) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    start(List.of(pic));
                    return;
                }
                if (!chosen.remove(pic)) {
                    chosen.add(pic);
                }
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                refresh();
            });
            // One tap checks; holding plays the video, and holding again stops it.
            setOnTouchListener(new Hold());
        }

        /** Shorter than Android's hold, and the file starts coming while the finger waits. */
        private final class Hold implements View.OnTouchListener {
            private final int slop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
            private float x;
            private float y;
            private boolean held;
            private boolean warmed;
            private final Runnable warm = () -> {
                if (playing == null && !pic.source().isEmpty()) {
                    warmed = true;
                    player(pic).warm(pic.source());
                }
            };
            private final Runnable fire = () -> {
                held = true;
                setPressed(false);
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                toggleVideo(pic);
            };

            private void drop() {
                removeCallbacks(warm);
                removeCallbacks(fire);
                if (warmed && !held && playing == null && video != null) {
                    video.reset();
                }
                warmed = false;
            }

            @android.annotation.SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, android.view.MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    held = false;
                    x = ev.getRawX();
                    y = ev.getRawY();
                    if (pic.video && previews) {
                        postDelayed(warm, 110L);
                        postDelayed(fire, 280L);
                    }
                } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                    if (Math.hypot(ev.getRawX() - x, ev.getRawY() - y) > slop) {
                        drop();
                    }
                } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                    drop();
                }
                // After holding, releasing doesn't check.
                return held;
            }
        }

        private int soundLook = -1;

        private void paintSound() {
            int look = loud ? 1 : 0;
            if (soundLook == look) {
                return;
            }
            soundLook = look;
            sound.setColor(loud ? Palette.contrastingText(Palette.accent) : 0x99FFFFFF);
            sound.setBackground(Palette.roundRect(loud ? Palette.accent : 0x99000000, 0, 0, dp(18)));
        }

        private static void vis(View v, boolean on) {
            int want = on ? VISIBLE : GONE;
            if (v.getVisibility() != want) {
                v.setVisibility(want);
            }
        }

        /** The cell is recycled: the video follows its image, not the cell. */
        private void bindVideo() {
            boolean mine = pic == playing && video != null;
            if (mine && video.getParent() != screen) {
                if (video.getParent() instanceof ViewGroup) {
                    ((ViewGroup) video.getParent()).removeView(video);
                }
                screen.addView(video, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } else if (!mine) {
                if (screen.getChildCount() > 0) {
                    screen.removeAllViews();
                }
            }
            vis(screen, mine);
            vis(sound, mine);
            vis(rail, mine);
            vis(play, pic.video && !mine);
            if (mine) {
                paintSound();
                vis(info, false);
                showTime();
                showState(false);
            } else {
                screen.animate().cancel();
                if (screen.getAlpha() != HIDDEN) {
                    screen.setAlpha(HIDDEN);
                }
                vis(spin, false);
            }
        }

        /** Until the first frame, what you see is the thumbnail, with the ring over it. */
        void showState(boolean smooth) {
            vis(spin, videoState != InlineVideo.SHOWN);
            spin.set(videoState == InlineVideo.BAD);
            if (videoState == InlineVideo.SHOWN && screen.getAlpha() < 1f) {
                screen.animate().cancel();
                if (smooth) {
                    screen.animate().alpha(1f).setDuration(160L).start();
                } else {
                    screen.setAlpha(1f);
                }
            } else if (videoState == InlineVideo.BAD) {
                screen.animate().cancel();
                screen.setAlpha(HIDDEN);
            }
        }

        void showTime() {
            if (!rail.dragging) {
                rail.set(videoLength > 0f ? videoAt / videoLength : 0f);
            }
            if (videoLength > 0f) {
                float at = rail.dragging ? rail.part * videoLength : videoAt;
                int atSec = (int) at, lenSec = (int) videoLength;
                if (atSec != shownAtSec || lenSec != shownLenSec) {
                    shownAtSec = atSec;
                    shownLenSec = lenSec;
                    badge.setText(clock(atSec) + " / " + clock(lenSec));
                }
                if (badge.getVisibility() != VISIBLE) {
                    badge.setVisibility(VISIBLE);
                }
            }
        }

        private String clock(float s) {
            int t = (int) s;
            return t / 60 + ":" + (t % 60 < 10 ? "0" : "") + t % 60;
        }

        void bind(PageImage next, boolean animate) {
            if (pic != next) {
                image.animate().cancel();
                image.setAlpha(1f);
                image.setTag(null);
                image.setImageDrawable(null);
            }
            pic = next;
            boolean on = chosen.contains(pic);
            load(pic, image);
            if (pic != flagPic || place.version != flagVer) {
                flagPic = pic;
                flagVer = place.version;
                boolean flagged = place.flagged(pic);
                if (flagged != boundFlag) {
                    boundFlag = flagged;
                    flag.setVisibility(flagged ? View.VISIBLE : View.GONE);
                }
            }
            boolean saved = pic.saved && !on;
            if (pic != boundPic || on != boundOn || saved != boundSaved) {
                boundPic = pic;
                boundOn = on;
                boundSaved = saved;
                frame.setBackground(on ? Palette.roundRect(Palette.alpha(Palette.accent, 0x2E), Palette.accent, dp(2), dp(10))
                        : saved ? Palette.roundRect(0x80000000, 0, 0, dp(10)) : null);
                check.setVisibility(on || saved ? View.VISIBLE : View.GONE);
                check.setKind(saved ? BrowserIcon.ARROW_DOWN : BrowserIcon.CHECK);
                check.setColor(saved ? 0xFFFFFFFF : Palette.contrastingText(Palette.accent));
                check.setBackground(Palette.roundRect(saved ? 0xB3000000 : Palette.accent, 0, 0, dp(12)));
                check.setElevation(dp(3));
                String what = pic.video ? "Video" : "Image";
                String desc = on ? what + ", selected" : saved ? what + ", already downloaded" : what;
                if (!desc.equals(boundDesc)) {
                    boundDesc = desc;
                    setContentDescription(desc);
                }
            }
            String tag = !pic.badge.isEmpty() ? pic.badge : pic.video ? "VIDEO" : "";
            if (!tag.equals(boundTag)) {
                boundTag = tag;
                badge.setText(tag);
                badge.setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE);
            }
            String size = "";
            if (pic.bytes > 0) {
                if (pic.bytes != boundBytes) {
                    boundBytes = pic.bytes;
                    boundSize = android.text.format.Formatter.formatShortFileSize(context, pic.bytes);
                }
                size = boundSize;
            }
            // The resolution only goes in where there's width left next to the ✓.
            boolean roomy = getLayoutParams() != null && getLayoutParams().width >= roomyW;
            String infoText;
            if (pic == infoPic && roomy == infoRoomy && size.equals(infoSize)) {
                infoText = boundInfo;
            } else {
                infoText = roomy && !pic.dims.isEmpty() ? (size.isEmpty() ? pic.dims : size + " · " + pic.dims) : size;
                infoPic = pic;
                infoRoomy = roomy;
                infoSize = size;
            }
            if (!infoText.equals(boundInfo)) {
                boundInfo = infoText;
                info.setText(infoText);
                info.setVisibility(infoText.isEmpty() ? View.GONE : View.VISIBLE);
            }
            bindVideo();
            float scale = on ? 0.94f : 1f;
            if (animate) {
                if (Math.abs(box.getScaleX() - scale) > 0.001f) {
                    box.animate().cancel();
                    box.animate().scaleX(scale).scaleY(scale).setDuration(170L).setInterpolator(Palette.SPRING).start();
                }
            } else if (Math.abs(box.getScaleX() - scale) > 0.001f || Math.abs(box.getScaleY() - scale) > 0.001f) {
                box.animate().cancel();
                box.setScaleX(scale);
                box.setScaleY(scale);
            }
        }
    }

    /**
     * Each row joins whole images, uncropped, until it fills the width. It scrolls like a picker wheel: it stops aligned on a row, vibrates on each one, and those past
     * the edges turn back. Only cells near the screen exist, because the page can have hundreds.
     */
    private final class Reel extends ScrollView {
        private final FrameLayout area = new FrameLayout(context);
        private final java.util.TreeMap<Integer, Cell> live = new java.util.TreeMap<>();
        private final java.util.ArrayDeque<Cell> pool = new java.util.ArrayDeque<>();
        private final int gap = dp(4);
        private final List<android.graphics.Rect> spots = new ArrayList<>();
        private final List<Integer> rows = new ArrayList<>();
        private int tick;
        private int lastY = -1;
        private boolean touching;
        private final Runnable snap = new Runnable() {
            @Override
            public void run() {
                int y = getScrollY();
                if (touching || rows.isEmpty() || !isAttachedToWindow()) {
                    return;
                }
                if (y != lastY) {
                    lastY = y;
                    postDelayed(this, 80);
                    return;
                }
                int target = Math.min(rows.get(rowAt(y)), end());
                // At the end of the list the last row stays whole, even out of alignment.
                if (target != y && y < end()) {
                    smoothScrollTo(0, target);
                }
            }
        };

        Reel() {
            super(context);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            addView(area, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private final int slop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        private float sideX;
        private float sideY;
        /** The finger has already chosen: sideways turns the page, up and down scrolls. */
        private boolean swiping;
        private boolean upright;

        /** Swiping sideways turns the page, like the arrows. True if the touch already belongs to this gesture. */
        private boolean sideways(android.view.MotionEvent ev, int action) {
            float dx = ev.getRawX() - sideX;
            float dy = ev.getRawY() - sideY;
            if (!swiping) {
                if (action != android.view.MotionEvent.ACTION_MOVE) {
                    return false;
                }
                if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    swiping = true;
                    removeCallbacks(snap);
                    animate().cancel();
                    // The grid drops the touch, so it doesn't check the image under the finger.
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(ev);
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                } else {
                    upright = Math.abs(dy) > slop;
                    return false;
                }
            }
            int step = dx < 0 ? 1 : -1;
            boolean leads = !turning && (step > 0 ? nextBtn : prevBtn).getVisibility() == View.VISIBLE;
            if (action == android.view.MotionEvent.ACTION_MOVE) {
                // With no page on that side, the grid resists.
                setTranslationX(leads ? dx * 0.8f : dx * 0.18f);
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                swiping = false;
                upright = true;
                touching = false;
                postDelayed(snap, 80);
                animate().translationX(0f).setDuration(140L).setInterpolator(Palette.EASE_OUT).start();
                boolean quick = ev.getEventTime() - ev.getDownTime() < 300L && Math.abs(dx) > dp(40);
                if (action == android.view.MotionEvent.ACTION_UP && leads && (quick || Math.abs(dx) > getWidth() / 4f)) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    ImagePicker.this.turn(step);
                }
            }
            return true;
        }

        /** The new page enters from the side you went to. */
        void enter(int step) {
            animate().cancel();
            setTranslationX(step * getWidth() * 0.35f);
            animate().translationX(0f).alpha(1f).setDuration(150L).setInterpolator(Palette.EASE_OUT).start();
        }

        private int rowAt(int y) {
            int at = java.util.Collections.binarySearch(rows, y);
            if (at >= 0) {
                return at;
            }
            at = -at - 1;
            return at == 0 ? 0 : at == rows.size() || y - rows.get(at - 1) <= rows.get(at) - y ? at - 1 : at;
        }

        private int end() {
            return Math.max(0, area.getHeight() - getHeight());
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                sideX = ev.getRawX();
                sideY = ev.getRawY();
                swiping = false;
                upright = turning;
            } else if (swiping || !upright) {
                if (sideways(ev, action)) {
                    return true;
                }
            }
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                touching = true;
                removeCallbacks(snap);
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                touching = false;
                removeCallbacks(snap);
                postDelayed(snap, 80);
            }
            return super.dispatchTouchEvent(ev);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            // During layout you can't swap the children.
            post(() -> arrange(false));
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldL, int oldT) {
            super.onScrollChanged(l, t, oldL, oldT);
            if (rows.isEmpty()) {
                return;
            }
            fill();
            place.update();
            readySoon();
            int row = rowAt(t);
            if (row != tick) {
                tick = row;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
            if (!touching) {
                removeCallbacks(snap);
                postDelayed(snap, 80);
            }
        }

        void arrange(boolean keepPlace) {
            int top = keepPlace ? getScrollY() : 0;
            for (Cell c : live.values()) {
                area.removeView(c);
                pool.push(c);
            }
            live.clear();
            reached = -1;
            rows.clear();
            place.load();
            if (getWidth() == 0) {
                spots.clear();
                return;
            }
            int width = getWidth();
            int ideal = Math.min(dp(250), getHeight() * 3 / 5);
            int y = 0;
            int spotCount = 0;
            for (int from = 0; from < shown.size(); ) {
                float sum = 0f;
                int to = from;
                float height;
                do {
                    sum += shown.get(to++).ratio;
                    height = (width - gap * (to - from - 1)) / sum;
                } while (to < shown.size() && height > ideal * 1.15f);
                // Little was left on the last row: it stays centered, without stretching.
                height = Math.min(height, ideal * 1.15f);
                float x = (width - height * sum - gap * (to - from - 1)) / 2f;
                rows.add(y);
                for (int i = from; i < to; i++) {
                    float w = height * shown.get(i).ratio;
                    int l = Math.round(x), t = y, r = Math.round(x + w), b = y + Math.round(height);
                    if (spotCount < spots.size()) {
                        spots.get(spotCount).set(l, t, r, b);
                    } else {
                        spots.add(new android.graphics.Rect(l, t, r, b));
                    }
                    spotCount++;
                    x += w + gap;
                }
                y += Math.round(height) + gap;
                from = to;
            }
            while (spots.size() > spotCount) {
                spots.remove(spots.size() - 1);
            }
            // Slack so the download button doesn't cover the last row.
            area.setMinimumHeight(y == 0 ? 0 : y - gap + dp(88));
            top = Math.min(top, Math.max(0, area.getMinimumHeight() - getHeight()));
            tick = rows.isEmpty() ? 0 : rowAt(top);
            scrollTo(0, top);
            fill();
            place.update();
            if (playing != null && !visible(playing)) {
                stopVideo();
            }
            readySoon();
        }

        private boolean visible(PageImage p) {
            return cellOf(p) != null;
        }

        Cell cellOf(PageImage p) {
            for (Cell c : live.values()) {
                if (c.pic == p) {
                    return c;
                }
            }
            return null;
        }

        /** The images showing now, top to bottom. */
        List<PageImage> onScreen() {
            List<PageImage> out = new ArrayList<>();
            for (int i : live.keySet()) {
                if (i < 0 || i >= spots.size()) {
                    continue;
                }
                android.graphics.Rect spot = spots.get(i);
                if (spot.bottom > getScrollY() && spot.top < getScrollY() + getHeight()) {
                    out.add(shown.get(i));
                }
            }
            return out;
        }

        void keepStill() {
            upright = true;
        }

        private boolean readyPending;
        private long lastScroll;
        /** Reschedules itself until 150 ms after the last scroll, without remove/post churn on every frame. */
        private final Runnable ready = new Runnable() {
            @Override
            public void run() {
                long wait = 150L - (android.os.SystemClock.uptimeMillis() - lastScroll);
                if (wait > 0) {
                    postDelayed(this, wait);
                    return;
                }
                readyPending = false;
                readyVideos();
            }
        };

        private void readySoon() {
            lastScroll = android.os.SystemClock.uptimeMillis();
            if (!readyPending) {
                readyPending = true;
                postDelayed(ready, 150L);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(snap);
            removeCallbacks(ready);
            readyPending = false;
        }

        /** How far the grid has been built; changes as you scroll. */
        private int reached = -1;

        private void fill() {
            int from = getScrollY() - getHeight() / 2;
            int to = getScrollY() + getHeight() * 3 / 2;
            int first = 0;
            for (int end = spots.size(); first < end; ) {
                int mid = (first + end) >>> 1;
                if (spots.get(mid).bottom < from) {
                    first = mid + 1;
                } else {
                    end = mid;
                }
            }
            int last = first;
            while (last < spots.size() && spots.get(last).top <= to) {
                last++;
            }
            // The visible range is usually the same on consecutive scroll frames: skip the removal scan when no live cell is outside it.
            if (!live.isEmpty() && (live.firstKey() < first || live.lastKey() >= last)) {
                live.entrySet().removeIf(e -> {
                    android.graphics.Rect spot = spots.get(e.getKey());
                    if (spot.bottom >= from && spot.top <= to) {
                        return false;
                    }
                    if (e.getValue().pic == playing) {
                        // Left the screen: stops using data. Outside here, so as not to touch the cells mid-loop.
                        post(() -> {
                            if (playing != null && !visible(playing)) {
                                stopVideo();
                            }
                        });
                    }
                    area.removeView(e.getValue());
                    pool.push(e.getValue());
                    return true;
                });
            }
            int i = first;
            for (; i < last; i++) {
                android.graphics.Rect spot = spots.get(i);
                Cell c = live.get(i);
                if (c == null) {
                    c = pool.isEmpty() ? new Cell() : pool.pop();
                    FrameLayout.LayoutParams lp = c.getLayoutParams() instanceof FrameLayout.LayoutParams
                            ? (FrameLayout.LayoutParams) c.getLayoutParams() : new FrameLayout.LayoutParams(spot.width(), spot.height());
                    lp.width = spot.width();
                    lp.height = spot.height();
                    lp.leftMargin = spot.left;
                    lp.topMargin = spot.top;
                    c.setLayoutParams(lp);
                    c.bind(shown.get(i), false);
                    area.addView(c, lp);
                    live.put(i, c);
                }
                turn(c, spot);
            }
            if (i != reached) {
                reached = i;
                for (int end = Math.min(shown.size(), i + AHEAD); i < end; i++) {
                    if (cache.get(shown.get(i).thumb) == null) {
                        request(shown.get(i), true, android.os.SystemClock.uptimeMillis());
                    }
                }
            }
        }

        private void turn(Cell c, android.graphics.Rect spot) {
            float height = spot.height();
            int y = spot.top - getScrollY();
            float above = Math.max(0f, Math.min(1f, -y / height));
            float below = Math.max(0f, Math.min(1f, (y + height - getHeight()) / height));
            float out = Math.max(above, below);
            // The turn starts from the middle of the whole row, so its images move together.
            float px = getWidth() / 2f - spot.left, py = above > 0f ? height : 0f;
            float rot = above > 0f ? above * 40f : below * -40f;
            float scale = 1f - out * 0.1f, alpha = 1f - out * 0.5f;
            // Fully visible rows repeat the same transform on every scroll frame: only touch the properties when they change.
            if (c.turnPivotX != px) {
                c.turnPivotX = px;
                c.setPivotX(px);
            }
            if (c.turnPivotY != py) {
                c.turnPivotY = py;
                c.setPivotY(py);
            }
            if (c.turnRot != rot) {
                c.turnRot = rot;
                c.setRotationX(rot);
            }
            if (c.turnScale != scale) {
                c.turnScale = scale;
                c.setScaleX(scale);
                c.setScaleY(scale);
            }
            if (c.turnAlpha != alpha) {
                c.turnAlpha = alpha;
                c.setAlpha(alpha);
            }
        }

        private boolean waiting;

        /** Several thumbnails arriving together become a single update, on the next frame. */
        void repaintSoon() {
            if (!waiting) {
                waiting = true;
                postOnAnimation(() -> {
                    waiting = false;
                    repaint(false);
                });
            }
        }

        void repaint() {
            repaint(true);
        }

        void repaint(boolean animate) {
            for (Cell c : live.values()) {
                c.bind(c.pic, animate);
            }
        }
    }
}
