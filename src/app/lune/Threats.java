package app.lune;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Scam and virus sites: daily downloaded lists and addresses that imitate others with similar-looking letters. */
final class Threats {
    static final int LISTED = 1;
    static final int LOOKALIKE = 2;

    private static final String[] URLS = {
            "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-hosts-online.txt",
            "https://phishing.army/download/phishing_army_blocklist.txt"
    };
    private static final long MAX_AGE = 24L * 60 * 60 * 1000;
    private static final long RETRY = 60L * 60 * 1000;
    private static final int MAX_HOSTS = 1_000_000;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final CountDownLatch READY = new CountDownLatch(1);
    /** Sites the user chose to open despite the warning; valid until the app closes. */
    private static final Set<String> ALLOWED = ConcurrentHashMap.newKeySet();
    /** One list per source, only with each address's digest and sorted: the texts would take ten times more memory. */
    private static volatile long[][] HOSTS = new long[URLS.length][];
    private static volatile int size;
    private static long lastTry;
    private static boolean loaded;
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> BLOCK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private Threats() {
    }

    private static volatile SharedPreferences spCache;

    private static SharedPreferences prefs(Context context) {
        SharedPreferences sp = spCache;
        if (sp == null) {
            sp = context.getApplicationContext().getSharedPreferences("threats", Context.MODE_PRIVATE);
            spCache = sp;
        }
        return sp;
    }

    private static File file(Context context, int i) {
        return new File(context.getFilesDir(), "threats" + i + ".bin");
    }

