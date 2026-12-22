package app.lune;

import android.webkit.CookieManager;

import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fast article fetch: downloads the HTML and extracts the readable blocks without rendering the page. */
final class ReaderFetch {
    private ReaderFetch() {
    }

    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*\"?([a-zA-Z0-9_.:-]+)");
    private static final Pattern BLOCK = Pattern.compile(
            "(?is)<(p|h2|h3|h4|blockquote|li|figure)\\b[^>]*>(.*?)</\\1>|<img\\b[^>]*>");
    private static final Pattern A_TAG = Pattern.compile("(?is)<a\\b[^>]*>(.*?)</a>");
    private static final Pattern HREF = Pattern.compile("(?i)\\bhref\\s*=\\s*\"([^\"]*)\"|\\bhref\\s*=\\s*'([^']*)'");
    private static final Pattern IMG_SRC = Pattern.compile(
            "(?i)\\b(?:src|data-src|data-original|data-lazy-src)\\s*=\\s*\"([^\"]*)\"|\\b(?:src|data-src|data-original|data-lazy-src)\\s*=\\s*'([^']*)'");
    private static final Pattern SRCSET = Pattern.compile("(?i)\\bsrcset\\s*=\\s*\"([^\"]*)\"|\\bsrcset\\s*=\\s*'([^']*)'");
    private static final Pattern WIDTH_ATTR = Pattern.compile("(?i)\\bwidth\\s*=\\s*\"?(\\d+)");
    private static final Pattern ANY_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern IMG_TAG = Pattern.compile("(?is)<img\\b[^>]*>");
    private static final Pattern WS = Pattern.compile("\\s+");
    private static final Pattern H1_TAG = Pattern.compile("(?is)<h1\\b[^>]*>(.*?)</h1>");
    private static final Pattern TITLE_TAG = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title>");
    private static final Pattern FIGCAPTION_TAG = Pattern.compile("(?is)<figcaption\\b[^>]*>(.*?)</figcaption>");
    private static final Pattern JUNK = Pattern.compile(
            "(?i)^(share|compartilhar|image source|image caption|media caption|fonte da imagem|legenda da|assista|toque duplo|adicione o|siga o|siga a|siga no|veja mais|veja também|veja tamb|leia também|leia mais|leia tamb|publicidade|anúncio|continua após|compartilhe|ouça|clique aqui|inscreva|receba|baixe o app|saiba mais|mais lidas|recomendado|relacionad)");

    /** Blocking download + parse on the caller's thread; null when nothing article-like came back. */
    static Reader.Article fetchParse(String url, String ua) {
        try {
            byte[] data = PageFetch.fetch(url, ua, url, CookieManager.getInstance(), 2_000_000, true);
            return parse(decode(data), url);
        } catch (Exception e) {
            return null;
        }
    }

    private static String decode(byte[] data) {
        int head = Math.min(data.length, 4096);
        String sniff = new String(data, 0, head, StandardCharsets.ISO_8859_1);
        Matcher m = CHARSET.matcher(sniff);
        if (m.find()) {
            try {
                return new String(data, Charset.forName(m.group(1)));
            } catch (Exception ignored) {
            }
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    static Reader.Article parse(String html, String baseUrl) {
        String title = firstText(html, "h1");
        if (title.isEmpty()) {
            title = firstText(html, "title");
            int sep = title.lastIndexOf(" | ");
            if (sep > 15) {
                title = title.substring(0, sep).trim();
            }
        }
        String author = meta(html, "author");
        String date = dateOf(html);
        String host = "";
        try {
            host = new URL(baseUrl).getHost();
        } catch (Exception ignored) {
        }
        String byline = host + (author.isEmpty() && date.isEmpty() ? "" : "\n" + author + "\n" + date);

        String doc = html;
        for (String tag : new String[]{"script", "style", "noscript", "svg", "iframe", "head", "nav", "aside", "footer", "form"}) {
            doc = removeTag(doc, tag);
        }
        String region = doc;
        String article = element(doc, "article");
        if (textOf(article).length() >= 400) {
            region = article;
        } else {
            String main = element(doc, "main");
            if (textOf(main).length() >= 400) {
                region = main;
            } else {
                String body = element(doc, "body");
                if (!body.isEmpty()) {
                    region = body;
                }
            }
        }
        List<String> out = new ArrayList<>();
        collect(region, baseUrl, out, new HashSet<>(), new HashSet<>(), new ArrayList<>());
        int paras = 0;
        int chars = 0;
        for (String b : out) {
            if (b.startsWith("<p") || b.startsWith("<h3") || b.startsWith("<blockquote")) {
                paras++;
            }
            chars += textOf(b).length();
        }
        if (paras < 3 || chars < 400) {
            return null;
        }
        return new Reader.Article(title.isEmpty() ? "Reader" : title, byline, String.join("", out));
    }

    private static void collect(String region, String base, List<String> out, Set<String> seen, Set<String> imgs, List<String> listBuf) {
        Matcher m = BLOCK.matcher(region);
        while (m.find()) {
            // no tag name captured: it is a loose <img>
            if (m.group(1) == null) {
                flushList(out, listBuf);
                addImage(m.group(0), "", base, out, seen, imgs);
                continue;
            }
            String tag = m.group(1).toLowerCase(Locale.ROOT);
            String inner = m.group(2) == null ? "" : m.group(2);
            switch (tag) {
                case "li":
                    if (containsBlock(inner)) {
                        flushList(out, listBuf);
                        collect(inner, base, out, seen, imgs, listBuf);
                    } else {
                        String t = textOf(inner);
                        if (t.length() >= 25 && !JUNK.matcher(bare(t)).find()) {
                            listBuf.add("<li>" + esc(t) + "</li>");
                        }
                    }
                    break;
                case "figure": {
                    flushList(out, listBuf);
                    String cap = firstText(inner, "figcaption");
                    Matcher im = IMG_TAG.matcher(inner);
                    if (im.find()) {
                        addImage(im.group(0), cap, base, out, seen, imgs);
                    }
                    break;
                }
                case "blockquote": {
                    flushList(out, listBuf);
                    String t = textOf(inner);
                    if (t.length() >= 30 && seen.add(t)) {
                        out.add("<blockquote>" + esc(t) + "</blockquote>");
                    }
                    break;
                }
                default: {
                    flushList(out, listBuf);
                    para(tag, inner, base, out, seen);
                    break;
                }
            }
        }
        flushList(out, listBuf);
    }

    private static void flushList(List<String> out, List<String> listBuf) {
        if (!listBuf.isEmpty()) {
            out.add("<ul>" + String.join("", listBuf) + "</ul>");
            listBuf.clear();
        }
    }

    private static boolean containsBlock(String s) {
        return indexOfIgnoreCase(s, "<p", 0) >= 0 || indexOfIgnoreCase(s, "<h2", 0) >= 0
                || indexOfIgnoreCase(s, "<h3", 0) >= 0 || indexOfIgnoreCase(s, "<h4", 0) >= 0
                || indexOfIgnoreCase(s, "<figure", 0) >= 0;
    }

    private static void para(String tag, String inner, String base, List<String> out, Set<String> seen) {
        String t = textOf(inner);
        if (t.isEmpty()) {
            return;
        }
        if (t.length() < 40) {
            return;
        }
        if (JUNK.matcher(bare(t)).find()) {
            return;
        }
        // link ratio: text inside anchors over total text
        int linkLen = 0;
        String linkHref = "";
        Matcher a = A_TAG.matcher(inner);
        while (a.find()) {
            String at = textOf(a.group(1));
            linkLen += at.length();
            if (linkHref.isEmpty()) {
                String h = hrefOf(a.group(0));
                if (!h.isEmpty()) {
                    linkHref = resolve(base, h);
                }
            }
        }
        double ratio = t.length() == 0 ? 0 : (double) linkLen / t.length();
        if (t.length() < 160 && ratio > 0.5) {
            return;
        }
        if (!seen.add(t)) {
            return;
        }
        String norm = tag.startsWith("h") ? "h3" : "p";
        if ("p".equals(norm) && ratio > 0.8 && linkHref.startsWith("http")) {
            out.add("<p class=\"go\"><a href=\"" + esc(linkHref) + "\">" + esc(t) + "</a></p>");
        } else {
            out.add("<" + norm + ">" + cleanInline(inner, base) + "</" + norm + ">");
        }
    }

    private static void addImage(String imgTag, String cap, String base, List<String> out, Set<String> seen, Set<String> imgs) {
        String src = "";
        Matcher sm = IMG_SRC.matcher(imgTag);
        if (sm.find()) {
            src = sm.group(1) != null ? sm.group(1) : sm.group(2);
        }
        if (src == null || src.isEmpty()) {
            Matcher ss = SRCSET.matcher(imgTag);
            if (ss.find()) {
                String set = ss.group(1) != null ? ss.group(1) : ss.group(2);
                if (set != null && !set.trim().isEmpty()) {
                    src = set.trim().split("[\\s,]+")[0];
                }
            }
        }
        if (src == null || src.isEmpty() || src.startsWith("data:")) {
            return;
        }
        String abs = resolve(base, src.trim());
        if (!abs.startsWith("http") || !imgs.add(abs)) {
            return;
        }
        Matcher wm = WIDTH_ATTR.matcher(imgTag);
        if (wm.find()) {
            try {
                if (Integer.parseInt(wm.group(1)) < 200) {
                    return;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (cap != null && cap.length() >= 10 && cap.length() < 500) {
            seen.add(cap);
        } else {
            cap = "";
        }
        out.add("<figure><img loading=\"lazy\" decoding=\"async\" src=\"" + esc(abs) + "\">"
                + (cap.isEmpty() ? "" : "<figcaption>" + esc(cap) + "</figcaption>") + "</figure>");
    }

    /** Inner HTML with only simple inline formatting kept; everything else becomes escaped text. */
    private static String cleanInline(String inner, String base) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int n = inner.length();
        while (i < n) {
            int lt = inner.indexOf('<', i);
            if (lt < 0) {
                sb.append(esc(decodeEntities(inner.substring(i))));
                break;
            }
            if (lt > i) {
                sb.append(esc(decodeEntities(inner.substring(i, lt))));
            }
            int gt = inner.indexOf('>', lt);
            if (gt < 0) {
                break;
            }
            String tag = inner.substring(lt + 1, gt).trim().toLowerCase(Locale.ROOT);
            if (tag.startsWith("br")) {
                sb.append(' ');
            } else if (tag.startsWith("a ") || tag.equals("a")) {
                String h = hrefOf(inner.substring(lt, gt + 1));
                String abs = h.isEmpty() ? "" : resolve(base, h);
                sb.append(abs.startsWith("http") ? "<a href=\"" + esc(abs) + "\">" : "<a>");
            } else if (tag.startsWith("/a")) {
                sb.append("</a>");
            } else if (inlineOpen(tag) != null) {
                sb.append('<').append(inlineOpen(tag)).append('>');
            } else if (tag.equals("/b") || tag.equals("/strong") || tag.equals("/i") || tag.equals("/em")) {
                sb.append('<').append(tag).append('>');
            }
            i = gt + 1;
        }
        return sb.toString();
    }

    /** First word of an opening inline tag ("b", "strong", ...), or null: String.matches/split recompiled a regex per tag. */
    private static String inlineOpen(String tag) {
        int i = 0;
        while (i < tag.length() && !Character.isWhitespace(tag.charAt(i))) {
            i++;
        }
        String w = tag.substring(0, i);
        return w.equals("b") || w.equals("strong") || w.equals("i") || w.equals("em") ? w : null;
    }

    /** ASCII case-insensitive search (needle is lowercase): avoids a whole-document toLowerCase copy per tag removed. */
    private static int indexOfIgnoreCase(String s, String needle, int from) {
        int max = s.length() - needle.length();
        for (int i = Math.max(0, from); i <= max; i++) {
            if (s.charAt(i) != needle.charAt(0)) {
                continue;
            }
            boolean ok = true;
            for (int j = 1; j < needle.length(); j++) {
                char c = s.charAt(i + j);
                if (c != needle.charAt(j) && Character.toLowerCase(c) != needle.charAt(j)) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                return i;
            }
        }
        return -1;
    }

    private static String hrefOf(String tagHtml) {
        Matcher m = HREF.matcher(tagHtml);
        return m.find() ? (m.group(1) != null ? m.group(1) : m.group(2) == null ? "" : m.group(2)) : "";
    }

    private static String removeTag(String s, String tag) {
        String open = "<" + tag;
        String close = "</" + tag;
        StringBuilder sb = null;
        int from = 0;
        while (true) {
            int a = indexOfIgnoreCase(s, open, from);
            if (a < 0) {
                break;
            }
            int gt = s.indexOf('>', a);
            if (gt < 0) {
                break;
            }
            int b = indexOfIgnoreCase(s, close, gt);
            int end = b < 0 ? s.length() : (s.indexOf('>', b) < 0 ? s.length() : s.indexOf('>', b) + 1);
            if (sb == null) {
                sb = new StringBuilder(s.length());
            }
            sb.append(s, from, a);
            from = end;
            if (b < 0) {
                break;
            }
        }
        if (sb == null) {
            return s;
        }
        sb.append(s.substring(from));
        return sb.toString();
    }

    private static String element(String s, String tag) {
        int a = indexOfIgnoreCase(s, "<" + tag, 0);
        if (a < 0) {
            return "";
        }
        int gt = s.indexOf('>', a);
        if (gt < 0) {
            return "";
        }
        int b = indexOfIgnoreCase(s, "</" + tag, gt);
        return b < 0 ? s.substring(gt + 1) : s.substring(gt + 1, b);
    }

    private static String firstText(String html, String tag) {
        Pattern p;
        switch (tag) {
            case "h1":
                p = H1_TAG;
                break;
            case "title":
                p = TITLE_TAG;
                break;
            case "figcaption":
                p = FIGCAPTION_TAG;
                break;
            default:
                p = Pattern.compile("(?is)<" + tag + "\\b[^>]*>(.*?)</" + tag + ">");
                break;
        }
        Matcher m = p.matcher(html);
        return m.find() ? textOf(m.group(1)) : "";
    }

    private static String meta(String html, String key) {
        Pattern p = Pattern.compile("(?i)<meta\\b(?=[^>]*\\b(?:name|property|itemprop)\\s*=\\s*[\"']" + Pattern.quote(key) + "[\"'])[^>]*>");
        Matcher m = p.matcher(html);
        if (!m.find()) {
            p = Pattern.compile("(?i)<meta\\b[^>]*\\bcontent\\s*=\\s*\"([^\"]*)\"[^>]*\\b(?:name|property|itemprop)\\s*=\\s*[\"']" + Pattern.quote(key) + "[\"']");
            m = p.matcher(html);
            return m.find() ? decodeEntities(m.group(1)) : "";
        }
        Matcher cm = Pattern.compile("(?i)\\bcontent\\s*=\\s*\"([^\"]*)\"|\\bcontent\\s*=\\s*'([^']*)'").matcher(m.group(0));
        return cm.find() ? decodeEntities(cm.group(1) != null ? cm.group(1) : cm.group(2)) : "";
    }

    private static String dateOf(String html) {
        String iso = meta(html, "article:published_time");
        if (iso.isEmpty()) {
            iso = meta(html, "datePublished");
        }
        if (iso.isEmpty()) {
            iso = meta(html, "pubdate");
        }
        iso = iso.trim();
        if (iso.length() >= 10 && iso.charAt(4) == '-' && iso.charAt(7) == '-') {
            return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
        }
        return iso.length() <= 40 ? iso : "";
    }

    static String textOf(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String s = ANY_TAG.matcher(html).replaceAll(" ");
        return WS.matcher(decodeEntities(s)).replaceAll(" ").trim();
    }

    private static String bare(String t) {
        int i = 0;
        while (i < t.length() && !Character.isLetterOrDigit(t.charAt(i))) {
            i++;
        }
        return t.substring(i);
    }

    private static String resolve(String base, String href) {
        try {
            return new URL(new URL(base), href).toString();
        } catch (Exception e) {
            return href == null ? "" : href;
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String decodeEntities(String s) {
        if (s == null || !s.contains("&")) {
            return s == null ? "" : s;
        }
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c != '&') {
                sb.append(c);
                i++;
                continue;
            }
            int semi = s.indexOf(';', i);
            if (semi < 0 || semi - i > 10) {
                sb.append(c);
                i++;
                continue;
            }
            String ent = s.substring(i + 1, semi).toLowerCase(Locale.ROOT);
            switch (ent) {
                case "amp": sb.append('&'); break;
                case "lt": sb.append('<'); break;
                case "gt": sb.append('>'); break;
                case "quot": sb.append('"'); break;
                case "apos": sb.append('\''); break;
                case "nbsp": sb.append(' '); break;
                default:
                    try {
                        if (ent.startsWith("#x")) {
                            sb.append((char) Integer.parseInt(ent.substring(2), 16));
                        } else if (ent.startsWith("#")) {
                            sb.append((char) Integer.parseInt(ent.substring(1)));
                        } else {
                            sb.append('&').append(ent).append(';');
                            i = semi;
                        }
                    } catch (Exception e) {
                        sb.append('&').append(ent).append(';');
                    }
                    break;
            }
            i = semi + 1;
        }
        return sb.toString();
    }
}
