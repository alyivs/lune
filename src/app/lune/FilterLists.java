package app.lune;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Downloads, stores and turns on or off the filter lists that AdBlocker uses. */
final class FilterLists {
    interface Done {
        void onDone(int updated, int failed);
    }

    static final String[] NAMES = {"EasyList", "EasyPrivacy", "Peter Lowe", "AdGuard DNS", "StevenBlack hosts", "EasyList Portuguese", "Cookie notices"};
    static final String[] URLS = {
            "https://easylist.to/easylist/easylist.txt",
            "https://easylist.to/easylist/easyprivacy.txt",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            "https://easylist-downloads.adblockplus.org/easylistportuguese.txt",
            "https://secure.fanboy.co.nz/easylist-cookie.txt"
    };
    private static final boolean[] DEFAULT_ON = {true, true, true, false, false, true, false};
    /** Lists with "##" rules; in host lists, "#" is a comment. */
    private static final boolean[] COSMETIC = {true, true, false, false, false, true, true};

    private static final long MAX_AGE = 7L * 24 * 60 * 60 * 1000;
    private static final int MAX_BYTES = 24 * 1024 * 1024;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static Handler main;
    /** Files of each list already read (only the enabled ones): toggling a list recombines from here, without re-reading everything from disk. */
    private static final String[][] BLOCK_CACHE = new String[URLS.length][];
    private static final String[][] ALLOW_CACHE = new String[URLS.length][];
    private static final String[][] HIDE_CACHE = new String[URLS.length][];
    /** Last combination of lists already merged: toggling back reuses it without rebuilding millions of hosts. */
    private static final ExecutorService HOST_IO = Executors.newSingleThreadExecutor();
    private static volatile int mergedMask = -1;
    private static volatile Set<String> mergedBlock;
    private static volatile Set<String> mergedAllow;
    private static volatile int cosmeticMask = -1;
    private static volatile Cosmetic mergedCosmetic;

