package app.lune;

import android.content.Context;

/** Home page: darkened photo, round profile, thin title and the outlined search. Favorites stay only in the top strip. */
final class Home {
    static final String URL = "about:home";
    static final String BASE = "file:///android_res/";

    private Home() {
    }

    /** Home page bridge: saves the chosen photo (-1 = shuffle on every open). */
    static final class Bridge {
        private final Context c;

        Bridge(Context c) {
            this.c = c;
        }

        @android.webkit.JavascriptInterface
        public void pick(int i) {
            Store.homePic(c, i < 0 || i >= Ui.PHOTOS.length ? -1 : i);
        }
    }

    static boolean is(String url) {
        return url != null && url.startsWith(BASE);
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** Ready HTML per theme/photo: the home page comes out instant instead of rebuilding and passing Ui.skin on every new tab. */
    private static final java.util.LinkedHashMap<String, String> CACHE = new java.util.LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
            return size() > 24;
        }
    };

    /** Photo shuffle: a single generator, off the path of every home screen open. */
    private static final java.util.Random RND = new java.util.Random();

    static String html(Context c) {
        boolean simple = Store.simple(c);
        int n = Ui.PHOTOS.length;
        int photo = 1;
        if (!simple && n > 0) {
            int saved = Store.homePic(c);
            photo = 1 + (saved >= 0 && saved < n ? saved : RND.nextInt(n));
        }
        String photoName = simple || n == 0 ? "s" : String.valueOf(photo);
        String key = Ui.theme + "|" + photoName;
        synchronized (Home.class) {
            String hit = CACHE.get(key);
            if (hit != null) {
                return hit;
            }
        }
        // Built outside the lock: the warm-up thread and a first home open do not hold each other up.
        String out = Ui.skin(rawHtml(c, simple, photo));
        synchronized (Home.class) {
            CACHE.put(key, out);
        }
        return out;
    }

    /** Preps the current theme's home pages in the background (any shuffled photo already comes from the cache). */
    static void warm(Context c) {
        int th = Store.theme(c);
        boolean simple = Store.simple(c);
        if (simple) {
            warmOne(c, th, true, 1);
            return;
        }
        if (Ui.PHOTOS.length == 0) {
            // Without photos the page uses the plain gradient (key th|s), the same one html() builds.
            warmOne(c, th, false, 1);
            return;
        }
        for (int photo = 1; photo <= Ui.PHOTOS.length; photo++) {
            warmOne(c, th, false, photo);
        }
    }

    /** Builds one home page outside the lock; the cache is only touched at the ends. */
    private static void warmOne(Context c, int th, boolean simple, int photo) {
        String key = th + "|" + (simple || Ui.PHOTOS.length == 0 ? "s" : String.valueOf(photo));
        synchronized (Home.class) {
            if (CACHE.containsKey(key)) {
                return;
            }
        }
        String out = Ui.skin(th, rawHtml(c, simple, photo));
        synchronized (Home.class) {
            CACHE.put(key, out);
        }
    }

    private static String rawHtml(Context c, boolean simple, int photo) {
        String searchSvg = "<svg width='20' height='20' viewBox='0 0 24 24' fill='none' stroke='currentColor' stroke-width='2' stroke-linecap='round'><circle cx='11' cy='11' r='7'/><line x1='21' y1='21' x2='16.5' y2='16.5'/></svg>";
        if (simple) {
            // Simple mode: just the search box, centered.
            return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><style>"
                    + "html,body{height:100%;margin:0;background:#120c0e;color:#f6ebe3;font-family:sans-serif}"
                    + "body{display:flex;align-items:center;justify-content:center;padding:0 24px;box-sizing:border-box}"
                    + "form{width:100%;max-width:520px;margin:0;display:flex;align-items:center;border-radius:999px;background:#271C1E;border:1px solid rgba(240,201,135,.45);box-shadow:0 8px 24px rgba(0,0,0,.3)}"
                    + "input{flex:1;min-width:0;padding:15px 20px;border:0;background:transparent;color:#f6ebe3;font:500 16px sans-serif;outline:none}"
                    + "input::placeholder{color:#b09a98}"
                    + "button{width:52px;height:52px;border:0;background:transparent;color:#f0c987;padding:0}"
                    + "</style></head><body><form action='https://www.google.com/search' method=get>"
                    + "<input name=q placeholder='Search Google' autocomplete=off><button aria-label='Search'>" + searchSvg + "</button></form></body></html>";
        }
        // Full home: moon, name and search grouped together in the center.
        // Favorites stay only in the top strip, outside the page.
        boolean photos = Ui.PHOTOS.length > 0;
        String bg = photos
                ? "background:linear-gradient(rgba(10,11,18,.58),rgba(10,11,18,.9)),url(drawable/a" + photo + ".jpg) center/cover"
                : "background:linear-gradient(160deg,#1b1416,#271C1E 55%,#120c0e)";
        String titleCol = photos ? "#f0c987" : "#f6ebe3";
        String moonSvg = "<svg width='58' height='58' viewBox='0 0 48 48'><defs><linearGradient id='mg' x1='0' y1='0' x2='1' y2='1'><stop offset='0' stop-color='#e9a3a0'/><stop offset='1' stop-color='#f0c987'/></linearGradient></defs><circle cx='24' cy='24' r='21' fill='url(#mg)'/><circle cx='17' cy='20' r='3.5' fill='#000' opacity='.08'/><circle cx='30' cy='29' r='2.6' fill='#000' opacity='.08'/><circle cx='26' cy='15' r='2' fill='#000' opacity='.07'/></svg>";
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><style>"
                + "*{-webkit-tap-highlight-color:transparent}"
                + "html,body{margin:0;height:100%;background:#0a0b12;color:#f6ebe3;font-family:sans-serif}"
                + "body{display:flex;flex-direction:column;align-items:center;justify-content:center;padding:24px;box-sizing:border-box;" + bg + "}"
                + "h1{font-weight:300;font-size:40px;margin:20px 0 8px;color:" + titleCol + "}"
                + ".orb{width:84px;height:84px;border-radius:50%;border:1px solid rgba(240,201,135,.55);display:flex;align-items:center;justify-content:center}"
                + ".orb svg{display:block}"
                + ".tag{font:italic 15px serif;color:#b09a98;margin:0}"
                + "form{width:100%;max-width:520px;margin-top:36px;display:flex;align-items:center;border-radius:999px;border:1px solid rgba(240,201,135,.45);background:rgba(27,20,22,.85);box-shadow:0 8px 24px rgba(0,0,0,.3)}"
                + "input{flex:1;min-width:0;padding:15px 20px;border:0;background:transparent;color:#f6ebe3;font-size:16px;outline:none}"
                + "input::placeholder{color:#b09a98}"
                + "button{width:52px;height:52px;border:0;background:transparent;color:#f0c987;padding:0}"
                + "</style></head><body><div class=orb>" + moonSvg + "</div><h1>lune browser</h1><p class=tag>made for quiet nights</p>"
                + "<form action='https://www.google.com/search' method=get><input name=q placeholder='Search Google' autocomplete=off><button aria-label='Search'>" + searchSvg + "</button></form>"
                + "</body></html>";
    }
}
