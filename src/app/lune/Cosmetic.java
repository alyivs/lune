package app.lune;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rules that hide ads inside the page (the "##" of the lists). Generic ones for a class or id
 * only go to the page when it uses that name; sending all of them would weigh on every site.
 */
final class Cosmetic {
    private final Set<String> simple = new HashSet<>();
    private final Map<String, List<String>> byToken = new HashMap<>();
    private final Set<String> always = new HashSet<>();
    private final Map<String, List<String>> hide = new HashMap<>();
    private final Map<String, List<String>> unhide = new HashMap<>();
    private final Set<String> noGeneric = new HashSet<>();
    private final Set<String> noSpecific = new HashSet<>();
    private final Set<String> off = new HashSet<>();
    private String alwaysCss = "";
    /** Ready response for most sites and iframes, which have no rules of their own. */
    private String plainCss = "g";
    /** One token's rules in the lookup index built by finish(): the token itself when plain, plus any byToken selectors. */
    private static final class Idx {
        final String token;
        boolean plain;
        final List<String> more;

        Idx(String token, boolean plain, List<String> more) {
            this.token = token;
            this.plain = plain;
            this.more = more;
        }
    }

    private static final class Index {
        final Idx[] table;
        final int mask;

        Index(Idx[] table, int mask) {
            this.table = table;
            this.mask = mask;
        }
    }

    /** Open-addressing index over the finished rules, for looking tokens up by range (no substring per token). */
    private volatile Index index;
    /** Set if rules are added after finish(): match() then uses the original maps until the next finish(). */
    private volatile boolean indexStale;
    private int count;
    /** The domain names above the host already built: the same site repeats on every batch of rules. */
    private final java.util.concurrent.ConcurrentHashMap<String, List<String>> keyCache = new java.util.concurrent.ConcurrentHashMap<>();
    /** Exceptions of each site already gathered: every batch of tokens on the page used to rebuild the set. */
    private final java.util.concurrent.ConcurrentHashMap<String, Set<String>> exceptBySite = new java.util.concurrent.ConcurrentHashMap<>();

    /** Line to store in the list file, or null if the rule isn't of this kind. */
    static String parse(String raw) {
        String line = raw.trim();
        if (line.startsWith("@@||")) {
            return exception(line.substring(4));
        }
        int at = line.indexOf('#');
        if (at < 0 || line.charAt(0) == '!' || line.charAt(0) == '[') {
            return null;
        }
        int from = line.startsWith("##", at) ? at + 2 : line.startsWith("#@#", at) ? at + 3 : -1;
        if (from < 0 || !validSelector(line.substring(from).trim())) {
            return null;
        }
        for (int i = 0; i < at; i++) {
            char ch = line.charAt(i);
            if (!Character.isLetterOrDigit(ch) && ".,-_~* ".indexOf(ch) < 0) {
                return null;
            }
        }
        return line;
    }

    /** $generichide and relatives become "@g site", "@s site" or "@e site". */
    private static String exception(String rest) {
        int dollar = rest.lastIndexOf('$');
        if (dollar < 0) {
            return null;
        }
        char kind = 0;
        String opts = rest.substring(dollar + 1).toLowerCase(Locale.ROOT);
        int on = opts.length();
        int os = 0;
        while (true) {
            int comma = opts.indexOf(',', os);
            int oe = comma < 0 ? on : comma;
            switch (opts.substring(os, oe).trim()) {
                case "generichide":
                case "ghide":
                    kind = kind == 0 ? 'g' : 'e';
                    break;
                case "specifichide":
                case "shide":
                    kind = kind == 0 ? 's' : 'e';
                    break;
                case "elemhide":
                case "ehide":
                case "document":
                case "doc":
                    kind = 'e';
                    break;
                default:
                    if (opts.substring(os, oe).trim().startsWith("domain=")) {
                        return null;
                    }
                    break;
            }
            if (comma < 0) {
                break;
            }
            os = comma + 1;
        }
        int end = 0;
        while (end < dollar && (Character.isLetterOrDigit(rest.charAt(end)) || ".-_*".indexOf(rest.charAt(end)) >= 0)) {
            end++;
        }
        return kind == 0 || end == 0 ? null : "@" + kind + " " + rest.substring(0, end).toLowerCase(Locale.ROOT);
    }