    private static synchronized Handler mainHandler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        return main;
    }

    private FilterLists() {
    }

    private static volatile SharedPreferences spCache;

    private static SharedPreferences prefs(Context context) {
        SharedPreferences sp = spCache;
        if (sp == null) {
            sp = context.getApplicationContext().getSharedPreferences("filter_lists", Context.MODE_PRIVATE);
            spCache = sp;
        }
        return sp;
    }

    /** Enabled lists as a bitmask, read from the preferences once per process instead of a getBoolean (and a fresh
     *  "on_"+i key) on every settings rebuild and every load. setEnabled updates it; Store.forget() drops it when
     *  MyDefault.restore() rewrites the preferences directly, so a restored default is never masked by the cache. */
    private static volatile int enabledCache = -1;
    private static final Object ENABLED_LOCK = new Object();

    static boolean enabled(Context context, int i) {
        int m = enabledCache;
        if (m >= 0) {
            return (m & (1 << i)) != 0;
        }
        synchronized (ENABLED_LOCK) {
            m = enabledCache;
            if (m < 0) {
                m = 0;
                SharedPreferences sp = prefs(context);
                for (int j = 0; j < URLS.length; j++) {
                    if (sp.getBoolean("on_" + j, DEFAULT_ON[j])) {
                        m |= 1 << j;
                    }
                }
                enabledCache = m;
            }
            return (m & (1 << i)) != 0;
        }
    }

    static void forgetEnabledCache() {
        synchronized (ENABLED_LOCK) {
            enabledCache = -1;
        }
    }

    static long lastUpdate(Context context) {
        return prefs(context).getLong("updated", 0L);
    }

    static boolean busy() {
        return BUSY.get();
    }

    static void setEnabled(Context context, int i, boolean on, Done done) {
        Context app = context.getApplicationContext();
        prefs(app).edit().putBoolean("on_" + i, on).apply();
        synchronized (ENABLED_LOCK) {
            int m = enabledCache;
            if (m >= 0) {
                enabledCache = on ? (m | (1 << i)) : (m & ~(1 << i));
            }
        }
        if (on && missing(app, i)) {
            update(app, done);
        } else {
            IO.execute(() -> {
                load(app);
                post(done, 0, 0);
            });
        }
    }

    static void init(Context context) {
        final Context app = context.getApplicationContext();
        // The check of the files on disk also runs off the main thread.
        IO.execute(() -> {
            load(app);
            boolean stale = System.currentTimeMillis() - lastUpdate(app) > MAX_AGE;
            for (int i = 0; i < URLS.length && !stale; i++) {
                stale = enabled(app, i) && missing(app, i);
            }
            if (stale) {
                update(app, null);
            }
        });
    }

    private static boolean missing(Context context, int i) {
        return !blockFile(context, i).exists() || (COSMETIC[i] && !hideFile(context, i).exists());
    }

    static void update(Context context, Done done) {
        Context app = context.getApplicationContext();
        if (!BUSY.compareAndSet(false, true)) {
            post(done, 0, 0);
            return;
        }
        IO.execute(() -> {
            int updated = 0;
            int failed = 0;
            try {
                for (int i = 0; i < URLS.length; i++) {
                    if (!enabled(app, i)) {
                        continue;
                    }
                    try {
                        download(app, i);
                        updated++;
                    } catch (IOException | RuntimeException e) {
                        failed++;
                    }
                }
                if (updated > 0) {
                    prefs(app).edit().putLong("updated", System.currentTimeMillis()).apply();
                }
                load(app);
            } finally {
                BUSY.set(false);
            }
            post(done, updated, failed);
        });
    }

    private static void post(Done done, int updated, int failed) {
        if (done != null) {
            mainHandler().post(() -> done.onDone(updated, failed));
        }
    }

    /** The lists directory, resolved once: every blockFile/hideFile call used to rebuild the File and stat it. */
    private static volatile File dirCache;

    private static File dir(Context context) {
        File d = dirCache;
        if (d == null) {
            d = new File(context.getFilesDir(), "adblock");
            if (!d.isDirectory()) {
                d.mkdirs();
            }
            dirCache = d;
        }
        return d;
    }

    private static File blockFile(Context context, int i) {
        return new File(dir(context), "list" + i + ".block");
    }

    private static File allowFile(Context context, int i) {
        return new File(dir(context), "list" + i + ".allow");
    }

    private static File hideFile(Context context, int i) {
        return new File(dir(context), "list" + i + ".hide");
    }

    private static synchronized void invalidateList(int i) {
        BLOCK_CACHE[i] = null;
        ALLOW_CACHE[i] = null;
        HIDE_CACHE[i] = null;
        mergedMask = -1;
        mergedBlock = null;
        mergedAllow = null;
        cosmeticMask = -1;
        mergedCosmetic = null;
    }

    /** Reads only the files not yet cached; disabled lists release their cache. Returns whether anything changed. */
    private static synchronized boolean ensureCaches(Context context, boolean[] on) {
        boolean changed = false;
        for (int i = 0; i < URLS.length; i++) {
            if (!on[i]) {
                if (BLOCK_CACHE[i] != null || ALLOW_CACHE[i] != null || HIDE_CACHE[i] != null) {
                    changed = true;
                }
                BLOCK_CACHE[i] = null;
                ALLOW_CACHE[i] = null;
                HIDE_CACHE[i] = null;
                continue;
            }
            if (BLOCK_CACHE[i] == null) {
                BLOCK_CACHE[i] = readArray(blockFile(context, i));
                changed = true;
            }
            if (ALLOW_CACHE[i] == null) {
                ALLOW_CACHE[i] = readArray(allowFile(context, i));
                changed = true;
            }
            if (COSMETIC[i] && HIDE_CACHE[i] == null) {
                HIDE_CACHE[i] = readArray(hideFile(context, i));
                changed = true;
            }
        }
        return changed;
    }

    private static void load(Context context) {
        boolean[] on = new boolean[URLS.length];
        int mask = 0;
        for (int i = 0; i < URLS.length; i++) {
            on[i] = enabled(context, i);
            if (on[i]) {
                mask |= 1 << i;
            }
        }
        if (ensureCaches(context, on)) {
            mergedMask = -1;
            mergedBlock = null;
            mergedAllow = null;
            cosmeticMask = -1;
            mergedCosmetic = null;
        }
        final boolean[] flags = on;
        final int m = mask;
        // Domains load alongside the visual rules, which take longer (fixed thread, without creating one per load).
        java.util.concurrent.Future<?> hosts = HOST_IO.submit(() -> loadHosts(context, flags, m));
        try {
            loadCosmetic(context, flags, m);
        } finally {
            try {
                hosts.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException ignored) {
            }
        }
    }

    private static void loadCosmetic(Context context, boolean[] on, int mask) {
        if (cosmeticMask == mask && mergedCosmetic != null) {
            AdBlocker.setCosmetic(mergedCosmetic);
            return;
        }
        long bytes = 0;
        for (int i = 0; i < URLS.length; i++) {
            if (COSMETIC[i] && on[i]) {
                // The cached lines already say how much there is to read: no stat per list just to size the table.
                String[] arr = HIDE_CACHE[i];
                bytes += arr != null ? (long) arr.length * 24 : hideFile(context, i).length();
            }
        }
        // Size already estimated: avoids rebuilding the table several times when reading large lists.
        Set<String> rules = new HashSet<>((int) Math.min(1 << 22, bytes / 24 + 16));
        for (int i = 0; i < URLS.length; i++) {
            if (!COSMETIC[i] || !on[i]) {
                continue;
            }
            String[] arr = HIDE_CACHE[i];
            if (arr != null) {
                for (String rule : arr) {
                    rules.add(rule);
                }
            }
        }
        Cosmetic cosmetic = new Cosmetic();
        for (String rule : rules) {
            cosmetic.add(rule);
        }
        Cosmetic finished = cosmetic.finish();
        mergedCosmetic = finished;
        cosmeticMask = mask;
        AdBlocker.setCosmetic(finished);
    }

    private static void loadHosts(Context context, boolean[] on, int mask) {
        if (mergedMask == mask && mergedBlock != null) {
            AdBlocker.setLists(mergedBlock, mergedAllow);
            return;
        }
        // The cached arrays already give the exact amount of lines to merge: sizing for it avoids rehashing the
        // whole set in the middle of the startup (the file-length guess fell short and forced one resize).
        long lines = 0;
        long allowLines = 0;
        for (int i = 0; i < URLS.length; i++) {
            if (on[i] && BLOCK_CACHE[i] != null) {
                lines += BLOCK_CACHE[i].length;
            }
            if (on[i] && ALLOW_CACHE[i] != null) {
                allowLines += ALLOW_CACHE[i].length;
            }
        }
        Set<String> block = new HashSet<>((int) Math.min(1 << 22, lines * 4 / 3 + 16));
        Set<String> allow = new HashSet<>((int) Math.min(1 << 22, allowLines * 4 / 3 + 16));
        for (int i = 0; i < URLS.length; i++) {
            if (!on[i]) {
                continue;
            }
            String[] b = BLOCK_CACHE[i];
            if (b != null) {
                for (String host : b) {
                    block.add(host);
                }
            }
            String[] a = ALLOW_CACHE[i];
            if (a != null) {
                for (String host : a) {
                    allow.add(host);
                }
            }
        }
        mergedBlock = block;
        mergedAllow = allow;
        mergedMask = mask;
        AdBlocker.setLists(block, allow);
    }

    private static String[] readArray(File f) {
        if (!f.exists()) {
            return new String[0];
        }
        int cap = (int) Math.min(1 << 20, Math.max(16L, f.length() / 20L));
        java.util.ArrayList<String> out = new java.util.ArrayList<>(cap);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty()) {
                    out.add(line);
                }
            }
        } catch (IOException ignored) {
        }
        return out.toArray(new String[0]);
    }

    private static void download(Context context, int i) throws IOException {
        Set<String> block;
        Set<String> allow;
        Set<String> hide;
        HttpURLConnection c = (HttpURLConnection) new URL(URLS[i]).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "NeonBrowse");
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            // Sizes start far from zero: these sets take hundreds of thousands of addresses and used to be
            // rehashed many times. The declared length estimates the line count (capped, so a lying or
            // huge header can't force a giant table); unknown length keeps the old starting sizes.
            long len = c.getContentLengthLong();
            block = new HashSet<>(capFor(len, 4096, 1 << 19));
            allow = new HashSet<>(capFor(len, 1024, 1 << 17));
            hide = new HashSet<>(capFor(len, 4096, 1 << 19));
            try (InputStream in = new LimitedStream(c.getInputStream(), MAX_BYTES);
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
                String line;
                while ((line = r.readLine()) != null) {
                    String rule = COSMETIC[i] ? Cosmetic.parse(line) : null;
                    if (rule != null) {
                        hide.add(rule);
                    }
                    // Exceptions like $document also apply to requests.
                    if (rule == null || rule.charAt(0) == '@') {
                        parseLine(line, block, allow);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        if (block.isEmpty() && hide.isEmpty()) {
            throw new IOException("empty list");
        }
        write(blockFile(context, i), block);
        write(allowFile(context, i), allow);
        write(hideFile(context, i), hide);
        invalidateList(i);
    }

    /** Starting capacity from the declared download length: about one line per 24 bytes, clamped. */
    private static int capFor(long len, int min, int max) {
        if (len <= 0) {
            return min;
        }
        long est = len / 24;
        if (est < min) {
            return min;
        }
        return (int) Math.min(max, est);
    }

    private static void write(File f, Set<String> set) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 1 << 16)) {
            for (String s : set) {
                w.write(s);
                w.write('\n');
            }
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("rename failed");
        }
    }

    static void parseLine(String raw, Set<String> block, Set<String> allow) {
        String line = raw.trim();
        if (line.isEmpty() || line.charAt(0) == '!' || line.charAt(0) == '#' || line.charAt(0) == '[') {
            return;
        }
        if (line.startsWith("@@||")) {
            String host = abpHost(line.substring(4), true);
            if (host != null) {
                allow.add(host);
            }
            return;
        }
        if (line.startsWith("||")) {
            String host = abpHost(line.substring(2), false);
            if (host != null) {
                block.add(host);
            }
            return;
        }
        int hash = line.indexOf('#');
        if (hash > 0 && !Character.isWhitespace(line.charAt(hash - 1))) {
            return;
        }
        if (hash >= 0) {
            line = line.substring(0, hash).trim();
        }
        if (line.indexOf('$') >= 0 || line.indexOf('/') >= 0) {
            return;
        }
        // No split("\\s+") per line: in host lists that compiled a regex on every address.
        int n = line.length();
        int sp = -1;
        for (int i = 0; i < n; i++) {
            if (isSpace(line.charAt(i))) {
                sp = i;
                break;
            }
        }
        if (sp < 0) {
            String host = lower(line);
            if (validHost(host)) {
                block.add(host);
            }
            return;
        }
        String first = line.substring(0, sp);
        if (!(first.equals("0.0.0.0") || first.equals("127.0.0.1") || first.equals("::") || first.equals("::1"))) {
            return;
        }
        int a = sp;
        while (a < n && isSpace(line.charAt(a))) {
            a++;
        }
        if (a >= n) {
            return;
        }
        int b = a;
        while (b < n && !isSpace(line.charAt(b))) {
            b++;
        }
        String host = lower(line.substring(a, b));
        if (validHost(host) && !host.equals("localhost") && !host.endsWith(".localdomain") && !host.equals("0.0.0.0")) {
            block.add(host);
        }
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f' || c == 0x0B;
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

    private static String abpHost(String rest, boolean exception) {
        int i = 0;
        int n = rest.length();
        while (i < n) {
            char ch = rest.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '-' || ch == '_') {
                i++;
            } else {
                break;
            }
        }
        if (i == 0 || i >= n || rest.charAt(i) != '^') {
            return null;
        }
        String tail = rest.substring(i + 1);
        if (tail.startsWith("|")) {
            tail = tail.substring(1);
        }
        if (!tail.isEmpty()) {
            if (tail.charAt(0) != '$') {
                return null;
            }
            if (exception ? onlyHiding(tail.substring(1)) : !simpleOptions(tail.substring(1))) {
                return null;
            }
        }
        String host = rest.substring(0, i);
        host = hasUpper(host) ? host.toLowerCase(Locale.ROOT) : host;
        return validHost(host) ? host : null;
    }

    /** Visual-only exceptions don't unblock the site's requests. */
    private static boolean onlyHiding(String opts) {
        if (opts.isEmpty()) {
            return false;
        }
        int n = opts.length();
        while (n > 0 && opts.charAt(n - 1) == ',') {
            n--;
        }
        if (n == 0) {
            return true;
        }
        int start = 0;
        while (true) {
            int comma = opts.indexOf(',', start);
            int end = comma < 0 ? n : comma;
            String o = opts.substring(start, end).trim().toLowerCase(Locale.ROOT);
            switch (o) {
                case "generichide":
                case "ghide":
                case "specifichide":
                case "shide":
                case "elemhide":
                case "ehide":
                    break;
                default:
                    return false;
            }
            if (comma < 0) {
                return true;
            }
            start = comma + 1;
        }
    }

    private static boolean simpleOptions(String opts) {
        if (opts.isEmpty()) {
            return false;
        }
        int n = opts.length();
        while (n > 0 && opts.charAt(n - 1) == ',') {
            n--;
        }
        if (n == 0) {
            return true;
        }
        int start = 0;
        while (true) {
            int comma = opts.indexOf(',', start);
            int end = comma < 0 ? n : comma;
            String opt = opts.substring(start, end).trim().toLowerCase(Locale.ROOT);
            switch (opt) {
                case "third-party":
                case "3p":
                case "important":
                case "all":
                case "script":
                case "image":
                case "subdocument":
                case "xmlhttprequest":
                case "media":
                case "object":
                case "other":
                case "ping":
                case "font":
                case "stylesheet":
                case "websocket":
                    break;
                default:
                    return false;
            }
            if (comma < 0) {
                return true;
            }
            start = comma + 1;
        }
    }

    private static boolean validHost(String h) {
        int n = h.length();
        if (n < 4 || n > 253 || h.charAt(0) == '.' || h.charAt(0) == '-' || h.charAt(n - 1) == '.' || h.indexOf('.') < 0) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            char ch = h.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '-' || ch == '_')) {
                return false;
            }
        }
        char last = h.charAt(n - 1);
        return last >= 'a' && last <= 'z';
    }

    private static final class LimitedStream extends java.io.FilterInputStream {
        private long left;

        LimitedStream(InputStream in, long max) {
            super(in);
            left = max;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) {
                throw new IOException("list too large");
            }
            int b = super.read();
            if (b >= 0) {
                left--;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) {
                throw new IOException("list too large");
            }
            int r = super.read(b, off, (int) Math.min(len, left));
            if (r > 0) {
                left -= r;
            }
            return r;
        }
    }
}
