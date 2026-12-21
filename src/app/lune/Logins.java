package app.lune;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebStorage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Logins that clearing doesn't take away: marked sites keep their cookies and storage even when everything else is wiped. */
final class Logins {
    private static final String[] SUBS = {"", "www.", "accounts.", "mail.", "myaccount.", "login.", "id.", "auth.", "m.", "api.", "play.", "drive.", "docs."};

    private Logins() {
    }

    /** "contas.google.com.br" becomes "google.com.br": the top domain, which owns the cookies. */
    static String base(String host) {
        if (host == null) {
            return "";
        }
        String clean = host.startsWith("www.") ? host.substring(4) : host;
        int n = clean.length();
        int last = clean.lastIndexOf('.');
        // Normal dotted names are resolved by position, without split/join allocating arrays.
        if (last <= 0 || last == n - 1 || clean.indexOf("..") >= 0) {
            return baseSplit(clean);
        }
        int prev = clean.lastIndexOf('.', last - 1);
        if (prev < 0) {
            return clean;
        }
        if (n - last - 1 == 2) {
            int sl = last - prev - 1;
            boolean compound = (sl == 3 && (clean.regionMatches(prev + 1, "com", 0, 3)
                    || clean.regionMatches(prev + 1, "org", 0, 3)
                    || clean.regionMatches(prev + 1, "net", 0, 3)
                    || clean.regionMatches(prev + 1, "gov", 0, 3)
                    || clean.regionMatches(prev + 1, "edu", 0, 3)))
                    || (sl == 2 && clean.regionMatches(prev + 1, "co", 0, 2));
            if (compound) {
                int third = clean.lastIndexOf('.', prev - 1);
                return clean.substring(third + 1);
            }
        }
        return clean.substring(prev + 1);
    }

    /** Same as the old split/join for addresses with empty labels or a trailing dot. */
    private static String baseSplit(String clean) {
        String[] p = clean.split("\\.");
        if (p.length <= 2) {
            return String.join(".", p);
        }
        String second = p[p.length - 2];
        boolean compound = p[p.length - 1].length() == 2 && (second.equals("com") || second.equals("co") || second.equals("org") || second.equals("net")
                || second.equals("gov") || second.equals("edu"));
        int keep = compound ? 3 : 2;
        return String.join(".", java.util.Arrays.copyOfRange(p, p.length - keep, p.length));
    }

    static Set<String> kept(Context c) {
        return new HashSet<>(Store.keptLogins(c));
    }

    static boolean has(Context c, String host) {
        return Store.keptLoginsHas(c, base(host));
    }

    static void set(Context c, String host, boolean on) {
        Set<String> s = kept(c);
        if (on) {
            s.add(base(host));
        } else {
            s.remove(base(host));
        }
        Store.keptLogins(c, s);
    }

    /** Deletes cookies and storage from all sites, except those with a kept login. */
    static void wipe(Context c) {
        CookieManager cm = CookieManager.getInstance();
        Set<String> keep = kept(c);
        List<String[]> saved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String site : keep) {
            for (String sub : SUBS) {
                String origin = "https://" + sub + site;
                String all = cm.getCookie(origin);
                if (all == null) {
                    continue;
                }
                for (String e : all.split(";")) {
                    String entry = e.trim();
                    if (entry.indexOf('=') > 0 && seen.add(site + "|" + entry)) {
                        saved.add(new String[]{origin, site, entry});
                    }
                }
            }
        }
        cm.removeAllCookies(done -> {
            // Gives back what belonged to the kept sites, now valid for a year (without this the session cookie dies when the app closes).
            for (String[] s : saved) {
                cm.setCookie(s[0], s[2] + "; Max-Age=31536000; Path=/; Domain=" + s[1] + "; Secure");
            }
            cm.flush();
        });
        if (keep.isEmpty()) {
            WebStorage.getInstance().deleteAllData();
            return;
        }
        try {
            WebStorage.getInstance().getOrigins(map -> {
                if (map == null) {
                    return;
                }
                for (Object o : map.keySet()) {
                    String origin = String.valueOf(o);
                    String host = Uri.parse(origin).getHost();
                    boolean mine = false;
                    for (String k : keep) {
                        mine |= host != null && (host.equals(k) || host.endsWith("." + k));
                    }
                    if (!mine) {
                        WebStorage.getInstance().deleteOrigin(origin);
                    }
                }
            });
        } catch (RuntimeException ignored) {
        }
    }
}
