package app.lune;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** What the address bar offers while typing: history from here and Google search suggestions. */
final class Suggest {
    interface Done {
        void on(List<String> phrases);
    }

    private static final ExecutorService IO = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Suggest() {
    }

    private static volatile int hayVer = -1;
    private static volatile String[] hayCache;
    private static final Object HIST_LOCK = new Object();
    /** One cached history search with the version and limit it was computed for. */
    private static final class HistHit {
        final int ver;
        final int max;
        final List<String[]> list;

        HistHit(int ver, int max, List<String[]> list) {
            this.ver = ver;
            this.max = max;
            this.list = list;
        }
    }

    /** Recent history searches: deleting a letter used to scan everything all over again. Keyed by the
     *  query alone (no concatenated key per keystroke); the version/limit ride along and are checked on hit. */
    private static final java.util.LinkedHashMap<String, HistHit> HIST_CACHE =
            new java.util.LinkedHashMap<String, HistHit>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, HistHit> eldest) {
                    return size() > 8;
                }
            };

    private static void putHay(String[] hay, int ver) {
        synchronized (HIST_LOCK) {
            hayCache = hay;
            hayVer = ver;
        }
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0B;
    }

    /** Pages already visited that contain all the typed words; without text, the most recent ones. */
    static List<String[]> history(Context c, String q, int max) {
        String query = q == null ? "" : q.trim();
        int ver = Store.historyVersion();
        synchronized (HIST_LOCK) {
            HistHit hit = HIST_CACHE.get(query);
            if (hit != null && hit.ver == ver && hit.max == max) {
                return new ArrayList<>(hit.list);
            }
        }
        List<String[]> out = new ArrayList<>();
        List<String[]> all = Store.history(c);
        if (query.isEmpty()) {
            // No text: the most recent ones, without carelessly lowercasing everything.
            for (String[] h : all) {
                out.add(h);
                if (out.size() >= max) {
                    break;
                }
            }
        } else {
            String[] hay = hayCache;
            int hv = hayVer;
            if (hay == null || hv != ver || hay.length != all.size()) {
                hay = new String[all.size()];
                for (int i = 0; i < hay.length; i++) {
                    String[] h = all.get(i);
                    hay[i] = (h[1] + " " + h[0]).toLowerCase(Locale.ROOT);
                }
                putHay(hay, ver);
            }
            String lowerQ = query.toLowerCase(Locale.ROOT);
            ArrayList<String> list = new ArrayList<>(4);
            int qn = lowerQ.length();
            int pos = 0;
            while (pos < qn) {
                while (pos < qn && isSpace(lowerQ.charAt(pos))) {
                    pos++;
                }
                if (pos >= qn) {
                    break;
                }
                int end = pos;
                while (end < qn && !isSpace(lowerQ.charAt(end))) {
                    end++;
                }
                list.add(lowerQ.substring(pos, end));
                pos = end;
            }
            String[] words = list.toArray(new String[0]);
            for (int i = 0; i < all.size(); i++) {
                String hayText = hay[i];
                boolean allMatch = true;
                for (String w : words) {
                    if (!w.isEmpty() && !hayText.contains(w)) {
                        allMatch = false;
                        break;
                    }
                }
                if (allMatch) {
                    out.add(all.get(i));
                    if (out.size() >= max) {
                        break;
                    }
                }
            }
        }
        synchronized (HIST_LOCK) {
            HIST_CACHE.put(query, new HistHit(ver, max, new ArrayList<>(out)));
        }
        return out;
    }

    private static final class WebHit {
        final List<String> list;
        final long at;

        WebHit(List<String> list, long at) {
            this.list = list;
            this.at = at;
        }
    }

    private static final Object WEB_LOCK = new Object();
    /** Sequence of the last requested search and the connection in progress: new text drops the old search. */
    private static int webGen;
    private static String webQuery = "";
    private static java.net.HttpURLConnection webConn;
    /** Recent suggestions: going back a letter and typing again doesn't repeat the network search. */
    private static final java.util.LinkedHashMap<String, WebHit> WEB_CACHE =
            new java.util.LinkedHashMap<String, WebHit>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, WebHit> eldest) {
                    return size() > 32;
                }
            };

    static void web(String q, Done cb) {
        long now = System.currentTimeMillis();
        final int myGen;
        synchronized (WEB_LOCK) {
            // New text cancels the previous search: doesn't let a stale response arrive or waste network.
            if (!q.equals(webQuery)) {
                webQuery = q;
                myGen = ++webGen;
                java.net.HttpURLConnection old = webConn;
                webConn = null;
                if (old != null) {
                    try {
                        old.disconnect();
                    } catch (RuntimeException ignored) {
                    }
                }
            } else {
                myGen = webGen;
            }
            WebHit hit = WEB_CACHE.get(q);
            if (hit != null && now - hit.at < 60000L) {
                List<String> copy = new ArrayList<>(hit.list);
                MAIN.post(() -> cb.on(copy));
                return;
            }
        }
        IO.execute(() -> {
            List<String> out = new ArrayList<>();
            HttpURLConnection conn = null;
            try {
                synchronized (WEB_LOCK) {
                    if (myGen != webGen) {
                        return;
                    }
                }
                conn = (HttpURLConnection) new URL("https://suggestqueries.google.com/complete/search?client=firefox&q=" + Uri.encode(q)).openConnection();
                conn.setConnectTimeout(1500);
                conn.setReadTimeout(1500);
                synchronized (WEB_LOCK) {
                    if (myGen != webGen) {
                        return;
                    }
                    webConn = conn;
                }
                try (InputStream in = conn.getInputStream()) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bo.write(buf, 0, n);
                    }
                    // Response: ["term", ["suggestion 1", "suggestion 2", ...], ...]
                    JSONArray list = new JSONArray(bo.toString("UTF-8")).getJSONArray(1);
                    for (int i = 0; i < list.length() && out.size() < 6; i++) {
                        out.add(list.getString(i));
                    }
                }
            } catch (Exception ignored) {
            } finally {
                synchronized (WEB_LOCK) {
                    if (webConn == conn) {
                        webConn = null;
                    }
                }
                if (conn != null) {
                    conn.disconnect();
                }
            }
            if (!out.isEmpty()) {
                synchronized (WEB_LOCK) {
                    WEB_CACHE.put(q, new WebHit(new ArrayList<>(out), System.currentTimeMillis()));
                }
            }
            boolean current;
            synchronized (WEB_LOCK) {
                current = myGen == webGen;
            }
            if (current) {
                MAIN.post(() -> cb.on(out));
            }
        });
    }
}
