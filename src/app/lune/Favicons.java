package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Site icons: memory, then disk, and finally the network (DuckDuckGo). */
final class Favicons {
    /** Sized in memory: 4 MB of icons is plenty and it doesn't grow with big icons. */
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };
    private static final java.util.concurrent.atomic.AtomicInteger VER = new java.util.concurrent.atomic.AtomicInteger();

    static int version() {
        return VER.get();
    }

    /** Drops the in-memory icons on low memory: disk/network refill them when needed. */
    static void trim() {
        MEM.evictAll();
        synchronized (DATA_URI) {
            DATA_URI.clear();
        }
        // Same low-memory moment: the reader's parsed articles are derived data (reopening parses again).
        Reader.trim();
    }
    private static final Set<String> MISS = ConcurrentHashMap.newKeySet();
    /** Hosts that failed: capped so it doesn't grow for the app's whole lifetime; when full it starts trying again. */
    private static void markMiss(String host) {
        if (MISS.size() > 1024) {
            MISS.clear();
        }
        MISS.add(host);
    }
    private static final ExecutorService IO = Executors.newFixedThreadPool(5);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Favicons() {
    }

    /** Largest side kept when decoding an icon: views show at most ~40dp, so 96px already oversamples; a site favicon
     *  can be 512px+ and decoding it whole only evicts the memory cache sooner. Disk keeps the original bytes. */
    private static final int ICON_MAX = 96;

    private static Bitmap decodeIconFile(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int largest = Math.max(o.outWidth, o.outHeight);
        if (largest <= 0) {
            return null;
        }
        o.inJustDecodeBounds = false;
        int sample = 1;
        while (largest / (sample * 2) > ICON_MAX) {
            sample *= 2;
        }
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private static Bitmap decodeIconBytes(byte[] raw) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        int largest = Math.max(o.outWidth, o.outHeight);
        if (largest <= 0) {
            return null;
        }
        o.inJustDecodeBounds = false;
        int sample = 1;
        while (largest / (sample * 2) > ICON_MAX) {
            sample *= 2;
        }
        o.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
    }

    /** Puts the site icon into the image; when it appears, calls shown. No icon, nothing changes. */
    /** The icon, if it's already in memory (without fetching anything). */
    static Bitmap peek(String host) {
        return MEM.get(host);
    }

    /** Base64 of the icons already shown on the home page: a small LRU (doesn't grow for the app's whole lifetime). */
    private static final java.util.Map<String, String> DATA_URI = new java.util.LinkedHashMap<String, String>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
            return size() > 64;
        }
    };

    /** In-memory icon as data:image/png;base64 so the home page opens without network; null if there isn't one yet. */
    static String dataUri(String host) {
        if (host == null || host.isEmpty()) {
            return null;
        }
        String hit;
        synchronized (DATA_URI) {
            hit = DATA_URI.get(host);
        }
        if (hit != null) {
            return hit;
        }
        Bitmap b = MEM.get(host);
        if (b == null) {
            return null;
        }
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            if (b.compress(Bitmap.CompressFormat.PNG, 100, bo)) {
                String uri = "data:image/png;base64," + android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
                synchronized (DATA_URI) {
                    DATA_URI.put(host, uri);
                }
                return uri;
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Those waiting for the same icon: one fetch per host, not one per image that asked at the same time. */
    private static final Object PENDING_LOCK = new Object();
    private static final java.util.Map<String, java.util.List<Waiter>> PENDING = new java.util.HashMap<>();

    private static final class Waiter {
        /** Weak: a recycled row waiting for a slow fetch is not kept alive by the icon request. */
        final java.lang.ref.WeakReference<ImageView> view;
        final Runnable shown;

        Waiter(ImageView view, Runnable shown) {
            this.view = new java.lang.ref.WeakReference<>(view);
            this.shown = shown;
        }
    }

    static void into(Context c, String host, ImageView v, Runnable shown) {
        if (host == null || host.isEmpty()) {
            return;
        }
        v.setTag(host);
        Bitmap hit = MEM.get(host);
        boolean start = false;
        if (hit == null) {
            synchronized (PENDING_LOCK) {
                hit = MEM.get(host);
                if (hit == null) {
                    if (MISS.contains(host)) {
                        return;
                    }
                    java.util.List<Waiter> list = PENDING.get(host);
                    if (list == null) {
                        list = new java.util.ArrayList<>(2);
                        PENDING.put(host, list);
                        start = true;
                    }
                    list.add(new Waiter(v, shown));
                }
            }
        }
        if (hit != null) {
            apply(v, hit);
            shown.run();
            return;
        }
        if (!start) {
            return;
        }
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            File f = new File(favDir(app), host + ".png");
            Bitmap bm;
            synchronized (PENDING_LOCK) {
                bm = MEM.get(host);
            }
            if (bm == null) {
                bm = f.exists() ? decodeIconFile(f) : null;
                if (bm == null) {
                    bm = fetch(host, f);
                }
            }
            java.util.List<Waiter> waiters;
            synchronized (PENDING_LOCK) {
                Bitmap cur = MEM.get(host);
                if (cur != null) {
                    bm = cur;
                    waiters = PENDING.remove(host);
                } else if (bm == null) {
                    markMiss(host);
                    PENDING.remove(host);
                    return;
                } else {
                    MEM.put(host, bm);
                    VER.incrementAndGet();
                    waiters = PENDING.remove(host);
                }
            }
            if (waiters == null || waiters.isEmpty()) {
                return;
            }
            Bitmap got = bm;
            MAIN.post(() -> {
                for (Waiter one : waiters) {
                    ImageView iv = one.view.get();
                    if (iv != null && host.equals(iv.getTag())) {
                        apply(iv, got);
                        one.shown.run();
                    }
                }
            });
        });
    }

    /** Sets the icon and shows the view only when something actually changes (avoids a new drawable and a redraw per rebind). */
    private static void apply(ImageView v, Bitmap b) {
        android.graphics.drawable.Drawable d = v.getDrawable();
        if (!(d instanceof android.graphics.drawable.BitmapDrawable)
                || ((android.graphics.drawable.BitmapDrawable) d).getBitmap() != b) {
            v.setImageBitmap(b);
        }
        if (v.getVisibility() != android.view.View.VISIBLE) {
            v.setVisibility(android.view.View.VISIBLE);
        }
    }

    /** DuckDuckGo by the address, then by the main domain and, lastly, the site itself. */
    private static Bitmap fetch(String host, File f) {
        // The WebView may have delivered the icon while the fetch was starting: in that case it doesn't hit the network.
        Bitmap cur = MEM.get(host);
        if (cur != null) {
            return cur;
        }
        Bitmap b = fetchFrom("https://icons.duckduckgo.com/ip3/" + host + ".ico", f);
        String main = AdBlocker.site(host);
        if (b == null && MEM.get(host) == null && !main.equals(host)) {
            b = fetchFrom("https://icons.duckduckgo.com/ip3/" + main + ".ico", f);
        }
        if (b != null) {
            return b;
        }
        if (MEM.get(host) != null) {
            return MEM.get(host);
        }
        return fetchFrom("https://" + host + "/favicon.ico", f);
    }

    private static Bitmap fetchFrom(String address, File f) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(address).openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            byte[] raw;
            try (InputStream in = conn.getInputStream()) {
                raw = readAll(in);
            }
            Bitmap bm = decodeIconBytes(raw);
            if (bm == null) {
                return null;
            }
            // Keeps the original bytes instead of re-encoding PNG to disk: faster and less garbage for the GC.
            File d = f.getParentFile();
            d.mkdirs();
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(raw);
            }
            prune(d);
            return bm;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** Reads the whole icon (a few KB) with a bigger buffer. */
    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(4096);
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) {
            bo.write(buf, 0, n);
        }
        return bo.toByteArray();
    }

    private static volatile File favDir;

    /** Disk cache bounds: icons beyond this are the oldest hosts and can be fetched again if ever needed. */
    private static final long DISK_MAX_BYTES = 24L * 1024 * 1024;
    private static final int DISK_MAX_FILES = 3000;
    private static final java.util.concurrent.atomic.AtomicInteger DISK_WRITES = new java.util.concurrent.atomic.AtomicInteger();

    /** Every so often (on the icon IO threads) trims the oldest files when the icon folder grows past the limit. */
    private static void prune(File dir) {
        if (dir == null || (DISK_WRITES.incrementAndGet() & 63) != 0) {
            return;
        }
        try {
            File[] list = dir.listFiles();
            if (list == null) {
                return;
            }
            long total = 0;
            for (File f : list) {
                total += f.length();
            }
            if (total <= DISK_MAX_BYTES && list.length <= DISK_MAX_FILES) {
                return;
            }
            java.util.Arrays.sort(list, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            long target = (DISK_MAX_BYTES * 3) / 4;
            int count = list.length;
            for (File f : list) {
                if (total <= target && count <= DISK_MAX_FILES) {
                    break;
                }
                long len = f.length();
                if (f.delete()) {
                    total -= len;
                    count--;
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static File favDir(Context c) {
        File d = favDir;
        if (d == null) {
            d = new File(c.getApplicationContext().getCacheDir(), "fav");
            favDir = d;
        }
        return d;
    }

    /** From disk (no network); null if it doesn't exist yet. */
    static Bitmap load(Context c, String host) {
        if (host == null || host.isEmpty()) {
            return null;
        }
        Bitmap b = MEM.get(host);
        if (b != null) {
            return b;
        }
        File f = new File(favDir(c), host + ".png");
        b = f.exists() ? decodeIconFile(f) : null;
        if (b != null) {
            synchronized (PENDING_LOCK) {
                Bitmap cur = MEM.get(host);
                if (cur != null) {
                    return cur;
                }
                MEM.put(host, b);
                VER.incrementAndGet();
            }
        }
        return b;
    }

    /** Stores the icon the WebView itself already downloaded when opening the page: it shows up right away and doesn't need to hit the network again. */
    static void store(Context c, String host, Bitmap bm) {
        if (host == null || host.isEmpty() || bm == null) {
            return;
        }
        java.util.List<Waiter> waiters;
        synchronized (PENDING_LOCK) {
            if (MEM.get(host) != null) {
                return;
            }
            MEM.put(host, bm);
            MISS.remove(host);
            VER.incrementAndGet();
            waiters = PENDING.remove(host);
        }
        synchronized (DATA_URI) {
            DATA_URI.remove(host);
        }
        if (waiters != null && !waiters.isEmpty()) {
            final Bitmap got = bm;
            MAIN.post(() -> {
                for (Waiter one : waiters) {
                    ImageView v = one.view.get();
                    if (v != null && host.equals(v.getTag())) {
                        apply(v, got);
                        one.shown.run();
                    }
                }
            });
        }
        final Context app = c.getApplicationContext();
        final Bitmap icon = bm;
        IO.execute(() -> {
            try {
                File f = new File(favDir(app), host + ".png");
                if (!f.exists()) {
                    File d = f.getParentFile();
                    if (d != null) {
                        d.mkdirs();
                    }
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                        icon.compress(Bitmap.CompressFormat.PNG, 100, out);
                    }
                    prune(f.getParentFile());
                }
            } catch (Exception ignored) {
            }
        });
    }

    /** Warms into memory the icons already on disk (startup favorites), without touching the network. */
    static void prefetch(Context c, java.util.Collection<String> hosts) {
        if (hosts == null || hosts.isEmpty()) {
            return;
        }
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            for (String host : hosts) {
                if (host == null || host.isEmpty() || MEM.get(host) != null) {
                    continue;
                }
                load(app, host);
            }
        });
    }

    private static final Set<String> FLY = ConcurrentHashMap.newKeySet();

    /** Fetches the missing icon (disk/memory first) and calls done when it's at hand. */
    static void ensure(Context c, String host, Runnable done) {
        if (host == null || host.isEmpty() || MISS.contains(host)) {
            return;
        }
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            Bitmap bm = load(app, host);
            if (bm == null) {
                if (!FLY.add(host)) {
                    return;
                }
                try {
                    synchronized (PENDING_LOCK) {
                        bm = MEM.get(host);
                    }
                    if (bm == null) {
                        bm = fetch(host, new File(favDir(app), host + ".png"));
                    }
                } finally {
                    FLY.remove(host);
                }
                if (bm == null) {
                    markMiss(host);
                    return;
                }
                synchronized (PENDING_LOCK) {
                    if (MEM.get(host) == null) {
                        MEM.put(host, bm);
                        VER.incrementAndGet();
                    }
                }
            }
            MAIN.post(done);
        });
    }
}
