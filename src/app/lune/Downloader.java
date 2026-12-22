package app.lune;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.webkit.CookieManager;
import android.webkit.URLUtil;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Its own downloader: saves to the Download folder with progress in the notification; DownloadService keeps the app alive. */
final class Downloader {
    static final String CHANNEL = "downloads";
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
    private static final AtomicInteger IDS = new AtomicInteger(100);
    private static final AtomicInteger ACTIVE = new AtomicInteger();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Downloader() {
    }

    /** A download in the manager's list. state: 0 downloading, 1 done, 2 didn't work out. */
    static final class Item {
        final int id;
        String name;
        String mime = "";
        String uri = "";
        long total;
        volatile long done;
        volatile int state;
        String note = "";
        long time = System.currentTimeMillis();
        volatile boolean cancel;
        // The original request, to retry what didn't work out (only valid in this session).
        String src;
        String wanted;
        Map<String, String> hdr;
        String ua;
        String ref;
        /** Bytes per second right now. */
        volatile long speed;
        /** Partial (still pending) file of a paused download or one waiting for another attempt. */
        String part;
        volatile boolean pauseReq;
        volatile boolean paused1;
        volatile boolean insist;
        /** The server doesn't accept simultaneous pieces: downloads on a single connection. */
        volatile boolean single;
        int tries;
        /** Subfolder inside Download (one site per folder, for bulk images); "" is Download itself. */
        String folder = "";
        /** Custom folder for this download (Danbooru's); empty uses the app's general folder. */
        String tree = "";
        /** Thumbnail the library shows while downloading. */
        String thumb;

        Item(int id, String name) {
            this.id = id;
            this.name = name == null ? "" : name;
        }
    }

    private static final java.util.ArrayList<Item> ITEMS = new java.util.ArrayList<>();
    private static boolean loaded;
    /** Notified (on the main screen) when the list or progress changes; the manager uses this to redraw itself. */
    static volatile Runnable listener;
    /** Second listener: the download notice on screen. */
    static volatile Runnable watcher;
    private static volatile boolean paused;

    static boolean paused() {
        return paused;
    }

    /** Holds all the ones downloading (the connection stays open; if the site gets tired of waiting, it drops and you can retry). */
    static void pauseAll() {
        paused = true;
        changed();
    }

    /** Try again non-stop, until it downloads; only the user turns it off. */
    static volatile boolean insisting;

    /** Holds only this download: what already arrived stays, and resuming picks up where it stopped. */
    static void pause(Item it) {
        if (it.state == 0) {
            it.pauseReq = true;
        }
    }

    static void resume(Context context, Item item) {
        if (item.state != 2 || !item.paused1 || item.src == null) {
            return;
        }
        Context c = context.getApplicationContext();
        channel(c);
        if (ACTIVE.getAndIncrement() == 0) {
            c.startForegroundService(new Intent(c, DownloadService.class));
        }
        item.paused1 = false;
        item.pauseReq = false;
        item.cancel = false;
        item.state = 0;
        item.note = "";
        java.util.List<String> urls = Pinterest.candidates(item.src);
        String ref = urls.size() > 1 || Pinterest.isImage(item.src) ? Pinterest.REFERER : item.ref;
        changed();
        submit(c, item, urls, item.name, item.hdr, item.ua, ref);
    }

    static synchronized void cancel(int id) {
        for (Item it : ITEMS) {
            if (it.id == id) {
                it.cancel = true;
            }
        }
    }

    static void resumeAll() {
        paused = false;
        changed();
    }

    /** Downloads again the ones that didn't work out. */
    static void retryFailed(Context c) {
        java.util.List<Item> bad = new java.util.ArrayList<>();
        synchronized (Downloader.class) {
            for (Item it : ITEMS) {
                if (it.state == 2 && it.src != null && !it.paused1) {
                    bad.add(it);
                }
            }
            ITEMS.removeAll(bad);
        }
        for (Item it : bad) {
            start(c, it.src, it.wanted, it.hdr, it.ua, it.ref, it.folder, it.tree);
        }
        changed();
    }

