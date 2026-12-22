package app.lune;

import android.net.Uri;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Strips tracking-only parameters from links, without re-encoding the rest of the address. */
final class LinkCleaner {
    private static final Set<String> ANYWHERE = new HashSet<>(Arrays.asList(
            "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "ttclid", "igshid", "igsh",
            "mc_cid", "mc_eid", "_hsenc", "_hsmi", "mkt_tok", "vero_id", "oly_anon_id", "oly_enc_id", "wickedid", "srsltid", "ref_src", "ref_url"));

    private LinkCleaner() {
    }

    static String clean(String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return url;
        }
        // Without a query there is no parameter to strip and nothing to unwrap.
        if (url.indexOf('?') < 0) {
            return url;
        }
        // The host is already read once to know if the link is from a count page; if the address doesn't change, it's the same.
        String host = Tab.host(url);
        String target = unwrap(url, host);
        int q = target.indexOf('?');
        if (q < 0) {
            return target;
        }
        int hash = target.indexOf('#', q);
        String query = target.substring(q + 1, hash < 0 ? target.length() : hash);
        if (target != url) {
            host = Tab.host(target);
        }
        boolean xHost = host.equals("x.com") || host.endsWith(".x.com") || host.equals("twitter.com") || host.endsWith(".twitter.com");
        boolean videoHost = xHost || is(host, "youtube.com") || is(host, "youtu.be") || is(host, "spotify.com");
        StringBuilder kept = new StringBuilder(query.length());
        boolean removed = false;
        // Splits on '&' without compiling a regular expression on every link (same result as split("&", -1)).
        // Works by range: only the (short) parameter name is materialized; a kept segment goes into the
        // builder by position instead of copying the whole "name=value" (values can be long redirect targets).
        int start = 0;
        int qn = query.length();
        for (int i = 0; i <= qn; i++) {
            if (i < qn && query.charAt(i) != '&') {
                continue;
            }
            int eq = start;
            while (eq < i && query.charAt(eq) != '=') {
                eq++;
            }
            if (tracks(lowerAscii(query.substring(start, eq)), target, xHost, videoHost)) {
                removed = true;
            } else {
                kept.append(kept.length() == 0 ? "" : "&").append(query, start, i - start);
            }
            start = i + 1;
        }
        if (!removed) {
            return target;
        }
        return target.substring(0, q) + (kept.length() > 0 ? "?" + kept : "") + (hash < 0 ? "" : target.substring(hash));
    }

    private static String lowerAscii(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            if (Character.isUpperCase(s.charAt(i))) {
                return s.toLowerCase(Locale.ROOT);
            }
        }
        return s;
    }

    private static boolean tracks(String name, String url, boolean xHost, boolean videoHost) {
        if (name.startsWith("utm_") || ANYWHERE.contains(name)) {
            return true;
        }
        if (xHost) {
            return (name.equals("s") || name.equals("t")) && url.contains("/status/");
        }
        if (videoHost) {
            return name.equals("si") || name.equals("feature") || name.equals("pp");
        }
        return false;
    }

    /** Links that go through a count page before reaching the destination. */
    private static String unwrap(String url, String host) {
        boolean facebook = host.equals("l.facebook.com") || host.equals("lm.facebook.com");
        if (!facebook && !host.equals("l.instagram.com") && !(host.startsWith("google."))
                && !host.equals("youtube.com") && !host.equals("m.youtube.com")) {
            return url;
        }
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getPath() == null ? "" : uri.getPath();
            String to = null;
            if ((facebook && path.equals("/l.php")) || host.equals("l.instagram.com")) {
                to = uri.getQueryParameter("u");
            } else if (host.startsWith("google.") && path.equals("/url")) {
                to = uri.getQueryParameter("q");
                to = to == null || !to.startsWith("http") ? uri.getQueryParameter("url") : to;
            } else if ((host.equals("youtube.com") || host.equals("m.youtube.com")) && path.equals("/redirect")) {
                to = uri.getQueryParameter("q");
            }
            return to != null && (to.startsWith("https://") || to.startsWith("http://")) ? to : url;
        } catch (RuntimeException e) {
            return url;
        }
    }

    /** Same as host.equals(site) || host.endsWith("." + site), without building the suffix string on every call. */
    private static boolean is(String host, String site) {
        int hl = host.length();
        int sl = site.length();
        if (hl == sl) {
            return host.equals(site);
        }
        return hl > sl && host.charAt(hl - sl - 1) == '.' && host.regionMatches(hl - sl, site, 0, sl);
    }
}
