package app.lune;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The app's .cbz reader, in the style of the file manager's reader: black page with zoom,
 * tap on the right/left turns the page, swipe turns it, hold opens the page strip, a counter that
 * fades and the page where you stopped. Each page is pulled from the archive only when needed.
 */
final class CbzReader {
    private static final int TOP_BAR = 0xCC0A0A12;
    private static final int TEXT = 0xFFE8F7FF;
    private static final int MAX_DECODE = 4096;
    private static final float MAX_ZOOM = 8f;
    private static final float DOUBLE_TAP_ZOOM = 2.5f;
    private static final int STRIP_WINDOW = 25;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Opening/closing the zip off the UI thread without creating a new thread on every read. */
    private static final ExecutorService BG = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "b2-cbz");
        t.setDaemon(true);
        return t;
    });
    /** Page position saved in the background, in order: flipping pages fast doesn't write to preferences on the UI thread. */
    private static final ExecutorService POS_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "b2-cbz-pos");
        t.setDaemon(true);
        return t;
    });

    private final Context context;
    private final Dialog dialog;
    private final String key;
    private final android.content.SharedPreferences posPrefs;
    private final Matrix matrix = new Matrix();
    private final float[] values = new float[9];
    private final List<String> entries = new ArrayList<>();
    private final List<File> images = new ArrayList<>();
    /** Index of each page: it used to be images.indexOf on every prefetch and cleanup (linear on big books). */
    private final Map<File, Integer> positions = new HashMap<>();
    private final List<ImageView> thumbViews = new ArrayList<>();
    private final android.util.LruCache<File, Bitmap> stripCache = new android.util.LruCache<File, Bitmap>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(File key, Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };
    private final Map<File, Bitmap> prefetched = new HashMap<>();
    /** Pages already queued for decode on the UI thread's view, so fast page turns don't decode the same neighbor twice. */
    private final java.util.Set<File> pendingPrefetch = new java.util.HashSet<>();
    private final java.util.Set<File> ensureQueued = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Reused by clamp(): it ran on every pan motion event, allocating a RectF per event. */
    private final RectF panRect = new RectF();
    /** Reused by showPlaceholder() instead of a fresh Matrix per page turn. */
    private final Matrix placeholderMatrix = new Matrix();
    /** Extraction buffer: ensure() holds zipLock for the whole copy, so one shared buffer is safe (was 64 KB per page). */
    private final byte[] zipBuf = new byte[1 << 16];
    /** Slot last painted by highlightThumb(); -1 forces a repaint (after buildStrip recreates the views). */
    private int stripHi = -1;
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(2);
    private final ExecutorService pagePool = Executors.newFixedThreadPool(2);
    private final ExecutorService currentPool = Executors.newSingleThreadExecutor();
    private final Object zipLock = new Object();
    private ZipFile zip;
    private File dir;
    private ImageView image;
    private TextView info;
    private LinearLayout bottomPanel;
    private HorizontalScrollView thumbScroll;
    private LinearLayout thumbStrip;
    private Bitmap bitmap;
    private ScaleGestureDetector scaler;
    private GestureDetector gestures;
    private float fitScale = 1f;
    private int index;
    private int stripStart;
    private int loadToken;
    private boolean swiped;
    private boolean closed;
    // Declared after thumbScroll/index/stripStart/closed: reading them here is an illegal forward reference.
    /** Coalesces the strip scroll-to-current posts queueing up on fast page turns; reads the slot when it runs. */
    private final Runnable scrollStrip = () -> {
        if (closed || thumbScroll == null) {
            return;
        }
        int slot = index - stripStart;
        if (slot >= 0 && slot < thumbViews.size()) {
            thumbScroll.smoothScrollTo(Math.max(0, slot * dp(58) - dp(120)), 0);
        }
    };
    private final Runnable hideInfo = () -> {
        if (bottomPanel != null && bottomPanel.getVisibility() == View.VISIBLE) {
            return;
        }
        info.setClickable(false);
        info.animate().alpha(0f).setDuration(400).start();
    };

    static boolean isCbz(String name, String mime) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return n.endsWith(".cbz") || (mime != null && (mime.contains("comicbook") || mime.contains("x-cbz")));
    }

    static void open(Context context, String uri, String title) {
        new CbzReader(context, uri);
    }

    private CbzReader(Context context, String uri) {
        this.context = context;
        this.key = "cbz_" + Integer.toHexString(uri.hashCode());
        this.posPrefs = context.getApplicationContext().getSharedPreferences("comic_pos", Context.MODE_PRIVATE);
        Palette.sync();
        dialog = new Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        build();
        dialog.setOnDismissListener(d -> close());
        dialog.setOnKeyListener((d, code, e) -> {
            // Volume down turns to the next page, volume up to the previous.
            if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && !images.isEmpty()) {
                    step(code == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
                }
                return true;
            }
            return false;
        });
        dialog.show();
        hideBars();
        Context app = context.getApplicationContext();
        BG.execute(() -> {
            try {
                File archive = copy(app, uri);
                int savedPos = posPrefs.getInt(key, 0);
                File home = new File(app.getCacheDir(), "comic");
                File book = new File(home, Integer.toHexString((archive.getPath() + ":" + archive.length()).hashCode()));
                File[] others = home.listFiles();
                if (others != null) {
                    for (File other : others) {
                        if (!other.equals(book)) {
                            delete(other);
                        }
                    }
                }
                book.mkdirs();
                ZipFile z = new ZipFile(archive);
                List<String> list = new ArrayList<>();
                Enumeration<? extends ZipEntry> all = z.entries();
                while (all.hasMoreElements()) {
                    ZipEntry e = all.nextElement();
                    String n = e.getName();
                    if (!e.isDirectory() && !n.contains("__MACOSX") && isImageName(n)) {
                        list.add(n);
                    }
                }
                // Sorts without repeating toLowerCase on every comparison, even with hundreds of pages.
                Map<String, String> low = new HashMap<>(list.size() * 2);
                for (String n : list) {
                    low.put(n, n.toLowerCase(Locale.ROOT));
                }
                Collections.sort(list, (a, b) -> natural(low.get(a), low.get(b)));
                // Page files and their index are built here, off the UI thread.
                List<File> pages = new ArrayList<>(list.size());
                Map<File, Integer> where = new HashMap<>(list.size() * 2);
                for (int i = 0; i < list.size(); i++) {
                    String n = list.get(i);
                    int dot = n.lastIndexOf('.');
                    String ext = dot < 0 ? ".jpg" : n.substring(dot).toLowerCase(Locale.ROOT);
                    String num = Integer.toString(i + 1);
                    StringBuilder name = new StringBuilder(5 + ext.length());
                    for (int pad = num.length(); pad < 5; pad++) {
                        name.append('0');
                    }
                    name.append(num).append(ext);
                    File page = new File(book, name.toString());
                    pages.add(page);
                    where.put(page, i);
                }
                MAIN.post(() -> ready(z, book, list, pages, where, savedPos));
            } catch (Exception e) {
                MAIN.post(() -> {
                    Toast.makeText(context, "couldn't open that cbz", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                });
            }
        });
    }

    /** Image extension, without macOS resource forks or a regex per entry. */
    private static boolean isImageName(String n) {
        int dot = n.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        String ext = n.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png") || ext.equals("webp")
                || ext.equals("gif") || ext.equals("bmp") || ext.equals("avif");
    }

    private void ready(ZipFile z, File book, List<String> list, List<File> pages, Map<File, Integer> where, int saved) {
        if (closed || list.isEmpty()) {
            try {
                z.close();
            } catch (java.io.IOException ignored) {
            }
            if (!closed) {
                Toast.makeText(context, "that cbz has no images", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
            return;
        }
        zip = z;
        dir = book;
        entries.addAll(list);
        images.addAll(pages);
        positions.putAll(where);
        index = saved > 0 && saved < images.size() ? saved : 0;
        goTo(index, 0);
    }

    private void build() {
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.setBackgroundColor(Color.BLACK);
        image.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fit());
        image.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                swiped = false;
            }
            scaler.onTouchEvent(e);
            gestures.onTouchEvent(e);
            return true;
        });

        info = new TextView(context);
        info.setTextColor(TEXT);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        info.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable infoBg = new GradientDrawable();
        infoBg.setColor(0xCC0A0A12);
        infoBg.setCornerRadius(dp(14));
        info.setBackground(infoBg);
        info.setPadding(dp(12), dp(6), dp(12), dp(6));
        info.setAlpha(0f);
        info.setOnClickListener(v -> promptPage());
        info.setClickable(false);

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Color.BLACK);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams infoParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        infoParams.topMargin = dp(14);
        root.addView(info, infoParams);

        bottomPanel = new LinearLayout(context);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundColor(TOP_BAR);
        thumbScroll = new HorizontalScrollView(context);
        thumbScroll.setHorizontalScrollBarEnabled(false);
        thumbStrip = new LinearLayout(context);
        thumbStrip.setOrientation(LinearLayout.HORIZONTAL);
        thumbStrip.setPadding(dp(8), dp(8), dp(8), dp(12));
        thumbScroll.addView(thumbStrip);
        bottomPanel.addView(thumbScroll, new LinearLayout.LayoutParams(-1, -2));
        bottomPanel.setVisibility(View.GONE);
        root.addView(bottomPanel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        scaler = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (zoomed()) {
                    return false;
                }
                float width = image.getWidth();
                if (e.getX() > width * 0.6f) {
                    step(1);
                } else if (e.getX() < width * 0.4f) {
                    step(-1);
                } else if (bottomPanel.getVisibility() == View.VISIBLE) {
                    togglePages();
                } else {
                    showInfo();
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (zoomed() || scaler.isInProgress()) {
                    return;
                }
                image.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                togglePages();
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoomed()) {
                    fit();
                } else {
                    zoom(DOUBLE_TAP_ZOOM / currentScale(), e.getX(), e.getY());
                }
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent from, MotionEvent to, float dx, float dy) {
                if (!scaler.isInProgress() && zoomed()) {
                    matrix.postTranslate(-dx, -dy);
                    clamp();
                    apply();
                } else if (!swiped && from != null && to.getPointerCount() == 1 && !scaler.isInProgress()) {
                    float totalY = to.getY() - from.getY();
                    float totalX = to.getX() - from.getX();
                    if (Math.abs(totalY) > dp(56) && Math.abs(totalY) > Math.abs(totalX) * 1.5f) {
                        swiped = true;
                        step(totalY < 0 ? 1 : -1);
                    }
                }
                return true;
            }

            @Override
            public boolean onFling(MotionEvent from, MotionEvent to, float vx, float vy) {
                if (zoomed()) {
                    return false;
                }
                if (Math.abs(vy) > Math.abs(vx) * 1.5f && Math.abs(vy) > 800f) {
                    if (!swiped) {
                        step(vy < 0 ? 1 : -1);
                    }
                    return true;
                }
                if (Math.abs(vx) > Math.abs(vy) * 1.5f && Math.abs(vx) > 800f) {
                    step(vx < 0 ? 1 : -1);
                    return true;
                }
                return false;
            }
        });

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(-1, -1);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setDecorFitsSystemWindows(false);
        }
    }

    private void hideBars() {
        Window w = dialog.getWindow();
        WindowInsetsController c = w == null ? null : w.getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    private void close() {
        closed = true;
        MAIN.removeCallbacksAndMessages(null);
        thumbPool.shutdownNow();
        pagePool.shutdownNow();
        currentPool.shutdownNow();
        Bitmap showing = bitmap;
        bitmap = null;
        if (showing != null) {
            image.setImageBitmap(null);
            if (!showing.isRecycled()) {
                showing.recycle();
            }
        }
        for (Bitmap b : prefetched.values()) {
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
        prefetched.clear();
        stripCache.evictAll();
        ZipFile z = zip;
        zip = null;
        BG.execute(() -> {
            synchronized (zipLock) {
                try {
                    if (z != null) {
                        z.close();
                    }
                } catch (java.io.IOException ignored) {
                }
            }
        });
    }

    // ---- pages ----

    /** Ensures the page exists on disk, pulling it from the archive the first time. */
    private void ensure(File page) {
        if (page == null || page.isFile()) {
            return;
        }
        int dot = page.getName().indexOf('.');
        int number;
        try {
            number = Integer.parseInt(page.getName().substring(0, dot));
        } catch (RuntimeException e) {
            return;
        }
        synchronized (zipLock) {
            if (page.isFile() || zip == null || number < 1 || number > entries.size()) {
                return;
            }
            File part = new File(page.getPath() + ".part");
            try {
                ZipEntry entry = zip.getEntry(entries.get(number - 1));
                if (entry == null) {
                    return;
                }
                try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(part)) {
                    for (int n; (n = in.read(zipBuf)) > 0; ) {
                        out.write(zipBuf, 0, n);
                    }
                }
                part.renameTo(page);
            } catch (java.io.IOException | RuntimeException e) {
                part.delete();
            }
        }
    }

    private void step(int delta) {
        int target = index + delta;
        if (images.size() < 2 || target < 0 || target >= images.size()) {
            showInfo();
            return;
        }
        goTo(target, delta);
    }

    private void jumpTo(int target) {
        if (target < 0 || target >= images.size() || target == index) {
            return;
        }
        goTo(target, target > index ? 1 : -1);
    }

    private void goTo(int target, int direction) {
        File f = images.get(target);
        int token = ++loadToken;
        index = target;
        Bitmap ready = prefetched.remove(f);
        if (ready != null) {
            applyPage(ready, direction);
        } else {
            showPlaceholder(target);
            currentPool.execute(() -> {
                if (token != loadToken) {
                    return;
                }
                Bitmap decoded = decode(f);
                MAIN.post(() -> {
                    if (closed || token != loadToken) {
                        if (decoded != null && !decoded.isRecycled()) {
                            decoded.recycle();
                        }
                        return;
                    }
                    if (decoded == null) {
                        Toast.makeText(context, "that page didn't open", Toast.LENGTH_SHORT).show();
                    } else {
                        applyPage(decoded, direction);
                    }
                });
            });
        }
        prefetch(target + 1);
        prefetch(target - 1);
        prefetch(target + 2);
        prefetch(target - 2);
        // Reading goes forward: the next ones are pulled from the archive before they're needed.
        for (int ahead = target + 3; ahead <= target + 6 && ahead < images.size(); ahead++) {
            File page = images.get(ahead);
            if (!pagePool.isShutdown() && ensureQueued.add(page)) {
                pagePool.execute(() -> {
                    try {
                        ensure(page);
                    } finally {
                        ensureQueued.remove(page);
                    }
                });
            }
        }
    }

    private void showPlaceholder(int target) {
        int slot = target - stripStart;
        if (slot < 0 || slot >= thumbViews.size() || image.getWidth() == 0) {
            return;
        }
        android.graphics.drawable.Drawable d = thumbViews.get(slot).getDrawable();
        if (!(d instanceof android.graphics.drawable.BitmapDrawable)) {
            return;
        }
        Bitmap preview = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
        if (preview == null || preview.isRecycled()) {
            return;
        }
        image.setImageBitmap(preview);
        float vw = image.getWidth();
        float vh = image.getHeight();
        float scale = Math.min(vw / preview.getWidth(), vh / preview.getHeight());
        placeholderMatrix.reset();
        placeholderMatrix.postScale(scale, scale);
        placeholderMatrix.postTranslate((vw - preview.getWidth() * scale) / 2f, (vh - preview.getHeight() * scale) / 2f);
        image.setImageMatrix(placeholderMatrix);
        highlightThumb();
    }

    private boolean near(int position) {
        return Math.abs(position - index) <= 2;
    }

    private void prefetch(int position) {
        if (position < 0 || position >= images.size()) {
            return;
        }
        File f = images.get(position);
        if (prefetched.containsKey(f) || pendingPrefetch.contains(f) || position == index || pagePool.isShutdown()) {
            return;
        }
        pendingPrefetch.add(f);
        pagePool.execute(() -> {
            if (!near(position) || closed) {
                MAIN.post(() -> pendingPrefetch.remove(f));
                return;
            }
            Bitmap decoded = decode(f);
            MAIN.post(() -> {
                pendingPrefetch.remove(f);
                if (decoded == null) {
                    return;
                }
                if (closed) {
                    decoded.recycle();
                    return;
                }
                if (!near(position) || prefetched.containsKey(f)) {
                    decoded.recycle();
                    return;
                }
                prefetched.put(f, decoded);
                for (java.util.Iterator<Map.Entry<File, Bitmap>> it = prefetched.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<File, Bitmap> entry = it.next();
                    Integer at = positions.get(entry.getKey());
                    if (at == null || !near(at)) {
                        entry.getValue().recycle();
                        it.remove();
                    }
                }
            });
        });
    }

    private void applyPage(Bitmap next, int direction) {
        final int at = index;
        POS_IO.execute(() -> posPrefs.edit().putInt(key, at).apply());
        Bitmap old = bitmap;
        bitmap = next;
        image.setImageBitmap(bitmap);
        if (old != null) {
            old.recycle();
        }
        showInfo();
        fit();
        highlightThumb();
        if (direction != 0) {
            float width = image.getWidth();
            image.setAlpha(0.4f);
            image.setTranslationX(direction * width * 0.08f);
            image.animate().alpha(1f).translationX(0f).setDuration(190L)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
        }
    }

    // ---- page panel ----

    private void togglePages() {
        boolean show = bottomPanel.getVisibility() != View.VISIBLE;
        bottomPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            bottomPanel.setAlpha(0f);
            bottomPanel.animate().withLayer().alpha(1f).setDuration(160).start();
            if (thumbViews.isEmpty() || index < stripStart || index >= stripStart + thumbViews.size()) {
                buildStrip();
            }
            highlightThumb();
            showInfo();
        } else {
            MAIN.removeCallbacks(hideInfo);
            info.setClickable(false);
            info.animate().cancel();
            info.setAlpha(0f);
        }
    }

    private void buildStrip() {
        if (bottomPanel.getVisibility() != View.VISIBLE) {
            return;
        }
        thumbStrip.removeAllViews();
        thumbViews.clear();
        stripHi = -1;
        stripStart = Math.max(0, index - STRIP_WINDOW);
        int end = Math.min(images.size(), index + STRIP_WINDOW + 1);
        for (int i = stripStart; i < end; i++) {
            ImageView thumb = new ImageView(context);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(0xFF1A1A22);
            int position = i;
            thumb.setOnClickListener(v -> jumpTo(position));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(52), dp(52));
            p.setMargins(0, 0, dp(6), 0);
            thumbStrip.addView(thumb, p);
            thumbViews.add(thumb);
            loadThumb(images.get(i), thumb);
        }
    }

    private void highlightThumb() {
        if (bottomPanel.getVisibility() != View.VISIBLE) {
            return;
        }
        if ((index - stripStart < 6 && stripStart > 0
                || stripStart + thumbViews.size() - index < 7 && stripStart + thumbViews.size() < images.size())) {
            buildStrip();
        }
        int slot = index - stripStart;
        // Same page re-highlighted (placeholder + applyPage on one turn): repainting all ~51 thumbs only
        // re-allocated ColorDrawables and re-queued the same scroll. buildStrip resets stripHi to force it.
        if (slot == stripHi) {
            return;
        }
        stripHi = slot;
        int pad = dp(2);
        for (int i = 0; i < thumbViews.size(); i++) {
            ImageView t = thumbViews.get(i);
            t.setPadding(pad, pad, pad, pad);
            t.setBackgroundColor(stripStart + i == index ? Palette.accent : 0xFF1A1A22);
        }
        if (slot >= 0 && slot < thumbViews.size()) {
            thumbScroll.removeCallbacks(scrollStrip);
            thumbScroll.post(scrollStrip);
        }
    }

    private void loadThumb(File f, ImageView view) {
        Bitmap cached = stripCache.get(f);
        view.setTag(f);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        int size = dp(104);
        if (thumbPool.isShutdown()) {
            return;
        }
        thumbPool.execute(() -> {
            if (!f.equals(view.getTag()) || view.getParent() == null) {
                return;
            }
            ensure(f);
            Bitmap thumb = decodeModern(f, size * 2, false);
            if (thumb != null) {
                stripCache.put(f, thumb);
                MAIN.post(() -> {
                    if (f.equals(view.getTag())) {
                        view.setImageBitmap(thumb);
                    }
                });
            }
        });
    }

    private void showInfo() {
        // The counter only appears while the page panel (hold) is open.
        if (bottomPanel.getVisibility() != View.VISIBLE) {
            return;
        }
        info.setText((index + 1) + " / " + images.size());
        info.animate().cancel();
        info.setAlpha(0.85f);
        info.setClickable(true);
        MAIN.removeCallbacks(hideInfo);
        MAIN.postDelayed(hideInfo, 2500L);
    }

    /** Tapping the counter asks for the page number and goes there. */
    private void promptPage() {
        int total = images.size();
        MAIN.removeCallbacks(hideInfo);
        EditText input = Night.field(context, "", String.valueOf(index + 1));
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        Dialog ask = Night.ask(context, "Go to page", "1 to " + total, input, "Go", "Cancel", () -> jumpToPage(input, total), null);
        ask.setOnDismissListener(d -> {
            MAIN.postDelayed(hideInfo, 1500L);
            hideBars();
        });
        input.setOnEditorActionListener((v, id, e) -> {
            jumpToPage(input, total);
            ask.dismiss();
            return true;
        });
        Night.type(ask, input);
    }

    private void jumpToPage(EditText input, int total) {
        try {
            int target = Integer.parseInt(input.getText().toString().trim());
            if (target >= 1 && target <= total) {
                jumpTo(target - 1);
                showInfo();
            } else {
                Toast.makeText(context, "invalid page, from 1 to " + total, Toast.LENGTH_SHORT).show();
            }
        } catch (NumberFormatException ignored) {
        }
    }

    // ---- zoom ----

    private void fit() {
        if (bitmap == null || image.getWidth() == 0) {
            return;
        }
        float vw = image.getWidth();
        float vh = image.getHeight();
        float bw = bitmap.getWidth();
        float bh = bitmap.getHeight();
        fitScale = Math.min(vw / bw, vh / bh);
        matrix.reset();
        matrix.postScale(fitScale, fitScale);
        matrix.postTranslate((vw - bw * fitScale) / 2f, (vh - bh * fitScale) / 2f);
        apply();
    }

    private void zoom(float factor, float x, float y) {
        if (bitmap == null) {
            return;
        }
        float current = currentScale();
        float target = Math.max(fitScale, Math.min(current * factor, fitScale * MAX_ZOOM));
        float applied = target / current;
        matrix.postScale(applied, applied, x, y);
        clamp();
        apply();
    }

    private void clamp() {
        RectF rect = panRect;
        rect.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
        matrix.mapRect(rect);
        matrix.postTranslate(axisShift(rect.left, rect.right, image.getWidth()), axisShift(rect.top, rect.bottom, image.getHeight()));
    }

    private static float axisShift(float start, float end, float view) {
        float size = end - start;
        if (size <= view) {
            return (view - size) / 2f - start;
        }
        if (start > 0) {
            return -start;
        }
        if (end < view) {
            return view - end;
        }
        return 0f;
    }

    private boolean zoomed() {
        return bitmap != null && currentScale() > fitScale * 1.01f;
    }

    private float currentScale() {
        matrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private void apply() {
        image.setImageMatrix(matrix);
    }

    // ---- images ----

    private Bitmap decode(File f) {
        ensure(f);
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int limit = Math.min(MAX_DECODE, Math.max(dm.widthPixels, dm.heightPixels) * 2);
        Bitmap fast = decodeModern(f, limit, true);
        return fast != null ? fast : decodeLegacy(f, limit);
    }

    private static Bitmap decodeModern(File f, int limit, boolean hardware) {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (decoder, info, src) -> {
                int w = info.getSize().getWidth();
                int h = info.getSize().getHeight();
                int largest = Math.max(w, h);
                if (largest > limit) {
                    float k = limit / (float) largest;
                    decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                }
                decoder.setAllocator(hardware ? ImageDecoder.ALLOCATOR_HARDWARE : ImageDecoder.ALLOCATOR_SOFTWARE);
                if (!hardware) {
                    decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                }
            });
        } catch (Throwable e) {
            return null;
        }
    }

    private Bitmap decodeLegacy(File f, int limit) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int largest = Math.max(bounds.outWidth, bounds.outHeight);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 1;
        while (largest / o.inSampleSize > limit) {
            o.inSampleSize *= 2;
        }
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    // ---- files ----

    private static File copy(Context app, String uri) throws java.io.IOException {
        File dir = new File(app.getCacheDir(), "cbz");
        dir.mkdirs();
        File f = new File(dir, Integer.toHexString(uri.hashCode()) + ".zip");
        if (f.exists() && f.length() > 0) {
            return f;
        }
        File tmp = new File(dir, f.getName() + ".part");
        try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(uri)); FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) {
                throw new java.io.IOException("no file");
            }
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
            }
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File o : old) {
                if (!o.equals(tmp) && !o.equals(f)) {
                    o.delete();
                }
            }
        }
        tmp.renameTo(f);
        return f;
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                delete(k);
            }
        }
        f.delete();
    }

    /** Human order: 2 before 10. Receives names already lowercase, with no regex or substrings per number. */
    private static int natural(String a, String b) {
        int i = 0;
        int j = 0;
        int na = a.length();
        int nb = b.length();
        while (i < na && j < nb) {
            char x = a.charAt(i);
            char y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int si = i;
                int sj = j;
                while (i < na && Character.isDigit(a.charAt(i))) {
                    i++;
                }
                while (j < nb && Character.isDigit(b.charAt(j))) {
                    j++;
                }
                // Strips leading zeros without building a substring or regex: "002" counts as "2".
                while (si < i - 1 && a.charAt(si) == '0') {
                    si++;
                }
                while (sj < j - 1 && b.charAt(sj) == '0') {
                    sj++;
                }
                int la = i - si;
                int lb = j - sj;
                if (la != lb) {
                    return la - lb;
                }
                for (int k = 0; k < la; k++) {
                    char ca = a.charAt(si + k);
                    char cb = b.charAt(sj + k);
                    if (ca != cb) {
                        return ca - cb;
                    }
                }
            } else {
                if (x != y) {
                    return x - y;
                }
                i++;
                j++;
            }
        }
        return na - nb;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics());
    }
}