    private static synchronized void load(Context c) {
        if (loaded) {
            return;
        }
        loaded = true;
        for (String line : Store.dl(c).split("\n")) {
            String[] a = line.split("\t", -1);
            if (a.length < 8) {
                continue;
            }
            try {
                Item it = new Item(Integer.parseInt(a[0]), a[1]);
                it.mime = a[2];
                it.uri = a[3];
                it.total = Long.parseLong(a[4]);
                it.state = Integer.parseInt(a[5]);
                it.time = Long.parseLong(a[6]);
                it.note = a[7];
                if (a.length >= 14) {
                    it.part = a[9].isEmpty() ? null : a[9];
                    it.src = a[10].isEmpty() ? null : a[10];
                    it.wanted = a[11].isEmpty() ? null : a[11];
                    it.ua = a[12].isEmpty() ? null : a[12];
                    it.ref = a[13].isEmpty() ? null : a[13];
                }
                if (a.length >= 16) {
                    it.folder = a[14];
                    it.tree = a[15];
                }
                it.done = it.state == 1 ? it.total : 0;
                if (it.state != 1 && it.part != null && it.src != null) {
                    // The app closed in the middle: what arrived is kept and you can resume from where it stopped.
                    try {
                        it.done = Long.parseLong(a[8]);
                    } catch (NumberFormatException ignored) {
                    }
                    it.state = 2;
                    it.paused1 = true;
                    it.note = "paused";
                } else if (it.state == 0) {
                    it.state = 2;
                    it.note = "interrupted";
                }
                ITEMS.add(it);
                IDS.accumulateAndGet(it.id, Math::max);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    /** Saving the list on a single thread, in request order: the UI doesn't build or save the 80 items. */
    private static final ExecutorService SAVE_IO = Executors.newSingleThreadExecutor();

    private static void save(Context c) {
        final Context app = c.getApplicationContext();
        SAVE_IO.execute(() -> {
            // Only the ≤80 references are copied under the lock (one arraycopy); the lines are serialized outside
            // it, with no String[16] per item or second join pass. Download threads never held this lock while
            // mutating an item, so the old field-by-field snapshot was not atomic against them either; the final
            // save from endOne runs after the finishing thread has set the last state, as before.
            final java.util.ArrayList<Item> snap;
            synchronized (Downloader.class) {
                snap = new java.util.ArrayList<>(ITEMS.subList(0, Math.min(80, ITEMS.size())));
            }
            StringBuilder sb = new StringBuilder();
            for (Item it : snap) {
                sb.append(it.id).append('\t').append(clean(it.name)).append('\t').append(clean(it.mime)).append('\t')
                        .append(clean(it.uri)).append('\t').append(it.total).append('\t').append(it.state).append('\t')
                        .append(it.time).append('\t').append(clean(it.note)).append('\t').append(it.done).append('\t')
                        .append(clean(it.part)).append('\t').append(clean(it.src)).append('\t').append(clean(it.wanted))
                        .append('\t').append(clean(it.ua)).append('\t').append(clean(it.ref)).append('\t')
                        .append(clean(it.folder)).append('\t').append(clean(it.tree)).append('\n');
            }
            Store.dl(app, sb.toString());
        });
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }

    /** From newest to oldest. */
    static synchronized java.util.List<Item> items(Context c) {
        load(c);
        return new java.util.ArrayList<>(ITEMS);
    }

    static synchronized int running() {
        int n = 0;
        for (Item it : ITEMS) {
            if (it.state == 0) {
                n++;
            }
        }
        return n;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean PENDING = new java.util.concurrent.atomic.AtomicBoolean();
    private static volatile long lastTick;

    /** Notifies whoever draws the list. With hundreds of downloads, it batches notices: at most about four per second. */
    private static void changed() {
        if (!PENDING.compareAndSet(false, true)) {
            return;
        }
        long wait = Math.max(0, 250 - (android.os.SystemClock.elapsedRealtime() - lastTick));
        MAIN.postDelayed(() -> {
            PENDING.set(false);
            lastTick = android.os.SystemClock.elapsedRealtime();
            Runnable l = listener;
            if (l != null) {
                l.run();
            }
            Runnable w = watcher;
            if (w != null) {
                w.run();
            }
        }, wait);
    }

    private static final java.util.concurrent.atomic.AtomicBoolean SAVING = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.ScheduledExecutorService SAVE_TIMER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "b2-dl-save");
                t.setDaemon(true);
                return t;
            });

    /** Saves the list right away, but only once every couple seconds, with the timer and snapshot off the UI thread. */
    private static void saveSoon(Context c) {
        if (SAVING.compareAndSet(false, true)) {
            final Context app = c.getApplicationContext();
            SAVE_TIMER.schedule(() -> {
                SAVING.set(false);
                save(app);
            }, 2000, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /** How many finished without their own notice, during a large batch. */
    private static final AtomicInteger QUIET = new AtomicInteger();

    /** Removes from the list (and, if asked, deletes the file). A download in progress is cancelled. */
    static void remove(Context c, Item it, boolean deleteFile) {
        synchronized (Downloader.class) {
            if (it.state == 0) {
                it.cancel = true;
                return;
            }
            ITEMS.remove(it);
        }
        dropPart(c, it);
        if (deleteFile && !it.uri.isEmpty()) {
            DownloadFolder.delete(c, Uri.parse(it.uri));
        }
        save(c);
        changed();
    }

    private static void dropPart(Context c, Item it) {
        if (it.part != null) {
            DownloadFolder.delete(c, Uri.parse(it.part));
            it.part = null;
        }
    }

    static void clearFinished(Context c) {
        java.util.List<Item> gone = new java.util.ArrayList<>();
        synchronized (Downloader.class) {
            for (java.util.Iterator<Item> i = ITEMS.iterator(); i.hasNext(); ) {
                Item it = i.next();
                if (it.state != 0) {
                    gone.add(it);
                    i.remove();
                }
            }
        }
        for (Item it : gone) {
            dropPart(c, it);
        }
        save(c);
        changed();
    }

    static int active() {
        return ACTIVE.get();
    }

    /** One download ended: when the last one stops, saves the list right away and releases the service. */
    private static void endOne(Context c) {
        if (ACTIVE.decrementAndGet() == 0) {
            save(c);
            c.stopService(new Intent(c, DownloadService.class));
        }
    }

    /** The channel is created only once: before, it was a request to the system on every download start. */
    private static volatile boolean channelReady;

    static void channel(Context c) {
        if (channelReady) {
            return;
        }
        synchronized (Downloader.class) {
            if (channelReady) {
                return;
            }
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "little downloads", NotificationManager.IMPORTANCE_LOW));
            channelReady = true;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, String> THUMBS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The image the page shows for the file that will be requested next. */
    static void thumb(String fileUrl, String thumb) {
        if (fileUrl != null && thumb != null) {
            if (THUMBS.size() > 256) {
                THUMBS.clear();
            }
            THUMBS.put(fileUrl, thumb);
        }
    }

    /** Sites that Cloudflare blocks when the client claims to be Chrome without being it: then the Android default identity goes. */
    private static final java.util.Set<String> PLAIN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static boolean plain(String url) {
        String h = Tab.host(url);
        return PLAIN.contains(h) || h.equals("donmai.us") || h.endsWith(".donmai.us");
    }

    /** Backoff waits run on this timer, not on a download-pool thread: with six threads, a few sleeping retries
     *  (or insisting downloads waiting forever) would leave nothing to download the rest with. */
    private static final java.util.concurrent.ScheduledExecutorService RETRY =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "b2-dl-retry");
                t.setDaemon(true);
                return t;
            });

    /** Runs one download; while run() says the network dropped, waits out the backoff here and runs it again
     *  from where it stopped, instead of holding a pool thread through the wait. */
    private static void submit(Context c, Item item, java.util.List<String> urls, String wanted,
                               Map<String, String> headers, String ua, String ref) {
        POOL.execute(() -> {
            boolean again = false;
            try {
                again = run(c, item.id, urls, wanted, headers, ua, ref, item);
            } finally {
                if (again) {
                    long wait = Math.min(30000L, 800L * Math.max(1, item.tries));
                    RETRY.schedule(() -> submit(c, item, urls, wanted, headers, ua, ref), wait, java.util.concurrent.TimeUnit.MILLISECONDS);
                } else {
                    endOne(c);
                }
            }
        });
    }

    static void start(Context context, String url, String name, Map<String, String> headers, String ua, String referer) {
        start(context, url, name, headers, ua, referer, "", "");
    }

    static void start(Context context, String url, String name, Map<String, String> headers, String ua, String referer, String folder) {
        start(context, url, name, headers, ua, referer, folder, "");
    }

    /** folder: subfolder inside the chosen folder; tree: custom download folder (Danbooru has its own). */
    static void start(Context context, String url, String name, Map<String, String> headers, String ua, String referer, String folder, String tree) {
        Context c = context.getApplicationContext();
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            MAIN.post(() -> android.widget.Toast.makeText(c, "I don't know how to do that kind of download ✧", android.widget.Toast.LENGTH_SHORT).show());
            return;
        }
        channel(c);
        if (ACTIVE.getAndIncrement() == 0) {
            c.startForegroundService(new Intent(c, DownloadService.class));
        }
        // Loads first: new numbers need to be above the stored ones, otherwise the notice count picks up the whole list.
        load(c);
        int id = IDS.incrementAndGet();
        // Pinterest images: tries the original and falls back to smaller sizes.
        java.util.List<String> urls = Pinterest.candidates(url);
        String file = (name == null || name.isEmpty()) && Pinterest.isImage(url) ? Pinterest.randomName() : name;
        String ref = urls.size() > 1 || Pinterest.isImage(url) ? Pinterest.REFERER : referer;
        Item item = new Item(id, file == null || file.isEmpty() ? URLUtil.guessFileName(urls.get(0), null, null) : file);
        item.src = url;
        item.folder = folder == null ? "" : folder;
        item.tree = tree == null ? "" : tree;
        // Pinterest with its own folder: goes straight into it, without the subfolder named after the site.
        String pins = Store.pinterestTree(c);
        if (item.tree.isEmpty() && !pins.isEmpty() && (Pinterest.isImage(url) || Pinterest.isSite(Tab.host(url))
                || (referer != null && Pinterest.isSite(Tab.host(referer))))) {
            item.tree = pins;
            int slash = item.folder.indexOf('/');
            if (slash > 0 && item.folder.substring(0, slash).contains("pinterest")) {
                item.folder = item.folder.substring(slash + 1);
            }
        }
        item.thumb = THUMBS.remove(url);
        item.wanted = name;
        item.hdr = headers;
        item.ua = ua;
        item.ref = referer;
        synchronized (Downloader.class) {
            ITEMS.add(0, item);
        }
        changed();
        submit(c, item, urls, file, headers, ua, ref);
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, int[]> GALLERIES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final ExecutorService PAGES = Executors.newFixedThreadPool(4);

    private static final java.util.concurrent.atomic.AtomicLong GALLERIES_VER = new java.util.concurrent.atomic.AtomicLong();
    private static volatile String galleriesCache;
    private static volatile long galleriesCachedVer = -1;

    private static void galleriesPut(String id, int[] v) {
        GALLERIES.put(id, v);
        GALLERIES_VER.incrementAndGet();
    }

    /** Progress of each nhentai gallery, by id. The page polls this every 700 ms: rebuild the JSON only after a change. */
    static String galleries() {
        long ver = GALLERIES_VER.get();
        String hit = galleriesCache;
        if (hit != null && galleriesCachedVer == ver) {
            return hit;
        }
        synchronized (Downloader.class) {
            ver = GALLERIES_VER.get();
            hit = galleriesCache;
            if (hit != null && galleriesCachedVer == ver) {
                return hit;
            }
            org.json.JSONObject o = new org.json.JSONObject();
            try {
                for (Map.Entry<String, int[]> e : GALLERIES.entrySet()) {
                    int[] v = e.getValue();
                    // Same format as neonbrowse: [state (1 downloading, 3 done, 4 failed), pages done, total, part from 0 to 1000].
                    o.put(e.getKey(), new org.json.JSONArray().put(v[0]).put(v[1]).put(v[2]).put(v[0] == 3 ? 1000 : v[2] > 0 ? 1000 * v[1] / v[2] : 0));
                }
            } catch (org.json.JSONException ignored) {
            }
            String out = o.toString();
            galleriesCache = out;
            galleriesCachedVer = ver;
            return out;
        }
    }

    /** Downloads the pages of an nhentai gallery, four at a time, and writes the .cbz in order. */
    static void gallery(Context context, String json, String ua) {
        Context c = context.getApplicationContext();
        org.json.JSONObject g;
        org.json.JSONArray pages;
        org.json.JSONArray servers;
        String id;
        try {
            g = new org.json.JSONObject(json);
            pages = g.getJSONArray("pages");
            servers = g.getJSONArray("servers");
            id = g.optString("id");
            if (pages.length() == 0 || servers.length() == 0) {
                return;
            }
        } catch (org.json.JSONException e) {
            return;
        }
        final String gid = id;
        final String comic = g.optString("comic", "");
        channel(c);
        if (ACTIVE.getAndIncrement() == 0) {
            c.startForegroundService(new Intent(c, DownloadService.class));
        }
        load(c);
        int nid = IDS.incrementAndGet();
        Item item = new Item(nid, NhentaiSite.fileName(Store.nhName(c), g.optString("title"), id));
        item.mime = "application/vnd.comicbook+zip";
        synchronized (Downloader.class) {
            ITEMS.add(0, item);
        }
        galleriesPut(gid, new int[]{1, 0, pages.length()});
        changed();
        POOL.execute(() -> {
            try {
                galleryRun(c, item, gid, pages, servers, comic, ua);
            } finally {
                endOne(c);
            }
        });
    }

    private static byte[] galleryPage(org.json.JSONArray servers, int i, String path, String ua, Item item) throws java.io.IOException {
        java.io.IOException failure = new java.io.IOException("no response");
        for (int attempt = 0; attempt < 5; attempt++) {
            if (item.cancel) {
                throw new java.io.IOException("cancelled");
            }
            HttpURLConnection conn = null;
            boolean consumed = false;
            try {
                conn = open(servers.optString((i + 1 + attempt) % servers.length()) + "/" + path, null, ua, "https://nhentai.net/");
                int code = conn.getResponseCode();
                if (code / 100 == 2) {
                    byte[] data;
                    try (InputStream in = new java.io.BufferedInputStream(conn.getInputStream(), 1 << 16)) {
                        data = in.readAllBytes();
                    }
                    consumed = true;
                    // An error page (Cloudflare HTML) isn't an image: tries the other server.
                    if (data.length > 0 && data[0] != '<') {
                        return data;
                    }
                    failure = new java.io.IOException("not an image");
                } else {
                    failure = new java.io.IOException("HTTP " + code);
                }
            } catch (java.io.IOException e) {
                failure = e;
            } finally {
                // Fully read: returns the connection to the pool (keep-alive) instead of closing the socket.
                if (conn != null && !consumed) {
                    conn.disconnect();
                }
            }
            if (attempt < 4) {
                try {
                    Thread.sleep(800L * (attempt + 1));
                } catch (InterruptedException e) {
                    throw new java.io.IOException("interrupted");
                }
            }
        }
        throw failure;
    }

    private static void galleryRun(Context c, Item item, String gid, org.json.JSONArray pages, org.json.JSONArray servers, String comic, String ua) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        Uri uri = null;
        java.util.ArrayDeque<java.util.concurrent.Future<byte[]>> window = new java.util.ArrayDeque<>();
        try {
            uri = DownloadFolder.create(c, item.name, item.mime, "");
            if (uri == null) {
                throw new java.io.IOException("no folder");
            }
            int n = pages.length();
            String[] paths = new String[n];
            int digits = Math.max(3, String.valueOf(n).length());
            long started = System.currentTimeMillis();
            long last = 0;
            long got = 0;
            int asked = 0;
            try (OutputStream raw = c.getContentResolver().openOutputStream(uri);
                 java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(raw, 1 << 16))) {
                for (int i = 0; i < n; i++) {
                    while (asked < n && asked < i + 4) {
                        int page = asked++;
                        String path = pages.optString(page);
                        paths[page] = path;
                        window.add(PAGES.submit(() -> galleryPage(servers, page, path, ua, item)));
                    }
                    byte[] data;
                    try {
                        data = window.poll().get();
                    } catch (java.util.concurrent.ExecutionException e) {
                        throw e.getCause() instanceof java.io.IOException ? (java.io.IOException) e.getCause() : new java.io.IOException(e.getCause());
                    } catch (InterruptedException e) {
                        throw new java.io.IOException("interrupted");
                    }
                    while (paused && !item.cancel) {
                        Thread.sleep(250);
                    }
                    if (item.cancel) {
                        throw new java.io.IOException("cancelled");
                    }
                    String path = paths[i];
                    String num = Integer.toString(i + 1);
                    StringBuilder name = new StringBuilder(digits + path.length());
                    for (int z = num.length(); z < digits; z++) {
                        name.append('0');
                    }
                    name.append(num).append(path, path.lastIndexOf('.'), path.length());
                    java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry(name.toString());
                    // The image already comes compressed: stored as is.
                    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                    crc.update(data);
                    entry.setMethod(java.util.zip.ZipEntry.STORED);
                    entry.setSize(data.length);
                    entry.setCompressedSize(data.length);
                    entry.setCrc(crc.getValue());
                    zip.putNextEntry(entry);
                    zip.write(data);
                    zip.closeEntry();
                    got += data.length;
                    item.done = got;
                    item.total = got * n / (i + 1);
                    galleriesPut(gid, new int[]{1, i + 1, n});
                    long now = System.currentTimeMillis();
                    if (now - last > 350) {
                        last = now;
                        long speed = got * 1000 / Math.max(1, now - started);
                        Notification runningNote = DownloadNote.running(c, item, speed, started);
                        if (runningNote != null) {
                            nm.notify(item.id, runningNote);
                        }
                        changed();
                    }
                }
                if (!comic.isEmpty()) {
                    zip.putNextEntry(new java.util.zip.ZipEntry("ComicInfo.xml"));
                    zip.write(comic.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            DownloadFolder.publish(c, uri);
            item.uri = uri.toString();
            item.total = got;
            item.done = got;
            item.time = System.currentTimeMillis();
            item.state = 1;
            galleriesPut(gid, new int[]{3, n, n});
            saveSoon(c);
            changed();
            nm.notify(item.id, DownloadNote.done(c, item, uri, item.mime));
        } catch (Exception e) {
            if (uri != null) {
                DownloadFolder.delete(c, uri);
            }
            galleriesPut(gid, new int[]{4, 0, pages.length()});
            item.state = 2;
            item.note = e.getMessage() == null ? "no reason" : e.getMessage();
            item.time = System.currentTimeMillis();
            saveSoon(c);
            changed();
            if (item.cancel) {
                nm.cancel(item.id);
            } else {
                nm.notify(item.id, DownloadNote.failed(c, item, item.note));
            }
        } finally {
            for (java.util.concurrent.Future<byte[]> f : window) {
                f.cancel(true);
            }
        }
    }

    private static Notification.Builder note(Context c, String title) {
        return new Notification.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title);
    }

    private static HttpURLConnection open(String url, Map<String, String> headers, String ua, String referer) throws java.io.IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(60000);
        boolean plain = plain(url);
        if (!plain) {
            conn.setRequestProperty("User-Agent", ua == null ? "Mozilla/5.0" : ua);
        }
        String cookie = CookieManager.getInstance().getCookie(url);
        if (cookie != null) {
            conn.setRequestProperty("Cookie", cookie);
        }
        if (referer != null) {
            conn.setRequestProperty("Referer", referer);
        }
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                String k = e.getKey().toLowerCase(java.util.Locale.ROOT);
                if (plain && (k.equals("user-agent") || k.startsWith("sec-"))) {
                    continue;
                }
                conn.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        return conn;
    }

