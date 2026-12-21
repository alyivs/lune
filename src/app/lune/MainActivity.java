package app.lune;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Single screen: address bar, tabs, menu and the area where the current tab's WebView lives. */
public final class MainActivity extends Activity implements ImagePicker.Host {
    private static final String HOME = Home.URL;
    private static final String[] ENGINE_NAMES = {"Google", "DuckDuckGo", "Brave"};
    private static final String[] ENGINE_URLS = {"https://www.google.com/search?q=", "https://duckduckgo.com/?q=", "https://search.brave.com/search?q="};
    private static final int FILE = 8;
    /** Reused animation curves: a new one used to be created every time a sheet opened or a tab switched. */
    private static final android.view.animation.Interpolator DECEL2 = new android.view.animation.DecelerateInterpolator(2f);
    private static final android.view.animation.Interpolator DECEL18 = new android.view.animation.DecelerateInterpolator(1.8f);
    private static final android.view.animation.Interpolator DECEL16 = new android.view.animation.DecelerateInterpolator(1.6f);
    private static final android.view.animation.Interpolator DECEL1 = new android.view.animation.DecelerateInterpolator();
    private static final android.view.animation.Interpolator OVER3 = new android.view.animation.OvershootInterpolator(3f);
    private static final android.view.animation.Interpolator OVER11 = new android.view.animation.OvershootInterpolator(1.1f);

    private final List<Tab> tabs = new ArrayList<>();
    private final List<Tab> anonTabs = new ArrayList<>();
    private Tab cur;
    private Tab lastNormal;
    private Tab lastAnon;
    private android.content.res.ColorStateList addressHint;
    private EditText address;
    private TextView count;
    private Bands progress;
    private LinearLayout topWrap;
    private TabStrip strip;
    private TabList tabList;
    private FrameLayout tabPop;
    private final Runnable hideTabPop = () -> hideTabPop(true);
    private android.widget.ImageView me;
    private ScrollView panel;
    private LinearLayout rows;
    private boolean quiet;
    private int gen;
    private boolean barHidden;
    private int scrollAcc;
    private long toggledAt;
    private boolean addrBottomOn;
    private int hideModeCache = -1;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable pendingWeb;
    private final Runnable hideProgress = () -> progress.setVisibility(View.GONE);
    FrameLayout page;
    private LinearLayout topBar;
    private BrowserIcon anonIcon;
    private FrameLayout imagesBtn;
    private FrameLayout starBtn;
    private FrameLayout lockBtn;
    private FrameLayout undoBtn;
    private LinearLayout navBar;
    private View menuDot;
    private TextView navBack;
    private TextView navFwd;
    private boolean secured;
    private boolean asking;
    private boolean unlocked;
    private long leftAt;
    private static final int LOCKREQ = 4711;
    private static final int FOLDERREQ = 4712;
    private static final int DANFOLDERREQ = 4713;
    private static final int PINFOLDERREQ = 4714;
    /** The 5 default favorites that come with the first launch (Pinterest, Instagram, Twitter, YouTube and YouTube Music). */
    private static final String[] SEED_FAVS = {"pinterest.com|Pinterest", "instagram.com|Instagram", "x.com|Twitter",
            "youtube.com|YouTube", "music.youtube.com|YouTube Music"};
    private Runnable pinPaint;
    private Runnable welcomeFolderPaint;
    private FrameLayout dlBarBtn;
    private View dlBarDot;
    private android.widget.HorizontalScrollView quickBar;
    private LinearLayout quickRow;
    private String quickSig;
    private int quickLookDone = -1;
    private String quickFavDone;
    private View[] topBtnViews;
    private String siteIconKey = "";
    private String lockSig = "";
    /** Last state the lock was drawn for: lets updateLock skip the synchronized SiteRules.custom() when nothing changed. */
    private String lockUrlShown;
    private boolean lockIncShown;
    private int lockRulesVerShown = Integer.MIN_VALUE;
    /** Last state the star was drawn for: lets updateStar skip Store.isFav() (sync + normalize + hash) when url/favorites didn't change. */
    private String starUrlShown;
    private int starFavVerShown = Integer.MIN_VALUE;
    private String barSig = "";
    private String boardSig = "";
    private String autoSig = "";
    private int pinCountShown = -1;
    private long swipeT;
    private TextView book;
    private FrameLayout dl;
    private FrameLayout refreshBtn;
    private int badChecks;
    /** true/false: auto-closes empty tabs (when you leave them and when they're forgotten). */
    private static final boolean AUTO_CLOSE_EMPTY = true;
    private long lastTick;
    private int flushTick;
    private final java.util.ArrayDeque<String> closed = new java.util.ArrayDeque<>();
    private TextView dlBadge;
    private FrameLayout autoBtn;
    private FrameLayout searchBtn;
    private FrameLayout pinHomeBtn;
    private FrameLayout boardBtn;
    private TextView boardGlyph;
    private View pinSearchView;
    private TextView autoGlyph;
    private android.animation.ObjectAnimator autoPulse;
    private LinearLayout root;
    private View custom;
    private WebChromeClient.CustomViewCallback customCb;
    private ValueCallback<Uri[]> chooser;

    @Override
    protected void onCreate(Bundle b) {
        // One-time only: clears the old favorites (request: start from scratch, favoriting with the star or from the menu).
        if (!Store.flag(this, "favs_reset1", false)) {
            Store.favsClear(this);
            Store.setFlag(this, "favs_reset1", true);
        }
        if (!Store.flag(this, "layout_reset1", false)) {
            Store.setFlag(this, "addrbottom", false);
            Store.setFlag(this, "navbar", true);
            Store.setFlag(this, "layout_reset1", true);
        }
        // One-time only: whoever updates starts seeing the thin bar (the default) as the default.
        if (!Store.flag(this, "tabmode_thin1", false)) {
            Store.tabPhoto(this, false);
            Store.setFlag(this, "tabmode_thin1", true);
        }
        // One-time only: removes the old favorites and leaves just the five defaults in place of the old twenty.
        if (!Store.flag(this, "favs_seed5_v1", false)) {
            Store.favsClear(this);
            seedFavs();
            Store.setFlag(this, "favs_seed5_v1", true);
        }
        // One-time only: the top bar starts enabled; favorites only show up when someone stars a site.
        if (!Store.flag(this, "quickbar_on2", false)) {
            Store.setFlag(this, "quickbar", true);
            Store.setFlag(this, "quickbar_on2", true);
        }
        Ui.apply(Store.theme(this));
        setTheme(Ui.light() ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(b);
        applyOrientation();
        PageTranslator.lang = Store.trLang(this);
        registerCel();
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BAR);
        lightBars();
        installCrashLog();
        try {
            start();
        } catch (Throwable e) {
            // Failed to open: shows the reason instead of closing, and clears the saved tabs, which may be the cause.
            try {
                Store.tabs(this, "", 0);
            } catch (Throwable ignored) {
            }
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            TextView t = new TextView(this);
            t.setText("oof, the app tripped while opening ✧\nhold the text to copy and send it to me:\n\n" + sw);
            t.setTextSize(11);
            t.setTypeface(android.graphics.Typeface.MONOSPACE);
            t.setTextColor(Ui.TEXT);
            t.setTextIsSelectable(true);
            t.setPadding(40, 80, 40, 40);
            ScrollView sv = new ScrollView(this);
            sv.setBackgroundColor(Ui.BG);
            sv.addView(t);
            setContentView(sv);
        }
    }

    private void start() {
        // One-time only: "clear on exit" starts off. Older versions turned it on together with maximum protection.
        if (!Store.flag(this, "wipe_off1", false)) {
            Shield.set(this, Shield.WIPE, false);
            Shield.set(this, Shield.HIST, false);
            Store.setFlag(this, "wipe_off1", true);
        }
        // Shield: whatever is meant to vanish on exit vanishes before any tab opens.
        if (Shield.on(this, Shield.WIPE)) {
            Logins.wipe(this);
        }
        if (Shield.on(this, Shield.HIST)) {
            Store.historyClear(this);
        }
        // how it looks today becomes the saved "default" (first time only)
        MyDefault.keepOnce(this);
        // One-time only (request): downloads go back to landing in the home folder.
        if (!Store.flag(this, "home_folder1", false) && DownloadFolder.useHome(this)) {
            Store.setFlag(this, "home_folder1", true);
        }
        buildUi();
        keepOn();
        // The screen is already built: now the WebView finishes on the UI thread what was left of startup, close to opening the first tab.
        App.finishStartUp(this);
        // blank tabs don't come back (only the one that was on screen, if it was one)
        int i = Store.current(this), n = 0, at = 0;
        boolean restore = Store.flag(this, "restore", true);
        for (String u : Store.tabs(this).split("\n")) {
            if (!u.isEmpty() && restore) {
                if (n == i) {
                    at = tabs.size();
                }
                if (u.startsWith("http") || n == i) {
                    tabs.add(new Tab(this, u));
                }
                n++;
            }
        }
        i = at;
        // With no saved tab, don't select an empty one (it was a whole round of updateBook/count before opening the home page).
        if (!tabs.isEmpty()) {
            select(tabs.get(Math.max(0, Math.min(i, tabs.size() - 1))));
        }
        handle(getIntent());
        showLastCrash();
        // With the app idle, gets Reader ready to open without delay.
        android.os.Looper.myQueue().addIdleHandler(() -> {
            // The animation duration tweak (reflection on ValueAnimator) waits until after the first frame.
            applyMotion();
            PageTranslator.init(getFilesDir());
            try {
                java.util.Set<String> hosts = new java.util.HashSet<>();
                for (String[] f : Store.favs(this)) {
                    String h = Tab.noWww(Tab.host(f[0]));
                    if (!h.isEmpty()) {
                        hosts.add(h);
                    }
                }
                Favicons.prefetch(this, hosts);
            } catch (RuntimeException ignored) {
            }
            return false;
        });
        if (tabs.isEmpty()) {
            newTab(HOME, true);
        }
        if (!Store.flag(this, "welcomed2", false)) {
            // new install: the news is already marked as seen
            Store.setFlag(this, "news_clip1", true);
            ui.postDelayed(this::showWelcome, 400);
        } else if (!Store.flag(this, "news_clip1", false)) {
            ui.postDelayed(this::showNews, 900);
        }
    }

    /** After updating: announces the news once and takes you straight to it. */
    private void showNews() {
        Store.setFlag(this, "news_clip1", true);
        if (isFinishing() || custom != null) {
            return;
        }
        sassyConfirm("✦", "what's new: copied link", "now you choose what to do with a copied link: open it right away, just notify, or stay quiet, and whether the pill shows up on top or at the bottom.",
                "see now", "later", this::showClipSettings);
    }

    private TextView gradientText(String text, int size, int c1, int c2) {
        TextView t = Ui.label(this, text, size, c1);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.sansLight());
        t.setLetterSpacing(0.32f);
        t.getPaint().setShader(new android.graphics.LinearGradient(0, 0, t.getPaint().measureText(text) * 1.5f, 0, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        return t;
    }

    /** Real site favicon (bundled asset) on a soft light circle, for previews. */
    private View favIconView(int resId, int sizeDp) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(Ui.round(0xFFF5F2EA, Ui.dp(this, sizeDp / 2)));
        Ui.clip(tile, Ui.dp(this, sizeDp / 2));
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int pad = Math.max(Ui.dp(this, 2), Ui.dp(this, sizeDp) / 10);
        iv.setPadding(pad, pad, pad, pad);
        tile.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        return tile;
    }

    private LinearLayout stepHead(String glyph, String title, String sub) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        h.addView(Ui.badge(this, glyph, 46, 20, Ui.BAR, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView t = Ui.label(this, title, 24, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.serif());
        TextView s = Ui.label(this, sub, 12, Ui.DIM);
        s.setGravity(Gravity.START);
        s.setTypeface(Ui.serifItalic());
        w.addView(t);
        w.addView(s);
        h.addView(w);
        return h;
    }

    /** In settings, via the star: favorites as small chips, two per row, just to remove. */
    private void showFamous() {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        android.graphics.drawable.GradientDrawable glass = Ui.round(Ui.BG, Ui.dp(this, 24));
        glass.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.a(Ui.HONEY, 0x55));
        card.setBackground(glass);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = Ui.label(this, "", 13, Ui.HONEY);
        count.setGravity(Gravity.START);
        count.setPadding(Ui.dp(this, 6), 0, 0, 0);
        head.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout bin = new FrameLayout(this);
        bin.addView(new Icons(this, Icons.TRASH, Ui.DIM), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        bin.setContentDescription("remove all");
        Ui.press(bin);
        head.addView(bin, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 30)));
        card.addView(head);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(list);
        card.addView(sv);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            java.util.List<String[]> all = Store.favs(this);
            count.setText(all.isEmpty() ? "★ none yet" : "★ " + all.size());
            bin.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
            // lots of favorites: the list stops growing and starts scrolling
            sv.getLayoutParams().height = all.size() > 16 ? Ui.dp(this, 320) : -2;
            LinearLayout line = null;
            for (int i = 0; i < all.size(); i++) {
                String[] f = all.get(i);
                if (i % 2 == 0) {
                    line = new LinearLayout(this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 34));
                    lp.topMargin = Ui.dp(this, 6);
                    list.addView(line, lp);
                }
                LinearLayout chip = new LinearLayout(this);
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setPadding(Ui.dp(this, 8), 0, 0, 0);
                chip.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x10), Ui.dp(this, 17)));
                chip.addView(bareIcon(favHost(f[0]), Ui.dp(this, 18)), new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
                TextView name = Ui.label(this, favName(f, 24), 12, Ui.TEXT);
                name.setGravity(Gravity.START);
                name.setSingleLine();
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setPadding(Ui.dp(this, 8), 0, 0, 0);
                chip.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView x = Ui.label(this, "✕", 11, Ui.DIM);
                x.setGravity(Gravity.CENTER);
                x.setContentDescription("remove");
                x.setOnClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    Store.favRemove(this, f[0]);
                    quickSig = null;
                    updateStar();
                    fill[0].run();
                });
                chip.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 30), -1));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -1, 1f);
                cp.leftMargin = i % 2 == 0 ? 0 : Ui.dp(this, 6);
                line.addView(chip, cp);
            }
            if (all.size() % 2 == 1) {
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, 1, 1f);
                gap.leftMargin = Ui.dp(this, 6);
                line.addView(new View(this), gap);
            }
        };
        bin.setOnClickListener(v -> quickWheel(Icons.TRASH, "remove all favorites", () -> {
            Store.favsClear(this);
            quickSig = null;
            updateStar();
            fill[0].run();
        }));
        fill[0].run();
        d.setContentView(card);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32), -2);
        d.show();
    }

    /** The first time: welcome, theme, download notices, tweaks and favorites. Everything can be changed later in settings. */
    /** Chip choice card in horizontal chips used in the welcome (top bar, tab style, etc.). */
    private void welcomeChoice(LinearLayout parent, String title, String sub, String[] names, int selected, java.util.function.IntConsumer pick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 22)));
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        TextView t = Ui.label(this, title, 15, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        card.addView(t);
        TextView st = Ui.label(this, sub, 12, Ui.DIM);
        st.setGravity(Gravity.START);
        st.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 4));
        card.addView(st);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] chips = new TextView[names.length];
        int[] cur = {selected};
        Runnable paint = () -> {
            for (int i = 0; i < chips.length; i++) {
                boolean on = i == cur[0];
                chips[i].setBackground(Ui.round(on ? Ui.HONEY : Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 16)));
                chips[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
        };
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = Ui.label(this, names[i], 13, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            c.setOnClickListener(v -> {
                if (cur[0] == idx) {
                    return;
                }
                cur[0] = idx;
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
                pick.accept(idx);
            });
            Ui.press(c);
            chips[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 36));
            lp.rightMargin = Ui.dp(this, 6);
            row.addView(c, lp);
        }
        paint.run();
        hs.addView(row);
        card.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = Ui.dp(this, 10);
        parent.addView(card, clp);
    }

    /** Builds the layout screen: a big phone where you tap the pieces and drag up or down. */
    private void showWelcome() {
        sectionColor = Ui.HONEY;
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.setCancelable(false);
        int pad = Ui.dp(this, 20);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(Ui.BG);
        FrameLayout stage = new FrameLayout(this);
        shell.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        // Sticky preview slots: the page previews stay visible while the choices below them scroll.
        LinearLayout homeHolder = new LinearLayout(this);
        homeHolder.setOrientation(LinearLayout.VERTICAL);
        homeHolder.setPadding(pad, Ui.dp(this, 6), pad, Ui.dp(this, 2));
        homeHolder.setVisibility(View.GONE);
        shell.addView(homeHolder, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout chromeHolder = new LinearLayout(this);
        chromeHolder.setOrientation(LinearLayout.VERTICAL);
        chromeHolder.setPadding(pad, Ui.dp(this, 6), pad, Ui.dp(this, 2));
        chromeHolder.setVisibility(View.GONE);
        shell.addView(chromeHolder, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.START);
        dots.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 8));
        shell.addView(dots, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 20));
        TextView back = Ui.label(this, "Back", 14, Ui.DIM);
        back.setGravity(Gravity.CENTER);
        TextView next = Ui.label(this, "Next", 16, Ui.BAR);
        next.setGravity(Gravity.CENTER);
        next.setBackground(Ui.round(Ui.HONEY, Ui.dp(this, 26)));
        TextView def = Ui.label(this, "Skip setup", 14, Ui.DIM);
        def.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable dg = Ui.round(Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 26));
        dg.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x22));
        def.setBackground(dg);
        nav.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 90), Ui.dp(this, 52)));
        nav.addView(def, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 52)));
        nav.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 170), Ui.dp(this, 52)));
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        Ui.press(next);
        Ui.press(back);
        Ui.press(def);

        int[] chosen = {Ui.theme};
        java.util.function.Function<View, View> scroll = content -> {
            ScrollView sv = new ScrollView(this);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            sv.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 10));
            sv.setClipToPadding(false);
            // Dark translucent card over the photo: the background stays visible and the text stays readable.
            content.setBackground(Ui.round(Ui.a(Ui.BG, 0xD2), Ui.dp(this, 24)));
            content.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            sv.addView(content);
            return sv;
        };
        View[] pages = new View[6];
        final boolean simpleBefore = Store.simple(this);
        final boolean[] uiDirty = {false};

        // 0 · welcome — centered full moon, name and one plain line; the choices come next.
        FrameLayout hello = new FrameLayout(this);
        hello.setBackgroundColor(0x00000000);

        LinearLayout hw = new LinearLayout(this);
        hw.setOrientation(LinearLayout.VERTICAL);
        hw.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout orb = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable og = new android.graphics.drawable.GradientDrawable();
        og.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        og.setStroke(Ui.dp(this, 1), Ui.HONEY);
        orb.setBackground(og);
        android.graphics.drawable.GradientDrawable mg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.BLUSH, Ui.HONEY});
        mg.setCornerRadius(Ui.dp(this, 52));
        View moonDisc = new View(this);
        moonDisc.setBackground(mg);
        orb.addView(moonDisc, new FrameLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 92), Gravity.CENTER));
        FrameLayout.LayoutParams smlp = new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.TOP | Gravity.END);
        smlp.topMargin = Ui.dp(this, 12);
        smlp.rightMargin = Ui.dp(this, 6);
        orb.addView(new Icons(this, Icons.SPARK, Ui.BLUSH), smlp);
        hw.addView(orb, new LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150)));

        TextView nm = Ui.label(this, "lune browser", 40, Ui.TEXT);
        nm.setGravity(Gravity.CENTER);
        nm.setTypeface(Ui.sansLight());
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = Ui.dp(this, 24);
        hw.addView(nm, nlp);

        TextView tag = Ui.label(this, "Search, read and download.\nWithout the noise.", 16, Ui.DIM);
        tag.setGravity(Gravity.CENTER);
        tag.setTypeface(Ui.serifItalic());
        tag.setLineSpacing(0, 1.35f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Ui.dp(this, 10);
        hw.addView(tag, tlp);

        FrameLayout.LayoutParams hwlp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        hwlp.leftMargin = Ui.dp(this, 24);
        hwlp.rightMargin = Ui.dp(this, 24);
        hello.addView(hw, hwlp);
        pages[0] = hello;

        // 1 · theme
        LinearLayout th = new LinearLayout(this);
        th.setOrientation(LinearLayout.VERTICAL);
        th.addView(stepHead("❀", "Choose a theme", "Tap a theme to preview it"));
        ThemePreview stagePrev = new ThemePreview(this, Ui.theme, false);
        th.addView(stagePrev, new LinearLayout.LayoutParams(-1, Ui.dp(this, 170)));
        View[][] cells = new View[1][Ui.THEME_NAMES.length];
        Runnable paintTheme = () -> {
            for (int i = 0; i < cells[0].length; i++) {
                boolean on = i == chosen[0];
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x33) : Ui.a(Ui.PANEL, 0x22), Ui.dp(this, 14));
                g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x22));
                if (cells[0][i] != null) {
                    cells[0][i].setBackground(g);
                }
            }
        };
        for (int r = 0; r < (Ui.THEME_NAMES.length + 2) / 3; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, Ui.dp(this, 10), 0, 0);
            for (int k = 0; k < 3; k++) {
                final int idx = r * 3 + k;
                if (idx >= Ui.THEME_NAMES.length) {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    continue;
                }
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 6));
                cell.addView(new ThemePreview(this, idx, true), new LinearLayout.LayoutParams(-1, Ui.dp(this, 58)));
                TextView t = Ui.label(this, Ui.THEME_NAMES[idx], 12, Ui.TEXT);
                t.setTypeface(Ui.serifItalic());
                t.setPadding(0, Ui.dp(this, 4), 0, 0);
                cell.addView(t);
                cell.setOnClickListener(v -> {
                    chosen[0] = idx;
                    stagePrev.set(idx);
                    paintTheme.run();
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                });
                Ui.press(cell);
                cells[0][idx] = cell;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.leftMargin = k == 0 ? 0 : Ui.dp(this, 8);
                row.addView(cell, lp);
            }
            th.addView(row);
        }
        paintTheme.run();
        pages[1] = scroll.apply(th);

        // 2 · downloads
        LinearLayout dl = new LinearLayout(this);
        dl.setOrientation(LinearLayout.VERTICAL);
        dl.addView(stepHead("⇣", "Download notices", "Preview a download notice"));
        // The stage: the real notice loops here, and changes as soon as you pick another one.
        FrameLayout noticeStage = new FrameLayout(this);
        noticeStage.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0, 200));
        Ui.clip(noticeStage, Ui.dp(this, 20));
        dl.addView(noticeStage, new LinearLayout.LayoutParams(-1, Ui.dp(this, 150)));
        TextView stageNote = Ui.label(this, "Example: a download in progress", 11, Ui.BLUSH);
        stageNote.setGravity(Gravity.START);
        stageNote.setTypeface(Ui.serifItalic());
        stageNote.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 10));
        dl.addView(stageNote);
        TextView lookLbl = Ui.label(this, "Download notice style", 13, Ui.DIM);
        lookLbl.setGravity(Gravity.START);
        lookLbl.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 8));
        dl.addView(lookLbl);
        android.widget.HorizontalScrollView lookScroll = new android.widget.HorizontalScrollView(this);
        lookScroll.setHorizontalScrollBarEnabled(false);
        lookScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout lookRow = new LinearLayout(this);
        lookRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] lookChips = new TextView[DownloadNotice.LOOKS.length];
        Runnable paintLook = () -> {
            int at = DownloadNotice.look(this);
            for (int i = 0; i < lookChips.length; i++) {
                boolean on = i == at;
                lookChips[i].setBackground(Ui.round(on ? Ui.HONEY : Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 16)));
                lookChips[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
        };
        for (int i = 0; i < DownloadNotice.LOOKS.length; i++) {
            final int idx = i;
            TextView c = Ui.label(this, DownloadNotice.LOOKS[i], 13, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            c.setOnClickListener(v -> {
                Store.setNum(this, "dl_tag8", idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paintLook.run();
                noticeStage.post(() -> DownloadNotice.preview(this, noticeStage));
            });
            Ui.press(c);
            lookChips[i] = c;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 36));
            clp.rightMargin = Ui.dp(this, 6);
            lookRow.addView(c, clp);
        }
        paintLook.run();
        lookScroll.addView(lookRow);
        dl.addView(lookScroll, new LinearLayout.LayoutParams(-1, -2));
        TextView how = Ui.label(this, "How long the notice stays on screen", 13, Ui.DIM);
        how.setGravity(Gravity.START);
        how.setPadding(Ui.dp(this, 4), Ui.dp(this, 18), 0, Ui.dp(this, 8));
        dl.addView(how);
        String[] stays = {"3 sec", "5 sec", "10 sec", "Until done", "Always"};
        TextView[] stayChips = new TextView[5];
        Runnable paintStay = () -> {
            for (int i = 0; i < 5; i++) {
                boolean on = i == Store.noticeStay(this);
                stayChips[i].setBackground(Ui.round(on ? Ui.HONEY : Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 18)));
                stayChips[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
        };
        LinearLayout stayRow = new LinearLayout(this);
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            TextView c = Ui.label(this, stays[i], 12, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setOnClickListener(v -> {
                Store.noticeStay(this, idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paintStay.run();
                DownloadNotice.preview(this, noticeStage);
            });
            Ui.press(c);
            stayChips[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 6);
            stayRow.addView(c, lp);
        }
        paintStay.run();
        dl.addView(stayRow);
        TextView lst = Ui.label(this, "Downloads list format", 13, Ui.DIM);
        lst.setGravity(Gravity.START);
        lst.setPadding(Ui.dp(this, 4), Ui.dp(this, 18), 0, Ui.dp(this, 8));
        dl.addView(lst);
        TextView[] modes = new TextView[2];
        Runnable paintMode = () -> {
            boolean compact = Store.flag(this, "dl_compact", false);
            for (int i = 0; i < 2; i++) {
                boolean on = (i == 1) == compact;
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x33) : Ui.a(Ui.PANEL, 0x22), Ui.dp(this, 18));
                g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x22));
                modes[i].setBackground(g);
            }
        };
        LinearLayout modeRow = new LinearLayout(this);
        String[][] mm = {{"▤ Full", "Photo thumbnails, grouped by day"}, {"▦ Compact", "One line per download"}};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView c = Ui.label(this, mm[i][0] + "\n" + mm[i][1], 13, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
            c.setOnClickListener(v -> {
                Store.setFlag(this, "dl_compact", idx == 1);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paintMode.run();
            });
            Ui.press(c);
            modes[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 8);
            modeRow.addView(c, lp);
        }
        paintMode.run();
        dl.addView(modeRow);
        pages[2] = scroll.apply(dl);

        // 3 · tweaks
        LinearLayout jt = new LinearLayout(this);
        jt.setOrientation(LinearLayout.VERTICAL);
        jt.addView(stepHead("✦", "Other settings", "Privacy, ads, display and messages"));
        LinearLayout g = group(jt);
        String[] kinds = {"site", "watch", "photo", "profile", "news", "tab", "fav", "menu", "download"};
        g.addView(toggleRow("✦", "Show short messages", "Brief notes that appear in the app", Store.minis(this), on -> {
            Store.minis(this, on);
            for (String k : kinds) {
                Store.talk(this, k, on);
            }
        }));
        g.addView(toggleRow("i:link", "Remove trackers from links", "When you copy or share a link", Store.flag(this, "clean", true), on -> Store.setFlag(this, "clean", on)));
        g.addView(toggleRow("☂", "Block ads", "On every website", Store.ads(this), on -> Store.ads(this, on)));
        g.addView(toggleRow("☾", "Darken every page", "For websites without a dark mode", Store.dark(this), on -> Store.dark(this, on)));
        g.addView(toggleRow("◈", "maximum protection", "Turn on every protection except the ones that can break websites or need a password", Shield.count(this) >= 8, on -> Shield.all(this, on, false)));
        pages[3] = scroll.apply(jt);

        // 4 · home screen: simple mode, favorites on top/ready and the downloads folder
        LinearLayout ini = new LinearLayout(this);
        ini.setOrientation(LinearLayout.VERTICAL);
        ini.addView(stepHead("✦", "New tab page", "What appears when you open a new tab"));
        final boolean[] seeded = {Store.favs(this).size() > 0};
        // Live preview of the new tab page: the toggles below repaint it (full vs search-only, favorites strip).
        FrameLayout homePrev = new FrameLayout(this);
        homePrev.setBackground(Ui.round(Ui.BAR, Ui.dp(this, 20)));
        Ui.clip(homePrev, Ui.dp(this, 20));
        LinearLayout hm = new LinearLayout(this);
        hm.setOrientation(LinearLayout.VERTICAL);
        hm.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout hmFavs = new LinearLayout(this);
        int[] favRes = {R.drawable.fav_pinterest, R.drawable.fav_instagram, R.drawable.fav_x, R.drawable.fav_youtube, R.drawable.fav_ytmusic};
        for (int i = 0; i < favRes.length; i++) {
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
            flp.rightMargin = Ui.dp(this, 8);
            hmFavs.addView(favIconView(favRes[i], 26), flp);
        }
        LinearLayout.LayoutParams fvlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 26));
        fvlp.bottomMargin = Ui.dp(this, 10);
        hm.addView(hmFavs, fvlp);
        LinearLayout hmFull = new LinearLayout(this);
        hmFull.setOrientation(LinearLayout.VERTICAL);
        FrameLayout hmOrb = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable hog = new android.graphics.drawable.GradientDrawable();
        hog.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        hog.setStroke(Ui.dp(this, 1), Ui.HONEY);
        hmOrb.setBackground(hog);
        hmOrb.addView(new Icons(this, Icons.MOON, Ui.HONEY), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        hmFull.addView(hmOrb, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView hmName = Ui.label(this, "lune", 20, Ui.TEXT);
        hmName.setGravity(Gravity.START);
        hmName.setTypeface(Ui.sansLight());
        LinearLayout.LayoutParams hnlp = new LinearLayout.LayoutParams(-2, -2);
        hnlp.topMargin = Ui.dp(this, 8);
        hmFull.addView(hmName, hnlp);
        hm.addView(hmFull);
        hm.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout hmSearch = new LinearLayout(this);
        hmSearch.setGravity(Gravity.CENTER_VERTICAL);
        hmSearch.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), Ui.dp(this, 18)));
        hmSearch.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        hmSearch.addView(new Icons(this, Icons.FIND, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        TextView hmSearchTxt = Ui.label(this, "Search Google", 12, Ui.DIM);
        hmSearchTxt.setGravity(Gravity.START);
        LinearLayout.LayoutParams hstlp = new LinearLayout.LayoutParams(-2, -2);
        hstlp.leftMargin = Ui.dp(this, 8);
        hmSearch.addView(hmSearchTxt, hstlp);
        hm.addView(hmSearch, new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
        homePrev.addView(hm, new FrameLayout.LayoutParams(-1, -1));
        homeHolder.addView(homePrev, new LinearLayout.LayoutParams(-1, Ui.dp(this, 180)));
        TextView homePrevCap = Ui.label(this, "", 11, Ui.DIM);
        homePrevCap.setGravity(Gravity.START);
        homePrevCap.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 10));
        homeHolder.addView(homePrevCap);
        Runnable paintHomePrev = () -> {
            boolean simple = Store.simple(this);
            hmFull.setVisibility(simple ? View.GONE : View.VISIBLE);
            hmFavs.setVisibility(Store.flag(this, "quickbar", true) && seeded[0] ? View.VISIBLE : View.GONE);
            homePrevCap.setText(simple ? "Preview: simple home page — search only" : "Preview: full home page");
        };
        paintHomePrev.run();
        LinearLayout ig = group(ini);
        ig.addView(toggleRow("◻", "Simple home page", "Show only the search box, without a background photo", Store.simple(this), on -> {
            Store.simple(this, on);
            paintHomePrev.run();
        }));
        ig.addView(toggleRow("★", "Show favorites at the top", "Favorites strip below the address bar", Store.flag(this, "quickbar", true), on -> {
            Store.setFlag(this, "quickbar", on);
            paintHomePrev.run();
        }));
        TextView seedNote = Ui.label(this, "", 11, Ui.DIM);
        seedNote.setPadding(Ui.dp(this, 54), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        seedNote.setVisibility(seeded[0] ? View.GONE : View.VISIBLE);
        seedNote.setText("No favorites yet. Tap a site's star to save that site.");
        ig.addView(toggleRow("✧", "Add default favorites", "Pinterest, Instagram, Twitter, YouTube and YouTube Music. Turning this off removes all favorites.", seeded[0], on -> {
            if (on) {
                seedFavs();
                Toast.makeText(getApplicationContext(), "Default favorites added", Toast.LENGTH_SHORT).show();
            } else {
                Store.favsClear(this);
                Toast.makeText(getApplicationContext(), "All favorites removed", Toast.LENGTH_SHORT).show();
            }
            seeded[0] = on;
            paintHomePrev.run();
            seedNote.setVisibility(on ? View.GONE : View.VISIBLE);
            quickSig = null;
        }));
        ig.addView(seedNote);

        // Downloads folder: same Android picker used in settings (SAF).
        LinearLayout folderCard = new LinearLayout(this);
        folderCard.setOrientation(LinearLayout.VERTICAL);
        folderCard.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 22)));
        folderCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 6));
        LinearLayout frow = new LinearLayout(this);
        frow.setGravity(Gravity.CENTER_VERTICAL);
        frow.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        frow.addView(Ui.badge(this, "⇣", 36, 16, Ui.ACCENT, Ui.a(Ui.ACCENT, 0x26)), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        LinearLayout fw = new LinearLayout(this);
        fw.setOrientation(LinearLayout.VERTICAL);
        fw.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView ft = Ui.label(this, "Download folder", 17, Ui.TEXT);
        ft.setGravity(Gravity.START);
        TextView fs = Ui.label(this, "", 12, Ui.DIM);
        fs.setGravity(Gravity.START);
        fw.addView(ft);
        fw.addView(fs);
        frow.addView(fw, new LinearLayout.LayoutParams(0, -2, 1f));
        frow.addView(Ui.label(this, "›", 22, Ui.ACCENT));
        folderCard.addView(frow, new LinearLayout.LayoutParams(-1, -2));
        TextView freset = Ui.label(this, "Use the default Download folder", 12, Ui.ACCENT);
        freset.setGravity(Gravity.START);
        freset.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 10));
        freset.setOnClickListener(v -> {
            Store.setDownloadTree(this, "");
            if (welcomeFolderPaint != null) {
                welcomeFolderPaint.run();
            }
            Toast.makeText(getApplicationContext(), "Now using the default Download folder", Toast.LENGTH_SHORT).show();
        });
        folderCard.addView(freset);
        Runnable paintFolder = () -> {
            boolean custom = !Store.downloadTree(this).isEmpty();
            fs.setText(custom ? DownloadFolder.label(this) : "Download (default)");
            freset.setVisibility(custom ? View.VISIBLE : View.GONE);
        };
        welcomeFolderPaint = paintFolder;
        paintFolder.run();
        frow.setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), FOLDERREQ);
            } catch (RuntimeException e) {
                Toast.makeText(getApplicationContext(), "Could not open the folder picker. Try again, or use the default Download folder.", Toast.LENGTH_SHORT).show();
            }
        });
        Ui.press(frow);
        LinearLayout.LayoutParams fcp = new LinearLayout.LayoutParams(-1, -2);
        fcp.topMargin = Ui.dp(this, 12);
        ini.addView(folderCard, fcp);
        pages[4] = scroll.apply(ini);

        // 5 · bar and layout — pick the top bar style, the button and tab layout
        LinearLayout barPage = new LinearLayout(this);
        barPage.setOrientation(LinearLayout.VERTICAL);
        barPage.addView(stepHead("✦", "Top bar, tabs and buttons", "Choose the style and position of the top bar, tabs and buttons"));
        // Live preview of the browser chrome: every toggle/chip below repaints this mock.
        LinearLayout chromePrev = new LinearLayout(this);
        chromePrev.setOrientation(LinearLayout.VERTICAL);
        chromePrev.setBackground(Ui.round(Ui.a(Ui.BAR, 0xE6), Ui.dp(this, 20)));
        chromePrev.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        Ui.clip(chromePrev, Ui.dp(this, 20));
        TextView chromeCap = Ui.label(this, "", 11, Ui.DIM);
        chromeCap.setGravity(Gravity.START);
        chromeCap.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 10));
        int[] favRes2 = {R.drawable.fav_pinterest, R.drawable.fav_instagram, R.drawable.fav_x, R.drawable.fav_youtube, R.drawable.fav_ytmusic};
        int[] tabRes = {R.drawable.fav_pinterest, R.drawable.fav_youtube, R.drawable.fav_github};
        Runnable paintChromePrev = () -> {
            chromePrev.removeAllViews();
            FrameLayout mockTop = new FrameLayout(this);
            LinearLayout mtRow = new LinearLayout(this);
            mtRow.setGravity(Gravity.CENTER_VERTICAL);
            mtRow.addView(Ui.avatar(this, 36), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
            mtRow.addView(new Icons(this, Icons.LOCK, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17)));
            TextView mtTxt = Ui.label(this, "Search or type an address", 11, Ui.TEXT);
            mtTxt.setGravity(Gravity.START);
            LinearLayout.LayoutParams mtlp = new LinearLayout.LayoutParams(0, -2, 1f);
            mtlp.leftMargin = Ui.dp(this, 8);
            mtRow.addView(mtTxt, mtlp);
            mtRow.addView(new Icons(this, Icons.STAR, Ui.TEXT), new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
            mtRow.addView(new Icons(this, Icons.TABS, Ui.TEXT), new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
            mockTop.addView(mtRow, new FrameLayout.LayoutParams(-1, -1));
            chromePrev.addView(mockTop, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
            paintBar(mockTop);
            boolean tabnames = Store.flag(this, "tabnames", false);
            boolean tabphoto = Store.tabPhoto(this);
            if (Store.flag(this, "tabstrip", true)) {
                LinearLayout tabsRow = new LinearLayout(this);
                tabsRow.setGravity(Gravity.CENTER_VERTICAL);
                String[] tabNames = {"Pinterest", "YouTube", "GitHub"};
                for (int i = 0; i < tabNames.length; i++) {
                    LinearLayout chip = new LinearLayout(this);
                    chip.setGravity(Gravity.CENTER_VERTICAL);
                    chip.setBackground(Ui.round(i == 0 ? Ui.a(Ui.PANEL, 0xCC) : Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 10)));
                    chip.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
                    chip.addView(favIconView(tabRes[i], tabphoto ? 26 : 20),
                            new LinearLayout.LayoutParams(Ui.dp(this, tabphoto ? 26 : 20), Ui.dp(this, tabphoto ? 26 : 20)));
                    if (tabnames) {
                        TextView tn = Ui.label(this, tabNames[i], 10, Ui.TEXT);
                        tn.setGravity(Gravity.START);
                        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(-2, -2);
                        tlp2.leftMargin = Ui.dp(this, 5);
                        chip.addView(tn, tlp2);
                    }
                    LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0, Ui.dp(this, tabphoto ? 34 : 28), 1f);
                    if (i > 0) clp2.leftMargin = Ui.dp(this, 6);
                    tabsRow.addView(chip, clp2);
                }
                LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(-1, -2);
                trlp.topMargin = Ui.dp(this, 8);
                chromePrev.addView(tabsRow, trlp);
            }
            Runnable addFavsRow = () -> {
                LinearLayout favsRow = new LinearLayout(this);
                for (int i = 0; i < favRes2.length; i++) {
                    LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
                    flp2.rightMargin = Ui.dp(this, 8);
                    favsRow.addView(favIconView(favRes2[i], 26), flp2);
                }
                LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 26));
                frlp.topMargin = Ui.dp(this, 8);
                chromePrev.addView(favsRow, frlp);
            };
            boolean favsBottom = Store.flag(this, "quickbottom", false);
            boolean hasFavs = !Store.favs(this).isEmpty();
            if (!favsBottom && hasFavs) addFavsRow.run();
            View pageGap = new View(this);
            LinearLayout.LayoutParams pglp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 16));
            pglp.topMargin = Ui.dp(this, 8);
            chromePrev.addView(pageGap, pglp);
            if (favsBottom && hasFavs) addFavsRow.run();
            if (Store.flag(this, "navbar", true)) {
                LinearLayout btnRow = new LinearLayout(this);
                btnRow.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x66), Ui.dp(this, 14)));
                int[] btnIcons = {Icons.HOME, Icons.TABS, Icons.STAR, Icons.DOWNLOAD};
                for (int ic : btnIcons) {
                    FrameLayout cell = new FrameLayout(this);
                    cell.addView(new Icons(this, ic, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
                    btnRow.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
                }
                LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 40));
                brlp.topMargin = Ui.dp(this, 8);
                chromePrev.addView(btnRow, brlp);
            }
            chromeCap.setText("Address bar: " + BAR_NAMES[barLook()]);
        };
        paintChromePrev.run();
        chromeHolder.addView(chromePrev, new LinearLayout.LayoutParams(-1, -2));
        chromeHolder.addView(chromeCap);
        LinearLayout lg = group(barPage);
        lg.addView(toggleRow("▭", "Show button bar at the bottom", "When off, buttons appear next to the address bar", Store.flag(this, "navbar", true), on -> {
            Store.setFlag(this, "navbar", on);
            uiDirty[0] = true;
            paintChromePrev.run();
        }));
        lg.addView(toggleRow("i:tabs", "Show tabs at the top", "Display tabs side by side", Store.flag(this, "tabstrip", true), on -> {
            Store.setFlag(this, "tabstrip", on);
            uiDirty[0] = true;
            paintChromePrev.run();
        }));
        lg.addView(toggleRow("i:tabs", "Show tab names", "When off, show only tab icons so more tabs fit on screen", Store.flag(this, "tabnames", false), on -> {
            Store.setFlag(this, "tabnames", on);
            uiDirty[0] = true;
            paintChromePrev.run();
        }));
        lg.addView(toggleRow("★", "Show favorites at the bottom", "When off, show the favorites strip at the top", Store.flag(this, "quickbottom", false), on -> {
            Store.setFlag(this, "quickbottom", on);
            uiDirty[0] = true;
            paintChromePrev.run();
        }));
        welcomeChoice(barPage, "Address bar", "Choose its style", BAR_NAMES, barLook(), i -> {
            Store.setNum(this, "topbar", i);
            barSig = "";
            uiDirty[0] = true;
            paintChromePrev.run();
        });
        welcomeChoice(barPage, "Tab style", "Thin strip shows icons only. With photo shows a card with the page image.", new String[]{"Thin strip", "With photo"},
                Store.tabPhoto(this) ? 1 : 0, i -> {
                    Store.tabPhoto(this, i == 1);
                    Store.setFlag(this, "tabmode_thin1", true);
                    uiDirty[0] = true;
                    paintChromePrev.run();
                });
        pages[5] = scroll.apply(barPage);

        int[] at = {0};
        final boolean[] advanced = {false};
        Runnable[] go = new Runnable[1];
        go[0] = () -> {
            DownloadNotice.stopPreview();
            stage.removeAllViews();
            stage.addView(pages[at[0]], new FrameLayout.LayoutParams(-1, -1));
            pages[at[0]].setAlpha(0f);
            pages[at[0]].setTranslationX(Ui.dp(this, 28));
            pages[at[0]].animate().alpha(1f).translationX(0f).setDuration(150).setInterpolator(DECEL2);
            dots.removeAllViews();
            for (int i = 0; i < pages.length; i++) {
                View dot = new View(this);
                dot.setBackground(Ui.round(i == at[0] ? Ui.HONEY : Ui.a(Ui.TEXT, 0x33), Ui.dp(this, 4)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, i == at[0] ? 22 : 8), Ui.dp(this, 8));
                lp.leftMargin = lp.rightMargin = Ui.dp(this, 3);
                dots.addView(dot, lp);
            }
            homeHolder.setVisibility(at[0] == 4 ? View.VISIBLE : View.GONE);
            chromeHolder.setVisibility(at[0] == 5 ? View.VISIBLE : View.GONE);
            if (at[0] == 2) {
                noticeStage.post(() -> DownloadNotice.preview(this, noticeStage));
            }
            // "default" takes the place of "back" on the first page, until you move on.
            back.setVisibility(at[0] == 0 ? View.GONE : View.VISIBLE);
            def.setVisibility(at[0] == 0 && !advanced[0] ? View.VISIBLE : View.GONE);
            next.setText(at[0] == pages.length - 1 ? "Finish setup" : "Next");
        };
        back.setOnClickListener(v -> {
            if (at[0] > 0) {
                at[0]--;
                go[0].run();
            }
        });
        Runnable finish = () -> {
            Store.setFlag(this, "welcomed2", true);
            DownloadNotice.stopPreview();
            d.dismiss();
            for (Tab x : allTabs()) {
                x.applyDark();
                x.applyShield();
            }
            quickSig = null;
            if (chosen[0] != Ui.theme) {
                applyTheme(chosen[0]);
            } else if (simpleBefore != Store.simple(this) || uiDirty[0]) {
                reskin(false);
            } else {
                updateBook();
            }
            toast("Setup finished");
        };
        next.setOnClickListener(v -> {
            if (at[0] < pages.length - 1) {
                advanced[0] = true;
                at[0]++;
                go[0].run();
                return;
            }
            finish.run();
        });
        def.setOnClickListener(v -> finish.run());
        go[0].run();
        d.setContentView(shell);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
        win.setLayout(-1, -1);
        win.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setOnDismissListener(x -> welcomeFolderPaint = null);
        d.show();
    }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        handle(in);
    }

    private boolean handle(Intent in) {
        String file = in == null ? null : in.getStringExtra("b2open");
        if (file != null) {
            in.removeExtra("b2open");
            String name = in.getStringExtra("b2name");
            String mime = in.getStringExtra("b2mime");
            ui.post(() -> Dl.openFile(this, file, name, mime));
            return true;
        }
        Uri d = in == null ? null : in.getData();
        if (d == null) {
            return false;
        }
        String s = d.getScheme();
        if ("http".equals(s) || "https".equals(s)) {
            newTab(d.toString(), true);
            return true;
        }
        return false;
    }

    private TextView navCell(String glyph, int size, Runnable action) {
        TextView t = Ui.label(this, glyph, size, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> action.run());
        Ui.press(t);
        return t;
    }

    private void keepOn() {
        if (Store.flag(this, "keepon", false)) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /** Locks the screen per the setting: 0 automatic, 1 portrait, 2 landscape. */
    static void applyOrientation(Activity activity) {
        int mode = Store.orient(activity);
        int want = mode == 1 ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : mode == 2 ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        if (activity.getRequestedOrientation() != want) {
            activity.setRequestedOrientation(want);
        }
    }

    void applyOrientation() {
        applyOrientation(this);
    }

    /** Dark icons on the system bars when the theme is light. */
    @SuppressWarnings("deprecation")
    private void lightBars() {
        getWindow().getDecorView().setSystemUiVisibility(Ui.light() ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10) : 0);
    }

    private void buildUi() {
        hideModeCache = -1;
        topBtnViews = null;
        siteIconKey = "";
        lockSig = "";
        lockUrlShown = null;
        lockIncShown = false;
        lockRulesVerShown = Integer.MIN_VALUE;
        starUrlShown = null;
        starFavVerShown = Integer.MIN_VALUE;
        barSig = "";
        boardSig = "";
        autoSig = "";
        pinCountShown = -1;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // Floating bar: profile, address, tabs and menu in a single pill.
        topWrap = new LinearLayout(this);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        topBar = bar;
        paintBar(bar);
        // The bar is already painted on creation: mark the state so applyBar() doesn't build another identical background right after.
        barSig = "n|" + Ui.theme + "|" + barLook() + "|" + (Store.simple(this) ? "s" : "n") + "|" + (Ui.light() ? "l" : "d");
        topWrap.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));

        me = Ui.avatar(this, 36);
        // Tap: goes to the next tab (and wraps back to the first after the last). Hold: changes the profile photo.
        me.setOnClickListener(v -> {
            List<Tab> live = tabList();
            if (live.size() > 1) {
                try {
                    select(live.get((live.indexOf(cur) + 1) % live.size()));
                } catch (RuntimeException e) {
                    showError(e);
                }
            }
            // only one tab: do nothing
        });
        me.setOnLongClickListener(v -> {
            Ui.nextProfile(this);
            updateSiteIcon();
            return true;
        });
        bar.addView(me, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        if (Store.simple(this)) {
            me.setVisibility(View.GONE);
        }
        // Only shows on incognito tabs: the hat and lilac glasses, right out in the open.
        anonIcon = new BrowserIcon(this, BrowserIcon.INCOGNITO, 0xFFD9B8F0);
        anonIcon.setContentDescription("incognito tab");
        anonIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30));
        alp.leftMargin = Ui.dp(this, 4);
        bar.addView(anonIcon, alp);

        address = new EditText(this);
        address.setSingleLine();
        address.setTextColor(Ui.TEXT);
        address.setHighlightColor(Ui.a(Ui.BLUSH, 0x55));
        // Hint in italic serif, pinkish: typed text stays normal. Simple mode doesn't build the styled hint (it isn't used).
        if (Store.simple(this)) {
            address.setHint("search or type an address");
        } else {
            android.text.SpannableString hint = new android.text.SpannableString("search or type an address");
            hint.setSpan(new android.text.style.TypefaceSpan("serif"), 0, hint.length(), 0);
            hint.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), 0, hint.length(), 0);
            hint.setSpan(new android.text.style.ForegroundColorSpan(Ui.a(Ui.BLUSH, 0xCC)), 0, hint.length(), 0);
            address.setHint(hint);
        }
        addressHint = address.getHintTextColors();
        address.setTextSize(15);
        address.setTypeface(Ui.medium());
        address.setBackground(null);
        address.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setSelectAllOnFocus(true);
        address.setOnEditorActionListener((v, id, e) -> {
            open(address.getText().toString());
            return true;
        });
        address.setOnFocusChangeListener((v, focus) -> {
            if (navBar != null) {
                navBar.setVisibility(focus ? View.GONE : View.VISIBLE);
            }
            if (focus) {
                hideTabPop(false);
            }
            if (focus && System.currentTimeMillis() < pinNoAddrUntil) {
                // When the Pinterest search field closes, Android throws focus here on its own: give it back to the page.
                address.clearFocus();
                if (cur != null && cur.web != null) {
                    cur.web.requestFocus();
                }
                closeKeyboard();
                return;
            }
            if (focus) {
                showBar();
                pendingQuery = null;
                ui.removeCallbacks(refreshNow);
                setAddress(cur == null ? "" : cur.url);
                address.selectAll();
                refresh(address.getText().toString());
            } else {
                hidePanel();
                setAddress(cur == null ? "" : Tab.pretty(cur.url));
            }
        });
        address.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                if (!quiet && address.hasFocus()) {
                    // Waits for typing to pause for a moment: doesn't rebuild the list on every keystroke.
                    pendingQuery = e.toString();
                    ui.removeCallbacks(refreshNow);
                    ui.postDelayed(refreshNow, 60);
                }
            }
        });
        // The address lock: opens this site's settings (like in browser/). A little dot lights up if it has its own settings.
        lockBtn = new FrameLayout(this);
        lockBtn.setVisibility(View.GONE);
        lockBtn.setOnClickListener(v -> {
            if (!address.hasFocus()) {
                showSite();
            }
        });
        Ui.press(lockBtn);
        bar.addView(lockBtn, bar.indexOfChild(address), new LinearLayout.LayoutParams(Ui.dp(this, 26), -1));
        bar.addView(address, new LinearLayout.LayoutParams(0, -1, 1f));
        // Swiping the address switches tabs: the bar and the page follow the finger and, if you go past the middle, the neighbor comes in.
        final float[] sw = new float[3];
        final boolean[] dragging = {false};
        final boolean[] armed = {false};
        final int swipePx = Ui.dp(this, TabStrip.SWIPE_DP);
        address.setOnTouchListener((v, e) -> {
            // Same as the tab strip: move a little to the side and the tab switches right away, without dragging anything along.
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    sw[0] = e.getRawX();
                    sw[1] = e.getRawY();
                    dragging[0] = false;
                    armed[0] = !address.hasFocus() && tabList().size() > 1;
                    return false;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - sw[0];
                    float dy = e.getRawY() - sw[1];
                    if (armed[0] && !dragging[0] && Math.abs(dx) > swipePx && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        dragging[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        // the bar can't read the rest of the gesture as a long press
                        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                        v.onTouchEvent(cancel);
                        cancel.recycle();
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        swipeTab(dx < 0 ? 1 : -1);
                    }
                    return dragging[0];
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    return dragging[0];
                default:
                    return false;
            }
        });

        // Tabs button: a little square with the number.
        count = Ui.label(this, "1", 12, Ui.TEXT);
        count.setTypeface(null, android.graphics.Typeface.BOLD);
        android.graphics.drawable.GradientDrawable box = Ui.round(Color.TRANSPARENT, Ui.dp(this, 7));
        box.setStroke(Ui.dp(this, 2), Ui.TEXT);
        count.setBackground(box);
        FrameLayout tabsBtn = new FrameLayout(this);
        tabsBtn.setOnClickListener(v -> {
            try {
                if (tabList != null) {
                    // List style: the tap makes the tab list appear (or vanish) over the page.
                    if (tabPop != null && tabPop.getVisibility() == View.VISIBLE) {
                        // With the list open, the number becomes the new tab button.
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        newTabHere();
                    } else {
                        showTabPop(false);
                    }
                } else {
                    showTabs();
                }
            } catch (RuntimeException e) {
                showError(e);
            }
        });
        // Holding the tabs button opens a new tab (the old tabs screen no longer shows up here).
        tabsBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            newTabHere();
            return true;
        });
        tabsBtn.addView(count, new FrameLayout.LayoutParams(Ui.dp(this, 25), Ui.dp(this, 25), Gravity.CENTER));
        starBtn = new FrameLayout(this);
        // By default: tap shows/hides the favorites strip; hold favorites the site. You can flip it in "build your own screen".
        starBtn.setOnClickListener(v -> {
            if (Store.flag(this, "starquick", true)) {
                toggleQuick();
            } else {
                toggleStar();
            }
        });
        starBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            if (Store.flag(this, "starquick", true)) {
                toggleStar();
            } else {
                Library.show(this, 0);
            }
            return true;
        });
        Ui.press(starBtn);
        // Downloads at hand: tap opens the list, hold opens history. A little dot lights up while something downloads.
        dlBarBtn = new FrameLayout(this);
        BrowserIcon dlBarIcon = new BrowserIcon(this, BrowserIcon.DOWNLOAD, Ui.a(Ui.TEXT, 0xE0));
        dlBarIcon.setThin();
        dlBarBtn.addView(dlBarIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        dlBarDot = new View(this);
        dlBarDot.setBackground(Ui.round(Ui.PINK, Ui.dp(this, 3)));
        dlBarDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams ddp = new FrameLayout.LayoutParams(Ui.dp(this, 7), Ui.dp(this, 7), Gravity.TOP | Gravity.END);
        ddp.setMargins(0, Ui.dp(this, 12), Ui.dp(this, 3), 0);
        dlBarBtn.addView(dlBarDot, ddp);
        dlBarBtn.setOnClickListener(v -> Library.show(this, 2));
        Ui.press(dlBarBtn);
        updateStar();
        // Gallery to download several images from the page, at hand next to the star and downloads.
        imagesBtn = new FrameLayout(this);
        BrowserIcon imagesIcon = new BrowserIcon(this, BrowserIcon.IMAGES, Ui.a(Ui.TEXT, 0xE0));
        imagesIcon.setThin();
        imagesBtn.addView(imagesIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        imagesBtn.setContentDescription("download images");
        imagesBtn.setVisibility(View.GONE);
        imagesBtn.setOnClickListener(v -> {
            if (cur != null) {
                ImagePicker.show(this, cur, this);
            }
        });
        Ui.press(imagesBtn);
        // QR reader next to the star, always at hand.
        FrameLayout qrBtn = new FrameLayout(this);
        BrowserIcon qrIcon = new BrowserIcon(this, BrowserIcon.QR, Ui.a(Ui.TEXT, 0xE0));
        qrIcon.setThin();
        qrBtn.addView(qrIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        qrBtn.setContentDescription("read QR");
        qrBtn.setOnClickListener(v -> scanQr());
        Ui.press(qrBtn);
        // Order: close and undo together, then the page actions, then tabs and menu.
        undoBtn = new FrameLayout(this);
        // Undo arrow (not a circle): reopens the last closed tab, and doesn't reload anything.
        BrowserIcon undoIcon = new BrowserIcon(this, BrowserIcon.UNDO, Ui.HONEY);
        undoIcon.setThin();
        undoBtn.addView(undoIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        undoBtn.setVisibility(View.GONE);
        undoBtn.setContentDescription("reopen the closed tab");
        undoBtn.setOnClickListener(v -> {
            String last = closed.pollFirst();
            if (last != null) {
                newTab(last, true);
                updateBook();
            }
        });
        Ui.press(undoBtn);
        // ↻ reload the current page.
        FrameLayout reloadBtn = new FrameLayout(this);
        BrowserIcon reloadIcon = new BrowserIcon(this, BrowserIcon.RELOAD, Ui.a(Ui.TEXT, 0xE0));
        reloadIcon.setThin();
        reloadBtn.addView(reloadIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        reloadBtn.setContentDescription("reload");
        reloadBtn.setOnClickListener(v -> reloadCurrent());
        Ui.press(reloadBtn);
        // All of them stay in the bar and only change visibility: toggling in settings doesn't rebuild the screen.
        View[] extras = {reloadBtn, undoBtn, starBtn, qrBtn, imagesBtn, dlBarBtn};
        topBtnViews = extras;
        for (int i = 0; i < extras.length; i++) {
            boolean on = Store.flag(this, "top_" + TOP_KEYS[i], true);
            if (i == 0 || i == 2 || i == 3 || i == 5) {
                extras[i].setVisibility(on ? View.VISIBLE : View.GONE);
            } else {
                extras[i].setVisibility(View.GONE);
            }
            bar.addView(extras[i], new LinearLayout.LayoutParams(Ui.dp(this, 34), -1));
        }
        // With the bottom bar on, tabs and menu live down there (like in browser/); otherwise they stay up here.
        final boolean navOn = Store.flag(this, "navbar", true);
        TextView menuBtn = Ui.button(this, "⋮", 24, this::showMenu);
        FrameLayout menuWrap = new FrameLayout(this);
        menuWrap.addView(menuBtn, new FrameLayout.LayoutParams(-1, -1));
        View dot = new View(this);
        dot.setBackground(Ui.round(Ui.HONEY, Ui.dp(this, 5)));
        dot.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9), Gravity.TOP | Gravity.END);
        dotLp.topMargin = Ui.dp(this, 7);
        dotLp.rightMargin = Ui.dp(this, 7);
        menuWrap.addView(dot, dotLp);
        menuDot = dot;
        UpdateCheck.onChecked = () -> dot.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        UpdateCheck.check(this);
        // holding the three dots goes straight to settings
        menuBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            showSettings();
            return true;
        });
        navBack = null;
        navFwd = null;
        if (!navOn) {
            // Without the bottom bar, back and forward move to the top bar, next to the tabs and the menu.
            navBack = navCell("‹", 24, () -> historyGo(cur, true));
            navFwd = navCell("›", 24, () -> historyGo(cur, false));
            bar.addView(navBack, new LinearLayout.LayoutParams(Ui.dp(this, 28), -1));
            bar.addView(navFwd, new LinearLayout.LayoutParams(Ui.dp(this, 28), -1));
            bar.addView(tabsBtn, new LinearLayout.LayoutParams(Ui.dp(this, 42), -1));
            bar.addView(menuWrap, new LinearLayout.LayoutParams(Ui.dp(this, 36), -1));
        }
        final boolean addrBottom = Store.flag(this, "addrbottom", false);
        addrBottomOn = addrBottom;
        strip = null;
        tabList = null;
        // Tab style: 1 list with a photo (default), 0 thin strip of icons.
        final boolean tabsOn = Store.flag(this, "tabstrip", true) && !Store.simple(this);
        final boolean listMode = Store.tabPhoto(this);
        if (tabsOn && listMode) {
            tabList = new TabList(this);
        } else if (tabsOn) {
            strip = new TabStrip(this);
        }
        // The strip sits glued under the address bar. The list goes to the top or, by default, above the button bar.
        if (!addrBottom) {
            root.addView(topWrap, new LinearLayout.LayoutParams(-1, -2));
            if (strip != null) {
                root.addView(strip, new LinearLayout.LayoutParams(-1, Ui.dp(this, TabStrip.STRIP_DP)));
            }
        }
        // Thin strip with just the favorites icons, like the one in browser/. Tap opens; hold opens in the background.
        quickBar = new android.widget.HorizontalScrollView(this);
        quickBar.setHorizontalScrollBarEnabled(false);
        quickBar.setOverScrollMode(View.OVER_SCROLL_NEVER);
        quickBar.setVisibility(View.GONE);
        quickRow = new LinearLayout(this);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);
        quickRow.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 10), 0);
        quickBar.addView(quickRow, new android.view.ViewGroup.LayoutParams(-2, -1));
        quickSig = null;
        quickRow.setMinimumHeight(0);
        if (!Store.flag(this, "quickbottom", false)) {
            root.addView(quickBar, new LinearLayout.LayoutParams(-1, Ui.dp(this, quickH())));
        }

        progress = new Bands(this);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 5));
        pp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 4));
        root.addView(progress, pp);

        page = new PullHost(this, new PullHost.Gate() {
            @Override
            public boolean on() {
                return cur != null && cur.web != null && !cur.isHome() && panel.getVisibility() != View.VISIBLE && custom == null;
            }

            @Override
            public void reload() {
                reloadCurrent();
            }

            @Override
            public void back() {
                historyGo(cur, true);
            }

            @Override
            public void forward() {
                historyGo(cur, false);
            }

            @Override
            public boolean canBack() {
                return cur != null && cur.web != null && cur.web.canGoBack();
            }

            @Override
            public boolean canForward() {
                return cur != null && cur.web != null && cur.web.canGoForward();
            }
        });
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (Store.flag(this, "quickbottom", false)) {
            root.addView(quickBar, new LinearLayout.LayoutParams(-1, Ui.dp(this, quickH())));
        }
        if (addrBottom) {
            root.addView(topWrap, new LinearLayout.LayoutParams(-1, -2));
            if (strip != null) {
                root.addView(strip, new LinearLayout.LayoutParams(-1, Ui.dp(this, TabStrip.STRIP_DP)));
            }
        }
        navBar = null;
        if (navOn) {
            navBar = new LinearLayout(this);
            navBar.setBackgroundColor(Ui.BAR);
            navBar.setElevation(Ui.dp(this, 8));
            navBar.setGravity(Gravity.CENTER_VERTICAL);
            navBack = navCell("‹", 28, () -> historyGo(cur, true));
            navFwd = navCell("›", 28, () -> historyGo(cur, false));
            View navHome = navCell("⌂", 22, () -> {
                if (cur != null && cur.web != null) {
                    cur.web.stopLoading();
                    cur.loadHome();
                }
            });
            navBar.addView(navBack, new LinearLayout.LayoutParams(0, -1, 1f));
            navBar.addView(navFwd, new LinearLayout.LayoutParams(0, -1, 1f));
            navBar.addView(navHome, new LinearLayout.LayoutParams(0, -1, 1f));
            navBar.addView(tabsBtn, new LinearLayout.LayoutParams(0, -1, 1f));
            navBar.addView(menuWrap, new LinearLayout.LayoutParams(0, -1, 1f));
            menuBtn.setGravity(Gravity.CENTER);
            root.addView(navBar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 46)));
        }
        book = Ui.label(this, "❝", 22, Ui.HONEY);
        book.setBackground(Ui.round(Ui.a(Ui.BAR, 0xE0), Ui.dp(this, 23)));
        book.setElevation(Ui.dp(this, 6));
        book.setVisibility(View.GONE);
        book.setOnClickListener(v -> Reader.open(this, cur));
        FrameLayout.LayoutParams bk = new FrameLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46), Gravity.TOP | Gravity.END);
        bk.setMargins(0, Ui.dp(this, 12), Ui.dp(this, 12), 0);
        page.addView(book, bk);
        // The tab list appears over the page, only when called. A tap outside makes it vanish.
        tabPop = null;
        if (tabList != null) {
            tabPop = new FrameLayout(this);
            tabPop.setVisibility(View.GONE);
            View scrim = new View(this);
            scrim.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66000000, 0xD0100509}));
            scrim.setOnClickListener(v -> hideTabPop(true));
            tabPop.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
            tabList.setOnTouchListener((v, e) -> {
                // touched the list: it no longer vanishes on its own
                ui.removeCallbacks(hideTabPop);
                return false;
            });
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            tp.setMargins(0, 0, 0, Ui.dp(this, 4));
            tabPop.addView(tabList, tp);
            page.addView(tabPop, new FrameLayout.LayoutParams(-1, -1));
        }

        // Download from Pinterest: outside the page, mid-side.
        dl = new FrameLayout(this);
        dl.setBackground(pinFace());
        dl.setElevation(0);
        dl.setVisibility(View.GONE);
        ImageView dlIcon = new ImageView(this);
        dlIcon.setImageResource(R.drawable.ic_download);
        dl.addView(dlIcon, new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        dlBadge = Ui.label(this, "", 8, Ui.BG);
        dlBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        dlBadge.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 7)));
        dlBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 14), Gravity.TOP | Gravity.END);
        dlBadge.setMinWidth(Ui.dp(this, 14));
        dlBadge.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        dlBadge.setIncludeFontPadding(false);
        dl.addView(dlBadge, bp);
        // Tap opens the picker screen; hold downloads everything at once.
        dl.setOnClickListener(v -> pinAction("__luneopen"));
        dl.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            pinAction("__luneall");
            return true;
        });
        // Auto-scroll: tap toggles it; hold adds 300 more (and each hold adds another 300).
        autoBtn = new FrameLayout(this);
        autoBtn.setElevation(0);
        autoBtn.setVisibility(View.GONE);
        autoGlyph = Ui.label(this, "⇊", 17, Ui.TEXT);
        autoBtn.addView(autoGlyph, new FrameLayout.LayoutParams(-1, -1));
        autoBtn.setOnClickListener(v -> pinAction("__luneauto", ""));
        autoBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            pinAction("__luneauto", "more");
            return true;
        });
        Ui.press(autoBtn);
        FrameLayout.LayoutParams ak = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.END | Gravity.CENTER_VERTICAL);
        ak.setMargins(0, 0, Ui.dp(this, 10), 0);
        autoBtn.setTranslationY(-Ui.dp(this, 44));
        page.addView(autoBtn, ak);
        // Search Pinterest without hunting for the page's bar: the button opens a field and fires the search right away.
        searchBtn = new FrameLayout(this);
        searchBtn.setBackground(pinFace());
        searchBtn.setElevation(0);
        searchBtn.setVisibility(View.GONE);
        searchBtn.addView(new Icons(this, Icons.FIND, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        searchBtn.setOnClickListener(v -> pinSearch());
        Ui.press(searchBtn);
        FrameLayout.LayoutParams sk = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.END | Gravity.CENTER_VERTICAL);
        sk.setMargins(0, 0, Ui.dp(this, 10), 0);
        searchBtn.setTranslationY(-Ui.dp(this, 132));
        page.addView(searchBtn, sk);
        // Right below search: the little house, which goes back to the start of Pinterest.
        pinHomeBtn = new FrameLayout(this);
        pinHomeBtn.setBackground(pinFace());
        pinHomeBtn.setVisibility(View.GONE);
        pinHomeBtn.setContentDescription("Pinterest home");
        pinHomeBtn.addView(new Icons(this, Icons.HOME, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        pinHomeBtn.setOnClickListener(v -> {
            if (cur != null && cur.web != null) {
                // the same address the page is on (br.pinterest.com, for example), at the root
                cur.web.loadUrl("https://" + Tab.host(cur.url) + "/");
            }
        });
        Ui.press(pinHomeBtn);
        FrameLayout.LayoutParams hk = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.END | Gravity.CENTER_VERTICAL);
        hk.setMargins(0, 0, Ui.dp(this, 10), 0);
        pinHomeBtn.setTranslationY(-Ui.dp(this, 88));
        page.addView(pinHomeBtn, hk);
        // Only on a board page: scrolls the whole board, gathers the pins and downloads everything into pinterest/<board name>/.
        boardBtn = new FrameLayout(this);
        boardBtn.setBackground(pinFace());
        boardBtn.setElevation(0);
        boardBtn.setVisibility(View.GONE);
        boardBtn.setContentDescription("download this whole board");
        boardGlyph = Ui.label(this, "⇩", 17, Ui.TEXT);
        boardBtn.addView(boardGlyph, new FrameLayout.LayoutParams(-1, -1));
        boardBtn.setOnClickListener(v -> pinAction("__luneboardall"));
        Ui.press(boardBtn);
        FrameLayout.LayoutParams boardK = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.END | Gravity.CENTER_VERTICAL);
        boardK.setMargins(0, 0, Ui.dp(this, 10), 0);
        boardBtn.setTranslationY(-Ui.dp(this, 176));
        page.addView(boardBtn, boardK);
        // A single button, mid right side: downloads everything that's been gathered.
        FrameLayout.LayoutParams dk = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.END | Gravity.CENTER_VERTICAL);
        dk.setMargins(0, 0, Ui.dp(this, 10), 0);
        page.addView(dl, dk);

        sizePinButtons();

        // Shows up on its own when the Pinterest buttons vanish: reloads the page.
        refreshBtn = new FrameLayout(this);
        refreshBtn.setBackground(Ui.round(Ui.a(Ui.BAR, 0xF0), Ui.dp(this, 22)));
        refreshBtn.setElevation(Ui.dp(this, 6));
        refreshBtn.setVisibility(View.GONE);
        ImageView refreshIcon = new ImageView(this);
        refreshIcon.setImageResource(R.drawable.ic_refresh);
        refreshBtn.addView(refreshIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        refreshBtn.setOnClickListener(v -> {
            refreshBtn.setVisibility(View.GONE);
            badChecks = 0;
            pinOk = 0;
            reloadCurrent();
        });
        FrameLayout.LayoutParams rk = new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44), Gravity.END | Gravity.CENTER_VERTICAL);
        rk.setMargins(0, 0, Ui.dp(this, 13), 0);
        refreshBtn.setTranslationY(Ui.dp(this, 58));
        page.addView(refreshBtn, rk);


        // Panel that appears under the bar while typing.
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel = new ScrollView(this);
        panel.setBackgroundColor(Ui.BG);
        panel.setVisibility(View.GONE);
        panel.addView(rows);
        page.addView(panel, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return ins;
        });
    }

    void go(String input) {
        String t = input == null ? "" : input.trim();
        if (t.isEmpty()) {
            return;
        }
        String url;
        if (hasKnownScheme(t)) {
            url = t;
        } else if (!t.contains(" ") && t.contains(".") && !t.startsWith(".") && !t.endsWith(".")) {
            url = "https://" + t;
        } else {
            url = ENGINE_URLS[engineIndex()] + Uri.encode(t);
        }
        if (cur == null) {
            newTab(url, true);
        } else {
            cur.typedHost = Tab.host(url);
            cur.wake();
            cur.web.loadUrl(url);
        }
    }

    // Address bar

    private void setAddress(String text) {
        String next = text == null ? "" : text;
        // contentEquals avoids creating a new string (getText().toString()) on every tab or title change.
        CharSequence shown = address.getText();
        if (shown != null && next.contentEquals(shown)) {
            return;
        }
        quiet = true;
        address.setText(next);
        quiet = false;
    }

    private void closeKeyboard() {
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(address.getWindowToken(), 0);
    }

    /** Opens what was typed or picked and closes the panel. */
    private void open(String input) {
        closeKeyboard();
        pendingQuery = null;
        ui.removeCallbacks(refreshNow);
        address.clearFocus();
        go(input);
    }

    private String pendingQuery;
    private final Runnable refreshNow = () -> {
        String q = pendingQuery;
        pendingQuery = null;
        if (q != null && address.hasFocus()) {
            refresh(q);
        }
    };

    private void hidePanel() {
        gen++;
        pendingQuery = null;
        ui.removeCallbacks(refreshNow);
        if (pendingWeb != null) {
            ui.removeCallbacks(pendingWeb);
        }
        panel.setVisibility(View.GONE);
    }

    private static boolean hasKnownScheme(String t) {
        int i = t.indexOf(':');
        if (i <= 0) {
            return false;
        }
        String scheme = t.substring(0, i).toLowerCase(java.util.Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https") && !scheme.equals("about") && !scheme.equals("file")
                && !scheme.equals("content") && !scheme.equals("data") && !scheme.equals("javascript")) {
            return false;
        }
        for (int k = i + 1; k < t.length(); k++) {
            if (Character.isWhitespace(t.charAt(k))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasHttpPrefix(String t) {
        return t.regionMatches(true, 0, "http://", 0, 7) || t.regionMatches(true, 0, "https://", 0, 8);
    }

    private static boolean hasSpace(String t) {
        for (int i = 0; i < t.length(); i++) {
            if (Character.isWhitespace(t.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksLikeUrl(String t) {
        if (hasHttpPrefix(t)) {
            int skip = t.regionMatches(true, 0, "https://", 0, 8) ? 8 : 7;
            return t.length() > skip && !hasSpace(t);
        }
        return !t.contains(" ") && t.contains(".") && !t.startsWith(".") && !t.endsWith(".");
    }

    /** Strips the scheme (https://, ftp://...) without compiling a regular expression. */
    private static String stripScheme(String x) {
        int i = x.indexOf("://");
        if (i <= 0) {
            return x;
        }
        for (int k = 0; k < i; k++) {
            char c = x.charAt(k);
            boolean letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
            if (letter) {
                continue;
            }
            if (k > 0 && ((c >= '0' && c <= '9') || c == '+' || c == '.' || c == '-')) {
                continue;
            }
            return x;
        }
        return x.substring(i + 3);
    }

    /** Builds the list: main action, tabs, history and, right after, the web suggestions. */
    private void refresh(String text) {
        String q = text.trim();
        recycleRows();
        panel.setVisibility(View.VISIBLE);
        panel.scrollTo(0, 0);
        gen++;
        int mine = gen;
        if (pendingWeb != null) {
            ui.removeCallbacks(pendingWeb);
        }
        if (!q.isEmpty() && Smart.on(this, Smart.CALC)) {
            String res = Smart.calc(q);
            if (res != null) {
                rows.addView(suggestion(siteIcon(null, "=", true), res, "the math is done, tap to copy", res, res, () -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("calc", res));
                    toast("copied " + res + " ✧");
                    closeKeyboard();
                    address.clearFocus();
                }));
            }
        }
        if (!q.isEmpty() && cur != null && Smart.on(this, Smart.REUSE)) {
            List<Tab> live = tabList();
            int at = Smart.openTab(live, cur, q);
            if (at >= 0) {
                Tab o = live.get(at);
                rows.addView(suggestion(siteIcon(Tab.pretty(o.url), "▣", true), "already open, dummy", Tab.pretty(o.url) + " · go to that tab", null, o.url, () -> {
                    closeKeyboard();
                    address.clearFocus();
                    select(o);
                }));
            }
        }
        if (!q.isEmpty()) {
            boolean url = looksLikeUrl(q);
            String host = url ? Tab.noWww(Tab.host(hasHttpPrefix(q) ? q : "https://" + q)) : null;
            rows.addView(suggestion(siteIcon(host, url ? "↗" : "⌕", true), q, url ? "take me there ♡" : "ask Google ✧", null, q, () -> open(q)));
            // lowercase computed once, outside the loop (before it was one conversion per tab on every keystroke)
            String ql = q.toLowerCase();
            for (Tab t : tabList()) {
                String hay = t.hay();
                if (t != cur && !t.url.isEmpty() && hay.contains(ql)) {
                    rows.addView(suggestion(siteIcon(Tab.pretty(t.url), "▣", false), t.title.isEmpty() ? Tab.pretty(t.url) : t.title,
                            "Go to this tab", null, t.url, () -> {
                                closeKeyboard();
                                address.clearFocus();
                                select(t);
                            }));
                }
            }
        }
        if (q.isEmpty() && Smart.clipMode(this) == 3) {
            String copied = Smart.peekClip(this, cur == null ? "" : cur.url);
            if (copied != null) {
                String cl = tidy(copied);
                // Like DuckDuckGo: a "copied link" card that doesn't show the address; the eye reveals, the tap opens.
                LinearLayout card = new LinearLayout(this);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(this, 20)));
                card.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
                card.addView(new Icons(this, Icons.GLOBE, Ui.a(Ui.TEXT, 0xCC)), new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
                TextView ct = Ui.label(this, "copied link", 16, Ui.TEXT);
                ct.setGravity(Gravity.START);
                ct.setSingleLine();
                ct.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                ct.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 8), 0);
                card.addView(ct, new LinearLayout.LayoutParams(0, -2, 1f));
                boolean[] shown = {false};
                FrameLayout eye = new FrameLayout(this);
                Icons eyeIc = new Icons(this, Icons.EYE, Ui.a(Ui.TEXT, 0xCC));
                eye.addView(eyeIc, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
                eye.setContentDescription("show the link");
                eye.setOnClickListener(v -> {
                    shown[0] = !shown[0];
                    ct.setText(shown[0] ? Tab.pretty(cl) : "copied link");
                    eyeIc.setAlpha(shown[0] ? 0.45f : 1f);
                });
                Ui.press(eye);
                card.addView(eye, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
                card.setOnClickListener(v -> open(cl));
                Ui.press(card);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
                clp.setMargins(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
                rows.addView(card, clp);
            }
        }
        if (q.isEmpty()) {
            java.util.List<String[]> fv = Store.favs(this);
            if (!fv.isEmpty()) {
                TextView fh = Ui.label(this, "★ my favorites", 13, Ui.DIM);
                fh.setGravity(Gravity.START);
                fh.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), 0, Ui.dp(this, 6));
                rows.addView(fh);
                LinearLayout strip = new LinearLayout(this);
                strip.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 4));
                for (String[] f : fv) {
                    String fhost = Tab.noWww(Tab.host(f[0]));
                    LinearLayout cell = new LinearLayout(this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.addView(siteIcon(fhost, "▣", false), new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
                    TextView nm = Ui.label(this, f[1].isEmpty() ? fhost : f[1], 10, Ui.DIM);
                    nm.setSingleLine();
                    nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    nm.setPadding(0, Ui.dp(this, 4), 0, 0);
                    cell.addView(nm, new LinearLayout.LayoutParams(Ui.dp(this, 58), -2));
                    cell.setOnClickListener(v -> open(f[0]));
                    cell.setOnLongClickListener(v -> {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        askUnfav(null, f[0]);
                        return true;
                    });
                    Ui.press(cell);
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 66), -2);
                    strip.addView(cell, cl);
                }
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
                hs.setHorizontalScrollBarEnabled(false);
                hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
                hs.addView(strip);
                rows.addView(hs, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView h = Ui.label(this, "where i've been", 13, Ui.DIM);
            h.setGravity(Gravity.START);
            h.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), 0, Ui.dp(this, 4));
            rows.addView(h);
        }
        for (String[] h : Suggest.history(this, q, q.isEmpty() ? 8 : 5)) {
            String name = h[1].isEmpty() ? Tab.pretty(h[0]) : h[1];
            rows.addView(suggestion(siteIcon(Tab.noWww(Tab.host(h[0])), "◷", false), name, Tab.pretty(h[0]), h[0], h[0], () -> open(h[0])));
        }
        if (q.isEmpty()) {
            return;
        }
        LinearLayout web = new LinearLayout(this);
        web.setOrientation(LinearLayout.VERTICAL);
        rows.addView(web);
        pendingWeb = () -> Suggest.web(q, list -> {
            if (mine != gen) {
                return;
            }
            for (String phrase : list) {
                if (!phrase.equalsIgnoreCase(q)) {
                    web.addView(suggestion(siteIcon(null, "⌕", false), phrase, null, phrase, phrase, () -> open(phrase)));
                }
            }
        });
        ui.postDelayed(pendingWeb, 40);
    }

    /** Circle with the site icon; until it arrives (or if it doesn't exist), shows the initial or the symbol. */
    /**
     * The background behind a site icon: a soft disc with a golden rim. A dark icon (X, GitHub, Apple) gets a light disc;
     * a light or colorful icon gets dark glass. That way nothing vanishes and nothing keeps the harsh white from before.
     */
    android.graphics.drawable.Drawable tile(android.graphics.Bitmap bm) {
        return iconTile(bm);
    }

    /** Result of the dark-icon test cached per bitmap: the 12x12 scale and the pixel reading were redone for every icon. */
    private static final android.util.LruCache<android.graphics.Bitmap, Boolean> TILE_DARK = new android.util.LruCache<>(64);

    private android.graphics.drawable.Drawable iconTile(android.graphics.Bitmap bm) {
        boolean darkGlyph = false;
        if (bm != null) {
            Boolean hit = TILE_DARK.get(bm);
            if (hit != null) {
                darkGlyph = hit;
            } else {
                android.graphics.Bitmap sm = android.graphics.Bitmap.createScaledBitmap(bm, 12, 12, true);
                double sum = 0;
                int n = 0;
                for (int y = 0; y < 12; y++) {
                    for (int x = 0; x < 12; x++) {
                        int c = sm.getPixel(x, y);
                        if (android.graphics.Color.alpha(c) > 100) {
                            sum += (0.299 * android.graphics.Color.red(c) + 0.587 * android.graphics.Color.green(c) + 0.114 * android.graphics.Color.blue(c)) / 255.0;
                            n++;
                        }
                    }
                }
                darkGlyph = n > 0 && sum / n < 0.4;
                TILE_DARK.put(bm, darkGlyph);
            }
        }
        int top = darkGlyph ? 0xFFF7F4F8 : Ui.a(Ui.TEXT, 0x30);
        int bottom = darkGlyph ? 0xFFDCD6E0 : Ui.a(Ui.TEXT, 0x12);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(Ui.dp(this, 1), Ui.a(Ui.HONEY, darkGlyph ? 0x99 : 0x66));
        return g;
    }

    /** Just the site logo, full size and with rounded corners; without one, the initial in a color. */
    private View bareIcon(String host, int size) {
        FrameLayout f = new FrameLayout(this);
        TextView t = Ui.label(this, host.isEmpty() ? "★" : host.substring(0, 1).toUpperCase(), 11, 0xFF1B1420);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setBackground(Ui.round(Ui.HONEY, size / 4));
        f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setVisibility(View.GONE);
        iv.setBackground(Ui.round(Color.TRANSPARENT, size / 4));
        iv.setClipToOutline(true);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        Favicons.into(this, host, iv, () -> t.setVisibility(View.GONE));
        return f;
    }

    /** A site icon with its letter and image ready: pooled and reset per use, instead of rebuilt (3 views) on every refresh of the address panel. */
    private final class SiteIconView extends FrameLayout {
        final TextView t = Ui.label(MainActivity.this, "", 16, Ui.TEXT);
        final ImageView iv = new ImageView(MainActivity.this);

        SiteIconView() {
            super(MainActivity.this);
            addView(t, new FrameLayout.LayoutParams(-1, -1));
            iv.setVisibility(View.GONE);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setPadding(Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8));
            addView(iv, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private final java.util.ArrayList<SiteIconView> iconPool = new java.util.ArrayList<>();
    private static final int ICON_POOL_MAX = 16;

    /** Returns a detached site icon to the pool (called when a row/bind drops it); anything else is left for the GC. */
    private void offerIcon(View v) {
        if (v instanceof SiteIconView && iconPool.size() < ICON_POOL_MAX) {
            iconPool.add((SiteIconView) v);
        }
    }

    View siteIcon(String host, String symbol, boolean main) {
        SiteIconView f = iconPool.isEmpty() ? new SiteIconView() : iconPool.remove(iconPool.size() - 1);
        // No setLayoutParams(null) here: it throws on current Android. Every caller adds the icon with
        // explicit LayoutParams, which replaces whatever a previous parent set.
        f.setBackground(Ui.round(main ? Ui.ACCENT : Ui.RAISED, Ui.dp(this, 20)));
        String first = host != null && !host.isEmpty() ? host.substring(0, 1).toUpperCase() : symbol;
        TextView t = f.t;
        if (!android.text.TextUtils.equals(t.getText(), first)) {
            t.setText(first);
        }
        t.setTextColor(main ? Ui.BG : Ui.ACCENT);
        t.setVisibility(View.VISIBLE);
        ImageView iv = f.iv;
        // Fully reset before reuse: a late Favicons callback for the previous host must not land here.
        // Favicons.into tags the view with its host and only applies when the tag still matches, and
        // clearing the tag here makes any waiter from the icon's past life a no-op.
        iv.setVisibility(View.GONE);
        iv.setImageDrawable(null);
        iv.setBackground(null);
        iv.setTag(null);
        if (host != null && !host.isEmpty()) {
            Favicons.into(this, host, iv, () -> {
                iv.setBackground(iconTile(Favicons.peek(host)));
                f.setBackground(null);
                t.setVisibility(View.GONE);
            });
        }
        return f;
    }

    /** Suggestion rows reused from one keystroke to the next: the list is rebuilt on every query. */
    private final java.util.ArrayList<Row> rowPool = new java.util.ArrayList<>();

    /** One row of the suggestion list: the pieces are ready and only the icon, texts and taps change per query. */
    private final class Row {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 40), Ui.dp(MainActivity.this, 40));
        final LinearLayout col = new LinearLayout(MainActivity.this);
        final TextView title = Ui.label(MainActivity.this, "", 15, Ui.TEXT);
        TextView sub;
        TextView fill;
        View icon;
        Runnable action;
        String copyText = "";
        String fillText;

        Row() {
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 4), Ui.dp(MainActivity.this, 8));
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(MainActivity.this, 14), 0, Ui.dp(MainActivity.this, 8), 0);
            title.setGravity(Gravity.START);
            title.setSingleLine();
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(title);
            view.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            view.setTag(this);
            // Listeners installed once per pooled row (before, two new lambdas were created on every bind).
            view.setOnClickListener(v -> {
                if (action != null) {
                    action.run();
                }
            });
            view.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("text", copyText));
                toast("copied, you're welcome ✧");
                return true;
            });
        }

        void bind(View ic, String t, String s, String f, String copy, Runnable go) {
            action = go;
            copyText = copy == null ? "" : copy;
            if (icon != ic) {
                if (icon != null) {
                    view.removeView(icon);
                    offerIcon(icon);
                }
                icon = ic;
                view.addView(ic, 0, iconLp);
            }
            if (!android.text.TextUtils.equals(title.getText(), t)) {
                title.setText(t);
            }
            boolean hasSub = s != null && !s.isEmpty();
            if (sub != null) {
                if (hasSub) {
                    if (!android.text.TextUtils.equals(sub.getText(), s)) {
                        sub.setText(s);
                    }
                    sub.setVisibility(View.VISIBLE);
                } else {
                    sub.setVisibility(View.GONE);
                }
            } else if (hasSub) {
                sub = Ui.label(MainActivity.this, s, 12, Ui.DIM);
                sub.setGravity(Gravity.START);
                sub.setSingleLine();
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                col.addView(sub);
            }
            if (fill != null) {
                if (f != null) {
                    fillText = f;
                    fill.setVisibility(View.VISIBLE);
                } else {
                    fill.setVisibility(View.GONE);
                }
            } else if (f != null) {
                fill = Ui.button(MainActivity.this, "↖", 18, () -> {
                });
                fill.setOnClickListener(v -> {
                    if (fillText != null) {
                        address.setText(fillText);
                        address.setSelection(fillText.length());
                    }
                });
                fillText = f;
                view.addView(fill, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 46), Ui.dp(MainActivity.this, 46)));
            }
        }
    }

    /** Returns to the pool the suggestion rows that were in the panel before building the list again. */
    private void recycleRows() {
        collectRows(rows);
        rows.removeAllViews();
    }

    private void collectRows(android.view.ViewGroup g) {
        // Back to front: each row leaves its parent before going to the pool (addView doesn't accept a child with a parent).
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View v = g.getChildAt(i);
            if (v.getTag() instanceof Row) {
                g.removeViewAt(i);
                rowPool.add((Row) v.getTag());
            } else if (v instanceof SiteIconView) {
                // Site icons outside pooled rows (the favorites strip of the empty query): back to the pool.
                g.removeViewAt(i);
                offerIcon(v);
            } else if (v instanceof android.view.ViewGroup) {
                collectRows((android.view.ViewGroup) v);
            }
        }
    }

    /** One list row: icon, title, detail and the ↖ button. Hold copies the text. */
    private View suggestion(View icon, String title, String sub, String fill, String copy, Runnable go) {
        Row row;
        if (rowPool.isEmpty()) {
            row = new Row();
        } else {
            row = rowPool.remove(rowPool.size() - 1);
        }
        row.bind(icon, title, sub, fill, copy, go);
        return row.view;
    }

    // Pinterest watcher: if the page has images but the buttons vanished, shows the refresh button.

    private static final String PIN_CHECK = "(function(){if(typeof window.__luneheal!=='function')return 'missing';"
            + "try{return window.__luneheal()>0?'stale':'ok';}catch(e){return 'stale';}})()";

    private int watchTick;

    private final Runnable pinWatch = new Runnable() {
        @Override
        public void run() {
            tickUsage();
            // The scan for empty/sleeping tabs doesn't need to run every 1.5 s: 3 cycles (4.5 s) is enough.
            if (++watchTick % 3 == 0) {
                sweepEmpty();
            }
            if (watchTick % 2 == 0) {
                checkPinterest();
            }
            updateDlDot();
            ui.postDelayed(this, 1500);
        }
    };

    /** Adds up usage time (total and for the open site); saves from time to time. */
    private void tickUsage() {
        long now = android.os.SystemClock.elapsedRealtime();
        long dt = lastTick == 0 ? 0 : Math.min(now - lastTick, 5000);
        lastTick = now;
        if (dt <= 0) {
            return;
        }
        if (cur != null && cur.incognito) {
            return;
        }
        String host = "";
        if (cur != null && cur.url.startsWith("http")) {
            host = cur.pageHost();
            if (host.startsWith("www.")) {
                host = host.substring(4);
            }
        }
        Store.addUse(this, host, dt);
        if (++flushTick >= 20) {
            flushTick = 0;
            Store.flushStats(this);
        }
    }

    /** An empty tab forgotten in the background for longer than this is also closed (never the last one). */
    private static final long EMPTY_LIMIT = 2 * 60 * 1000L;

    /** A tab left aside for longer than this sleeps: loses the WebView (memory) and loads again when opened. */
    private static final long SLEEP_LIMIT = 3 * 60 * 1000L;
    /** How many background tabs can keep their page alive at once; the oldest ones sleep so the device doesn't run out of memory. */
    private static final int LIVE_BACKGROUND = 6;

    private void sweepSleep() {
        long now = android.os.SystemClock.elapsedRealtime();
        int liveN = 0;
        boolean anyOld = false;
        for (Tab t : allTabs()) {
            if (t != cur && t != holding && t.web != null && !t.incognito) {
                liveN++;
                if (now - t.leftAt > SLEEP_LIMIT) {
                    anyOld = true;
                }
            }
        }
        // Most of the time there's nothing to put to sleep: avoids allocating and sorting the list every 1.5 s.
        if (!anyOld && liveN <= LIVE_BACKGROUND) {
            return;
        }
        java.util.List<Tab> live = new java.util.ArrayList<>();
        for (Tab t : allTabs()) {
            if (t != cur && t != holding && t.web != null && !t.incognito) {
                live.add(t);
            }
        }
        // The ones out of sight the longest come first.
        live.sort((a, b) -> Long.compare(a.leftAt, b.leftAt));
        int over = live.size() - LIVE_BACKGROUND;
        for (Tab t : live) {
            boolean tooMany = over > 0 && now - t.leftAt > 20_000L;
            if (tooMany || now - t.leftAt > SLEEP_LIMIT) {
                if (t.sleep() && tooMany) {
                    over--;
                }
            }
        }
    }

    private void sweepEmpty() {
        sweepSleep();
        if (!AUTO_CLOSE_EMPTY) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        for (List<Tab> list : java.util.Arrays.asList(tabs, anonTabs)) {
            if (list.size() < 2) {
                continue;
            }
            // Iterates backwards in place: closing only removes the current index, so no copy of the list every cycle.
            for (int i = list.size() - 1; i >= 0; i--) {
                Tab t = list.get(i);
                boolean empty = isEmpty(t);
                if (!empty) {
                    t.idleSince = 0;
                } else if (t.idleSince == 0) {
                    t.idleSince = now;
                } else if (now - t.idleSince > EMPTY_LIMIT && list.size() > 1 && !(t == cur && address.hasFocus())) {
                    close(t);
                    toast("empty tab? vanish, dammit ✧");
                }
            }
        }
    }

    private void checkPinterest() {
        Tab t = cur;
        if (t == null || t.web == null || t.pinSheet || !Pinterest.isSite(t.pageHost())) {
            badChecks = 0;
            pinOk = 0;
            pinUrl = "";
            refreshBtn.setVisibility(View.GONE);
            return;
        }
        // App in the background, sheet on top or page hidden: doesn't waste bridge/JS for nothing.
        if (isFinishing() || !hasWindowFocus() || !t.web.isShown()) {
            return;
        }
        // New page: goes back to checking closely.
        if (!t.url.equals(pinUrl)) {
            pinUrl = t.url;
            pinOk = 0;
            badChecks = 0;
        }
        // Several checks in a row all came out fine: every 3rd time is enough (the watcher runs every 3 s; 9 s changes nothing).
        if (pinOk >= 3 && watchTick % 3 != 0) {
            return;
        }
        t.web.evaluateJavascript(PIN_CHECK, r -> {
            if (t != cur) {
                return;
            }
            String v = r == null ? "" : r;
            if (v.contains("ok")) {
                badChecks = 0;
                pinOk++;
                refreshBtn.setVisibility(View.GONE);
                return;
            }
            pinOk = 0;
            if (v.contains("missing") && badChecks == 0) {
                // First tries to put the script back on its own.
                badChecks = 1;
                t.pinInjectForce();
            } else if (v.contains("stale") && badChecks == 0) {
                // The buttons vanished: tells the script to look at the page again before asking for a reload.
                badChecks = 1;
                t.web.evaluateJavascript("window.__lunerescan&&window.__lunerescan()", null);
            } else if (++badChecks == 3) {
                // Without flashing the page: zeroes the script's mark and injects it whole again, like on a new page.
                t.web.evaluateJavascript("window.__lunepin=0", null);
                t.pinInjectForce();
            } else if (badChecks >= 6) {
                refreshBtn.setVisibility(View.VISIBLE);
            }
        });
    }

    /** How many checks in a row by the Pinterest watcher came out fine, and at which address. */
    private int pinOk;
    private String pinUrl = "";

    // Scrolling: the bar vanishes when the page goes down and comes back when it goes up.

    /** What vanishes on scroll: bit 1 = address, tabs and favorites; bit 2 = button bar. (It used to be just on/off: "hidebar".) */
    private int hideMode() {
        if (hideModeCache < 0) {
            int v = Store.num(this, "hidemode", -1);
            hideModeCache = v >= 0 ? v : (Store.flag(this, "hidebar", true) ? 1 : 0);
        }
        return hideModeCache;
    }

    /** Back/forward in the tab's history: the load doesn't pull the address bar (it stays as it was; the page doesn't jump). */
    private void historyGo(Tab t, boolean back) {
        if (t == null || t.web == null) {
            return;
        }
        if (back && t.web.canGoBack()) {
            t.historyNav = true;
            t.web.goBack();
        } else if (!back && t.web.canGoForward()) {
            t.historyNav = true;
            t.web.goForward();
        }
    }

    /** When the site switched screens without reloading (pushState/popstate, e.g. X): the scroll the site does right after doesn't move the bars. */
    private long spaNavAt;

    void spaNav() {
        spaNavAt = android.os.SystemClock.uptimeMillis();
    }

    /** Until when scrolling counts as from the finger (during the drag and the coast right after): the rest is the site fixing the screen. */
    private long userScrollAt;

    void touchOnPage(android.view.MotionEvent e) {
        long now = android.os.SystemClock.uptimeMillis();
        int a = e.getActionMasked();
        if (a == android.view.MotionEvent.ACTION_DOWN) {
            userScrollAt = now;
        } else if (a == android.view.MotionEvent.ACTION_MOVE) {
            userScrollAt = now + 300;
        } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
            // Only the coast of a real drag counts as a finger; a short tap (opening a post, closing a photo) doesn't.
            if (userScrollAt > now) {
                userScrollAt = now + 1200;
            }
        }
    }

    void scrolled(Tab t, int y, int dy) {
        if (hideMode() == 0) {
            return;
        }
        if (t != cur || address.hasFocus() || System.currentTimeMillis() - toggledAt < 350) {
            return;
        }
        // Without a recent touch on the page, the scroll is the site's (opening a post on X, going back and restoring position, "go to top"): doesn't touch the bars.
        if (android.os.SystemClock.uptimeMillis() > userScrollAt) {
            scrollAcc = 0;
            return;
        }
        // Right after the site switches screens by itself (opening a post on X, going back), the scroll is it fixing the page, not a finger.
        if (android.os.SystemClock.uptimeMillis() - spaNavAt < 700) {
            scrollAcc = 0;
            return;
        }
        // A big jump at once (a page that came back and restored scroll, or a site that zeroes and hands back the position): not a finger, doesn't touch the bars.
        if (dy > 1500 || dy < -1500) {
            scrollAcc = 0;
            return;
        }
        if ((dy > 0) != (scrollAcc > 0)) {
            scrollAcc = 0;
        }
        scrollAcc += dy;
        if (scrollAcc < -40) {
            showBar();
        } else if (scrollAcc > 70) {
            hideBar();
        }
    }

    private void hideBar() {
        if (barHidden) {
            return;
        }
        barHidden = true;
        toggledAt = System.currentTimeMillis();
        final int mode = hideMode();
        if ((mode & 1) != 0) {
            topWrap.animate().alpha(0f).translationY((addrBottomOn ? 1 : -1) * topWrap.getHeight()).setDuration(110)
                    .withEndAction(() -> {
                        if (barHidden) {
                            topWrap.setVisibility(View.GONE);
                        }
                    });
            // The favorites strip and the tab strip go together.
            quickBar.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                if (barHidden) {
                    quickBar.setVisibility(View.GONE);
                }
            });
            if (strip != null) {
                strip.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                    if (barHidden && strip != null) {
                        strip.setVisibility(View.GONE);
                    }
                });
            }
        }
        if ((mode & 2) != 0 && navBar != null) {
            navBar.animate().alpha(0f).translationY(navBar.getHeight()).setDuration(150).withEndAction(() -> {
                if (barHidden && navBar != null) {
                    navBar.setVisibility(View.GONE);
                }
            });
        }
    }

    private void showBar() {
        scrollAcc = 0;
        if (!barHidden) {
            return;
        }
        barHidden = false;
        toggledAt = System.currentTimeMillis();
        topWrap.setVisibility(View.VISIBLE);
        topWrap.animate().alpha(1f).translationY(0).setDuration(110);
        updateQuick();
        quickBar.animate().alpha(1f).setDuration(110);
        if (strip != null) {
            strip.setVisibility(View.VISIBLE);
            strip.animate().alpha(1f).setDuration(110);
        }
        if (navBar != null) {
            navBar.setVisibility(View.VISIBLE);
            navBar.animate().alpha(1f).translationY(0).setDuration(110);
        }
    }

    // Tabs

    Tab current() {
        return cur;
    }

    Tab newTab(String url, boolean select) {
        return newTab(url, select, false);
    }

    /** New tab in the current tab's session (normal or incognito). */
    Tab newTabHere() {
        return newTabHere(HOME, true);
    }

    Tab newTabHere(String url, boolean select) {
        return newTab(url, select, cur != null && cur.incognito);
    }

    /** Opens in a tab right next to the source tab, in the same session, and goes to it. */
    Tab newTabAfter(Tab from, String url) {
        Tab t = newTab(url, true, from.incognito);
        List<Tab> list = from.incognito ? anonTabs : tabs;
        int at = list.indexOf(from);
        if (at >= 0 && list.remove(t)) {
            list.add(at + 1, t);
            count();
        }
        return t;
    }

    /** The article for the link being fetched for Reader, in a hidden tab behind the page. */
    private Tab fetching;
    private Tab fetchFrom;
    private boolean fetchReady;
    private boolean fetchWanted;

    /**
     * Starts loading the article as soon as the link is held: by the time "Ler" is tapped, it's already at hand.
     * The tab doesn't enter the list or the history, and is discarded if reading isn't asked for.
     */
    private void prefetch(Tab from, String url) {
        dropFetch();
        Tab t = new Tab(this, url, from.incognito);
        t.quiet = true;
        fetching = t;
        fetchFrom = from;
        fetchReady = false;
        fetchWanted = false;
        t.wake();
        // needs a size on screen for the text to be measured; at index 0 it sits covered by the current page
        page.addView(t.web, 0, new FrameLayout.LayoutParams(-1, -1));
        t.web.onResume();
        long start = android.os.SystemClock.elapsedRealtime();
        int[] last = {-1};
        // doesn't wait for the whole page: once the HTML arrived and the text is there, it's already readable
        String probe = "(function(){var a=document.querySelector('[itemprop=articleBody]')||document.querySelector('article')||document.body;"
                + "if(!a||location.href==='about:blank')return 0;var n=0,p=a.querySelectorAll('p');"
                + "for(var i=0;i<p.length;i++)n+=(p[i].textContent||'').length;"
                + "return document.readyState==='loading'?n:-n;})()";
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (fetching != t || t.web == null) {
                    return;
                }
                if (isFinishing() || cur != from) {
                    dropFetch();
                    return;
                }
                Runnable again = this;
                t.web.evaluateJavascript(probe, r -> {
                    if (fetching != t) {
                        return;
                    }
                    int n;
                    try {
                        n = Integer.parseInt(r);
                    } catch (NumberFormatException e) {
                        n = 0;
                    }
                    int size = Math.abs(n);
                    // HTML fully read (negative) with text, or text that stopped growing, or too much time
                    boolean ready = (n <= -900) || (size >= 900 && size == last[0])
                            || android.os.SystemClock.elapsedRealtime() - start > 12_000;
                    last[0] = size;
                    if (!ready) {
                        ui.postDelayed(again, 70);
                        return;
                    }
                    fetchReady = true;
                    if (fetchWanted) {
                        showFetched();
                    }
                });
            }
        });
    }

    private void readNow() {
        if (fetching == null) {
            return;
        }
        fetchWanted = true;
        if (fetchReady) {
            showFetched();
        } else {
            toast("fetching the article…");
        }
    }

    private void showFetched() {
        Tab t = fetching;
        if (t == null || cur != fetchFrom) {
            dropFetch();
            return;
        }
        // fetchWanted stays on: the "card closed" notice arrives later and can't destroy the page right now
        Reader.open(this, t, () -> {
            if (fetching == t) {
                dropFetch();
            }
        });
    }

    private void dropFetch() {
        Tab t = fetching;
        fetching = null;
        if (t != null && t.web != null) {
            page.removeView(t.web);
            t.destroy();
        }
    }

    int normalCount() {
        return tabs.size();
    }

    int anonCount() {
        return anonTabs.size();
    }

    /** Jumps from normal to incognito and back, at the tab each session was on. */
    void switchSession() {
        boolean toAnon = cur == null || !cur.incognito;
        List<Tab> list = toAnon ? anonTabs : tabs;
        Tab last = toAnon ? lastAnon : lastNormal;
        if (!list.isEmpty()) {
            select(list.contains(last) ? last : list.get(list.size() - 1));
        } else if (toAnon) {
            newIncognito();
        } else {
            newTab(HOME, true, false);
        }
    }

    Tab newTab(String url, boolean select, boolean incognito) {
        boolean sameMode = cur == null || cur.incognito == incognito;
        Tab t = new Tab(this, url, incognito);
        List<Tab> list = incognito ? anonTabs : tabs;
        list.add(t);
        if (select || cur == null) {
            select(t);
        } else {
            count();
        }
        if (sameMode && list.size() > 1) {
            // Opened one more tab: the list announces it for a few seconds.
            showTabPop(true);
        }
        return t;
    }

    private static boolean isEmpty(Tab t) {
        // same criterion as the little house in the strip: if it shows the home screen, it's empty
        return t.isHome() || t.url.equals("about:blank");
    }

    private static final String PAUSE_MEDIA_JS = "(function(){document.querySelectorAll('video,audio').forEach(function(x){if(!x.muted&&x.volume>0)x.pause();});})()";

    /**
     * Rebuilds the current tab's thumbnail once the switch has settled: drawing the whole WebView is costly and drops the tap.
     * The tab grid card stays updated (showTabs takes a snapshot before building the cards).
     */
    private final Runnable snapIdle = new Runnable() {
        @Override
        public void run() {
            Tab t = cur;
            if (t == null || t.web == null) {
                return;
            }
            if (isFinishing() || isDestroyed() || !hasWindowFocus()) {
                return;
            }
            if (tabPop != null && tabPop.getVisibility() == View.VISIBLE) {
                return;
            }
            if (t.loading) {
                // Page still loading: tries again shortly so the thumbnail doesn't stay the old one.
                ui.postDelayed(this, 900);
                return;
            }
            t.snapshot();
        }
    };

    private void select(Tab t) {
        Tab prev = cur;
        tabsChanged();
        if (cur != null) {
            cur.leftAt = android.os.SystemClock.elapsedRealtime();
        }
        if (cur != null && cur.web != null) {
            // The thumbnail of the tab being left isn't drawn here anymore: drawing the whole WebView weighed on the tap.
            // It's rebuilt in the background (snapIdle) after the switch settles.
            // Switching tabs silences the one that left: sound only continues when you leave the app.
            // Only sends the pause JavaScript to tabs whose page reported that it played media.
            if (cur != t && cur.played) {
                cur.web.evaluateJavascript(PAUSE_MEDIA_JS, null);
            }
            cur.web.onPause();
        }
        cur = t;
        if (t != null) {
            if (t.incognito) {
                lastAnon = t;
            } else {
                lastNormal = t;
            }
        }
        // Left an empty tab for another: the empty one is no use anymore and is closed on the spot.
        if (AUTO_CLOSE_EMPTY && prev != null && t != null && prev != t && isEmpty(prev)) {
            List<Tab> prevList = prev.incognito ? anonTabs : tabs;
            if (prevList.contains(prev) && prevList.size() > 1) {
                prevList.remove(prev);
                prev.destroy();
                if (prev.incognito && anonTabs.isEmpty()) {
                    endIncognito();
                }
                count();
                toast("empty tab went away ✧");
            }
        }
        removeWeb();
        if (t != null) {
            t.wake();
            page.addView(t.web, 0, new FrameLayout.LayoutParams(-1, -1));
            t.web.onResume();
            if (t.darkStale && t.web != null) {
                t.darkStale = false;
                t.web.reload();
            }
            // Without this, removing the old page drops focus into the address bar and opens the keyboard and suggestions.
            address.clearFocus();
            t.web.requestFocus();
            setAddress(Tab.pretty(t.url));
        } else {
            setAddress("");
        }
        showBar();
        progress.setVisibility(View.GONE);
        count();
        updateBook();
        // Thumbnail of the tab that came in: rebuilt at leisure, once the switch is done.
        ui.removeCallbacks(snapIdle);
        if (t != null) {
            ui.postDelayed(snapIdle, 500);
        }
    }

    /** The tab that holds the sound while the app is off screen. */
    private Tab holding;

    private boolean musicOn() {
        return getSystemService(android.media.AudioManager.class).isMusicActive();
    }

    /** Removes only the current WebView; the reader button stays. */
    private void removeWeb() {
        for (int i = page.getChildCount() - 1; i >= 0; i--) {
            if (page.getChildAt(i) instanceof android.webkit.WebView) {
                page.removeViewAt(i);
            }
        }
    }

    /** The WebView drawing process died (memory or page crash): the current tab reopens in a new instance. */
    void recoverTab(Tab t) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (t == cur && t.web == null) {
            select(t);
            toast("the page crashed and came back on its own");
        }
    }

    /** The book only shows on web pages. */
    /** In place of the profile: the open site's icon. On the home screen and with no icon, the photo. */
    private void updateSiteIcon() {
        if (me == null) {
            return;
        }
        boolean simple = Store.simple(this);
        int profile = Ui.profile(this);
        String host = !simple && cur != null && cur.url != null && cur.url.startsWith("http")
                ? Tab.noWww(cur.pageHost()) : "";
        String key = (simple ? "s" : "n") + "|" + profile + "|" + host;
        if (key.equals(siteIconKey)) {
            return;
        }
        siteIconKey = key;
        if (simple) {
            me.setVisibility(View.GONE);
            return;
        }
        me.setVisibility(View.VISIBLE);
        android.graphics.Bitmap pb = profile >= 0 ? Ui.profileBitmap(this, Ui.PROFILES[profile]) : null;
        if (pb != null) {
            me.setImageBitmap(pb);
        } else if (profile >= 0) {
            me.setImageResource(Ui.PROFILES[profile]);
        } else {
            me.setImageDrawable(null);
        }
        me.setScaleType(ImageView.ScaleType.CENTER_CROP);
        me.setPadding(0, 0, 0, 0);
        me.setBackground(null);
        if (host.isEmpty()) {
            return;
        }
        Favicons.into(this, host, me, () -> {
            if (cur != null && host.equals(Tab.noWww(cur.pageHost()))) {
                me.setScaleType(ImageView.ScaleType.FIT_CENTER);
                me.setBackground(iconTile(Favicons.peek(host)));
                me.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
            }
        });
    }

    private void updateBook() {
        boolean sec = Shield.on(this, Shield.SECURE) && anyIncognito();
        if (sec != secured) {
            secured = sec;
            if (sec) {
                getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
        updateSiteIcon();
        if (navBack != null) {
            boolean b = cur != null && cur.web != null && cur.web.canGoBack();
            boolean f = cur != null && cur.web != null && cur.web.canGoForward();
            float ba = b ? 1f : 0.3f;
            if (navBack.getAlpha() != ba) {
                navBack.setAlpha(ba);
            }
            float fa = f ? 1f : 0.3f;
            if (navFwd.getAlpha() != fa) {
                navFwd.setAlpha(fa);
            }
        }
        if (undoBtn != null) {
            undoBtn.setVisibility(closed.isEmpty() || !Store.flag(this, "top_undo", true) ? View.GONE : View.VISIBLE);
        }
        updateDlDot();
        updateStar();
        updateLock();
        applyBar();
        if (imagesBtn != null) {
            imagesBtn.setVisibility(cur != null && cur.url != null && cur.url.startsWith("http") && Store.flag(this, "top_images", true) ? View.VISIBLE : View.GONE);
        }
        boolean on = cur != null && cur.readable && cur.url.startsWith("http") && custom == null;
        book.setVisibility(on ? View.VISIBLE : View.GONE);
        boolean pin = cur != null && Pinterest.isSite(cur.pageHost()) && custom == null && !cur.pinSheet;
        boolean showDl = pin && cur.rule(SiteRules.PIN_DL);
        dl.setVisibility(showDl ? View.VISIBLE : View.GONE);
        dlBadge.setVisibility(showDl && cur.pinCount > 0 ? View.VISIBLE : View.GONE);
        autoBtn.setVisibility(pin && cur.rule(SiteRules.PIN_AUTO) ? View.VISIBLE : View.GONE);
        searchBtn.setVisibility(pin && cur.rule(SiteRules.PIN_SEARCH) ? View.VISIBLE : View.GONE);
        pinHomeBtn.setVisibility(pin && cur.rule(SiteRules.PIN_HOME) ? View.VISIBLE : View.GONE);
        boolean onBoard = pin && cur.rule(SiteRules.PIN_DL) && Pinterest.boardName(cur.url) != null;
        if (boardBtn != null) {
            boolean gathering = onBoard && cur.pinBoard;
            boolean ready = onBoard && !gathering && cur.pinBoardReady > 0;
            int pct = onBoard ? Math.max(0, Math.min(99, cur.pinBoardProgress)) : 0;
            // Only rebuilds the visuals when something changed: before it created gradient, texts and accessibility on every update.
            String bsig = onBoard ? (gathering ? "g" + pct : ready ? "r" + cur.pinBoardReady : "d") : "n";
            if (!bsig.equals(boardSig)) {
                boardSig = bsig;
                boardBtn.setVisibility(onBoard ? View.VISIBLE : View.GONE);
                boardGlyph.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, gathering ? 11f : 17f);
                boardGlyph.setText(gathering ? pct + "%" : ready ? "✓" : "⇩");
                boardGlyph.setTextColor(gathering ? Ui.BAR : ready ? Ui.HONEY : Ui.TEXT);
                boardBtn.setContentDescription(gathering ? "gathering the board's pins: " + pct + "%"
                        : ready ? cur.pinBoardReady + " pins ready to download" : "download this whole board");
                if (gathering) {
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, Ui.PINK});
                    g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    boardBtn.setBackground(g);
                } else {
                    boardBtn.setBackground(pinFace());
                }
            }
        }
        if (!pin) {
            closePinSearch();
        }
        boolean going = pin && cur.pinAuto && cur.rule(SiteRules.PIN_AUTO);
        String asig = going ? "g" : "n";
        if (!asig.equals(autoSig)) {
            autoSig = asig;
            autoGlyph.setText(going ? "■" : "⇊");
            autoGlyph.setTextColor(going ? Ui.BAR : Ui.TEXT);
            if (going) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, Ui.PINK});
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                autoBtn.setBackground(g);
                if (autoPulse == null) {
                    autoPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(autoBtn,
                            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f),
                            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f));
                    autoPulse.setDuration(650);
                    autoPulse.setRepeatCount(android.animation.ObjectAnimator.INFINITE);
                    autoPulse.setRepeatMode(android.animation.ObjectAnimator.REVERSE);
                    autoPulse.start();
                }
            } else {
                autoBtn.setBackground(pinFace());
                if (autoPulse != null) {
                    autoPulse.cancel();
                    autoPulse = null;
                    autoBtn.setScaleX(1f);
                    autoBtn.setScaleY(1f);
                }
            }
        }
        if (pin && pinCountShown != cur.pinCount) {
            pinCountShown = cur.pinCount;
            dlBadge.setText(String.valueOf(cur.pinCount));
        }
    }

    /** Tabs already closed whose page is still going to be torn down. */
    private final List<Tab> dying = new ArrayList<>();

    /** The incognito profile only wipes itself with no live page: tears down the ones that were queued first. */
    private void endIncognito() {
        for (Tab x : dying) {
            x.destroy();
        }
        dying.clear();
        Incognito.end();
    }

    void close(Tab t) {
        if (t == null) {
            return;
        }
        List<Tab> list = t.incognito ? anonTabs : tabs;
        int i = list.indexOf(t);
        if (i < 0) {
            return;
        }
        list.remove(t);
        if (!t.incognito && t.url.startsWith("http")) {
            closed.push(t.url);
            if (closed.size() > 10) {
                closed.removeLast();
            }
        }
        boolean was = t == cur;
        boolean anon = t.incognito;
        if (anon && anonTabs.isEmpty()) {
            // the last incognito one: the profile only wipes itself with no live page, so here it can't be delayed
            t.destroy();
            endIncognito();
        } else {
            // tearing down the page freezes the screen for a moment: silences it now and destroys it after the tabs redraw
            if (t.web != null) {
                t.web.stopLoading();
                t.web.evaluateJavascript("(function(){document.querySelectorAll('video,audio').forEach(function(x){x.pause();});})()", null);
                t.web.onPause();
            }
            dying.add(t);
            ui.postDelayed(() -> {
                if (dying.remove(t)) {
                    t.destroy();
                }
            }, 250);
        }
        if (was) {
            removeWeb();
            cur = null;
            if (!list.isEmpty()) {
                select(list.get(Math.min(i, list.size() - 1)));
            } else if (anon) {
                // Closed the last incognito one: goes back to the previous normal tab.
                if (lastNormal != null && tabs.contains(lastNormal)) {
                    select(lastNormal);
                } else if (!tabs.isEmpty()) {
                    select(tabs.get(0));
                } else {
                    newTab(HOME, true);
                }
            } else {
                newTab(HOME, true);
            }
        } else if (!anon && list.isEmpty()) {
            // Leaves a normal one ready in the background while the incognito session is up front.
            newTab(HOME, false);
        }
        count();
    }

    /** Closes every tab in the visible session except the current one (the ✕ button at the end of the tab strip). */
    void closeOthers() {
        Tab keep = cur;
        if (keep == null) {
            return;
        }
        List<Tab> list = keep.incognito ? anonTabs : tabs;
        java.util.ArrayList<Tab> others = new java.util.ArrayList<>(list);
        others.remove(keep);
        if (others.isEmpty()) {
            return;
        }
        for (Tab t : others) {
            close(t);
        }
        toast("other tabs closed ✧");
    }

    /** The tabs of the visible session: the normal ones or only the incognito ones, never mixed. */
    List<Tab> tabList() {
        return cur != null && cur.incognito ? anonTabs : tabs;
    }

    /** All live tabs, from both sessions. */
    private List<Tab> allTabs() {
        if (anonTabs.isEmpty()) {
            return tabs;
        }
        List<Tab> all = new ArrayList<>(tabs.size() + anonTabs.size());
        all.addAll(tabs);
        all.addAll(anonTabs);
        return all;
    }

    void pickTab(Tab t) {
        if (t != null && t != cur && (t.incognito ? anonTabs : tabs).contains(t)) {
            select(t);
        }
    }

    /** Switches by dragging (bar and strip): changes right away and the new page slides in, very briefly. */
    void swipeTab(int dir) {
        Tab before = cur;
        stepTab(dir);
        if (cur == before) {
            return;
        }
        // always starts from zero and ends in place, even with one drag on top of another
        page.animate().cancel();
        page.setTranslationX(dir * page.getWidth() * 0.22f);
        page.setAlpha(0.4f);
        page.animate().translationX(0f).alpha(1f).setDuration(130).withLayer()
                .setInterpolator(DECEL18);
    }

    /** Moves to the neighboring tab (+1 next, -1 previous). */
    void stepTab(int dir) {
        List<Tab> live = tabList();
        int i = live.indexOf(cur) + dir;
        if (cur != null && i >= 0 && i < live.size()) {
            select(live.get(i));
        }
    }

    /** Shows the tab list over the page; on its own, it vanishes after a few seconds. */
    private void showTabPop(boolean auto) {
        if (tabPop == null || tabList == null) {
            return;
        }
        if (tabPop.getVisibility() == View.VISIBLE) {
            return;
        }
        ui.removeCallbacks(hideTabPop);
        tabList.refresh();
        if (tabPop.getVisibility() != View.VISIBLE) {
            count.setText("+");
            tabPop.setVisibility(View.VISIBLE);
            tabPop.setAlpha(0f);
            tabList.setTranslationY(Ui.dp(this, 24));
            tabPop.animate().alpha(1f).setDuration(160);
            tabList.animate().translationY(0).setDuration(200).setInterpolator(DECEL2);
        }
        if (auto) {
            ui.postDelayed(hideTabPop, 3500);
        }
    }

    /** Picked a tab from the list: it did its job and vanishes. */
    void tabPopDone() {
        hideTabPop(true);
    }

    private void hideTabPop(boolean animate) {
        if (tabPop == null || tabPop.getVisibility() != View.VISIBLE) {
            return;
        }
        ui.removeCallbacks(hideTabPop);
        count.setText(String.valueOf(Math.max(1, tabList().size())));
        if (animate) {
            tabPop.animate().alpha(0f).setDuration(140).withEndAction(() -> tabPop.setVisibility(View.GONE));
        } else {
            tabPop.animate().cancel();
            tabPop.setVisibility(View.GONE);
        }
    }

    private void refreshStrip() {
        // The floating list only redraws when it's open: hidden, nobody sees the rows recreated on every title.
        if (tabList != null && tabPop != null && tabPop.getVisibility() == View.VISIBLE) {
            tabList.refresh();
        }
        if (strip != null) {
            strip.refresh();
        }
    }

    int tabCount() {
        return Math.max(1, tabList().size());
    }

    private void count() {
        int n = Math.max(1, tabList().size());
        String want = tabPop != null && tabPop.getVisibility() == View.VISIBLE ? "+" : String.valueOf(n);
        if (!want.contentEquals(count.getText())) {
            count.setText(want);
        }
        refreshStrip();
    }

    /** "Gave up": goes back to the previous page, or closes the tab, or lands on the home page. */
    /** Clean link, if the person left it on. */
    private long pinNoAddrUntil;

    private void closePinSearch() {
        if (pinSearchView != null) {
            page.removeView(pinSearchView);
            pinSearchView = null;
            closeKeyboard();
        }
    }

    /** Floating field: type, hit the keyboard button and the search opens straight away. */
    /** The face of the side buttons: dark gradient glass with a thin rim in the theme color. */
    private android.graphics.drawable.GradientDrawable pinFace() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.a(mix(Ui.BAR, Ui.ACCENT, 0.35f), 0xC8), Ui.a(Ui.BAR, 0xB0)});
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.a(Ui.HONEY, 0x99));
        return g;
    }

    private static final int[] PIN_SIZES = {26, 30, 34, 38};
    private static final String[] PIN_SIZE_NAMES = {"mini", "small", "medium", "large"};

    private int pinSize() {
        return Math.max(0, Math.min(PIN_SIZES.length - 1, Store.num(this, "pin_size", 1)));
    }

    /** The Pinterest side buttons, at the size picked in the lock, stacked with no gap left over. */
    private void sizePinButtons() {
        if (dl == null || autoBtn == null || searchBtn == null || pinHomeBtn == null || boardBtn == null) {
            return;
        }
        int size = PIN_SIZES[pinSize()];
        // bottom to top: download (in the middle), scroll, house, search and the whole board
        FrameLayout[] stack = {dl, autoBtn, pinHomeBtn, searchBtn, boardBtn};
        for (int i = 0; i < stack.length; i++) {
            android.view.ViewGroup.LayoutParams lp = stack[i].getLayoutParams();
            lp.width = Ui.dp(this, size);
            lp.height = Ui.dp(this, size);
            stack[i].setLayoutParams(lp);
            stack[i].setTranslationY(-i * Ui.dp(this, size + 6));
            // the drawing follows along (the pin count stays as is)
            for (int c = 0; c < stack[i].getChildCount(); c++) {
                View child = stack[i].getChildAt(c);
                if (child != dlBadge) {
                    child.setScaleX(size / 38f);
                    child.setScaleY(size / 38f);
                }
            }
        }
    }

    /** Next to the "pinterest" title, just a symbol: the dot the size of the buttons. Tap and pick in the wheel. */
    private void pinSizeChip(LinearLayout head) {
        FrameLayout chip = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable ring = Ui.round(Ui.a(Ui.ACCENT, 0x16), Ui.dp(this, 14));
        ring.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.ACCENT, 0x70));
        chip.setBackground(ring);
        View dot = new View(this);
        dot.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 10)));
        chip.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8), Gravity.CENTER));
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int at = pinSize();
            // the inner dot grows with the picked size
            int d = Ui.dp(this, 6 + at * 4);
            dot.setLayoutParams(new FrameLayout.LayoutParams(d, d, Gravity.CENTER));
            chip.setContentDescription("button size: " + PIN_SIZE_NAMES[at]);
            chip.setOnClickListener(v -> glassWheel(Icons.GRID, "button size", PIN_SIZE_NAMES, null, at, i -> {
                Store.setNum(this, "pin_size", i);
                sizePinButtons();
                paint[0].run();
            }));
        };
        paint[0].run();
        Ui.press(chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28));
        lp.leftMargin = 0;
        lp.rightMargin = Ui.dp(this, 10);
        head.addView(chip, 2, lp);
    }

    private void pinSearch() {
        if (cur == null || cur.web == null || pinSearchView != null) {
            return;
        }
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0x88000000);
        wrap.setOnClickListener(v -> closePinSearch());
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Ui.ombre(Ui.dp(this, 28), Ui.dp(this, 2)));
        pill.setElevation(Ui.dp(this, 14));
        pill.setClickable(true);
        pill.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
        pill.addView(new Icons(this, Icons.FIND, Ui.BLUSH), new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        EditText et = new EditText(this);
        et.setSingleLine();
        et.setHint("search pinterest…");
        et.setHintTextColor(Ui.a(Ui.BLUSH, 0x99));
        et.setTextColor(Ui.TEXT);
        et.setTextSize(16);
        et.setBackground(null);
        et.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        pill.addView(et, new LinearLayout.LayoutParams(0, -1, 1f));
        Runnable go = () -> {
            String q = et.getText().toString().trim();
            if (q.isEmpty()) {
                return;
            }
            pinNoAddrUntil = System.currentTimeMillis() + 3000;
            closePinSearch();
            address.clearFocus();
            Tab t = cur;
            if (t != null && t.web != null) {
                String target = "https://www.pinterest.com/search/pins/?q=" + Uri.encode(q) + "&rs=typed";
                t.pinBlurUntil = System.currentTimeMillis() + 20000;
                t.pinSearchUrl = target;
                t.pinRetry = 0;
                t.web.requestFocus();
                // Waits for Enter to be released: the "release" fell through to the page and opened its searches.
                ui.postDelayed(() -> {
                    if (t.web != null) {
                        t.web.loadUrl(target);
                    }
                }, 250);
            }
        };
        // The keyboard sends Enter twice (press and release): this field swallows both.
        et.setOnKeyListener((v, code, ev) -> {
            if (code == android.view.KeyEvent.KEYCODE_ENTER) {
                if (ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                    go.run();
                }
                return true;
            }
            return false;
        });
        et.setOnEditorActionListener((v, id, e) -> {
            if (e == null || e.getAction() == android.view.KeyEvent.ACTION_UP) {
                go.run();
            }
            return true;
        });
        TextView btn = Ui.label(this, "go ✧", 14, Ui.BAR);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
        g.setCornerRadius(Ui.dp(this, 20));
        btn.setBackground(g);
        btn.setOnClickListener(v -> go.run());
        Ui.press(btn);
        pill.addView(btn, new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 40)));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 54), Gravity.TOP);
        pp.setMargins(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), 0);
        wrap.addView(pill, pp);
        page.addView(wrap, new FrameLayout.LayoutParams(-1, -1));
        pinSearchView = wrap;
        pill.setAlpha(0f);
        pill.setTranslationY(-Ui.dp(this, 16));
        pill.animate().alpha(1f).translationY(0).setDuration(200);
        et.requestFocus();
        et.postDelayed(() -> getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(et, 0), 120);
    }

    private void pinAction(String fn) {
        pinAction(fn, "");
    }

    private void pinAction(String fn, String arg) {
        if (cur == null || cur.web == null) {
            return;
        }
        // One trip only to the WebView: if the script is already on the page, opens right away; if not (Pinterest internal navigation) puts it in and opens.
        android.webkit.WebView w = cur.web;
        w.evaluateJavascript("(function(){if(typeof window." + fn + "==='function'){window." + fn + "(" + org.json.JSONObject.quote(arg) + ");return 1;}return 0;})()", r -> {
            if (r == null || !r.contains("1")) {
                w.evaluateJavascript(Pinterest.JS, x -> w.evaluateJavascript("window." + fn + "&&window." + fn + "(" + org.json.JSONObject.quote(arg) + ")", null));
            }
        });
    }

    String tidy(String u) {
        return Store.flag(this, "clean", true) ? LinkCleaner.clean(u) : u;
    }

    String currentUrl() {
        return cur == null ? "" : cur.url;
    }

    String currentTitle() {
        return cur == null || cur.title == null || cur.title.isEmpty() ? Tab.pretty(currentUrl()) : cur.title;
    }

    /** Opens an address from the library in the current tab (or a new one, if there's no tab). */
    Tab currentTab() {
        return cur;
    }

    void openUrl(String url) {
        go(url);
    }

    /** A scrollable row of thumbnails; the picked one gets an outline. */
    /** What vanishes on scrolling the page, in cards: nothing, address and tabs, buttons, or everything. */
    private static final String[] TOP_KEYS = {"reload", "undo", "star", "qr", "images", "downloads"};

    /** Applies the top buttons enabled in settings right away, without rebuilding the screen. */
    private void applyTopButtons() {
        if (topBtnViews == null) {
            return;
        }
        boolean web = cur != null && cur.url != null && cur.url.startsWith("http");
        for (int i = 0; i < topBtnViews.length; i++) {
            boolean on = Store.flag(this, "top_" + TOP_KEYS[i], true);
            boolean show = on;
            if (i == 1) {
                show = on && !closed.isEmpty();
            } else if (i == 4) {
                show = on && web;
            }
            topBtnViews[i].setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    /** One round button per top bar item: lit it shows up, dark it vanishes from the bar. */
    private View topButtonsRow() {
        String[] names = {"reload", "reopen tab", "favorite", "read QR", "images", "downloads"};
        int[] icons = {BrowserIcon.RELOAD, BrowserIcon.UNDO, BrowserIcon.STAR, BrowserIcon.QR, BrowserIcon.IMAGES, BrowserIcon.DOWNLOAD};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 12));
        LinearLayout row = new LinearLayout(this);
        FrameLayout[] cells = new FrameLayout[TOP_KEYS.length];
        FrameLayout last = new FrameLayout(this);
        TextView all = Ui.label(this, "✕", 18, Ui.HONEY);
        all.setGravity(Gravity.CENTER);
        last.addView(all, new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 42), Gravity.CENTER));
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            for (int i = 0; i < TOP_KEYS.length; i++) {
                boolean on = Store.flag(this, "top_" + TOP_KEYS[i], true);
                FrameLayout cell = cells[i];
                cell.removeAllViews();
                FrameLayout dot = new FrameLayout(this);
                dot.setBackground(Ui.round(on ? Ui.a(Ui.HONEY, 0x4D) : Ui.a(Ui.TEXT, 0x10), Ui.dp(this, 21)));
                BrowserIcon icon = new BrowserIcon(this, icons[i], Ui.a(Ui.TEXT, on ? 0xF0 : 0x50));
                icon.setThin();
                dot.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
                cell.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.CENTER));
                cell.setContentDescription(names[i] + (on ? ", shown" : ", hidden"));
            }
            boolean every = true;
            for (String k : TOP_KEYS) {
                every &= Store.flag(this, "top_" + k, true);
            }
            all.setText(every ? "✕" : "⟲");
            last.setContentDescription(every ? "remove all buttons" : "put all buttons back");
        };
        for (int i = 0; i < TOP_KEYS.length; i++) {
            final int idx = i;
            FrameLayout cell = new FrameLayout(this);
            cells[i] = cell;
            cell.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                Store.setFlag(this, "top_" + TOP_KEYS[idx], !Store.flag(this, "top_" + TOP_KEYS[idx], true));
                paint[0].run();
                applyTopButtons();
            });
            Ui.press(cell);
            row.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        }
        last.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            boolean every = true;
            for (String k : TOP_KEYS) {
                every &= Store.flag(this, "top_" + k, true);
            }
            for (String k : TOP_KEYS) {
                Store.setFlag(this, "top_" + k, !every);
            }
            paint[0].run();
            applyTopButtons();
        });
        Ui.press(last);
        row.addView(last, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 46)));
        box.addView(row);
        paint[0].run();
        return box;
    }

    private View hideRow() {
        boolean nav = Store.flag(this, "navbar", true);
        boolean addrBottom = Store.flag(this, "addrbottom", false);
        // without the button bar there are only "nothing" and "address and tabs"
        int count = nav ? 4 : 2;
        int at = nav ? hideMode() : hideMode() & 1;
        String[] titles = {"nothing hides", "address and tabs", "just the buttons", "everything hides"};
        String[] notes = {"everything stays on screen", "hides on scroll", "hides on scroll", "the page takes the screen"};
        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
        mark.addView(new Icons(this, Icons.EYE, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        LinearLayout row = pickRow(mark, "when scrolling the page", titles[at]);
        slideRow(row, valueOf(row), java.util.Arrays.copyOf(titles, count), at, i -> {
            Store.setNum(this, "hidemode", i);
            hideModeCache = -1;
            showBar();
        });
        row.setOnClickListener(v -> {
            View[] screens = new View[count];
            for (int i = 0; i < count; i++) {
                LayoutCard card = new LayoutCard(this, addrBottom, nav);
                card.hiding((i & 1) != 0, (i & 2) != 0);
                screens[i] = card;
            }
            glassCards("when scrolling the page", java.util.Arrays.copyOf(titles, count), notes, screens, at, i -> {
                Store.setNum(this, "hidemode", i);
                hideModeCache = -1;
                showBar();
            });
        });
        return row;
    }

    /** Four screen arrangements, drawn in miniature: pick by looking (address on top or bottom, with or without the button bar). */
    /** An enlarged screen thumbnail: drawn at its size and stretched in the stroke, without blurring. */
    private android.graphics.drawable.Drawable screenDrawing(View view, float zoom) {
        int w = Ui.dp(this, 58);
        int h = Ui.dp(this, 96);
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(Math.round(w * zoom), Math.round(h * zoom), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
        canvas.scale(zoom, zoom);
        view.draw(canvas);
        return new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
    }

    /** Photo from the last carousel, and whether the next one is the same one reopening. */
    private int cardsPhoto;
    private boolean cardsAgain;

    /**
     * Choice with big screens, sliding sideways. The middle one is the marked one: where you stop counts, and the panel stays open;
     * tapping one on the side brings it to the middle, tapping the middle one (or outside) closes.
     */
    private void glassCards(String title, String[] titles, String[] notes, View[] screens, int current,
            java.util.function.IntConsumer pick) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int r = Ui.dp(this, 36);
        int wide = Ui.dp(this, 320);
        int slot = Ui.dp(this, 148);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF000000 | mix(Ui.glassTop(), Ui.ACCENT, 0.14f), 0xFF000000 | Ui.glassBottom()});
        glass.setCornerRadius(r);
        glass.setStroke(Ui.dp(this, 1), 0x30FFFFFF);
        card.setBackground(glass);
        Ui.clip(card, r);
        card.setClickable(true);

        // the photo, darkening down to the title
        FrameLayout hero = new FrameLayout(this);
        boolean again = cardsAgain;
        cardsAgain = false;
        if (!again) {
            cardsPhoto = Ui.PHOTOS.length == 0 ? 0 : new java.util.Random().nextInt(Ui.PHOTOS.length);
        }
        hero.setBackground(Ui.backdrop(this, Ui.photoAt(cardsPhoto), 0));
        TextView head = Ui.label(this, title, 21, 0xFFFFFFFF);
        head.setTypeface(Ui.serifBold());
        head.setShadowLayer(Ui.dp(this, 8), 0, Ui.dp(this, 1), 0xFF000000);
        hero.addView(head, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        head.setPadding(0, 0, 0, Ui.dp(this, 6));
        card.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 92)));

        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout line = new LinearLayout(this);
        line.setClipChildren(false);
        line.setPadding((wide - slot) / 2, 0, (wide - slot) / 2, 0);
        // endless: the same screens repeated, starting at the middle copy
        int n = screens.length;
        int copies = 15;
        FrameLayout[] frames = new FrameLayout[n * copies];
        int start = n * (copies / 2) + Math.max(0, current);
        android.graphics.drawable.Drawable[] drawings = new android.graphics.drawable.Drawable[n];
        for (int i = 0; i < n; i++) {
            drawings[i] = screenDrawing(screens[i], 2.0f);
        }
        for (int i = 0; i < frames.length; i++) {
            final int k = i;
            FrameLayout cell = new FrameLayout(this);
            FrameLayout frame = new FrameLayout(this);
            ImageView image = new ImageView(this);
            image.setImageDrawable(drawings[i % n].getConstantState().newDrawable());
            image.setContentDescription(titles[i % n]);
            frame.addView(image, new FrameLayout.LayoutParams(Ui.dp(this, 116), Ui.dp(this, 192), Gravity.CENTER));
            cell.addView(frame, new FrameLayout.LayoutParams(Ui.dp(this, 132), Ui.dp(this, 208), Gravity.CENTER));
            frames[i] = frame;
            cell.setOnClickListener(v -> {
                if (Math.abs(strip.getScrollX() - k * slot) > 2) {
                    strip.smoothScrollTo(k * slot, 0);
                    return;
                }
                d.dismiss();
                if (k % n != current) {
                    pick.accept(k % n);
                    cardsAgain = true;
                    glassCards(title, titles, notes, screens, k % n, pick);
                }
            });
            line.addView(cell, new LinearLayout.LayoutParams(slot, Ui.dp(this, 224)));
        }
        strip.addView(line);
        card.addView(strip, new LinearLayout.LayoutParams(-1, -2));

        TextView name = Ui.label(this, "", 18, 0xFFFFFFFF);
        name.setTypeface(Ui.medium());
        card.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView note = Ui.label(this, "", 13, 0x99FFFFFF);
        card.addView(note, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 18));
        View[] dot = new View[n];
        for (int i = 0; i < dot.length; i++) {
            dot[i] = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 6), Ui.dp(this, 6));
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            dots.addView(dot[i], lp);
        }
        card.addView(dots, new LinearLayout.LayoutParams(-1, -2));

        final float[] lastFar = new float[frames.length];
        java.util.Arrays.fill(lastFar, -1f);
        final int ringRadius = Ui.dp(this, 22);
        final int ringStroke = Ui.dp(this, 2);
        int[] middle = {-1};
        Runnable paint = () -> {
            float at = strip.getScrollX() / (float) slot;
            // Frames already at the far scale/alpha keep them: only the ones around the middle change while sliding.
            for (int i = 0; i < frames.length; i++) {
                float far = Math.min(1f, Math.abs(i - at));
                if (far == lastFar[i]) {
                    continue;
                }
                lastFar[i] = far;
                frames[i].setScaleX(1f - 0.18f * far);
                frames[i].setScaleY(1f - 0.18f * far);
                frames[i].setAlpha(1f - 0.6f * far);
            }
            int near = Math.max(0, Math.min(frames.length - 1, Math.round(at)));
            if (near == middle[0]) {
                return;
            }
            int prev = middle[0];
            if (prev >= 0) {
                strip.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
            middle[0] = near;
            name.setText(titles[near % n]);
            note.setText(notes[near % n]);
            if (prev < 0) {
                for (int i = 0; i < frames.length; i++) {
                    android.graphics.drawable.GradientDrawable ring = Ui.round(i == near ? Ui.a(Ui.HONEY, 0x26) : Color.TRANSPARENT, ringRadius);
                    if (i == near) {
                        ring.setStroke(ringStroke, Ui.HONEY);
                    }
                    frames[i].setBackground(ring);
                }
                for (int i = 0; i < n; i++) {
                    boolean on = i == near % n;
                    dot[i].setBackground(Ui.round(on ? Ui.HONEY : 0x40FFFFFF, Ui.dp(this, 3)));
                    dot[i].getLayoutParams().width = Ui.dp(this, on ? 18 : 6);
                    dot[i].requestLayout();
                }
            } else {
                // Only the old middle (loses the ring) and the new one (gains it) change.
                for (int k = 0; k < 2; k++) {
                    int idx = k == 0 ? prev : near;
                    android.graphics.drawable.GradientDrawable ring = Ui.round(idx == near ? Ui.a(Ui.HONEY, 0x26) : Color.TRANSPARENT, ringRadius);
                    if (idx == near) {
                        ring.setStroke(ringStroke, Ui.HONEY);
                    }
                    frames[idx].setBackground(ring);
                }
                for (int k = 0; k < 2; k++) {
                    int di = (k == 0 ? prev : near) % n;
                    boolean on = di == near % n;
                    dot[di].setBackground(Ui.round(on ? Ui.HONEY : 0x40FFFFFF, Ui.dp(this, 3)));
                    dot[di].getLayoutParams().width = Ui.dp(this, on ? 18 : 6);
                    dot[di].requestLayout();
                }
            }
        };

        // stopped sliding: snaps to the middle and, if it changed, it counts
        boolean[] touching = {false};
        int[] last = {-1};
        Runnable[] settle = new Runnable[1];
        settle[0] = () -> {
            if (touching[0] || !d.isShowing()) {
                return;
            }
            int x = strip.getScrollX();
            if (x != last[0]) {
                last[0] = x;
                strip.postDelayed(settle[0], 60);
                return;
            }
            int near = Math.max(0, Math.min(frames.length - 1, Math.round(x / (float) slot)));
            if (Math.abs(x - near * slot) > 2) {
                strip.smoothScrollTo(near * slot, 0);
                strip.postDelayed(settle[0], 60);
            } else if (near % n == current) {
                // stopped on the one that already counts: goes back to the middle copy, without anyone seeing
                if (near != start) {
                    strip.scrollTo(start * slot, 0);
                }
            } else if (near != start) {
                // a moment to see the picked one in the middle before closing
                strip.postDelayed(() -> {
                    if (d.isShowing() && !touching[0] && strip.getScrollX() == x) {
                        d.dismiss();
                        pick.accept(near % n);
                        cardsAgain = true;
                        glassCards(title, titles, notes, screens, near % n, pick);
                    }
                }, 220);
            }
        };
        strip.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            touching[0] = action != android.view.MotionEvent.ACTION_UP && action != android.view.MotionEvent.ACTION_CANCEL;
            strip.removeCallbacks(settle[0]);
            if (!touching[0]) {
                last[0] = -1;
                strip.postDelayed(settle[0], 60);
            }
            return false;
        });
        strip.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            paint.run();
            strip.removeCallbacks(settle[0]);
            if (!touching[0]) {
                strip.postDelayed(settle[0], 60);
            }
        });

        root.addView(card, new FrameLayout.LayoutParams(wide, -2, Gravity.CENTER));
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.72f);
        d.show();
        strip.post(() -> {
            strip.scrollTo(start * slot, 0);
            paint.run();
        });
        if (again) {
            return;
        }
        card.setAlpha(0f);
        card.setTranslationY(Ui.dp(this, 28));
        card.animate().alpha(1f).translationY(0).setDuration(140)
                .setInterpolator(DECEL1).start();
    }

    /** The two ready-made layouts; to build another there's "build your own screen". */
    private View layoutRow() {
        String[] names = {"default", "top only"};
        // with the buttons in their own bar is the default; without it, everything moves up to the address
        int at = Store.flag(this, "navbar", true) ? 0 : 1;
        boolean custom = Store.flag(this, "addrbottom", false);
        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
        mark.addView(new Icons(this, Icons.GRID, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        LinearLayout row = pickRow(mark, "layout", custom ? "your own way" : names[at]);
        // a hand-built layout is neither of the two: -1 lets you pick either
        slideRow(row, valueOf(row), names, custom ? -1 : at, i -> {
            Store.setFlag(this, "addrbottom", false);
            Store.setFlag(this, "navbar", i == 0);
            reskin(false);
        });
        row.setOnClickListener(v -> glassCards("layout", names, new String[]{"buttons at the bottom", "everything at the address"},
                new View[]{new LayoutCard(this, false, true), new LayoutCard(this, false, false)}, custom ? -1 : at, i -> {
                    Store.setFlag(this, "addrbottom", false);
                    Store.setFlag(this, "navbar", i == 0);
                    reskin(false);
                }));
        return row;
    }

    private View stylePicker(boolean favs, String[] names, int selected, java.util.function.IntConsumer pick) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
            boolean on = i == selected;
            android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(sectionColor, 0x33) : Ui.a(Ui.PANEL, 0x22), Ui.dp(this, 14));
            g.setStroke(Ui.dp(this, on ? 2 : 1), on ? sectionColor : Ui.a(Ui.TEXT, 0x22));
            cell.setBackground(g);
            cell.addView(new StyleMock(this, favs, favs ? i : 1), new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 40)));
            TextView t = Ui.label(this, names[i], 11, Ui.TEXT);
            t.setTypeface(Ui.medium());
            t.setPadding(0, Ui.dp(this, 3), 0, 0);
            cell.addView(t);
            cell.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                if (idx != selected) {
                    pick.accept(idx);
                }
            });
            Ui.press(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            row.addView(cell, lp);
        }
        hs.addView(row);
        return hs;
    }

    private boolean noticePreviewing;

    /** The download notice format, inside settings: a live stage, the thumbnails and how long it stays. */
    private void noticePicker(LinearLayout box) {
        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0, 200));
        Ui.clip(stage, Ui.dp(this, 18));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 150));
        sp.setMargins(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), 0);
        box.addView(stage, sp);
        TextView[] chips = new TextView[5];
        Runnable[] mark = new Runnable[1];
        int at = DownloadNotice.look(this);
        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
        badge.addView(new Icons(this, Icons.DOWNLOAD, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        LinearLayout look = pickRow(badge, "notice style", DownloadNotice.LOOKS[at]);
        look.setOnClickListener(v -> glassCards("download notice", DownloadNotice.LOOKS,
                new String[]{"one line: percent and a thin progress line", "aurora ribbons that brighten as it downloads", "futuristic neon panel", "glass panels and a segmented progress", "a moon that fills as it downloads",
                        "a sitting cat; a paw slides along the bar", "a small moon orbiting over the picture", "an eclipse that reveals the light"},
                new View[]{new NoticeCard(this, 0), new NoticeCard(this, 1), new NoticeCard(this, 2), new NoticeCard(this, 3), new NoticeCard(this, 4),
                        new NoticeCard(this, 5), new NoticeCard(this, 6), new NoticeCard(this, 7)}, at, i -> {
                    Store.setNum(this, "dl_tag8", i);
                    valueOf(look).setText(DownloadNotice.LOOKS[i]);
                    if (mark[0] != null) {
                        mark[0].run();
                    }
                }));
        slideRow(look, valueOf(look), DownloadNotice.LOOKS, at, i -> {
            Store.setNum(this, "dl_tag8", i);
            valueOf(look).setText(DownloadNotice.LOOKS[i]);
            if (mark[0] != null) {
                mark[0].run();
            }
        });
        // tapping the badge icon cycles to the next notice style (the row itself still opens the picker)
        badge.setClickable(true);
        badge.setContentDescription("Next notice style");
        badge.setOnClickListener(v -> {
            int nxt = (DownloadNotice.look(this) + 1) % DownloadNotice.LOOKS.length;
            Store.setNum(this, "dl_tag8", nxt);
            valueOf(look).setText(DownloadNotice.LOOKS[nxt]);
            if (mark[0] != null) {
                mark[0].run();
            }
            slideRow(look, valueOf(look), DownloadNotice.LOOKS, nxt, i -> {
                Store.setNum(this, "dl_tag8", i);
                valueOf(look).setText(DownloadNotice.LOOKS[i]);
                if (mark[0] != null) {
                    mark[0].run();
                }
            });
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        });
        Ui.press(badge);
        box.addView(look);
        TextView how = Ui.label(this, "how long it stays on screen", 12, Ui.DIM);
        how.setGravity(Gravity.START);
        how.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), 0, Ui.dp(this, 6));
        box.addView(how);
        String[] stays = {"3 sec", "5 sec", "10 sec", "Until done", "Always"};
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 10));
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            TextView c = Ui.label(this, stays[i], 12, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setOnClickListener(v -> {
                Store.noticeStay(this, idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                mark[0].run();
            });
            Ui.press(c);
            chips[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 36), 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 6);
            chipRow.addView(c, lp);
        }
        box.addView(chipRow);
        mark[0] = () -> {
            for (int i = 0; i < 5; i++) {
                boolean on = i == Store.noticeStay(this);
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? sectionColor : Ui.a(Ui.PANEL, 0x55), Ui.dp(this, 18));
                chips[i].setBackground(g);
                chips[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
            noticePreviewing = true;
            DownloadNotice.preview(this, stage);
        };
        stage.post(mark[0]);
    }

    /** The chosen search engine; whoever had Brave (it was the 4th) keeps Brave, the rest falls back to Google. */
    private int engineIndex() {
        if (!Store.flag(this, "engine2", false)) {
            int old = Store.num(this, "engine", 0);
            Store.setNum(this, "engine", old == 1 ? 1 : old == 3 ? 2 : 0);
            Store.setFlag(this, "engine2", true);
        }
        return Math.max(0, Math.min(ENGINE_URLS.length - 1, Store.num(this, "engine", 0)));
    }

    /** A favorite's site, even when the address was saved without https:// or is from inside the app. */
    private static String favHost(String url) {
        String h = Tab.host(url);
        if (h.isEmpty()) {
            String x = url == null ? "" : stripScheme(url.trim());
            int cut = x.length();
            for (char ch : new char[]{'/', '?', '#', ':'}) {
                int k = x.indexOf(ch);
                if (k >= 0) {
                    cut = Math.min(cut, k);
                }
            }
            h = x.substring(0, cut).toLowerCase(java.util.Locale.ROOT);
        }
        return Tab.noWww(h);
    }

    /** 0 mini (very small icons), 1 capsule (all together in a single pill). */
    private int favLook() {
        return Math.max(0, Math.min(StyleMock.FAVS.length - 1, Store.num(this, "favlook", 1)));
    }

    private int quickH() {
        return favLook() == 0 ? 28 : 32;
    }

    private int quickFavVer = -1;
    private java.util.List<String[]> quickFavCache;
    private String quickFavSig = "";

    /** Only what really is a favorite: http(s) site with an address, without repeating the same address. */
    private java.util.List<String[]> quickFavs() {
        int ver = Store.favVersion();
        if (quickFavCache != null && quickFavVer == ver) {
            return quickFavCache;
        }
        java.util.List<String[]> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String[] f : Store.favs(this)) {
            String u = f[0] == null ? "" : f[0].trim();
            String fh = favHost(u);
            // one icon per site: pages of the same site became repeated identical icons
            if (!u.startsWith("http") || fh.isEmpty() || !seen.add(fh)) {
                continue;
            }
            out.add(new String[]{u, f[1] == null ? "" : f[1].trim()});
        }
        StringBuilder sb = new StringBuilder();
        for (String[] f : out) {
            sb.append(f[0]).append('|').append(f[1]).append('|');
        }
        quickFavSig = sb.toString();
        quickFavVer = ver;
        quickFavCache = out;
        return out;
    }

    /** Puts in the twenty initial favorites (used on the first launch and in the welcome option). */
    private void seedFavs() {
        for (String one : SEED_FAVS) {
            String[] a = one.split("\\|", 2);
            Store.favAdd(this, "https://" + a[0] + "/", a[1]);
        }
    }

    /** The favorite's short name: the page title, or the site when there's no title. */
    private static String favName(String[] f, int max) {
        String n = f[1].isEmpty() || f[1].startsWith("http") ? favHost(f[0]) : f[1];
        return n.length() > max ? n.substring(0, max - 1).trim() + "…" : n;
    }

    /** The favorites strip: appears at the top with favorites (including on the home screen). */
    private void updateQuick() {
        if (quickBar == null) {
            return;
        }
        // The favorites version/cache is only consulted when the strip could actually show:
        // with the strip off, in simple mode, over fullscreen or with the bar hidden, quickFavs() was wasted work.
        boolean base = Store.flag(this, "quickbar", true) && !Store.simple(this) && cur != null && custom == null && !(barHidden && (hideMode() & 1) != 0);
        java.util.List<String[]> fv = base ? quickFavs() : null;
        boolean show = fv != null && !fv.isEmpty();
        int want = show ? View.VISIBLE : View.GONE;
        if (quickBar.getVisibility() != want) {
            quickBar.setVisibility(want);
        }
        if (!show) {
            return;
        }
        final int fs = favLook();
        // Compares only the look and the saved list: before it built a signature with every favorite concatenated
        // on every update (including every time the bar comes back when scrolling the page).
        if (quickSig != null && quickLookDone == fs && quickFavDone != null && quickFavDone.equals(quickFavSig)) {
            return;
        }
        quickSig = "ok";
        quickLookDone = fs;
        quickFavDone = quickFavSig;
        quickRow.removeAllViews();
        // the capsule is a single translucent pill, with everything inside
        if (fs == 1) {
            android.graphics.drawable.GradientDrawable pill = Ui.round(Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 13));
            pill.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.HONEY, 0x55));
            quickRow.setBackground(new android.graphics.drawable.InsetDrawable(pill, Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3)));
        } else {
            quickRow.setBackground(null);
        }
        quickRow.setPadding(Ui.dp(this, fs == 1 ? 17 : 14), 0, Ui.dp(this, fs == 1 ? 7 : 4), 0);
        for (String[] f : fv) {
            String host = favHost(f[0]);
            FrameLayout cell = new FrameLayout(this);
            int d = Ui.dp(this, fs == 0 ? 18 : 17);
            cell.addView(bareIcon(host, d), new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(d, d);
            cell.setOnClickListener(v -> open(f[0]));
            cell.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                newTabHere(f[0], false);
                toast("opened down in the background ✧");
                return true;
            });
            cell.setContentDescription(favName(f, 40));
            Ui.press(cell);
            lp.rightMargin = Ui.dp(this, fs == 0 ? 10 : 11);
            quickRow.addView(cell, lp);
        }
    }

    /** The little dot on the bar's downloads button. */
    private void updateDlDot() {
        if (dlBarDot != null) {
            int want = Downloader.running() > 0 ? View.VISIBLE : View.GONE;
            if (dlBarDot.getVisibility() != want) {
                dlBarDot.setVisibility(want);
            }
        }
    }

    /** The lock: closed on https, open and red on http; only exists on web pages. */
    private void updateLock() {
        if (lockBtn == null) {
            return;
        }
        boolean web = cur != null && cur.url != null && cur.url.startsWith("http");
        if (!web) {
            if (!"none".equals(lockSig)) {
                lockSig = "none";
                lockUrlShown = null;
                lockBtn.removeAllViews();
                lockBtn.setVisibility(View.GONE);
            }
            return;
        }
        boolean secure = cur.url.startsWith("https");
        // Same page, same session, same site rules: the lock already shows this. Skips the synchronized
        // SiteRules.custom() (siteOf + JSONObject.has) that used to run before the signature check on every call.
        int rulesVer = SiteRules.version();
        if (rulesVer == lockRulesVerShown && cur.incognito == lockIncShown && cur.url.equals(lockUrlShown)) {
            return;
        }
        boolean custom = SiteRules.custom(this, cur.url, cur.incognito);
        lockUrlShown = cur.url;
        lockIncShown = cur.incognito;
        lockRulesVerShown = rulesVer;
        String sig = (secure ? "s" : "o") + (custom ? "1" : "0") + (cur.incognito ? "i" : "n") + "|" + SiteRules.siteOf(cur.url);
        if (sig.equals(lockSig)) {
            return;
        }
        lockSig = sig;
        lockBtn.setVisibility(View.VISIBLE);
        lockBtn.removeAllViews();
        lockBtn.addView(new Icons(this, secure ? Icons.LOCK : Icons.OPEN, secure ? Ui.ACCENT : 0xFFFF7A8A),
                new FrameLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17), Gravity.CENTER));
        if (custom) {
            View dot = new View(this);
            dot.setBackground(Ui.round(Ui.PINK, Ui.dp(this, 3)));
            FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(Ui.dp(this, 6), Ui.dp(this, 6), Gravity.TOP | Gravity.END);
            dp.setMargins(0, Ui.dp(this, 12), Ui.dp(this, 2), 0);
            lockBtn.addView(dot, dp);
        }
    }

    /** The top star: filled when the current page is already a favorite. */
    void updateStar() {
        updateQuick();
        if (starBtn == null) {
            return;
        }
        boolean web = cur != null && cur.url != null && cur.url.startsWith("http");
        // Same address and same favorites version: the star already shows this. Skips Store.isFav()
        // (synchronized + normalize + hash of the full url) that ran before the old signature check.
        String url = web ? cur.url : "";
        int favVer = Store.favVersion();
        if (favVer == starFavVerShown && url.equals(starUrlShown)) {
            return;
        }
        starUrlShown = url;
        starFavVerShown = favVer;
        boolean fav = web && Store.isFav(this, cur.url);
        starBtn.removeAllViews();
        BrowserIcon starIcon = new BrowserIcon(this, BrowserIcon.STAR, fav ? Ui.HONEY : Ui.a(web ? Ui.TEXT : Ui.DIM, web ? 0xE0 : 0xFF));
        starIcon.setThin();
        starBtn.addView(starIcon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
    }

    /** Shows or hides the favorites strip (the same key as "build your own screen"). */
    private void toggleQuick() {
        boolean on = !Store.flag(this, "quickbar", true);
        Store.setFlag(this, "quickbar", on);
        quickSig = null;
        updateQuick();
        starBtn.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        toast(on ? "favorites in sight ✧" : "favorites hidden ✧");
        if (on && Store.favs(this).isEmpty()) {
            toast("no favorites yet: hold the star on a site ✧");
        }
    }

    private void toggleStar() {
        if (cur == null || !cur.url.startsWith("http")) {
            toast("you can only favorite a real site, silly ✧");
            return;
        }
        String u = cur.url;
        if (Store.isFav(this, u)) {
            Store.favRemove(this, u);
        } else {
            Store.favAdd(this, u, currentTitle());
        }
        starBtn.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        updateStar();
        starBtn.setScaleX(0.6f);
        starBtn.setScaleY(0.6f);
        starBtn.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(OVER3);
    }

    /** Incognito tab: no history, time or saved tab; cookies only its own when the WebView allows it. */
    void newIncognito() {
        boolean curAnon = cur != null && cur.incognito;
        Tab t = new Tab(this, HOME, true);
        anonTabs.add(t);
        select(t);
        if (curAnon && anonTabs.size() > 1) {
            showTabPop(true);
        }
    }

    private boolean anyIncognito() {
        return !anonTabs.isEmpty();
    }

    private void applyBar() {
        if (topBar == null) {
            return;
        }
        boolean anon = cur != null && cur.incognito;
        String sig = (anon ? "a" : "n") + "|" + Ui.theme + "|" + barLook() + "|" + (Store.simple(this) ? "s" : "n") + "|" + (Ui.light() ? "l" : "d");
        if (sig.equals(barSig)) {
            return;
        }
        barSig = sig;
        if (anonIcon != null) {
            anonIcon.setVisibility(anon ? View.VISIBLE : View.GONE);
        }
        getWindow().setStatusBarColor(anon ? 0xFF161017 : Ui.BG);
        if (address != null) {
            if (anon) {
                address.setHintTextColor(0xFFB48EAD);
            } else if (addressHint != null) {
                address.setHintTextColor(addressHint);
            }
        }
        if (anon) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xFF161017);
            g.setCornerRadius(Ui.dp(this, 26));
            g.setStroke(Ui.dp(this, 2), 0xFFB48EAD);
            topBar.setBackground(g);
        } else {
            paintBar(topBar);
        }
    }

    private static final String[] BAR_NAMES = {"quiet", "aurora", "midnight", "frost", "dusk", "orbit"};

    /** 0 quiet, 1 aurora, 2 midnight, 3 frost, 4 dusk, 5 orbit. Simple mode is always quiet. */
    private int barLook() {
        return Store.simple(this) ? 0 : Math.max(0, Math.min(BAR_NAMES.length - 1, Store.num(this, "topbar", 1)));
    }

    private void paintBar(View bar) {
        int look = barLook();
        bar.setBackground(new BarSkin(look, Ui.dp(this, 24), getResources().getDisplayMetrics().density));
        bar.setElevation(0);
        bar.setOutlineAmbientShadowColor(Ui.BAR);
        bar.setOutlineSpotShadowColor(Ui.BAR);
        bar.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        bar.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 6), 0);
        if (topWrap != null) {
            topWrap.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        }
    }

    /** The top bar, picked in the carousel. */
    private View barRow() {
        int at = barLook();
        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
        mark.addView(new Icons(this, Icons.BARTOP, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        LinearLayout row = pickRow(mark, "top bar", BAR_NAMES[at]);
        slideRow(row, valueOf(row), BAR_NAMES, at, i -> {
            Store.setNum(this, "topbar", i);
            valueOf(row).setText(BAR_NAMES[i]);
            barSig = "";
            applyBar();
        });
        row.setOnClickListener(v -> glassCards("top bar", BAR_NAMES, new String[]{"barely there pill, hairline edge", "colour at the ends, calm centre", "dark sky, crescent in the corner", "pale glass, frost at the corner", "last warm glow, low corner", "one orbit arc along the bottom"},
                new View[]{new BarCard(this, 0), new BarCard(this, 1), new BarCard(this, 2), new BarCard(this, 3), new BarCard(this, 4), new BarCard(this, 5)}, at, i -> {
                    Store.setNum(this, "topbar", i);
                    valueOf(row).setText(BAR_NAMES[i]);
                    barSig = "";
                    applyBar();
                }));
        return row;
    }

    /**
     * Blocked ad page. A new window that was an ad is closed and the person goes back to the tab they came from;
     * if the ad already took over the tab (landed), it goes back one page.
     */
    void adBlocked(Tab t, String url, boolean landed) {
        runOnUiThread(() -> {
            List<Tab> live = t.incognito ? anonTabs : tabs;
            if (!live.contains(t)) {
                return;
            }
            Tab from = t.opener;
            if (isEmpty(t) && from != null && live.contains(from) && live.size() > 1) {
                close(t);
                if (cur != from) {
                    select(from);
                }
            } else if (landed) {
                if (t.web != null && t.web.canGoBack()) {
                    historyGo(t, true);
                } else if (live.size() > 1) {
                    close(t);
                } else {
                    t.loadHome();
                }
            }
            toast("ad blocked ✧");
        });
    }

    /** Scam or virus site (or one imitating another): the page stopped, and the person chooses. */
    void threat(Tab t, String url, int kind) {
        runOnUiThread(() -> {
            String host = Tab.host(url);
            String shown = Threats.readable(host);
            String msg = kind == Threats.LOOKALIKE
                    ? shown + " is imitating another site with similar letters. that's a scam, you airhead. clicked it, lost your account."
                    : shown + " is on a list of scam and virus sites. i wouldn't go in even if they paid me. but it's your life, tough luck.";
            sassyConfirm("!", "dangerous site", msg, "get out of here", "go in anyway, idiot", () -> giveUp(t), () -> {
                Threats.allow(url);
                if (t.web != null) {
                    t.web.loadUrl(url);
                }
            });
        });
    }

    private void giveUp(Tab t) {
        if (t.web == null) {
            return;
        }
        t.web.stopLoading();
        if (t.web.canGoBack()) {
            historyGo(t, true);
        } else if ((t.incognito ? anonTabs : tabs).size() > 1) {
            close(t);
        } else {
            t.loadHome();
        }
    }

    /** Held a favorite on the home screen: asks before removing. */
    void askUnfav(Tab t, String url) {
        String name = Tab.pretty(url);
        runOnUiThread(() -> sassyConfirm("★", "remove from favorites?",
                name + " will vanish from here. no drama, you can favorite it again, you indecisive thing.",
                "remove it", "leave it", () -> {
                    Store.favRemove(this, url);
                    toast("removed " + name + " ✧");
                    if (t != null) {
                        t.loadHome();
                    } else {
                        refresh(address.getText().toString());
                    }
                }));
    }

    void changed(Tab t) {
        refreshStrip();
        if (t == cur && !address.hasFocus()) {
            setAddress(Tab.pretty(t.url));
        }
        if (t == cur) {
            updateBook();
        }
    }

    void progress(Tab t, int p) {
        boolean was = t.loading;
        t.loading = p < 100;
        if (p >= 100) {
            t.historyNav = false;
        }
        if (was != t.loading) {
            refreshStrip();
        }
        if (t == cur) {
            progress.setProgress(p);
            ui.removeCallbacks(hideProgress);
            if (p < 100) {
                if (progress.getVisibility() != View.VISIBLE) {
                    progress.setVisibility(View.VISIBLE);
                }
            } else {
                // Lets the bar reach the end before vanishing.
                ui.postDelayed(hideProgress, 180);
            }
            if (p < 15) {
                // Back/forward in history or a screen switch without reloading (e.g. X) doesn't pull the address bar: it stays as it was.
                boolean quietBar = t.historyNav || android.os.SystemClock.uptimeMillis() - spaNavAt < 1500;
                if (!quietBar) {
                    showBar();
                }
                t.historyNav = false;
                badChecks = 0;
                pinOk = 0;
                refreshBtn.setVisibility(View.GONE);
            }
        }
    }

    /** Floating tab sheet: fixed height (doesn't shrink as tabs close), three columns of cards with photo. */
    // Errors: instead of the app simply closing, it saves the reason and shows it so it can be copied.

    /** One handler per process: re-installing it on every Activity creation chained the old one (and kept the dead Activity). */
    private static volatile boolean crashLogInstalled;

    private void installCrashLog() {
        if (crashLogInstalled) {
            return;
        }
        crashLogInstalled = true;
        final android.content.Context app = getApplicationContext();
        Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.File f = new java.io.File(app.getFilesDir(), "erro.txt");
                try (java.io.PrintWriter w = new java.io.PrintWriter(f)) {
                    e.printStackTrace(w);
                }
            } catch (Throwable ignored) {
            }
            if (old != null) {
                old.uncaughtException(t, e);
            }
        });
    }

    private void showLastCrash() {
        java.io.File f = new java.io.File(getFilesDir(), "erro.txt");
        if (!f.isFile()) {
            return;
        }
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
            }
            String text = bo.toString("UTF-8");
            f.delete();
            ui.postDelayed(() -> showErrorText("the app tripped and fell ✧", text), 600);
        } catch (java.io.IOException ignored) {
        }
    }

    private void showError(Throwable e) {
        java.io.StringWriter sw = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(sw));
        showErrorText("oops, i tripped ✧", sw.toString());
    }

    private void showErrorText(String title, String text) {
        String shown = text.length() > 3000 ? text.substring(0, 3000) : text;
        TextView body = new TextView(this);
        body.setText(shown);
        body.setTextSize(10);
        body.setTypeface(android.graphics.Typeface.MONOSPACE);
        body.setTextColor(Ui.TEXT);
        body.setTextIsSelectable(true);
        body.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8));
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("copy", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("error", shown));
                    Toast.makeText(this, "copied ♡", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("close", null)
                .show();
    }

    /** Tabs in a grid of three: big thumbnails, scroll down. Swiping a card to the side dismisses the tab. */
    private void showTabs() {
        closeKeyboard();
        address.clearFocus();
        if (cur != null && !cur.loading) {
            cur.snapshot();
        }
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int side = Ui.dp(this, 14);
        int rr = Ui.dp(this, 30);
        final boolean[] panelAnon = {cur != null && cur.incognito};

        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(Ui.BAR);
        sheet.setClickable(true);
        sheet.setElevation(Ui.dp(this, 16));
        sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + rr, rr);
            }
        });
        sheet.setClipToOutline(true);

        View handle = new View(this);
        handle.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x44), Ui.dp(this, 2)));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.topMargin = Ui.dp(this, 9);
        sheet.addView(handle, hp);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(side + Ui.dp(this, 4), Ui.dp(this, 8), side, Ui.dp(this, 10));
        TextView count = Ui.label(this, "", 19, Ui.TEXT);
        count.setGravity(Gravity.START);
        count.setTypeface(Ui.medium());
        head.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
        View sweep = Ui.badge(this, "⌫", 36, 15, Ui.DIM, Ui.a(Ui.PANEL, 0x99));
        sweep.setOnClickListener(v -> {
            d.dismiss();
            if (panelAnon[0]) {
                quickWheel(Icons.MASK, "close the incognito ones", () -> {
                    for (Tab x : new java.util.ArrayList<>(anonTabs)) {
                        close(x);
                    }
                });
            } else {
                quickWheel(Icons.TRASH, "close all tabs", () -> {
                    for (Tab x : new java.util.ArrayList<>(tabs)) {
                        close(x);
                    }
                });
            }
        });
        Ui.press(sweep);
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        swp.rightMargin = Ui.dp(this, 8);
        head.addView(sweep, swp);
        TextView plus = Ui.label(this, "＋", 20, Ui.BAR);
        android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, Ui.BLUSH});
        pg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        plus.setBackground(pg);
        plus.setOnClickListener(v -> {
            d.dismiss();
            if (panelAnon[0]) {
                newIncognito();
            } else {
                newTab(HOME, true);
            }
        });
        Ui.press(plus);
        head.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        sheet.addView(head);

        // Two sessions side by side: drag to the side (or tap the name) to go from one to the other.
        FrameLayout modes = new FrameLayout(this);
        modes.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 22)));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 44));
        mlp.setMargins(side, 0, side, Ui.dp(this, 10));
        sheet.addView(modes, mlp);
        int pageW = dm.widthPixels;
        int pad4 = Ui.dp(this, 4);
        int half = (pageW - side * 2 - pad4 * 2) / 2;
        View thumb = new View(this);
        android.graphics.drawable.GradientDrawable thumbBg = Ui.round(Ui.HONEY, Ui.dp(this, 18));
        thumb.setBackground(thumbBg);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(half, -1);
        tp.setMargins(pad4, pad4, 0, pad4);
        modes.addView(thumb, tp);
        LinearLayout names = new LinearLayout(this);
        names.setPadding(pad4, 0, pad4, 0);
        modes.addView(names, new FrameLayout.LayoutParams(-1, -1));
        TextView normPill = Ui.label(this, "", 13, Ui.TEXT);
        normPill.setGravity(Gravity.CENTER);
        TextView anonPill = Ui.label(this, "", 13, Ui.TEXT);
        anonPill.setGravity(Gravity.CENTER);
        names.addView(normPill, new LinearLayout.LayoutParams(0, -1, 1f));
        names.addView(anonPill, new LinearLayout.LayoutParams(0, -1, 1f));

        int cap = dm.heightPixels * 64 / 100;
        LinearLayout[] pages = new LinearLayout[2];
        ScrollView[] scrolls = new ScrollView[2];
        LinearLayout track = new LinearLayout(this);
        for (int i = 0; i < 2; i++) {
            pages[i] = new LinearLayout(this);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pages[i].setPadding(side, 0, side, Ui.dp(this, 14));
            scrolls[i] = new ScrollView(this);
            scrolls[i].setOverScrollMode(View.OVER_SCROLL_NEVER);
            scrolls[i].setVerticalScrollBarEnabled(false);
            scrolls[i].addView(pages[i]);
            track.addView(scrolls[i], new LinearLayout.LayoutParams(pageW, -1));
        }

        // the background is glass: lets the page show through and turns purple as you reach the incognito ones
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable();
        glass.setCornerRadius(rr);
        sheet.setBackground(glass);
        java.util.function.Consumer<Float> tint = f -> {
            glass.setColor(Ui.a(mix(Ui.BAR, 0xFF1D1424, f), 0xE4));
            glass.setStroke(Ui.dp(this, 1), Ui.a(mix(Ui.TEXT, 0xFFB48EAD, f), 0x44));
            thumb.setTranslationX(f * half);
            thumbBg.setColor(mix(Ui.HONEY, 0xFFB48EAD, f));
            normPill.setTextColor(mix(Ui.BAR, Ui.TEXT, f));
            anonPill.setTextColor(mix(Ui.TEXT, 0xFF161017, f));
        };
        Runnable title = () -> {
            int n = (panelAnon[0] ? anonTabs : tabs).size();
            count.setText(n + (panelAnon[0] ? (n == 1 ? " incognito tab" : " incognito tabs") : (n == 1 ? " tab" : " tabs")));
        };
        boolean[] flung = {false};
        android.widget.HorizontalScrollView pager = new android.widget.HorizontalScrollView(this) {
            private int tintStep = -1;

            private void snap(int to) {
                smoothScrollTo(to * pageW, 0);
            }

            @Override
            public void fling(int velocity) {
                flung[0] = true;
                snap(velocity > 0 ? 1 : 0);
            }

            @Override
            public boolean onTouchEvent(android.view.MotionEvent e) {
                int action = e.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    flung[0] = false;
                }
                boolean used = super.onTouchEvent(e);
                if ((action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) && !flung[0]) {
                    snap(getScrollX() > pageW / 2 ? 1 : 0);
                }
                return used;
            }

            @Override
            protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                float f = Math.max(0f, Math.min(1f, x / (float) pageW));
                // The glass, the marker and the names only change in visible steps: before, every pixel of drag
                // readjusted the background color and both texts, repainting the whole sheet.
                int step = Math.round(f * 64f);
                if (step != tintStep) {
                    tintStep = step;
                    tint.accept(step / 64f);
                }
                if (panelAnon[0] != f > 0.5f) {
                    panelAnon[0] = f > 0.5f;
                    title.run();
                }
            }
        };
        pager.setHorizontalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        pager.addView(track, new FrameLayout.LayoutParams(-2, -1));
        sheet.addView(pager, new LinearLayout.LayoutParams(-1, 0));

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            normPill.setText("Normal  " + tabs.size());
            anonPill.setText("Incognito  " + anonTabs.size());
            title.run();
            // both pages have the same height, so the sheet doesn't jump when dragging
            android.view.ViewGroup.LayoutParams vp = pager.getLayoutParams();
            int want = Math.max(tabs.size(), anonTabs.size()) * Ui.dp(this, 84) + Ui.dp(this, 14);
            vp.height = Math.min(cap, Math.max(Ui.dp(this, 260), want));
            pager.setLayoutParams(vp);
            for (int side01 = 0; side01 < 2; side01++) {
                List<Tab> list = side01 == 1 ? anonTabs : tabs;
                LinearLayout grid = pages[side01];
                grid.removeAllViews();
                if (list.isEmpty()) {
                    LinearLayout empty = new LinearLayout(this);
                    empty.setOrientation(LinearLayout.VERTICAL);
                    empty.setGravity(Gravity.CENTER_HORIZONTAL);
                    empty.setPadding(side, Ui.dp(this, 28), side, Ui.dp(this, 20));
                    empty.addView(new Icons(this, Icons.MASK, 0xFFB48EAD), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
                    TextView et = Ui.label(this, "no incognito tabs", 16, Ui.TEXT);
                    et.setGravity(Gravity.CENTER);
                    et.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
                    empty.addView(et);
                    TextView es = Ui.label(this, "no history, cookies or traces are kept", 12, Ui.DIM);
                    es.setGravity(Gravity.CENTER);
                    empty.addView(es);
                    TextView open = Ui.label(this, "open incognito tab", 14, 0xFF161017);
                    open.setGravity(Gravity.CENTER);
                    open.setBackground(Ui.round(0xFFB48EAD, Ui.dp(this, 18)));
                    open.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
                    open.setOnClickListener(v -> {
                        d.dismiss();
                        newIncognito();
                    });
                    Ui.press(open);
                    LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
                    olp.topMargin = Ui.dp(this, 16);
                    empty.addView(open, olp);
                    grid.addView(empty, new LinearLayout.LayoutParams(-1, -2));
                    continue;
                }
                for (Tab t : list) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 76));
                    lp.bottomMargin = Ui.dp(this, 8);
                    grid.addView(tabRow(t, () -> {
                        d.dismiss();
                        select(t);
                    }, () -> {
                        close(t);
                        if ((panelAnon[0] ? anonTabs : tabs).isEmpty()) {
                            d.dismiss();
                        } else {
                            render[0].run();
                        }
                    }), lp);
                }
            }
        };
        normPill.setOnClickListener(v -> pager.smoothScrollTo(0, 0));
        anonPill.setOnClickListener(v -> pager.smoothScrollTo(pageW, 0));
        boolean startAnon = panelAnon[0];
        tint.accept(startAnon ? 1f : 0f);
        render[0].run();

        root.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        d.setContentView(root);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setWindowAnimations(0);
        w.setDimAmount(0.3f);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            // blurs what's behind the glass (devices that turn this off get just the transparency)
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            android.view.WindowManager.LayoutParams wa = w.getAttributes();
            wa.setBlurBehindRadius(Ui.dp(this, 18));
            w.setAttributes(wa);
        }
        // the capture protection also applies to the thumbnails and names of this menu
        if (Shield.on(this, Shield.SECURE) && anyIncognito()) {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        sheet.setTranslationY(dm.heightPixels / 2f);
        d.show();
        pager.post(() -> {
            pager.scrollTo(startAnon ? pageW : 0, 0);
            int at = (startAnon ? anonTabs : tabs).indexOf(cur);
            if (at > 0) {
                scrolls[startAnon ? 1 : 0].scrollTo(0, (at - 1) * Ui.dp(this, 84));
            }
        });
        sheet.animate().translationY(0f).setDuration(160).setInterpolator(DECEL2);
    }

    /** One row of the tab menu: thumbnail, title, site and close. */
    private View tabRow(Tab t, Runnable select, Runnable close) {
        boolean on = t == cur;
        int accent = t.incognito ? 0xFFB48EAD : Ui.HONEY;
        String host = t.url.startsWith("http") ? Tab.noWww(t.pageHost()) : "";

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                on ? new int[]{Ui.a(accent, 0x55), Ui.a(accent, 0x1C)} : new int[]{Ui.a(Ui.TEXT, 0x12), Ui.a(Ui.TEXT, 0x0A)});
        bg.setCornerRadius(Ui.dp(this, 22));
        bg.setStroke(Ui.dp(this, on ? 2 : 1), on ? accent : Ui.a(Ui.TEXT, 0x14));
        row.setBackground(bg);

        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackgroundColor(t.incognito ? 0xFF2E2234 : Ui.RAISED);
        Ui.clip(thumb, Ui.dp(this, 16));
        int box = Ui.dp(this, 60);
        if (t.snap != null) {
            // The page thumbnail, aligned by the top.
            ImageView shot = new ImageView(this);
            shot.setImageBitmap(t.snap);
            shot.setScaleType(ImageView.ScaleType.MATRIX);
            float scale = box / (float) Math.min(t.snap.getWidth(), t.snap.getHeight());
            android.graphics.Matrix mx = new android.graphics.Matrix();
            mx.setScale(scale, scale);
            mx.postTranslate((box - t.snap.getWidth() * scale) / 2f, 0);
            shot.setImageMatrix(mx);
            thumb.addView(shot, new FrameLayout.LayoutParams(-1, -1));
        } else if (t.incognito) {
            thumb.addView(new Icons(this, Icons.MASK, 0xFFB48EAD), new FrameLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28), Gravity.CENTER));
        } else {
            ImageView shot = new ImageView(this);
            if (Ui.THUMBS.length == 0) {
                shot.setBackgroundColor(Ui.BAR);
            } else {
                shot.setImageResource(Ui.thumbAt(t.photo));
            }
            shot.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(shot, new FrameLayout.LayoutParams(-1, -1));
        }
        row.addView(thumb, new LinearLayout.LayoutParams(box, box));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
        String name = !t.title.isEmpty() && !host.isEmpty() ? t.title : !host.isEmpty() ? host
                : t.incognito ? "incognito tab" : "home";
        TextView title = Ui.label(this, name, 15, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTypeface(Ui.medium());
        col.addView(title);
        LinearLayout under = new LinearLayout(this);
        under.setGravity(Gravity.CENTER_VERTICAL);
        under.setPadding(0, Ui.dp(this, 4), 0, 0);
        if (!host.isEmpty() && !t.incognito) {
            ImageView fav = new ImageView(this);
            fav.setVisibility(View.GONE);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14));
            fp.rightMargin = Ui.dp(this, 6);
            under.addView(fav, fp);
            Favicons.into(this, host, fav, () -> {
            });
        }
        TextView site = Ui.label(this, host.isEmpty() ? "home page" : host, 12, Ui.DIM);
        site.setGravity(Gravity.START);
        site.setSingleLine(true);
        site.setEllipsize(android.text.TextUtils.TruncateAt.END);
        under.addView(site);
        col.addView(under);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout x = new FrameLayout(this);
        x.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(this, 17)));
        x.addView(new Icons(this, Icons.CLOSE, Ui.a(Ui.TEXT, 0xCC)), new FrameLayout.LayoutParams(Ui.dp(this, 13), Ui.dp(this, 13), Gravity.CENTER));
        x.setContentDescription("close the tab");
        x.setOnClickListener(v -> close.run());
        Ui.press(x);
        row.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));

        row.setContentDescription(name);
        row.setOnClickListener(v -> select.run());
        Ui.press(row);
        return row;
    }

    // Menu

    /** The ⋮ menu: the photo at the top (tap shows the stats), navigation, switches and shortcuts. */
    private void showMenu() {
        UpdateCheck.check(this);
        if (Store.flag(this, "menu_classic", true)) {
            showMenuClassic();
            return;
        }
        closeKeyboard();
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        final boolean web = cur != null && cur.url.startsWith("http");
        final boolean simple = Store.simple(this);
        final int rad = Ui.dp(this, 30);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 16));
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x44), Ui.dp(this, 2)));
        LinearLayout.LayoutParams grabp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 4));
        grabp.gravity = Gravity.CENTER_HORIZONTAL;
        grabp.bottomMargin = Ui.dp(this, 14);
        card.addView(grab, grabp);
        if (UpdateCheck.available) {
            TextView upd = Ui.label(this, "● Update available — tap to download " + UpdateCheck.latestTag, 13, Ui.HONEY);
            upd.setGravity(Gravity.CENTER);
            upd.setTypeface(Ui.medium());
            upd.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            upd.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x26), Ui.dp(this, 14)));
            upd.setOnClickListener(v -> {
                d.dismiss();
                UpdateCheck.download(this);
            });
            Ui.press(upd);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
            ulp.bottomMargin = Ui.dp(this, 12);
            card.addView(upd, ulp);
        }

        // Only on a web page: which site this menu belongs to.
        if (web) {
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 14));
            head.addView(siteIcon(Tab.noWww(Tab.host(cur.url)), "▣", false), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(this, 12), 0, 0, 0);
            TextView pt = Ui.label(this, currentTitle(), 13, Ui.TEXT);
            pt.setGravity(Gravity.START);
            pt.setMaxLines(3);
            pt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            pt.setTypeface(Ui.medium());
            words.addView(pt);
            TextView ph = Ui.label(this, Tab.pretty(cur.url) + (cur.blocked > 0 ? " · " + cur.blocked + " blocked" : ""), 12, Ui.DIM);
            ph.setGravity(Gravity.START);
            ph.setSingleLine();
            ph.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(ph);
            head.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            card.addView(head);
        }

        // Four switches in cards, two per row, each in its own color.
        final String favUrl = web ? cur.url : "";
        final String favTitle = web ? cur.title : "";
        View[] cells = {
                menuSwitch(Icons.EYE, "No ads", 0xFF2DD4BF, web, web ? cur.rule(SiteRules.ADS) : Store.ads(this), on -> cur.setRule(SiteRules.ADS, on)),
                menuSwitch(Icons.MOON, "Dark mode", 0xFFB794FF, web, web ? cur.rule(SiteRules.DARK) : Store.dark(this), on -> cur.setRule(SiteRules.DARK, on)),
                menuSwitch(Icons.DESKTOP, "Desktop mode", 0xFF64D2FF, web, web && cur.rule(SiteRules.DESKTOP), on -> cur.setRule(SiteRules.DESKTOP, on)),
                menuSwitch(Icons.STAR, "Favorite", 0xFFFFC46B, web, web && Store.isFav(this, favUrl), on -> {
                    if (on) {
                        Store.favAdd(this, favUrl, favTitle == null || favTitle.isEmpty() ? Tab.pretty(favUrl) : favTitle);
                    } else {
                        Store.favRemove(this, favUrl);
                    }
                    updateStar();
                }),
        };
        for (int row = 0; row < 2; row++) {
            LinearLayout line = new LinearLayout(this);
            for (int k = 0; k < 2; k++) {
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(this, 62), 1f);
                cp.leftMargin = k == 0 ? 0 : Ui.dp(this, 8);
                line.addView(cells[row * 2 + k], cp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = row == 0 ? 0 : Ui.dp(this, 8);
            card.addView(line, lp);
        }

        // Shortcuts in a grid, four per row, with the name underneath.
        final String pageUrl = web ? cur.url : "";
        java.util.ArrayList<View> tiles = new java.util.ArrayList<>();
        tiles.add(menuTile(d, new Icons(this, Icons.LIST, Ui.TEXT), "Library", "favorites, history and downloads", true, false, () -> Library.show(this, 0)));
        tiles.add(menuTile(d, new BrowserIcon(this, BrowserIcon.INCOGNITO, Ui.TEXT), "Incognito", "incognito tab", true, false, this::newIncognito));
        tiles.add(menuTile(d, new Icons(this, Icons.FEED, simple ? 0xFF161017 : Ui.TEXT), "Simple", "simple mode", true, simple, () -> {
            Store.simple(this, !simple);
            reskin(false);
            toast(!simple ? "simple mode on" : "simple mode off");
        }));
        tiles.add(menuTile(d, new Icons(this, Icons.SLIDERS, Ui.TEXT), "Settings", "settings", true, false, () -> showSettings()));
        tiles.add(menuTile(d, new BrowserIcon(this, BrowserIcon.FIND, Ui.TEXT), "Find", "find on page", web, false, this::showFind));
        View translate = menuTile(d, new BrowserIcon(this, BrowserIcon.TRANSLATE, Ui.TEXT), "Translate", "translate", web, false, () -> translatePage(cur));
        translate.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            d.dismiss();
            showAutoTranslate();
            return true;
        });
        if (web) {
            tintIfTranslated(cur, ((LinearLayout) translate).getChildAt(0), false);
        }
        tiles.add(translate);
        if (!simple) {
            tiles.add(menuTile(d, new Icons(this, Icons.SHARE, Ui.TEXT), "Send", "share", web, false, () -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tidy(pageUrl));
                startActivity(Intent.createChooser(send, null));
            }));
        }
        tiles.add(menuTile(d, new Icons(this, Icons.COPY, Ui.TEXT), "Copy", "copy link", web, false, () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", tidy(pageUrl)));
            toast("link copied ♡");
        }));
        tiles.add(menuTile(d, Ui.badge(this, "⛶", 24, 16, Ui.TEXT, 0), "Fullscreen", "fullscreen", web, false, this::toggleBars));
        if (!simple) {
            tiles.add(menuTile(d, new Icons(this, Icons.SPARK, Ui.TEXT), "Tricks", "tricks", web, false, this::showTricks));
        }
        View gap = new View(this);
        gap.setBackgroundColor(Ui.a(Ui.TEXT, 0x14));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
        gp.setMargins(Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 4));
        card.addView(gap, gp);
        for (int i = 0; i < tiles.size(); i += 4) {
            LinearLayout line = new LinearLayout(this);
            for (int k = 0; k < 4; k++) {
                View tile = i + k < tiles.size() ? tiles.get(i + k) : new View(this);
                line.addView(tile, new LinearLayout.LayoutParams(0, Ui.dp(this, 76), 1f));
            }
            card.addView(line);
        }

        // Font size and scroll: a single little bar, on pages only. The menu stays open so you can repeat.
        if (web) {
            LinearLayout bar = new LinearLayout(this);
            bar.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x10), Ui.dp(this, 22)));
            bar.addView(menuStep(Ui.label(this, "A−", 15, Ui.TEXT), "smaller text", () -> zoom(cur, -10)), new LinearLayout.LayoutParams(0, -1, 1f));
            bar.addView(menuStep(Ui.label(this, "A+", 15, Ui.TEXT), "larger text", () -> zoom(cur, 10)), new LinearLayout.LayoutParams(0, -1, 1f));
            bar.addView(menuStep(new BrowserIcon(this, BrowserIcon.UP, Ui.TEXT), "go to top", () -> cur.web.scrollTo(0, 0)), new LinearLayout.LayoutParams(0, -1, 1f));
            bar.addView(menuStep(new BrowserIcon(this, BrowserIcon.DOWN, Ui.TEXT), "go to bottom", () -> cur.web.pageDown(true)), new LinearLayout.LayoutParams(0, -1, 1f));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 44));
            bp.topMargin = Ui.dp(this, 10);
            card.addView(bar, bp);
        }

        // Glass sheet glued to the bottom; the middle scrolls if it doesn't fit.
        int cap = getResources().getDisplayMetrics().heightPixels - Ui.dp(this, 90);
        ScrollView menuScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
            }
        };
        menuScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.addView(card);
        FrameLayout holder = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable hg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.a(mix(Ui.BAR, Ui.ACCENT, 0.14f), 0xF0), Ui.a(Ui.BG, 0xF4)});
        hg.setCornerRadius(rad);
        hg.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x22));
        holder.setBackground(hg);
        holder.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        holder.setClipToOutline(true);
        holder.setElevation(Ui.dp(this, 22));
        holder.setClickable(true);
        holder.addView(menuScroll, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        hp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 10));
        root.addView(holder, hp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.45f);
        holder.setTranslationY(Ui.dp(this, 80));
        holder.setAlpha(0f);
        d.show();
        holder.animate().translationY(0f).alpha(1f).setDuration(140).setInterpolator(DECEL2);
    }

    /** The old ⋮ menu: a row of icons and a list. Picked in settings › appearance. */
    private void showMenuClassic() {
        closeKeyboard();
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        final boolean web = cur != null && cur.url.startsWith("http");
        final boolean simple = Store.simple(this);
        final int rad = Ui.dp(this, 30);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14));
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x55), Ui.dp(this, 2)));
        LinearLayout.LayoutParams grabp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4));
        grabp.gravity = Gravity.CENTER_HORIZONTAL;
        grabp.bottomMargin = Ui.dp(this, 8);
        card.addView(grab, grabp);
        if (UpdateCheck.available) {
            TextView upd = Ui.label(this, "● Update available — tap to download " + UpdateCheck.latestTag, 13, Ui.HONEY);
            upd.setGravity(Gravity.CENTER);
            upd.setTypeface(Ui.medium());
            upd.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            upd.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x26), Ui.dp(this, 14)));
            upd.setOnClickListener(v -> {
                d.dismiss();
                UpdateCheck.download(this);
            });
            Ui.press(upd);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
            ulp.bottomMargin = Ui.dp(this, 12);
            card.addView(upd, ulp);
        }

        // Top: the current page on one side, back / forward / reload on the other.
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), 0, 0, 0);
        if (web) {
            head.addView(siteIcon(Tab.noWww(Tab.host(cur.url)), "▣", false), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        }
        LinearLayout pw = new LinearLayout(this);
        pw.setOrientation(LinearLayout.VERTICAL);
        pw.setPadding(Ui.dp(this, web ? 12 : 4), 0, Ui.dp(this, 6), 0);
        TextView pt = Ui.label(this, web ? currentTitle() : "", 13, Ui.TEXT);
        pt.setGravity(Gravity.START);
        pt.setMaxLines(3);
        pt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pt.setTypeface(Ui.medium());
        pw.addView(pt);
        if (web) {
            TextView ph = Ui.label(this, Tab.pretty(cur.url) + (cur.blocked > 0 ? " · " + cur.blocked + " blocked" : ""), 11, Ui.DIM);
            ph.setGravity(Gravity.START);
            ph.setSingleLine();
            ph.setEllipsize(android.text.TextUtils.TruncateAt.END);
            pw.addView(ph);
        }
        head.addView(pw, new LinearLayout.LayoutParams(0, -2, 1f));
        if (web) {
            card.addView(head);
        }

        // Four small switches, each in its own color.
        LinearLayout seg = new LinearLayout(this);
        final String favUrl = web ? cur.url : "";
        final String favTitle = web ? cur.title : "";
        View[] cells = {
                menuChip(Icons.EYE, "no ads", Ui.ACCENT, web, web ? cur.rule(SiteRules.ADS) : Store.ads(this), on -> cur.setRule(SiteRules.ADS, on)),
                menuChip(Icons.MOON, "dark", Ui.ACCENT, web, web ? cur.rule(SiteRules.DARK) : Store.dark(this), on -> cur.setRule(SiteRules.DARK, on)),
                menuChip(Icons.DESKTOP, "desktop mode", Ui.ACCENT, web, web && cur.rule(SiteRules.DESKTOP), on -> cur.setRule(SiteRules.DESKTOP, on)),
                menuChip(Icons.STAR, "favorite", Ui.ACCENT, web, web && Store.isFav(this, favUrl), on -> {
                    if (on) {
                        Store.favAdd(this, favUrl, favTitle == null || favTitle.isEmpty() ? Tab.pretty(favUrl) : favTitle);
                    } else {
                        Store.favRemove(this, favUrl);
                    }
                    updateStar();
                }),
        };
        for (int ci = 0; ci < cells.length; ci++) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f);
            cp.leftMargin = 0;
            seg.addView(cells[ci], cp);
        }
        LinearLayout.LayoutParams segp = new LinearLayout.LayoutParams(-1, -2);
        segp.topMargin = Ui.dp(this, web ? 12 : 2);
        card.addView(seg, segp);

        // Dock of small shortcuts: round, in a sliding row.
        android.widget.HorizontalScrollView dockScroll = new android.widget.HorizontalScrollView(this);
        dockScroll.setHorizontalScrollBarEnabled(false);
        dockScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        dock.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 26)));
        final String dockUrl = web ? cur.url : "";
        Object[][] dockItems = {
                {Icons.LIST, "favorites, history and downloads", false, (Runnable) () -> Library.show(this, 0)},
                {"⛶", "fullscreen", true, (Runnable) this::toggleBars},
                {BrowserIcon.FIND, "find on page", true, (Runnable) this::showFind},
                {BrowserIcon.TRANSLATE, "translate", true, (Runnable) () -> translatePage(cur)},
                {"❐", "copy link", true, (Runnable) () -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", tidy(dockUrl)));
                    toast("link copied ♡");
                }},
                {"A+", "larger text", true, (Runnable) () -> zoom(cur, 10)},
                {"A−", "smaller text", true, (Runnable) () -> zoom(cur, -10)},
                {BrowserIcon.UP, "go to top", true, (Runnable) () -> cur.web.scrollTo(0, 0)},
                {BrowserIcon.DOWN, "go to bottom", true, (Runnable) () -> cur.web.pageDown(true)},
                {BrowserIcon.INCOGNITO, "incognito tab", false, (Runnable) () -> {
                    d.dismiss();
                    newIncognito();
                }},
                {Icons.FEED, "simple mode", false, (Runnable) () -> {
                    Store.simple(this, !simple);
                    reskin(false);
                    toast(!simple ? "simple mode on" : "simple mode off");
                }},
        };
        for (Object[] it : dockItems) {
            boolean needsPage = (Boolean) it[2];
            boolean ok = !needsPage || web;
            View btn;
            boolean own = "favorites, history and downloads".equals(it[1]) || "simple mode".equals(it[1]);
            boolean lit = simple && "simple mode".equals(it[1]);
            if (own) {
                // these two come from the Icons drawing, not from BrowserIcon
                FrameLayout f = new FrameLayout(this);
                f.addView(new Icons(this, (Integer) it[0], lit ? 0xFFFFFFFF : Ui.a(Ui.TEXT, 0xDD)), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
                btn = f;
            } else if (it[0] instanceof Integer) {
                FrameLayout f = new FrameLayout(this);
                View ic = new BrowserIcon(this, (Integer) it[0], Ui.a(Ui.TEXT, 0xDD));
                f.addView(ic, new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
                btn = f;
            } else {
                btn = Ui.badge(this, (String) it[0], 36, 13, Ui.a(Ui.TEXT, 0xDD), 0);
            }
            btn.setBackground(lit ? accentFill(Ui.dp(this, 18)) : Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(this, 18)));
            btn.setAlpha(ok ? 1f : 0.3f);
            btn.setContentDescription((String) it[1]);
            Runnable act = (Runnable) it[3];
            // Tap closes the menu and does it; hold does it and leaves the menu open, only where repeating helps.
            btn.setOnClickListener(v -> {
                if (ok) {
                    d.dismiss();
                    act.run();
                }
            });
            if (java.util.Arrays.asList("larger text", "smaller text", "go to top", "go to bottom").contains((String) it[1])) {
                btn.setOnLongClickListener(v -> {
                    if (ok) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        livePage();
                        act.run();
                    }
                    return true;
                });
            }
            if ("translate".equals(it[1]) && ok) {
                tintIfTranslated(cur, btn, false);
            }
            if ("translate".equals(it[1])) {
                btn.setOnLongClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    d.dismiss();
                    showAutoTranslate();
                    return true;
                });
            }
            Ui.press(btn);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            bp.rightMargin = Ui.dp(this, 6);
            dock.addView(btn, bp);
        }
        dockScroll.addView(dock);
        LinearLayout.LayoutParams dockp = new LinearLayout.LayoutParams(-1, -2);
        dockp.topMargin = Ui.dp(this, 10);
        card.addView(dockScroll, dockp);

        // The list, short and like the one in settings: only what gets used on the spot. The rest lives in settings.
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));
        java.util.ArrayList<View> rows = new java.util.ArrayList<>();
        rows.add(menuRowItem(Icons.FIND, "Find on page", "", web, () -> {
            d.dismiss();
            showFind();
        }));
        if (!simple) {
            rows.add(menuRowItem(Icons.SHARE, "Share", web && !LinkCleaner.clean(cur.url).equals(cur.url) ? "no tracker" : "", web, () -> {
                d.dismiss();
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tidy(cur.url));
                startActivity(Intent.createChooser(send, null));
            }));
        }
        if (!simple) {
            rows.add(menuRowItem(Icons.SPARK, "Tricks", "", web, () -> {
                d.dismiss();
                showTricks();
            }));
        }
        rows.add(menuRowItem(Icons.SLIDERS, "Settings", Ui.THEME_NAMES[Store.theme(this)], true, () -> {
            d.dismiss();
            showSettings();
        }));
        for (int k = 0; k < rows.size(); k++) {
            list.addView(rows.get(k), new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
        }
        LinearLayout.LayoutParams listp = new LinearLayout.LayoutParams(-1, -2);
        listp.topMargin = Ui.dp(this, 10);
        card.addView(list, listp);

        // The background and the shadow stay on the sheet; the middle scrolls if it doesn't fit.
        int topMargin = Ui.dp(this, 70);
        int cap = getResources().getDisplayMetrics().heightPixels - topMargin - Ui.dp(this, 20);
        ScrollView menuScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
            }
        };
        menuScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.addView(card);
        FrameLayout holder = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable hg = Ui.round(mix(Ui.BG, Ui.ACCENT, 0.06f), rad);
        hg.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x18));
        holder.setBackground(hg);
        holder.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        holder.setClipToOutline(true);
        holder.setElevation(Ui.dp(this, 22));
        holder.setClickable(true);
        holder.addView(menuScroll, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        hp.setMargins(Ui.dp(this, 16), topMargin, Ui.dp(this, 16), 0);
        root.addView(holder, hp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setDimAmount(0.55f);
        // Is born from the menu button, in the bottom right corner, and rises into place.
        holder.setPivotX(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40));
        holder.setPivotY(0);
        holder.setScaleX(0.94f);
        holder.setScaleY(0.94f);
        holder.setAlpha(0f);
        d.show();
        holder.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).setInterpolator(DECEL18);
    }

    /** Menu switch card: a dot with the icon, name and state. Lit, it tints in its color. */
    private View menuSwitch(int icon, String label, int accent, boolean enabled, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
        c.setAlpha(enabled ? 1f : 0.45f);
        boolean[] state = {on};
        Runnable paint = () -> {
            boolean lit = state[0];
            c.removeAllViews();
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    lit ? new int[]{Ui.a(accent, 0x48), Ui.a(accent, 0x18)} : new int[]{Ui.a(Ui.TEXT, 0x12), Ui.a(Ui.TEXT, 0x0A)});
            bg.setCornerRadius(Ui.dp(this, 22));
            bg.setStroke(Ui.dp(this, 1), lit ? Ui.a(accent, 0x99) : Ui.a(Ui.TEXT, 0x14));
            c.setBackground(bg);
            FrameLayout dot = new FrameLayout(this);
            dot.setBackground(Ui.round(lit ? accent : Ui.a(Ui.TEXT, 0x16), Ui.dp(this, 19)));
            dot.addView(new Icons(this, icon == Icons.STAR && lit ? Icons.STAR_ON : icon, lit ? 0xFF161017 : Ui.a(Ui.TEXT, 0xC0)),
                    new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            c.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(this, 9), 0, 0, 0);
            TextView name = Ui.label(this, label, 13, Ui.TEXT);
            name.setGravity(Gravity.START);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTypeface(Ui.medium());
            words.addView(name);
            TextView st = Ui.label(this, lit ? "on" : "off", 11, lit ? (Ui.light() ? mix(accent, 0xFF000000, 0.45f) : accent) : Ui.DIM);
            st.setGravity(Gravity.START);
            words.addView(st);
            c.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        };
        paint.run();
        c.setContentDescription(label);
        if (enabled) {
            c.setOnClickListener(v -> {
                state[0] = !state[0];
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
                change.accept(state[0]);
            });
            Ui.press(c);
        }
        return c;
    }

    /** Grid shortcut: icon in a rounded square and the name underneath. */
    private View menuTile(Dialog d, View icon, String label, String description, boolean enabled, boolean lit, Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setAlpha(enabled ? 1f : 0.35f);
        t.setContentDescription(description);
        FrameLayout box = new FrameLayout(this);
        box.setBackground(lit ? accentFill(Ui.dp(this, 17)) : Ui.round(Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 17)));
        box.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
        t.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView n = Ui.label(this, label, 11, Ui.DIM);
        n.setSingleLine(true);
        n.setPadding(0, Ui.dp(this, 6), 0, 0);
        t.addView(n);
        if (enabled) {
            t.setOnClickListener(v -> {
                d.dismiss();
                action.run();
            });
            Ui.press(t);
        }
        return t;
    }

    /** Button of the font size and scroll bar: doesn't close the menu. */
    private View menuStep(View face, String description, Runnable action) {
        FrameLayout f = new FrameLayout(this);
        f.addView(face, face instanceof TextView ? new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)
                : new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        f.setContentDescription(description);
        f.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            livePage();
            action.run();
        });
        Ui.press(f);
        return f;
    }

    /** The floating card of the ⋮ menu (same background, border, shadow and entrance), with the given content. */
    private void floatingCard(LinearLayout card) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        sheetDialog = d;
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rad = Ui.dp(this, 30);
        int topMargin = Ui.dp(this, 70);
        int cap = getResources().getDisplayMetrics().heightPixels - topMargin - Ui.dp(this, 20);
        ScrollView sc = new ScrollView(this) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
            }
        };
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(card);
        FrameLayout holder = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable hg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(Ui.BAR, Ui.ACCENT, 0.26f), mix(Ui.BG, Ui.ACCENT, 0.07f)});
        hg.setCornerRadius(rad);
        hg.setStroke(Ui.dp(this, 1), Ui.a(Ui.ACCENT, 0x44));
        holder.setBackground(hg);
        holder.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        holder.setClipToOutline(true);
        holder.setElevation(Ui.dp(this, 22));
        holder.setClickable(true);
        holder.addView(sc, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        hp.setMargins(Ui.dp(this, 16), topMargin, Ui.dp(this, 16), 0);
        root.addView(holder, hp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setDimAmount(0.55f);
        holder.setPivotX(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40));
        holder.setPivotY(0);
        holder.setScaleX(0.94f);
        holder.setScaleY(0.94f);
        holder.setAlpha(0f);
        d.show();
        holder.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).setInterpolator(DECEL18);
    }

    /** Fixed-height sheet, like the settings sub-screens: the header stays put and only the middle scrolls. */
    private void floatingSheet(View header, LinearLayout body, int percent) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        sheetDialog = d;
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable sg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(Ui.BAR, Ui.ACCENT, 0.24f), mix(Ui.BG, Ui.ACCENT, 0.06f)});
        sg.setCornerRadius(Ui.dp(this, 32));
        sg.setStroke(Ui.dp(this, 1), Ui.a(Ui.ACCENT, 0x44));
        sheet.setBackground(sg);
        sheet.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        sheet.setClipToOutline(true);
        sheet.setElevation(Ui.dp(this, 20));
        sheet.setClickable(true);
        sheet.addView(header, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        int height = getResources().getDisplayMetrics().heightPixels * percent / 100;
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM);
        sp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 48));
        root.addView(sheet, sp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setDimAmount(0.55f);
        sheet.setTranslationY(height);
        d.show();
        sheet.animate().translationY(0f).setDuration(150).setInterpolator(DECEL2);
    }

    private android.graphics.drawable.GradientDrawable accentFill(int radius) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.ACCENT, mix(Ui.ACCENT, Ui.PINK, 0.7f)});
        g.setCornerRadius(radius);
        return g;
    }

    /** Old menu switch: a small dot with the name underneath, no box around it. */
    private View menuChip(int icon, String label, int accent, boolean enabled, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setAlpha(enabled ? 1f : 0.45f);
        c.setContentDescription(label);
        boolean[] state = {on};
        Runnable paint = () -> {
            boolean lit = state[0];
            c.removeAllViews();
            FrameLayout dot = new FrameLayout(this);
            // a single tone: lit gets a soft background and the drawing in the theme color
            dot.setBackground(Ui.round(lit ? Ui.a(accent, 0x38) : Ui.a(Ui.TEXT, 0x0C), Ui.dp(this, 17)));
            dot.addView(new Icons(this, icon == Icons.STAR && lit ? Icons.STAR_ON : icon, lit ? accent : Ui.a(Ui.TEXT, 0xB0)),
                    new FrameLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17), Gravity.CENTER));
            c.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
            TextView name = Ui.label(this, label, 10, lit ? Ui.TEXT : Ui.DIM);
            name.setSingleLine();
            name.setPadding(0, Ui.dp(this, 4), 0, 0);
            name.setTypeface(Ui.medium());
            c.addView(name);
        };
        paint.run();
        if (enabled) {
            c.setOnClickListener(v -> {
                state[0] = !state[0];
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
                change.accept(state[0]);
            });
            Ui.press(c);
        }
        return c;
    }

    private LinearLayout menuRowBase(int icon, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        FrameLayout badge = new FrameLayout(this);
        badge.addView(new Icons(this, icon, Ui.a(Ui.TEXT, 0xC8)), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        TextView t = Ui.label(this, label, 15, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private View menuRowItem(int icon, String label, String value, boolean enabled, Runnable run) {
        LinearLayout row = menuRowBase(icon, label);
        row.setAlpha(enabled ? 1f : 0.35f);
        if (value != null && !value.isEmpty()) {
            TextView v = Ui.label(this, value, 13, Ui.DIM);
            v.setSingleLine();
            row.addView(v);
        }
        TextView chev = Ui.label(this, "›", 20, Ui.DIM);
        chev.setPadding(Ui.dp(this, 6), 0, 0, 0);
        row.addView(chev);
        if (enabled) {
            row.setOnClickListener(v -> run.run());
            Ui.press(row);
        }
        return row;
    }

    private View menuSwitchItem(int icon, String label, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout row = menuRowBase(icon, label);
        Ui.Toggle tg = new Ui.Toggle(this, on);
        row.addView(tg);
        row.setOnClickListener(v -> {
            boolean now = !tg.isOn();
            tg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            change.accept(now);
        });
        Ui.press(row);
        return row;
    }

    private View menuRow(java.util.List<View> items, int topDp) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, topDp), 0, 0);
        for (int k = 0; k < 4; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 70), 1f);
            lp.leftMargin = k == 0 ? 0 : Ui.dp(this, 8);
            row.addView(k < items.size() ? items.get(k) : new View(this), lp);
        }
        return row;
    }

    private View navRound(String glyph, boolean enabled, Runnable run) {
        TextView t = Ui.label(this, glyph, 22, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x18), Ui.dp(this, 20)));
        t.setAlpha(enabled ? 1f : 0.3f);
        if (enabled) {
            t.setOnClickListener(v -> run.run());
            Ui.press(t);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        lp.leftMargin = Ui.dp(this, 8);
        t.setLayoutParams(lp);
        return t;
    }

    /** Grid piece: a single tone. Off it's frosted glass; on it gets a honey/pink gradient and a gold thread. */
    private android.graphics.drawable.Drawable tileBg(boolean lit) {
        int r = Ui.dp(this, 18);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                lit ? new int[]{Ui.a(Ui.HONEY, 0x44), Ui.a(Ui.PINK, 0x2E)} : new int[]{Ui.a(Ui.TEXT, 0x16), Ui.a(Ui.TEXT, 0x08)});
        g.setCornerRadius(r);
        g.setStroke(Ui.dp(this, lit ? 2 : 1) , lit ? Ui.HONEY : Ui.a(Ui.TEXT, 0x1C));
        return g;
    }

    private View gridTile(int icon, String label, boolean enabled, boolean lit, boolean toggle, java.util.function.Consumer<Boolean> change, Runnable run) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setAlpha(enabled ? 1f : 0.32f);
        boolean[] state = {lit};
        c.setTag(label);
        TextView l = Ui.label(this, label, 11, lit ? Ui.HONEY : Ui.a(Ui.TEXT, 0xD0));
        l.setSingleLine();
        l.setPadding(0, Ui.dp(this, 7), 0, 0);
        c.setBackground(tileBg(lit));
        c.addView(new Icons(this, icon == Icons.STAR && lit ? Icons.STAR_ON : icon, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        c.addView(l);
        if (enabled) {
            c.setOnClickListener(v -> {
                if (!toggle) {
                    run.run();
                    return;
                }
                state[0] = !state[0];
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                c.setBackground(tileBg(state[0]));
                l.setTextColor(state[0] ? Ui.HONEY : Ui.a(Ui.TEXT, 0xD0));
                c.removeViewAt(0);
                c.addView(new Icons(this, icon == Icons.STAR && state[0] ? Icons.STAR_ON : icon, Ui.HONEY), 0, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
                change.accept(state[0]);
            });
            Ui.press(c);
        }
        return c;
    }

    private View menuTile(int icon, String label, int color, boolean enabled, Runnable run) {
        return gridTile(icon, label, enabled, false, false, null, run);
    }

    private View menuToggle(int icon, String label, int color, boolean enabled, boolean on, java.util.function.Consumer<Boolean> change) {
        return gridTile(icon, label, enabled, on, true, change, null);
    }

    /** Pill switch: lights up in a gradient when on. */
    private View chip(String icon, String label, boolean enabled, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(this, 2), Ui.dp(this, 9), Ui.dp(this, 2), Ui.dp(this, 8));
        c.setAlpha(enabled ? 1f : 0.32f);
        boolean[] state = {on};
        TextView g = Ui.label(this, icon, 17, Ui.TEXT);
        TextView l = Ui.label(this, label, 10, Ui.TEXT);
        l.setTypeface(Ui.serifItalic());
        l.setPadding(0, Ui.dp(this, 3), 0, 0);
        c.addView(g);
        c.addView(l);
        Runnable paint = () -> {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    state[0] ? new int[]{Ui.HONEY, Ui.PINK} : new int[]{Ui.a(Ui.PANEL, 0x55), Ui.a(Ui.PANEL, 0x55)});
            bg.setCornerRadius(Ui.dp(this, 18));
            c.setBackground(bg);
            g.setTextColor(state[0] ? Ui.BAR : Ui.DIM);
            l.setTextColor(state[0] ? Ui.BAR : Ui.DIM);
        };
        paint.run();
        c.setOnClickListener(v -> {
            if (!enabled) {
                return;
            }
            state[0] = !state[0];
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            paint.run();
            change.accept(state[0]);
        });
        Ui.press(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        c.setLayoutParams(lp);
        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -2);
        fp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        wrap.addView(c, fp);
        return wrap;
    }

    /** An action on the menu grid: icon and name, in a little square. */
    /** The tricks row: same as the settings rows (icon, name and arrow). */
    private View tile(String icon, String label, boolean enabled, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setTag(label);
        row.setAlpha(enabled ? 1f : 0.3f);
        row.setPadding(Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 8), Ui.dp(this, 9));
        row.addView(Ui.badge(this, icon, 30, 14, sectionColor, Ui.a(sectionColor, 0x26)), new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        TextView t = Ui.label(this, label, 15, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.label(this, "›", 22, Ui.HONEY));
        row.setOnClickListener(v -> {
            if (enabled) {
                if (sheetDialog != null) {
                    sheetDialog.dismiss();
                }
                action.run();
            }
        });
        // Holding runs the action and keeps the sheet open (so you can repeat it, like bigger text several times).
        boolean keep = java.util.Arrays.asList("larger text", "smaller text", "grayscale", "auto scroll", "go to top", "go to bottom", "fullscreen").contains(label);
        row.setOnLongClickListener(v -> {
            if (enabled) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (label.equals("translate")) {
                    sheetDialog.dismiss();
                    showAutoTranslate();
                    return true;
                }
                if (!keep && sheetDialog != null) {
                    sheetDialog.dismiss();
                }
                if (keep) {
                    livePage();
                }
                action.run();
            }
            return true;
        });
        Ui.press(row);
        return row;
    }

    private View quickAction(String icon, String label, boolean enabled, Runnable action) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setAlpha(enabled ? 1f : 0.32f);
        c.addView(Ui.badge(this, icon, 46, 18, Ui.ACCENT, Ui.a(Ui.PANEL, 0x99)), new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        Ui.press(c);
        TextView l = Ui.label(this, label, 10, Ui.DIM);
        l.setTypeface(Ui.serifItalic());
        l.setPadding(0, Ui.dp(this, 3), 0, 0);
        c.addView(l);
        c.setOnClickListener(v -> {
            if (enabled) {
                action.run();
            }
        });
        return c;
    }

    /** Confirmation card: photo on top, seal with icon on the divide, question, scolding and two springy buttons. */
    /**
     * A question without words: a photo, a seal telling what it is about and a wheel with undo or trash.
     * Scrolling to the trash (or tapping it) already counts.
     */
    private void quickWheel(int seal, String description, Runnable onYes) {
        quickWheel(seal, description, new CharSequence[]{iconText(Icons.UNDO), iconText(Icons.TRASH)}, 0, i -> {
            if (i == 1) {
                onYes.run();
            }
        });
    }

    /** Clear the downloads list: one way the finished ones, the other way everything, nothing in the middle. */
    void clearWheel(Runnable finished, Runnable all) {
        quickWheel(Icons.TRASH, "clear the list", new CharSequence[]{iconText(Icons.CHECK), iconText(Icons.UNDO), iconText(Icons.TRASH)}, 1, i -> {
            if (i == 0) {
                finished.run();
            } else if (i == 2) {
                all.run();
            }
        });
    }

    /** Clear the history: 0 last hour, 1 today, 2 everything. The wheel starts on ↩, which deletes nothing. */
    void historyWheel(java.util.function.IntConsumer clear) {
        quickWheel(Icons.TRASH, "clear history", new CharSequence[]{"1 h", "today", iconText(Icons.UNDO), iconText(Icons.TRASH)}, 2, i -> {
            if (i != 2) {
                clear.accept(i == 3 ? 2 : i);
            }
        });
    }

    private void quickWheel(int seal, String description, CharSequence[] faces, int start, java.util.function.IntConsumer pick) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int r = Ui.dp(this, 34);
        int hot = 0xFFF38BA8;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.a(mix(Ui.glassTop(), Ui.ACCENT, 0.08f), 0xF5), Ui.a(Ui.glassBottom(), 0xFA)});
        glass.setCornerRadius(r);
        glass.setStroke(Ui.dp(this, 1), 0x38FFFFFF);
        card.setBackground(glass);
        Ui.clip(card, r);
        card.setClickable(true);
        card.setContentDescription(description);

        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0));
        card.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 96)));

        // the seal, straddling the photo and the glass
        FrameLayout badge = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, hot});
        face.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        face.setStroke(Ui.dp(this, 3), 0x66FFFFFF);
        badge.setBackground(face);
        badge.setElevation(Ui.dp(this, 6));
        badge.addView(new Icons(this, seal, 0xFFFFFFFF), new FrameLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26), Gravity.CENTER));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58));
        bp.topMargin = -Ui.dp(this, 29);
        card.addView(badge, bp);

        String[] blank = new String[faces.length];
        for (int i = 0; i < faces.length; i++) {
            blank[i] = " ";
        }
        WheelView wheel = new WheelView(this, blank, start, 48, 3, 17f, false);
        wheel.setAccent(hot, 0xFFFFFFFF);
        wheel.setFaces(faces);
        wheel.setOnPick(i -> {
            // the wheel may still settle after the panel has already closed
            if (!d.isShowing()) {
                return;
            }
            d.dismiss();
            pick.accept(i);
        });
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, wheel.wheelHeight());
        wp.setMargins(Ui.dp(this, 36), Ui.dp(this, 4), Ui.dp(this, 36), Ui.dp(this, 10));
        card.addView(wheel, wp);
        root.addView(card, new FrameLayout.LayoutParams(Ui.dp(this, 240), -2, Gravity.CENTER));
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.35f);
        d.show();
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
    }

    /** A drawn icon, in white, as if it were a letter. */
    private CharSequence iconText(int icon) {
        int size = Ui.dp(this, 24);
        Icons view = new Icons(this, icon, 0xFFFFFFFF);
        view.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, size, size);
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bmp));
        android.graphics.drawable.Drawable d = new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
        d.setBounds(0, 0, size, size);
        android.text.SpannableString text = new android.text.SpannableString(" ");
        text.setSpan(new android.text.style.ImageSpan(d, android.text.style.ImageSpan.ALIGN_CENTER), 0, 1, 0);
        return text;
    }

    void sassyConfirm(String icon, String title, String msg, String yes, String no, Runnable onYes) {
        sassyConfirm(icon, title, msg, yes, no, onYes, null);
    }

    private void sassyConfirm(String icon, String title, String msg, String yes, String no, Runnable onYes, Runnable onNo) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int r = Ui.dp(this, 32);
        int hot = 0xFFFF7A8A;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.RAISED, Ui.BG}));
        ((android.graphics.drawable.GradientDrawable) card.getBackground()).setCornerRadius(r);
        Ui.clip(card, r);
        card.setElevation(Ui.dp(this, 22));
        card.setClickable(true);

        // The photo fading into the card.
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0));
        card.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 124)));

        // Seal over the divide: gradient ring, dark center and the icon in pinkish red.
        FrameLayout seal = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, hot});
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        seal.setBackground(ring);
        seal.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        seal.setElevation(Ui.dp(this, 6));
        FrameLayout core = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable inner = new android.graphics.drawable.GradientDrawable();
        inner.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        inner.setColor(Ui.BAR);
        core.setBackground(inner);
        int k = Icons.forGlyph(icon);
        core.addView(k >= 0 ? new Icons(this, k, hot) : Ui.label(this, icon, 30, hot),
                new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER));
        seal.addView(core, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 76));
        sp.topMargin = -Ui.dp(this, 38);
        card.addView(seal, sp);

        TextView t = Ui.label(this, title, 28, Ui.TEXT);
        t.setTypeface(Ui.serif());
        t.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), 0);
        card.addView(t);
        TextView s = Ui.label(this, msg, 14, Ui.DIM);
        s.setLineSpacing(0, 1.2f);
        s.setPadding(Ui.dp(this, 26), Ui.dp(this, 10), Ui.dp(this, 26), Ui.dp(this, 22));
        card.addView(s);

        // Wheel like the file manager's. It starts on "no", and scrolling only picks: it counts when you confirm,
        // so an accidental drag deletes nothing.
        WheelView wheel = new WheelView(this, new String[]{no, yes}, 0, 46, 3, 17f, false);
        wheel.setAccent(Ui.HONEY, Ui.BAR);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, wheel.wheelHeight());
        wp.setMargins(Ui.dp(this, 22), 0, Ui.dp(this, 22), 0);
        card.addView(wheel, wp);

        FrameLayout go = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, hot});
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        go.setBackground(g);
        go.setElevation(Ui.dp(this, 4));
        go.addView(new Icons(this, Icons.CHECK, Ui.BG), new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
        go.setContentDescription("confirm");
        go.setOnClickListener(v -> {
            boolean sim = wheel.selected() == 1;
            d.dismiss();
            if (sim) {
                onYes.run();
            } else if (onNo != null) {
                onNo.run();
            }
        });
        Ui.press(go);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54));
        gp.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 20));
        card.addView(go, gp);

        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(this, 318), -2, Gravity.CENTER);
        root.addView(card, cp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.66f);
        card.setAlpha(0f);
        card.setScaleX(0.9f);
        card.setScaleY(0.9f);
        card.setTranslationY(Ui.dp(this, 20));
        d.show();
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(170)
                .setInterpolator(OVER11);
    }

    /** A bottom-up sheet with a photo on top, a title and a scrolling body. Returns the body for whoever wants to fill it. */
    Dialog sheetDialog;

    LinearLayout openSheet(String title, String sub, int percent, Runnable[] onShow) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        sheetDialog = d;
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rr = Ui.dp(this, 30);
        int pad = Ui.dp(this, 14);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(Ui.BAR);
        sheet.setClickable(true);
        sheet.setElevation(Ui.dp(this, 16));
        sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + rr, rr);
            }
        });
        sheet.setClipToOutline(true);
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0, 150));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(this, title, 22, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.serif());
        TextView s = Ui.label(this, sub, 12, Ui.BLUSH);
        s.setGravity(Gravity.START);
        s.setTypeface(Ui.serifItalic());
        words.addView(t);
        words.addView(s);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        wp.setMargins(pad + Ui.dp(this, 4), 0, 0, Ui.dp(this, 12));
        hero.addView(words, wp);
        sheet.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 96)));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, 0, pad, Ui.dp(this, 22));
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        int height = Math.min(getResources().getDisplayMetrics().heightPixels * percent / 100, Ui.dp(this, 720));
        root.addView(sheet, new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM));
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.55f);
        sheet.setTranslationY(height);
        onShow[0] = () -> {
            d.show();
            sheet.animate().translationY(0f).setDuration(120).setInterpolator(DECEL2);
        };
        return body;
    }

    /** The shield in its own sheet (the three-dot menu). */
    private void showShield() {
        Runnable[] show = new Runnable[1];
        LinearLayout body = openSheet("shield ♡", "nobody messes with you in here", 86, show);
        fillShield(body, null);
        cute = false;
        show[0].run();
    }

    /** The whole shield, open: master card, scoreboard and each protection in its own group. Serves the sheet and the settings. */
    private float shieldFrom;

    /** The shield levels in a scrolling row: each card has a fuller shield; the lit one is the current one. */
    private View shieldLevels(Runnable refresh) {
        int at = Shield.level(this);
        float now = Shield.count(this) / (float) Shield.KEYS.length;
        float[] full = {0f, 0.35f, 0.68f, 1f};
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(Ui.dp(this, 28));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 6));
        View[] lit = new View[1];
        // whoever mixed it by hand gets a card of their own, up front
        for (int i = at < 0 ? -1 : 0; i < Shield.LEVELS.length; i++) {
            final int level = i;
            boolean on = i == at;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 14));
            card.setScaleX(on ? 1f : 0.93f);
            card.setScaleY(on ? 1f : 0.93f);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    on ? new int[]{mix(Ui.HONEY, 0xFFFFFFFF, 0.22f), Ui.HONEY, Ui.PINK} : new int[]{Ui.a(Ui.HONEY, 0x26), Ui.a(Ui.HONEY, 0x08)});
            g.setCornerRadius(Ui.dp(this, 32));
            g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.a(0xFFFFFFFF, 0xB0) : Ui.a(Ui.HONEY, 0x38));
            card.setBackground(g);
            ShieldArt art = on ? new ShieldArt(this, Ui.BAR, Ui.a(Ui.BAR, 0xCC), Ui.PINK) : new ShieldArt(this, Ui.HONEY, Ui.PINK, Ui.TEXT);
            float to = i < 0 ? now : full[i];
            art.set(on ? shieldFrom : to, to);
            if (on) {
                shieldFrom = to;
                lit[0] = card;
            }
            FrameLayout halo = new FrameLayout(this);
            android.graphics.drawable.GradientDrawable glow = new android.graphics.drawable.GradientDrawable();
            glow.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            glow.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
            glow.setGradientRadius(Ui.dp(this, 46));
            glow.setColors(new int[]{Ui.a(on ? 0xFFFFFFFF : Ui.HONEY, on ? 0x90 : 0x50), Ui.a(on ? 0xFFFFFFFF : Ui.HONEY, 0)});
            halo.setBackground(glow);
            halo.addView(art, new FrameLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 74), Gravity.CENTER));
            card.addView(halo, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 88)));
            TextView t = Ui.label(this, i < 0 ? "your way" : Shield.LEVELS[i], 16, on ? Ui.BAR : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setTypeface(Ui.medium());
            t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 7));
            card.addView(t);
            // the level's strength in little dots
            LinearLayout pips = new LinearLayout(this);
            pips.setGravity(Gravity.CENTER);
            int strength = i < 0 ? Math.round(now * Shield.LEVELS.length) : i + 1;
            for (int k = 0; k < Shield.LEVELS.length; k++) {
                View pip = new View(this);
                pip.setBackground(Ui.round(k < strength ? (on ? Ui.BAR : Ui.HONEY) : Ui.a(on ? Ui.BAR : Ui.TEXT, 0x30), Ui.dp(this, 3)));
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(this, k < strength ? 10 : 6), Ui.dp(this, 6));
                pl.leftMargin = k == 0 ? 0 : Ui.dp(this, 3);
                pips.addView(pip, pl);
            }
            card.addView(pips);
            card.setSelected(on);
            if (!on) {
                card.setOnClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                    Shield.setLevel(this, level);
                    for (Tab x : allTabs()) {
                        x.applyShield();
                    }
                    updateBook();
                    refresh.run();
                });
                Ui.press(card);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 124), -2);
            lp.rightMargin = i == Shield.LEVELS.length - 1 ? 0 : Ui.dp(this, 10);
            row.addView(card, lp);
        }
        hs.addView(row);
        hs.post(() -> {
            if (lit[0] != null) {
                hs.scrollTo(Math.max(0, lit[0].getLeft() - (hs.getWidth() - lit[0].getWidth()) / 2), 0);
            }
        });
        return hs;
    }

    private void fillShield(LinearLayout box, java.util.function.Consumer<LinearLayout> middle) {
        box.removeAllViews();
        cute = true;
        sectionColor = colorOf("protection");
        // Only this header (levels + scoreboard) changes when you flip the switches; the rest of the screen stays as is.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> {
            header.removeAllViews();
            header.addView(shieldLevels(refreshRef[0]), new LinearLayout.LayoutParams(-1, -2));
            LinearLayout score = new LinearLayout(this);
            score.setGravity(Gravity.CENTER_VERTICAL);
            score.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            android.graphics.drawable.GradientDrawable sb = Ui.round(Ui.a(Ui.HONEY, 0x14), Ui.dp(this, 26));
            sb.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.HONEY, 0x48));
            score.setBackground(sb);
            score.addView(statHalf(String.valueOf(Store.blockedTotal(this)), "blocked ♡"), new LinearLayout.LayoutParams(0, -2, 1f));
            View split = new View(this);
            split.setBackgroundColor(Ui.a(Ui.TEXT, 0x22));
            score.addView(split, new LinearLayout.LayoutParams(Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 30)));
            score.addView(statHalf(String.valueOf(Threats.size()), "scams on the blocklist"), new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-1, -2);
            scp.topMargin = Ui.dp(this, 8);
            header.addView(score, scp);
        };
        refreshRef[0].run();
        box.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (middle != null) {
            middle.accept(box);
        }

        String[][] groups = {{"traces", "0", "3"}, {"connection", "3", "5"}, {"identity", "5", "7"}, {"locks", "9", "11"}, {"fingerprint", "11", "15"}};
        for (String[] gr : groups) {
            subhead(box, gr[0]);
            LinearLayout g = group(box);
            for (int i = Integer.parseInt(gr[1]); i < Integer.parseInt(gr[2]); i++) {
                final String key = Shield.KEYS[i];
                g.addView(toggleRow(Shield.ICONS[i], Shield.NAMES[i], null, Shield.on(this, key), on -> {
                    Shield.set(this, key, on);
                    if (key.equals(Shield.LOCK) && on && !getSystemService(android.app.KeyguardManager.class).isDeviceSecure()) {
                        toast("this device has no fingerprint or password, there's nothing to lock ✧");
                    }
                    for (Tab x : allTabs()) {
                        x.applyShield();
                    }
                    updateBook();
                    // only the top header changes; the rest of the screen is not rebuilt
                    ui.post(refreshRef[0]);
                }));
            }
        }
        subhead(box, "time zone");
        LinearLayout zoneGroup = group(box);
        zoneGroup.addView(zoneRow());
    }

    /** Half of the shield scoreboard: the big number and what it counts. */
    private View statHalf(String number, String label) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        TextView n = Ui.label(this, number, 24, Ui.HONEY);
        n.setGravity(Gravity.CENTER);
        n.setTypeface(Ui.sansLight());
        TextView l = Ui.label(this, label, 10, Ui.DIM);
        l.setGravity(Gravity.CENTER);
        c.addView(n);
        c.addView(l);
        return c;
    }

    private View statCard(String glyph, String number, String label, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        android.graphics.drawable.GradientDrawable bg = Ui.round(Ui.a(color, 0x18), Ui.dp(this, 20));
        bg.setStroke(Ui.dp(this, 1), Ui.a(color, 0x44));
        c.setBackground(bg);
        c.addView(Ui.badge(this, glyph, 30, 14, color, Ui.a(color, 0x2A)), new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 8), 0, 0, 0);
        TextView n = Ui.label(this, number, 20, color);
        n.setGravity(Gravity.START);
        n.setTypeface(Ui.serifBold());
        TextView l = Ui.label(this, label, 10, Ui.DIM);
        l.setGravity(Gravity.START);
        w.addView(n);
        w.addView(l);
        c.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
        return c;
    }

    /** The page's box of tricks: count, view source, images, PDF, translate, text size... */
    private void showTricks() {
        if (cur == null || cur.web == null || !cur.url.startsWith("http")) {
            return;
        }
        Tab t = cur;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 20));
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x55), Ui.dp(this, 2)));
        LinearLayout.LayoutParams grabp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4));
        grabp.gravity = Gravity.CENTER_HORIZONTAL;
        grabp.bottomMargin = Ui.dp(this, 8);
        header.addView(grab, grabp);
        // Header like the settings subscreens: back arrow and the title.
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.label(this, "‹", 24, Ui.TEXT);
        back.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x1A), Ui.dp(this, 20)));
        back.setPadding(0, 0, 0, Ui.dp(this, 3));
        back.setOnClickListener(v -> {
            sheetDialog.dismiss();
            showMenu();
        });
        Ui.press(back);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView ttl = Ui.label(this, "Tricks", 22, Ui.TEXT);
        ttl.setGravity(Gravity.START);
        ttl.setTypeface(Ui.medium());
        ttl.setPadding(Ui.dp(this, 14), 0, 0, 0);
        top.addView(ttl);
        header.addView(top);
        sectionColor = Ui.HONEY;
        java.util.ArrayList<View> tiles = new java.util.ArrayList<>();
        tiles.add(tile("№", "word count", true, () -> t.web.evaluateJavascript(
                "(document.body?document.body.innerText:'').trim().split(/\\s+/).filter(Boolean).length", r -> {
                    int words = 0;
                    try {
                        words = Integer.parseInt(r.trim());
                    } catch (RuntimeException ignored) {
                    }
                    toast(words + " words · about " + Math.max(1, words / 220) + " min of reading ✧");
                })));
        tiles.add(tile("</>", "view source", true, () -> t.web.evaluateJavascript("document.documentElement.outerHTML", r -> {
            String html = r;
            try {
                html = String.valueOf(new org.json.JSONTokener(r).nextValue());
            } catch (org.json.JSONException ignored) {
            }
            showSource(html);
        })));
        tiles.add(tile("⇩", "download images", true, () -> {
            sheetDialog.dismiss();
            ImagePicker.show(this, t, this);
        }));
        tiles.add(tile("⎙", "save as PDF", true, () -> {
            try {
                String name = t.title.isEmpty() ? "page" : t.title;
                getSystemService(android.print.PrintManager.class).print(name, t.web.createPrintDocumentAdapter(name), null);
            } catch (RuntimeException e) {
                toast("couldn't print ✧");
            }
        }));
        View trTile = tile("文", "translate", true, () -> translatePage(t));
        tintIfTranslated(t, ((LinearLayout) trTile).getChildAt(0), true);
        tiles.add(trTile);
        tiles.add(tile("A+", "larger text", true, () -> zoom(t, 10)));
        tiles.add(tile("A−", "smaller text", true, () -> zoom(t, -10)));
        tiles.add(tile("⛶", "fullscreen", true, this::toggleBars));
        tiles.add(tile("◑", "grayscale", true, () -> pageStyle(t, "b2-gray", "html{filter:grayscale(1)!important}", "page in grayscale ✧", "the colors are back ♡")));
        tiles.add(tile("⇣", "auto scroll", true, () -> autoScroll(t)));
        tiles.add(tile("↑", "go to top", true, () -> t.web.scrollTo(0, 0)));
        tiles.add(tile("↓", "go to bottom", true, () -> t.web.pageDown(true)));
        tiles.add(tile("↗", "open in another app", true, () -> {
            try {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(t.url)), null));
            } catch (RuntimeException e) {
                toast("couldn't find an app for that ✧");
            }
        }));
        String[][] groups = {
                {"save", "download images", "save as PDF"},
                {"read", "translate", "word count", "view source"},
                {"screen", "larger text", "smaller text", "fullscreen", "grayscale"},
                {"move", "auto scroll", "go to top", "go to bottom", "open in another app"}};
        for (String[] g : groups) {
            subhead(body, g[0]);
            LinearLayout list = group(body);
            for (int k = 1; k < g.length; k++) {
                for (View v : tiles) {
                    if (g[k].equals(v.getTag())) {
                        list.addView(v);
                    }
                }
            }
        }
        floatingSheet(header, body, 66);
    }

    private static final int GREEN = 0xFF4ADE80;

    /** On/off key: green with the dot on the right when on. */
    private FrameLayout switchPill(boolean on) {
        FrameLayout f = new FrameLayout(this);
        View knob = new View(this);
        knob.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 11)));
        f.addView(knob, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER_VERTICAL));
        paintPill(f, on);
        return f;
    }

    private void paintPill(FrameLayout f, boolean on) {
        f.setBackground(Ui.round(on ? GREEN : Ui.a(Ui.TEXT, 0x30), Ui.dp(this, 15)));
        View knob = f.getChildAt(0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) knob.getLayoutParams();
        lp.leftMargin = Ui.dp(this, on ? 25 : 3);
        knob.setLayoutParams(lp);
    }

    /** Paints green whatever shows "translating" when the open page is already translated. */
    private void tintIfTranslated(Tab t, View v, boolean badge) {
        if (t == null || t.web == null) {
            return;
        }
        t.web.evaluateJavascript("!!(window.__neonTr&&window.__neonTr.on)", r -> {
            if ("true".equals(r)) {
                v.setBackground(badge ? Ui.round(Ui.a(GREEN, 0x33), Ui.dp(this, 15)) : greenRing(20));
            }
        });
    }

    private android.graphics.drawable.GradientDrawable greenRing(int radius) {
        android.graphics.drawable.GradientDrawable g = Ui.round(Ui.a(GREEN, 0x30), Ui.dp(this, radius));
        g.setStroke(Ui.dp(this, 2), GREEN);
        return g;
    }

    /** Automatic translation per site: turns on the current site and lists (with an option to remove) the ones already on. */
    private void showAutoTranslate() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 22));
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 10));
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x55), Ui.dp(this, 2)));
        LinearLayout.LayoutParams grabp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4));
        grabp.gravity = Gravity.CENTER_HORIZONTAL;
        grabp.bottomMargin = Ui.dp(this, 12);
        header.addView(grab, grabp);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.badge(this, "文", 44, 20, GREEN, Ui.a(GREEN, 0x26)), new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView ttl = Ui.label(this, "文  ⇄  A", 26, GREEN);
        ttl.setGravity(Gravity.START);
        ttl.setLetterSpacing(0.08f);
        titles.addView(ttl);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(top);
        String here = cur != null && cur.url != null && cur.url.startsWith("http") ? Tab.host(cur.url) : "";
        java.util.TreeSet<String> sites = new java.util.TreeSet<>();
        Store.autoTranslateInto(this, sites);
        if (!here.isEmpty()) {
            boolean[] on = {sites.contains(here)};
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
            card.setElevation(Ui.dp(this, 3));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.label(this, here, 18, Ui.TEXT);
            name.setGravity(Gravity.START);
            name.setTypeface(Ui.medium());
            TextView state = Ui.label(this, "", 18, Ui.DIM);
            state.setGravity(Gravity.START);
            words.addView(name);
            words.addView(state);
            card.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            FrameLayout pill = switchPill(on[0]);
            card.addView(pill, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 30)));
            Runnable paint = () -> {
                paintPill(pill, on[0]);
                state.setText(on[0] ? "✓" : "○");
                state.setTextColor(on[0] ? GREEN : Ui.DIM);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        on[0] ? new int[]{Ui.a(GREEN, 0x40), Ui.a(GREEN, 0x0C)} : new int[]{Ui.a(Ui.TEXT, 0x18), Ui.a(Ui.TEXT, 0x08)});
                bg.setCornerRadius(Ui.dp(this, 24));
                bg.setStroke(Ui.dp(this, 1), on[0] ? Ui.a(GREEN, 0x88) : Ui.a(Ui.TEXT, 0x22));
                card.setBackground(bg);
            };
            paint.run();
            card.setOnClickListener(v -> {
                on[0] = !on[0];
                Store.autoTranslateSet(this, here, on[0]);
                paint.run();
                if (on[0] && cur != null) {
                    translateOn(cur);
                }
            });
            Ui.press(card);
            body.addView(card, new LinearLayout.LayoutParams(-1, -2));
        }
        sites.remove(here);
        // Target language: flags in a grid; the chosen one turns green.
        String[][] langs = {{"pt", "🇧🇷"}, {"en", "🇺🇸"}, {"es", "🇪🇸"}, {"fr", "🇫🇷"}, {"de", "🇩🇪"}, {"it", "🇮🇹"}, {"ja", "🇯🇵"}, {"ko", "🇰🇷"},
                {"zh-CN", "🇨🇳"}, {"ru", "🇷🇺"}, {"ar", "🇸🇦"}, {"hi", "🇮🇳"}, {"tr", "🇹🇷"}, {"nl", "🇳🇱"}, {"pl", "🇵🇱"}, {"id", "🇮🇩"}};
        // Discrete language picker: a pill with the current flag; tapping opens a strip of codes that slides sideways.
        String[] cur0 = null;
        for (String[] l : langs) {
            if (l[0].equals(PageTranslator.lang)) {
                cur0 = l;
            }
        }
        TextView pill = Ui.label(this, "🌐  " + (cur0 == null ? "" : cur0[1] + " " + cur0[0].toUpperCase()) + "  ▾", 16, GREEN);
        pill.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable pg = Ui.round(Ui.a(GREEN, 0x1A), Ui.dp(this, 20));
        pg.setStroke(Ui.dp(this, 1), Ui.a(GREEN, 0x55));
        pill.setBackground(pg);
        pill.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        pill.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams controlsp = new LinearLayout.LayoutParams(-1, -2);
        controlsp.topMargin = Ui.dp(this, 12);
        body.addView(controls, controlsp);
        controls.addView(pill, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        strip.setVisibility(View.GONE);
        LinearLayout stripRow = new LinearLayout(this);
        stripRow.setPadding(0, Ui.dp(this, 8), 0, 0);
        java.util.ArrayList<TextView> chips = new java.util.ArrayList<>();
        for (String[] l : langs) {
            TextView chip = Ui.label(this, l[1] + " " + l[0].toUpperCase(), 14, Ui.TEXT);
            chip.setTag(l[0]);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
            chips.add(chip);
            chip.setOnClickListener(v -> {
                PageTranslator.lang = l[0];
                Store.trLang(this, l[0]);
                pill.setText("🌐  " + l[1] + " " + l[0].toUpperCase() + "  ▾");
                for (TextView c : chips) {
                    boolean sel = c.getTag().equals(l[0]);
                    android.graphics.drawable.GradientDrawable cb = Ui.round(sel ? Ui.a(GREEN, 0x2A) : Ui.a(Ui.TEXT, 0x10), Ui.dp(this, 16));
                    cb.setStroke(Ui.dp(this, sel ? 2 : 1), sel ? GREEN : Ui.a(Ui.TEXT, 0x1E));
                    c.setBackground(cb);
                }
                strip.animate().alpha(0f).setDuration(140).withEndAction(() -> strip.setVisibility(View.GONE));
                retranslate(cur);
            });
            Ui.press(chip);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(this, 6);
            stripRow.addView(chip, cp);
        }
        for (TextView c : chips) {
            boolean sel = c.getTag().equals(PageTranslator.lang);
            android.graphics.drawable.GradientDrawable cb = Ui.round(sel ? Ui.a(GREEN, 0x2A) : Ui.a(Ui.TEXT, 0x10), Ui.dp(this, 16));
            cb.setStroke(Ui.dp(this, sel ? 2 : 1), sel ? GREEN : Ui.a(Ui.TEXT, 0x1E));
            c.setBackground(cb);
        }
        strip.addView(stripRow);
        body.addView(strip, new LinearLayout.LayoutParams(-1, -2));
        pill.setOnClickListener(v -> {
            if (strip.getVisibility() == View.VISIBLE) {
                strip.animate().alpha(0f).setDuration(140).withEndAction(() -> strip.setVisibility(View.GONE));
            } else {
                strip.setAlpha(0f);
                strip.setVisibility(View.VISIBLE);
                strip.animate().alpha(1f).setDuration(180);
            }
        });
        Ui.press(pill);
        // Tools: translate now, go back to the original, clear what was stored.
        Object[][] toolDefs = {
                {"文▶", "translate now", GREEN, (Runnable) () -> translateOn(cur)},
                {"↺", "original text", Ui.HONEY, (Runnable) () -> translateOff(cur)},
                {"⌫", "clear the cache", Ui.PINK, (Runnable) () -> {
                    PageTranslator.clear();
                    toast("cache cleared ✧");
                }},
        };
        for (Object[] def : toolDefs) {
            int col = (Integer) def[2];
            TextView tb = Ui.label(this, (String) def[0], 18, col);
            tb.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable tg = Ui.round(Ui.a(col, 0x26), Ui.dp(this, 23));
            tg.setStroke(Ui.dp(this, 1), Ui.a(col, 0x70));
            tb.setBackground(tg);
            tb.setContentDescription((String) def[1]);
            Runnable go = (Runnable) def[3];
            tb.setOnClickListener(v -> go.run());
            Ui.press(tb);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Ui.dp(this, def[0].equals("文▶") ? 54 : 46), Ui.dp(this, 46));
            tp.leftMargin = Ui.dp(this, 8);
            controls.addView(tb, tp);
        }
        TextView head = Ui.label(this, sites.isEmpty() ? "✦" : "✦ " + sites.size(), 14, GREEN);
        head.setGravity(Gravity.START);
        head.setLetterSpacing(0.1f);
        head.setPadding(Ui.dp(this, 6), Ui.dp(this, 18), 0, Ui.dp(this, 8));
        body.addView(head);
        if (sites.isEmpty()) {
            TextView none = Ui.label(this, "✧", 26, Ui.a(GREEN, 0x99));
            none.setGravity(Gravity.CENTER);
            none.setPadding(Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20));
            android.graphics.drawable.GradientDrawable nb = Ui.round(Ui.a(Ui.TEXT, 0x0C), Ui.dp(this, 20));
            nb.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x1C));
            none.setBackground(nb);
            body.addView(none, new LinearLayout.LayoutParams(-1, -2));
        }
        for (String h : sites) {
            FrameLayout cell = new FrameLayout(this);
            TextView under = Ui.label(this, "⌫", 20, Ui.PINK);
            under.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            under.setPadding(0, 0, Ui.dp(this, 22), 0);
            under.setBackground(Ui.round(Ui.a(Ui.PINK, 0x26), Ui.dp(this, 20)));
            cell.addView(under, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
            android.graphics.drawable.GradientDrawable rb = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{mix(Ui.BG, GREEN, 0.26f), mix(Ui.BG, GREEN, 0.08f)});
            rb.setCornerRadius(Ui.dp(this, 20));
            rb.setStroke(Ui.dp(this, 1), Ui.a(GREEN, 0x66));
            r.setBackground(rb);
            View dot = new View(this);
            android.graphics.drawable.GradientDrawable dg = Ui.round(GREEN, Ui.dp(this, 6));
            dg.setStroke(Ui.dp(this, 3), Ui.a(GREEN, 0x44));
            dot.setBackground(dg);
            r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 12), Ui.dp(this, 12)));
            TextView n = Ui.label(this, h, 16, Ui.TEXT);
            n.setGravity(Gravity.START);
            n.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            r.addView(Ui.label(this, "↗", 18, GREEN));
            cell.addView(r, new FrameLayout.LayoutParams(-1, -2));
            float[] down = new float[2];
            boolean[] drag = {false};
            final int dragPx = Ui.dp(this, 10);
            r.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        down[0] = e.getRawX();
                        down[1] = e.getRawY();
                        drag[0] = false;
                        v.setAlpha(0.8f);
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - down[0];
                        float dy = e.getRawY() - down[1];
                        if (!drag[0] && Math.abs(dx) > dragPx && Math.abs(dx) > Math.abs(dy)) {
                            drag[0] = true;
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (drag[0]) {
                            v.setTranslationX(Math.min(0f, dx));
                        }
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        v.setAlpha(1f);
                        if (drag[0] && e.getActionMasked() == android.view.MotionEvent.ACTION_UP && v.getTranslationX() < -v.getWidth() * 0.35f) {
                            Store.autoTranslateSet(this, h, false);
                            v.animate().translationX(-v.getWidth()).setDuration(160).withEndAction(() -> {
                                android.view.ViewGroup p = (android.view.ViewGroup) cell.getParent();
                                if (p != null) {
                                    p.removeView(cell);
                                }
                            });
                        } else if (drag[0]) {
                            v.animate().translationX(0f).setDuration(160);
                        } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                            if (sheetDialog != null) {
                                sheetDialog.dismiss();
                            }
                            openSite(h);
                        }
                        return true;
                    default:
                        return true;
                }
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.bottomMargin = Ui.dp(this, 8);
            body.addView(cell, rp);
        }
        floatingSheet(header, body, 64);
    }

    /** Goes to the tab that is already on this site, or opens a new one. */
    private void openSite(String host) {
        for (Tab t : tabList()) {
            if (t.url != null && t.url.startsWith("http") && host.equals(t.pageHost())) {
                select(t);
                return;
            }
        }
        newTabHere("https://" + host, true);
    }

    /** Turns off translation (back to the original text) if it is on. */
    void translateOff(Tab t) {
        if (t == null || t.web == null) {
            return;
        }
        t.web.evaluateJavascript("if(window.__neonTr&&window.__neonTr.on){" + Translate.JS + "}", null);
    }

    /** New language: if the page was already translated, translates it again into that one. */
    private void retranslate(Tab t) {
        if (t == null || t.web == null) {
            return;
        }
        t.web.evaluateJavascript("!!(window.__neonTr&&window.__neonTr.on)", r -> {
            if ("true".equals(r)) {
                translateOff(t);
                translateOn(t);
            }
        });
    }

    /** Turns translation on if it isn't on yet (the tap one toggles; this one never turns off). */
    void translateOn(Tab t) {
        if (t == null || t.web == null) {
            return;
        }
        PageTranslator.warm();
        t.web.evaluateJavascript("if(!(window.__neonTr&&window.__neonTr.on)){" + Translate.JS + "}", null);
    }

    /** Turns the page translation on or off. */
    private void translatePage(Tab t) {
        if (t == null || t.web == null) {
            return;
        }
        PageTranslator.warm();
        t.web.evaluateJavascript(Translate.JS, r -> {
            if ("\"on\"".equals(r)) {
                toast("translating… tap again for the original ✧");
            } else if ("\"off\"".equals(r)) {
                toast("original text is back ♡");
            } else {
                toast("this page blocked translation");
            }
        });
    }

    private boolean barsOff;

    /** Hides or shows the system bars; swiping from the edge brings them back for a moment. */
    private void toggleBars() {
        android.view.WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) {
            return;
        }
        barsOff = !barsOff;
        if (barsOff) {
            c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        } else {
            c.show(WindowInsets.Type.systemBars());
        }
        toast(barsOff ? "fullscreen: tap again to exit ✧" : "fullscreen off ✧");
    }

    /** Turns a style on or off on the page; the second time removes it. */
    private void pageStyle(Tab t, String id, String css, String on, String off) {
        if (t.web == null) {
            return;
        }
        t.web.evaluateJavascript("(function(){var s=document.getElementById(" + org.json.JSONObject.quote(id) + ");if(s){s.remove();return '0'}"
                + "s=document.createElement('style');s.id=" + org.json.JSONObject.quote(id) + ";s.textContent=" + org.json.JSONObject.quote(css)
                + ";(document.head||document.documentElement).appendChild(s);return '1'})()", r -> toast("\"0\"".equals(r) ? off : on));
    }

    /** Scrolls slowly on its own; tapping the page stops it. */
    private void autoScroll(Tab t) {
        if (t.web == null) {
            return;
        }
        t.web.evaluateJavascript("(function(){if(window.__luneauto){clearInterval(window.__luneauto);window.__luneauto=0;return 'off'}"
                + "var acc=0;window.__luneauto=setInterval(function(){acc+=0.8;var n=Math.floor(acc);acc-=n;"
                + "var y=window.scrollY;window.scrollBy(0,n);if(n&&window.scrollY===y&&y>0){clearInterval(window.__luneauto);window.__luneauto=0}},16);"
                + "var stop=function(){if(window.__luneauto){clearInterval(window.__luneauto);window.__luneauto=0}};"
                + "window.addEventListener('touchstart',stop,{once:true,passive:true});return 'on'})()",
                s -> toast("\"on\"".equals(s) ? "scrolling by itself: tap the page to stop ✧" : "scrolling stopped ✧"));
    }

    private void zoom(Tab t, int delta) {
        int z = Math.max(50, Math.min(220, t.web.getSettings().getTextZoom() + delta));
        t.web.getSettings().setTextZoom(z);
        toast("text at " + z + "% ✧");
    }

    private void showSource(String html) {
        String shown = html.length() > 40000 ? html.substring(0, 40000) + "\n… (cut off here, the rest is too much)" : html;
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x55), Ui.dp(this, 2)));
        LinearLayout.LayoutParams grabp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4));
        grabp.gravity = Gravity.CENTER_HORIZONTAL;
        grabp.bottomMargin = Ui.dp(this, 8);
        header.addView(grab, grabp);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.label(this, "‹", 24, Ui.TEXT);
        back.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x1A), Ui.dp(this, 20)));
        back.setPadding(0, 0, 0, Ui.dp(this, 3));
        back.setOnClickListener(v -> sheetDialog.dismiss());
        Ui.press(back);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView ttl = Ui.label(this, "Page source", 22, Ui.TEXT);
        ttl.setGravity(Gravity.START);
        ttl.setTypeface(Ui.medium());
        ttl.setPadding(Ui.dp(this, 14), 0, 0, 0);
        top.addView(ttl, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView copy = Ui.label(this, "copy", 14, Ui.BG);
        copy.setBackground(accentFill(Ui.dp(this, 20)));
        copy.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        copy.setOnClickListener(v -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("html", html));
            toast("copied ♡");
        });
        Ui.press(copy);
        top.addView(copy);
        header.addView(top);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 20));
        TextView tv = new TextView(this);
        tv.setText(shown);
        tv.setTextSize(11);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextColor(Ui.TEXT);
        tv.setTextIsSelectable(true);
        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        android.graphics.drawable.GradientDrawable bg = Ui.round(Ui.a(Ui.ACCENT, 0x14), Ui.dp(this, 20));
        bg.setStroke(Ui.dp(this, 1), Ui.a(Ui.ACCENT, 0x3A));
        tv.setBackground(bg);
        body.addView(tv);
        floatingSheet(header, body, 66);
    }

    private LinearLayout pinLineBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        box.setBackground(siteCard());
        return box;
    }

    /** Section title of the lock: little gradient mark, name and a thin line fading to the right. */
    private void siteSection(LinearLayout body, String name) {
        sectionColor = Ui.ACCENT;
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 7));
        View mark = new View(this);
        android.graphics.drawable.GradientDrawable mg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.ACCENT, Ui.a(Ui.PINK, 0xC0)});
        mg.setCornerRadius(Ui.dp(this, 2));
        mark.setBackground(mg);
        head.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 3), Ui.dp(this, 12)));
        TextView t = Ui.label(this, name, 11, Ui.ACCENT);
        t.setTypeface(Ui.mediumBold());
        t.setLetterSpacing(0.16f);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(Ui.dp(this, 9), 0, Ui.dp(this, 10), 0);
        head.addView(t);
        head.addView(sectionLine(true), new LinearLayout.LayoutParams(0, Math.max(1, Ui.dp(this, 1) / 2), 1f));
        body.addView(head);
    }

    private View sectionLine(boolean right) {
        View line = new View(this);
        line.setBackground(new android.graphics.drawable.GradientDrawable(
                right ? android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT
                        : android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{Ui.a(Ui.ACCENT, 0x70), Ui.a(Ui.ACCENT, 0)}));
        return line;
    }

    private android.graphics.drawable.GradientDrawable siteCard() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{mix(Ui.BAR, Ui.ACCENT, 0.10f), mix(Ui.BAR, Ui.BG, 0.45f)});
        g.setCornerRadius(Ui.dp(this, 22));
        g.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.ACCENT, 0x30));
        return g;
    }

    /** Line between the rows of a card, starting after the icon. */
    private void siteDividers(LinearLayout card) {
        android.graphics.drawable.GradientDrawable hair = new android.graphics.drawable.GradientDrawable();
        hair.setColor(Ui.a(Ui.TEXT, 0x10));
        hair.setSize(1, Math.max(1, Ui.dp(this, 1) / 2));
        card.setDividerDrawable(new android.graphics.drawable.InsetDrawable(hair, Ui.dp(this, 44), 0, 0, 0));
        card.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
    }

    /** Settings for this site only: the general ones and, on Pinterest, each of its features. */
    private void showSite() {
        if (cur == null || !cur.url.startsWith("http")) {
            return;
        }
        Tab t = cur;
        String site = SiteRules.siteOf(t.url);
        danLabel = null;
        danReset = null;
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rr = Ui.dp(this, 30);
        int pad = Ui.dp(this, 14);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(Ui.round(Ui.BAR, rr));
        sheet.setClickable(true);
        sheet.setElevation(Ui.dp(this, 16));
        sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + rr, rr);
            }
        });
        sheet.setClipToOutline(true);
        View grab = new View(this);
        grab.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x4A), Ui.dp(this, 2)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = Ui.dp(this, 10);
        sheet.addView(grab, gp);
        // who it is: the icon in a soft halo, the name and the connection seal
        LinearLayout who = new LinearLayout(this);
        who.setGravity(Gravity.CENTER);
        who.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 10));
        FrameLayout halo = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.a(Ui.ACCENT, 0x30), Ui.a(Ui.PINK, 0x18)});
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.a(Ui.ACCENT, 0x66));
        halo.setBackground(ring);
        halo.addView(siteIcon(site, "▣", true), new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER));
        who.addView(halo, new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView title = Ui.label(this, site, 18, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTypeface(Ui.medium());
        title.setLetterSpacing(0.01f);
        names.addView(title, new LinearLayout.LayoutParams(-2, -2));
        boolean safe = t.url.startsWith("https://");
        int danger = Ui.light() ? 0xFFC0395A : 0xFFFF7A8A;
        int tone = safe ? Ui.ACCENT : danger;
        TextView lockNote = Ui.label(this, safe ? "✓  secure connection" : "!  connection without protection", 11, tone);
        lockNote.setGravity(Gravity.CENTER);
        lockNote.setTypeface(Ui.medium());
        android.graphics.drawable.GradientDrawable pill = Ui.round(Ui.a(tone, 0x1C), Ui.dp(this, 11));
        pill.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(tone, 0x55));
        lockNote.setBackground(pill);
        lockNote.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = Ui.dp(this, 4);
        names.addView(lockNote, np);
        who.addView(names, new LinearLayout.LayoutParams(-2, -2));
        sheet.addView(who, new LinearLayout.LayoutParams(-1, -2));
        View hair = new View(this);
        hair.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(Ui.ACCENT, 0x00), Ui.a(Ui.ACCENT, 0x45), Ui.a(Ui.ACCENT, 0x00)}));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 1) / 2));
        hp.setMargins(Ui.dp(this, 18), 0, Ui.dp(this, 18), Ui.dp(this, 2));
        sheet.addView(hair, hp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, Ui.dp(this, 2), pad, Ui.dp(this, 18));
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        siteSection(body, "this page");
        LinearLayout general = ruleRows(t, SiteRules.GENERAL, SiteRules.GENERAL_NAMES, new String[]{"ads", "dark", "desktop", "js", "noimg"});
        general.addView(row("login", "keep login", Logins.has(this, Tab.host(t.url)), on -> {
            Logins.set(this, Tab.host(t.url), on);
            toast(on ? "the login here stays, even when clearing ♡" : "clearing takes the login from here ✧");
        }));
        siteDividers(general);
        body.addView(general);
        siteSection(body, "permissions");
        LinearLayout perms = new LinearLayout(this);
        perms.setOrientation(LinearLayout.VERTICAL);
        perms.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        perms.setBackground(siteCard());
        for (String kind : SitePrompts.KINDS_ALL) {
            perms.addView(permRow(t.url, kind));
        }
        siteDividers(perms);
        body.addView(perms);
        if (DanbooruSite.matches(Tab.host(t.url))) {
            siteSection(body, "danbooru");
            LinearLayout dan = new LinearLayout(this);
            dan.setOrientation(LinearLayout.VERTICAL);
            dan.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 4));
            dan.setBackground(siteCard());
            dan.addView(smallLabel("rating"));
            dan.addView(chipGroup(new String[]{"General", "Sensitive", "Questionable", "Explicit"}, 4,
                    i -> (DanbooruSite.ratings(this) & 1 << i) != 0, i -> {
                        int chosen = DanbooruSite.ratings(this) ^ 1 << i;
                        if (chosen != 0) {
                            Store.setNum(this, "danbooru_ratings", chosen);
                            applyDanbooruAll();
                        }
                    }));
            dan.addView(smallLabel("thumbnails per row"));
            dan.addView(chipGroup(new String[]{"site default", "1", "2", "3"}, 4,
                    i -> Store.num(this, "danbooru_columns", 0) == i, i -> {
                        Store.setNum(this, "danbooru_columns", i);
                        applyDanbooruAll();
                    }));
            String[][] sw = {
                    {"danbooru", "true", "download buttons", "download", "0"},
                    {"danbooru_cinema", "false", "cinema mode", "film", "1"},
                    {"danbooru_search", "false", "keep the search", "search", "1"},
                    {"danbooru_filter", "true", "filter dot", "sort", "0"},
                    {"danbooru_user_ask", "true", "ask when tapping a user", "login", "1"},
                    {"danbooru_original", "false", "original image in the post", "images", "1"}};
            for (String[] o : sw) {
                dan.addView(row(o[3], o[2], Store.flag(this, o[0], Boolean.parseBoolean(o[1])), on -> {
                    Store.setFlag(this, o[0], on);
                    if ("1".equals(o[4])) {
                        applyDanbooruAll();
                    } else if (t.web != null) {
                        t.web.reload();
                    }
                }));
            }
            dan.addView(smallLabel("downloads folder"));
            dan.addView(danFolderRow());
            danReset = danResetRow();
            dan.addView(danReset);
            dan.addView(row("download", "custom Danbooru folder", Store.flag(this, "danbooru_folder", true),
                    on -> Store.setFlag(this, "danbooru_folder", on)));
            body.addView(dan);
        }
        if (Pinterest.isSite(Tab.host(t.url))) {
            siteSection(body, "pinterest");
            pinSizeChip((LinearLayout) body.getChildAt(body.getChildCount() - 1));
            LinearLayout pinRules = ruleRows(t, SiteRules.PINTEREST, SiteRules.PINTEREST_NAMES, new String[]{"images", "download", "scroll", "search", "home", "ban", "scroll"});
            siteDividers(pinRules);
            body.addView(pinRules);
            LinearLayout pinBox = new LinearLayout(this);
            pinBox.setOrientation(LinearLayout.VERTICAL);
            pinBox.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 4));
            pinBox.setBackground(siteCard());
            pinBox.addView(smallLabel("downloads folder"));
            pinBox.addView(pinFolderRow());
            LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(-1, -2);
            pbp.topMargin = Ui.dp(this, 8);
            body.addView(pinBox, pbp);
            siteSection(body, "already stolen");
            int got = Store.pinsCount(this);
            LinearLayout steal = new LinearLayout(this);
            steal.setGravity(Gravity.CENTER_VERTICAL);
            steal.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            steal.setBackground(siteCard());
            TextView num = Ui.label(this, String.valueOf(got), 30, Ui.HONEY);
            num.setTypeface(Ui.serif());
            num.setMinWidth(Ui.dp(this, 42));
            num.setIncludeFontPadding(false);
            steal.addView(num);
            LinearLayout stealTexts = new LinearLayout(this);
            stealTexts.setOrientation(LinearLayout.VERTICAL);
            stealTexts.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
            TextView what = Ui.label(this, got == 1 ? "already stolen ♡" : "already stolen ♡", 14, Ui.TEXT);
            what.setGravity(Gravity.START);
            what.setTypeface(Ui.medium());
            stealTexts.addView(what);
            TextView hint = Ui.label(this, "tap ↓ to see it in the library", 11, Ui.DIM);
            hint.setGravity(Gravity.START);
            stealTexts.addView(hint);
            steal.addView(stealTexts, new LinearLayout.LayoutParams(0, -2, 1f));
            View see = Ui.badge(this, "↓", 40, 17, Ui.BAR, Ui.HONEY);
            see.setContentDescription("see in the library");
            see.setOnClickListener(v -> {
                d.dismiss();
                Library.show(this, 2);
            });
            Ui.press(see);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
            sl.rightMargin = Ui.dp(this, 8);
            steal.addView(see, sl);
            View forget = Ui.badge(this, "⌫", 40, 16, danger, Ui.a(Ui.PANEL, 0xCC));
            forget.setContentDescription("forget them all");
            forget.setOnClickListener(v -> sassyConfirm("⌫", "forget everything?",
                    "the Pinterest images you already stole show up as new again. you'll download everything again, repeated.",
                    "forget", "keep", () -> {
                        Store.pinsClear(this);
                        num.setText("0");
                        if (t.web != null) {
                            t.web.evaluateJavascript("window.__lunereset&&window.__lunereset()", null);
                        }
                        toast("forgot everything, you can steal again ✧");
                    }));
            Ui.press(forget);
            steal.addView(forget, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
            stl.topMargin = Ui.dp(this, 8);
            body.addView(steal, stl);
        }
        if (NhentaiSite.isSite(Tab.host(t.url))) {
            siteSection(body, "file name");
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = Ui.dp(this, 8);
            body.addView(choiceRow(NhentaiSite.NAMES, Store.nhName(this), i -> Store.nhName(this, i)), nl);
        }
        // clear: one row at the end of the list, which scrolls along; the wheel serves as confirmation
        siteSection(body, "clear");
        LinearLayout clean = pinLineBox();
        clean.addView(pinLine("trash", "clear this site", "cookies, permissions or back to general",
                () -> glassWheel(Icons.TRASH, "clear this site", new String[]{"cookies", "permissions", "nothing", "back to general"}, null, 2, i -> {
                    d.dismiss();
                    if (i == 0) {
                        t.clearSiteData(Tab.host(t.url));
                        if (t.web != null) {
                            t.web.reload();
                        }
                        toast("cookies for " + site + " cleared ✧");
                    } else if (i == 1) {
                        SitePrompts.reset(this, t.url);
                        toast("I'll ask everything again for " + site + " ✧");
                    } else {
                        SiteRules.reset(this, site);
                        for (Tab x : allTabs()) {
                            if (SiteRules.siteOf(x.url).equals(site)) {
                                x.setRule(SiteRules.ADS, Store.ads(this));
                                x.applyDark();
                            }
                        }
                        updateBook();
                        toast("back to general ✧");
                    }
                })));
        body.addView(clean);

        int max = getResources().getDisplayMetrics().heightPixels * 78 / 100;
        int height = Ui.dp(this, 460);
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        // the middle scrolls when it goes past the ceiling; when closed, the sheet is short
        FrameLayout cap = new FrameLayout(this) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max - Ui.dp(MainActivity.this, 130), View.MeasureSpec.AT_MOST));
            }
        };
        sheet.removeView(sv);
        cap.addView(sv, new FrameLayout.LayoutParams(-1, -2));
        sheet.addView(cap, new LinearLayout.LayoutParams(-1, -2));
        root.addView(sheet, sheetLp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.55f);
        sheet.setTranslationY(height);
        d.show();
        sheet.animate().translationY(0f).setDuration(120).setInterpolator(DECEL2);
    }

    private static final int ROSE = 0xFFE58AA0;

    private void miniSec(LinearLayout body, String text) {
        TextView s = Ui.label(this, text, 13, Ui.BLUSH);
        s.setGravity(Gravity.START);
        s.setTypeface(Ui.serifItalic());
        s.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        body.addView(s);
    }

    private View divider(int side) {
        View v = new View(this);
        v.setBackgroundColor(Ui.a(Ui.TEXT, 0x14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
        lp.setMargins(side, 0, side, 0);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout.LayoutParams dividerLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
        lp.topMargin = Ui.dp(this, 14);
        return lp;
    }

    private void applyDanbooruAll() {
        for (Tab x : allTabs()) {
            x.applyDanbooru();
        }
    }

    private TextView smallLabel(String text) {
        TextView s = Ui.label(this, text, 11, Ui.DIM);
        s.setGravity(Gravity.START);
        s.setTypeface(Ui.medium());
        s.setLetterSpacing(0.08f);
        s.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), 0, Ui.dp(this, 4));
        return s;
    }

    /** Rows of pills; the lit one turns gold. Returns the set; repainting is up to the clicks. */
    private LinearLayout chipGroup(String[] names, int perRow, java.util.function.IntPredicate on, java.util.function.IntConsumer click) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView[] chips = new TextView[names.length];
        Runnable paint = () -> {
            for (int i = 0; i < chips.length; i++) {
                boolean sel = on.test(i);
                chips[i].setTextColor(sel ? Ui.BAR : Ui.DIM);
                chips[i].setBackground(Ui.round(sel ? Ui.HONEY : Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 16)));
            }
        };
        LinearLayout row = null;
        for (int i = 0; i < names.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.bottomMargin = Ui.dp(this, 6);
                col.addView(row, rl);
            }
            final int idx = i;
            TextView c = Ui.label(this, names[i], 12, Ui.DIM);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
            c.setOnClickListener(v -> {
                click.accept(idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
            });
            Ui.press(c);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            cl.rightMargin = Ui.dp(this, 5);
            row.addView(c, cl);
            chips[i] = c;
        }
        paint.run();
        col.setTag(paint);
        return col;
    }

    /** Danbooru filter sheet: order, period, rating and score to add to the search without typing. */
    void danbooruFilter(Tab t) {
        if (t.web == null) {
            return;
        }
        Uri page = Uri.parse(t.url);
        java.util.List<String> tags = new java.util.ArrayList<>();
        String raw = page.getQueryParameter("tags");
        if (raw != null) {
            for (String x : raw.trim().split("\\s+")) {
                if (!x.isEmpty()) {
                    tags.add(x);
                }
            }
        }
        Runnable[] show = new Runnable[1];
        LinearLayout body = openSheet("filters", "add to the search without typing", 74, show);
        Dialog dlg = sheetDialog;
        TextView query = Ui.label(this, "", 13, Ui.HONEY);
        query.setGravity(Gravity.START);
        query.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), 0, Ui.dp(this, 2));
        body.addView(query);
        java.util.List<LinearLayout> groups = new java.util.ArrayList<>();
        Runnable repaint = () -> {
            query.setText(tags.isEmpty() ? "no filters" : String.join(" ", tags));
            for (LinearLayout g : groups) {
                ((Runnable) g.getTag()).run();
            }
        };
        int year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        String[] years = new String[4];
        String[] yearTags = new String[4];
        for (int i = 0; i < 4; i++) {
            years[i] = String.valueOf(year - i);
            yearTags[i] = "date:" + (year - i) + "-01-01.." + (year - i + 1) + "-01-01";
        }
        filterGroup(body, "order", new String[]{"Rank", "Score", "Favorites", "Recent", "Random", "Commented"},
                new String[]{"order:rank", "order:score", "order:favcount", "order:change", "order:random", "order:comment"}, "order:", 3, tags, groups, repaint);
        filterGroup(body, "period", new String[]{"Day", "Week", "Month", "Year"}, new String[]{"age:<1d", "age:<1w", "age:<1mo", "age:<1y"}, "(age|date):", 4, tags, groups, repaint);
        filterGroup(body, null, years, yearTags, "(age|date):", 4, tags, groups, repaint);
        filterGroup(body, "rating", new String[]{"General", "Sensitive", "Questionable", "Explicit"},
                new String[]{"rating:g", "rating:s", "rating:q", "rating:e"}, "rating:", 2, tags, groups, repaint);
        filterGroup(body, "min score", new String[]{"10+", "50+", "100+", "500+"}, new String[]{"score:>=10", "score:>=50", "score:>=100", "score:>=500"}, "score:", 4, tags, groups, repaint);
        repaint.run();
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, Ui.dp(this, 16), 0, 0);
        TextView clear = Ui.label(this, "clear", 15, Ui.TEXT);
        clear.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(this, 22)));
        clear.setOnClickListener(v -> {
            tags.removeIf(x -> x.matches("(order|age|date|rating|score):.*"));
            repaint.run();
        });
        Ui.press(clear);
        TextView go = Ui.label(this, "search", 15, Ui.BAR);
        go.setBackground(Ui.round(Ui.HONEY, Ui.dp(this, 22)));
        go.setOnClickListener(v -> {
            dlg.dismiss();
            String q = String.join(" ", tags);
            if (t.web != null) {
                t.web.loadUrl("https://" + page.getHost() + "/posts" + (q.isEmpty() ? "" : "?tags=" + Uri.encode(q)));
            }
        });
        Ui.press(go);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
        cl.rightMargin = Ui.dp(this, 8);
        actions.addView(clear, cl);
        actions.addView(go, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 2f));
        body.addView(actions);
        show[0].run();
    }

    /** A group of pills where only one counts (whatever leaves is what matches clear). */
    private void filterGroup(LinearLayout body, String title, String[] names, String[] values, String clear, int perRow,
                             java.util.List<String> tags, java.util.List<LinearLayout> groups, Runnable repaint) {
        if (title != null) {
            body.addView(smallLabel(title));
        }
        LinearLayout g = chipGroup(names, perRow, i -> tags.contains(values[i]), i -> {
            boolean was = tags.contains(values[i]);
            tags.removeIf(x -> x.matches(clear + ".*"));
            if (!was) {
                tags.add(values[i]);
            }
            repaint.run();
        });
        groups.add(g);
        body.addView(g);
    }

    /** Thin-stroke icon by name. */
    private View gicon(String key, int color) {
        switch (key) {
            case "ads": return new Icons(this, Icons.SHIELD, color);
            case "dark": return new Icons(this, Icons.MOON, color);
            case "desktop": return new Icons(this, Icons.DESKTOP, color);
            case "login": return new Icons(this, Icons.KEY, color);
            case "lock": return new Icons(this, Icons.LOCK, color);
            case "trash": return new Icons(this, Icons.TRASH, color);
            case "home": return new Icons(this, Icons.HOME, color);
            case "mic": return new Icons(this, Icons.MIC, color);
            case "location": return new Icons(this, Icons.PIN, color);
            case "ban": return new Icons(this, Icons.BAN, color);
            case "download": return new Icons(this, Icons.DOWNLOAD, color);
            default: break;
        }
        int k;
        switch (key) {
            case "js": k = BrowserIcon.CODE; break;
            case "noimg": k = BrowserIcon.IMAGE_OFF; break;
            case "camera": k = BrowserIcon.CAMERA; break;
            case "reset": k = BrowserIcon.ROTATE; break;
            case "images": k = BrowserIcon.IMAGES; break;
            case "scroll": k = BrowserIcon.ARROW_DOWN; break;
            case "film": k = BrowserIcon.FILM; break;
            case "sort": k = BrowserIcon.SORT_DOWN; break;
            default: k = BrowserIcon.SEARCH; break;
        }
        BrowserIcon b = new BrowserIcon(this, k, color);
        b.setThin();
        return b;
    }

    private View sized(View v, int dp) {
        FrameLayout f = new FrameLayout(this);
        f.addView(v, new FrameLayout.LayoutParams(Ui.dp(this, dp), Ui.dp(this, dp), Gravity.CENTER));
        return f;
    }

    /** A settings row: icon in a soft circle, name and the switch. */
    private View row(String icon, String name, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        r.setMinimumHeight(Ui.dp(this, 48));
        FrameLayout dot = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable orb = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.a(Ui.ACCENT, 0x2A), Ui.a(Ui.PINK, 0x12)});
        orb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        orb.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.ACCENT, 0x30));
        dot.setBackground(orb);
        dot.addView(gicon(icon, Ui.ACCENT), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView n = Ui.label(this, name, 15, Ui.TEXT);
        n.setGravity(Gravity.START);
        n.setTypeface(Ui.medium());
        n.setLetterSpacing(0.005f);
        n.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Flip f = new Ui.Flip(this, on);
        r.addView(f);
        r.setOnClickListener(v -> {
            boolean now = !f.isOn();
            f.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            change.accept(now);
        });
        Ui.press(r);
        return r;
    }

    private LinearLayout ruleRows(Tab t, String[] keys, String[] names, String[] icons) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        col.setBackground(siteCard());
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            col.addView(row(icons[i], names[i], t.rule(key), on -> {
                t.setRule(key, on);
                updateBook();
                updateLock();
            }));
        }
        return col;
    }

    /** Camera, microphone or location: three positions (block, ask, allow) in a single selector. */
    private View permRow(String url, String kind) {
        String icon = SitePrompts.CAMERA_KIND.equals(kind) ? "camera" : SitePrompts.MIC_KIND.equals(kind) ? "mic" : "location";
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        r.setMinimumHeight(Ui.dp(this, 48));
        FrameLayout lead = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable orb = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.a(Ui.ACCENT, 0x2A), Ui.a(Ui.PINK, 0x12)});
        orb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        orb.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.ACCENT, 0x30));
        lead.setBackground(orb);
        r.addView(lead, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView n = Ui.label(this, SitePrompts.name(kind), 15, Ui.TEXT);
        n.setGravity(Gravity.START);
        n.setTypeface(Ui.medium());
        n.setLetterSpacing(0.005f);
        n.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout seg = new LinearLayout(this);
        android.graphics.drawable.GradientDrawable track = Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 19));
        track.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.TEXT, 0x14));
        seg.setBackground(track);
        seg.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        FrameLayout[] cells = new FrameLayout[3];
        int[] state = {SitePrompts.get(this, url, kind)};
        int bad = Ui.light() ? 0xFFC0395A : ROSE;
        Runnable paint = () -> {
            lead.removeAllViews();
            lead.addView(gicon(icon, Ui.ACCENT), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
            for (int i = 0; i < 3; i++) {
                boolean sel = state[0] == i;
                int fg = sel ? (i == 0 ? Ui.TEXT : i == 2 ? bad : Ui.BAR) : Ui.DIM;
                cells[i].removeAllViews();
                cells[i].setBackground(sel ? Ui.round(i == 1 ? Ui.HONEY : i == 2 ? Ui.a(bad, 0x30) : Ui.a(Ui.TEXT, 0x26), Ui.dp(this, 16)) : null);
                if (i == 0) {
                    TextView q = Ui.label(this, "?", 17, fg);
                    q.setTypeface(Ui.mediumBold());
                    cells[i].addView(q, new FrameLayout.LayoutParams(-1, -1));
                } else {
                    cells[i].addView(gicon(i == 1 ? icon : "ban", fg), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
                }
            }
            String s = state[0] == 1 ? "allowed" : state[0] == 2 ? "blocked" : "ask";
            r.setContentDescription(SitePrompts.name(kind) + ": " + s);
        };
        // the order on screen: blocked, ask and allowed (the site icon goes at the end)
        int[] ordem = {2, 0, 1};
        for (int k = 0; k < ordem.length; k++) {
            final int value = ordem[k];
            cells[value] = new FrameLayout(this);
            cells[value].setOnClickListener(v -> {
                state[0] = value;
                SitePrompts.put(this, url, kind, value);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
            });
            seg.addView(cells[value], new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 32)));
        }
        paint.run();
        r.addView(seg);
        return r;
    }

    /** Footer button: icon on top, name below. The highlighted one has a very light copper background. */

    /** The theme dot: its background with the main color around it. */
    private android.graphics.drawable.Drawable themeDot(int i) {
        int[] c = Ui.palette(i);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[0], c[4], c[6]});
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setStroke(Ui.dp(this, 1), 0x66FFFFFF);
        return dot;
    }

    private View themeRow() {
        View mark = new View(this);
        mark.setBackground(themeDot(Ui.theme));
        LinearLayout row = pickRow(mark, "theme", Ui.THEME_NAMES[Ui.theme]);
        row.setOnClickListener(v -> themeWheel());
        slideRow(row, valueOf(row), Ui.THEME_NAMES, Ui.theme, this::applyTheme);
        return row;
    }

    /** Stays open so you can try one theme after another; leave by tapping outside or on the chosen one. */
    private void themeWheel() {
        android.graphics.drawable.Drawable[] dots = new android.graphics.drawable.Drawable[Ui.THEME_NAMES.length];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = themeDot(i);
        }
        // No title on the theme wheel: the dots say it all, and the word over the glass looked ghosted.
        glassWheel(-1, "", Ui.THEME_NAMES, dots, Ui.theme, i -> {
            // applying rebuilds the settings; the choice reopens on top of them, already with the new colors
            applyTheme(i);
            themeWheel();
        });
    }

    private void applyTheme(int idx) {
        boolean wasLight = Ui.light();
        Store.theme(this, idx);
        Ui.apply(idx);
        boolean flip = wasLight != Ui.light();
        if (flip) {
            setTheme(Ui.light() ? R.style.AppThemeLight : R.style.AppTheme);
            // The pages need to ask again whether it's light or dark; reload only the current one now,
            // the others when they are opened (not everything at once, which used to freeze the theme switch).
            for (Tab x : allTabs()) {
                x.applyDark();
                if (x.web != null) {
                    x.darkStale = true;
                }
            }
        }
        reskin();
    }

    /** Swaps the colors without restarting: rebuilds only the frame (bar, panels) and puts the open page back in place. */
    private void reskin() {
        reskin(true);
    }

    private void reskin(boolean say) {
        applyMotion();
        closePinSearch();
        if (autoPulse != null) {
            autoPulse.cancel();
            autoPulse = null;
        }
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BAR);
        lightBars();
        // The open settings stay in view while the new frame is built underneath; only then is the sheet swapped.
        final boolean reopen = settingsDialog != null && settingsDialog.isShowing();
        final int reopenY = reopen && settingsScroll != null ? settingsScroll.getScrollY() : 0;
        final String reopenCat = settingsCat;
        Tab keep = cur;
        if (keep != null && keep.web != null && keep.web.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) keep.web.getParent()).removeView(keep.web);
        }
        cur = null;
        buildUi();
        select(keep);
        if (keep != null && keep.isHome()) {
            keep.loadHome();
        }
        if (reopen) {
            Dialog old = settingsDialog;
            settingsDialog = null;
            try {
                old.dismiss();
            } catch (RuntimeException ignored) {
            }
            settingsRestoreY = reopenY;
            showSettings(reopenCat);
        }
        if (say && !reopen) {
            toast("changed outfits ✧");
        }
    }

    /** Settings: what comes on by default, in groups. The lines all start off. */
    private void showSettings(String cat) {
        if (HOME_CAT.equals(cat)) {
            showSettingsHome();
            return;
        }
        final boolean fresh = !Store.flag(this, "oldsettings", false);
        oneTone = true;
        final boolean sub0 = cat != null && fresh;
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rr = Ui.dp(this, 30);
        int pad = Ui.dp(this, 14);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.setElevation(Ui.dp(this, 20));
        if (sub0) {
            // Subscreen of the new menu: floating sheet with the same gradient as the menu, and back goes to the menu.
            android.graphics.drawable.GradientDrawable sg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(Ui.BAR, Ui.ACCENT, 0.24f), mix(Ui.BG, Ui.ACCENT, 0.06f)});
            sg.setCornerRadius(Ui.dp(this, 32));
            sg.setStroke(Ui.dp(this, 1), Ui.a(Ui.ACCENT, 0x44));
            sheet.setBackground(sg);
            sheet.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        } else {
            sheet.setBackgroundColor(Ui.BAR);
            sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + rr, rr);
                }
            });
        }
        sheet.setClipToOutline(true);
        FrameLayout hero = new FrameLayout(this);
        // clean header: no photo, just the title, the summary and the round buttons

        View handle = new View(this);
        handle.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x66), Ui.dp(this, 2)));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 4), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.topMargin = Ui.dp(this, 9);
        hero.addView(handle, hp);
        TextView backTo = Ui.label(this, sub0 ? "‹" : "‹ settings", sub0 ? 24 : 13, Ui.TEXT);
        backTo.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        backTo.setBackground(Ui.round(sub0 ? Ui.a(Ui.TEXT, 0x1A) : Ui.a(Ui.PANEL, 0x99), Ui.dp(this, sub0 ? 20 : 15)));
        backTo.setOnClickListener(v -> {
            d.dismiss();
            showSettings();
        });
        Ui.press(backTo);
        FrameLayout.LayoutParams btp = sub0 ? new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER_VERTICAL | Gravity.START)
                : new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        if (sub0) {
            btp.setMargins(Ui.dp(this, 12), Ui.dp(this, 6), 0, 0);
            backTo.setPadding(0, 0, 0, Ui.dp(this, 3));
        } else {
            btp.setMargins(0, Ui.dp(this, 16), Ui.dp(this, 14), 0);
        }
        if (cat != null) {
            hero.addView(backTo, btp);
        }
        // Little ball to go to the new menu or the old one.
        if (cat == null) {
            FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.BOTTOM | Gravity.END);
            mp.setMargins(0, 0, pad + Ui.dp(this, 2), Ui.dp(this, 10));
            hero.addView(modeBubble(d, true), mp);
        }
        // Back from the phone: from the subscreen it goes back to the menu; only tapping outside exits.
        if (sub0) {
            d.setOnKeyListener((dd, key, ev) -> {
                if (key == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                    d.dismiss();
                    showSettingsHome();
                    return true;
                }
                return key == android.view.KeyEvent.KEYCODE_BACK;
            });
        }
        TextView title = Ui.label(this, cat == null ? "Settings" : cat, 26, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setTypeface(Ui.medium());
        TextView sub = Ui.label(this, sub0 ? "" : cat != null ? "what starts on or off" : "shield " + Shield.count(this) + " of " + Shield.KEYS.length + " · theme " + Ui.THEME_NAMES[Store.theme(this)] + " · " + Store.favs(this).size() + " favorites", 12, Ui.DIM);
        sub.setGravity(Gravity.START);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(title);
        words.addView(sub);
        if (sub0) {
            sub.setVisibility(View.GONE);
            title.setText(cat.substring(0, 1).toUpperCase() + cat.substring(1));
            title.setTypeface(Ui.medium());
        }
        FrameLayout.LayoutParams wp = sub0 ? new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START)
                : new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        if (sub0) {
            wp.setMargins(Ui.dp(this, 62), Ui.dp(this, 6), 0, 0);
        } else {
            wp.setMargins(pad + Ui.dp(this, 6), 0, 0, Ui.dp(this, 10));
        }
        hero.addView(words, wp);
        if ("appearance".equals(cat)) {
            TextView reset = Ui.label(this, "↺", 20, Ui.HONEY);
            reset.setGravity(Gravity.CENTER);
            reset.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x1A), Ui.dp(this, 20)));
            reset.setContentDescription("back to default");
            reset.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                restoreMyDefault();
            });
            Ui.press(reset);
            FrameLayout.LayoutParams rsp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40),
                    (sub0 ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM) | Gravity.END);
            rsp.setMargins(0, sub0 ? Ui.dp(this, 6) : 0, Ui.dp(this, 12), sub0 ? 0 : Ui.dp(this, 10));
            hero.addView(reset, rsp);
        }
        sheet.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, sub0 ? 60 : 84)));

        settingsTextCache = new java.util.HashMap<>();
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        android.widget.HorizontalScrollView jumpScroll = new android.widget.HorizontalScrollView(this);
        jumpScroll.setHorizontalScrollBarEnabled(false);
        jumpScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        jumpScroll.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 4));
        jumpScroll.setClipToPadding(false);
        LinearLayout jumpBar = new LinearLayout(this);
        jumpBar.setGravity(Gravity.CENTER_VERTICAL);
        jumpScroll.addView(jumpBar);
        if (cat == null) {
            sheet.addView(jumpScroll, new LinearLayout.LayoutParams(-1, -2));
        }
        EditText find = new EditText(this);
        find.setVisibility(View.GONE);
        find.setSingleLine();
        find.setHint("search a setting");
        find.setHintTextColor(Ui.DIM);
        find.setTextColor(Ui.TEXT);
        find.setTextSize(14);
        find.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(this, 22)));
        find.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        if (cat == null) {
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 44));
            fp.setMargins(pad, Ui.dp(this, 6), pad, Ui.dp(this, 4));
            sheet.addView(find, fp);
        }
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        final String[] lastFilter = {""};
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                // IME composition/autocorrect can re-send the same text: filtering is deterministic, skip the repeat.
                String q = e.toString().trim().toLowerCase();
                if (q.equals(lastFilter[0])) {
                    return;
                }
                lastFilter[0] = q;
                filterSettings(body, q);
            }
        });

        // Only the open category is built: the others don't even exist in the view tree.
        final boolean wantAll = cat == null;
        final boolean wantApp = wantAll || "appearance".equals(cat);
        final boolean wantNav = wantAll || "navigation".equals(cat);
        final boolean wantPriv = wantAll || "privacy".equals(cat);
        cute = "privacy".equals(cat);
        final boolean wantSites = wantAll || "sites".equals(cat);

        // The sheet shows up first; the rows (dozens of views, thumbnails and wheels) are built right after, on the next main loop turn.
        final Runnable fill = () -> {
        if (settingsDialog != d) {
            return;
        }
        if (cat == null) {
        // Simple mode: a card at the top, well in sight.
        LinearLayout simpleCard = new LinearLayout(this);
        simpleCard.setGravity(Gravity.CENTER_VERTICAL);
        simpleCard.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        simpleCard.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 22)));
        simpleCard.addView(new Icons(this, Icons.FEED, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        LinearLayout sw0 = new LinearLayout(this);
        sw0.setOrientation(LinearLayout.VERTICAL);
        sw0.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView st0 = Ui.label(this, "simple mode", 16, Ui.TEXT);
        st0.setGravity(Gravity.START);
        st0.setTypeface(Ui.medium());
        TextView sn0 = Ui.label(this, "no photos, strips and lines. ads stay blocked", 12, Ui.DIM);
        sn0.setGravity(Gravity.START);
        sw0.addView(st0);
        sw0.addView(sn0);
        simpleCard.addView(sw0, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Toggle simpleTg = new Ui.Toggle(this, Store.simple(this));
        simpleCard.addView(simpleTg);
        simpleCard.setOnClickListener(v -> {
            boolean now = !simpleTg.isOn();
            simpleTg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            Store.simple(this, now);
            reskin(false);
        });
        Ui.press(simpleCard);
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-1, -2);
        scp.setMargins(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 2));
        body.addView(simpleCard, scp);
        }

        if (wantApp) {
        section(body, "appearance", "theme, bar and favorites");
        sectionColor = colorOf("bar");
        subhead(body, "layout");
        LinearLayout layG = group(body);
        layG.addView(layoutRow());

        subhead(body, "when scrolling");
        LinearLayout hideG = group(body);
        hideG.addView(hideRow());
        hideG.addView(topButtonsRow());

        subhead(body, "tabs");
        LinearLayout tabG = group(body);
        tabG.addView(toggleRow("i:tabs", "Show tabs at the top", "Display tabs side by side", Store.flag(this, "tabstrip", true), on -> {
            Store.setFlag(this, "tabstrip", on);
            reskin(false);
        }));
        // Tab style: two clear options instead of a confusing on/off switch.
        LinearLayout tabStyle = new LinearLayout(this);
        tabStyle.setOrientation(LinearLayout.VERTICAL);
        tabStyle.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 4));
        TextView tsTitle = Ui.label(this, "tab style", 15, Ui.TEXT);
        tsTitle.setGravity(Gravity.START);
        tsTitle.setTypeface(Ui.medium());
        TextView tsSub = Ui.label(this, "with photo shows the card with the tab's image; thin strip is just the icons", 12, Ui.DIM);
        tsSub.setGravity(Gravity.START);
        tsSub.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
        tabStyle.addView(tsTitle);
        tabStyle.addView(tsSub);
        tabStyle.addView(choiceRow(new String[]{"thin strip", "with photo"}, Store.tabPhoto(this) ? 1 : 0, i -> {
            Store.tabPhoto(this, i == 1);
            Store.setFlag(this, "tabmode_thin1", true);
            reskin(false);
        }));
        tabG.addView(tabStyle);
        tabG.addView(toggleRow("i:tabs", "names on tabs", "off: just the icon, more fit", Store.flag(this, "tabnames", false), on -> {
            Store.setFlag(this, "tabnames", on);
            if (strip != null) {
                strip.refresh();
            }
        }));

        subhead(body, "favorites");
        LinearLayout favG = group(body);
        favG.addView(favRows());

        sectionColor = colorOf("theme");
        LinearLayout themeG = group(body);
        themeG.addView(themeRow());
        themeG.addView(toggleRow("☾", "dark everywhere", "darkens pages that have no dark mode; each site can change its own", Store.dark(this), on -> {
            Store.dark(this, on);
            for (Tab x : allTabs()) {
                x.applyDark();
            }
        }));

        // How I want the bar, the favorites and the download notice: each with a thumbnail, and they stay here, without closing settings.
        sectionColor = colorOf("theme");
        subhead(body, "top bar");
        LinearLayout barPick = group(body);
        barPick.addView(barRow());
        subhead(body, "three-dot menu");
        LinearLayout menuPick = group(body);
        menuPick.addView(choiceRow(new String[]{"new", "old"}, Store.flag(this, "menu_classic", true) ? 1 : 0,
                i -> Store.setFlag(this, "menu_classic", i == 1)));
        subhead(body, "download notice");
        LinearLayout noticePick = group(body);
        noticePicker(noticePick);
        }

        if (wantNav) {
        // opened on its own, the sheet already has the name at the top
        sectionColor = colorOf("navigation");
        if (cat == null) {
            section(body, "navigation", null);
        }
        Runnable pages = () -> {
            for (Tab x : allTabs()) {
                x.applyPager();
            }
        };
        subhead(body, "search and text size");
        LinearLayout nav = group(body);
        nav.addView(engineRow());
        nav.addView(sizeRow());

        subhead(body, "tabs");
        group(body).addView(clipRow());
        tilePair(body, switchTile("i:tabs", "reopen on return", Store.flag(this, "restore", true), on -> Store.setFlag(this, "restore", on)),
                switchTile("❐", "warn about duplicates", Smart.on(this, Smart.REUSE), on -> Smart.set(this, Smart.REUSE, on)));

        subhead(body, "switching pages");
        tilePair(body, switchTile("‹", "‹ › buttons", Store.flag(this, "pager_buttons", true), on -> {
            Store.setFlag(this, "pager_buttons", on);
            pages.run();
        }), switchTile("⇆", "drag sideways", Store.flag(this, "swipe_pages", true), on -> {
            Store.setFlag(this, "swipe_pages", on);
            pages.run();
        }));

        subhead(body, "videos and downloads");
        group(body).addView(folderRow());
        tilePair(body, switchTile("▶", "own player", Store.flag(this, "player_overlay", true), on -> Store.setFlag(this, "player_overlay", on)),
                switchTile("i:link", "copy link", Store.flag(this, "media_links", true), on -> {
                    Store.setFlag(this, "media_links", on);
                    pages.run();
                }));

        subhead(body, "extras");
        tilePair(body, switchTile("i:spark", "count in the address", Smart.on(this, Smart.CALC), on -> Smart.set(this, Smart.CALC, on)),
                switchTile("i:sun", "screen always on", Store.flag(this, "keepon", false), on -> {
                    Store.setFlag(this, "keepon", on);
                    keepOn();
                }));

        subhead(body, "screen");
        group(body).addView(orientRow());
        }

        if (wantPriv) {
        sectionColor = colorOf("protection");
        if (cat == null) {
            section(body, "protection", null);
        }
        // 1) the maximum protection, the scoreboard, scams and ads and then each group of the shield
        LinearLayout shieldBox = new LinearLayout(this);
        shieldBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(shieldBox, new LinearLayout.LayoutParams(-1, -2));
        fillShield(shieldBox, b -> {
            subhead(b, "scams and ads");
            LinearLayout safe = group(b);
            safe.addView(toggleRow("!", "warn about scams and viruses", null, Store.dangerSites(this), on -> {
                Store.dangerSites(this, on);
                if (on) {
                    Threats.refresh(this);
                }
            }));
            safe.addView(toggleRow("☂", "ads? leaked", null, Store.ads(this), on -> Store.ads(this, on)));
            // the riskiest one comes right here, separate and off from the factory
            subhead(b, "the riskiest");
            LinearLayout risky = group(b);
            risky.addView(toggleRow("❁", "clear everything on exit", null,
                    Shield.on(this, Shield.WIPE) && Shield.on(this, Shield.HIST), on -> {
                        Shield.set(this, Shield.WIPE, on);
                        Shield.set(this, Shield.HIST, on);
                    }));
        });
        // 2) clean link and the cleaning right away
        sectionColor = colorOf("protection");
        subhead(body, "link and cleaning");
        linkAndClean(group(body));
        }

        if (wantSites) {
        final java.util.List<String> custom = SiteRules.sites(this);
        section(body, "sites", custom.isEmpty() ? "none with its own setting yet" : "the ones that don't follow the general one");
        subhead(body, "x (twitter)");
        LinearLayout xg = group(body);
        xg.addView(toggleRow("𝕏", "lighter x", "no blurs, transitions and telemetry; hides sponsored posts; applies on reload", Store.flag(this, "x_lite", true), on -> Store.setFlag(this, "x_lite", on)));
        xg.addView(toggleRow("⊘", "block on x", "button next to each name; applies on reload", Store.flag(this, "x_block", true), on -> Store.setFlag(this, "x_block", on)));
        if (!custom.isEmpty()) {
            LinearLayout sg = group(body);
            for (String s : custom) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
                row.addView(siteIcon(s, "▣", false), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
                LinearLayout w = new LinearLayout(this);
                w.setOrientation(LinearLayout.VERTICAL);
                w.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
                TextView n = Ui.label(this, s, 14, Ui.TEXT);
                n.setGravity(Gravity.START);
                w.addView(n);
                TextView ds = Ui.label(this, SiteRules.describe(this, s), 11, Ui.DIM);
                ds.setGravity(Gravity.START);
                w.addView(ds);
                row.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
                View x = Ui.badge(this, "✕", 30, 12, Ui.DIM, Ui.a(Ui.PANEL, 0x66));
                x.setOnClickListener(v -> {
                    SiteRules.reset(this, s);
                    sg.removeView(row);
                    for (Tab tb : allTabs()) {
                        if (SiteRules.siteOf(tb.url).equals(s)) {
                            tb.applyDark();
                        }
                    }
                    updateBook();
                });
                Ui.press(x);
                row.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
                sg.addView(row);
            }
        }
        }

        // Shortcuts at the top, like in the file manager: one chip per subject, and whatever is in view lights up.
        if (cat == null) {
            java.util.List<View> heads = new java.util.ArrayList<>();
            java.util.List<TextView> chipViews = new java.util.ArrayList<>();
            int[] colors = {0xFFFF7EB6, 0xFFBF5AF2, 0xFF30D158, 0xFF64D2FF, 0xFFFF9F0A, 0xFFFF375F, 0xFF5E5CE6, 0xFF8E8E93, 0xFF34C759, 0xFFFFD60A};
            TextView lens = Ui.label(this, "⌕", 16, Ui.TEXT);
            lens.setGravity(Gravity.CENTER);
            lens.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 17)));
            lens.setOnClickListener(v -> {
                boolean open = find.getVisibility() != View.VISIBLE;
                find.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) {
                    find.requestFocus();
                    getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(find, 0);
                } else {
                    find.setText("");
                }
            });
            Ui.press(lens);
            if (settingsFindOpen) {
                settingsFindOpen = false;
                lens.post(lens::performClick);
            }
            jumpBar.addView(lens, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
            for (int i = 0; i < body.getChildCount(); i++) {
                View hv = body.getChildAt(i);
                if (!(hv.getTag() instanceof String) || hv.getContentDescription() == null) {
                    continue;
                }
                String label = hv.getContentDescription().toString();
                int color = colorOf(label);
                TextView chip = Ui.label(this, label, 14, Ui.TEXT);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    sv.smoothScrollTo(0, Math.max(0, hv.getTop() - Ui.dp(this, 4)));
                });
                Ui.press(chip);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
                cp.leftMargin = Ui.dp(this, 6);
                jumpBar.addView(chip, cp);
                heads.add(hv);
                chipViews.add(chip);
            }
            int[] lit = {-1};
            Runnable paintChips = () -> {
                int y = sv.getScrollY() + Ui.dp(this, 24);
                int at = 0;
                for (int i = 0; i < heads.size(); i++) {
                    if (heads.get(i).getTop() <= y) {
                        at = i;
                    }
                }
                if (at == lit[0]) {
                    return;
                }
                lit[0] = at;
                for (int i = 0; i < chipViews.size(); i++) {
                    chipViews.get(i).setBackground(Ui.round(i == at ? Ui.HONEY : Ui.a(Ui.TEXT, 0x12), Ui.dp(this, 17)));
                    chipViews.get(i).setTextColor(i == at ? Ui.BG : Ui.TEXT);
                }
                View c = chipViews.get(at);
                jumpScroll.smoothScrollTo(Math.max(0, c.getLeft() - Ui.dp(this, 60)), 0);
            };
            sv.setOnScrollChangeListener((v, x, y, ox, oy) -> paintChips.run());
            body.post(paintChips);
        }
        // Only the chosen category stays in view; the rest of the page stays built, hidden.
        String owner = cat;
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            if (child.getTag() instanceof String) {
                owner = (String) child.getTag();
            }
            child.setVisibility(cat == null || cat.equals(owner) ? View.VISIBLE : View.GONE);
        }
        };
        int height = getResources().getDisplayMetrics().heightPixels * (sub0 ? 70 : 82) / 100;
        FrameLayout.LayoutParams shp = new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM);
        // with the keyboard open the window shrinks: the sheet shrinks along, and the magnifier search stays in view
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int want = Math.min(height, Math.max(Ui.dp(this, 200), b - t));
            if (shp.height != want) {
                shp.height = want;
                sheet.setLayoutParams(shp);
            }
        });
        if (sub0) {
            shp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 28));
        }
        root.addView(sheet, shp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        // with the keyboard open the sheet rises along, and what you type in the magnifier stays in view
        win.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setWindowAnimations(0);
        win.setDimAmount(0.55f);
        settingsDialog = d;
        settingsScroll = sv;
        settingsCat = cat;
        d.setOnDismissListener(x -> {
            if (noticePreviewing) {
                noticePreviewing = false;
                DownloadNotice.stopPreview();
            }
            if (settingsDialog == d) {
                settingsDialog = null;
            }
            settingsTextCache = null;
        });
        if (settingsRestoreY >= 0) {
            // reopened by a theme change: shows up already in place, without rising again
            final int y = settingsRestoreY;
            settingsRestoreY = -1;
            d.show();
            body.post(() -> {
                fill.run();
                sv.scrollTo(0, y);
            });
            return;
        }
        sheet.setTranslationY(height);
        d.show();
        body.post(fill);
        sheet.animate().translationY(0f).setDuration(120).setInterpolator(DECEL2);
    }

    private Dialog settingsDialog;
    private ScrollView settingsScroll;
    private String settingsCat;
    /** The menu's magnifier opens the full screen with the settings search already showing. */
    private boolean settingsFindOpen;
    private int settingsRestoreY = -1;

    /** A row of options (only one chosen), in rows of three. */
    private static final String[] ZONE_FLAGS = {"📱", "🌐", "🇧🇷", "🇺🇸", "🇺🇸", "🇬🇧", "🇫🇷", "🇦🇪", "🇯🇵", "🇦🇺"};

    private String zoneName(int i) {
        return i == 0 ? "the device's" : Shield.ZONE_NAMES[i];
    }

    private static final java.time.format.DateTimeFormatter HM = java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    private String zoneClock(int i) {
        java.time.ZoneId id = i == 0 ? java.time.ZoneId.systemDefault() : java.time.ZoneId.of(Shield.ZONES[i]);
        return java.time.ZonedDateTime.now(id).format(HM);
    }

    /** Time zone row: shows the chosen one; tapping opens the wheel. */
    private View zoneRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int at = Shield.zone(this);
            row.removeAllViews();
            ImageView flag = new ImageView(this);
            flag.setImageDrawable(flagDisc(ZONE_FLAGS[at]));
            row.addView(flag, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            LinearLayout words = new LinearLayout(this);
            words.setGravity(Gravity.CENTER_VERTICAL);
            words.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
            TextView name = Ui.label(this, zoneName(at), 15, Ui.TEXT);
            name.setGravity(Gravity.START);
            name.setTypeface(Ui.medium());
            words.addView(name);
            TextView when = Ui.label(this, zoneClock(at), 14, Ui.DIM);
            when.setPadding(Ui.dp(this, 8), 0, 0, 0);
            when.setGravity(Gravity.START);
            words.addView(when);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(Ui.label(this, "›", 20, Ui.DIM));
            String[] zones = new String[Shield.ZONES.length];
            for (int i = 0; i < zones.length; i++) {
                zones[i] = zoneName(i);
            }
            slideRow(row, name, zones, at, i -> {
                Shield.setZone(this, i);
                for (Tab x : allTabs()) {
                    x.applyShield();
                }
                paint[0].run();
            });
        };
        paint[0].run();
        row.setOnClickListener(v -> pickZone(paint[0]));
        return row;
    }

    private void pickZone(Runnable chosen) {
        String[] names = new String[Shield.ZONES.length];
        android.graphics.drawable.Drawable[] icons = new android.graphics.drawable.Drawable[names.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = zoneName(i) + "  ·  " + zoneClock(i);
            icons[i] = flagDisc(ZONE_FLAGS[i]);
        }
        glassWheel(Icons.CLOCK, "what time the sites see", names, icons, Shield.zone(this), i -> {
            Shield.setZone(this, i);
            for (Tab x : allTabs()) {
                x.applyShield();
            }
            chosen.run();
        });
    }

    /**
     * Dragging the row to one side or the other switches the option right away (in a wheel), without opening the picker; tapping
     * still opens it. label is the text showing the current option and follows the finger.
     */
    private void slideRow(View row, TextView label, String[] names, int at, java.util.function.IntConsumer pick) {
        float[] from = new float[2];
        boolean[] sliding = {false};
        int[] next = {at};
        CharSequence[] was = {null};
        int[] rest = {Ui.DIM};
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final int snapPx = Ui.dp(this, 56);
        final int tickPx = Ui.dp(this, 40);
        row.setOnTouchListener((v, e) -> {
            float dx = e.getRawX() - from[0];
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    from[0] = e.getRawX();
                    from[1] = e.getRawY();
                    sliding[0] = false;
                    next[0] = at;
                    was[0] = label.getText();
                    rest[0] = label.getCurrentTextColor();
                    v.animate().cancel();
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).start();
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!sliding[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(e.getRawY() - from[1])) {
                        sliding[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (sliding[0]) {
                        v.setTranslationX(Math.max(-snapPx, Math.min(snapPx, dx * 0.5f)));
                        // went past the point: already shows the name of the one coming in
                        int want = Math.abs(dx) < tickPx ? at
                                : at < 0 ? 0 : (at + (dx < 0 ? 1 : names.length - 1)) % names.length;
                        if (want != next[0]) {
                            next[0] = want;
                            label.setText(want == at ? was[0] : names[want]);
                            label.setTextColor(want == at ? rest[0] : Ui.HONEY);
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        }
                    }
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    boolean up = e.getActionMasked() == android.view.MotionEvent.ACTION_UP;
                    v.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(110).start();
                    if (up && !sliding[0]) {
                        v.performClick();
                    } else if (up && next[0] != at) {
                        int chosen = next[0];
                        v.post(() -> pick.accept(chosen));
                    } else {
                        label.setText(was[0]);
                        label.setTextColor(rest[0]);
                    }
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    /** The current option's text inside a pickRow row. */
    private static TextView valueOf(LinearLayout row) {
        return (TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(1);
    }

    /** Settings row like the time zone one: drawing, the name, the current value and the arrow. */
    private LinearLayout pickRow(View mark, String title, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, 56));
        row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView name = Ui.label(this, title, 15, Ui.TEXT);
        name.setGravity(Gravity.START);
        name.setTypeface(Ui.medium());
        words.addView(name);
        TextView now = Ui.label(this, value, 12, Ui.DIM);
        now.setGravity(Gravity.START);
        now.setTypeface(Ui.sansLight());
        words.addView(now);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.label(this, "›", 20, Ui.DIM));
        Ui.press(row);
        return row;
    }

    private static final String[] ENGINE_HOSTS = {"google.com", "duckduckgo.com", "search.brave.com"};

    private View engineRow() {
        FrameLayout box = new FrameLayout(this);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int at = engineIndex();
            box.removeAllViews();
            ImageView fav = new ImageView(this);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            fav.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 20)));
            fav.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            Favicons.into(this, ENGINE_HOSTS[at], fav, () -> { });
            LinearLayout row = pickRow(fav, "search engine", ENGINE_NAMES[at]);
            row.setOnClickListener(v -> {
                android.graphics.drawable.Drawable[] icons = new android.graphics.drawable.Drawable[ENGINE_HOSTS.length];
                for (int i = 0; i < icons.length; i++) {
                    android.graphics.Bitmap b = Favicons.peek(ENGINE_HOSTS[i]);
                    icons[i] = b == null ? new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                            : new android.graphics.drawable.BitmapDrawable(getResources(), b);
                }
                glassWheel(Icons.FIND, "search engine", ENGINE_NAMES, icons, engineIndex(), i -> {
                    Store.setNum(this, "engine", i);
                    paint[0].run();
                });
            });
            slideRow(row, valueOf(row), ENGINE_NAMES, at, i -> {
                Store.setNum(this, "engine", i);
                paint[0].run();
            });
            box.addView(row);
        };
        paint[0].run();
        // keeps the icons at hand for the wheel
        for (String host : ENGINE_HOSTS) {
            Favicons.ensure(this, host, () -> { });
        }
        return box;
    }

    private View sizeRow() {
        int[] zooms = {85, 100, 115, 130, 150};
        String[] names = {"tiny · 85%", "normal · 100%", "larger · 115%", "big · 130%", "huge · 150%"};
        FrameLayout box = new FrameLayout(this);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int found = 1;
            for (int i = 0; i < zooms.length; i++) {
                if (zooms[i] == Store.num(this, "textzoom", 100)) {
                    found = i;
                }
            }
            int at = found;
            box.removeAllViews();
            FrameLayout mark = new FrameLayout(this);
            mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
            mark.addView(new Icons(this, Icons.TEXTSIZE, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            LinearLayout row = pickRow(mark, "page size", names[at]);
            row.setOnClickListener(v -> glassWheel(Icons.TEXTSIZE, "page size", names, null, at, i -> {
                Store.setNum(this, "textzoom", zooms[i]);
                for (Tab x : allTabs()) {
                    if (x.web != null) {
                        x.web.getSettings().setTextZoom(zooms[i]);
                    }
                }
                paint[0].run();
            }));
            slideRow(row, valueOf(row), names, at, i -> {
                Store.setNum(this, "textzoom", zooms[i]);
                for (Tab x : allTabs()) {
                    if (x.web != null) {
                        x.web.getSettings().setTextZoom(zooms[i]);
                    }
                }
                paint[0].run();
            });
            box.addView(row);
        };
        paint[0].run();
        return box;
    }

    /** Screen orientation lock: automatic, portrait or landscape (roll or drag the row). */
    private View orientRow() {
        String[] names = {"automatic", "portrait", "landscape"};
        FrameLayout box = new FrameLayout(this);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int at = Store.orient(this);
            box.removeAllViews();
            FrameLayout mark = new FrameLayout(this);
            mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
            mark.addView(new BrowserIcon(this, BrowserIcon.ROTATE, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            LinearLayout row = pickRow(mark, "screen orientation", names[at]);
            row.setOnClickListener(v -> glassWheel(BrowserIcon.ROTATE, "screen orientation", names, null, at, i -> {
                Store.setOrient(this, i);
                applyOrientation();
                paint[0].run();
                toast("screen: " + names[i] + " ✧");
            }));
            slideRow(row, valueOf(row), names, at, i -> {
                Store.setOrient(this, i);
                applyOrientation();
                paint[0].run();
            });
            box.addView(row);
        };
        paint[0].run();
        return box;
    }

    /** Button that lights up and goes out in place of a switch. */
    private View switchTile(String icon, String name, boolean now, java.util.function.Consumer<Boolean> change) {
        LinearLayout tile = cleanTile(icon, name, Ui.HONEY);
        boolean[] on = {now};
        litTile(tile, Ui.HONEY, now);
        tile.setOnClickListener(v -> {
            on[0] = !on[0];
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            litTile(tile, Ui.HONEY, on[0]);
            change.accept(on[0]);
        });
        return tile;
    }

    private void tilePair(LinearLayout body, View left, View right) {
        LinearLayout row = new LinearLayout(this);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1f);
        rp.leftMargin = Ui.dp(this, 8);
        row.addView(right, rp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        body.addView(row, lp);
    }

    /**
     * Pick on the wheel, now in a sheet in the lock's style: seal, title and a smooth wheel (no photo and no 3D).
     * Scrolling and letting go on an option already counts and closes; tapping the one already there (or outside) just closes.
     */
    private void glassWheel(int seal, String description, String[] names, android.graphics.drawable.Drawable[] icons,
            int current, java.util.function.IntConsumer pick) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rr = Ui.dp(this, 30);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        // Empty description (the theme wheel): no title word. The panel is solid on every wheel (no glass).
        boolean bare = description == null || description.isEmpty();
        panel.setBackground(Ui.round(Ui.BAR, rr));
        panel.setClipToOutline(true);
        panel.setElevation(Ui.dp(this, 16));
        panel.setClickable(true);
        panel.setContentDescription(bare ? "theme" : description);

        View grab = new View(this);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(Ui.ACCENT, 0x99), Ui.a(Ui.PINK, 0x88)});
        gd.setCornerRadius(Ui.dp(this, 2));
        grab.setBackground(gd);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = Ui.dp(this, 11);
        panel.addView(grab, gp);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        if (seal >= 0) {
            FrameLayout halo = new FrameLayout(this);
            android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    new int[]{Ui.a(Ui.ACCENT, 0x30), Ui.a(Ui.PINK, 0x18)});
            ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            ring.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.ACCENT, 0x50));
            halo.setBackground(ring);
            FrameLayout badge = new FrameLayout(this);
            android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.ACCENT, Ui.PINK});
            face.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            face.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.a(Ui.TEXT, 0x30));
            badge.setBackground(face);
            badge.setElevation(Ui.dp(this, 3));
            badge.addView(new Icons(this, seal, Ui.BG), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            halo.addView(badge, new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.CENTER));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56));
            bp.rightMargin = Ui.dp(this, 12);
            head.addView(halo, bp);
        }
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        if (!bare) {
            TextView title = Ui.label(this, description, 18, Ui.TEXT);
            title.setGravity(Gravity.START);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setTypeface(Ui.medium());
            title.setLetterSpacing(0.01f);
            texts.addView(title, new LinearLayout.LayoutParams(-2, -2));
        }
        head.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout close = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable cbg = Ui.round(Ui.a(Ui.TEXT, 0x0A), Ui.dp(this, 17));
        cbg.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.TEXT, 0x24));
        close.setBackground(cbg);
        close.setContentDescription("close");
        close.addView(new Icons(this, Icons.CLOSE, Ui.DIM), new FrameLayout.LayoutParams(Ui.dp(this, 15), Ui.dp(this, 15), Gravity.CENTER));
        close.setOnClickListener(v -> d.dismiss());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        panel.addView(head, new LinearLayout.LayoutParams(-1, -2));

        View hair = new View(this);
        hair.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(Ui.ACCENT, 0x00), Ui.a(Ui.ACCENT, 0x50), Ui.a(Ui.PINK, 0x40), Ui.a(Ui.PINK, 0x00)}));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 1) / 2));
        hp.setMargins(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        panel.addView(hair, hp);

        int rows = Math.min(5, names.length | 1);
        int topTint = mix(Ui.BAR, Ui.ACCENT, 0.07f);
        FrameLayout box = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable wbg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topTint, Ui.BAR});
        wbg.setCornerRadius(Ui.dp(this, 22));
        wbg.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.TEXT, 0x14));
        box.setBackground(wbg);
        WheelView wheel = new WheelView(this, names, current, 48, rows, 16.5f, false);
        wheel.setSoft(Ui.ACCENT, Ui.PINK, Ui.TEXT);
        wheel.noFade();
        if (icons != null) {
            wheel.setIcons(icons);
        }
        wheel.setOnPick(i -> {
            if (!d.isShowing()) {
                return;
            }
            d.dismiss();
            // tapping the chosen one just closes
            if (i != current) {
                pick.accept(i);
            }
        });
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-1, wheel.wheelHeight());
        wl.setMargins(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        box.addView(wheel, wl);
        // No fade overlays over the wheel: the items show whole, nothing sits on top of the scrolling list.
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
        wlp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 16));
        panel.addView(box, wlp);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        plp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 12));
        root.addView(panel, plp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.58f);
        d.show();
        if (seal < 0) {
            panel.setTranslationY(0f);
            panel.setAlpha(1f);
            return;
        }
        panel.setTranslationY(Ui.dp(this, 180));
        panel.setAlpha(0.35f);
        panel.animate().translationY(0f).alpha(1f).setDuration(150)
                .setInterpolator(DECEL2).start();
    }

    /** The flag (system emoji) inside a light disc with a thin line around it. */
    private static final java.util.HashMap<String, android.graphics.Bitmap> FLAG_DISCS = new java.util.HashMap<>();

    private android.graphics.drawable.Drawable flagDisc(String flag) {
        int size = Ui.dp(this, 34);
        String key = size + "|" + flag;
        android.graphics.Bitmap bmp;
        synchronized (FLAG_DISCS) {
            bmp = FLAG_DISCS.get(key);
        }
        if (bmp == null) {
            bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(0x33FFFFFF);
            c.drawCircle(size / 2f, size / 2f, size / 2f - 1, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(this, 1));
            p.setColor(0x66FFFFFF);
            c.drawCircle(size / 2f, size / 2f, size / 2f - Ui.dp(this, 1), p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(size * 0.56f);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            c.drawText(flag, size / 2f, size / 2f - (p.ascent() + p.descent()) / 2f, p);
            synchronized (FLAG_DISCS) {
                FLAG_DISCS.put(key, bmp);
            }
        }
        return new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
    }

    private View choiceRow(String[] names, int selected, java.util.function.IntConsumer pick) {
        return choiceRow(names, null, selected, pick);
    }

    /** With hosts, each option gets the site's real icon next to the name. */
    private View choiceRow(String[] names, String[] hosts, int selected, java.util.function.IntConsumer pick) {
        // several text-only options become a wheel: where it stops already counts
        if (hosts == null && names.length >= 3) {
            WheelView wheel = new WheelView(this, names, selected, 40, 3, 15f, false);
            wheel.setAccent(Ui.HONEY, Ui.BAR);
            wheel.setOnPick(pick);
            FrameLayout glass = new FrameLayout(this);
            // dark in any theme: the wheel writes in white
            android.graphics.drawable.GradientDrawable back = Ui.round(Ui.a(Ui.glassBottom(), 0xC4), Ui.dp(this, 24));
            back.setStroke(Ui.dp(this, 1), 0x2EFFFFFF);
            glass.setBackground(back);
            glass.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
            glass.addView(wheel, new FrameLayout.LayoutParams(-1, wheel.wheelHeight()));
            FrameLayout out = new FrameLayout(this);
            out.setPadding(Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 8));
            out.addView(glass, new FrameLayout.LayoutParams(-1, -2));
            return out;
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 6));
        LinearLayout[] cells = new LinearLayout[names.length];
        TextView[] words = new TextView[names.length];
        int[] at = {selected};
        Runnable paint = () -> {
            for (int i = 0; i < cells.length; i++) {
                boolean on = i == at[0];
                android.graphics.drawable.GradientDrawable chipBg;
                if (on) {
                    chipBg = new android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.BLUSH});
                    chipBg.setCornerRadius(Ui.dp(this, 20));
                } else {
                    chipBg = Ui.round(Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 20));
                    chipBg.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x18));
                }
                cells[i].setBackground(chipBg);
                cells[i].setElevation(on ? Ui.dp(this, 2) : 0);
                words[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
        };
        int per = names.length > 5 ? 3 : names.length;
        for (int i = 0; i < names.length; i += per) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, Ui.dp(this, 4), 0, 0);
            for (int k = 0; k < per; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
                lp.leftMargin = k == 0 ? 0 : Ui.dp(this, 6);
                if (i + k >= names.length) {
                    row.addView(new View(this), lp);
                    continue;
                }
                final int idx = i + k;
                LinearLayout c = new LinearLayout(this);
                c.setGravity(Gravity.CENTER);
                TextView w = Ui.label(this, names[idx], 13, Ui.TEXT);
                w.setTypeface(Ui.medium());
                words[idx] = w;
                if (hosts != null) {
                    ImageView fav = new ImageView(this);
                    fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    fav.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 10)));
                    fav.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                    fav.setVisibility(View.GONE);
                    Favicons.into(this, hosts[idx], fav, () -> { });
                    LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20));
                    fp.rightMargin = Ui.dp(this, 6);
                    c.addView(fav, fp);
                }
                c.addView(w);
                c.setOnClickListener(v -> {
                    at[0] = idx;
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    paint.run();
                    pick.accept(idx);
                });
                Ui.press(c);
                cells[idx] = c;
                row.addView(c, lp);
            }
            col.addView(row);
        }
        paint.run();
        return col;
    }

    private void showSettings() {
        if (Store.flag(this, "oldsettings", false)) {
            showSettings(null);
        } else {
            showSettingsHome();
        }
    }

    private static final String HOME_CAT = "\u0001home";

    /** Simple mode: takes the time off every animation in the app (pages get the same via CSS). */
    private static java.lang.reflect.Method motionScale;
    private static boolean motionScaleLooked;

    private void applyMotion() {
        try {
            // the method lookup by reflection is done only once (it used to repeat on every reskin)
            if (!motionScaleLooked) {
                motionScaleLooked = true;
                motionScale = android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class);
            }
            if (motionScale != null) {
                motionScale.invoke(null, Store.simple(this) ? 0f : 1f);
            }
        } catch (Throwable ignored) {
            // no access: animations stay as they are
        }
    }

    /** So the other sheets can use the same settings gradient. */
    static int blend(int a, int b, float t) {
        return mix(a, b, t);
    }

    /** Goes back to the settings menu (the new one or the old one, as chosen). */
    void reopenSettings() {
        showSettings();
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = Math.round(Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = Math.round(Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    /** Round glass for the little balls at the top of settings: soft gradient and light line. */
    private android.graphics.drawable.GradientDrawable glassPill(int radiusPx) {
        android.graphics.drawable.GradientDrawable g = Ui.round(Ui.a(Ui.TEXT, 0x12), radiusPx);
        g.setStroke(Ui.dp(this, 1), Ui.a(Ui.HONEY, 0x59));
        return g;
    }

    /** Background of the area cards in settings: a flat veil of the text tone with a hairline. */
    private android.graphics.drawable.Drawable settingsCardBg(int accent, int radiusPx) {
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(Ui.HONEY, 0x73), Ui.a(Ui.BLUSH, 0x4D)});
        edge.setCornerRadius(radiusPx);
        android.graphics.drawable.GradientDrawable core = Ui.round(Ui.a(Ui.BAR, 0xF2), Math.max(0, radiusPx - Ui.dp(this, 1)));
        android.graphics.drawable.LayerDrawable both = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{edge, core});
        int line = Math.max(1, Ui.dp(this, 1));
        both.setLayerInset(1, line, line, line, line);
        return both;
    }

    /** Little ball in the corner: goes to the new menu (from inside the old one) or to the old one (from inside the new one). */
    private View modeBubble(Dialog d, boolean toNew) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(Ui.round(Ui.HONEY, Ui.dp(this, 20)));
        b.addView(new Icons(this, toNew ? Icons.GRID : Icons.LIST, Ui.light() ? 0xFFFFFFFF : Ui.BAR), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        b.setContentDescription(toNew ? "new menu" : "old menu");
        b.setOnClickListener(v -> {
            Store.setFlag(this, "oldsettings", !toNew);
            d.dismiss();
            if (toNew) {
                showSettingsHome();
            } else {
                showSettings(null);
            }
        });
        Ui.press(b);
        return b;
    }

    /** Card-button for an area on the settings home screen: gradient icon, name, value, summary and arrow. */
    private View settingsHomeCard(String title, String subtitle, String value, int iconId, int accent, Runnable action) {
        int ink = Ui.light() ? mix(accent, 0xFF000000, 0.45f) : accent;
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        android.graphics.drawable.GradientDrawable cardEdge = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(ink, 0xD9), Ui.a(ink, 0x59), Ui.a(Ui.BLUSH, 0x80)});
        cardEdge.setCornerRadius(Ui.dp(this, 22));
        android.graphics.drawable.GradientDrawable cardCore = Ui.round(Ui.a(Ui.BAR, 0xF2), Ui.dp(this, 21));
        android.graphics.drawable.LayerDrawable cardBg = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{cardEdge, cardCore});
        int cardLine = Math.max(1, Ui.dp(this, 1));
        cardBg.setLayerInset(1, cardLine, cardLine, cardLine, cardLine);
        card.setBackground(cardBg);
        card.setElevation(Ui.dp(this, 3));
        card.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        card.setClickable(true);
        card.setContentDescription(title + ", " + value);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.round(ink, Ui.dp(this, 20)));
        badge.addView(new Icons(this, iconId, 0xFFFFFFFF), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        card.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.label(this, title, 16, Ui.TEXT);
        name.setGravity(Gravity.START);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTypeface(Ui.medium());
        titleRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView chip = Ui.label(this, value, 11, ink);
        chip.setSingleLine(true);
        chip.setTypeface(Ui.medium());
        chip.setMaxWidth(Ui.dp(this, 110));
        chip.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        chip.setBackground(Ui.round(Ui.a(ink, 0x26), Ui.dp(this, 14)));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = Ui.dp(this, 6);
        titleRow.addView(chip, clp);
        words.addView(titleRow);
        TextView desc = Ui.label(this, subtitle, 12, Ui.DIM);
        desc.setGravity(Gravity.START);
        desc.setTypeface(Ui.sansLight());
        desc.setSingleLine(true);
        desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        desc.setPadding(0, Ui.dp(this, 1), 0, 0);
        words.addView(desc);
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout arrowBox = new FrameLayout(this);
        TextView arrow = Ui.label(this, "›", 20, Ui.DIM);
        arrow.setGravity(Gravity.CENTER);
        arrow.setPadding(0, 0, 0, Ui.dp(this, 2));
        arrowBox.addView(arrow, new FrameLayout.LayoutParams(-1, -1));
        card.addView(arrowBox, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));

        card.setOnClickListener(v -> action.run());
        Ui.press(card);
        return card;
    }

    private FrameLayout.LayoutParams bubbleParams() {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.TOP | Gravity.START);
        p.setMargins(Ui.dp(this, 14), Ui.dp(this, 14), 0, 0);
        return p;
    }

    /** Settings in a compact floating sheet: colors in pills at the top and area cards, each with its current value. */
    private void showSettingsHome() {
        oneTone = true;
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int rad = Ui.dp(this, 30);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable sbg = Ui.round(mix(Ui.BG, Ui.ACCENT, 0.06f), rad);
        sbg.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x18));
        sheet.setBackground(sbg);
        sheet.setElevation(Ui.dp(this, 22));
        sheet.setClickable(true);
        sheet.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12));

        // header: handle, title, new/old menu ball, search and close
        FrameLayout top = new FrameLayout(this);
        View handle = new View(this);
        handle.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x55), Ui.dp(this, 2)));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.topMargin = Ui.dp(this, 2);
        top.addView(handle, hp);
        TextView heading = Ui.label(this, "Settings", 17, Ui.TEXT);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Ui.medium());
        heading.setLetterSpacing(0.012f);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        hlp.topMargin = Ui.dp(this, 4);
        top.addView(heading, hlp);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.START);
        bp.topMargin = Ui.dp(this, 5);
        top.addView(modeBubble(d, false), bp);
        FrameLayout lupa = new FrameLayout(this);
        lupa.setBackground(glassPill(Ui.dp(this, 20)));
        lupa.addView(new Icons(this, Icons.FIND, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        lupa.setContentDescription("search a setting");
        lupa.setOnClickListener(v -> {
            d.dismiss();
            settingsFindOpen = true;
            showSettings(null);
        });
        Ui.press(lupa);
        FrameLayout.LayoutParams lpp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.START);
        lpp.topMargin = Ui.dp(this, 5);
        lpp.leftMargin = Ui.dp(this, 48);
        top.addView(lupa, lpp);
        FrameLayout x = new FrameLayout(this);
        x.setBackground(glassPill(Ui.dp(this, 20)));
        x.addView(new Icons(this, Icons.CLOSE, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        x.setContentDescription("close");
        x.setOnClickListener(v -> d.dismiss());
        Ui.press(x);
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.END);
        xp.topMargin = Ui.dp(this, 5);
        top.addView(x, xp);
        sheet.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 50)));

        // themes: a little ball with the real colors (the background around it, the accent in the middle), no name
        LinearLayout dots = new LinearLayout(this);
        int cur = Store.theme(this);
        for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
            final int idx = i;
            int[] pal = Ui.palette(i);
            FrameLayout cell = new FrameLayout(this);
            if (i == cur) {
                android.graphics.drawable.GradientDrawable ring = Ui.round(Color.TRANSPARENT, Ui.dp(this, 20));
                ring.setStroke(Ui.dp(this, 2), pal[4]);
                View around = new View(this);
                around.setBackground(ring);
                cell.addView(around, new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER));
            }
            android.graphics.drawable.GradientDrawable base = Ui.round(pal[0], Ui.dp(this, 15));
            base.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.a(Ui.TEXT, 0x33));
            View disc = new View(this);
            disc.setBackground(base);
            cell.addView(disc, new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30), Gravity.CENTER));
            View core = new View(this);
            core.setBackground(Ui.round(pal[4], Ui.dp(this, 9)));
            cell.addView(core, new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
            cell.setContentDescription(Ui.THEME_NAMES[i]);
            cell.setOnClickListener(v -> {
                if (idx != Store.theme(this)) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    applyTheme(idx);
                }
            });
            Ui.press(cell);
            dots.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        }
        dots.setBackground(settingsCardBg(Ui.ACCENT, Ui.dp(this, 22)));
        dots.setPadding(Ui.dp(this, 6), Ui.dp(this, 3), Ui.dp(this, 6), Ui.dp(this, 3));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.bottomMargin = Ui.dp(this, 3);
        sheet.addView(dots, dlp);

        // the areas: colorful cards, each with the current value in a pill
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        int shield = Shield.count(this);
        View[] cardViews = {
                settingsHomeCard("Appearance", "theme, bar and favorites", Ui.THEME_NAMES[cur], Icons.SPARK, 0xFFFF7EB6, () -> {
                    d.dismiss();
                    showSettings("appearance");
                }),
                settingsHomeCard("Navigation", "search, tabs and automatic", ENGINE_NAMES[engineIndex()], Icons.GLOBE, 0xFF64D2FF, () -> {
                    d.dismiss();
                    showSettings("navigation");
                }),
                settingsHomeCard("Sites", "each site your way", "one by one", Icons.SLIDERS, 0xFFB794FF, () -> {
                    d.dismiss();
                    showSettings("sites");
                }),
                settingsHomeCard("Privacy", "shield, traces and cleaning", shield >= Shield.KEYS.length ? "protected" : shield + " of " + Shield.KEYS.length, Icons.SHIELD, 0xFF2DD4BF, () -> {
                    d.dismiss();
                    showSettings("privacy");
                }),
        };
        for (int i = 0; i < cardViews.length; i++) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) {
                clp.topMargin = Ui.dp(this, 7);
            }
            cards.addView(cardViews[i], clp);
        }
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(-1, -2);
        cardsLp.topMargin = Ui.dp(this, 4);
        sheet.addView(cards, cardsLp);

        // Simple mode: card in the same style, with the key on the right.
        int simpleAccent = 0xFFFFC46B;
        LinearLayout simpleRow = new LinearLayout(this);
        simpleRow.setGravity(Gravity.CENTER_VERTICAL);
        simpleRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        simpleRow.setBackground(settingsCardBg(simpleAccent, Ui.dp(this, 22)));
        simpleRow.setClickable(true);
        simpleRow.setContentDescription("Simple mode");
        FrameLayout sbadge = new FrameLayout(this);
        sbadge.setBackground(Ui.round(Ui.HONEY, Ui.dp(this, 20)));
        sbadge.addView(new Icons(this, Icons.FEED, Ui.light() ? 0xFFFFFFFF : Ui.BAR), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        simpleRow.addView(sbadge, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout sw = new LinearLayout(this);
        sw.setOrientation(LinearLayout.VERTICAL);
        sw.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView smt = Ui.label(this, "Simple mode", 16, Ui.TEXT);
        smt.setGravity(Gravity.START);
        smt.setSingleLine(true);
        smt.setTypeface(Ui.medium());
        TextView smd = Ui.label(this, "no photos, strips and lines", 12, Ui.DIM);
        smd.setGravity(Gravity.START);
        smd.setTypeface(Ui.sansLight());
        smd.setSingleLine(true);
        smd.setEllipsize(android.text.TextUtils.TruncateAt.END);
        smd.setPadding(0, Ui.dp(this, 1), 0, 0);
        sw.addView(smt);
        sw.addView(smd);
        simpleRow.addView(sw, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Toggle simpleTg = new Ui.Toggle(this, Store.simple(this));
        simpleRow.addView(simpleTg);
        simpleRow.setOnClickListener(v -> {
            boolean now = !simpleTg.isOn();
            simpleTg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            Store.simple(this, now);
            reskin(false);
        });
        Ui.press(simpleRow);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = Ui.dp(this, 7);
        sheet.addView(simpleRow, slp);

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        sp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 32));
        root.addView(sheet, sp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.55f);
        settingsDialog = d;
        settingsScroll = null;
        settingsCat = HOME_CAT;
        d.setOnDismissListener(xx -> {
            if (settingsDialog == d) {
                settingsDialog = null;
            }
            settingsTextCache = null;
        });
        if (settingsRestoreY >= 0) {
            settingsRestoreY = -1;
            d.show();
            return;
        }
        sheet.setTranslationY(Ui.dp(this, 70));
        sheet.setAlpha(0f);
        d.show();
        sheet.animate().translationY(0f).alpha(1f).setDuration(110).setInterpolator(DECEL2);
    }

    /** Searchable text of each row, already lowercase: the search reads it once per opening, not on every letter. */
    private java.util.Map<View, String> settingsTextCache;

    private static void texts(View v, StringBuilder out) {
        if (v instanceof TextView) {
            out.append(((TextView) v).getText()).append(' ');
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                texts(g.getChildAt(i), out);
            }
        }
    }

    /** Shows only the rows that match what was typed (and the titles that still have a row). */
    private void filterSettings(LinearLayout body, String q) {
        View header = null;
        boolean any = false;
        for (int i = 0; i <= body.getChildCount(); i++) {
            View c = i < body.getChildCount() ? body.getChildAt(i) : null;
            boolean isHead = c != null && c.getTag() instanceof String;
            if (c == null || isHead) {
                if (header != null) {
                    header.setVisibility(q.isEmpty() || any ? View.VISIBLE : View.GONE);
                }
                header = c;
                any = false;
                continue;
            }
            if (q.isEmpty()) {
                if (c instanceof LinearLayout) {
                    LinearLayout g = (LinearLayout) c;
                    for (int k = 0; k < g.getChildCount(); k++) {
                        g.getChildAt(k).setVisibility(View.VISIBLE);
                    }
                }
                c.setVisibility(View.VISIBLE);
                continue;
            }
            // inside a group: each row decides for itself
            boolean hit = false;
            if (c instanceof LinearLayout && ((LinearLayout) c).getChildCount() > 0) {
                LinearLayout g = (LinearLayout) c;
                for (int k = 0; k < g.getChildCount(); k++) {
                    View row = g.getChildAt(k);
                    String hay = settingsTextCache == null ? null : settingsTextCache.get(row);
                    if (hay == null) {
                        StringBuilder sb = new StringBuilder();
                        texts(row, sb);
                        hay = sb.toString().toLowerCase();
                        if (settingsTextCache != null) {
                            settingsTextCache.put(row, hay);
                        }
                    }
                    boolean ok = hay.contains(q);
                    row.setVisibility(ok ? View.VISIBLE : View.GONE);
                    hit |= ok;
                }
            }
            c.setVisibility(hit ? View.VISIBLE : View.GONE);
            any |= hit;
        }
    }

    private static String catOf(String section) {
        switch (section) {
            case "bar":
            case "theme":
                return "appearance";
            case "cleaning":
            case "protection":
                return "privacy";
            default:
                return section;
        }
    }

    /** Each section has its own color and symbol: the header, the group background and the row icons follow its color. */
    private int sectionColor = 0xFFFF7EB6;

    /** New settings style: all sections in the theme color, instead of one color per section. */
    private static boolean oneTone;

    private static int colorOf(String name) {
        if (oneTone) {
            return Ui.HONEY;
        }
        switch (name) {
            case "bar": return 0xFFFF7EB6;
            case "appearance": return 0xFFFF7EB6;
            case "theme": return 0xFFBF5AF2;
            case "downloads": return 0xFF30D158;
            case "navigation": return 0xFF64D2FF;
            case "cleaning": return 0xFFFF9F0A;
            case "logins": return 0xFFFFD60A;
            case "automatic": return 0xFF7D7AFF;
            case "protection": return 0xFFFF375F;
            case "sites": return 0xFF40C8E0;
            case "tweaks": return 0xFFFF6BA6;
            case "shield": return 0xFF2DD4BF;
            case "traces": return 0xFFFF7EB6;
            case "connection": return 0xFF64D2FF;
            case "identity": return 0xFFBF5AF2;
            case "on exit": return 0xFFFF9F0A;
            case "locks": return 0xFFFF375F;
            default: return Ui.HONEY;
        }
    }

    private static String glyphOf(String name) {
        switch (name) {
            case "bar": case "appearance": return "i:sliders";
            case "theme": return "i:sun";
            case "downloads": return "⇣";
            case "navigation": return "i:globe";
            case "cleaning": return "❁";
            case "logins": return "i:key";
            case "automatic": return "i:bolt";
            case "protection": case "shield": return "☂";
            case "sites": return "i:home";
            case "tweaks": return "i:heart";
            case "traces": return "i:eye";
            case "connection": return "i:lock";
            case "identity": return "◐";
            case "on exit": return "i:clock";
            case "locks": return "i:key";
            case "this page": return "i:sliders";
            case "permissions": return "i:lock";
            default: return "i:spark";
        }
    }

    private void section(LinearLayout body, String name, String note) {
        int color = colorOf(name);
        sectionColor = color;
        LinearLayout h = new LinearLayout(this);
        h.setTag(catOf(name));
        h.setContentDescription(name);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(Ui.dp(this, 4), Ui.dp(this, 22), 0, Ui.dp(this, 8));
        h.addView(Ui.badge(this, glyphOf(name), 30, 14, Ui.light() ? 0xFFFFFFFF : Ui.BAR, Ui.HONEY), new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView t = Ui.label(this, name.substring(0, 1).toUpperCase() + name.substring(1), 18, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        w.addView(t);
        if (note != null && !note.isEmpty()) {
            TextView n = Ui.label(this, note, 12, Ui.DIM);
            n.setGravity(Gravity.START);
            n.setTypeface(Ui.sansLight());
            w.addView(n);
        }
        h.addView(w);
        body.addView(h);
    }

    /** Small title inside a section: tiny faded letters, like in the phone's settings. */
    /** Turns on the cute finish for the titles and groups (privacy only). */
    private boolean cute;

    private void subhead(LinearLayout body, String text) {
        TextView t = Ui.label(this, text, 13, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        body.addView(t);
    }

    private static int darker(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[2] *= 0.72f;
        hsv[0] = (hsv[0] + 14f) % 360f;
        return android.graphics.Color.HSVToColor(hsv);
    }

    private LinearLayout group(LinearLayout body) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable panelEdge = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.a(Ui.HONEY, 0x73), Ui.a(Ui.BLUSH, 0x4D)});
        panelEdge.setCornerRadius(Ui.dp(this, 22));
        android.graphics.drawable.GradientDrawable panelCore = Ui.round(Ui.a(Ui.BAR, 0xF2), Ui.dp(this, 21));
        android.graphics.drawable.LayerDrawable panelBg = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{panelEdge, panelCore});
        int panelLine = Math.max(1, Ui.dp(this, 1));
        panelBg.setLayerInset(1, panelLine, panelLine, panelLine, panelLine);
        g.setBackground(panelBg);
        g.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        // a thin line between the rows, indented to start after the icon
        android.graphics.drawable.GradientDrawable line = new android.graphics.drawable.GradientDrawable();
        line.setColor(Ui.a(Ui.TEXT, 0x12));
        line.setSize(1, Ui.dp(this, 1));
        g.setDividerDrawable(new android.graphics.drawable.InsetDrawable(line, Ui.dp(this, 70), 0, Ui.dp(this, 12), 0));
        g.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        body.addView(g, new LinearLayout.LayoutParams(-1, -2));
        return g;
    }

    /** The filters: the scoreboard, update and each list in a button that lights up. closed runs on close. */
    private void showFilters(Runnable closed) {
        Runnable[] show = new Runnable[1];
        LinearLayout body = openSheet("filters", "ads don't get in here ♡", 78, show);
        sheetDialog.setOnDismissListener(x -> closed.run());
        int tone = colorOf("protection");
        sectionColor = tone;

        LinearLayout score = new LinearLayout(this);
        score.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 10));
        body.addView(score);
        LinearLayout upd = pickRow(roundMark(Icons.UNDO, tone), "update now", "");
        Runnable paint = () -> {
            score.removeAllViews();
            java.text.NumberFormat nf = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("pt", "BR"));
            score.addView(statCard("☂", nf.format(AdBlocker.listSize()), "blocked addresses", Ui.ACCENT), new LinearLayout.LayoutParams(0, -2, 1f));
            score.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
            score.addView(statCard("i:eye", nf.format(AdBlocker.cosmeticSize()), "hiding rules", Ui.ACCENT), new LinearLayout.LayoutParams(0, -2, 1f));
            long last = FilterLists.lastUpdate(this);
            valueOf(upd).setText(FilterLists.busy() ? "updating…" : last == 0 ? "never updated"
                    : android.text.format.DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString());
        };
        upd.setOnClickListener(v -> {
            if (FilterLists.busy()) {
                return;
            }
            FilterLists.update(this, (u, f) -> runOnUiThread(() -> {
                paint.run();
                toast(f == 0 ? "fresh lists ✧" : "some lists didn't come through, the internet is a mess");
            }));
            paint.run();
        });
        group(body).addView(upd);
        paint.run();

        subhead(body, "ads");
        filterTiles(body, tone, paint, new int[]{0, 2, 5}, new String[]{"EasyList", "Peter Lowe", "Português"}, new String[]{"☂", "☂", "☂"});
        filterTiles(body, tone, paint, new int[]{3, 4}, new String[]{"AdGuard DNS", "StevenBlack"}, new String[]{"i:globe", "i:globe"});
        subhead(body, "trackers and notices");
        filterTiles(body, tone, paint, new int[]{1, 6}, new String[]{"EasyPrivacy", "cookie notices"}, new String[]{"i:eye", "i:cookie"});
        show[0].run();
    }

    private void filterTiles(LinearLayout body, int tone, Runnable paint, int[] which, String[] names, String[] icons) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < which.length; i++) {
            final int list = which[i];
            boolean[] on = {FilterLists.enabled(this, list)};
            LinearLayout tile = cleanTile(icons[i], names[i], tone);
            litTile(tile, tone, on[0]);
            tile.setOnClickListener(v -> {
                on[0] = !on[0];
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                litTile(tile, tone, on[0]);
                FilterLists.setEnabled(this, list, on[0], (u, f) -> runOnUiThread(paint));
                paint.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 8);
            row.addView(tile, lp);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.bottomMargin = Ui.dp(this, 8);
        body.addView(row, rp);
    }

    /** Clean link, filters and clearing, on the same rows as the rest: tapping clear opens the wheel. */
    private void linkAndClean(LinearLayout box) {
        box.addView(switchRow("i:link", "clean link", Store.flag(this, "clean", true), on -> Store.setFlag(this, "clean", on)));

        LinearLayout filters = pickRow(roundMark(Icons.BAN, Ui.TEXT), "filters", filtersOn());
        filters.setOnClickListener(v -> showFilters(() -> valueOf(filters).setText(filtersOn())));
        box.addView(filters);

        LinearLayout wipe = pickRow(roundMark(Icons.TRASH, Ui.HONEY), "clear", "");
        valueOf(wipe).setVisibility(View.GONE);
        // the wheel starts in the middle, which deletes nothing
        wipe.setOnClickListener(v -> glassWheel(Icons.TRASH, "clear", new String[]{"everything", "history", "nothing", "cookies", "cache"}, null, 2, i -> {
            if (i == 0) {
                confirmClear();
            } else if (i == 1) {
                historyWheel(this::clearHistoryPart);
            } else if (i == 3) {
                sassyConfirm("i:cookie", "eat the cookies?", "the accounts go away, except those of sites with keep login. then don't cry on the password screen.",
                        "eat them all", "leave the cookies", () -> {
                            Logins.wipe(this);
                            toast("cookies devoured ✧");
                            reloadCurrent();
                        });
            } else if (i == 4) {
                clearPageCache();
                toast("cache cleared ✧");
            }
        }));
        box.addView(wipe);
    }

    private View roundMark(int icon, int color) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.round(Ui.a(color == Ui.TEXT ? Ui.HONEY : color, 0x2E), Ui.dp(this, 20)));
        f.addView(new Icons(this, icon, color), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        return f;
    }

    private String filtersOn() {
        int n = 0;
        for (int i = 0; i < FilterLists.NAMES.length; i++) {
            n += FilterLists.enabled(this, i) ? 1 : 0;
        }
        return n == 0 ? "no list on" : n + (n == 1 ? " list on" : " lists on");
    }

    /** Square button: icon on top, name below. */
    private LinearLayout cleanTile(String icon, String name, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 10));
        c.addView(Ui.badge(this, icon, 36, 16, color, Ui.a(color, 0x26)), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView t = Ui.label(this, name, 13, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setTypeface(Ui.medium());
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        c.addView(t);
        Ui.press(c);
        return c;
    }

    private void litTile(View tile, int color, boolean on) {
        android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x33) : Ui.a(Ui.TEXT, 0x0E), Ui.dp(this, 20));
        g.setStroke(Ui.dp(this, 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x18));
        tile.setBackground(g);
        tile.setSelected(on);
        android.view.ViewGroup in = (android.view.ViewGroup) tile;
        for (int i = 0; i < in.getChildCount(); i++) {
            in.getChildAt(i).setAlpha(on ? 1f : 0.55f);
        }
    }

    /** 0 last hour, 1 today, 2 everything (the numbers of historyWheel). */
    private void clearHistoryPart(int which) {
        if (which == 2) {
            Store.historyClear(this);
        } else {
            java.util.Calendar from = java.util.Calendar.getInstance();
            if (which == 0) {
                from.add(java.util.Calendar.HOUR_OF_DAY, -1);
            } else {
                from.set(java.util.Calendar.HOUR_OF_DAY, 0);
                from.set(java.util.Calendar.MINUTE, 0);
                from.set(java.util.Calendar.SECOND, 0);
                from.set(java.util.Calendar.MILLISECOND, 0);
            }
            Store.clearHistorySince(this, from.getTimeInMillis());
        }
        toast("history cleared ✧");
    }

    private void clearPageCache() {
        for (Tab t : allTabs()) {
            if (t.web != null) {
                t.web.clearCache(true);
            }
        }
    }

    private void confirmClear() {
        String[][] w = {
            {"throw everything away?", "history, cookies and cache go in the trash. the accounts go too, except those of sites with keep login (on the lock). are you sure, scatterbrain?", "throw it away", "oh no, I'm scared"},
            {"burn everything?", "I'll delete every trace of you. then don't come crying that you lost the login, because it'll be your fault, as always.", "burn it", "let it be, I'm not brave"},
            {"clean this pigsty?", "your history is embarrassing and I still have to clean it. cookies and cache go along, and you'll be logging into everything again.", "clean this pigsty", "ah, let it be"}};
        String[] pick = w[new java.util.Random().nextInt(w.length)];
        sassyConfirm("❁", pick[0], pick[1], pick[2], pick[3], () -> {
                    Logins.wipe(this);
                    clearPageCache();
                    Store.historyClear(this);
                    toast("done, I threw everything away. like your dignity ✧");
                    reloadCurrent();
                });
    }

    /** Floating action sheet at the bottom (long press on a link or image). */
    private void actionSheet(String title, String[] icons, String[] labels, java.util.function.IntConsumer pick) {
        actionSheet(title, icons, labels, pick, null);
    }

    private Dialog lastSheet;
    /** The next card comes out with reader in front and the rest in side-by-side buttons. */
    private boolean sheetTiles;

    /**
     * Floating card that is born where the finger held the page.
     * With longPick, holding a row calls longPick instead of pick.
     */
    private void actionSheet(String title, String[] icons, String[] labels, java.util.function.IntConsumer pick, java.util.function.IntConsumer longPick) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        lastSheet = d;
        boolean tiles = sheetTiles;
        sheetTiles = false;
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.a(mix(Ui.BAR, Ui.ACCENT, 0.12f), 0xF2), Ui.a(Ui.BG, 0xF4)});
        glass.setCornerRadius(Ui.dp(this, 26));
        glass.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x26));
        card.setBackground(glass);
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        card.setElevation(Ui.dp(this, 20));
        card.setClickable(true);

        // at the top, where it's from: site icon, name highlighted and the tiny path, in a block of its own
        boolean link = title.startsWith("http");
        String host = link ? Tab.noWww(Tab.host(title)) : "";
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        android.graphics.drawable.GradientDrawable chip = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.a(Ui.ACCENT, 0x38), Ui.a(Ui.PINK, 0x14)});
        chip.setCornerRadius(Ui.dp(this, 20));
        chip.setStroke(Ui.dp(this, 1), Ui.a(Ui.ACCENT, 0x55));
        head.setBackground(chip);
        if (!host.isEmpty()) {
            FrameLayout disc = new FrameLayout(this);
            disc.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 18)));
            disc.addView(new Icons(this, Icons.GLOBE, 0xFF5A4A50), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            ImageView fav = new ImageView(this);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            fav.setPadding(Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7));
            fav.setVisibility(View.GONE);
            disc.addView(fav, new FrameLayout.LayoutParams(-1, -1));
            Favicons.into(this, host, fav, () -> fav.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 18))));
            head.addView(disc, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, host.isEmpty() ? 2 : 10), 0, 0, 0);
        TextView name = Ui.label(this, host.isEmpty() ? title : host, 14, Ui.TEXT);
        name.setGravity(Gravity.START);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setTypeface(Ui.medium());
        words.addView(name);
        if (!host.isEmpty()) {
            android.net.Uri u = android.net.Uri.parse(title);
            String path = u.getPath() == null || u.getPath().length() < 2 ? "home page" : u.getLastPathSegment();
            TextView rest = Ui.label(this, path == null ? title : path.replaceFirst("\\.[a-z]{2,5}$", "").replace('-', ' '), 11, Ui.DIM);
            rest.setGravity(Gravity.START);
            rest.setMaxLines(2);
            rest.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(rest);
        }
        head.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(-1, -2);
        headLp.bottomMargin = Ui.dp(this, 6);
        card.addView(head, headLp);

        int[] tones = {0xFF64D2FF, 0xFFB794FF, 0xFF2DD4BF, 0xFFFFC46B, 0xFFFF7EB6};
        // a single row of round buttons, no captions: reader in front, full; holding says the name
        LinearLayout line = new LinearLayout(this);
        line.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 0; tiles && i < labels.length; i++) {
            order.add(labels[i].startsWith("Read") ? 0 : order.size(), i);
        }
        for (int k : order) {
            boolean main = labels[k].startsWith("Read");
            FrameLayout dot = new FrameLayout(this);
            android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    main ? new int[]{Ui.HONEY, Ui.BLUSH} : new int[]{Ui.a(Ui.TEXT, 0x1C), Ui.a(Ui.TEXT, 0x0C)});
            face.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            if (!main) {
                face.setStroke(Ui.dp(this, 1), Ui.a(Ui.TEXT, 0x22));
            }
            dot.setBackground(face);
            View mark;
            if (main) {
                TextView q = Ui.label(this, "❝", 22, Ui.BAR);
                q.setPadding(0, Ui.dp(this, 4), 0, 0);
                mark = q;
            } else {
                int icon = labels[k].startsWith("Open") ? Icons.NEWTAB : labels[k].startsWith("Copy") ? Icons.COPY
                        : labels[k].startsWith("Download") ? Icons.DOWNLOAD : Icons.FIND;
                mark = new Icons(this, icon, Ui.TEXT);
            }
            dot.addView(mark, main ? new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)
                    : new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
            dot.setContentDescription(labels[k]);
            Ui.press(dot);
            dot.setOnClickListener(v -> {
                d.dismiss();
                pick.accept(k);
            });
            boolean longRuns = longPick != null && labels[k].startsWith("Reverse");
            dot.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (longRuns) {
                    d.dismiss();
                    longPick.accept(k);
                } else {
                    toast(labels[k]);
                }
                return true;
            });
            FrameLayout slot = new FrameLayout(this);
            slot.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44), Gravity.CENTER));
            line.addView(slot, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        }
        if (tiles) {
            card.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        for (int i = 0; !tiles && i < labels.length; i++) {
            final int k = i;
            int tone = tones[i % tones.length];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            row.addView(Ui.badge(this, icons[i], 34, 14, Ui.light() ? mix(tone, 0xFF000000, 0.45f) : tone, Ui.a(tone, 0x2E)),
                    new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
            Ui.press(row);
            TextView l = Ui.label(this, labels[i], 14, Ui.TEXT);
            l.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            l.setPadding(Ui.dp(this, 12), 0, 0, 0);
            row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(v -> {
                d.dismiss();
                pick.accept(k);
            });
            if (longPick != null) {
                row.setOnLongClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    d.dismiss();
                    longPick.accept(k);
                    return true;
                });
            }
            card.addView(row);
        }

        // where the finger was, in screen pixels; without a page, in the middle
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        final float[] touch = {dm.widthPixels / 2f, dm.heightPixels / 2f};
        if (cur != null && cur.web instanceof MediaWebView) {
            MediaWebView w = (MediaWebView) cur.web;
            int[] at = new int[2];
            w.getLocationOnScreen(at);
            touch[0] = at[0] + w.lastX;
            touch[1] = at[1] + w.lastY;
        }
        int cardW = Math.min(Ui.dp(this, 264), dm.widthPixels - Ui.dp(this, 24));
        root.addView(card, new FrameLayout.LayoutParams(cardW, -2));
        card.setAlpha(0f);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.3f);
        d.show();
        root.post(() -> {
            int[] origin = new int[2];
            root.getLocationOnScreen(origin);
            float px = touch[0] - origin[0], py = touch[1] - origin[1];
            int margin = Ui.dp(this, 10);
            // opens down and to the right of the finger; with no room, flips to the other side
            float x = px + cardW > root.getWidth() - margin ? px - cardW : px;
            float y = py + card.getHeight() > root.getHeight() - margin ? py - card.getHeight() : py;
            x = Math.max(margin, Math.min(x, root.getWidth() - cardW - margin));
            y = Math.max(margin, Math.min(y, root.getHeight() - card.getHeight() - margin));
            card.setX(x);
            card.setY(y);
            card.setPivotX(Math.max(0, Math.min(cardW, px - x)));
            card.setPivotY(Math.max(0, Math.min(card.getHeight(), py - y)));
            card.setScaleX(0.85f);
            card.setScaleY(0.85f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(110)
                    .setInterpolator(DECEL2).start();
        });
    }

    /** Exact time, no rounding: 2h 14min 07s. */
    private static String exact(long ms) {
        long s = Math.max(0, ms / 1000);
        long d = s / 86400;
        long h = s % 86400 / 3600;
        long min = s % 3600 / 60;
        long sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) {
            sb.append(d).append("d ");
        }
        if (d > 0 || h > 0) {
            sb.append(h).append("h ");
        }
        if (d > 0 || h > 0 || min > 0) {
            sb.append(d > 0 || h > 0 ? String.format("%02d", min) : String.valueOf(min)).append("min ");
        }
        sb.append(d > 0 || h > 0 || min > 0 ? String.format("%02d", sec) : String.valueOf(sec)).append("s");
        return sb.toString();
    }

    /** Big number block: small caption on top, value in serif. */
    private View statTile(String caption, String value, int valueSp) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.ombre(Ui.dp(this, 20), Ui.dp(this, 1)));
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 14));
        TextView k = Ui.label(this, caption, 11, 0xFFFF7A8A);
        k.setGravity(Gravity.START);
        k.setTypeface(Ui.medium());
        TextView v = Ui.label(this, value, valueSp, Ui.HONEY);
        v.setGravity(Gravity.START);
        v.setSingleLine();
        v.setTypeface(Ui.medium());
        v.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(k);
        c.addView(v);
        return c;
    }

    /** Merciless statistics: exact time, dead ads and where your life was wasted (with a delete button). */
    private void showStats() {
        Store.flushStats(this);
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> d.dismiss());
        int r = Ui.dp(this, 28);
        int pad = Ui.dp(this, 18);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.BAR, r));
        Ui.clip(card, r);
        card.setElevation(Ui.dp(this, 18));
        card.setClickable(true);

        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(Ui.backdrop(this, Ui.randomPhoto(), 0));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        String[] tt = {"the damage you've done", "the bill arrived, addict", "your failure report card", "this is what's left of you", "proof of your crime"};
        TextView title = Ui.label(this, tt[new java.util.Random().nextInt(tt.length)], 25, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setTypeface(Ui.medium());
        String since = new java.text.SimpleDateFormat("d 'de' MMMM", new java.util.Locale("pt", "BR")).format(new java.util.Date(Store.firstRun(this)));
        TextView sub = Ui.label(this, new String[]{"judging you since " + since, "since " + since + " in this sad life", "this addiction started on " + since + ", shameless", "counting your mistakes since " + since}[new java.util.Random().nextInt(4)], 12, 0xFFFF7A8A);
        sub.setGravity(Gravity.START);
        sub.setTypeface(Ui.medium());
        words.addView(title);
        words.addView(sub);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        wp.setMargins(pad, 0, pad, Ui.dp(this, 14));
        hero.addView(words, wp);
        card.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 128)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, Ui.dp(this, 8), pad, pad);
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout nums = new LinearLayout(this);
        View timeTile = statTile("time you threw away", exact(Store.useMs(this)), 22);
        nums.addView(timeTile, new LinearLayout.LayoutParams(0, -2, 1.3f));
        View adsTile = statTile("ads I killed", java.text.NumberFormat.getIntegerInstance(new java.util.Locale("pt", "BR")).format(Store.blockedTotal(this)), 22);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, -2, 0.8f);
        ap.leftMargin = Ui.dp(this, 10);
        nums.addView(adsTile, ap);
        body.addView(nums);
        // The time ticks live, second by second, while the sheet is open.
        TextView timeView = (TextView) ((LinearLayout) timeTile).getChildAt(1);
        Runnable[] live = new Runnable[1];
        live[0] = () -> {
            long extra = lastTick > 0 ? Math.min(android.os.SystemClock.elapsedRealtime() - lastTick, 5000) : 0;
            timeView.setText(exact(Store.useMs(this) + extra));
            ui.postDelayed(live[0], 1000);
        };
        ui.postDelayed(live[0], 1000);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 6));
        TextView where = Ui.label(this, new String[]{"where your life went down the drain", "the graveyard of your hours", "where your time died", "the black holes of your day"}[new java.util.Random().nextInt(4)], 16, Ui.TEXT);
        where.setGravity(Gravity.START);
        where.setTypeface(Ui.medium());
        head.addView(where, new LinearLayout.LayoutParams(0, -2, 1f));
        View clear = Ui.badge(this, "⌫", 34, 16, 0xFFFF7A8A, Ui.a(Ui.PANEL, 0x99));
        Ui.press(clear);
        head.addView(clear, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        body.addView(head);

        LinearLayout sites = new LinearLayout(this);
        sites.setOrientation(LinearLayout.VERTICAL);
        body.addView(sites);
        Runnable fill = () -> {
            sites.removeAllViews();
            java.util.List<java.util.Map.Entry<String, Long>> top = Store.topSites(this, 5);
            if (top.isEmpty()) {
                TextView none = Ui.label(this, "you haven't even left the spot yet. lazy.", 13, Ui.DIM);
                none.setGravity(Gravity.START);
                none.setTypeface(Ui.medium());
                none.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
                sites.addView(none);
                clear.setAlpha(0.35f);
                return;
            }
            clear.setAlpha(1f);
            long best = top.get(0).getValue();
            int rank = 0;
            for (java.util.Map.Entry<String, Long> e : top) {
                rank++;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
                // The position matters (it's a ranking): first place shines.
                TextView pos = Ui.label(this, String.valueOf(rank), 12, rank == 1 ? Ui.BG : Ui.DIM);
                pos.setBackground(Ui.round(rank == 1 ? 0xFFFF7A8A : Ui.a(Ui.PANEL, 0x99), Ui.dp(this, 11)));
                pos.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                row.addView(pos, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
                ip.leftMargin = Ui.dp(this, 10);
                row.addView(siteIcon(e.getKey(), "▣", false), ip);
                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                mid.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
                TextView h = Ui.label(this, e.getKey(), 13, Ui.TEXT);
                h.setGravity(Gravity.START);
                h.setSingleLine();
                h.setEllipsize(android.text.TextUtils.TruncateAt.END);
                mid.addView(h);
                FrameLayout bar = new FrameLayout(this);
                bar.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x33), Ui.dp(this, 5)));
                float f = Math.max(0.08f, e.getValue() / (float) best);
                LinearLayout fillRow = new LinearLayout(this);
                View fillBar = new View(this);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
                g.setCornerRadius(Ui.dp(this, 5));
                fillBar.setBackground(g);
                fillRow.addView(fillBar, new LinearLayout.LayoutParams(0, -1, f));
                if (f < 1f) {
                    fillRow.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1f - f));
                }
                bar.addView(fillRow, new FrameLayout.LayoutParams(-1, -1));
                if (rank == 1) {
                    TextView heart = Ui.label(this, "♡", 9, 0xFFFFFFFF);
                    bar.addView(heart, new FrameLayout.LayoutParams(-2, -1, Gravity.END | Gravity.CENTER_VERTICAL));
                }
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 10));
                bp.topMargin = Ui.dp(this, 6);
                mid.addView(bar, bp);
                row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView time = Ui.label(this, exact(e.getValue()), 11, Ui.DIM);
                row.addView(time);
                sites.addView(row);
            }
        };
        fill.run();
        clear.setOnClickListener(v -> sassyConfirm("⌫", "delete your shame?",
                "this only wipes the list of sites. the time and the dead ads stay, and you're still an addict.",
                "delete it", "leave it, I like it", () -> {
                    Store.clearSites(this);
                    fill.run();
                    toast("I deleted your shame ✧");
                }));
        d.setOnDismissListener(x -> ui.removeCallbacks(live[0]));

        TextView foot = Ui.label(this, "this stays only on your phone. nobody needs to know about your shame.", 11, Ui.DIM);
        foot.setTypeface(Ui.medium());
        foot.setPadding(0, Ui.dp(this, 18), 0, 0);
        body.addView(foot);

        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(this, 330), -2, Gravity.CENTER);
        cp.setMargins(0, Ui.dp(this, 40), 0, Ui.dp(this, 40));
        root.addView(card, cp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.6f);
        card.setAlpha(0f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        d.show();
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(DECEL16);
    }

    /** Search bar inside the page, floating at the bottom (the page stays visible and scrollable). */
    private void showFind() {
        Tab t = cur;
        if (t == null || t.web == null) {
            return;
        }
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(this);
        root.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 10));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.ombre(Ui.dp(this, 26), Ui.dp(this, 2)));
        bar.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 4), 0);
        EditText q = new EditText(this);
        q.setSingleLine();
        q.setTextColor(Ui.TEXT);
        q.setTextSize(15);
        q.setBackground(null);
        android.text.SpannableString hint = new android.text.SpannableString("hunt on this page ✧");
        hint.setSpan(new android.text.style.TypefaceSpan("serif"), 0, hint.length(), 0);
        hint.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), 0, hint.length(), 0);
        hint.setSpan(new android.text.style.ForegroundColorSpan(Ui.a(Ui.BLUSH, 0xCC)), 0, hint.length(), 0);
        q.setHint(hint);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        bar.addView(q, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        TextView count = Ui.label(this, "", 12, Ui.DIM);
        count.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        bar.addView(count);
        t.web.setFindListener((active, total, done) -> count.setText(total == 0 ? (q.getText().length() == 0 ? "" : "zilch") : (active + 1) + "/" + total));
        // Last text sent to find: avoids running the page search again when the field redelivers the same text (e.g. IME composing).
        final String[] lastFind = {"\u0000"};
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int n) {
            }

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int n) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                String s = e.toString();
                if (s.equals(lastFind[0])) {
                    return;
                }
                lastFind[0] = s;
                if (s.isEmpty()) {
                    t.web.clearMatches();
                    count.setText("");
                } else {
                    t.web.findAllAsync(s);
                }
            }
        });
        q.setOnEditorActionListener((v, id, e) -> {
            t.web.findNext(true);
            return true;
        });
        bar.addView(Ui.button(this, "↑", 18, () -> t.web.findNext(false)), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 52)));
        bar.addView(Ui.button(this, "↓", 18, () -> t.web.findNext(true)), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 52)));
        bar.addView(Ui.button(this, "✕", 16, d::dismiss), new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 52)));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        d.setContentView(root);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setOnDismissListener(x -> {
            t.web.clearMatches();
            t.web.setFindListener(null);
        });
        d.show();
        q.requestFocus();
    }

    private View navButton(String symbol, boolean enabled, Runnable action) {
        FrameLayout f = new FrameLayout(this);
        TextView t = Ui.label(this, symbol, 24, enabled ? Ui.TEXT : Ui.a(Ui.TEXT, 0x55));
        t.setBackground(Ui.round(Ui.RAISED, Ui.dp(this, 23)));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(this, 66), Ui.dp(this, 44), Gravity.CENTER);
        f.addView(t, p);
        if (enabled) {
            f.setOnClickListener(v -> action.run());
        }
        return f;
    }

    /** Menu row: symbol, name and, if any, a badge on the right (champagne when it's on). */
    /** Row with a switch: the dot slides and the menu stays open to show the change. */
    private Runnable folderPaint;

    /** Pinterest-only folder, on the lock, like Danbooru's: tap picks one; the second row goes back to the default. */
    private View pinFolderRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        pinPaint = () -> {
            box.removeAllViews();
            boolean own = !Store.pinterestTree(this).isEmpty();
            box.addView(pinLine("download", "images and videos folder", DownloadFolder.pinterestLabel(this) + " · tap to change",
                    () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), PINFOLDERREQ)));
            if (own) {
                box.addView(pinLine("reset", "back to the default folder", "the same one as the other downloads", () -> {
                    Store.setPinterestTree(this, "");
                    toast("Pinterest goes back to the default folder ✧");
                    pinPaint.run();
                }));
            }
        };
        pinPaint.run();
        return box;
    }

    private View pinLine(String icon, String title, String sub, Runnable run) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.setMinimumHeight(Ui.dp(this, 50));
        FrameLayout lead = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable orb = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.a(Ui.BLUSH, 0x2A), Ui.a(Ui.ACCENT, 0x12)});
        orb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        orb.setStroke(Math.max(1, Ui.dp(this, 1) / 2), Ui.a(Ui.BLUSH, 0x34));
        lead.setBackground(orb);
        lead.addView(gicon(icon, Ui.BLUSH), new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        row.addView(lead, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView t = Ui.label(this, title, 15, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        t.setLetterSpacing(0.005f);
        TextView s = Ui.label(this, sub, 11, Ui.DIM);
        s.setGravity(Gravity.START);
        w.addView(t);
        w.addView(s);
        row.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.label(this, "›", 22, Ui.ACCENT));
        row.setOnClickListener(v -> run.run());
        Ui.press(row);
        return row;
    }

    /** Where downloads are saved: tap picks the folder; with another one chosen, ↺ goes back to Download. */
    private View folderRow() {
        FrameLayout box = new FrameLayout(this);
        folderPaint = () -> {
            box.removeAllViews();
            LinearLayout row = pickRow(Ui.badge(this, "⇣", 40, 16, Ui.TEXT, Ui.a(Ui.HONEY, 0x2E)), "downloads folder", DownloadFolder.label(this));
            row.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), FOLDERREQ));
            if (!Store.downloadTree(this).isEmpty() && !DownloadFolder.HOME_TREE.equalsIgnoreCase(Store.downloadTree(this))) {
                View back = Ui.badge(this, "↺", 34, 14, Ui.HONEY, Ui.a(Ui.HONEY, 0x22));
                back.setContentDescription("back to the default folder");
                back.setOnClickListener(v -> {
                    if (DownloadFolder.useHome(this)) {
                        toast("back to the lune folder ✧");
                    } else {
                        Store.setDownloadTree(this, "");
                        toast("back to the Download folder ✧");
                    }
                    folderPaint.run();
                });
                Ui.press(back);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
                bp.rightMargin = Ui.dp(this, 10);
                row.addView(back, row.getChildCount() - 1, bp);
            }
            box.addView(row);
        };
        folderPaint.run();
        return box;
    }

    /** What to do with a copied link: dragging switches right away, tapping opens the sheet with everything. */
    private View clipRow() {
        String[] names = {"opens right away", "just warns", "off", "bar only"};
        FrameLayout box = new FrameLayout(this);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            int at = Smart.clipMode(this);
            box.removeAllViews();
            LinearLayout row = pickRow(Ui.badge(this, "i:link", 40, 16, Ui.TEXT, Ui.a(Ui.HONEY, 0x2E)), "copied link", names[at]);
            row.setOnClickListener(v -> {
                showClipSettings();
                sheetDialog.setOnDismissListener(x -> paint[0].run());
            });
            slideRow(row, valueOf(row), names, at, i -> {
                Smart.setClipMode(this, i);
                paint[0].run();
            });
            box.addView(row);
        };
        paint[0].run();
        return box;
    }

    /** Like pickRow, but with a switch at the end and no caption: the name says it all. */
    private View switchRow(String icon, String title, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout row = pickRow(Ui.badge(this, icon, 40, 16, Ui.TEXT, Ui.a(Ui.HONEY, 0x2E)), title, "");
        valueOf(row).setVisibility(View.GONE);
        row.removeViewAt(row.getChildCount() - 1);
        Ui.Toggle tg = new Ui.Toggle(this, on);
        row.addView(tg);
        row.setOnClickListener(v -> {
            boolean now = !tg.isOn();
            tg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            change.accept(now);
        });
        return row;
    }

    private TextView danLabel;
    private View danReset;

    /** Custom Danbooru folder on the lock: tap picks the folder (or goes back to the default). */
    private View danFolderRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        row.addView(sized(gicon("download", Ui.BLUSH), 24), new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 6), 0);
        TextView t = Ui.label(this, "images and videos folder", 14, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        TextView s = Ui.label(this, DownloadFolder.danbooruLabel(this) + " · tap to change", 11, Ui.DIM);
        s.setGravity(Gravity.START);
        w.addView(t);
        w.addView(s);
        row.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.label(this, "›", 22, Ui.HONEY));
        danLabel = s;
        row.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), DANFOLDERREQ));
        Ui.press(row);
        return row;
    }

    /** Puts Danbooru back on the same folder as the other downloads; only shows up when one is chosen. */
    private View danResetRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        row.addView(sized(gicon("reset", Ui.BLUSH), 24), new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 6), 0);
        TextView t = Ui.label(this, "back to the default folder", 14, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        TextView s = Ui.label(this, "the same one as the other downloads", 11, Ui.DIM);
        s.setGravity(Gravity.START);
        w.addView(t);
        w.addView(s);
        row.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setVisibility(Store.danbooruTree(this).isEmpty() ? View.GONE : View.VISIBLE);
        row.setOnClickListener(v -> {
            Store.setDanbooruTree(this, "");
            refreshDanFolder();
            toast("Danbooru goes back to the default folder ✧");
        });
        Ui.press(row);
        return row;
    }

    private void refreshDanFolder() {
        if (danLabel != null) {
            danLabel.setText(DownloadFolder.danbooruLabel(this) + " · tap to change");
        }
        if (danReset != null) {
            danReset.setVisibility(Store.danbooruTree(this).isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    /** Row that opens another screen: same face as the switches, but with an arrow instead of the key. */
    private View moreRow(String icon, String label, String sub, Runnable open) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, 56));
        FrameLayout badgeRing = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable ringBg = new android.graphics.drawable.GradientDrawable();
        ringBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ringBg.setStroke(Ui.dp(this, 1), Ui.a(Ui.HONEY, 0x59));
        badgeRing.setBackground(ringBg);
        badgeRing.addView(Ui.badge(this, icon, 36, 16, Ui.light() ? 0xFFFFFFFF : Ui.BAR, Ui.HONEY), new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        row.addView(badgeRing, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        Ui.press(row);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        TextView t = Ui.label(this, label, 16, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        words.addView(t);
        if (sub != null) {
            TextView sb = Ui.label(this, sub, 12, Ui.DIM);
            sb.setGravity(Gravity.START);
            sb.setTypeface(Ui.sansLight());
            words.addView(sb);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.label(this, "›", 20, Ui.DIM));
        row.setOnClickListener(v -> open.run());
        return row;
    }

    /** The ↺ at the top of appearance: gives back its default right away, without asking. */
    private void restoreMyDefault() {
        MyDefault.restore(this);
        // The appearance ↺ gives back the thin strip (the default) turned on.
        Store.tabPhoto(this, false);
        Store.forget();
        SiteRules.forget();
        quickSig = null;
        applyMotion();
        keepOn();
        applyTheme(Store.theme(this));
        for (Tab x : allTabs()) {
            x.applyShield();
            x.applyDark();
        }
        toast("everything back to your default ✧");
    }

    /** Favorites: the strip's switch (with the star) and three scrolling choices. */
    private View favRows() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        // the strip: the star (opens the list) sits right before the switch
        int n = Store.favCount(this);
        TextView star = Ui.label(this, n == 0 ? "★" : "★ " + n, 13, sectionColor);
        star.setGravity(Gravity.CENTER);
        star.setBackground(Ui.round(Ui.a(sectionColor, 0x33), Ui.dp(this, 15)));
        star.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        star.setMinWidth(Ui.dp(this, 30));
        star.setContentDescription("see and remove favorites");
        star.setOnClickListener(v -> showFamous());
        Ui.press(star);
        box.addView(favSwitch("favorites strip", star, Store.flag(this, "quickbar", true), on -> {
            Store.setFlag(this, "quickbar", on);
            quickSig = null;
            updateQuick();
        }));
        // the three choices scroll: drag the row sideways or tap to open the wheel
        box.addView(favWheel(Icons.GRID, "where the strip sits", new String[]{"on top", "at the bottom"},
                Store.flag(this, "quickbottom", false) ? 1 : 0, i -> {
                    Store.setFlag(this, "quickbottom", i == 1);
                    reskin(false);
                }));
        box.addView(favWheel(Icons.STAR, "tap on the star", new String[]{"opens the strip", "favorites right away"},
                Store.flag(this, "starquick", true) ? 0 : 1, i -> Store.setFlag(this, "starquick", i == 0)));
        box.addView(favWheel(Icons.STAR, "strip style", StyleMock.FAVS, favLook(), i -> {
            Store.setNum(this, "favlook", i);
            quickSig = null;
            updateQuick();
            updateQuickHeight();
        }));
        return box;
    }

    /** Changes only the favorites strip height (mini ⇄ capsule) without rebuilding the screen. */
    private void updateQuickHeight() {
        if (quickBar == null || quickBar.getLayoutParams() == null) {
            return;
        }
        android.view.ViewGroup.LayoutParams lp = quickBar.getLayoutParams();
        lp.height = Ui.dp(this, quickH());
        quickBar.setLayoutParams(lp);
    }

    private View favWheel(int icon, String title, String[] names, int at, java.util.function.IntConsumer pick) {
        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(Ui.round(Ui.a(Ui.HONEY, 0x2E), Ui.dp(this, 20)));
        mark.addView(new Icons(this, icon, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20), Gravity.CENTER));
        LinearLayout row = pickRow(mark, title, names[at]);
        TextView label = valueOf(row);
        java.util.function.IntConsumer apply = i -> {
            label.setText(names[i]);
            pick.accept(i);
            quickSig = null;
        };
        row.setOnClickListener(v -> glassWheel(icon, title, names, null, at, apply));
        slideRow(row, label, names, at, apply);
        return row;
    }

    /** Short row: the name, something optional before the switch, and the switch. */
    private View favSwitch(String label, View before, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
        TextView t = Ui.label(this, label, 14, Ui.TEXT);
        t.setGravity(Gravity.START);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (before != null) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 30));
            bp.rightMargin = Ui.dp(this, 10);
            row.addView(before, bp);
        }
        Ui.Toggle tg = new Ui.Toggle(this, on);
        row.addView(tg);
        row.setOnClickListener(v -> {
            boolean now = !tg.isOn();
            tg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            change.accept(now);
        });
        return row;
    }

    private View toggleRow(String icon, String label, String sub, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, 56));
        FrameLayout badgeRing = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable ringBg = new android.graphics.drawable.GradientDrawable();
        ringBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ringBg.setStroke(Ui.dp(this, 1), Ui.a(Ui.HONEY, 0x59));
        badgeRing.setBackground(ringBg);
        badgeRing.addView(Ui.badge(this, icon, 36, 16, Ui.light() ? 0xFFFFFFFF : Ui.BAR, Ui.HONEY), new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        row.addView(badgeRing, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        Ui.press(row);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        TextView t = Ui.label(this, label, 16, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        words.addView(t);
        if (sub != null) {
            TextView s = Ui.label(this, sub, 12, Ui.DIM);
            s.setGravity(Gravity.START);
            s.setTypeface(Ui.sansLight());
            words.addView(s);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Toggle tg = new Ui.Toggle(this, on);
        row.addView(tg);
        row.setOnClickListener(v -> {
            boolean now = !tg.isOn();
            tg.set(now, true);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            change.accept(now);
        });
        return row;
    }

    void reloadCurrent() {
        if (cur != null) {
            cur.reload();
        }
    }

    /** Long press on a video in the page: what you can do with it. src can be blob: or a stream, which don't download directly. */
    void videoMenu(Tab t, String src, String page) {
        boolean direct = src.startsWith("http") && !src.contains(".m3u8") && !src.contains(".mpd");
        java.util.ArrayList<String> icons = new java.util.ArrayList<>();
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        java.util.ArrayList<Runnable> runs = new java.util.ArrayList<>();
        if (direct) {
            icons.add("⇣");
            labels.add("download the video");
            runs.add(() -> download(src, null, null, null, page));
            icons.add("↗");
            labels.add("open the video in a tab");
            runs.add(() -> newTab(src, false, t != null && t.incognito));
            icons.add("❐");
            labels.add("copy the video link");
            runs.add(() -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", src));
                toast("copied the video link ✧");
            });
        } else {
            icons.add("↗");
            labels.add("open the page in another tab");
            runs.add(() -> newTab(page, false, t != null && t.incognito));
        }
        icons.add("❐");
        labels.add("copy the page link");
        runs.add(() -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", tidy(page)));
            toast("copied the page link ✧");
        });
        icons.add("⇪");
        labels.add("share the page");
        runs.add(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tidy(page)), null)));
        actionSheet(direct ? src : Tab.pretty(page), icons.toArray(new String[0]), labels.toArray(new String[0]), i -> runs.get(i).run());
    }

    /** Long press on a link or image. */
    void linkMenu(Tab t, String url, boolean image, String page) {
        java.util.List<String> names = new java.util.ArrayList<>(java.util.Arrays.asList(image
                ? new String[]{"Open in background tab", "Copy image link", "Download image", "Reverse search"}
                : new String[]{"Open in background tab", "Copy link", "Download"}));
        java.util.List<String> glyphs = new java.util.ArrayList<>(java.util.Arrays.asList(image
                ? new String[]{"↗", "❐", "⇣", "⌕"} : new String[]{"↗", "❐", "⇣"}));
        // reads the article at the held link (you can only know if it has a reader after loading)
        if (page != null && page.startsWith("http")) {
            names.add("Read in reader mode");
            glyphs.add("❝");
        }
        String[] labels = names.toArray(new String[0]);
        boolean canRead = page != null && page.startsWith("http");
        if (canRead) {
            prefetch(t, page);
        }
        // Warms up the connection to the destination: between holding and tapping "open" about 1 s goes by, the time the WebView hint asks for.
        Tab.preconnect(t, page != null && page.startsWith("http") ? page : url);
        App.prefetch(t, page != null && page.startsWith("https://") ? page : url);
        sheetTiles = true;
        actionSheet(url, glyphs.toArray(new String[0]), labels, i -> {
            String what = labels[i];
            if (what.startsWith("Reverse")) {
                reverseMenu(url);
            } else if (what.startsWith("Read")) {
                readNow();
            } else if (what.startsWith("Download")) {
                download(url, null, null, null, t.url);
            } else if (what.startsWith("Open")) {
                newTab(url, false, t != null && t.incognito);
                toast("opened it way back there, lazy ✧");
            } else {
                String clean = tidy(url);
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", clean));
                toast(clean.equals(url) ? "link copied ✧" : "link copied, tracker-free ✧");
            }
        }, image ? i -> {
            // Holding reverse search goes straight to Google.
            if (labels[i].startsWith("Reverse")) {
                reverseSearch(url, 1);
            }
        } : null);
        if (canRead) {
            Tab mine = fetching;
            // runs after the tap on the option: if the reader wasn't asked for, it gets thrown away
            lastSheet.setOnDismissListener(x -> {
                if (fetching == mine && !fetchWanted) {
                    dropFetch();
                }
            });
        }
    }

    private static final String[] REVERSE_NAMES = {"Google Lens", "Google", "Bing", "Yandex"};
    private static final String[] REVERSE_URLS = {
            "https://lens.google.com/uploadbyurl?url=",
            "https://www.google.com/searchbyimage?image_url=",
            "https://www.bing.com/images/search?view=detailv2&iss=sbi&q=imgurl:",
            "https://yandex.com/images/search?rpt=imageview&url="};

    private void reverseMenu(String image) {
        actionSheet(image, new String[]{"⌕", "⌕", "⌕", "⌕"}, REVERSE_NAMES, i -> reverseSearch(image, i));
    }

    private void reverseSearch(String image, int engine) {
        newTabHere(REVERSE_URLS[engine] + java.net.URLEncoder.encode(image, java.nio.charset.StandardCharsets.UTF_8), true);
    }

    // Downloads, files, fullscreen

    void download(String url, String name, Map<String, String> headers, String ua, String referer) {
        download(url, name, headers, ua, referer, true);
    }

    @Override
    public java.util.List<Tab> tabs() {
        return allTabs();
    }

    @Override
    public Tab activeTab() {
        return cur;
    }

    private static final int REQ_QR = 4177;

    /** QR reader: opens the camera (asks for permission the first time) and opens whatever the code brings. */
    void scanQr() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_QR);
            return;
        }
        QrScanner.show(this, text -> QrResult.show(this, text));
    }

    /** Safe name to save: no characters Android refuses and no climbing out of the folder. */
    static String safeDownloadName(String name, String url) {
        String n = name == null ? "" : name.replace('\\', '/');
        StringBuilder out = new StringBuilder();
        for (String part : n.split("/")) {
            String p = part.replaceAll("[:*?\"<>|\\p{Cntrl}]", "_").trim();
            if (p.isEmpty() || p.equals(".") || p.equals("..")) {
                continue;
            }
            if (out.length() > 0) {
                out.append('/');
            }
            out.append(p);
        }
        return out.length() == 0 ? android.webkit.URLUtil.guessFileName(url, null, null) : out.toString();
    }

    /** Images chosen in the sheet: each tab in a folder named after the site. */
    @Override
    public void downloadImages(Map<Tab, Map<String, String>> files) {
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        askBattery();
        int count = 0;
        for (Map.Entry<Tab, Map<String, String>> e : files.entrySet()) {
            Tab from = e.getKey();
            String host = Tab.host(from.url);
            boolean danbooru = DanbooruSite.owns(host);
            // On Danbooru the folder comes from the lock (Danbooru/ or directly), not from the site name.
            String folder = danbooru ? DanbooruSite.base(this) : safeDownloadName(host, from.url) + "/";
            String tree = danbooru ? Store.danbooruTree(this) : "";
            String ua = from.userAgent();
            for (Map.Entry<String, String> f : e.getValue().entrySet()) {
                String name = f.getValue();
                String where = folder;
                if (name != null && name.lastIndexOf('/') >= 0) {
                    where += name.substring(0, name.lastIndexOf('/') + 1);
                    name = name.substring(name.lastIndexOf('/') + 1);
                }
                Downloader.start(this, f.getKey(), name, null, ua, from.url, where, tree);
                count++;
            }
        }
        // Whoever says whether it downloaded or failed is the app's download notice (the style you picked), counting the whole batch.
        if (count > 0) {
            DownloadNotice.start(this, page);
        }
    }

    private static final java.util.Set<String> RISKY = new java.util.HashSet<>(java.util.Arrays.asList(
            "apk", "xapk", "apks", "apkm", "aab", "exe", "msi", "bat", "cmd", "scr", "jar", "sh", "vbs", "ps1"));

    private static boolean risky(String name, String url) {
        String n = name == null || name.isEmpty() ? String.valueOf(Uri.parse(url == null ? "" : url).getLastPathSegment()) : name;
        int dot = n.lastIndexOf('.');
        return dot >= 0 && RISKY.contains(n.substring(dot + 1).toLowerCase(java.util.Locale.ROOT));
    }

    /** The APK the person asked for by tapping the F-Droid button: doesn't repeat the dangerous file notice. */
    void downloadApk(String url, String name, String ua, String referer) {
        runOnUiThread(() -> startDownload(url, name, null, ua, referer, true));
    }

    void download(String url, String name, Map<String, String> headers, String ua, String referer, boolean say) {
        download(url, name, headers, ua, referer, say, "");
    }

    /** Same, but with its own subfolder (the board button on Pinterest sends pinterest/<board>/). */
    void download(String url, String name, Map<String, String> headers, String ua, String referer, boolean say, String folder) {
        if (risky(name, url)) {
            runOnUiThread(() -> sassyConfirm("!", "dangerous file",
                    (name == null || name.isEmpty() ? "that file" : name) + " installs or runs stuff on your phone. if the site isn't trustworthy, it's a virus for sure.",
                    "don't download", "download anyway", () -> {
                    }, () -> startDownload(url, name, headers, ua, referer, say, folder)));
            return;
        }
        startDownload(url, name, headers, ua, referer, say, folder);
    }

    /** Link from another app (email, phone, store...): asks before leaving the browser. */
    void askExternal(Tab t, Uri u) {
        runOnUiThread(() -> {
            String s = String.valueOf(u.getScheme()).toLowerCase(java.util.Locale.ROOT);
            String what = s.equals("mailto") ? "write an email" : s.equals("tel") ? "call a number"
                    : s.startsWith("sms") ? "send a message" : s.equals("geo") ? "open the map"
                    : s.equals("market") ? "open the app store" : "open another app";
            String from = t.url.isEmpty() ? "this page" : Tab.pretty(t.url);
            sassyConfirm("↗", "open another app?", from + " wants to " + what + ". if you didn't click for that, leave it.",
                    "don't open", "open", () -> {
                    }, () -> {
                        try {
                            Intent i = "intent".equals(s) ? Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, u);
                            if ("intent".equals(s)) {
                                i.addCategory(Intent.CATEGORY_BROWSABLE);
                                i.setComponent(null);
                                i.setSelector(null);
                            }
                            startActivity(i);
                        } catch (Exception e) {
                            toast("no app opens this ✧");
                        }
                    });
        });
    }

    /** The https didn't open: asks whether it can go on without encryption. */
    void askInsecure(Tab t, String plain) {
        runOnUiThread(() -> sassyConfirm("!", "no secure connection",
                Tab.pretty(plain) + " didn't open with https. going on means opening without encryption: your password and what you type there, anyone on the network can read.",
                "go back", "go on anyway", () -> giveUp(t), () -> {
                    Tab.PLAIN_OK.add(Tab.host(plain));
                    if (t.web != null) {
                        t.web.loadUrl(plain);
                    }
                }));
    }

    private void startDownload(String url, String name, Map<String, String> headers, String ua, String referer, boolean say) {
        startDownload(url, name, headers, ua, referer, say, "");
    }

    private void startDownload(String url, String name, Map<String, String> headers, String ua, String referer, boolean say, String ownFolder) {
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        askBattery();
        String folder = ownFolder != null && !ownFolder.isEmpty() ? ownFolder : DanbooruSite.dir(this, url, referer, "", name);
        String tree = DanbooruSite.tree(this, url, referer);
        Downloader.start(this, url, name, headers, ua, referer, folder, tree);
        DownloadNotice.start(this, page);
        if (say) {
            toast("going to fetch ✧");
        }
    }

    /** Asks once to lift the battery restriction: without that Android may stop the download with the app closed. */
    void askBattery() {
        android.content.SharedPreferences sp = Store.prefs(this);
        // Checks the flag first: after the first ask this avoids the PowerManager round trip on every resume.
        if (sp.getBoolean("battery_asked", false)) {
            return;
        }
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        if (pm == null || pm.isIgnoringBatteryOptimizations(getPackageName())) {
            return;
        }
        sp.edit().putBoolean("battery_asked", true).apply();
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException ignored) {
        }
    }

    /** nhentai gallery: same notice and same line as the other downloads. */
    void gallery(String json, Tab tab) {
        runOnUiThread(() -> {
            // The User-Agent can only be read on the screen thread: from the JavaScript bridge it threw an exception.
            String ua = tab.web == null ? null : tab.web.getSettings().getUserAgentString();
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
            askBattery();
            Downloader.gallery(this, json, ua);
            DownloadNotice.start(this, page);
            toast("going to fetch ✧");
        });
    }

    void toast(String s) {
        runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show());
    }

    boolean chooseFile(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
        if (chooser != null) {
            chooser.onReceiveValue(null);
        }
        chooser = cb;
        try {
            startActivityForResult(p.createIntent(), FILE);
            return true;
        } catch (RuntimeException e) {
            chooser = null;
            return false;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == LOCKREQ) {
            asking = false;
            if (res == RESULT_OK) {
                unlocked = true;
                leftAt = android.os.SystemClock.elapsedRealtime();
                root.setVisibility(View.VISIBLE);
            } else {
                finish();
            }
            return;
        }
        if (req == FOLDERREQ) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                toast(DownloadFolder.choose(this, data.getData()) ? "I'll save it in " + DownloadFolder.label(this) + " ✧" : "I can't use that folder, pick another one on the device");
            }
            if (folderPaint != null) {
                folderPaint.run();
            }
            if (welcomeFolderPaint != null) {
                welcomeFolderPaint.run();
            }
            return;
        }
        if (req == PINFOLDERREQ) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                toast(DownloadFolder.choosePinterest(this, data.getData()) ? "Pinterest will save in " + DownloadFolder.pinterestLabel(this) + " ✧" : "I can't use that folder, pick another one on the device");
            }
            if (pinPaint != null) {
                pinPaint.run();
            }
            return;
        }
        if (req == DANFOLDERREQ) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                toast(DownloadFolder.chooseDanbooru(this, data.getData()) ? "Danbooru will save in " + DownloadFolder.danbooruLabel(this) + " ✧" : "I can't use that folder, pick another one on the device");
            }
            refreshDanFolder();
            return;
        }
        if (req == FILE && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
        }
    }

    /** Lock with the device's fingerprint or password: asks on opening and again after a minute away. */
    private void checkLock() {
        if (asking || !Shield.on(this, Shield.LOCK) || root == null) {
            return;
        }
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        if (km == null || !km.isDeviceSecure()) {
            return;
        }
        if (unlocked && android.os.SystemClock.elapsedRealtime() - leftAt < 60000) {
            return;
        }
        Intent in = km.createConfirmDeviceCredentialIntent("lune browser", "unlock to continue");
        if (in != null) {
            unlocked = false;
            asking = true;
            root.setVisibility(View.INVISIBLE);
            startActivityForResult(in, LOCKREQ);
        }
    }

    /** Fullscreen video: a null view leaves it. */
    private PlayerOverlay player;

    /** Site requests: camera, microphone, location, login and certificate. */
    final SitePrompts prompts = new SitePrompts(this, msg -> toast(msg));

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_QR) {
            if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                scanQr();
            } else {
                toast("no camera, no QR reading ✧");
            }
            return;
        }
        prompts.onPermissionsResult(requestCode);
    }

    void fullscreen(View view, WebChromeClient.CustomViewCallback cb) {
        var bars = getWindow().getInsetsController();
        if (view != null) {
            custom = view;
            customCb = cb;
            // The player from here (gestures, speed, brightness and volume) on top of the page's video.
            if (cur != null && cur.web != null && Store.flag(this, "player_overlay", true)) {
                Palette.sync();
                player = new PlayerOverlay(this, cur.web, view, cur.title, () -> fullscreen(null, null));
                setContentView(player);
            } else {
                setContentView(view);
            }
            updateBook();
            if (bars != null) {
                bars.hide(WindowInsets.Type.systemBars());
            }
        } else if (custom != null) {
            custom = null;
            if (player != null) {
                player.release();
                player.removeAllViews();
                player = null;
            }
            if (customCb != null) {
                customCb.onCustomViewHidden();
            }
            customCb = null;
            setContentView(root);
            updateBook();
            if (bars != null) {
                bars.show(WindowInsets.Type.systemBars());
            }
        }
    }

    // Lifecycle

    @Override
    public void onBackPressed() {
        if (tabPop != null && tabPop.getVisibility() == View.VISIBLE) {
            hideTabPop(true);
        } else if (pinSearchView != null) {
            closePinSearch();
        } else if (panel.getVisibility() == View.VISIBLE) {
            closeKeyboard();
            address.clearFocus();
        } else if (custom != null) {
            fullscreen(null, null);
        } else if (cur != null && cur.web != null && cur.web.canGoBack()) {
            historyGo(cur, true);
        } else if (tabList().size() > 1 || (cur != null && cur.incognito && !tabs.isEmpty())) {
            close(cur);
        } else {
            super.onBackPressed();
        }
    }

    private Tab frozenTab;
    private boolean liveDialog;
    /** With a menu or sheet on top, the page behind stops (animations, video, scripts); it comes back when it closes. */
    private final Runnable freezeRun = () -> {
        if (!liveDialog && frozenTab == null && cur != null && cur.web != null && !hasWindowFocus() && !isFinishing() && !musicOn()) {
            frozenTab = cur;
            cur.web.onPause();
        }
    };

    private void thawPage() {
        if (frozenTab != null) {
            if (frozenTab.web != null && frozenTab == cur) {
                frozenTab.web.onResume();
            }
            frozenTab = null;
        }
    }

    /** Holding a button that changes the page: it has to stay alive under the sheet. */
    private void livePage() {
        liveDialog = true;
        ui.removeCallbacks(freezeRun);
        thawPage();
    }

    /** Link that was copied and hasn't been offered yet: opens right away, warns with a pill or stays quiet, as set in the settings. */
    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            ui.removeCallbacks(freezeRun);
            liveDialog = false;
            thawPage();
        } else {
            ui.postDelayed(freezeRun, 600);
        }
        if (!focus || page == null || custom != null) {
            return;
        }
        int mode = Smart.clipMode(this);
        if (mode == 2 || mode == 3) {
            return;
        }
        String link = Smart.freshClip(this, cur == null ? "" : cur.url);
        if (link == null) {
            return;
        }
        String clean = tidy(link);
        if (mode == 0) {
            toast("opened what you copied ✧");
            newTabHere(clean, true);
            return;
        }
        TextView t = clipPill("open " + Tab.pretty(clean) + "? ↗");
        boolean top = Smart.clipPos(this) == 1;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, (top ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(this, 16);
        lp.bottomMargin = Ui.dp(this, 28);
        page.addView(t, lp);
        t.setAlpha(0f);
        t.setTranslationY(Ui.dp(this, top ? -12 : 12));
        t.animate().alpha(1f).translationY(0).setDuration(200).start();
        Runnable gone = () -> {
            if (t.getParent() != null) {
                page.removeView(t);
            }
        };
        t.setOnClickListener(v -> {
            gone.run();
            newTabHere(clean, true);
        });
        int stay = Smart.clipStay(this);
        if (stay < 3) {
            t.postDelayed(gone, new long[]{4000, 7000, 15000}[stay]);
        }
    }

    private TextView clipPill(String text) {
        TextView t = Ui.label(this, text, 14, Ui.TEXT);
        t.setTypeface(Ui.serifItalic());
        t.setBackground(Ui.ombre(Ui.dp(this, 24), Ui.dp(this, 1)));
        t.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 13));
        t.setElevation(Ui.dp(this, 12));
        return t;
    }

    /** Menu for the copied link only: what to do, where it shows up and how long it stays, all with symbols. */
    private void showClipSettings() {
        Runnable[] show = new Runnable[1];
        LinearLayout body = openSheet("link copied", "what to do when you copy a link", 86, show);
        sectionColor = Ui.HONEY;
        int[] mode = {Smart.clipMode(this)};
        int[] pos = {Smart.clipPos(this)};
        int[] stay = {Smart.clipStay(this)};

        // The three ways: icon, name and a short sentence.
        // order on screen: open, warn, in the bar, nothing (the stored numbers stay the same)
        int[] val = {0, 1, 3, 2};
        String[] names = {"open right away", "just warn", "bar only", "nothing"};
        String[] notes = {"the page opens by itself in another tab", "a pill asks; tap to open", "shows up when you tap the address, to paste", "ignores what you copied"};
        String[] icons = {"i:bolt", "i:bell", "⌕", "✕"};
        LinearLayout[] cards = new LinearLayout[4];
        View[] marks = new View[4];
        LinearLayout moreBox = new LinearLayout(this);
        moreBox.setOrientation(LinearLayout.VERTICAL);
        ClipMock[] mocks = new ClipMock[2];
        LinearLayout[] posCells = new LinearLayout[2];
        LinearLayout[] stayCells = new LinearLayout[4];
        TextView[] stayNums = new TextView[4];
        Runnable paint = () -> {
            for (int i = 0; i < 4; i++) {
                boolean on = val[i] == mode[0];
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x26) : Ui.a(Ui.TEXT, 0x0C), Ui.dp(this, 20));
                g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x18));
                cards[i].setBackground(g);
                marks[i].setBackground(on ? Ui.round(Ui.HONEY, Ui.dp(this, 11)) : circleStroke(Ui.a(Ui.TEXT, 0x44)));
                ((android.view.ViewGroup) marks[i]).getChildAt(0).setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            }
            for (int i = 0; i < 2; i++) {
                boolean on = i == pos[0];
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x26) : Ui.a(Ui.TEXT, 0x0C), Ui.dp(this, 20));
                g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x18));
                posCells[i].setBackground(g);
                mocks[i].setOn(on);
            }
            for (int i = 0; i < 4; i++) {
                boolean on = i == stay[0];
                android.graphics.drawable.GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x26) : Ui.a(Ui.TEXT, 0x0C), Ui.dp(this, 18));
                g.setStroke(Ui.dp(this, on ? 2 : 1), on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x18));
                stayCells[i].setBackground(g);
                stayNums[i].setTextColor(on ? Ui.HONEY : Ui.TEXT);
            }
            moreBox.setVisibility(mode[0] == 1 ? View.VISIBLE : View.GONE);
        };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout c = new LinearLayout(this);
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
            c.addView(Ui.badge(this, icons[i], 42, 16, Ui.HONEY, Ui.a(Ui.HONEY, 0x22)), new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
            LinearLayout w = new LinearLayout(this);
            w.setOrientation(LinearLayout.VERTICAL);
            w.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
            TextView t = Ui.label(this, names[i], 16, Ui.TEXT);
            t.setGravity(Gravity.START);
            t.setTypeface(Ui.medium());
            TextView n = Ui.label(this, notes[i], 12, Ui.DIM);
            n.setGravity(Gravity.START);
            w.addView(t);
            w.addView(n);
            c.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
            FrameLayout mk = new FrameLayout(this);
            mk.addView(new Icons(this, Icons.CHECK, Ui.BAR), new FrameLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14), Gravity.CENTER));
            c.addView(mk, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
            cards[i] = c;
            marks[i] = mk;
            c.setOnClickListener(v -> {
                mode[0] = val[idx];
                Smart.setClipMode(this, val[idx]);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
            });
            Ui.press(c);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = Ui.dp(this, 10);
            body.addView(c, cp);
        }

        // Only when it warns: where (a little phone shows it) and how long.
        LinearLayout posRow = new LinearLayout(this);
        posRow.setPadding(0, Ui.dp(this, 18), 0, 0);
        String[] posNames = {"at the bottom", "on top"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
            // the order is: first "on top", then "at the bottom", as on screen
            boolean top = i == 1;
            ClipMock m = new ClipMock(this, top);
            mocks[idx] = m;
            cell.addView(m, new LinearLayout.LayoutParams(-1, Ui.dp(this, 74)));
            TextView pn = Ui.label(this, posNames[i], 12, Ui.a(Ui.TEXT, 0xCC));
            pn.setPadding(0, Ui.dp(this, 6), 0, 0);
            cell.addView(pn);
            posCells[idx] = cell;
            cell.setOnClickListener(v -> {
                pos[0] = idx;
                Store.setNum(this, "clippos", idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
            });
            Ui.press(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 10);
            posRow.addView(cell, lp);
        }
        moreBox.addView(posRow);

        LinearLayout stayRow = new LinearLayout(this);
        stayRow.setPadding(0, Ui.dp(this, 10), 0, 0);
        String[] nums = {"4", "7", "15", "∞"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            cell.addView(new Icons(this, Icons.CLOCK, Ui.a(Ui.TEXT, 0x99)), new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
            TextView num = Ui.label(this, nums[i], 20, Ui.TEXT);
            num.setTypeface(Ui.medium());
            num.setPadding(0, Ui.dp(this, 4), 0, 0);
            cell.addView(num);
            stayCells[idx] = cell;
            stayNums[idx] = num;
            cell.setOnClickListener(v -> {
                stay[0] = idx;
                Store.setNum(this, "clipstay", idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                paint.run();
            });
            Ui.press(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 8);
            stayRow.addView(cell, lp);
        }
        moreBox.addView(stayRow);
        body.addView(moreBox);
        paint.run();
        show[0].run();
    }

    private android.graphics.drawable.GradientDrawable circleStroke(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(Color.TRANSPARENT);
        g.setStroke(Ui.dp(this, 2), color);
        return g;
    }

    @Override
    protected void onStart() {
        super.onStart();
        checkLock();
        if (playbackStarted) {
            playbackStarted = false;
            PlaybackService.stop(this);
        }
        if (holding != null && holding.web instanceof MediaWebView) {
            ((MediaWebView) holding.web).resumeVisibility();
        }
        holding = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!asking) {
            askBattery();
        }
        ui.removeCallbacks(pinWatch);
        lastTick = android.os.SystemClock.elapsedRealtime();
        sweepEmpty();
        // updateQuick recomputes visibility on every call and only rebuilds when the look/favorites changed.
        updateQuick();
        ui.postDelayed(pinWatch, 1500);
        if (cur != null && cur.web != null) {
            cur.web.onResume();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Asks for memory for real (not just when going to the background): releases cached thumbnails and backdrops.
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            return;
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            Favicons.trim();
            Downloads.trim();
            LibrarySheet.trimThumbs();
            Ui.trimBackdrops();
            Ui.trimProfiles();
            Pinterest.trim();
            FDroid.trim();
            // Saved page captures of the tabs that are not on screen: they reload from the page when needed.
            // Both lists walked directly: allTabs() would allocate a combined copy right when memory is short.
            for (Tab t : tabs) {
                if (t != cur) {
                    t.snap = null;
                }
            }
            for (Tab t : anonTabs) {
                if (t != cur) {
                    t.snap = null;
                }
            }
        }
    }

    @Override
    protected void onPause() {
        Tab.flushCookiesAsync();
        ui.removeCallbacks(pinWatch);
        lastTick = 0;
        // Drains pending history/stats before going to background (bounded wait), closing the loss window.
        Store.flush(this);
        // Playing sound: holds the open page and lets the service keep it alive.
        holding = null;
        Tab player = cur;
        if (!isFinishing() && player != null && player.web instanceof MediaWebView && !Home.is(player.url) && (musicOn() || player.played)) {
            holding = player;
            ((MediaWebView) player.web).keepVisible();
        }
        if (cur != null && cur.web != null && cur != holding) {
            cur.web.onPause();
        }
        super.onPause();
    }

    /** Saves which tabs are open and which one is current. */
    void saveTabs() {
        StringBuilder sb = new StringBuilder();
        int at = 0, saved = 0;
        Tab active = cur != null && !cur.incognito ? cur : lastNormal;
        for (Tab t : tabs) {
            String u = t.saved();
            if (u != null && (u.startsWith("http") || u.equals(Home.URL))) {
                if (t == active) {
                    at = saved;
                }
                sb.append(u).append('\n');
                saved++;
            }
        }
        Store.tabs(this, sb.toString(), at);
    }

    private final Runnable saveSoon = this::saveTabs;

    /** The list changed (tab switched, page opened): saves right away, without waiting for the app to leave the screen. If the app is killed by force, it comes back where it was. */
    void tabsChanged() {
        ui.removeCallbacks(saveSoon);
        ui.postDelayed(saveSoon, 1200L);
    }

    @Override
    protected void onStop() {
        Tab.flushCookiesAsync();
        leftAt = android.os.SystemClock.elapsedRealtime();
        saveTabs();
        if (holding != null && !isFinishing()) {
            PlaybackService.start(this, holding);
            playbackStarted = true;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        // Drops callbacks still queued (snapIdle, freezeRun, saveSoon, toasts...) that would run on a dead screen.
        ui.removeCallbacksAndMessages(null);
        if (celReceiver != null) {
            try {
                unregisterReceiver(celReceiver);
            } catch (RuntimeException ignored) {
            }
        }
        for (Tab t : allTabs()) {
            t.destroy();
        }
        super.onDestroy();
    }

    private android.content.BroadcastReceiver celReceiver;

    /** Whether onStop started the playback service (so onStart only stops it when there's something to stop). */
    private static boolean playbackStarted;

    /** Test command over adb (the cel script): only opens app screens, doesn't touch any data. */
    private void registerCel() {
        celReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context c, Intent i) {
                String cmd = i.getStringExtra("cmd");
                if (cmd == null) {
                    return;
                }
                ui.post(() -> {
                    switch (cmd) {
                        case "menu": showMenu(); break;
                        case "truques": showTricks(); break;
                        case "ajustes": showSettings(); break;
                        case "abas": showTabs(); break;
                        case "qr": scanQr(); break;
                        case "achar": showFind(); break;
                        case "lista": showTabPop(false); break;
                        case "pausar": if (cur != null && cur.web != null) cur.web.onPause(); break;
                        case "retomar": if (cur != null && cur.web != null) cur.web.onResume(); break;
                        default: break;
                    }
                });
            }
        };
        registerReceiver(celReceiver, new android.content.IntentFilter(getPackageName() + ".CEL"), android.content.Context.RECEIVER_EXPORTED);
    }
}
