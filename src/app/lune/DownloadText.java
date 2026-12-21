package app.lune;

import java.util.Locale;

/** Short download texts: size, speed, time left and state. */
final class DownloadText {
    private static final Locale LOCALE = new Locale("pt", "BR");

    private DownloadText() {
    }

    /** Only symbols and numbers: speed and time left. */
    static String statusOf(Dl.Wave w) {
        return w.speed <= 0 ? "⋯" : bytes(w.speed) + "/s" + (w.left < 0 ? "" : " · " + shortTime(w.left));
    }

    static String statusOf(Dl.Item it) {
        if (it.state == Dl.DONE) {
            String host = it.url == null || it.url.isEmpty() ? null : Tab.host(it.url);
            return (it.total > 0 ? bytes(it.total) : "✓") + (host == null || host.isEmpty() ? "" : " · " + host);
        }
        String size = it.total > 0 ? bytes(it.got) + " / " + bytes(it.total) : it.got > 0 ? bytes(it.got) : "";
        if (it.state == Dl.FAILED) {
            return (it.error == null ? "Failed" : it.error) + (it.insist ? "  ·  trying again…" : "");
        }
        if (it.state == Dl.PAUSED) {
            return size.isEmpty() ? "❚❚" : "❚❚  " + size;
        }
        if (it.state == Dl.QUEUED) {
            return "⋯";
        }
        if (it.speed <= 0) {
            return size.isEmpty() ? "↓ ⋯" : size;
        }
        String out = size + "  ↓ " + bytes(it.speed) + "/s";
        if (it.total > it.got) {
            long s = (it.total - it.got) / it.speed;
            out += " · " + (s < 60 ? s + "s" : shortTime(s));
        }
        return out;
    }

    /** "6,2 / 6,8 MB": the unit only appears twice if it's different. */
    static String pair(long got, long total) {
        String a = bytes(got);
        String b = bytes(total);
        int cut = a.lastIndexOf(' ');
        return (cut > 0 && b.endsWith(a.substring(cut)) ? a.substring(0, cut) : a) + " / " + b;
    }

    static String shortTime(long s) {
        return s < 60 ? "<1m" : s < 3600 ? (s + 30) / 60 + "m" : s / 3600 + "h" + (s / 60 % 60 < 10 ? "0" : "") + s / 60 % 60;
    }

    static String bytes(long n) {
        if (n < 1024) {
            return n + " B";
        }
        if (n < 1024 * 1024) {
            return n / 1024 + " KB";
        }
        if (n < 1024L * 1024 * 1024) {
            return fixed(n / 1048576f, 1) + " MB";
        }
        return fixed(n / 1073741824f, 2) + " GB";
    }

    /** Decimal with comma, like String.format(pt-BR, "%.Nf"), without allocating a Formatter per update. */
    private static String fixed(double v, int decimals) {
        if (decimals == 1) {
            long t = Math.round(v * 10.0);
            return (t / 10) + "," + (t % 10);
        }
        long t = Math.round(v * 100.0);
        long frac = t % 100;
        return (t / 100) + "," + (frac < 10 ? "0" : "") + frac;
    }
}
