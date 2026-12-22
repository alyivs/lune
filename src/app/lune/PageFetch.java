package app.lune;

import android.webkit.CookieManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Short requests that the image sheet makes: read a thumbnail and ask a file's size. */
final class PageFetch {
    private PageFetch() {
    }

    /** Read buffer reused on the thread (thumbnails are downloaded in bunches on the same executor). */
    private static final ThreadLocal<byte[]> BUF = ThreadLocal.withInitial(() -> new byte[32768]);

    private static final class Conn {
        final HttpURLConnection c;
        final int code;

        Conn(HttpURLConnection c, int code) {
            this.c = c;
            this.code = code;
        }
    }

    private static Conn open(String url, String ua, String referer, CookieManager jar, boolean brief, String range) throws IOException {
        URL u = new URL(url);
        String firstHost = u.getHost();
        // Danbooru's Cloudflare blocks anyone who claims to be Chrome without being: there the default identity goes.
        boolean plain = firstHost.equals("donmai.us") || firstHost.endsWith(".donmai.us");
        for (int hop = 0; hop < 12; hop++) {
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(brief ? 8000 : 20000);
            c.setReadTimeout(brief ? 12000 : 30000);
            boolean same = u.getHost().equalsIgnoreCase(firstHost);
            if (!plain && ua != null) {
                c.setRequestProperty("User-Agent", ua);
            }
            if (referer != null) {
                c.setRequestProperty("Referer", referer);
            }
            String cookie = same ? (jar != null ? jar : CookieManager.getInstance()).getCookie(u.toString()) : null;
            if (cookie != null) {
                c.setRequestProperty("Cookie", cookie);
            }
            c.setRequestProperty("Accept-Encoding", "identity");
            if (range != null) {
                c.setRequestProperty("Range", range);
            }
            int code = c.getResponseCode();
            if (code < 300 || code >= 400 || code == 304) {
                return new Conn(c, code);
            }
            String location = c.getHeaderField("Location");
            // Drain a redirect's (usually empty) body, capped, so the connection returns to the pool
            // for the next hop/request to this host instead of a fresh handshake; disconnect past the cap.
            if (!drain(c)) {
                c.disconnect();
            }
            if (location == null) {
                throw new IOException("HTTP " + code);
            }
            u = new URL(u, location);
            if (!u.getProtocol().equals("https") && !u.getProtocol().equals("http")) {
                throw new IOException("HTTP " + code);
            }
        }
        throw new IOException("too many redirects");
    }

    /** Reads a body nobody wants (a redirect's) up to 16 KB, so its connection can be reused. False when there was more. */
    private static boolean drain(HttpURLConnection c) {
        try (InputStream in = c.getInputStream()) {
            byte[] buf = BUF.get();
            int left = 1 << 14;
            while (left > 0) {
                int r = in.read(buf, 0, Math.min(buf.length, left));
                if (r < 0) {
                    return true;
                }
                left -= r;
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    static byte[] fetch(String url, String ua, String referer, CookieManager jar, int max) throws IOException {
        return fetch(url, ua, referer, jar, max, true);
    }

    /** brief: gives up early, like for a thumbnail. */
    static byte[] fetch(String url, String ua, String referer, CookieManager jar, int max, boolean brief) throws IOException {
        Conn resp = open(url, ua, referer, jar, brief, null);
        HttpURLConnection c = resp.c;
        try (InputStream in = c.getInputStream()) {
            if (resp.code / 100 != 2) {
                throw new IOException("HTTP " + resp.code);
            }
            // Exact size upfront when the server says it: avoids the doubling copies while growing to a large cap.
            int len = c.getContentLength();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, len > 0 ? Math.min(max, len) : Math.min(max, 1 << 16)));
            byte[] buf = BUF.get();
            int r;
            while ((r = in.read(buf)) > 0) {
                if (out.size() + r > max) {
                    throw new IOException("file too large");
                }
                out.write(buf, 0, r);
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            c.disconnect();
            throw e;
        }
    }

    /** File size without downloading it, or -1. */
    static long probe(String url, String ua, String referer, CookieManager jar) {
        HttpURLConnection c = null;
        try {
            Conn r = open(url, ua, referer, jar, true, "bytes=0-0");
            c = r.c;
            String range = c.getHeaderField("Content-Range");
            if (r.code == 206 && range != null) {
                long size = Long.parseLong(range.substring(range.lastIndexOf('/') + 1).trim());
                try (InputStream in = c.getInputStream()) {
                    while (in.read() >= 0) {
                    }
                }
                c = null;
                return size;
            }
            return r.code == 200 ? c.getContentLengthLong() : -1;
        } catch (IOException | RuntimeException e) {
            return -1;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }
}
