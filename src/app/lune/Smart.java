package app.lune;

import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Automatic helpers: each one has a switch in Settings (Navigation, "Smart"). */
final class Smart {
    static final String CLIP = "smart_clip";
    static final String REUSE = "smart_reuse";
    static final String CALC = "smart_calc";

    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern BARE = Pattern.compile("(?:www\\.)?(?:[a-zA-Z0-9-]+\\.)+([a-zA-Z]{2,24})(?::\\d+)?(?:[/?#]\\S*)?");
    private static final java.util.Set<String> FILES = new java.util.HashSet<>(java.util.Arrays.asList(
            "txt", "jpg", "jpeg", "png", "gif", "webp", "pdf", "zip", "rar", "mp3", "mp4", "mkv", "doc", "docx", "xls", "xlsx", "apk", "js", "java", "py", "json", "xml", "md", "csv", "log", "sh", "c", "h", "so", "dex", "jar"));
    private static String lastClip = "";

    private Smart() {
    }

    /** Read on every keystroke: stays in memory and follows the writes made here. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> ON_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static boolean on(Context c, String key) {
        Boolean hit = ON_CACHE.get(key);
        if (hit != null) {
            return hit;
        }
        boolean on = Store.prefs(c).getBoolean(key, true);
        ON_CACHE.put(key, on);
        return on;
    }

    static void set(Context c, String key, boolean on) {
        ON_CACHE.put(key, on);
        Store.prefs(c).edit().putBoolean(key, on).apply();
    }

    // ---- Copied link ----

    /** The link that is copied right now (without marking it as offered), or null. For the offer inside the address bar. */
    static String peekClip(Context c, String currentUrl) {
        try {
            String link = clipLink(c);
            if (link == null) {
                return null;
            }
            return norm(link).equals(norm(currentUrl)) ? null : link;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The link in the clipboard text: the first address with scheme, or the whole text when it is only a bare address. */
    private static String clipLink(Context c) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            return null;
        }
        // A single read of the clip: each of these calls is a round trip to the system service and this runs on every keystroke.
        android.content.ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return null;
        }
        CharSequence text = clip.getItemAt(0).coerceToText(c);
        if (text == null) {
            return null;
        }
        String s = text.toString();
        // The expression only matches where the scheme is: most copied texts never reach the matcher.
        if (s.contains("http://") || s.contains("https://")) {
            Matcher m = URL.matcher(s);
            if (m.find()) {
                return m.group();
            }
        }
        String bare = s.trim();
        // The bare-address expression takes no whitespace at all.
        if (bare.isEmpty() || hasSpace(bare)) {
            return null;
        }
        Matcher b = BARE.matcher(bare);
        if (!b.matches() || FILES.contains(b.group(1).toLowerCase(Locale.ROOT))) {
            return null;
        }
        return "https://" + bare;
    }

    private static boolean hasSpace(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char ch = s.charAt(i);
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\f' || ch == 0x0B) {
                return true;
            }
        }
        return false;
    }

    /** What to do with a copied link: 0 open it right away, 1 just notify (pill), 2 nothing, 3 only offer it when tapping the address bar. Anyone who only had the old key keeps what they chose. */
    static int clipMode(Context c) {
        int v = Store.num(c, "clipmode", -1);
        return v >= 0 && v <= 3 ? v : (on(c, CLIP) ? 1 : 2);
    }

    static void setClipMode(Context c, int mode) {
        Store.setNum(c, "clipmode", mode);
        set(c, CLIP, mode != 2);
    }

    /** Where the pill shows: 0 at the bottom, 1 at the top (default). */
    static int clipPos(Context c) {
        return Store.num(c, "clippos", 1) == 1 ? 1 : 0;
    }

    /** How long the pill stays: 0 four seconds (default), 1 seven, 2 fifteen, 3 until tapped. */
    static int clipStay(Context c) {
        return Math.max(0, Math.min(3, Store.num(c, "clipstay", 0)));
    }

    /** A link on the clipboard that was not offered yet, or null. Needs window focus on Android 10+. */
    static String freshClip(Context c, String currentUrl) {
        try {
            String link = clipLink(c);
            if (link == null || link.equals(lastClip)) {
                return null;
            }
            lastClip = link;
            return norm(link).equals(norm(currentUrl)) ? null : link;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- Same page already open ----

    /** Address already normalized: the "already open" check compares every tab again on every keystroke. */
    private static final android.util.LruCache<String, String> NORM_CACHE = new android.util.LruCache<>(64);

    /** Address without scheme, "www.", fragment and trailing slash, for comparing pages. */
    static String norm(String url) {
        if (url == null) {
            return "";
        }
        String hit = NORM_CACHE.get(url);
        if (hit != null) {
            return hit;
        }
        String out = normalize(url);
        NORM_CACHE.put(url, out);
        return out;
    }

    private static String normalize(String url) {
        String u = url.trim().toLowerCase(Locale.ROOT);
        int hash = u.indexOf('#');
        if (hash >= 0) {
            u = u.substring(0, hash);
        }
        int p = u.indexOf("://");
        if (p > 0) {
            boolean ok = true;
            for (int k = 0; k < p; k++) {
                char ch = u.charAt(k);
                if (ch < 'a' || ch > 'z') {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                u = u.substring(p + 3);
            }
        }
        u = Tab.noWww(u);
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }

    /** Index of another tab (same privacy kind) showing exactly the typed address, or -1. */
    static int openTab(List<Tab> tabs, Tab active, String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.isEmpty() || t.indexOf(' ') >= 0 || !t.contains(".") || false) {
            return -1;
        }
        String want = norm(t);
        for (int i = 0; i < tabs.size(); i++) {
            Tab o = tabs.get(i);
            if (o != active && !o.isHome() && o.incognito == active.incognito && norm(o.url).equals(want)) {
                return i;
            }
        }
        return -1;
    }

    // ---- Calculator ----

    /** Result of an arithmetic expression typed in the address bar, or null when it is not one. */
    static String calc(String query) {
        String raw = query.trim();
        // The expression needs at least a digit and an operator: typing text/addresses stops here without copying it.
        boolean hasDigit = false;
        boolean hasOp = false;
        for (int i = 0, n = raw.length(); i < n; i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                hasDigit = true;
            } else if (c == '+' || c == '-' || c == '*' || c == '/' || c == '%' || c == '^'
                    || c == 'x' || c == 'X' || c == '×' || c == '÷') {
                hasOp = true;
            }
        }
        if (!hasDigit || !hasOp) {
            return null;
        }
        // Normalization and validation in the same pass over the kept chars (spaces produce none):
        // the flags below are exactly the ones the separate scan over the built string computed.
        StringBuilder sb = new StringBuilder(raw.length());
        boolean digit = false;
        boolean op = false;
        boolean digitAfter = false;
        for (int i = 0, n = raw.length(); i < n; i++) {
            char c = raw.charAt(i);
            if (c == ' ') {
                continue;
            }
            if (c == ',') {
                c = '.';
            } else if (c == 'x' || c == 'X' || c == '×') {
                c = '*';
            } else if (c == '÷') {
                c = '/';
            }
            if (c >= '0' && c <= '9') {
                digit = true;
                if (op) {
                    digitAfter = true;
                }
            } else if (c == '+' || c == '-' || c == '*' || c == '/' || c == '%' || c == '^') {
                op = true;
            } else if (c != '(' && c != ')' && c != '.') {
                return null;
            }
            sb.append(c);
        }
        String s = sb.toString();
        if (s.length() < 3) {
            return null;
        }
        if (!digit || !op || !digitAfter) {
            return null;
        }
        try {
            Parser p = new Parser(s);
            double v = p.expr();
            if (p.pos != s.length() || Double.isNaN(v) || Double.isInfinite(v)) {
                return null;
            }
            if (v == Math.rint(v) && Math.abs(v) < 1e15) {
                return Long.toString((long) v);
            }
            String r = String.format(Locale.US, "%.8f", v);
            int end = r.length();
            while (end > 0 && r.charAt(end - 1) == '0') {
                end--;
            }
            if (end > 0 && r.charAt(end - 1) == '.') {
                end--;
            }
            return r.substring(0, end);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Parser {
        final String s;
        int pos;

        Parser(String s) {
            this.s = s;
        }

        boolean eat(char c) {
            if (pos < s.length() && s.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        double expr() {
            double v = term();
            while (true) {
                if (eat('+')) {
                    v += term();
                } else if (eat('-')) {
                    v -= term();
                } else {
                    return v;
                }
            }
        }

        double term() {
            double v = power();
            while (true) {
                if (eat('*')) {
                    v *= power();
                } else if (eat('/')) {
                    v /= power();
                } else if (eat('%')) {
                    v %= power();
                } else {
                    return v;
                }
            }
        }

        double power() {
            double v = unary();
            return eat('^') ? Math.pow(v, power()) : v;
        }

        double unary() {
            if (eat('-')) {
                return -unary();
            }
            if (eat('+')) {
                return unary();
            }
            if (eat('(')) {
                double v = expr();
                if (!eat(')')) {
                    throw new IllegalArgumentException();
                }
                return v;
            }
            int start = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
                pos++;
            }
            return Double.parseDouble(s.substring(start, pos));
        }
    }
}