    /** Lists come from the network: nothing that closes the rule and injects other CSS. */
    private static boolean validSelector(String s) {
        return !s.isEmpty() && s.indexOf('{') < 0 && s.indexOf('}') < 0 && !s.contains("/*") && !s.endsWith("\\")
                && s.charAt(0) != '+' && s.charAt(0) != '^';
    }

    void add(String line) {
        if (index != null) {
            indexStale = true;
        }
        if (line.length() > 3 && line.charAt(0) == '@' && line.charAt(2) == ' ') {
            char kind = line.charAt(1);
            (kind == 'g' ? noGeneric : kind == 's' ? noSpecific : off).add(line.substring(3));
            return;
        }
        int at = line.indexOf('#');
        if (at < 0) {
            return;
        }
        boolean except = line.startsWith("#@#", at);
        String selector = line.substring(at + (except ? 3 : 2)).trim();
        boolean positive = false;
        String domains = line.substring(0, at).toLowerCase(Locale.ROOT);
        int dn = domains.length();
        int ds = 0;
        while (true) {
            int comma = domains.indexOf(',', ds);
            int de = comma < 0 ? dn : comma;
            String domain = domains.substring(ds, de).trim();
            if (domain.startsWith("~")) {
                if (!except) {
                    put(unhide, domain.substring(1), selector);
                }
            } else if (!domain.isEmpty()) {
                positive = true;
                put(except ? unhide : hide, domain, selector);
            }
            if (comma < 0) {
                break;
            }
            ds = comma + 1;
        }
        if (except) {
            if (!positive) {
                put(unhide, "", selector);
            }
            return;
        }
        count++;
        if (!positive) {
            addGeneric(selector);
        }
    }

    private void addGeneric(String selector) {
        char first = selector.charAt(0);
        int end = 1;
        if (first == '.' || first == '#') {
            while (end < selector.length() && isName(selector.charAt(end))) {
                end++;
            }
        }
        if (end > 1 && end == selector.length()) {
            simple.add(selector);
        } else if (end > 1 && selector.charAt(end) != '\\' && selector.indexOf(',') < 0) {
            put(byToken, selector.substring(0, end), selector);
        } else {
            always.add(selector);
        }
    }

    private static boolean isName(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_';
    }

    private static void put(Map<String, List<String>> map, String key, String value) {
        map.computeIfAbsent(key, k -> new ArrayList<>(2)).add(value);
    }

    /** Call after the last rule and before use. */
    Cosmetic finish() {
        List<String> everywhere = unhide.remove("");
        if (everywhere != null) {
            // One pass over the token rules for all of them: rescanning every list per exception selector
            // was exceptions x rules work at load time.
            Set<String> gone = new HashSet<>(everywhere);
            simple.removeAll(gone);
            always.removeAll(gone);
            byToken.values().forEach(l -> l.removeAll(gone));
        }
        StringBuilder css = new StringBuilder();
        for (String s : always) {
            rule(css, s);
        }
        alwaysCss = css.toString();
        plainCss = "g" + alwaysCss;
        buildIndex();
        return this;
    }

    /** Index over simple/byToken as they stand after finish(): same tokens, same plain/more split as match() reads. */
    private void buildIndex() {
        int keys = simple.size() + byToken.size();
        if (keys == 0) {
            index = null;
            indexStale = false;
            return;
        }
        int cap = 16;
        while (cap < keys * 2) {
            cap <<= 1;
        }
        Idx[] table = new Idx[cap];
        int mask = cap - 1;
        for (Map.Entry<String, List<String>> e : byToken.entrySet()) {
            int slot = slotFor(e.getKey(), mask);
            while (table[slot] != null) {
                slot = (slot + 1) & mask;
            }
            table[slot] = new Idx(e.getKey(), false, e.getValue());
        }
        for (String s : simple) {
            int slot = slotFor(s, mask);
            while (true) {
                Idx hit = table[slot];
                if (hit == null) {
                    table[slot] = new Idx(s, true, null);
                    break;
                }
                if (hit.token.equals(s)) {
                    hit.plain = true;
                    break;
                }
                slot = (slot + 1) & mask;
            }
        }
        index = new Index(table, mask);
        indexStale = false;
    }

