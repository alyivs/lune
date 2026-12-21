package app.lune;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/** An image or video found by ImagePicker on a page. */
final class PageImage {
    private static final int LARGE = 300;

    String url;
    String thumb;
    int width;
    int height;
    /** Post type and number, or "" if url is already the final file. */
    String post = "";
    /** File name without the extension, or "" to use the one from the address. */
    String name = "";
    boolean linked;
    /** Width divided by height. */
    float ratio = 0.75f;
    /** Original file of the post, when the site has already answered. */
    String original = "";
    boolean video;
    /** File bytes, or 0 while unknown. */
    long bytes;
    boolean measured;
    /** Site page it came from, when several are combined; approximate in Danbooru batches. */
    int leaf;
    /** Already sent to download by this sheet. */
    boolean saved;
    /** "width×height" of the original, or "". */
    String dims = "";
    /** Duration or "GIF", or "". */
    String badge = "";
    /** Where it came from: the sheet can combine images from several tabs. */
    Tab tab;
    String page;
    String host;
    String agent;

    /** Reads the list SCAN returns; the key is the address or, for posts, the site and number. */
    static Map<String, PageImage> parse(JSONArray a, Tab from) {
        Map<String, PageImage> pics = new LinkedHashMap<>();
        if (a == null) {
            return pics;
        }
        final String pageUrl = from.url;
        final String pageHost = Tab.host(pageUrl);
        final String agent = from.userAgent();
        final boolean lightPage = lightPage(pageUrl);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) {
                continue;
            }
            PageImage p = new PageImage();
            p.tab = from;
            p.page = pageUrl;
            p.host = pageHost;
            p.agent = agent;
            p.url = o.optString("u");
            p.thumb = lightThumb(o.optString("t"), lightPage);
            p.width = o.optInt("w");
            p.height = o.optInt("h");
            String key = o.optString("k");
            String num = o.optString("id");
            p.post = key.isEmpty() ? num : key + num;
            p.linked = o.optBoolean("l");
            p.name = o.optString("n");
            double ratio = o.optDouble("r", 0);
            if (ratio > 0) {
                p.ratio = (float) Math.max(0.5, Math.min(2.2, ratio));
            }
            String media = o.optString("m");
            p.video = media.startsWith("v");
            p.badge = p.video ? media.substring(1) : media;
            p.original = o.optString("o");
            if (!p.original.isEmpty()) {
                p.bytes = Math.max(0, o.optLong("s"));
                p.dims = p.width + "×" + p.height;
            } else if (p.url.startsWith("https://w.wallhaven.cc/full/")) {
                p.dims = p.width + "×" + p.height;
            }
            // Tracking pixels and tiny icons.
            if (!p.post.isEmpty() || (p.width > 32 && p.height > 32)) {
                // The post number is only unique within the same site.
                pics.putIfAbsent(p.post.isEmpty() ? p.url : p.host + " " + p.post, p);
            }
        }
        return pics;
    }

    /** The final file address, or "" while the site has not answered. */
    String source() {
        return post.isEmpty() ? url : original;
    }

    /** Not just a thumbnail nor a small piece of the site. */
    boolean big() {
        return !post.isEmpty() || linked || Math.max(width, height) >= LARGE;
    }

    static boolean isVideoName(String name) {
        if (name == null) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 && extIsVideo(name, dot + 1, name.length());
    }

    /**
     * Extension in [from, end) is a video one, compared by position: ASCII (the usual case) needs no copy at all,
     * and anything else falls back to lowercasing just the short extension, like the old whole-string version.
     */
    private static boolean extIsVideo(String s, int from, int end) {
        int len = end - from;
        if (len != 3 && len != 4) {
            return false;
        }
        int a = lowerAscii(s.charAt(from));
        int b = lowerAscii(s.charAt(from + 1));
        int c = lowerAscii(s.charAt(from + 2));
        if (a < 0 || b < 0 || c < 0 || (len == 4 && lowerAscii(s.charAt(from + 3)) < 0)) {
            String ext = s.substring(from, end).toLowerCase(java.util.Locale.ROOT);
            return ext.equals("mp4") || ext.equals("webm") || ext.equals("mov") || ext.equals("mkv") || ext.equals("m4v");
        }
        if (len == 4) {
            return a == 'w' && b == 'e' && c == 'b' && lowerAscii(s.charAt(from + 3)) == 'm';
        }
        return a == 'm' && ((b == 'p' && c == '4') || (b == 'o' && c == 'v') || (b == 'k' && c == 'v') || (b == '4' && c == 'v'));
    }

    /** ASCII letter folded to lowercase, or -1 for a non-ASCII char (handled by the caller). */
    private static int lowerAscii(char c) {
        if (c >= 'A' && c <= 'Z') {
            return c + 32;
        }
        return c < 128 ? c : -1;
    }

    private static boolean validExt(String ext) {
        if (ext == null || ext.length() < 2 || ext.length() > 5) {
            return false;
        }
        for (int i = 0; i < ext.length(); i++) {
            char c = ext.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return true;
    }

    /** "id.extension", or null if the id or extension is missing. */
    static String fileName(String stem, String url) {
        if (stem.isEmpty()) {
            return null;
        }
        // Clean addresses: the last path segment is read by position (no '%'/'\' to decode) and a valid
        // extension there is the same one Uri would give; anything else keeps the Uri path below.
        int scheme = url.indexOf("://");
        if (scheme >= 0) {
            int after = scheme + 3;
            int n = url.length();
            int slash = url.indexOf('/', after);
            int stop = n;
            int q = url.indexOf('?', after);
            int h = url.indexOf('#', after);
            if (q >= 0 && q < stop) {
                stop = q;
            }
            if (h >= 0 && h < stop) {
                stop = h;
            }
            if (slash >= 0 && slash < stop) {
                int segStart = url.lastIndexOf('/', stop - 1) + 1;
                if (segStart > slash) {
                    boolean bad = false;
                    int dot = -1;
                    for (int i = slash; i < stop; i++) {
                        char c = url.charAt(i);
                        if (c == '%' || c == '\\') {
                            bad = true;
                            break;
                        }
                        if (c == '.' && i >= segStart) {
                            dot = i;
                        }
                    }
                    String ext = !bad && dot >= segStart ? url.substring(dot + 1, stop) : null;
                    if (ext != null && validExt(ext)) {
                        return MainActivity.safeDownloadName(stem.replace('/', ' ').replace('\\', ' ') + "." + ext.toLowerCase(java.util.Locale.ROOT), url);
                    }
                }
            }
        }
        android.net.Uri uri = android.net.Uri.parse(url);
        String path = uri.getLastPathSegment();
        if (path == null) {
            path = "";
        }
        int dot = path.lastIndexOf('.');
        String ext = dot < 0 ? path : path.substring(dot + 1);
        if (dot < 0 || !validExt(ext)) {
            ext = uri.getQueryParameter("format");
        }
        return !validExt(ext) ? null
                : MainActivity.safeDownloadName(stem.replace('/', ' ').replace('\\', ' ') + "." + ext.toLowerCase(java.util.Locale.ROOT), url);
    }

    /** Cached light-thumbnail decision per page: the same address rechecked host and regex on every batch. */
    private static final android.util.LruCache<String, Boolean> LIGHT_PAGES = new android.util.LruCache<>(32);

    private static boolean lightPage(String pageUrl) {
        if (pageUrl == null) {
            return false;
        }
        Boolean cached = LIGHT_PAGES.get(pageUrl);
        if (cached != null) {
            return cached;
        }
        boolean light = DanbooruSite.lightPage(pageUrl);
        LIGHT_PAGES.put(pageUrl, light);
        return light;
    }

    /** Swaps 720x720/.webp for 360x360/.jpg without compiling a regex on every thumbnail of large batches. */
    private static String lightThumb(String thumb, boolean light) {
        return DanbooruSite.lightThumb(thumb, light);
    }

    static boolean isVideo(String url) {
        if (url == null) {
            return false;
        }
        // Plain addresses skip Uri.parse: path between the authority and the query/fragment.
        int scheme = url.indexOf("://");
        if (scheme >= 0) {
            int after = scheme + 3;
            int n = url.length();
            int slash = url.indexOf('/', after);
            int q = url.indexOf('?', after);
            int h = url.indexOf('#', after);
            int stop = n;
            if (q >= 0 && q < stop) {
                stop = q;
            }
            if (h >= 0 && h < stop) {
                stop = h;
            }
            if (slash >= 0 && slash < stop) {
                // One pass over the path finds the last dot and any '%'/'\' to decode; the query/fragment
                // never reaches Uri.getPath(), so escapes there don't change the path either way.
                boolean bad = false;
                int dot = -1;
                for (int i = slash; i < stop; i++) {
                    char c = url.charAt(i);
                    if (c == '%' || c == '\\') {
                        bad = true;
                        break;
                    }
                    if (c == '.') {
                        dot = i;
                    }
                }
                if (!bad) {
                    return dot >= 0 && extIsVideo(url, dot + 1, stop);
                }
            } else if (stop == n) {
                return false;
            }
        }
        String path = android.net.Uri.parse(url).getPath();
        return path != null && isVideoName(path);
    }
}