    /** Reads what's already downloaded and updates if a day has passed. Off the main thread (preferences included). */
    static void refresh(Context context) {
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!Store.dangerSites(app)) {
                return;
            }
            if (!loaded) {
                loaded = true;
                for (int i = 0; i < URLS.length; i++) {
                    set(i, read(file(app, i)));
                }
                READY.countDown();
            }
            long now = System.currentTimeMillis();
            long age = now - prefs(app).getLong("updated", 0L);
            if ((age >= 0 && age < MAX_AGE) || (lastTry != 0 && now - lastTry < RETRY)) {
                return;
            }
            lastTry = now;
            boolean all = true;
            for (int i = 0; i < URLS.length; i++) {
                try {
                    long[] hosts = download(URLS[i]);
                    write(file(app, i), hosts);
                    set(i, hosts);
                } catch (IOException | RuntimeException e) {
                    all = false;
                }
            }
            if (all) {
                prefs(app).edit().putLong("updated", System.currentTimeMillis()).apply();
            }
        });
    }

    static int size() {
        return size;
    }

    static void allow(String url) {
        String host = hostOf(url);
        ALLOWED.add(host);
        // The host may already be decided in the cache: drops it so the next check sees the permission.
        BLOCK_CACHE.remove(host);
    }

    static void forget() {
        ALLOWED.clear();
        BLOCK_CACHE.clear();
    }

    /** Why the address is dangerous, or 0. */
    static int check(Context context, String url) {
        if (!Store.dangerSites(context)) {
            return 0;
        }
        return checkHost(context, hostOf(url));
    }

    /** Same as check(url), but with the host already extracted (avoids reopening the address on every navigation). */
    static int checkHost(Context context, String host) {
        if (host == null || host.isEmpty() || !Store.dangerSites(context)) {
            return 0;
        }
        String lower = host;
        boolean upper = false;
        for (int i = 0, n = lower.length(); i < n; i++) {
            char ch = lower.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                upper = true;
                break;
            }
        }
        if (upper) {
            lower = lower.toLowerCase(Locale.ROOT);
        }
        if (lower.endsWith(".")) {
            lower = lower.substring(0, lower.length() - 1);
        }
        if (lower.isEmpty() || ALLOWED.contains(lower)) {
            return 0;
        }
        return listed(lower) ? LISTED : lookalike(lower) ? LOOKALIKE : 0;
    }

    /** An item inside the page, without the warning: lists only. */
    static boolean blocks(Context context, String host) {
        if (host == null || size == 0 || !Store.dangerSites(context)) {
            return false;
        }
        // Cache keys are the lowercased host (or the host itself when it has no uppercase): a direct hit is
        // already the answer, so the common lowercase host skips the uppercase scan below. A miss (first
        // sighting, or an uppercase host) falls through to the scan and the same lookup by the lowered key.
        Boolean direct = BLOCK_CACHE.get(host);
        if (direct != null) {
            return direct;
        }
        boolean upper = false;
        for (int i = 0, n = host.length(); i < n; i++) {
            char ch = host.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                upper = true;
                break;
            }
        }
        String lower = upper ? host.toLowerCase(Locale.ROOT) : host;
        // One lookup for the whole decision: a host allowed by the person is also kept in the cache, as false.
        // Without uppercase the direct lookup above already asked for this very key, so there is no second one.
        if (upper) {
            Boolean hit = BLOCK_CACHE.get(lower);
            if (hit != null) {
                return hit;
            }
        }
        boolean res = !ALLOWED.contains(lower) && listed(lower);
        if (BLOCK_CACHE.size() > 4096) {
            BLOCK_CACHE.clear();
        }
        BLOCK_CACHE.put(lower, res);
        return res;
    }

    private static String hostOf(String url) {
        try {
            String host = Tab.host(url);
            return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static boolean listed(String host) {
        // Without waiting for the lists here: this check runs on every image/CSS/JS of the page and holding the network thread
        // for up to 400 ms delayed the whole load. Until the lists arrive, whatever is already in memory counts.
        if (size == 0) {
            return false;
        }
        long[][] lists = HOSTS;
        // Each domain and its suffixes, by position: no substring copied to hash them.
        int from = 0;
        while (true) {
            int dot = host.indexOf('.', from);
            if (dot <= from) {
                return false;
            }
            long h = hash(host, from);
            for (long[] list : lists) {
                if (list != null && Arrays.binarySearch(list, h) >= 0) {
                    return true;
                }
            }
            from = dot + 1;
        }
    }

    // ---- Lookalike letters ----

    /** Cyrillic and Greek letters that pass for Latin. */
    private static final String TWINS = "аеорсухіјѕһԁԛԝӏɡοανρτικυ";

    /** Mixes alphabets in a single name, or writes the whole name with letters that pass for Latin. */
    private static boolean lookalike(String host) {
        if (!host.contains("xn--")) {
            boolean ascii = true;
            for (int i = 0; i < host.length(); i++) {
                ascii &= host.charAt(i) < 128;
            }
            if (ascii) {
                return false;
            }
        }
        String shown = readable(host);
        // In .рф and similar, an all-Cyrillic name is expected.
        boolean localTld = shown.charAt(shown.length() - 1) >= 128;
        // Labels walked by position: split("\\.") compiled and allocated on every non-ASCII address.
        int n = shown.length();
        int from = 0;
        while (from < n) {
            int end = shown.indexOf('.', from);
            if (end < 0) {
                end = n;
            }
            boolean latin = false;
            boolean other = false;
            boolean twins = true;
            for (int i = from; i < end; i++) {
                char ch = shown.charAt(i);
                if (!Character.isLetter(ch)) {
                    continue;
                }
                Character.UnicodeScript script = Character.UnicodeScript.of(ch);
                if (script == Character.UnicodeScript.CYRILLIC || script == Character.UnicodeScript.GREEK) {
                    other = true;
                    twins &= TWINS.indexOf(ch) >= 0;
                } else if (script == Character.UnicodeScript.LATIN) {
                    latin = true;
                }
            }
            if (other && (latin || (twins && !localTld))) {
                return true;
            }
            from = end + 1;
        }
        return false;
    }

    /** The address with the letters it displays, instead of xn--. */
    static String readable(String host) {
        try {
            return java.net.IDN.toUnicode(host, java.net.IDN.ALLOW_UNASSIGNED);
        } catch (RuntimeException e) {
            return host;
        }
    }

    // ---- Lists ----

    private static synchronized void set(int i, long[] hosts) {
        if (hosts == null) {
            return;
        }
        BLOCK_CACHE.clear();
        long[][] next = HOSTS.clone();
        next[i] = hosts;
        int total = 0;
        for (long[] list : next) {
            total += list == null ? 0 : list.length;
        }
        size = total;
        HOSTS = next;
    }

    /** 64-bit FNV-1a. */
    private static long hash(String host) {
        return hash(host, 0);
    }

    /** FNV-1a from the position given to the end: same value as hashing the substring without copying it. */
    private static long hash(String host, int from) {
        long h = 0xcbf29ce484222325L;
        for (int i = from, n = host.length(); i < n; i++) {
            h = (h ^ host.charAt(i)) * 0x100000001b3L;
        }
        return h;
    }

    /** Same test as the old [a-z0-9_-]+(\\.[a-z0-9_-]+)+ full match, by position: no Matcher allocated per downloaded line. */
    private static boolean validListedHost(String h) {
        int n = h.length();
        if (n < 3) {
            return false;
        }
        boolean dot = false;
        int label = 0;
        for (int i = 0; i < n; i++) {
            char c = h.charAt(i);
            if (c == '.') {
                if (i == label) {
                    return false;
                }
                dot = true;
                label = i + 1;
            } else if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_')) {
                return false;
            }
        }
        return dot && label < n;
    }

    private static long[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "NeonBrowse");
        long[] out = new long[1 << 16];
        int n = 0;
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null && n < MAX_HOSTS) {
                    line = line.trim();
                    if (line.isEmpty() || line.charAt(0) == '#') {
                        continue;
                    }
                    String token = line.substring(line.lastIndexOf(' ') + 1);
                    String host = token;
                    for (int ci = 0; ci < token.length(); ci++) {
                        if (token.charAt(ci) >= 'A' && token.charAt(ci) <= 'Z') {
                            host = token.toLowerCase(Locale.ROOT);
                            break;
                        }
                    }
                    if (!validListedHost(host) || host.equals("0.0.0.0")) {
                        continue;
                    }
                    if (n == out.length) {
                        out = Arrays.copyOf(out, n * 2);
                    }
                    out[n++] = hash(host);
                }
            }
        } finally {
            c.disconnect();
        }
        if (n == 0) {
            throw new IOException("empty list");
        }
        out = Arrays.copyOf(out, n);
        Arrays.sort(out);
        return out;
    }

    private static void write(File f, long[] hosts) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 1 << 16))) {
            out.writeInt(hosts.length);
            for (long h : hosts) {
                out.writeLong(h);
            }
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("rename failed");
        }
    }

    private static long[] read(File f) {
        if (!f.exists()) {
            return null;
        }
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r")) {
            // Block read: much faster than one readLong() per domain.
            java.nio.MappedByteBuffer map = raf.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, raf.length());
            int n = map.getInt();
            if (n <= 0 || n > MAX_HOSTS || map.remaining() < (long) n * 8) {
                return null;
            }
            long[] out = new long[n];
            map.asLongBuffer().get(out);
            return out;
        } catch (IOException e) {
            return null;
        }
    }
}