    private static int slotFor(String key, int mask) {
        int h = key.hashCode();
        return (h ^ (h >>> 16)) & mask;
    }

    int size() {
        return count;
    }

    /** One rule per selector: an invalid one doesn't bring down the others. */
    private static void rule(StringBuilder css, String selector) {
        css.append(selector).append("{display:none!important}\n");
    }

    /** The site, the domains above it and the "name.*" forms used in the lists. */
    private static List<String> keys(String host) {
        List<String> out = new ArrayList<>();
        String h = host;
        while (!h.isEmpty()) {
            out.add(h);
            for (int dot = h.indexOf('.'); dot > 0; dot = h.indexOf('.', dot + 1)) {
                out.add(h.substring(0, dot) + ".*");
            }
            int next = h.indexOf('.');
            if (next < 0) {
                break;
            }
            h = h.substring(next + 1);
        }
        return out;
    }

    /** Walks the site keys (a handful) instead of the set: disjoint() over a rules-sized set was the expensive order. */
    private static boolean matches(Set<String> set, List<String> keys) {
        for (String k : keys) {
            if (set.contains(k)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> exceptions(List<String> keys) {
        Set<String> out = null;
        for (String k : keys) {
            List<String> more = unhide.get(k);
            if (more != null && !more.isEmpty()) {
                if (out == null) {
                    out = new HashSet<>();
                }
                out.addAll(more);
            }
        }
        return out == null ? Collections.emptySet() : out;
    }

    /** Same result as exceptions(siteKeys(host)), kept per site while the page sends its batches. */
    private Set<String> exceptionsFor(String host) {
        String h = lower(host);
        Set<String> hit = exceptBySite.get(h);
        if (hit != null) {
            return hit;
        }
        Set<String> out = exceptions(siteKeys(h));
        if (exceptBySite.size() > 512) {
            exceptBySite.clear();
        }
        exceptBySite.put(h, out);
        return out;
    }

    private static boolean hasUpper(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            if (Character.isUpperCase(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Only copies when there is an uppercase letter (hosts arrive lowercase almost always). */
    private static String lower(String s) {
        return hasUpper(s) ? s.toLowerCase(Locale.ROOT) : s;
    }

    private static boolean numericHost(String h) {
        int n = h.length();
        for (int i = 0; i < n; i++) {
            char c = h.charAt(i);
            if (!((c >= '0' && c <= '9') || c == '.')) {
                return false;
            }
        }
        return true;
    }

    private List<String> siteKeys(String host) {
        String h = lower(host);
        List<String> k = keyCache.get(h);
        if (k == null) {
            if (keyCache.size() > 512) {
                keyCache.clear();
            }
            k = Collections.unmodifiableList(keys(h));
            keyCache.put(h, k);
        }
        return k;
    }

    /** "" if nothing should be hidden; otherwise "g" (with generic rules) or "s", followed by the initial CSS. */
    String begin(String host, String top) {
        List<String> keys = siteKeys(host);
        // In the main document top and host are the same: reuses the keys without another cache lookup.
        List<String> topKeys = top != null && top.equals(host) ? keys : siteKeys(top);
        // Localhost and network devices have no ads.
        if (host.indexOf('.') < 0 || numericHost(host) || matches(off, keys) || matches(off, topKeys)) {
            return "";
        }
        // On X the classes are generated and change all the time: watching every page change just made the app slow.
        boolean generic = !matches(noGeneric, keys) && !matches(noGeneric, topKeys) && !(host.equals("x.com") || host.endsWith(".x.com") || host.equals("twitter.com") || host.endsWith(".twitter.com"));
        Set<String> except = exceptionsFor(host);
        boolean specific = !matches(noSpecific, keys) && !matches(noSpecific, topKeys);
        if (specific) {
            // Any rule for this site or a domain above it? Walking the keys avoids scanning every rule's domain.
            specific = false;
            for (String k : keys) {
                if (hide.containsKey(k)) {
                    specific = true;
                    break;
                }
            }
        }
        if (generic && !specific && except.isEmpty()) {
            return plainCss;
        }
        StringBuilder css = new StringBuilder(generic ? "g" : "s");
        if (generic) {
            if (Collections.disjoint(always, except)) {
                css.append(alwaysCss);
            } else {
                for (String s : always) {
                    if (!except.contains(s)) {
                        rule(css, s);
                    }
                }
            }
        }
        if (specific) {
            for (String k : keys) {
                for (String s : hide.getOrDefault(k, Collections.emptyList())) {
                    if (!except.contains(s)) {
                        rule(css, s);
                    }
                }
            }
        }
        return css.toString();
    }

    /** CSS of the generic rules that use these classes and ids (".a" and "#b", one per line). */
    String match(String host, String tokens) {
        if (simple.isEmpty() && byToken.isEmpty()) {
            return "";
        }
        Index ix = index;
        if (ix != null && !indexStale) {
            return matchIndexed(host, tokens, ix);
        }
        return matchByMaps(host, tokens);
    }

    /**
     * Same walk as matchByMaps, but each token is hashed and compared by range inside the batch string:
     * no substring (and no HashMap key) is allocated for the tokens that miss, which are most of them.
     * The hash is String.hashCode over the token range, probed exactly as buildIndex placed the entries.
     */
    private String matchIndexed(String host, String tokens, Index ix) {
        Set<String> except = null;
        StringBuilder css = null;
        int n = tokens.length();
        int start = 0;
        while (start <= n) {
            int end = tokens.indexOf('\n', start);
            if (end < 0) {
                end = n;
            }
            if (end > start) {
                int len = end - start;
                int h = 0;
                for (int i = start; i < end; i++) {
                    h = 31 * h + tokens.charAt(i);
                }
                int slot = (h ^ (h >>> 16)) & ix.mask;
                Idx hit = null;
                while (true) {
                    Idx e = ix.table[slot];
                    if (e == null) {
                        break;
                    }
                    if (e.token.length() == len && tokens.regionMatches(start, e.token, 0, len)) {
                        hit = e;
                        break;
                    }
                    slot = (slot + 1) & ix.mask;
                }
                boolean plain = hit != null && hit.plain;
                List<String> more = hit == null || hit.more == null ? Collections.emptyList() : hit.more;
                if (!plain && more.isEmpty()) {
                    if (end == n) {
                        break;
                    }
                    start = end + 1;
                    continue;
                }
                if (except == null) {
                    except = exceptionsFor(host);
                }
                if (plain && !except.contains(hit.token)) {
                    if (css == null) {
                        css = new StringBuilder();
                    }
                    rule(css, hit.token);
                }
                for (String s : more) {
                    if (!except.contains(s)) {
                        if (css == null) {
                            css = new StringBuilder();
                        }
                        rule(css, s);
                    }
                }
            }
            if (end == n) {
                break;
            }
            start = end + 1;
        }
        return css == null ? "" : css.toString();
    }

    private String matchByMaps(String host, String tokens) {
        Set<String> except = null;
        StringBuilder css = null;
        int n = tokens.length();
        int start = 0;
        while (start <= n) {
            int end = tokens.indexOf('\n', start);
            if (end < 0) {
                end = n;
            }
            if (end > start) {
                String t = tokens.substring(start, end);
                List<String> more = byToken.getOrDefault(t, Collections.emptyList());
                boolean plain = simple.contains(t);
                if (!plain && more.isEmpty()) {
                    if (end == n) {
                        break;
                    }
                    start = end + 1;
                    continue;
                }
                if (except == null) {
                    except = exceptionsFor(host);
                }
                if (plain && !except.contains(t)) {
                    if (css == null) {
                        css = new StringBuilder();
                    }
                    rule(css, t);
                }
                for (String s : more) {
                    if (!except.contains(s)) {
                        if (css == null) {
                            css = new StringBuilder();
                        }
                        rule(css, s);
                    }
                }
            }
            if (end == n) {
                break;
            }
            start = end + 1;
        }
        return css == null ? "" : css.toString();
    }
}
