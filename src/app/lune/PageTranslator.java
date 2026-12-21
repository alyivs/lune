package app.lune;

import org.json.JSONArray;
import org.json.JSONTokener;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Asks Google Translate for the translation of a page's texts. The swap in the page is in TabScripts.TRANSLATE_JS. */
final class PageTranslator {
    private PageTranslator() {
    }

    /** Target language of the pages (Google Translate code). */
    static volatile String lang = "pt";

    static void clear() {
        synchronized (CACHE) {
            CACHE.clear();
            gen++;
            dirty = false;
        }
        if (disk != null) {
            disk.delete();
        }
    }

    private static final java.util.LinkedHashMap<String, String> CACHE = new java.util.LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
            return size() > 3000;
        }
    };

    private static volatile boolean warmed;

    /** Opens the connections before the first batch: the TLS handshake is what weighs the most at the start (once per process). */
    static void warm() {
        if (warmed) {
            return;
        }
        synchronized (PageTranslator.class) {
            if (warmed) {
                return;
            }
            warmed = true;
        }
        IO.execute(() -> {
            try {
                request(new JSONArray().put("."), "pt");
            } catch (Throwable ignored) {
            }
        });
    }

    private static volatile java.io.File disk;
    private static volatile boolean dirty;
    /** Changes on every clear(): an old save that wakes up later does not bring the deleted cache back. */
    private static volatile int gen;

    /** Turns on the disk cache: loads what was left from last time. */
    static void init(java.io.File dir) {
        final java.io.File target = new java.io.File(dir, "tr-cache.json");
        disk = target;
        IO.execute(() -> {
            try {
                if (!target.exists()) {
                    return;
                }
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = new java.io.FileInputStream(target)) {
                    byte[] ch = new byte[8192];
                    int n;
                    while ((n = in.read(ch)) > 0) {
                        b.write(ch, 0, n);
                    }
                }
                org.json.JSONObject o = new org.json.JSONObject(b.toString("UTF-8"));
                synchronized (CACHE) {
                    java.util.Iterator<String> it = o.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        if (!CACHE.containsKey(k)) {
                            CACHE.put(k, o.getString(k));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static void save() {
        if (disk == null) {
            return;
        }
        synchronized (CACHE) {
            if (dirty) {
                return;
            }
            dirty = true;
        }
        final int g = gen;
        IO.execute(() -> {
            try {
                Thread.sleep(4000);
                if (g != gen) {
                    return;
                }
                org.json.JSONObject o = new org.json.JSONObject();
                synchronized (CACHE) {
                    if (g != gen) {
                        return;
                    }
                    dirty = false;
                    for (java.util.Map.Entry<String, String> e : CACHE.entrySet()) {
                        o.put(e.getKey(), e.getValue());
                    }
                }
                java.io.File tmp = new java.io.File(disk.getPath() + ".tmp." + g);
                try (java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                    out.write(o.toString().getBytes(StandardCharsets.UTF_8));
                }
                if (g != gen) {
                    tmp.delete();
                    return;
                }
                if (!tmp.renameTo(disk)) {
                    tmp.delete();
                }
            } catch (Throwable ignored) {
                if (g == gen) {
                    dirty = false;
                }
            }
        });
    }

    static final ExecutorService IO = Executors.newFixedThreadPool(8);

    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[A-Za-z]{2,3}(-[A-Za-z]{2,4})?");

    private static String code(String c) {
        return c != null && CODE.matcher(c).matches() ? c : "pt";
    }

    /** Takes and returns a JSON list of texts; null if the translator did not answer. */
    static String translate(String textsJson) {
        return translate(textsJson, lang);
    }

    /** Same, for the requested language (two-letter code). */
    static String translate(String textsJson, String target) {
        try {
            JSONArray texts = new JSONArray(textsJson);
            if (texts.length() == 0) {
                return "[]";
            }
            // Text already translated does not go back to the network; repeats in the same batch go only once.
            String lang = code(target);
            int n = texts.length();
            String[] in = new String[n];
            for (int i = 0; i < n; i++) {
                in[i] = texts.getString(i);
            }
            String[] out = new String[n];
            java.util.LinkedHashMap<String, Integer> miss = new java.util.LinkedHashMap<>();
            java.util.ArrayList<String> missKeys = new java.util.ArrayList<>();
            JSONArray ask = new JSONArray();
            synchronized (CACHE) {
                for (int i = 0; i < n; i++) {
                    String t = in[i];
                    // Key built once per text: the same string is used for the cache lookup and for the later put.
                    String key = lang + "\u0000" + t;
                    String hit = CACHE.get(key);
                    if (hit != null) {
                        out[i] = hit;
                    } else if (!miss.containsKey(t)) {
                        miss.put(t, ask.length());
                        missKeys.add(key);
                        ask.put(t);
                    }
                }
            }
            JSONArray got = ask.length() == 0 ? new JSONArray() : batch(ask, target);
            if (got == null) {
                return null;
            }
            boolean added = false;
            synchronized (CACHE) {
                for (java.util.Map.Entry<String, Integer> e : miss.entrySet()) {
                    int slot = e.getValue();
                    String r = slot < got.length() ? got.optString(slot, "") : "";
                    if (!r.isEmpty()) {
                        CACHE.put(missKeys.get(slot), r);
                        added = true;
                    }
                }
            }
            if (added) {
                save();
            }
            JSONArray result = new JSONArray();
            for (int i = 0; i < n; i++) {
                if (out[i] != null) {
                    result.put(out[i]);
                } else {
                    Integer k = miss.get(in[i]);
                    result.put(k != null && k < got.length() ? got.optString(k, "") : "");
                }
            }
            return result.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** If the whole batch fails, tries the halves; the one that does not come stays in the original language. */
    private static JSONArray batch(JSONArray texts, String target) throws Exception {
        JSONArray direct = request(texts, target);
        if (direct != null) {
            return direct;
        }
        int n = texts.length();
        if (n <= 1) {
            return null;
        }
        int mid = n / 2;
        JSONArray left = new JSONArray();
        JSONArray right = new JSONArray();
        for (int i = 0; i < n; i++) {
            if (i < mid) {
                left.put(texts.getString(i));
            } else {
                right.put(texts.getString(i));
            }
        }
        JSONArray lr = batch(left, target);
        JSONArray rr = batch(right, target);
        if (lr == null && rr == null) {
            return null;
        }
        JSONArray merged = new JSONArray();
        for (int i = 0; i < mid; i++) {
            merged.put(lr != null && i < lr.length() ? lr.optString(i, "") : texts.getString(i));
        }
        for (int i = 0; i < n - mid; i++) {
            merged.put(rr != null && i < rr.length() ? rr.optString(i, "") : texts.getString(mid + i));
        }
        return merged;
    }

    private static JSONArray request(JSONArray texts, String target) {
        try {
            StringBuilder body = new StringBuilder();
            for (int i = 0; i < texts.length(); i++) {
                body.append(i == 0 ? "q=" : "&q=").append(java.net.URLEncoder.encode(texts.getString(i), "UTF-8"));
            }
            HttpURLConnection conn = (HttpURLConnection) new java.net.URL(
                    "https://translate.googleapis.com/translate_a/t?client=gtx&sl=auto&tl=" + code(target)).openConnection();
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            try (java.io.OutputStream out = conn.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                android.util.Log.w("neon-tr", "translator answered " + code + " for " + texts.length() + " texts");
                return null;
            }
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = conn.getInputStream()) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    bytes.write(chunk, 0, n);
                }
            }
            String raw = bytes.toString("UTF-8");
            Object parsed = new JSONTokener(raw).nextValue();
            JSONArray out = new JSONArray();
            if (parsed instanceof String) {
                out.put(parsed);
            } else if (parsed instanceof JSONArray) {
                JSONArray arr = (JSONArray) parsed;
                if (texts.length() == 1 && arr.length() == 2 && arr.opt(0) instanceof String && arr.opt(1) instanceof String) {
                    out.put(arr.getString(0));
                } else {
                    for (int i = 0; i < arr.length(); i++) {
                        Object item = arr.opt(i);
                        out.put(item instanceof JSONArray ? ((JSONArray) item).optString(0) : (item == null ? "" : String.valueOf(item)));
                    }
                }
            }
            return out;
        } catch (Exception e) {
            android.util.Log.w("neon-tr", "translator failed: " + e);
            return null;
        }
    }
}
