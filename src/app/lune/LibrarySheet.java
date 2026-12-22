package app.lune;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Favorites, history and downloads in a single sheet. */
final class LibrarySheet {
    private static final int BOOKMARKS = 0;
    private static final int HISTORY = 1;
    private static final int DOWNLOADS = 2;
    private static final String[] TABS = {"Favorites", "History", "Downloads"};
    private static final int[] ICONS = {BrowserIcon.STAR, BrowserIcon.HISTORY, BrowserIcon.DOWNLOAD};
    private static final Locale LOCALE = new Locale("pt", "BR");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** A single thread: removing, undoing and rereading history happen in tap order. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final ExecutorService IMAGES = Executors.newFixedThreadPool(2);
    /** Separate, because these come from the network. */
    static final ExecutorService THUMBS = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };
    /** Frees the thumbnails in memory when the system asks. */
    static void trimThumbs() {
        THUMB_CACHE.evictAll();
    }
    private static final ArgbEvaluator ARGB = new ArgbEvaluator();

    private static final int HEADER = 0;
    private static final int SITE = 1;
    private static final int FILE = 2;
    /** The progress of all downloads together. */
    private static final int SUMMARY = 3;
    /** Images and videos done, side by side. */
    private static final int GALLERY = 4;
    /** Favorites: icons side by side. */
    private static final int CARD = 5;
    private static final int COLS = Constellation.COLS;
    /** History: a stop on the day's timeline. */
    private static final int STOP = 6;
    private static final int TILES = 4;
    private static final int MOSAIC = 3;

    /** Where each tab stopped: the row at the top or, in history, its time, because opening a site takes the row to the top. */
    private static final boolean[] PLACE_SCROLLED = new boolean[3];
    private static final long[] PLACE_ID = new long[3];
    private static final int[] PLACE_INDEX = new int[3];
    private static final int[] PLACE_TOP = new int[3];

    private static final class Row {
        final int type;
        final long id;
        String title;
        String sub = "";
        String side;
        String host;
        String iconKey;
        Store.Bookmark bookmark;
        Store.HistoryEntry entry;
        Dl.Item item;
        List<Dl.Item> items;
        List<Store.Bookmark> marks;
        /** Favorites: which line it is and how many the next one has. Downloads: the arrangement of the mosaic. */
        int line;
        int below;
        /** Titles of days: the day, for its moon. */
        long day = Long.MIN_VALUE;
        /** History: right after another page of the same site. */
        boolean follows;
        Row(int type, long id, String title) {
            this.type = type;
            this.id = id;
            this.title = title;
        }
    }

    /** Pieces of a recycled row. */
    private static final class Holder {
        Row row;
        TextView title;
        TextView sub;
        TextView side;
        TextView letter;
        ImageView image;
        Planet planet;
        DayMoon moon;
        View dot;
        /** Mosaic arrangement currently laid out here. */
        int mosaic = -1;
        BrowserIcon trailing;
        /** Try until it downloads: on and off. */
        BrowserIcon insist;
        DownloadFill fill;
        DownloadRing ring;
        /** Symbol and number pairs of the overall progress. */
        BrowserIcon[] marks;
        TextView[] facts;
        GradientDrawable tile;
        BrowserIcon symbol;
        GradientDrawable card;
        GradientDrawable touch;
        /** Gallery frames. */
        Holder[] tiles;
        Dl.Item item;
        Store.Bookmark mark;
        View card0;
        volatile String imageKey;
        Bitmap shownIcon;
        String shownHost;
        float lastTop = -1f;
        float lastBottom = -1f;
        /** Reused summary: the same builder with spans gets new text on every update. */
        android.text.SpannableStringBuilder summary;
        /** Last values painted in each label: progress updates four times a second and rewriting the same text relayouts the row. */
        String subText, sideText;
        int subColor, sideColor;
        boolean subColorSet, sideColorSet;
        int insistLook = Integer.MIN_VALUE;
        int summaryDone = Integer.MIN_VALUE, summaryCount = Integer.MIN_VALUE;
        String[] factText = new String[3];
        int[] factColor = new int[3];
        boolean[] factColorSet = new boolean[3];
        /** Picture already shown in the row's ImageView: avoids re-setting the same bitmap on every scroll rebind. */
        Bitmap shownPic;
        String shownPicKey;
        /** Fetch already running for this holder: a scroll rebind while the previous request is in flight used to queue a duplicate. */
        String loadingPicKey;
        String loadingIconKey;
        String titleText;
        String letterText;
        int letterSize = -1;
        int letterColor;
        boolean letterColorSet;
        int headerTop = -1;
        /** bindCard derivation (host/address) of the last bookmark bound here: scroll rebinds recomputed Tab.host twice per bind. */
        String cardUrl, cardTitle, cardHost, cardGlyph;
        boolean cardBlank;
        /** Upper-case initial of the last name passed to applyIcon: substring+toUpperCase allocated on every bind. */
        String letterSource, letterInitial;
        /** bindFile derivation of the last item bound here: ext/symbol/trailing recomputed on every scroll rebind. */
        Dl.Item fileItem;
        String fileName, fileMime;
        int fileState;
        boolean fileSet;
        /** Last gallery tile bound here: the video test lower-cased the name on every scroll rebind. */
        Dl.Item galItem;
        String galName, galMime;
        /** updateFile inputs of the last call: status strings were rebuilt on every bind even when nothing moved. */
        long updId, updGot, updTotal, updSpeed;
        int updState;
        boolean updInsist, updSet;
        String updError, updUrl;
    }

    /** Thousands with a dot, like String.format("%,d", ...) in pt-BR, without allocating a formatter per update. */
    private static String grouped(long n) {
        if (n < 1000) {
            return Long.toString(n);
        }
        String s = Long.toString(n);
        int len = s.length();
        StringBuilder b = new StringBuilder(len + len / 3);
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                b.append('.');
            }
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    private final Context context;
    private final BrowserSheets.Actions actions;
    private final AlertDialog dialog;
    private final LinearLayout root;
    private final Tabs tabs;
    private final MoonSky sky;
    /** How many there are in the open tab, big in the sky. */
    private final TextView heading;
    private final BrowserIcon action;
    private final BrowserIcon finder;
    /** Switches the look: small grid or mosaic in downloads, simple list or grouped by site in history. */
    private final Frames frames;
    private boolean grid;
    private boolean simple;
    private final LinearLayout searchBar;
    private final EditText search;
    private final BrowserIcon clear;
    private final Pager pager;
    private final Page[] pages = new Page[3];
    private final LinearLayout undoBar;
    private final TextView undoText;
    private final TextView undoButton;
    private final Runnable hideUndo = this::hideUndo;
    private final SimpleDateFormat hour = new SimpleDateFormat("HH:mm", LOCALE);
    /** Thumbnail sizes calculated once: dp() was called per thumbnail loaded/drawn. */
    private final int thumbPx;
    /** Density captured once: dp() went through Palette (getResources + volatile) on every bind/drag point. */
    private final float density;
    private final Size pictureSize;
    private final android.text.style.RelativeSizeSpan summaryScale = new android.text.style.RelativeSizeSpan(0.6f);
    private final android.text.style.ForegroundColorSpan summaryColor;
    /** Images that don't exist, so they aren't looked up again on every scroll. */
    private final Set<String> missing = ConcurrentHashMap.newKeySet();

    /** Null until they arrive from the other thread. */
    private List<Store.HistoryEntry> history;
    private List<Dl.Item> legacy;
    private String signature = "";
    private String queryText = "";
    private int tab;
    private volatile boolean closed;
    private long backdropTime;
    private final long opened = SystemClock.uptimeMillis();
    private int arriving;

    static void show(Context context, int tab, BrowserSheets.Actions actions) {
        Palette.sync();
        new LibrarySheet(context, Math.max(0, Math.min(2, tab)), actions);
    }

    private LibrarySheet(Context context, int tab, BrowserSheets.Actions actions) {
        this.context = context;
        this.actions = actions;
        this.tab = tab;
        density = context.getResources().getDisplayMetrics().density;
        thumbPx = dp(200);
        pictureSize = new Size(dp(220), dp(220));
        summaryColor = new android.text.style.ForegroundColorSpan(Palette.alpha(Palette.text, 0x99));
        dialog = new SheetDialog(context);
        root = BrowserSheets.sheetContainer(context, 14);
        root.setPadding(0, 0, 0, 0);
        root.setClipToOutline(true);
        root.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                Palette.roundRect(MoonSky.ground(), 0, 0, dp(30)), new Stars(density)}));
        sky = new MoonSky(context, false);
        heading = text("", 30, Palette.text, false);
        heading.setTypeface(Ui.serif());
        heading.setSingleLine(true);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        hl.setMargins(dp(22), 0, dp(118), dp(12));
        sky.addView(heading, hl);
        // the whole sky is the handle
        sky.addView(handle(), fill());
        root.addView(sky, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));

        // Tabs, search and action on a single row; the search field appears when asked.
        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        tabs = new Tabs(context);
        head.addView(tabs, new LinearLayout.LayoutParams(0, dp(38), 1f));
        grid = Store.flag(context, "library_grid", false);
        simple = Store.flag(context, "library_simple", false);
        frames = new Frames(context);
        frames.setOnClickListener(v -> toggleLook());
        Palette.springy(frames);
        frames.setVisibility(View.GONE);
        head.addView(frames, new LinearLayout.LayoutParams(dp(32), dp(32)));
        finder = new BrowserIcon(context, BrowserIcon.SEARCH, Palette.text);
        finder.setThin();
        finder.setContentDescription("Search");
        finder.setOnClickListener(v -> toggleSearch());
        Palette.springy(finder);
        LinearLayout.LayoutParams finderLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        finderLp.leftMargin = dp(8);
        head.addView(finder, finderLp);
        action = new BrowserIcon(context, BrowserIcon.ADD, Palette.text);
        action.setThin();
        Palette.springy(action);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        actionLp.leftMargin = dp(10);
        head.addView(action, actionLp);
        LinearLayout.LayoutParams headLp = wide();
        headLp.setMargins(dp(12), dp(4), dp(14), dp(6));
        root.addView(head, headLp);

        LinearLayout bar = new LinearLayout(context);
        searchBar = bar;
        bar.setVisibility(View.GONE);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout field = new LinearLayout(context);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(dp(12), 0, dp(4), 0);
        GradientDrawable fieldBg = Palette.roundRect(Palette.alpha(Palette.text, 0x0F), 0, 0, dp(20));
        field.setBackground(fieldBg);
        BrowserIcon lens = new BrowserIcon(context, BrowserIcon.SEARCH, Palette.dim);
        lens.setThin();
        field.addView(lens, new LinearLayout.LayoutParams(dp(20), dp(20)));
        search = BrowserSheets.field(context, "", "");
        search.setBackground(null);
        search.setPadding(dp(10), 0, 0, 0);
        search.setOnFocusChangeListener((v, focused) -> fieldBg.setStroke(focused ? dp(1) : 0, Palette.alpha(Palette.accent, 0x99)));
        field.addView(search, new LinearLayout.LayoutParams(0, dp(40), 1f));
        clear = new BrowserIcon(context, BrowserIcon.CLOSE, Palette.dim);
        clear.setThin();
        clear.setContentDescription("Clear search");
        clear.setVisibility(View.INVISIBLE);
        clear.setOnClickListener(v -> search.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(dp(36), dp(36)));
        bar.addView(field, new LinearLayout.LayoutParams(0, dp(40), 1f));
        LinearLayout.LayoutParams barLp = wide();
        barLp.setMargins(dp(12), dp(2), dp(12), dp(4));
        root.addView(bar, barLp);

        // Fixed height: switching tabs doesn't change the sheet's size. With the keyboard open it shrinks.
        int tallest = (int) (context.getResources().getDisplayMetrics().heightPixels * 0.6f);
        FrameLayout body = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY) {
                    int room = MeasureSpec.getMode(heightSpec) == MeasureSpec.AT_MOST ? MeasureSpec.getSize(heightSpec) : tallest;
                    heightSpec = MeasureSpec.makeMeasureSpec(Math.min(room, tallest), MeasureSpec.EXACTLY);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        pager = new Pager(context);
        for (int i = 0; i < 3; i++) {
            pages[i] = new Page(i);
            pager.addView(pages[i].box, fill());
        }
        body.addView(pager, fill());

        undoBar = new LinearLayout(context);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(dp(18), 0, dp(6), 0);
        undoBar.setBackground(Palette.roundRect(blend(MoonSky.ground(), Palette.text, 0.16f), 0, 0, dp(22)));
        undoBar.setElevation(dp(6));
        undoBar.setClickable(true);
        undoText = text("", 13, Palette.text, false);
        undoText.setSingleLine(true);
        undoText.setEllipsize(TextUtils.TruncateAt.END);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        undoButton = text("Undo", 13, Palette.accent, true);
        undoButton.setGravity(Gravity.CENTER);
        undoButton.setPadding(dp(14), 0, dp(14), 0);
        undoButton.setBackground(new RippleDrawable(ColorStateList.valueOf(Palette.alpha(Palette.accent, 0x33)), null, Palette.roundRect(0xFFFFFFFF, 0, 0, dp(18))));
        undoBar.addView(undoButton, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        undoBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams undoLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), Gravity.BOTTOM);
        undoLp.setMargins(dp(12), 0, dp(12), dp(10));
        body.addView(undoBar, undoLp);

        // The weight lets it shrink with the keyboard open.
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.INVISIBLE);
                queryText = s.toString().trim().toLowerCase(Locale.ROOT);
                boolean all = queryText.isEmpty();
                for (Page p : pages) {
                    if (p.ready) {
                        p.returning = all;
                        if (p.index == tab) {
                            p.render(!all);
                            if (!all && !p.rows.isEmpty()) {
                                p.list.setSelection(0);
                            }
                        } else {
                            p.stale = true;
                        }
                    }
                }
            }
        });
        Runnable onChange = this::refreshDownloads;
        Downloader.listener = onChange;
        dialog.setOnDismissListener(d -> {
            closed = true;
            pager.stop();
            MAIN.removeCallbacks(hideUndo);
            if (Downloader.listener == onChange) {
                Downloader.listener = null;
            }
        });
        pages[tab].prepare();
        pager.setAt(tab);
        enterTab();
        BrowserSheets.presentBottomSheet(dialog, root);
        sky.rise();
        blurBehind();
        // The neighbors are ready on the next frame, without waiting for the whole animation.
        MAIN.post(this::prepareAll);
    }

    /** The page is blurred behind the sheet, like in the download-images one. */
    private void blurBehind() {
        android.view.Window w = dialog.getWindow();
        if (w != null && android.os.Build.VERSION.SDK_INT >= 31 && context.getSystemService(android.view.WindowManager.class).isCrossWindowBlurEnabled()) {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(dp(20));
            w.setAttributes(lp);
            w.setDimAmount(0.42f);
        }
    }

    // ---- Navigation ----

    private void open(int next) {
        if (next >= 0 && next <= 2) {
            prepareAll();
            pager.settle(next);
        }
    }

    private void toggleSearch() {
        boolean open = searchBar.getVisibility() != View.VISIBLE;
        InputMethodManager keyboard = context.getSystemService(InputMethodManager.class);
        searchBar.setVisibility(open ? View.VISIBLE : View.GONE);
        finder.setKind(open ? BrowserIcon.UP : BrowserIcon.SEARCH);
        finder.setContentDescription(open ? "Close search" : "Search");
        if (open) {
            search.requestFocus();
            search.post(() -> keyboard.showSoftInput(search, 0));
        } else {
            keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.clearFocus();
            if (search.length() > 0) {
                search.setText("");
            }
        }
    }

    private void prepareAll() {
        if (!closed) {
            for (Page p : pages) {
                p.prepare();
            }
            flushStale();
        }
    }

    /** Tabs left behind during the search are only built when they're going to appear. */
    private void flushStale() {
        boolean all = queryText.isEmpty();
        for (Page p : pages) {
            if (p.ready && p.stale) {
                p.returning = all;
                p.render(true);
                if (!all && !p.rows.isEmpty()) {
                    p.list.setSelection(0);
                }
            }
        }
    }

    private void enterTab() {
        if (renaming && tab != BOOKMARKS) {
            renaming = false;
            pages[BOOKMARKS].render(false);
        }
        flushStale();
        search.setHint(tab == BOOKMARKS ? "Search favorites" : tab == HISTORY ? "Search history" : "Search downloads");
        if (tab == BOOKMARKS) {
            setAction(BrowserIcon.ADD, "New favorite", () -> {
                dialog.dismiss();
                String[] page = actions.page();
                actions.showAddBookmark(page[0], page[1]);
            });
        } else if (tab == HISTORY) {
            setAction(BrowserIcon.TRASH, "Clear history", this::askClearHistory);
        } else {
            setAction(BrowserIcon.TRASH, "Clear list", () -> ((MainActivity) context).clearWheel(
                    () -> Dl.clearFinished(context), () -> Dl.clear(context)));
        }
        frames.setVisibility(tab == BOOKMARKS ? View.GONE : View.VISIBLE);
        frames.name();
        tabs.select(tab);
        nameTab();
    }

    private void nameTab() {
        Page p = pages[tab];
        String one = tab == BOOKMARKS ? "favorite" : tab == HISTORY ? "page" : "file";
        String now = !p.ready || p.count == 0 ? TABS[tab] : grouped(p.count) + " " + (queryText.isEmpty() ? p.count == 1 ? one : one + "s" : "found");
        if (renaming && tab == BOOKMARKS) {
            now = "Rename which?";
        }
        if (now.contentEquals(heading.getText())) {
            return;
        }
        boolean first = heading.length() == 0;
        heading.setText(now);
        if (!first) {
            heading.setAlpha(0f);
            heading.setTranslationY(dp(6));
            heading.animate().alpha(1f).translationY(0f).setDuration(180L).setInterpolator(Palette.EASE_OUT).start();
        }
    }

    private void setAction(int icon, String description, Runnable run) {
        action.setKind(icon);
        action.setContentDescription(description);
        action.setTooltipText(description);
        action.setOnClickListener(v -> run.run());
    }

    private void loadHistory() {
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            List<Store.HistoryEntry> loaded = Store.historyEntries(app);
            MAIN.post(() -> {
                history = loaded;
                if (!closed) {
                    pages[HISTORY].render(true);
                }
            });
        });
    }

    private void loadLegacy() {
        Context app = context.getApplicationContext();
        IMAGES.execute(() -> {
            List<Dl.Item> loaded = legacyItems(app);
            MAIN.post(() -> {
                legacy = loaded;
                if (!closed) {
                    pages[DOWNLOADS].render(true);
                }
            });
        });
    }

    // ---- Building the list ----

    private String query() {
        return queryText;
    }

    /** One tab, with its own list and position: nothing is reused between favorites, history and downloads. */
    private final class Page {
        final int index;
        final FrameLayout box;
        final ListView list;
        final RowAdapter adapter = new RowAdapter(this);
        private float fadeAlpha = -1f;
        private final LinearLayout empty;
        private final TextView emptyTitle;
        private final TextView emptyHint;
        List<Row> rows = new ArrayList<>();
        boolean ready;
        boolean returning;
        boolean stale;
        /** Items in all the groups together. */
        int count;

        Page(int index) {
            this.index = index;
            box = new FrameLayout(context);
            list = new ListView(context);
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setSelector(new ColorDrawable(0));
            list.setVerticalScrollBarEnabled(false);
            list.setClipToPadding(false);
            list.setPadding(0, dp(index == BOOKMARKS ? 8 : 0), 0, dp(14));
            list.setAdapter(adapter);
            box.addView(list, fill());

            // Gradients on top instead of fadingEdge, which draws the whole list on another layer.
            // At the height where the list starts, the sheet still has a bit of the theme color.
            View topFade = fade(GradientDrawable.Orientation.TOP_BOTTOM, MoonSky.ground());
            topFade.setAlpha(0f);
            box.addView(topFade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20), Gravity.TOP));
            box.addView(fade(GradientDrawable.Orientation.BOTTOM_TOP, MoonSky.ground()),
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16), Gravity.BOTTOM));
            list.setOnScrollListener(new AbsListView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(AbsListView view, int state) {
                    if (state == SCROLL_STATE_TOUCH_SCROLL && search.hasFocus()) {
                        context.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
                    }
                }

                @Override
                public void onScroll(AbsListView view, int firstVisible, int visible, int total) {
                    View child = view.getChildAt(0);
                    float past = child == null ? 0 : firstVisible > 0 ? 1f : -child.getTop() / (float) dp(18);
                    float next = Math.max(0f, Math.min(1f, past));
                    if (next != fadeAlpha) {
                        fadeAlpha = next;
                        topFade.setAlpha(next);
                    }
                    remember(child, firstVisible);
                }
            });

            empty = new LinearLayout(context);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(32), 0, dp(32), dp(24));
            ImageView moon = new ImageView(context);
            moon.setImageBitmap(MoonDot.phase(context, 0, false));
            moon.setColorFilter(new android.graphics.LightingColorFilter(MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.4f) & 0xFFFFFF, 0));
            empty.addView(moon, new LinearLayout.LayoutParams(dp(92), dp(92)));
            emptyTitle = text("", 22, Palette.text, false);
            emptyTitle.setTypeface(Ui.serif());
            emptyTitle.setPadding(0, dp(14), 0, dp(4));
            empty.addView(emptyTitle);
            emptyHint = text("", 14, Palette.dim, false);
            emptyHint.setGravity(Gravity.CENTER);
            empty.addView(emptyHint);
            empty.setVisibility(View.GONE);
            box.addView(empty, fill());
        }

        /** Builds the tab the first time it's needed. */
        void prepare() {
            if (ready) {
                return;
            }
            ready = true;
            returning = query().isEmpty();
            render(false);
            if (index == HISTORY) {
                loadHistory();
            } else if (index == DOWNLOADS) {
                loadLegacy();
            }
        }

        void render(boolean animate) {
            if (!ready) {
                return;
            }
            stale = false;
            String q = query();
            List<Row> next = new ArrayList<>();
            if (index == BOOKMARKS) {
                bookmarkRows(q, next);
            } else if (index == HISTORY) {
                historyRows(q, next);
            } else {
                downloadRows(q, next);
            }
            count = countGroups(next);
            Map<Long, Integer> before = animate && index == tab && list.isLaidOut() ? positions() : null;
            rows = next;
            adapter.notifyDataSetChanged();
            if (before != null) {
                flow(before);
            }

            if (index == tab) {
                nameTab();
            }
            boolean loading = index == HISTORY ? history == null : index == DOWNLOADS && legacy == null;
            if (returning) {
                goBack(loading);
            }
            boolean none = next.isEmpty() && !loading;
            if (none) {
                boolean searching = !q.isEmpty();
                emptyTitle.setText(searching ? "Nothing found" : index == BOOKMARKS ? "No favorites" : index == HISTORY ? "History is empty" : "No downloads");
                emptyHint.setText(searching ? "Try other words" : index == BOOKMARKS ? "Tap + to save a site"
                        : index == HISTORY ? "The sites you visit show up here" : "The files you download show up here");
            }
            empty.setVisibility(none ? View.VISIBLE : View.GONE);
        }

        private void remember(View top, int at) {
            if (top == null || returning || at >= rows.size() || !query().isEmpty()) {
                return;
            }
            Row r = ((Holder) top.getTag()).row;
            // Between swapping the data and redoing the layout, the row on screen is still from the previous list.
            if (r != rows.get(at)) {
                return;
            }
            PLACE_SCROLLED[index] = at > 0 || top.getTop() < 0;
            PLACE_INDEX[index] = at;
            PLACE_TOP[index] = top.getTop();
            if (index == HISTORY && r.type == HEADER && at + 1 < rows.size()) {
                r = rows.get(at + 1);
                PLACE_INDEX[index] = at + 1;
                PLACE_TOP[index] = top.getBottom();
            }
            PLACE_ID[index] = r.entry != null ? r.entry.time : r.id;
        }

        /** Goes back to where the tab stopped; waits for the rest of the list if the row hasn't arrived yet. */
        private void goBack(boolean loading) {
            // With something downloading, what matters is at the start.
            if (!PLACE_SCROLLED[index] || (!rows.isEmpty() && rows.get(0).type == SUMMARY)) {
                returning = false;
                list.setSelection(0);
                return;
            }
            int at = -1;
            for (int i = 0; i < rows.size() && at < 0; i++) {
                Row r = rows.get(i);
                at = (r.entry != null ? r.entry.time <= PLACE_ID[index] : r.id == PLACE_ID[index]) ? i : -1;
            }
            if (at < 0 && loading) {
                return;
            }
            returning = false;
            list.setSelectionFromTop(at >= 0 ? at : Math.max(0, Math.min(PLACE_INDEX[index], rows.size() - 1)), PLACE_TOP[index]);
        }

        private Map<Long, Integer> positions() {
            Map<Long, Integer> out = new HashMap<>();
            for (int i = 0; i < list.getChildCount(); i++) {
                View v = list.getChildAt(i);
                out.put(((Holder) v.getTag()).row.id, Math.round(v.getTop() + v.getTranslationY()));
            }
            return out;
        }

        /** Takes each row from where it was to its new place; the ones that weren't showing appear gradually. */
        private void flow(Map<Long, Integer> before) {
            list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    list.getViewTreeObserver().removeOnPreDrawListener(this);
                    for (int i = 0; i < list.getChildCount(); i++) {
                        View v = list.getChildAt(i);
                        Integer top = before.get(((Holder) v.getTag()).row.id);
                        if (top == null) {
                            v.setAlpha(0f);
                        } else if (top != v.getTop()) {
                            v.setTranslationY(top - v.getTop());
                        } else {
                            continue;
                        }
                        v.animate().alpha(1f).translationY(0f).setDuration(140L).setInterpolator(Palette.EASE_OUT).start();
                    }
                    return true;
                }
            });
        }
    }

    /** Each group title shows how many rows it has. */
    private static int countGroups(List<Row> rows) {
        int n = 0, all = 0;
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).type == HEADER) {
                rows.get(i).side = String.valueOf(n);
                all += n;
                n = 0;
            } else if (rows.get(i).type == GALLERY) {
                n += rows.get(i).items.size();
            } else if (rows.get(i).type == CARD) {
                n += rows.get(i).marks.size();
            } else if (rows.get(i).type != SUMMARY) {
                n++;
            }
        }
        return all + n;
    }

    private static Row header(String title) {
        return new Row(HEADER, idOf("#", title), title);
    }

    private static Row header(String title, long time) {
        Row r = header(title);
        if (time > 0) {
            r.day = java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay();
        }
        return r;
    }

    /** Short address for the second line: without "www." and, in history, with the page path. */
    private static String prettyUrl(String url, String host, boolean withPath) {
        String name = host == null ? "" : host.startsWith("www.") ? host.substring(4) : host;
        if (!withPath || url == null || name.isEmpty()) {
            return name;
        }
        int at = url.indexOf(name);
        String rest = at < 0 ? "" : url.substring(at + name.length());
        int cut = rest.indexOf('?');
        if (cut >= 0) {
            rest = rest.substring(0, cut);
        }
        cut = rest.indexOf('#');
        if (cut >= 0) {
            rest = rest.substring(0, cut);
        }
        if (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        return name + rest;
    }

    private static long idOf(String kind, String value) {
        return ((long) value.hashCode() << 32) ^ (kind + value.length() + value).hashCode();
    }

    private void bookmarkRows(String q, List<Row> out) {
        Map<String, List<Store.Bookmark>> folders = new LinkedHashMap<>();
        for (Store.Bookmark b : Store.bookmarks(context)) {
            if (matches(q, b.title, b.url, b.folder)) {
                folders.computeIfAbsent(b.folder, k -> new ArrayList<>()).add(b);
            }
        }
        for (Map.Entry<String, List<Store.Bookmark>> e : folders.entrySet()) {
            // a single folder needs no title: the sky already says how many there are
            if (folders.size() > 1) {
                out.add(header(e.getKey()));
            }
            List<Store.Bookmark> marks = e.getValue();
            for (int i = 0; i < marks.size(); i += COLS) {
                Row r = new Row(CARD, idOf("bc", marks.get(i).url), "");
                r.marks = new ArrayList<>();
                r.marks.add(marks.get(i));
                for (int j = i + 1; j < Math.min(marks.size(), i + COLS); j++) {
                    r.marks.add(marks.get(j));
                }
                r.line = i / COLS;
                r.below = Math.max(0, Math.min(COLS, marks.size() - i - COLS));
                out.add(r);
            }
        }
    }

    private String when(long time) {
        return hour.format(new Date(time));
    }

    private Row stopRow(Store.HistoryEntry h) {
        Row r = new Row(STOP, idOf("h", h.url), h.title);
        r.entry = h;
        r.host = Tab.host(h.url);
        r.sub = prettyUrl(h.url, r.host, true);
        if (r.title == null || r.title.trim().isEmpty()) {
            r.title = prettyUrl(h.url, r.host, false);
        }
        r.iconKey = r.host;
        if (h.time > 0) {
            r.side = when(h.time);
        }
        return r;
    }

    private void historyRows(String q, List<Row> out) {
        if (history == null) {
            return;
        }
        Days days = new Days();
        List<Store.HistoryEntry> list = new ArrayList<>();
        for (Store.HistoryEntry h : history) {
            if (matches(q, h.title, h.url)) {
                list.add(h);
            }
        }
        String last = null;
        Row head = null;
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            Store.HistoryEntry h = list.get(i);
            String day = days.name(h.time);
            if (!day.equals(last)) {
                last = day;
                head = header(day, h.time);
                out.add(head);
                count = 0;
            }
            Row stop = stopRow(h);
            Row before = out.get(out.size() - 1);
            stop.follows = !simple && before.type == STOP && stop.host != null && stop.host.equals(before.host);
            out.add(stop);
            head.side = String.valueOf(++count);
        }
    }

    private void downloadRows(String q, List<Row> out) {
        List<Dl.Item> items = downloadItems(q);
        signature = signatureOf(items);
        Days days = new Days();
        String last = null;
        if (q.isEmpty()) {
            Dl.Wave wave = Dl.wave(context);
            if (wave.count > 1 && wave.done < wave.count) {
                out.add(new Row(SUMMARY, idOf("#", "resumo"), ""));
            }
        }
        List<Dl.Item> files = items;
        if (q.isEmpty() && true) {
            // In search the name matters, so there everything stays in rows.
            files = new ArrayList<>();
            Map<String, List<Dl.Item>> media = new LinkedHashMap<>();
            Map<String, List<Dl.Item>> others = new LinkedHashMap<>();
            for (Dl.Item it : items) {
                if (it.state != Dl.DONE) {
                    files.add(it);
                    continue;
                }
                String day = days.name(it.time);
                media.computeIfAbsent(day, k -> new ArrayList<>());
                others.computeIfAbsent(day, k -> new ArrayList<>());
                (pictured(it) ? media : others).get(day).add(it);
            }
            for (Dl.Item it : files) {
                fileRow(it, out);
            }
            for (String day : media.keySet()) {
                List<Dl.Item> all = media.get(day);
                out.add(header(day, all.isEmpty() ? others.get(day).get(0).time : all.get(0).time));
                int per = grid ? TILES : MOSAIC;
                for (int i = 0; i < all.size(); i += per) {
                    Row r = new Row(GALLERY, idOf("g" + i, day), "");
                    r.line = i / per;
                    r.items = all.subList(i, Math.min(all.size(), i + per));
                    out.add(r);
                }
                for (Dl.Item it : others.get(day)) {
                    fileRow(it, out);
                }
            }
            return;
        }
        for (Dl.Item it : files) {
            // What hasn't finished yet doesn't need a title: it already has the progress card.
            String group = it.state != Dl.DONE ? "" : days.name(it.time);
            if (!group.equals(last)) {
                last = group;
                if (!group.isEmpty()) {
                    out.add(header(group, it.time));
                }
            }
            fileRow(it, out);
        }
    }

    private static void fileRow(Dl.Item it, List<Row> out) {
        Row r = new Row(FILE, it.id, it.name);
        r.item = it;
        out.add(r);
    }

    private static boolean pictured(Dl.Item it) {
        String mime = it.mime == null ? "" : it.mime;
        return it.thumb != null || (it.uri != null && (mime.startsWith("image/") || mime.startsWith("video/")));
    }

    /** Day name, formatted only once per day. */
    private static final class Days {
        private final long today = java.time.LocalDate.now().toEpochDay();
        private final java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        private final Map<Long, String> names = new HashMap<>();
        private final SimpleDateFormat format = new SimpleDateFormat("EEEE, MMMM d", Locale.ENGLISH);

        String name(long time) {
            if (time <= 0) {
                return "Older";
            }
            long day = java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate().toEpochDay();
            return names.computeIfAbsent(day, d -> {
                if (today - d == 0 || today - d == 1) {
                    return today == d ? "Today" : "Yesterday";
                }
                return format.format(new Date(time));
            });
        }
    }

    // ---- Rows ----

    private final class RowAdapter extends BaseAdapter {
        private final Page page;

        RowAdapter(Page page) {
            this.page = page;
        }

        @Override public int getCount() { return page.rows.size(); }
        @Override public Row getItem(int position) { return page.rows.get(position); }
        @Override public long getItemId(int position) { return position < page.rows.size() ? page.rows.get(position).id : -1; }
        @Override public int getViewTypeCount() { return 7; }
        @Override public int getItemViewType(int position) { return page.rows.get(position).type; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }

        @Override
        public View getView(int position, View view, ViewGroup parent) {
            List<Row> rows = page.rows;
            Row r = rows.get(position);
            if (view == null) {
                view = r.type == HEADER ? newHeader() : r.type == SUMMARY ? newSummary() : r.type == GALLERY ? newGallery()
                        : r.type == CARD ? newCards() : r.type == STOP ? newStop() : newRow(r.type);
            } else {
                view.animate().cancel();
                if (view.getTranslationY() != 0f) {
                    view.setTranslationY(0f);
                }
                if (view.getAlpha() != 1f) {
                    view.setAlpha(1f);
                }
            }
            Holder h = (Holder) view.getTag();
            h.row = r;
            if (r.type == SUMMARY) {
                updateSummary(h);
                return view;
            }
            if (r.type == GALLERY) {
                arrange(h, r.line, r.items.size());
                for (int i = 0; i < TILES; i++) {
                    bindTile(h.tiles[i], i < r.items.size() ? r.items.get(i) : null);
                }
                return view;
            }
            if (r.type == CARD) {
                ((Constellation) view).place(r.line, r.marks.size(), r.below);
                for (int i = 0; i < COLS; i++) {
                    bindCard(h.tiles[i], i < r.marks.size() ? r.marks.get(i) : null);
                }
                return view;
            }
            if (r.type == STOP) {
                bindStop(h, r);
                return view;
            }
            if (r.title == null ? h.titleText != null : !r.title.equals(h.titleText)) {
                h.titleText = r.title;
                h.title.setText(r.title);
            }
            if (r.type == HEADER) {
                h.moon.setVisibility(r.day == Long.MIN_VALUE ? View.GONE : View.VISIBLE);
                if (r.day != Long.MIN_VALUE) {
                    h.moon.set(r.day);
                }
                if (r.side != null ? !r.side.equals(h.sideText) : h.sideText != null) {
                    h.sideText = r.side;
                    h.side.setText(r.side);
                }
                int topPad = dp(position == 0 ? 8 : 22);
                if (h.headerTop != topPad) {
                    h.headerTop = topPad;
                    view.setPadding(dp(22), topPad, dp(22), dp(10));
                }
                return view;
            }
            // Each group forms a card: only the first and last rows have rounded corners.
            float top = position == 0 || rows.get(position - 1).type == HEADER ? dp(16) : dp(4);
            float bottom = position == rows.size() - 1 || rows.get(position + 1).type == HEADER ? dp(16) : dp(4);
            if (h.lastTop != top || h.lastBottom != bottom) {
                h.lastTop = top;
                h.lastBottom = bottom;
                float[] corners = {top, top, top, top, bottom, bottom, bottom, bottom};
                h.card.setCornerRadii(corners);
                h.touch.setCornerRadii(corners);
            }
            if (r.type == SITE) {
                bindSite(h, r);
            } else {
                bindFile(h, r.item);
            }
            return view;
        }
    }

    private View newHeader() {
        LinearLayout box = new LinearLayout(context);
        box.setGravity(Gravity.CENTER_VERTICAL);
        Holder h = new Holder();
        h.moon = new DayMoon(context);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(dp(30), dp(30));
        ml.rightMargin = dp(12);
        box.addView(h.moon, ml);
        h.title = text("", 22, Palette.text, false);
        h.title.setTypeface(Ui.serif());
        box.addView(h.title);
        box.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        h.side = text("", 13, Palette.alpha(Palette.text, 0x66), false);
        h.side.setFontFeatureSettings("tnum");
        h.side.setGravity(Gravity.CENTER);
        box.addView(h.side);
        box.setTag(h);
        return box;
    }

    /** Favorites: three planets per line of the constellation, with the name under each; holding removes it (with undo). */
    private View newCards() {
        Holder h = new Holder();
        Constellation row = new Constellation(context);
        h.tiles = new Holder[COLS];
        for (int i = 0; i < COLS; i++) {
            Holder t = new Holder();
            h.tiles[i] = t;
            LinearLayout cell = new LinearLayout(context);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(4), 0, dp(4), 0);
            t.planet = new Planet(context, 31);
            cell.addView(t.planet, new LinearLayout.LayoutParams(dp(92), dp(Constellation.CENTER * 2)));

            t.title = text("", 14, Palette.text, false);
            t.title.setSingleLine(true);
            t.title.setGravity(Gravity.CENTER);
            t.title.setEllipsize(TextUtils.TruncateAt.END);
            // the glow is part of the planet's view: the name comes up close to it
            t.title.setPadding(0, 0, 0, dp(4));
            t.title.setTranslationY(-dp(6));
            cell.addView(t.title, wide());
            t.sub = text("", 10, Palette.alpha(Palette.dim, 0xC4), false);
            t.sub.setVisibility(View.GONE);
            cell.addView(t.sub, wide());

            cell.setOnClickListener(v -> {
                if (t.mark != null) {
                    if (renaming) {
                        renameBookmark(t.mark);
                    } else {
                        dialog.dismiss();
                        actions.openUrl(t.mark.url);
                    }
                }
            });
            cell.setOnLongClickListener(v -> {
                if (t.mark == null) {
                    return false;
                }
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                removeBookmark(t.mark);
                return true;
            });
            Palette.springy(cell);
            t.card0 = cell;
            row.addView(cell);
            if (Motion.moving() && SystemClock.uptimeMillis() - opened < 900L) {
                // on opening, one after the other
                cell.setAlpha(0f);
                cell.setScaleX(0.4f);
                cell.setScaleY(0.4f);
                cell.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(60L + arriving++ * 45L).setDuration(380L)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).withEndAction(() -> cell.animate().setStartDelay(0L)).start();
            }
        }
        row.setTag(h);
        return row;
    }

    private void bindCard(Holder t, Store.Bookmark b) {
        // The empty slot stays reserved, so the left card doesn't stretch.
        t.card0.setVisibility(b == null ? View.INVISIBLE : View.VISIBLE);
        if (b == null) {
            t.mark = null;
            t.imageKey = null;
            return;
        }
        // Same bookmark (and title/url) as the last bind on this holder: host/address/name/tint are pure
        // functions of those, so reuse them instead of Tab.host (twice: here + bookmarkIconKey) per scroll rebind.
        boolean same = b == t.mark && b.url == t.cardUrl && b.title == t.cardTitle;
        String host, name, address;
        if (same) {
            host = t.cardHost;
            address = t.subText;
            name = t.cardBlank ? address : b.title;
        } else {
            host = Tab.host(b.url);
            address = prettyUrl(b.url, host, false);
            t.cardBlank = b.title == null || b.title.trim().isEmpty();
            name = t.cardBlank ? address : b.title;
            t.cardUrl = b.url;
            t.cardTitle = b.title;
            t.cardHost = host;
            t.cardGlyph = null;
        }
        t.mark = b;
        String title;
        if (!renaming) {
            title = name;
        } else {
            if (t.cardGlyph == null) {
                t.cardGlyph = "✎ " + name;
            }
            title = t.cardGlyph;
        }
        if (!title.equals(t.titleText)) {
            t.titleText = title;
            t.title.setText(title);
        }
        if (!address.equals(t.subText)) {
            t.subText = address;
            t.sub.setText(address);
        }
        // bookmarkIconKey(b) is Tab.host(b.url): exactly the host above.
        applyIcon(t, host, name, host);
    }

    /** History: the time, the site on the line of the day and the page. */
    private View newStop() {
        Holder h = new Holder();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(22), 0, dp(12), 0);
        // the line goes from row to row, behind the icons
        android.graphics.drawable.LayerDrawable line = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{new ColorDrawable(Palette.alpha(Palette.accent, 0x50))});
        line.setLayerWidth(0, Math.max(1, dp(1)));
        line.setLayerGravity(0, Gravity.START | Gravity.FILL_VERTICAL);
        line.setLayerInsetStart(0, dp(22 + 44 + 26));
        row.setBackground(line);
        row.setForeground(new RippleDrawable(ColorStateList.valueOf(Palette.alpha(Palette.text, 0x14)), null, new ColorDrawable(0xFFFFFFFF)));

        h.side = text("", 13, Palette.dim, false);
        h.side.setFontFeatureSettings("tnum");
        row.addView(h.side, new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));

        // the planet the first time; the next pages of the same site are only a dot on the line
        FrameLayout stop = new FrameLayout(context);
        h.planet = new Planet(context, 18);
        stop.addView(h.planet, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
        h.dot = new View(context);
        h.dot.setBackground(Palette.roundRect(Palette.accent, 0, 0, dp(4)));
        stop.addView(h.dot, new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.CENTER));
        row.addView(stop, new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        h.title = text("", 15, Palette.text, false);
        h.title.setSingleLine(true);
        h.title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(h.title, wide());
        h.sub = text("", 12, Palette.dim, false);
        h.sub.setSingleLine(true);
        h.sub.setEllipsize(TextUtils.TruncateAt.END);
        h.sub.setPadding(0, dp(1), 0, 0);
        texts.addView(h.sub, wide());
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMargins(dp(10), 0, dp(6), 0);
        row.addView(texts, tp);

        h.trailing = new BrowserIcon(context, BrowserIcon.CLOSE, Palette.alpha(Palette.dim, 0x90));
        h.trailing.setThin();
        h.trailing.setContentDescription("Remove from history");
        Palette.springy(h.trailing);
        row.addView(h.trailing, new LinearLayout.LayoutParams(dp(28), dp(28)));

        h.trailing.setOnClickListener(v -> onTrailing(h.row));
        row.setOnClickListener(v -> onTap(h.row));
        row.setOnLongClickListener(v -> {
            historyMenu(h.row);
            return true;
        });
        row.setTag(h);
        return row;
    }

    /** Holding a visit: opens it in a new background tab and leaves history on screen. */
    private void historyMenu(Row r) {
        if (r == null || r.entry == null) {
            return;
        }
        actions.openUrlInBackground(r.entry.url);
        android.widget.Toast.makeText(context, "Opened in a new tab", android.widget.Toast.LENGTH_SHORT).show();
    }

    private void bindStop(Holder h, Row r) {
        String title = r.title == null ? "" : r.title;
        if (!title.equals(h.titleText)) {
            h.titleText = title;
            h.title.setText(title);
        }
        String sub = r.sub == null ? "" : r.sub;
        if (!sub.equals(h.subText)) {
            h.subText = sub;
            h.sub.setText(sub);
        }
        if (r.side == null && r.entry != null && r.entry.time > 0) {
            r.side = when(r.entry.time);
        }
        String side = r.side == null ? "" : r.side;
        if (!side.equals(h.sideText)) {
            h.sideText = side;
            h.side.setText(side);
        }
        h.planet.flat(simple);
        h.planet.setVisibility(r.follows ? View.GONE : View.VISIBLE);
        h.dot.setVisibility(r.follows ? View.VISIBLE : View.GONE);
        h.sub.setVisibility(r.follows ? View.GONE : View.VISIBLE);
        h.title.setTextColor(r.follows ? Palette.alpha(Palette.text, 0xC8) : Palette.text);
        int tall = dp(r.follows ? 42 : 64);
        View row = (View) h.side.getParent();
        if (row.getMinimumHeight() != tall) {
            row.setMinimumHeight(tall);
        }
        applyIcon(h, r.iconKey, Tab.noWww(r.host), r.host);
    }

    private View newGallery() {
        Holder h = new Holder();
        FrameLayout row = new FrameLayout(context);
        row.setPadding(dp(18), dp(3), dp(18), dp(3));
        h.tiles = new Holder[TILES];
        for (int i = 0; i < TILES; i++) {
            Holder t = new Holder();
            h.tiles[i] = t;
            FrameLayout tile = new FrameLayout(context);
            tile.setBackground(Palette.roundRect(Palette.alpha(Palette.accent, 0x1F), 0, 0, dp(18)));
            tile.setClipToOutline(true);
            t.symbol = new BrowserIcon(context, BrowserIcon.IMAGES, Palette.alpha(Palette.accent, 0x99));
            t.symbol.setThin();
            tile.addView(t.symbol, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
            t.image = new ImageView(context);
            t.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            tile.addView(t.image, fill());
            t.trailing = new BrowserIcon(context, BrowserIcon.PLAY, 0xFFFFFFFF);
            t.trailing.setBackground(Palette.roundRect(0x99000000, 0, 0, dp(14)));
            FrameLayout.LayoutParams playLp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.END);
            playLp.setMargins(0, 0, dp(6), dp(6));
            tile.addView(t.trailing, playLp);
            tile.setOnClickListener(v -> Dl.open(context, t.item));
            tile.setOnLongClickListener(v -> {
                mark(v);
                downloadMenu(t.item);
                return true;
            });
            Palette.springy(tile);
            tile.setTag(t);
            row.addView(tile, new FrameLayout.LayoutParams(0, 0));
        }
        row.setTag(h);
        return row;
    }

    /** The small grid is four equal squares per line. The mosaic: a big one with two beside it, three tall ones, a big one on the other side, and again. Leftovers fill the width. */
    private void arrange(Holder h, int line, int count) {
        int kind = grid ? 100 : count * 10 + (count < MOSAIC ? 0 : line % 4 == 3 ? 1 : line % 4);
        if (h.mosaic == kind) {
            return;
        }
        h.mosaic = kind;
        int gap = dp(6);
        // The sheet has a margin of 10 on each side, and the list another 18.
        int all = context.getResources().getDisplayMetrics().widthPixels - dp(56);
        int small = (all - gap * 2) / 3, big = small * 2 + gap;
        // left, top, width and height of each one
        int[][] at;
        if (grid) {
            int side = (all - gap * (TILES - 1)) / TILES;
            at = new int[TILES][];
            for (int i = 0; i < TILES; i++) {
                at[i] = new int[]{(side + gap) * i, 0, side, side};
            }
        } else if (count == 1) {
            at = new int[][]{{0, 0, all, all * 3 / 5}};
        } else if (count == 2) {
            int half = (all - gap) / 2;
            at = new int[][]{{0, 0, half, half}, {half + gap, 0, half, half}};
        } else if (kind % 10 == 1) {
            int tall = small * 13 / 10;
            at = new int[][]{{0, 0, small, tall}, {small + gap, 0, small, tall}, {(small + gap) * 2, 0, small, tall}};
        } else {
            int bigX = kind % 10 == 0 ? 0 : small + gap, smallX = kind % 10 == 0 ? big + gap : 0;
            at = new int[][]{{bigX, 0, big, big}, {smallX, 0, small, small}, {smallX, small + gap, small, small}};
        }
        for (int i = 0; i < TILES; i++) {
            FrameLayout.LayoutParams lp = i < at.length ? new FrameLayout.LayoutParams(at[i][2], at[i][3]) : new FrameLayout.LayoutParams(0, 0);
            if (i < at.length) {
                lp.leftMargin = at[i][0];
                lp.topMargin = at[i][1];
            }
            ((View) h.tiles[i].image.getParent()).setLayoutParams(lp);
        }
    }

    private void bindTile(Holder t, Dl.Item it) {
        View tile = (View) t.image.getParent();
        tile.setVisibility(it == null ? View.INVISIBLE : View.VISIBLE);
        t.item = it;
        if (it == null) {
            t.galItem = null;
            t.imageKey = null;
            return;
        }
        // The video test (name.toLowerCase + 8 endsWith) is a pure function of (item, name, mime):
        // redoing it on every scroll rebind of the same tile was pure waste.
        if (it == t.galItem && it.name == t.galName && it.mime == t.galMime) {
            showPicture(t, it);
            return;
        }
        t.galItem = it;
        t.galName = it.name;
        t.galMime = it.mime;
        String mime = it.mime == null ? "" : it.mime;
        String low = it.name == null ? "" : it.name.toLowerCase(Locale.ROOT);
        boolean video = mime.startsWith("video/") || low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm")
                || low.endsWith(".mov") || low.endsWith(".avi") || low.endsWith(".m4v") || low.endsWith(".3gp");
        t.trailing.setVisibility(video ? View.VISIBLE : View.GONE);
        t.symbol.setKind(video ? BrowserIcon.FILM : BrowserIcon.IMAGES);
        tile.setContentDescription(it.name);
        showPicture(t, it);
    }

    private View newSummary() {
        Holder h = new Holder();
        FrameLayout outer = new FrameLayout(context);
        outer.setPadding(dp(18), dp(6), dp(18), dp(8));
        FrameLayout card = new FrameLayout(context);
        card.setBackground(Palette.roundRect(MoonSky.ground(), 0, 0, dp(28)));
        card.setClipToOutline(true);
        // In the background, blurred, the image that's arriving right now.
        h.image = new ImageView(context);
        h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            h.image.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(dp(12), dp(12), android.graphics.Shader.TileMode.CLAMP));
        }
        card.addView(h.image, fill());
        View veil = new View(context);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                Palette.alpha(blend(MoonSky.ground(), Palette.accent, 0.30f), 0xD9), Palette.alpha(blend(MoonSky.ground(), Palette.glow, 0.30f), 0xA6)});
        shade.setCornerRadius(dp(28));
        veil.setBackground(shade);
        card.addView(veil, fill());
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(18), 0);
        card.addView(row, fill());
        outer.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));

        h.ring = new DownloadRing(context);
        h.ring.setStroke(dp(5));
        h.side = text("", 15, Palette.text, true);
        h.side.setGravity(Gravity.CENTER);
        h.side.setFontFeatureSettings("tnum");
        h.ring.addView(h.side, fill());
        row.addView(h.ring, new LinearLayout.LayoutParams(dp(66), dp(66)));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        h.title = text("", 30, Palette.text, false);
        h.title.setTypeface(Ui.serif());
        h.title.setSingleLine(true);
        h.title.setFontFeatureSettings("tnum");
        texts.addView(h.title, wide());
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        h.marks = new BrowserIcon[3];
        h.facts = new TextView[3];
        for (int i = 0; i < 3; i++) {
            h.marks[i] = new BrowserIcon(context, BrowserIcon.ARROW_DOWN, Palette.dim);
            line.addView(h.marks[i], new LinearLayout.LayoutParams(dp(18), dp(18)));
            h.facts[i] = text("", 13, Palette.dim, false);
            h.facts[i].setSingleLine(true);
            h.facts[i].setFontFeatureSettings("tnum");
            h.facts[i].setPadding(dp(3), 0, dp(12), 0);
            line.addView(h.facts[i]);
        }
        LinearLayout.LayoutParams lineLp = wide();
        lineLp.topMargin = dp(3);
        texts.addView(line, lineLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(14), 0, dp(8), 0);
        row.addView(texts, lp);

        h.insist = new BrowserIcon(context, BrowserIcon.ROTATE, Palette.text);
        Palette.springy(h.insist);
        h.insist.setOnClickListener(v -> {
            Dl.insistAll(context, !Dl.insisting(context));
            updateSummary(h);
        });
        LinearLayout.LayoutParams insistLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        insistLp.rightMargin = dp(6);
        row.addView(h.insist, insistLp);
        h.trailing = new BrowserIcon(context, BrowserIcon.PAUSE, Palette.text);
        GradientDrawable orb = Palette.roundRect(Palette.accent, 0, 0, dp(23));
        h.trailing.setColor(Palette.contrastingText(Palette.accent));
        h.trailing.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), orb, null));
        Palette.springy(h.trailing);
        h.trailing.setOnClickListener(v -> {
            if (Dl.wave(context).active > 0) {
                Dl.pauseAll(context);
            } else {
                Dl.resumeAll(context);
            }
        });
        row.addView(h.trailing, new LinearLayout.LayoutParams(dp(46), dp(46)));
        outer.setTag(h);
        return outer;
    }

    private void updateSummary(Holder h) {
        Dl.Wave w = Dl.wave(context);
        boolean going = w.active > 0;
        if (h.summary == null) {
            h.summary = new android.text.SpannableStringBuilder();
        }
        if (h.summaryDone != w.done || h.summaryCount != w.count) {
            h.summaryDone = w.done;
            h.summaryCount = w.count;
            String done = grouped(w.done);
            android.text.SpannableStringBuilder count = h.summary;
            count.clear();
            count.append(done);
            int start = count.length();
            count.append(" / ").append(grouped(w.count));
            count.setSpan(summaryScale, start, count.length(), 0);
            count.setSpan(summaryColor, start, count.length(), 0);
            h.title.setText(count);
        }
        showBackdrop(h, w.now);
        boolean paused = !going && w.done + w.failed < w.count;
        fact(h, 0, paused ? BrowserIcon.PAUSE : BrowserIcon.ARROW_DOWN, paused ? "" : !going ? null : w.speed > 0 ? DownloadText.bytes(w.speed) + "/s" : "⋯", Palette.alpha(Palette.text, 0xCC));
        fact(h, 1, BrowserIcon.HISTORY, going && w.speed > 0 && w.left >= 0 ? DownloadText.shortTime(w.left) : null, Palette.alpha(Palette.text, 0xCC));
        fact(h, 2, BrowserIcon.CLOSE, w.failed > 0 ? String.valueOf(w.failed) : null, BrowserSheets.DANGER);
        String pct = (int) (w.part * 100) + "%";
        if (!pct.equals(h.sideText)) {
            h.sideText = pct;
            h.side.setText(pct);
        }
        h.ring.set(w.part, going ? Palette.accent : w.failed > 0 ? BrowserSheets.DANGER : Palette.dim);
        // With nothing moving: only failures ask to retry; paused ones, to resume.
        boolean retry = !going && w.done + w.failed == w.count;
        h.trailing.setKind(going ? BrowserIcon.PAUSE : retry ? BrowserIcon.RELOAD : BrowserIcon.PLAY);
        h.trailing.setContentDescription(going ? "Pause everything" : retry ? "Retry the ones that failed" : "Resume everything");
        boolean insisting = Dl.insisting(context);
        h.insist.setVisibility(insisting || w.failed > 0 ? View.VISIBLE : View.GONE);
        int look = insisting ? 20 : -20;
        if (h.insistLook != look) {
            h.insistLook = look;
            paintInsist(h.insist, insisting, 20);
        }
    }

    private void fact(Holder h, int at, int icon, String value, int color) {
        boolean on = value != null;
        h.marks[at].setVisibility(on ? View.VISIBLE : View.GONE);
        h.facts[at].setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            h.marks[at].setKind(icon);
            h.marks[at].setColor(color);
            if (!value.equals(h.factText[at])) {
                h.factText[at] = value;
                h.facts[at].setText(value);
            }
            if (!h.factColorSet[at] || h.factColor[at] != color) {
                h.factColorSet[at] = true;
                h.factColor[at] = color;
                h.facts[at].setTextColor(color);
            }
        }
    }

    private View newRow(int type) {
        Holder h = new Holder();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(type == FILE ? 70 : 56));
        h.card = type == FILE ? Palette.roundRect(Palette.alpha(Palette.text, 0x0C), 0, 0, 0)
                : Palette.roundRect(Palette.alpha(Palette.text, 0x14), Palette.alpha(Palette.text, 0x12), dp(1), 0);
        h.touch = Palette.roundRect(0xFFFFFFFF, 0, 0, 0);
        int gap = type == FILE ? dp(3) : dp(1);
        android.graphics.drawable.Drawable card = h.card;
        if (type == FILE) {
            h.fill = new DownloadFill();
            // Each file is its own card, which fills as it downloads.
            float side = dp(18);
            h.fill.setCorners(new float[]{side, side, side, side, side, side, side, side});
            card = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{h.card, h.fill});
        }
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(Palette.alpha(Palette.text, 0x14)),
                new InsetDrawable(card, dp(12), gap, dp(12), gap), new InsetDrawable(h.touch, dp(12), gap, dp(12), gap)));
        // After the background, which brings its own inset.
        row.setPadding(dp(20), dp(6), dp(16), dp(6));

        FrameLayout tile = new FrameLayout(context);
        h.tile = Palette.roundRect(0, 0, 0, dp(type == FILE ? 14 : 11));
        tile.setBackground(h.tile);
        h.letter = text("", 13, Palette.dim, true);
        h.letter.setGravity(Gravity.CENTER);
        tile.addView(h.letter, fill());
        h.symbol = new BrowserIcon(context, BrowserIcon.FILE, Palette.accent);
        h.symbol.setThin();
        tile.addView(h.symbol, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        h.symbol.setVisibility(View.GONE);
        h.image = new ImageView(context);
        if (type == FILE) {
            tile.setClipToOutline(true);
            h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            tile.addView(h.image, fill());
        } else {
            tile.addView(h.image, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        }
        int side = dp(type == FILE ? 52 : 36);
        row.addView(tile, new LinearLayout.LayoutParams(side, side));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        h.title = text("", 15, Palette.text, false);
        h.title.setSingleLine(true);
        h.title.setEllipsize(type == FILE ? TextUtils.TruncateAt.MIDDLE : TextUtils.TruncateAt.END);
        texts.addView(h.title, wide());
        h.sub = text("", 12, Palette.dim, false);
        h.sub.setSingleLine(true);
        h.sub.setEllipsize(TextUtils.TruncateAt.END);
        // Equal-width digits: progress changes without the text shaking.
        h.sub.setFontFeatureSettings("tnum");
        h.sub.setPadding(0, dp(1), 0, 0);
        texts.addView(h.sub, wide());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(11), 0, dp(4), 0);
        row.addView(texts, lp);

        h.side = text("", 12, Palette.dim, false);
        h.side.setFontFeatureSettings("tnum");
        row.addView(h.side);
        if (type == FILE) {
            h.insist = new BrowserIcon(context, BrowserIcon.ROTATE, Palette.dim);
            Palette.springy(h.insist);
            h.insist.setVisibility(View.GONE);
            h.insist.setOnClickListener(v -> {
                Dl.Item it = h.row.item;
                if (it != null) {
                    Dl.insist(context, it, !it.insist);
                    updateFile(h, it);
                }
            });
            row.addView(h.insist, new LinearLayout.LayoutParams(dp(38), dp(38)));
        }
        h.trailing = new BrowserIcon(context, BrowserIcon.CLOSE, Palette.dim);
        h.trailing.setThin();
        Palette.springy(h.trailing);
        int touch = dp(type == FILE ? 38 : 32);
        row.addView(h.trailing, new LinearLayout.LayoutParams(touch, touch));

        h.trailing.setOnClickListener(v -> {
            mark(v);
            onTrailing(h.row);
        });
        row.setOnClickListener(v -> onTap(h.row));
        row.setOnLongClickListener(v -> {
            if (type == FILE) {
                mark(v);
                downloadMenu(h.row.item);
            } else {
                siteMenu(h.row.bookmark != null ? h.row.bookmark.url : h.row.entry != null ? h.row.entry.url : null);
            }
            return true;
        });
        row.setTag(h);
        return row;
    }

    private void onTap(Row r) {
        if (r.type == SITE || r.type == STOP) {
            dialog.dismiss();
            actions.openUrl(r.bookmark != null ? r.bookmark.url : r.entry.url);
        } else if (r.item.state == Dl.DONE) {
            Dl.open(context, r.item);
        } else {
            downloadMenu(r.item);
        }
    }

    private void onTrailing(Row r) {
        if (r.bookmark != null) {
            removeBookmark(r.bookmark);
        } else if (r.entry != null) {
            removeHistory(r.entry);
        } else if (r.item.state == Dl.DONE) {
            downloadMenu(r.item);
        } else if (r.item.active()) {
            Dl.pause(context, r.item);
        } else {
            Dl.resume(context, r.item);
        }
    }

    private void bindSite(Holder h, Row r) {
        if (!r.sub.equals(h.subText)) {
            h.subText = r.sub;
            h.sub.setText(r.sub);
        }
        boolean timed = r.entry != null && r.entry.time > 0;
        h.side.setVisibility(timed ? View.VISIBLE : View.GONE);
        if (timed) {
            if (r.side == null) {
                r.side = hour.format(new Date(r.entry.time));
            }
            if (!r.side.equals(h.sideText)) {
                h.sideText = r.side;
                h.side.setText(r.side);
            }
        }
        h.trailing.setColor(Palette.alpha(Palette.dim, 0x5E));
        h.trailing.setContentDescription(r.bookmark != null ? "Remove from favorites" : "Remove from history");

        applyIcon(h, r.iconKey, r.bookmark != null ? r.title : r.host, r.host);
    }

    /** Letter tile text/size only rewritten when they actually change (scroll rebinds). */
    private void letter(Holder h, String text, int size) {
        if (h.planet != null) {
            h.letterText = text;
            return;
        }
        if (h.letterSize != size) {
            h.letterSize = size;
            h.letter.setTextSize(size);
        }
        if (text == null ? h.letterText != null : !text.equals(h.letterText)) {
            h.letterText = text;
            h.letter.setText(text);
        }
    }

    private void letterColor(Holder h, int color) {
        if (!h.letterColorSet || h.letterColor != color) {
            h.letterColorSet = true;
            h.letterColor = color;
            h.letter.setTextColor(color);
        }
    }

    /** Stored favicon, or the site's initial in its color while it hasn't arrived. */
    private void applyIcon(Holder h, String key, String name, String host) {
        String first;
        if (name == h.letterSource) {
            first = h.letterInitial;
        } else {
            first = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
            h.letterSource = name;
            h.letterInitial = first;
        }
        letter(h, first, 13);
        h.imageKey = key;
        Bitmap icon = Favicons.peek(key);
        showSiteIcon(h, icon, host);
        if (icon == null && key != null && !missing.contains(key) && !key.equals(h.loadingIconKey)) {
            h.loadingIconKey = key;
            String want = key;
            Context app = context.getApplicationContext();
            IMAGES.execute(() -> {
                // The row already scrolled out and was recycled.
                if (closed || !want.equals(h.imageKey)) {
                    return;
                }
                Bitmap b = Favicons.load(app, want);
                if (b == null) {
                    missing.add(want);
                    if (h.mark != null && want.equals(host)) {
                        Favicons.ensure(app, want, () -> MAIN.post(() -> {
                            Bitmap got = Favicons.peek(want);
                            if (!closed && got != null && want.equals(h.imageKey)) {
                                if (want.equals(h.loadingIconKey)) {
                                    h.loadingIconKey = null;
                                }
                                showSiteIcon(h, got, host);
                                fadeIn(h.planet);
                            }
                        }));
                    }
                    return;
                }
                MAIN.post(() -> {
                    if (want.equals(h.loadingIconKey)) {
                        h.loadingIconKey = null;
                    }
                    if (want.equals(h.imageKey)) {
                        showSiteIcon(h, b, host);
                        fadeIn(h.planet != null ? h.planet : h.image);
                    }
                });
            });
        }
    }

    private void showSiteIcon(Holder h, Bitmap icon, String host) {
        if (icon == h.shownIcon && host != null && host.equals(h.shownHost)) {
            return;
        }
        h.shownIcon = icon;
        h.shownHost = host;
        if (h.planet != null) {
            h.planet.set(icon, h.letterText == null ? "" : h.letterText, Palette.tileColor(host));
            return;
        }
        h.image.animate().cancel();
        h.image.setAlpha(1f);
        h.image.setImageBitmap(icon);
        h.letter.setVisibility(icon == null ? View.VISIBLE : View.INVISIBLE);
        // Without an icon, each site gets a color of its own.
        int tint = Palette.tileColor(host);
        h.letter.setTextColor(tint);
        h.tile.setColor(blend(MoonSky.ground(), tint, icon == null ? 0.24f : 0.1f));
    }

    private void bindFile(Holder h, Dl.Item it) {
        // Trailing icon, symbol and extension letter are pure functions of (item, name, mime, state):
        // a scroll rebind of the same row used to redo the substring/toUpperCase and kind/color sets.
        boolean same = h.fileSet && it == h.fileItem && it.name == h.fileName && it.mime == h.fileMime && it.state == h.fileState;
        if (!same) {
            h.fileSet = true;
            h.fileItem = it;
            h.fileName = it.name;
            h.fileMime = it.mime;
            h.fileState = it.state;
            boolean done = it.state == Dl.DONE;
            boolean failed = it.state == Dl.FAILED;
            if (done) {
                h.trailing.setKind(BrowserIcon.MENU);
                h.trailing.setColor(Palette.alpha(Palette.dim, 0x99));
                h.trailing.setContentDescription("Options");
            } else {
                h.trailing.setKind(it.active() ? BrowserIcon.PAUSE : failed ? BrowserIcon.RELOAD : BrowserIcon.PLAY);
                h.trailing.setColor(failed ? BrowserSheets.DANGER : Palette.alpha(Palette.text, it.active() ? 0x80 : 0xE6));
                h.trailing.setContentDescription(it.active() ? "Pause" : failed ? "Try again" : "Resume");
            }
            String mime = it.mime == null ? "" : it.mime;
            int dot = it.name.lastIndexOf('.');
            String ext = dot < 0 || it.name.length() - dot > 6 ? "?" : it.name.substring(dot + 1).toUpperCase(Locale.ROOT);
            int symbol = mime.startsWith("video/") ? BrowserIcon.FILM : mime.startsWith("image/") ? BrowserIcon.IMAGES
                    : mime.startsWith("audio/") ? BrowserIcon.VOLUME : "?".equals(ext) ? BrowserIcon.FILE : -1;
            h.tile.setColor(Palette.alpha(Palette.accent, 0x24));
            h.symbol.setVisibility(symbol >= 0 ? View.VISIBLE : View.GONE);
            if (symbol >= 0) {
                h.symbol.setKind(symbol);
            }
            h.letter.setVisibility(symbol >= 0 ? View.GONE : View.VISIBLE);
            letterColor(h, Palette.accent);
            letter(h, ext, ext.length() > 3 ? 9 : 11);
        }
        updateFile(h, it);
        showPicture(h, it);
    }

    static Bitmap cachedThumb(String key) {
        return THUMB_CACHE.get(key);
    }

    /** Small copy: memory counts thumbnails, not bytes. */
    static void keepThumb(String key, Bitmap b, int size) {
        float scale = size / (float) Math.min(b.getWidth(), b.getHeight());
        THUMB_CACHE.put(key, scale >= 1f ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * scale)), Math.max(1, Math.round(b.getHeight() * scale)), true));
    }

    /** The page's thumbnail, from memory or from the site, or null if it didn't come. May use the network: call off the UI thread. */
    static Bitmap thumbOf(Dl.Item it, int size) {
        Bitmap b = THUMB_CACHE.get(it.thumb);
        if (b != null) {
            return b;
        }
        try {
            byte[] data = Dl.fetchThumb(it);
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            o.inSampleSize = 1;
            while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= size) {
                o.inSampleSize *= 2;
            }
            o.inJustDecodeBounds = false;
            b = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (java.io.IOException | RuntimeException ignored) {
        }
        if (b != null) {
            THUMB_CACHE.put(it.thumb, b);
        }
        return b;
    }

    /** Fetches the thumbnail the page already showed: works even with the file still in the queue. */
    private void loadThumb(Dl.Item it, String key, java.util.function.BooleanSupplier wanted, java.util.function.Consumer<Bitmap> ready) {
        int size = thumbPx;
        THUMBS.execute(() -> {
            if (closed || !wanted.getAsBoolean()) {
                return;
            }
            Bitmap b = thumbOf(it, size);
            if (b == null) {
                missing.add(key);
                return;
            }
            Bitmap done = b;
            MAIN.post(() -> {
                if (wanted.getAsBoolean()) {
                    ready.accept(done);
                }
            });
        });
    }

    /** Page thumbnail or, without it, the finished file's own; the rest keep the symbol. */
    private void showPicture(Holder h, Dl.Item it) {
        String mime = it.mime == null ? "" : it.mime;
        boolean stored = it.state == Dl.DONE && it.uri != null && (mime.startsWith("video/") || mime.startsWith("image/"));
        // The page's may have disappeared from the site: then the file's is worth it.
        String key = it.thumb != null && !(stored && missing.contains(it.thumb)) ? it.thumb : stored ? it.uri : null;
        Bitmap cached = key == null ? null : THUMB_CACHE.get(key);
        String previousKey = h.imageKey;
        h.imageKey = key;
        if (previousKey == null ? key != null : !previousKey.equals(key)) {
            // Different row: any request still in flight belongs to the previous one.
            h.loadingPicKey = null;
        }
        boolean same = cached != null && cached == h.shownPic && key != null && key.equals(h.shownPicKey);
        if (!same) {
            h.shownPic = cached;
            h.shownPicKey = key;
            h.image.animate().cancel();
            h.image.setAlpha(1f);
            h.image.setImageBitmap(cached);
        } else if (h.image.getAlpha() != 1f) {
            h.image.animate().cancel();
            h.image.setAlpha(1f);
        }
        if (key == null || cached != null || missing.contains(key) || key.equals(h.loadingPicKey)) {
            return;
        }
        h.loadingPicKey = key;
        if (key.equals(it.thumb)) {
            loadThumb(it, key, () -> key.equals(h.imageKey), b -> {
                if (key.equals(h.loadingPicKey)) {
                    h.loadingPicKey = null;
                }
                h.shownPic = b;
                h.shownPicKey = key;
                h.image.setImageBitmap(b);
                fadeIn(h.image);
            });
            return;
        }
        android.content.ContentResolver resolver = context.getApplicationContext().getContentResolver();
        Size size = pictureSize;
        IMAGES.execute(() -> {
            if (closed || !key.equals(h.imageKey)) {
                return;
            }
            try {
                Bitmap b = resolver.loadThumbnail(Uri.parse(key), size, null);
                THUMB_CACHE.put(key, b);
                MAIN.post(() -> {
                    if (key.equals(h.loadingPicKey)) {
                        h.loadingPicKey = null;
                    }
                    if (key.equals(h.imageKey)) {
                        h.shownPic = b;
                        h.shownPicKey = key;
                        h.image.setImageBitmap(b);
                        fadeIn(h.image);
                    }
                });
            } catch (java.io.IOException | RuntimeException e) {
                missing.add(key);
            }
        });
    }

    /** Swaps the progress background image gradually, not on every file that passes. */
    private void showBackdrop(Holder h, Dl.Item now) {
        long time = SystemClock.uptimeMillis();
        if (now == null || now.thumb == null || now.thumb.equals(h.imageKey) || missing.contains(now.thumb) || time - backdropTime < 3000L) {
            return;
        }
        backdropTime = time;
        String key = now.thumb;
        h.imageKey = key;
        loadThumb(now, key, () -> key.equals(h.imageKey), b -> {
            android.graphics.drawable.Drawable before = h.image.getDrawable();
            if (before instanceof android.graphics.drawable.TransitionDrawable) {
                before = ((android.graphics.drawable.TransitionDrawable) before).getDrawable(1);
            }
            android.graphics.drawable.TransitionDrawable fade = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{
                    before == null ? new ColorDrawable(0) : before, new android.graphics.drawable.BitmapDrawable(context.getResources(), b)});
            h.image.setImageDrawable(fade);
            h.shownPic = null;
            h.shownPicKey = key;
            fade.startTransition(700);
        });
    }

    private static void paintInsist(BrowserIcon icon, boolean on, int radius) {
        float d = icon.getResources().getDisplayMetrics().density;
        icon.setColor(on ? Palette.contrastingText(Palette.accent) : Palette.alpha(Palette.text, 0xCC));
        icon.setBackground(Palette.ripple(Palette.roundRect(on ? Palette.accent : Palette.alpha(Palette.text, 0x1A), 0, 0, Math.round(radius * d)), Palette.alpha(Palette.text, 0x33)));
        icon.setContentDescription(on ? "Stop trying" : "Try until it downloads");
    }

    private static void updateFile(Holder h, Dl.Item it) {
        // Every output below is a pure function of these inputs (statusOf/pair/bytes included):
        // a scroll rebind with nothing moved rebuilt the same strings just to discard them by equality.
        if (h.updSet && h.updId == it.id && h.updState == it.state && h.updGot == it.got && h.updTotal == it.total
                && h.updSpeed == it.speed && h.updInsist == it.insist && it.error == h.updError && it.url == h.updUrl) {
            return;
        }
        h.updSet = true;
        h.updId = it.id;
        h.updState = it.state;
        h.updGot = it.got;
        h.updTotal = it.total;
        h.updSpeed = it.speed;
        h.updInsist = it.insist;
        h.updError = it.error;
        h.updUrl = it.url;
        int state = it.state;
        boolean running = state == Dl.RUNNING;
        String sub = running && it.total > 0 ? DownloadText.pair(it.got, it.total) : DownloadText.statusOf(it);
        if (!sub.equals(h.subText)) {
            h.subText = sub;
            h.sub.setText(sub);
        }
        // only what is still on its way has a card, which fills up; the finished ones rest on the sheet
        h.card.setColor(state == Dl.DONE ? 0 : Palette.alpha(Palette.text, 0x10));
        int subColor = state == Dl.FAILED ? BrowserSheets.DANGER : Palette.dim;
        if (!h.subColorSet || h.subColor != subColor) {
            h.subColorSet = true;
            h.subColor = subColor;
            h.sub.setTextColor(subColor);
        }
        if (h.insist != null) {
            // Only appears when it failed, or while it insists, so it can be turned off.
            h.insist.setVisibility(state == Dl.FAILED || it.insist && state != Dl.DONE ? View.VISIBLE : View.GONE);
            int look = it.insist ? 19 : -19;
            if (h.insistLook != look) {
                h.insistLook = look;
                paintInsist(h.insist, it.insist, 19);
            }
        }
        boolean fast = running && it.speed > 0 && it.total > 0;
        h.side.setVisibility(fast ? View.VISIBLE : View.GONE);
        if (fast) {
            String side = DownloadText.bytes(it.speed) + "/s";
            if (!side.equals(h.sideText)) {
                h.sideText = side;
                h.side.setText(side);
            }
            int sideColor = Palette.accent;
            if (!h.sideColorSet || h.sideColor != sideColor) {
                h.sideColorSet = true;
                h.sideColor = sideColor;
                h.side.setTextColor(sideColor);
            }
        }
        float part = state == Dl.DONE ? 0f : it.total > 0 ? Math.min(1f, it.got / (float) it.total) : 0f;
        int color = state == Dl.FAILED ? BrowserSheets.DANGER : state == Dl.PAUSED ? Palette.dim : Palette.accent;
        h.fill.set(it.id, part, running && it.total <= 0, color);
    }

    private static void fadeIn(View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(160L).start();
    }

    // ---- Removing and undoing ----

    /** The screen's favorites strip follows the list right away. */
    private void refreshQuick() {
        if (context instanceof MainActivity) {
            ((MainActivity) context).updateStar();
        }
    }

    /** Small box to give the favorite another name; empty goes back to showing the address. */
    private void renameBookmark(Store.Bookmark b) {
        android.app.Dialog d = new android.app.Dialog(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(context);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable glass = Palette.roundRect(0xFF000000 | Ui.BAR, 0, 0, dp(30));
        glass.setStroke(Math.max(1, dp(1)), Palette.alpha(Palette.accent, 0x66));
        box.setBackground(glass);
        android.widget.EditText name = new android.widget.EditText(context);
        name.setText(b.title);
        name.setHint(Tab.host(b.url));
        name.setSingleLine(true);
        name.setTextSize(15);
        name.setTextColor(Ui.TEXT);
        name.setHintTextColor(Ui.DIM);
        name.setBackground(null);
        name.setSelectAllOnFocus(true);
        name.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        name.setPadding(dp(14), dp(8), dp(10), dp(8));
        box.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView ok = text("✓", 18, 0xFF1B1420, true);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Palette.roundRect(0xFF000000 | Ui.HONEY, 0, 0, dp(22)));
        box.addView(ok, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Runnable keep = () -> {
            Store.favRename(context, b.url, name.getText().toString().trim());
            renaming = false;
            d.dismiss();
            refreshQuick();
            pages[BOOKMARKS].render(true);
        };
        ok.setOnClickListener(v -> keep.run());
        name.setOnEditorActionListener((v, action, event) -> {
            keep.run();
            return true;
        });
        d.setContentView(box);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setLayout(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
        name.requestFocus();
    }

    private boolean renaming;

    /** From its button or a tap on the number of pages or files. */
    private void toggleLook() {
        if (tab == HISTORY) {
            simple = !simple;
            Store.setFlag(context, "library_simple", simple);
        } else {
            grid = !grid;
            Store.setFlag(context, "library_grid", grid);
        }
        frames.name();
        pages[tab].render(true);
    }

    /** Draws the look a tap leads to: four small squares or a big one with two beside it; equal lines or a planet with its dots. */
    private final class Frames extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Frames(Context context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3) / 2f);
        }

        void name() {
            String name = tab == HISTORY ? simple ? "Grouped by site" : "Simple list" : grid ? "Mosaic" : "Small grid";
            setContentDescription(name);
            setTooltipText(name);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setColor(Palette.text);
            float side = dp(17), x = (getWidth() - side) / 2f, y = (getHeight() - side) / 2f, gap = dp(3), r = dp(2), half = (side - gap) / 2f;
            if (tab == HISTORY) {
                for (int i = 0; i < 3; i++) {
                    boolean head = !simple || i == 0;
                    float cy = y + side * (0.12f + 0.38f * i), dot = simple ? i == 0 ? dp(3) : dp(1) : dp(3) / 2f;
                    canvas.drawCircle(x + dp(3), cy, dot, paint);
                    canvas.drawLine(x + dp(9), cy, head ? x + side : x + side * 0.85f, cy, paint);
                }
                return;
            }
            if (grid) {
                float wide = side * 0.6f;
                canvas.drawRoundRect(x, y, x + wide, y + side, r, r, paint);
                canvas.drawRoundRect(x + wide + gap, y, x + side, y + half, r, r, paint);
                canvas.drawRoundRect(x + wide + gap, y + half + gap, x + side, y + side, r, r, paint);
                return;
            }
            for (int i = 0; i < 4; i++) {
                float left = x + (i % 2) * (half + gap), top = y + (i / 2) * (half + gap);
                canvas.drawRoundRect(left, top, left + half, top + half, r, r, paint);
            }
        }
    }

    /** From a tap on the number of favorites. A single one already opens its name; with several, the next tap chooses which. */
    private void toggleRename() {
        List<Store.Bookmark> all = Store.bookmarks(context);
        if (all.isEmpty()) {
            return;
        }
        if (all.size() == 1) {
            renameBookmark(all.get(0));
            return;
        }
        renaming = !renaming;
        pages[BOOKMARKS].render(true);
    }

    private void removeBookmark(Store.Bookmark b) {
        int at = Store.bookmarkIndex(context, b.url);
        Store.removeBookmark(context, b.url);
        refreshQuick();
        pages[BOOKMARKS].render(true);
        showUndo(BOOKMARKS, "Favorite removed", () -> {
            Store.restoreBookmark(context, b, at);
            refreshQuick();
        });
    }

    private void removeHistory(Store.HistoryEntry h) {
        Context app = context.getApplicationContext();
        int at = history == null ? -1 : history.indexOf(h);
        if (at < 0) {
            return;
        }
        history.remove(at);
        WORK.execute(() -> Store.removeHistory(app, h.url));
        pages[HISTORY].render(true);
        showUndo(HISTORY, "Removed from history", () -> {
            if (history != null && !history.contains(h)) {
                history.add(Math.min(at, history.size()), h);
            }
            WORK.execute(() -> Store.restoreHistory(app, h));
        });
    }

    private void showUndo(int page, String message, Runnable undo) {
        undoText.setText(message);
        undoButton.setOnClickListener(v -> {
            hideUndo();
            undo.run();
            pages[page].render(true);
        });
        undoBar.animate().cancel();
        if (undoBar.getVisibility() != View.VISIBLE) {
            undoBar.setVisibility(View.VISIBLE);
            undoBar.setAlpha(0f);
            undoBar.setTranslationY(dp(24));
        }
        undoBar.animate().alpha(1f).translationY(0f).setDuration(200L).setInterpolator(Palette.EASE_OUT).withEndAction(null).start();
        MAIN.removeCallbacks(hideUndo);
        MAIN.postDelayed(hideUndo, 4000L);
    }

    private void hideUndo() {
        MAIN.removeCallbacks(hideUndo);
        undoButton.setOnClickListener(null);
        if (undoBar.getVisibility() == View.VISIBLE) {
            undoBar.animate().alpha(0f).translationY(dp(24)).setDuration(160L).withEndAction(() -> undoBar.setVisibility(View.GONE)).start();
        }
    }

    private void askClearHistory() {
        ((MainActivity) context).historyWheel(which -> {
                    Calendar from = Calendar.getInstance();
                    if (which == 0) {
                        from.add(Calendar.HOUR_OF_DAY, -1);
                    } else {
                        from.set(Calendar.HOUR_OF_DAY, 0);
                        from.set(Calendar.MINUTE, 0);
                        from.set(Calendar.SECOND, 0);
                        from.set(Calendar.MILLISECOND, 0);
                    }
                    hideUndo();
                    Context app = context.getApplicationContext();
                    long since = from.getTimeInMillis();
                    WORK.execute(() -> {
                        if (which == 2) {
                            Store.historyClear(app);
                        } else {
                            Store.clearHistorySince(app, since);
                        }
                    });
                    loadHistory();
                });
    }

    // ---- Downloads ----

    private List<Dl.Item> downloadItems(String q) {
        List<Dl.Item> out = new ArrayList<>();
        for (Dl.Item it : Dl.all(context)) {
            if (matches(q, it.name, it.url)) {
                out.add(it);
            }
        }
        if (legacy != null) {
            for (Dl.Item it : legacy) {
                if (matches(q, it.name)) {
                    out.add(it);
                }
            }
        }
        // The state changes on other threads; separating first avoids sorting by a value that varies in the middle.
        List<Dl.Item> finished = new ArrayList<>();
        out.removeIf(it -> it.state == Dl.DONE && finished.add(it));
        // Downloading ones on top; then the ones asking for attention and, finally, the queue in the order it will move.
        List<List<Dl.Item>> steps = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Dl.Item it : out) {
            int state = it.state;
            steps.get(state == Dl.FAILED ? 1 : state == Dl.PAUSED ? 2 : state == Dl.QUEUED ? 3 : 0).add(it);
        }
        Map<Dl.Item, Long> turns = new HashMap<>();
        out.forEach(it -> turns.put(it, it.turn));
        out.clear();
        for (List<Dl.Item> step : steps) {
            step.sort((a, b) -> {
                int by = Long.compare(turns.get(a), turns.get(b));
                return by != 0 ? by : Long.compare(a.id, b.id);
            });
            out.addAll(step);
        }
        finished.sort((a, b) -> Long.compare(b.time, a.time));
        out.addAll(finished);
        return out;
    }

    /** Signature of the structure (which items and in what state), without depending on the order they appear in. */
    private static String signatureOf(List<Dl.Item> items) {
        long a = 0, b = 0;
        int n = 0;
        for (Dl.Item it : items) {
            long x = it.id * 0x9E3779B97F4A7C15L ^ (it.state + 1L) * 0xC2B2AE3D27D4EB4FL;
            a += x;
            b ^= Long.rotateLeft(x, 23);
            n++;
        }
        return n + ":" + Long.toHexString(a) + ":" + Long.toHexString(b);
    }

    /** Direct signature of the raw items when there's no search or legacy: without building Dl.Item or sorting. */
    private String rawSignature(String q) {
        List<Downloader.Item> raw = Downloader.items(context);
        long a = 0, b = 0;
        int n = 0;
        for (Downloader.Item s : raw) {
            if (!matches(q, s.name, s.src)) {
                continue;
            }
            int st = s.state == 1 ? Dl.DONE : s.state == 2 ? (s.paused1 ? Dl.PAUSED : Dl.FAILED) : Dl.RUNNING;
            long x = s.id * 0x9E3779B97F4A7C15L ^ (st + 1L) * 0xC2B2AE3D27D4EB4FL;
            a += x;
            b ^= Long.rotateLeft(x, 23);
            n++;
        }
        return n + ":" + Long.toHexString(a) + ":" + Long.toHexString(b);
    }

    private void refreshDownloads() {
        Page page = pages[DOWNLOADS];
        if (!page.ready || closed || tab != DOWNLOADS || !dialog.isShowing()) {
            return;
        }
        String q = query();
        String sig = q.isEmpty() && (legacy == null || legacy.isEmpty()) ? rawSignature(q) : signatureOf(downloadItems(q));
        if (!sig.equals(signature)) {
            page.render(true);
            return;
        }
        for (int i = 0; i < page.list.getChildCount(); i++) {
            Holder h = (Holder) page.list.getChildAt(i).getTag();
            if (h.row.type == SUMMARY) {
                updateSummary(h);
            } else if (h.row.item != null && h.row.item.state != Dl.DONE) {
                if (!h.row.title.equals(h.row.item.name)) {
                    h.row.title = h.row.item.name;
                    h.titleText = h.row.title;
                    h.title.setText(h.row.title);
                }
                updateFile(h, h.row.item);
            }
        }
    }

    /** Press and hold on a bookmark or history row: open elsewhere, copy or share the address. */
    private void siteMenu(String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        String[] names = {"Open in a new tab", "Open in incognito tab", "Copy link", "Share"};
        new AlertDialog.Builder(context)
                .setItems(names, (d, which) -> {
                    if (which == 0 || which == 1) {
                        dialog.dismiss();
                        actions.newTab(which == 1, url);
                    } else if (which == 2) {
                        context.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("url", url));
                        android.widget.Toast.makeText(context, "Link copied", android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        context.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, url), "Share"));
                    }
                })
                .show();
    }

    /** Remembers where a row is on screen so the floating menu opens next to it. */
    private static void mark(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        LongPressSheet.touchX = at[0] + v.getWidth() / 2f;
        LongPressSheet.touchY = at[1] + v.getHeight() / 2f;
    }

    private void downloadMenu(Dl.Item it) {
        boolean done = it.state == Dl.DONE;
        List<Integer> icons = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        if (done) {
            icons.add(BrowserIcon.FILE);
            names.add("Open");
            runs.add(() -> Dl.open(context, it));
        }
        String page = it.referer != null && it.referer.startsWith("http") ? it.referer : null;
        if (page != null) {
            icons.add(BrowserIcon.GLOBE);
            names.add("Open link");
            runs.add(() -> {
                dialog.dismiss();
                actions.newTab(false, page);
            });
        }
        if (done && it.uri != null) {
            icons.add(BrowserIcon.SHARE);
            names.add("Share");
            runs.add(() -> context.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(it.mime)
                    .putExtra(Intent.EXTRA_STREAM, Uri.parse(it.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")));
        }
        icons.add(BrowserIcon.TRASH);
        names.add(done ? "Delete file" : "Cancel download");
        runs.add(() -> new AlertDialog.Builder(context)
                .setTitle(done ? "Delete file?" : "Cancel download?")
                .setMessage(it.name)
                .setPositiveButton(done ? "Delete" : "Cancel download", (d, w) -> {
                    if (it.legacyId >= 0) {
                        context.getSystemService(DownloadManager.class).remove(it.legacyId);
                        legacy.remove(it);
                        pages[DOWNLOADS].render(true);
                    } else {
                        Dl.remove(context, it, true);
                    }
                })
                .setNegativeButton("Back", null)
                .show());
        int[] ic = new int[icons.size()];
        for (int i = 0; i < ic.length; i++) {
            ic[i] = icons.get(i);
        }
        LongPressSheet.menu(context, it.name, ic, names.toArray(new String[0]), runs.toArray(new Runnable[0]));
    }

    /** What was downloaded by DownloadManager before the browser had its own downloads. */
    private static List<Dl.Item> legacyItems(Context context) {
        return new ArrayList<>();
    }

    // ---- Pieces ----

    private static boolean matches(String q, String... fields) {
        if (q.isEmpty()) {
            return true;
        }
        for (String f : fields) {
            if (f != null && containsIgnoreCase(f, q)) {
                return true;
            }
        }
        return false;
    }

    /** Search without lowercasing each field on every keystroke. */
    private static boolean containsIgnoreCase(String s, String q) {
        int last = s.length() - q.length();
        if (last < 0) {
            return false;
        }
        char first = q.charAt(0);
        for (int i = 0; i <= last; i++) {
            if (Character.toLowerCase(s.charAt(i)) == first && s.regionMatches(true, i, q, 0, q.length())) {
                return true;
            }
        }
        return false;
    }

    /** A few faint stars behind the lists, always the same ones. */
    private static final class Stars extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float u;

        Stars(float density) {
            u = density;
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            java.util.Random dice = new java.util.Random(7);
            for (int i = 0; i < 80; i++) {
                float x = b.left + dice.nextFloat() * b.width(), y = b.top + dice.nextFloat() * b.height(), size = dice.nextFloat();
                paint.setColor(Palette.alpha(Palette.text, 0x10 + (int) (size * size * 0x38)));
                c.drawCircle(x, y, (0.5f + size * 0.7f) * u, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** The top of the sheet: dragging it down closes. */
    private View handle() {
        FrameLayout area = new FrameLayout(context);
        View grip = new View(context);
        grip.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x38), 0, 0, dp(2)));
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(dp(34), dp(4), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gl.topMargin = dp(9);
        area.addView(grip, gl);
        float[] down = new float[1];
        area.setOnTouchListener((v, ev) -> {
            int act = ev.getActionMasked();
            float dy = Math.max(0f, ev.getRawY() - down[0]);
            if (act == MotionEvent.ACTION_DOWN) {
                down[0] = ev.getRawY();
                root.animate().cancel();
                root.setAlpha(1f);
            } else if (act == MotionEvent.ACTION_MOVE) {
                root.setTranslationY(dy);
            } else if (act == MotionEvent.ACTION_UP && dy > dp(90)) {
                root.animate().translationY(root.getHeight()).alpha(0f).setDuration(160L).withEndAction(dialog::dismiss).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                boolean still = act == MotionEvent.ACTION_UP && Math.abs(ev.getRawY() - down[0]) < dp(8) && ev.getEventTime() - ev.getDownTime() < 400L;
                if (still && ev.getX() < heading.getRight() + dp(16) && ev.getY() > heading.getTop() - dp(12)) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (tab == BOOKMARKS) {
                        toggleRename();
                    } else {
                        toggleLook();
                    }
                }
                root.animate().translationY(0f).setDuration(200L).setInterpolator(Palette.EASE_OUT).start();
            }
            return true;
        });
        return area;
    }

    /** Three symbols; only the open tab says its name. The word opens and closes along with the finger while the pages are dragged. */
    private final class Tabs extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final BrowserIcon[] symbols = new BrowserIcon[3];
        private final TextView[] names = new TextView[3];
        private final int[] full = new int[3];
        private float at;
        private boolean placed;

        Tabs(Context context) {
            super(context);
            setWillNotDraw(false);
            for (int i = 0; i < 3; i++) {
                int idx = i;
                LinearLayout cell = new LinearLayout(context);
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setPadding(dp(13), 0, dp(13), 0);
                symbols[i] = new BrowserIcon(context, ICONS[i], Palette.dim);
                symbols[i].setThin();
                cell.addView(symbols[i], new LinearLayout.LayoutParams(dp(24), dp(24)));
                TextView name = text(TABS[i], 15, Palette.text, false);
                name.setTypeface(Ui.medium());
                name.setSingleLine(true);
                name.setPadding(dp(8), 0, dp(3), 0);
                name.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
                full[i] = name.getMeasuredWidth();
                // it is uncovered, not squeezed: the word keeps its size inside a window that grows
                FrameLayout window = new FrameLayout(context);
                window.addView(name, new FrameLayout.LayoutParams(full[i], ViewGroup.LayoutParams.WRAP_CONTENT));
                names[i] = name;
                cell.addView(window, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT));
                cell.setContentDescription(TABS[i]);
                cell.setTooltipText(TABS[i]);
                cell.setOnClickListener(v -> open(idx));
                Palette.springy(cell);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
                lp.leftMargin = i == 0 ? 0 : dp(4);
                addView(cell, lp);
            }
        }

        void select(int index) {
            for (int i = 0; i < 3; i++) {
                getChildAt(i).setSelected(i == index);
            }
        }

        void place(float position) {
            float next = Math.max(0f, Math.min(2f, position));
            if (placed && next == at) {
                return;
            }
            placed = true;
            at = next;
            for (int i = 0; i < 3; i++) {
                float open = Math.max(0f, 1f - Math.abs(i - at));
                symbols[i].setColor(blend(Palette.dim, Palette.accent, open));
                names[i].setAlpha(open * open);
                View window = (View) names[i].getParent();
                ViewGroup.LayoutParams lp = window.getLayoutParams();
                int width = Math.round(full[i] * open);
                if (lp.width != width) {
                    lp.width = width;
                    window.setLayoutParams(lp);
                }
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int from = (int) at;
            View a = getChildAt(from), b = getChildAt(Math.min(2, from + 1));
            float part = at - from, r = getHeight() / 2f;
            paint.setColor(Palette.alpha(Palette.accent, 0x3A));
            canvas.drawRoundRect(a.getLeft() + (b.getLeft() - a.getLeft()) * part, 0, a.getRight() + (b.getRight() - a.getRight()) * part, getHeight(), r, r, paint);
        }
    }

    /** The three tabs side by side, dragged with the finger. */
    private final class Pager extends FrameLayout {
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private VelocityTracker speed;
        private ValueAnimator anim;
        private int pointer;
        private float downX;
        private float downY;
        private float startAt;
        private float at;
        private boolean dragging;

        Pager(Context context) {
            super(context);
        }

        void setAt(float position) {
            at = position;
            for (Page p : pages) {
                float off = p.index - at;
                p.box.setTranslationX(off * getWidth());
                p.box.setVisibility(Math.abs(off) < 1f ? View.VISIBLE : View.INVISIBLE);
            }
            tabs.place(at);
        }

        void stop() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            stop();
            if (speed != null) {
                speed.recycle();
                speed = null;
            }
        }

        void settle(int target) {
            stop();
            if (tab != target) {
                tab = target;
                hideUndo();
                enterTab();
            }
            anim = ValueAnimator.ofFloat(at, target);
            anim.setDuration(170L);
            anim.setInterpolator(Palette.EASE_OUT);
            anim.addUpdateListener(a -> setAt((float) a.getAnimatedValue()));
            anim.start();
        }

        private void grab(float x) {
            stop();
            prepareAll();
            dragging = true;
            downX = x;
            startAt = at;
        }

        private void track(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (speed != null) {
                    speed.recycle();
                }
                speed = VelocityTracker.obtain();
                pointer = ev.getPointerId(0);
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                if (anim != null && anim.isRunning()) {
                    grab(downX);
                }
            }
            if (speed != null) {
                speed.addMovement(ev);
            }
            if (act == MotionEvent.ACTION_POINTER_UP && ev.getPointerId(ev.getActionIndex()) == pointer) {
                // Another finger continues from where the first one stopped.
                int other = ev.getActionIndex() == 0 ? 1 : 0;
                pointer = ev.getPointerId(other);
                downX = ev.getX(other);
                downY = ev.getY(other);
                startAt = at;
            }
            int i = ev.findPointerIndex(pointer);
            if (act == MotionEvent.ACTION_MOVE && !dragging && i >= 0) {
                float dx = Math.abs(ev.getX(i) - downX);
                if (dx > slop && dx > Math.abs(ev.getY(i) - downY) * 1.3f) {
                    grab(ev.getX(i));
                }
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            track(ev);
            return dragging;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            // The first touch already went through onInterceptTouchEvent.
            if (act != MotionEvent.ACTION_DOWN) {
                track(ev);
            }
            if (!dragging) {
                return true;
            }
            int i = ev.findPointerIndex(pointer);
            if (act == MotionEvent.ACTION_MOVE && i >= 0 && getWidth() > 0) {
                float next = startAt - (ev.getX(i) - downX) / getWidth();
                // Beyond the first and last tabs the drag resists.
                setAt(next < 0f ? next * 0.2f : next > 2f ? 2f + (next - 2f) * 0.2f : next);
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                int target = Math.round(at);
                if (act == MotionEvent.ACTION_UP && speed != null) {
                    speed.computeCurrentVelocity(1000);
                    float v = speed.getXVelocity(pointer);
                    if (Math.abs(v) > dp(400)) {
                        target = (int) (v < 0 ? Math.floor(at) + 1 : Math.ceil(at) - 1);
                    }
                }
                settle(Math.max(0, Math.min(2, target)));
            }
            return true;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            setAt(at);
        }
    }

    /**
     * Dragging from the screen edge is Android's back gesture, which closed the sheet in the middle of a tab switch.
     * Here that gesture goes to the tab on that side and only closes when there's none left.
     */
    private final class SheetDialog extends AlertDialog {
        private float downX;
        private int side;

        SheetDialog(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                side = 0;
            } else if (act == MotionEvent.ACTION_CANCEL) {
                // The system cancels the touch when it takes it for the back gesture.
                int width = getContext().getResources().getDisplayMetrics().widthPixels;
                side = downX < dp(40) ? -1 : downX > width - dp(40) ? 1 : 0;
            }
            return super.dispatchTouchEvent(ev);
        }

        @Override
        public void onBackPressed() {
            int next = tab + side;
            boolean swipe = side != 0 && next >= 0 && next <= 2;
            side = 0;
            if (swipe) {
                LibrarySheet.this.open(next);
            } else {
                super.onBackPressed();
            }
        }
    }

    private View fade(GradientDrawable.Orientation orientation, int color) {
        View v = new View(context);
        v.setBackground(new GradientDrawable(orientation, new int[]{color, Palette.alpha(color, 0)}));
        return v;
    }

    private static int blend(int from, int to, float part) {
        return (int) ARGB.evaluate(part, from, to);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        return BrowserSheets.label(context, value, sp, color, bold);
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Math.round(v * density);
    }
}