    /** The server said no for good (404, 403…): retrying won't help. */
    private static boolean hopeless(Exception e) {
        String m = e.getMessage();
        return m != null && m.startsWith("HTTP 4") && !m.equals("HTTP 408") && !m.equals("HTTP 429");
    }

    private static final class Paused extends java.io.IOException {
    }

    /** The server refused a piece. */
    private static final class PartRefused extends java.io.IOException {
    }

    /** Large files come in simultaneous pieces, written in order so resuming by size still works. */
    private static final int PART = 2 * 1024 * 1024;
    private static final long PARALLEL_MIN = 4L * 1024 * 1024;
    private static final int PARTS_ALONE = 8;
    private static final int PARTS_SHARED = 3;
    private static final ExecutorService PARTS = Executors.newFixedThreadPool(8);

    private static boolean startsAt(String contentRange, long from) {
        return contentRange != null && contentRange.startsWith("bytes " + from + "-");
    }

    /**
     * Downloads the rest of the file over several connections. False if the server refused before the first piece:
     * nothing was written and the original connection stays open.
     */
    private static boolean inParts(Item item, HttpURLConnection original, OutputStream out, long start, long total, Map<String, String> headers,
                                   String ua, String referer, Runnable report) throws java.io.IOException {
        String url = original.getURL().toString();
        long written = start;
        long next = start;
        java.util.concurrent.atomic.AtomicLong received = new java.util.concurrent.atomic.AtomicLong();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.ArrayDeque<java.util.concurrent.Future<byte[]>> window = new java.util.ArrayDeque<>();
        long mark = System.nanoTime();
        long markBytes = 0;
        // running() scans ITEMS under the global lock; it only matters when the window refills, so recompute it
        // on the first pass and after each written piece instead of on every 250 ms poll timeout.
        int most = -1;
        try {
            while (written < total) {
                if (most < 0) {
                    most = running() > 1 ? PARTS_SHARED : PARTS_ALONE;
                }
                while (next < total && window.size() < most) {
                    long from = next;
                    int size = (int) Math.min(PART, total - from);
                    window.add(PARTS.submit(() -> part(item, url, from, size, received, stop, headers, ua, referer)));
                    next += size;
                }
                byte[] data = null;
                try {
                    data = window.peek().get(250, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.TimeoutException ignored) {
                }
                if (item.cancel) {
                    throw new java.io.IOException("cancelled");
                }
                if (item.pauseReq) {
                    throw new Paused();
                }
                while (paused && !item.cancel && !item.pauseReq) {
                    Thread.sleep(250);
                }
                if (data != null) {
                    window.remove();
                    out.write(data);
                    if (written == start) {
                        original.disconnect();
                    }
                    written += data.length;
                    item.done = written;
                    most = -1;
                }
                long now = System.nanoTime();
                if (now - mark > 500_000_000L) {
                    long all = received.get();
                    long rate = Math.max(0, all - markBytes) * 1_000_000_000L / (now - mark);
                    item.speed = item.speed == 0 ? rate : (item.speed * 2 + rate) / 3;
                    mark = now;
                    markBytes = all;
                    report.run();
                }
            }
            return true;
        } catch (java.util.concurrent.ExecutionException e) {
            // Refusal or out of memory: goes on with a single connection. Network drop: tries again the same way.
            if (e.getCause() instanceof PartRefused || e.getCause() instanceof Error) {
                item.single = true;
                if (written == start) {
                    return false;
                }
            }
            throw new java.io.IOException("chunk failed", e);
        } catch (InterruptedException e) {
            throw new java.io.IOException("interrupted", e);
        } finally {
            stop.set(true);
            for (java.util.concurrent.Future<byte[]> f : window) {
                f.cancel(false);
            }
            item.done = written;
        }
    }

    private static byte[] part(Item item, String url, long from, int size, java.util.concurrent.atomic.AtomicLong received,
                               java.util.concurrent.atomic.AtomicBoolean stop, Map<String, String> headers, String ua, String referer) throws java.io.IOException {
        byte[] data = new byte[size];
        Map<String, String> hdr = new java.util.HashMap<>();
        if (headers != null) {
            hdr.putAll(headers);
        }
        hdr.put("Range", "bytes=" + from + "-" + (from + size - 1));
        for (int attempt = 0; ; attempt++) {
            int at = 0;
            HttpURLConnection c = null;
            try {
                c = open(url, hdr, ua, referer);
                if (c.getResponseCode() != 206 || !startsAt(c.getHeaderField("Content-Range"), from)) {
                    throw new PartRefused();
                }
                try (InputStream in = c.getInputStream()) {
                    while (at < size) {
                        int n = stop.get() ? -1 : in.read(data, at, size - at);
                        if (n < 0) {
                            throw new java.io.IOException("incomplete");
                        }
                        at += n;
                        received.addAndGet(n);
                    }
                    // Reading to the end returns the connection for the next piece.
                    in.read();
                }
                return data;
            } catch (java.io.IOException | RuntimeException e) {
                received.addAndGet(-at);
                if (c != null) {
                    c.disconnect();
                }
                if (e instanceof PartRefused) {
                    throw e;
                }
                if (stop.get() || attempt >= 2) {
                    throw e;
                }
                try {
                    Thread.sleep(400L << attempt);
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    /** Downloads. Returns true when the network failed in the middle and it's worth trying again, continuing from where it stopped. */
    private static boolean run(Context c, int id, java.util.List<String> urls, String wanted, Map<String, String> headers, String ua, String referer, Item item) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        String url = urls.get(0);
        String shown = wanted == null || wanted.isEmpty() ? URLUtil.guessFileName(url, null, null) : wanted;
        Uri uri = item.part == null ? null : Uri.parse(item.part);
        long done = uri == null ? 0 : item.done;
        HttpURLConnection conn = null;
        boolean keepAlive = false;
        InputStream in = null;
        try {
            // Cancelled or paused while still waiting in the queue: no connection or file is created.
            if (item.cancel) {
                throw new java.io.IOException("cancelled");
            }
            if (item.pauseReq) {
                throw new Paused();
            }
            Map<String, String> hdr = headers;
            if (done > 0) {
                hdr = new java.util.HashMap<>();
                if (headers != null) {
                    hdr.putAll(headers);
                }
                hdr.put("Range", "bytes=" + done + "-");
            }
            java.io.IOException failure = null;
            for (String candidate : urls) {
                HttpURLConnection t = null;
                try {
                    t = open(candidate, hdr, ua, referer);
                    int code = t.getResponseCode();
                    if ((code == 403 || code == 503) && !plain(candidate) && "challenge".equalsIgnoreCase(t.getHeaderField("Cf-Mitigated"))) {
                        PLAIN.add(Tab.host(candidate));
                        t.disconnect();
                        t = open(candidate, hdr, ua, referer);
                        code = t.getResponseCode();
                    }
                    String type = t.getContentType();
                    if (code / 100 == 2 && (urls.size() == 1 || (type != null && type.startsWith("image/")))) {
                        conn = t;
                        url = candidate;
                        break;
                    }
                    failure = new java.io.IOException("HTTP " + code);
                } catch (java.io.IOException e) {
                    failure = e;
                }
                if (t != null && conn != t) {
                    t.disconnect();
                }
            }
            if (conn == null) {
                throw failure != null ? failure : new java.io.IOException("no response");
            }
            // A server that ignores the resume request sends everything again: starts from zero.
            if (done > 0 && conn.getResponseCode() != 206) {
                done = 0;
            }
            String mime = conn.getContentType() == null ? "application/octet-stream" : conn.getContentType().split(";")[0].trim();
            if (wanted == null || wanted.isEmpty()) {
                shown = URLUtil.guessFileName(url, conn.getHeaderField("Content-Disposition"), mime);
            } else if (wanted.lastIndexOf('.') < 0) {
                String ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
                shown = ext == null ? wanted : wanted + "." + ext;
            }
            long total = conn.getContentLengthLong();
            if (done > 0 && total > 0) {
                total += done;
            }
            item.name = shown;
            item.mime = mime;
            item.total = total;
            changed();
            ContentValues cv = new ContentValues();
            if (uri == null) {
                uri = DownloadFolder.create(c, shown, mime, item.folder, item.tree);
                if (uri == null) {
                    throw new java.io.IOException("no folder");
                }
            }
            item.part = uri.toString();
            saveSoon(c);
            long last = 0;
            long started = System.currentTimeMillis();
            long lastT = started;
            long lastDone = done;
            long speed = 0;
            try (OutputStream out = new java.io.BufferedOutputStream(c.getContentResolver().openOutputStream(uri, done > 0 ? "wa" : "w"), 1 << 16)) {
                in = conn.getInputStream();
                boolean ranges = conn.getResponseCode() == 206 || "bytes".equalsIgnoreCase(conn.getHeaderField("Accept-Ranges"));
                if (!item.single && ranges && urls.size() == 1 && total > 0 && total - done >= PARALLEL_MIN) {
                    Map<String, String> base = headers;
                    final long began = started;
                    if (inParts(item, conn, out, done, total, base, ua, referer, () -> {
                        Notification runningNote = DownloadNote.running(c, item, item.speed, began);
                        if (runningNote != null) {
                            nm.notify(id, runningNote);
                        }
                        changed();
                    })) {
                        done = item.done;
                        in = InputStream.nullInputStream();
                    }
                }
                byte[] buf = new byte[1 << 17];
                int r;
                while ((r = in.read(buf)) > 0) {
                    if (paused && !item.cancel && !item.pauseReq) {
                        Notification runningNote = DownloadNote.running(c, item, 0, started);
                        if (runningNote != null) {
                            nm.notify(id, runningNote);
                        }
                        while (paused && !item.cancel && !item.pauseReq) {
                            Thread.sleep(250);
                        }
                        lastT = System.currentTimeMillis();
                        lastDone = done;
                        speed = 0;
                        last = 0;
                    }
                    if (item.cancel) {
                        throw new java.io.IOException("cancelled");
                    }
                    out.write(buf, 0, r);
                    done += r;
                    item.done = done;
                    if (item.pauseReq) {
                        throw new Paused();
                    }
                    long now = System.currentTimeMillis();
                    if (now - last > 350) {
                        last = now;
                        // Speed: simple moving average between one notification and the next.
                        long dt = Math.max(1, now - lastT);
                        long inst = (done - lastDone) * 1000 / dt;
                        speed = speed == 0 ? inst : (speed * 6 + inst * 4) / 10;
                        item.speed = speed;
                        saveSoon(c);
                        lastT = now;
                        lastDone = done;
                        Notification runningNote = DownloadNote.running(c, item, speed, started);
                        if (runningNote != null) {
                            nm.notify(id, runningNote);
                        }
                        changed();
                    }
                }
            }
            // Finished reading: closing the stream returns the connection to the pool (keep-alive) instead of dropping the socket.
            try {
                if (in != null) {
                    in.close();
                }
            } catch (java.io.IOException ignored) {
                if (conn != null) {
                    conn.disconnect();
                    conn = null;
                }
            }
            keepAlive = conn != null;
            DownloadFolder.publish(c, uri);
            Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            item.uri = uri.toString();
            item.part = null;
            item.speed = 0;
            item.tries = 0;
            item.done = item.total > 0 ? item.total : done;
            item.total = item.done;
            item.time = System.currentTimeMillis();
            item.state = 1;
            saveSoon(c);
            changed();
            // In a big batch, no one notification per file: the progress one goes away and only one comes, at the end.
            if (running() > 4 || QUIET.get() > 0) {
                QUIET.incrementAndGet();
                nm.cancel(id);
                if (running() <= 1) {
                    int n = QUIET.getAndSet(0);
                    nm.notify(id, DownloadNote.batch(c, n));
                }
            } else {
                nm.notify(id, DownloadNote.done(c, item, uri, mime));
            }
            return false;
        } catch (Paused e) {
            // Paused: what arrived stays stored, the file remains pending.
            item.state = 2;
            item.paused1 = true;
            item.pauseReq = false;
            item.speed = 0;
            item.note = "paused";
            saveSoon(c);
            changed();
            nm.cancel(id);
            return false;
        } catch (Exception e) {
            if (!item.cancel && !hopeless(e) && (item.insist || insisting || ++item.tries <= 4)) {
                // The network failed: submit() waits out the backoff off the pool and runs this again,
                // continuing from where it stopped; a cancel/pause during the wait is picked up at run()'s top.
                item.note = "trying again…";
                item.speed = 0;
                changed();
                return true;
            }
            if (uri != null) {
                DownloadFolder.delete(c, uri);
            }
            item.part = null;
            item.speed = 0;
            item.state = 2;
            item.note = e.getMessage() == null ? "no reason" : e.getMessage();
            item.time = System.currentTimeMillis();
            saveSoon(c);
            changed();
            if (item.cancel || running() > 4 || QUIET.get() > 0) {
                nm.cancel(id);
                if (!item.cancel) {
                    QUIET.incrementAndGet();
                }
                if (running() <= 1 && QUIET.get() > 0) {
                    int n = QUIET.getAndSet(0);
                    nm.notify(id, DownloadNote.batch(c, n));
                }
            } else {
                nm.notify(id, DownloadNote.failed(c, item, item.note));
            }
            return false;
        } finally {
            if (conn != null && !keepAlive) {
                conn.disconnect();
            }
        }
    }
}
