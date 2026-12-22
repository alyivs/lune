package app.lune;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Download Pinterest images: a button on each pin, the original instead of the thumbnail, and a mark on the ones already downloaded. */
final class Pinterest {
    static final String REFERER = "https://www.pinterest.com/";
    private static final Pattern SIZED = Pattern.compile("^/(?:\\d+x(?:\\d+)?(?:_RS)?|originals)/(.+)$", Pattern.CASE_INSENSITIVE);

    private Pinterest() {
    }

    /** Eight random digits, like 81227121; the extension comes from the image type. */
    static String randomName() {
        return String.valueOf(10_000_000 + RAND.nextInt(90_000_000));
    }

    private static final java.util.Random RAND = new java.util.Random();

    static boolean isImage(String url) {
        String h = Tab.host(url);
        return h.equals("pinimg.com") || h.endsWith(".pinimg.com");
    }

    /** The page's host repeats on every request of the page: keeps the last answer instead of rescanning it each time. */
    private static final class LastSite {
        final String raw;
        final boolean site;

        LastSite(String raw, boolean site) {
            this.raw = raw;
            this.site = site;
        }
    }

    private static volatile LastSite lastSite;

    static boolean isSite(String host) {
        // Called on every network request: direct suffix comparison, no regular expression.
        if (host == null) {
            return false;
        }
        LastSite cached = lastSite;
        if (cached != null && cached.raw == host) {
            return cached.site;
        }
        int at = 0;
        while (true) {
            int i = host.indexOf("pinterest.", at);
            if (i < 0) {
                lastSite = new LastSite(host, false);
                return false;
            }
            if (i == 0 || host.charAt(i - 1) == '.') {
                int j = i + 10;
                if (j < host.length()) {
                    boolean ok = true;
                    for (int k = j; k < host.length(); k++) {
                        char c = host.charAt(k);
                        if (!((c >= 'a' && c <= 'z') || c == '.')) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        lastSite = new LastSite(host, true);
                        return true;
                    }
                }
            }
            at = i + 1;
        }
    }

    /** Pinterest paths that are not boards (the first piece of the address). */
    private static final java.util.Set<String> NOT_BOARD = new java.util.HashSet<>(java.util.Arrays.asList(
            "pin", "search", "ideas", "today", "explore", "discover", "login", "signup", "settings", "notifications",
            "messages", "home", "following", "business", "resource", "oauth", "password", "resetpassword", "email",
            "about", "careers", "press", "blog", "developers", "help", "news", "history", "users"));

    /** Last board names already parsed: the toolbar refresh asks for the same page address over and over. */
    private static final android.util.LruCache<String, String> BOARD_CACHE = new android.util.LruCache<>(32);
    private static final String NO_BOARD = "";

    /**
     * The board name when the page is a board (/user/board/ or /user/board/section/), or null on
     * pins, searches, profiles and the rest. A section uses the board name: everything goes to the same folder.
     */
    static String boardName(String url) {
        if (url == null) {
            return null;
        }
        String hit = BOARD_CACHE.get(url);
        if (hit != null) {
            return hit.isEmpty() ? null : hit;
        }
        String out = parseBoard(url);
        // The board is never empty, so "" marks "there is no board here".
        BOARD_CACHE.put(url, out == null ? NO_BOARD : out);
        return out;
    }

    private static String parseBoard(String url) {
        if (!isSite(Tab.host(url))) {
            return null;
        }
        int s = url.indexOf("://");
        int slash = s < 0 ? -1 : url.indexOf('/', s + 3);
        if (slash < 0) {
            return null;
        }
        String path = url.substring(slash);
        int cut = path.length();
        int q = path.indexOf('?');
        if (q >= 0) {
            cut = Math.min(cut, q);
        }
        int h = path.indexOf('#');
        if (h >= 0) {
            cut = Math.min(cut, h);
        }
        List<String> parts = new ArrayList<>();
        for (String p : path.substring(0, cut).split("/")) {
            if (!p.isEmpty()) {
                parts.add(p);
            }
        }
        if (parts.size() < 2 || parts.size() > 3) {
            return null;
        }
        String user = parts.get(0), board = parts.get(1);
        if (user.startsWith("_") || board.startsWith("_") || NOT_BOARD.contains(user.toLowerCase(Locale.ROOT))) {
            return null;
        }
        return board;
    }

    private static String folderPart(String raw, String fallback) {
        String b = raw == null ? "" : raw.trim();
        try {
            b = java.net.URLDecoder.decode(b, "UTF-8");
        } catch (Exception ignored) {
            // stays as it came
        }
        b = b.replaceAll("[:*?\"<>|\\\\/\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        if (b.length() > 80) {
            b = b.substring(0, 80).trim();
        }
        if (b.isEmpty() || b.equals(".") || b.equals("..")) {
            b = fallback;
        }
        return b;
    }

    /** Board subfolder, relative to the downloads folder: "pinterest/<name>". Pinterest's custom folder already strips the "pinterest/". */
    static String boardFolder(String board) {
        return "pinterest/" + folderPart(board, "board");
    }

    /** A board with a section becomes pinterest/<board>/<section>/; a pin without a section stays in pinterest/<board>/. */
    static String sectionFolder(String board, String section) {
        String base = boardFolder(board);
        if (section == null || section.trim().isEmpty()) {
            return base;
        }
        return base + "/" + folderPart(section, "secao");
    }

    /** The original first, then 1200x and 736x, and finally the address itself. Outside pinimg, only the address. */
    static List<String> candidates(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || !raw.startsWith("https://") || !isImage(raw)) {
            out.add(raw);
            return out;
        }
        String clean = raw.indexOf('#') < 0 ? raw : raw.substring(0, raw.indexOf('#'));
        int slash = clean.indexOf('/', "https://".length());
        String path = slash < 0 ? clean : clean.substring(slash);
        int question = path.indexOf('?');
        if (question >= 0) {
            path = path.substring(0, question);
        }
        Matcher m = SIZED.matcher(path);
        if (!m.matches()) {
            out.add(clean);
            return out;
        }
        String rest = m.group(1);
        Matcher e = EXT_PATTERN.matcher(rest);
        boolean hasExt = e.find();
        String base = hasExt ? rest.substring(0, e.start()) : rest;
        String ext = hasExt ? e.group(1).toLowerCase(Locale.ROOT) : "jpg";
        LinkedHashSet<String> set = new LinkedHashSet<>(8);
        if (path.startsWith("/originals/")) {
            set.add(clean);
        }
        set.add("https://i.pinimg.com/originals/" + base + "." + ext);
        if (!"jpg".equals(ext)) {
            set.add("https://i.pinimg.com/originals/" + base + ".jpg");
        }
        if (!"png".equals(ext)) {
            set.add("https://i.pinimg.com/originals/" + base + ".png");
        }
        set.add("https://i.pinimg.com/1200x/" + rest);
        set.add("https://i.pinimg.com/736x/" + rest);
        set.add(clean);
        out.addAll(set);
        return out;
    }

    private static final java.util.concurrent.ExecutorService SIZES = java.util.concurrent.Executors.newFixedThreadPool(6);
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Pattern EXT_PATTERN = Pattern.compile("\\.([a-z0-9]+)$", Pattern.CASE_INSENSITIVE);

    private static final java.util.concurrent.ConcurrentHashMap<String, int[]> SIZE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int[] NO_SIZE = new int[]{0, 0};
    private static final android.util.LruCache<Integer, String> PHOTO_DATA = new android.util.LruCache<>(4);

    /** Releases the small caches when the system asks for memory. */
    static void trim() {
        SIZE_CACHE.clear();
        PHOTO_DATA.evictAll();
    }

    /** Width and height of the file that would be downloaded; 0 and 0 if it could not be known. */
    private static int[] sizeOf(String src) {
        int[] hit = SIZE_CACHE.get(src);
        if (hit != null) {
            return hit;
        }
        for (String url : candidates(src)) {
            if (url == null || !isImage(url)) {
                continue;
            }
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("Referer", REFERER);
                c.setRequestProperty("Range", "bytes=0-65535");
                int code = c.getResponseCode();
                if (code != 200 && code != 206) {
                    continue;
                }
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (java.io.InputStream in = c.getInputStream()) {
                    android.graphics.BitmapFactory.decodeStream(in, null, o);
                }
                if (o.outWidth > 0 && o.outHeight > 0) {
                    int[] out = new int[]{o.outWidth, o.outHeight};
                    if (SIZE_CACHE.size() > 4096) {
                        SIZE_CACHE.clear();
                    }
                    SIZE_CACHE.put(src, out);
                    return out;
                }
            } catch (java.io.IOException | RuntimeException ignored) {
                // tries the next address
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }
        if (SIZE_CACHE.size() > 4096) {
            SIZE_CACHE.clear();
        }
        SIZE_CACHE.put(src, NO_SIZE);
        return NO_SIZE;
    }

    /** What Pinterest pages can ask the app for (NeonPin object). */
    static final class Bridge {
        private final Tab tab;

        Bridge(Tab tab) {
            this.tab = tab;
        }

        private boolean ok() {
            String u = tab.url;
            String seen = lastUrl;
            if (seen != null && seen.equals(u)) {
                return lastOk;
            }
            boolean r = isSite(Tab.host(u));
            lastUrl = u;
            lastOk = r;
            return r;
        }

        private volatile String lastUrl;
        private volatile boolean lastOk;

        @JavascriptInterface
        public String keys() {
            return ok() ? Store.pinsJson(tab.act) : "[]";
        }

        /** Simple mode: the picker screen comes flat, with no gradient, shadow or animation. */
        @JavascriptInterface
        public boolean simple() {
            return ok() && Store.simple(tab.act);
        }

        /** The app theme colors, as r,g,b, so the picker screen matches it. */
        @JavascriptInterface
        public String colors() {
            return "--a:" + rgb(Ui.HONEY) + ";--b:" + rgb(Ui.PINK) + ";--t:" + rgb(Ui.TEXT) + ";--s:" + rgb(Ui.BLUSH)
                    + ";--bg:" + rgb(Ui.BG) + ";--k:" + rgb(Ui.BAR) + ";";
        }

        private static String rgb(int c) {
            return (c >> 16 & 255) + "," + (c >> 8 & 255) + "," + (c & 255);
        }

        /** The animations are off (Settings, Appearance). */
        @JavascriptInterface
        public boolean still() {
            return !Store.flag(tab.act, "pin_motion", true) || Store.simple(tab.act) || !Motion.moving();
        }

        @JavascriptInterface
        public void download(String src, String pinId, String key) {
            if (!ok() || src == null || !isImage(src)) {
                return;
            }
            String name = randomName();
            tab.act.runOnUiThread(() -> {
                Store.pinAdd(tab.act, key);
                tab.act.download(src, name, null, null, REFERER, false);
            });
        }

        /** A batch [[address, key], ...]: stores everything at once off the screen and releases the downloads little by little. */
        @JavascriptInterface
        public void downloadAll(String json) {
            if (!ok() || json == null) {
                return;
            }
            List<String> srcs = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            try {
                JSONArray all = new JSONArray(json);
                for (int i = 0; i < all.length(); i++) {
                    JSONArray one = all.getJSONArray(i);
                    if (isImage(one.getString(0))) {
                        srcs.add(one.getString(0));
                        keys.add(one.getString(1));
                    }
                }
            } catch (org.json.JSONException e) {
                return;
            }
            Store.pinsAdd(tab.act, keys);
            feed(srcs, null, 0, "");
        }

        /** The board button: a pin with a section goes to pinterest/<board>/<section>/, the rest to pinterest/<board>/. */
        @JavascriptInterface
        public void downloadBoard(String board, String json) {
            if (!ok() || json == null) {
                return;
            }
            List<String> srcs = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            List<String> folders = new ArrayList<>();
            String base = boardFolder(board);
            try {
                JSONArray all = new JSONArray(json);
                for (int i = 0; i < all.length(); i++) {
                    JSONArray one = all.getJSONArray(i);
                    if (isImage(one.getString(0))) {
                        srcs.add(one.getString(0));
                        keys.add(one.getString(1));
                        String sec = one.length() > 2 ? one.optString(2, "") : "";
                        folders.add(sectionFolder(board, sec));
                    }
                }
            } catch (org.json.JSONException e) {
                return;
            }
            Store.pinsAdd(tab.act, keys);
            feed(srcs, folders, 0, base);
        }

        /** Three at a time, with a breather in between, so the screen never waits. */
        private void feed(List<String> srcs, List<String> folders, int from, String folder) {
            if (from >= srcs.size()) {
                return;
            }
            MAIN.postDelayed(() -> {
                int end = Math.min(srcs.size(), from + 3);
                for (int i = from; i < end; i++) {
                    String f = folders != null && i < folders.size() && folders.get(i) != null && !folders.get(i).isEmpty()
                            ? folders.get(i) : folder;
                    tab.act.download(srcs.get(i), randomName(), null, null, REFERER, false, f);
                }
                feed(srcs, folders, end, folder);
            }, from == 0 ? 20 : 20);
        }

        private volatile int measuring;

        /** A little buzz on the finger. */
        @JavascriptInterface
        public void buzz() {
            tab.act.runOnUiThread(() -> {
                if (tab.web != null) {
                    tab.web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                }
            });
        }

        @JavascriptInterface
        public void measureStop() {
            measuring++;
        }

        /** Real size of each [[address, key], ...]: reads only the start of the file and returns it through __lunesized. */
        @JavascriptInterface
        public void measure(String json) {
            if (!ok() || json == null) {
                return;
            }
            int turn = ++measuring;
            try {
                JSONArray all = new JSONArray(json);
                for (int i = 0; i < all.length(); i++) {
                    String src = all.getJSONArray(i).getString(0);
                    String key = all.getJSONArray(i).getString(1);
                    int[] known = SIZE_CACHE.get(src);
                    if (known != null) {
                        // Size already known: the answer doesn't need a trip through the measuring threads.
                        report(key, known);
                        continue;
                    }
                    SIZES.execute(() -> {
                        if (turn != measuring) {
                            return;
                        }
                        report(key, sizeOf(src));
                    });
                }
            } catch (org.json.JSONException ignored) {
            }
        }

        /** Sends one measured size to the picker screen. */
        private void report(String key, int[] wh) {
            tab.act.runOnUiThread(() -> {
                if (tab.web != null && ok()) {
                    tab.web.evaluateJavascript("window.__lunesized&&window.__lunesized(" + org.json.JSONObject.quote(key) + "," + wh[0] + "," + wh[1] + ")", null);
                }
            });
        }

        /** Removes from the downloaded list: shows up as new again. */
        @JavascriptInterface
        public void forget(String key) {
            if (ok() && key != null) {
                tab.act.runOnUiThread(() -> Store.pinRemove(tab.act, key));
            }
        }

        /** Several at once (the ones picked in the sheet): saves the set once only. */
        @JavascriptInterface
        public void forgetAll(String json) {
            if (!ok() || json == null) {
                return;
            }
            List<String> keys = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) {
                    String k = a.optString(i, "");
                    if (!k.isEmpty()) {
                        keys.add(k);
                    }
                }
            } catch (org.json.JSONException e) {
                return;
            }
            if (!keys.isEmpty()) {
                tab.act.runOnUiThread(() -> Store.pinsForget(tab.act, keys));
            }
        }

        /** One of the photos as a data URL, for the picker screen background (the page cannot reach the app's resources). */
        @JavascriptInterface
        public String photo() {
            if (!ok() || Ui.THUMBS.length == 0) {
                return "";
            }
            int idx = RAND.nextInt(Ui.THUMBS.length);
            String cached = PHOTO_DATA.get(idx);
            if (cached != null) {
                return cached;
            }
            try (java.io.InputStream in = tab.act.getResources().openRawResource(Ui.THUMBS[idx])) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
                String data = "data:image/jpeg;base64," + android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
                PHOTO_DATA.put(idx, data);
                return data;
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void count(int n) {
            if (ok() && n != tab.pinCount) {
                tab.act.runOnUiThread(() -> {
                    tab.pinCount = n;
                    tab.act.changed(tab);
                });
            }
        }

        /** Percentage of the board's automatic gathering (0 to 99; 99 until it finishes). */
        @JavascriptInterface
        public void boardProgress(int pct) {
            if (ok()) {
                int v = Math.max(0, Math.min(99, pct));
                tab.act.runOnUiThread(() -> {
                    if (tab.pinBoardProgress != v) {
                        tab.pinBoardProgress = v;
                        tab.act.changed(tab);
                    }
                });
            }
        }

        /** How many board pins are already ready to download (0 = none/clearing). */
        @JavascriptInterface
        public void boardReady(int n) {
            if (ok()) {
                tab.act.runOnUiThread(() -> {
                    tab.pinBoardReady = Math.max(0, n);
                    tab.act.changed(tab);
                });
            }
        }

        /** Automatic scrolling started (1) or ended (0). */
        @JavascriptInterface
        public void auto(int on) {
            if (ok()) {
                tab.act.runOnUiThread(() -> {
                    tab.pinAuto = on == 1;
                    tab.act.changed(tab);
                });
            }
        }

        /** "Download the whole board" started (1) or ended (0). */
        @JavascriptInterface
        public void board(int on) {
            if (ok()) {
                tab.act.runOnUiThread(() -> {
                    tab.pinBoard = on == 1;
                    tab.act.changed(tab);
                });
            }
        }

        /** The picker screen opened or closed: the app's button goes away while it is open. */
        @JavascriptInterface
        public void sheet(boolean open) {
            if (ok()) {
                tab.act.runOnUiThread(() -> {
                    tab.pinSheet = open;
                    tab.act.changed(tab);
                });
            }
        }

        /** The keyboard rises when Pinterest focuses the search box by itself: goes away again. */
        @JavascriptInterface
        public void hideKeys() {
            if (ok() && System.currentTimeMillis() < tab.pinBlurUntil) {
                tab.act.runOnUiThread(tab::pinQuiet);
            }
        }

        @JavascriptInterface
        public void toast(String text) {
            tab.act.toast(text);
        }
    }

    static final String JS = """
            (function(){
            if(window.__lunepin){try{window.__luneheal&&window.__luneheal();}catch(e){}return;}window.__lunepin=1;
            var done={};try{JSON.parse(NeonPin.keys()).forEach(function(k){done[k]=1;});}catch(e){}
            // --- cleanup and load ahead ---
            var CLEAN=window.__luneclean!==false,AHEAD=window.__luneahead!==false;
            var promo={},warmed={},warmN=0,size='236x';
            var CARD=['[data-grid-item]','[role="listitem"]','[data-test-id="pinWrapper"]','[data-test-id="pin"]'];
            var LABEL=/^(sponsored|patrocinado|promoted|promovido|publicidade|anúncio)$|^(sponsored|promoted|patrocinado|promovido) (by|por) /i;
            function cardOf(img){for(var i=0;i<CARD.length;i++){var c=img.closest(CARD[i]);if(c)return c;}return null;}
            function isAd(img){
             if(!CLEAN)return false;
             var c=cardOf(img),id=pinOf(img),ad=!!(id&&promo[id]);
             if(!ad&&c){
              if(c.querySelector('[data-test-id*="romoted"],[data-test-id*="ponsor"]'))ad=true;
              else{var l=c.querySelectorAll('div,span,a');for(var i=0;i<l.length&&i<80;i++){var e=l[i];if(!e.childElementCount&&LABEL.test((e.textContent||'').trim())){ad=true;break;}}}
             }
             if(c){if(ad){c.style.visibility='hidden';c.__lunead=1;}else if(c.__lunead){c.style.visibility='';c.__lunead=0;}}
             return ad;
            }
            function purge(){
             var cut=false;bag.forEach(function(it,k){if(it.pin&&promo[it.pin]){bag.delete(k);cut=true;}});
             document.querySelectorAll('a[href*="/pin/"] img').forEach(function(im){if(promo[pinOf(im)])isAd(im);});
             if(cut)badgeLater();
            }
            // Which board each photo belongs to (by the /user/board/ path): avoids mixing suggestions when downloading a board.
            var keyBoards={},feedEnd={};
            function bpath(u){
             if(!u)return '';
             u=String(u).split('#')[0].split('?')[0];
             var p=u.split('/').filter(Boolean);
             if(p.length<2)return '';
             var a=p[0],b=p[1];
             try{a=decodeURIComponent(a);b=decodeURIComponent(b);}catch(e){}
             return (a+'/'+b).toLowerCase();
            }
            function hereBoard(){return bpath(location.pathname);}
            function noteKey(k,bp){
             if(!k||!bp)return;
             var s=keyBoards[k];
             if(!s)keyBoards[k]=bp;
             else if(('|'+s+'|').indexOf('|'+bp+'|')<0)keyBoards[k]=s+'|'+bp;
            }
            function onBoard(k,bp){
             var s=keyBoards[k];if(!s)return true;
             return ('|'+s+'|').indexOf('|'+bp+'|')>=0;
            }
            function foreign(k,bp){
             var s=keyBoards[k];if(!s)return false;
             return ('|'+s+'|').indexOf('|'+bp+'|')<0;
            }
            // The data Pinterest receives says which pins are paid, which board they belong to and where the next photos are.
            function learn(data){
             var rname='';
             try{
              var r=data&&data.resource,rr=data&&data.resource_response;
              rname=r&&r.name||'';
              if(r&&rr&&rr.status==='success'){
               var ro=r.options||{},bp=bpath(ro.board_url||'')||hereBoard(),bms=ro.bookmarks||[];
               if(r.name==='BoardContentRecommendationResource'||(r.name==='BoardFeedResource'&&bp&&(!rr.bookmark||(bms.length&&bms[bms.length-1]==='-end-')))){
                if(bp){feedEnd[bp]=1;if(boardAll&&boardAll.bp===bp)boardAll.done=true;}
               }
              }
             }catch(e){}
             var steps=0,found=false;
             (function walk(o,d){
              if(!o||typeof o!=='object'||d>12||steps++>6000)return;
              if(o.id&&o.images&&typeof o.images==='object'&&!Array.isArray(o.images)){
               var bp=o.board&&o.board.url?bpath(o.board.url):'';
               if(!bp&&(rname==='BoardFeedResource'||rname==='BoardContentRecommendationResource'))bp='!';
               if(bp){for(var ik in o.images){var iv=o.images[ik],iu=iv&&iv.url,m=iu&&RX.exec(String(iu));if(m)noteKey(m[1],bp);}}
              }
              if(o.id&&(o.is_promoted===true||o.is_downstream_promotion===true)){promo[o.id]=1;found=true;}
              else if(AHEAD&&o.images&&warmN<600){
               var im=o.images[size]||o.images['236x']||o.images['474x'],u=im&&im.url;
               if(u&&!warmed[u]){warmed[u]=1;warmN++;var x=new Image();x.decoding='async';x.src=u;}
              }
              for(var k in o){var v=o[k];if(v&&typeof v==='object')walk(v,d+1);}
             })(data,0);
             if(found&&CLEAN)purge();
            }
            function read(t){try{learn(JSON.parse(t));}catch(e){}}
            if(CLEAN||AHEAD){
             var XO=XMLHttpRequest.prototype.open;
             XMLHttpRequest.prototype.open=function(m,u){
              if(String(u).indexOf('/resource/')>=0)this.addEventListener('load',function(){var x=this;setTimeout(function(){try{if(x.responseType==='json')learn(x.response);else read(x.responseText);}catch(e){}},0);});
              return XO.apply(this,arguments);
             };
             var OF=window.fetch;
             if(OF)window.fetch=function(i){
              var u=String(i&&i.url||i),r=OF.apply(this,arguments);
              if(u.indexOf('/resource/')>=0)r.then(function(a){a.clone().text().then(read);}).catch(function(){});
              return r;
             };
             setTimeout(function(){document.querySelectorAll('script[type="application/json"]').forEach(function(s){if(s.textContent.length<3e6)read(s.textContent);});},300);
            }
            // "Open in app" notices, login requests and the Home/Search/Saved bar on top of the photos.
            var NAG=/(abrir|abra|open|continu\\w*|use|usar|get|baix\\w*|instal\\w*)[^.]{0,24}\\bapp\\b|^\\s*(log ?in|sign ?up|entrar|cadastr)|(sign ?up|log ?in|cadastre-se) (to|para)/i;
            var NAV=/(home|início|inicio|página inicial)[\\s\\S]{0,30}(search|pesquis|busca|explor)[\\s\\S]{0,30}(saved|salvos|você|voce|profile|perfil|log ?in|entrar)/i;
            function gone(e){if(e&&!e.__luneoff){e.__luneoff=1;e.style.setProperty('display','none','important');}}
            function tidy(){
             if(!CLEAN||/^\\/(login|signup|password|resetpassword)/i.test(location.pathname))return;
             var cut=false;
             document.querySelectorAll('[data-test-id*="signup" i],[data-test-id*="login-modal" i],[data-test-id*="loginModal" i],[data-test-id*="app-upsell" i],[data-test-id*="appUpsell" i],[data-test-id*="open-app" i],[data-test-id*="openApp" i],[data-test-id*="unauth" i][data-test-id*="banner" i],#credential_picker_container,iframe[src*="accounts.google.com/gsi"]').forEach(function(e){if(!e.__luneoff){gone(e);cut=true;}});
             var w=innerWidth,h=innerHeight;
             // Only thin notice bars (app/login/nav). Menu, drawer, boards panel or fullscreen are never hidden.
             [[w/2,h-20],[w/2,h-60],[w/2,h-110],[w/2,30]].forEach(function(p){
              var e=document.elementFromPoint(p[0],p[1]);
              while(e&&e!==document.body&&e!==document.documentElement){
               var s=getComputedStyle(e);
               if(s.position==='fixed'||s.position==='sticky'){
                var r=e.getBoundingClientRect(),t=(e.innerText||'').trim();
                var bar=r.width>w*0.5&&r.height>0&&r.height<=Math.min(140,h*0.3);
                var calm=!e.closest('[role=dialog],[role=menu],[role=listbox],[aria-modal=true],dialog')
                 &&!e.querySelector('[role=menu],[role=listbox],input,textarea,select,[data-test-id*="board" i],a[href*="/boards"]');
                if(bar&&calm&&t.length<400&&(NAV.test(t)||NAG.test(t))&&!e.querySelector('img[src*="pinimg.com/236x"]')){gone(e);cut=true;}
                break;
               }
               e=e.parentElement;
              }
             });
             if(cut){document.body.style.overflow='';document.documentElement.style.overflow='';}
            }
            var tidyT=0;
            function tidyLater(){
             if(tidyT||!CLEAN)return;
             tidyT=setTimeout(function(){
              tidyT=0;
              if(document.hidden)return;
              if(window.requestIdleCallback)requestIdleCallback(function(){if(!document.hidden){try{tidy();}catch(e){}}},{timeout:1200});
              else {try{tidy();}catch(e){}}
             },450);
            }
            [800,1800,3800,7200].forEach(function(ms){setTimeout(tidyLater,ms);});
            new MutationObserver(tidyLater).observe(document.documentElement,{childList:true,subtree:true});
            addEventListener('scroll',tidyLater,{passive:true});
            var st=document.createElement('style');
            st.textContent='.b2p{position:absolute;right:8px;bottom:8px;z-index:2147483000;width:30px;height:30px;border-radius:50%;background:rgba(20,14,16,.4);color:rgba(255,255,255,.92);font:600 15px/30px sans-serif;text-align:center;border:0;padding:0;margin:0;opacity:.8;box-shadow:inset 0 0 0 1px rgba(255,255,255,.18)}'
             +'.b2p:active{opacity:1;background:rgba(20,14,16,.5)}'
             +'.b2p.ok{color:#b7e4b0;background:rgba(40,90,50,.3);box-shadow:inset 0 0 0 1px rgba(183,228,176,.35)}';
            (document.head||document.documentElement).appendChild(st);
            var ST=st;
            var RX=/pinimg\\.com\\/(?:\\d+x(?:\\d+)?(?:_RS)?|originals)\\/(.+?)(\\.[a-z0-9]+)(?:\\?|$)/i;
            function src(img){
             var ss=img.srcset,best=img.currentSrc||img.src,w=0;
             if(ss){ss.split(',').forEach(function(p){var a=p.trim().split(/\\s+/),n=parseFloat(a[1])||0;if(a[0]&&n>=w){w=n;best=a[0];}});}
             return best;
            }
            function keyOf(img){var m=RX.exec(img.currentSrc||img.src||(img.srcset||'').split(' ')[0]||'');return m?m[1]:null;}
            function big(img,r){return (r.width>=100&&r.height>=100)||((img.naturalWidth||0)>=150&&(img.naturalHeight||0)>=150);}
            function pinOf(img){var a=img.closest('a[href*="/pin/"]'),m=a&&/\\/pin\\/(\\d+)/.exec(a.getAttribute('href'));if(!m)m=/\\/pin\\/(\\d+)/.exec(location.pathname);return m?m[1]:'';}
            // Everything that already appeared on screen: Pinterest removes what leaves view from the DOM, so we keep it here.
            var bag=new Map(),bagCap=1500;
            function badge(){
             var n=0;bag.forEach(function(it){if(!done[it.k])n++;});NeonPin.count(n);
            }
            var badgeT=0;
            function badgeLater(){if(badgeT)return;badgeT=setTimeout(function(){badgeT=0;try{badge();}catch(e){}},250);}
            function send(img,btn){
             var k=keyOf(img);if(!k)return false;
             NeonPin.download(src(img),pinOf(img),k);done[k]=1;badge();
             if(btn){btn.className='b2p ok';btn.textContent='\\u2713';NeonPin.toast('going to fetch ✧');}
             return true;
            }
            // Each image is handled once, when it gets near the screen. The rectangle comes from the observer (without forcing layout).
            function handle(img,rect){
             var r=rect||img.getBoundingClientRect(),k=keyOf(img);
             if(!k||!big(img,r)){
              if(!img.__lunew){img.__lunew=1;img.addEventListener('load',function(){img.__lunew=0;handle(img);},{once:true});}
              return;
             }
             img.__lunek=k;
             if(isAd(img)){bag.delete(k);badgeLater();return;}
             if(AHEAD){img.loading='eager';var sz=/pinimg\\.com\\/(\\d+x)\\//.exec(img.currentSrc||img.src||'');if(sz&&sz[1]!=='75x')size=sz[1];}
             var host=img.parentElement;
             if(host){
              var b=img.__luneb;
              if(!b||!b.isConnected){
               if(host.__lunepos!==1){host.__lunepos=1;if(getComputedStyle(host).position==='static')host.style.position='relative';}
               b=document.createElement('button');b.type='button';
               b.addEventListener('click',(function(img,b){return function(e){e.preventDefault();e.stopPropagation();send(img,b);};})(img,b));
               host.appendChild(b);img.__luneb=b;
              }
              var on=!!done[k];b.className=on?'b2p ok':'b2p';b.textContent=on?'\\u2713':'\\u2193';
             }
             if(!bag.has(k)){
              if(boardAll&&foreign(k,boardAll.bp))return;
              if(bag.size>=bagCap)bag.delete(bag.keys().next().value);
              bag.set(k,{k:k,src:src(img),thumb:img.currentSrc||img.src||src(img),pin:pinOf(img),w:img.naturalWidth||r.width,h:img.naturalHeight||r.height});
              badgeLater();
             }
            }
            function marks(){
             document.querySelectorAll('.b2p').forEach(function(b){
              var im=b.parentElement&&b.parentElement.querySelector('img'),k=im&&keyOf(im),on=k&&done[k];
              b.className=on?'b2p ok':'b2p';b.textContent=on?'\\u2713':'\\u2193';
             });
            }
            var seen=new WeakSet(),vis=new Set(),queue=[],qt=0;
            var idle=window.requestIdleCallback?function(f){return requestIdleCallback(f,{timeout:200});}:function(f){return setTimeout(f,40);};
            // The work goes in short slices, so scrolling never waits for us.
            function flush(){
             qt=0;var t0=performance.now();
             while(queue.length&&performance.now()-t0<6){var it=queue.shift();if(it[0].isConnected)handle(it[0],it[1]);}
             if(queue.length)qt=idle(flush);
            }
            var io=new IntersectionObserver(function(es){
             es.forEach(function(e){
              if(e.isIntersecting){vis.add(e.target);queue.push([e.target,e.boundingClientRect]);}else vis.delete(e.target);
             });
             if(queue.length&&!qt)qt=idle(flush);
            },{rootMargin:'400px 0px'});
            function watchIn(root){
             var imgs=root.nodeType===1&&root.tagName==='IMG'?[root]:root.querySelectorAll?root.querySelectorAll('img[src*="pinimg.com"],img[srcset*="pinimg.com"]'):[];
             for(var i=0;i<imgs.length;i++){var im=imgs[i];if(!seen.has(im)){seen.add(im);io.observe(im);}}
            }
            function watchNew(){watchIn(document);}
            var ICON='<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11"/><path d="M7 11l5 5 5-5"/><path d="M5 20h14"/></svg>';
            var CHECK='<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 20.5C5.5 15.8 2.8 12.4 2.8 8.9A4.9 4.9 0 0 1 12 6.7a4.9 4.9 0 0 1 9.2 2.2c0 3.5-2.7 6.9-9.2 11.6z"/></svg>';
            function ic(d,sw){return '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="'+(sw||1.9)+'" stroke-linecap="round" stroke-linejoin="round">'+d+'</svg>';}
            var I_X=ic('<path d="M7 7l10 10M17 7L7 17"/>');
            var I_TRASH=ic('<path d="M4.5 7h15M9.5 7V5.2A1.2 1.2 0 0 1 10.7 4h2.6a1.2 1.2 0 0 1 1.2 1.2V7M6.5 7l.8 11.2A1.8 1.8 0 0 0 9.1 20h5.8a1.8 1.8 0 0 0 1.8-1.8L17.5 7M10 11v5M14 11v5"/>');
            var I_ALL=ic('<circle cx="12" cy="12" r="8.5"/><path d="M8.3 12.4l2.5 2.5 5-5.4"/>');
            var I_NONE=ic('<circle cx="12" cy="12" r="8.5" stroke-dasharray="2.6 3.2"/>');
            var I_INV=ic('<path d="M7 4v13M4 14l3 3 3-3M17 20V7M14 10l3-3 3 3"/>');
            var I_GRID=ic('<rect x="3.5" y="3.5" width="7" height="7" rx="2"/><rect x="13.5" y="3.5" width="7" height="7" rx="2"/><rect x="3.5" y="13.5" width="7" height="7" rx="2"/><rect x="13.5" y="13.5" width="7" height="7" rx="2"/>');
            var I_ROW=ic('<rect x="6" y="7.5" width="12" height="9" rx="2.4"/><path d="M9.5 3.8L12 2.5l2.5 1.3M9.5 20.2l2.5 1.3 2.5-1.3"/>');
            var I_NEW=ic('<path d="M11 3.5l1.9 5.6 5.6 1.9-5.6 1.9L11 18.5l-1.9-5.6L3.5 11l5.6-1.9z"/><path d="M18.5 16v5M16 18.5h5"/>');
            var I_MINE=ic('<path d="M5 12.5l4.2 4.2L19 7"/><path d="M5 20.5h14"/>',2.2);
            var I_BACK=ic('<path d="M8.5 5L4.5 9l4 4"/><path d="M4.5 9h9.500a5 5 0 0 1 0 10H8"/>');
            var I_SMALL=ic('<rect x="3.5" y="3.5" width="17" height="17" rx="4" stroke-dasharray="3 3"/><rect x="8.5" y="8.5" width="7" height="7" rx="2" fill="currentColor"/>');
            // Real size of each photo (measured once only).
            var dim={},SMALL=600;
            var SHEET='<style>'
             +'*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;touch-action:pan-y;user-select:none;-webkit-user-select:none}.i img{pointer-events:none}'
             +'.w{position:fixed;inset:0;background:rgb(var(--bg));font-family:sans-serif;color:rgb(var(--t));animation:rise .34s cubic-bezier(.2,.9,.3,1)}@keyframes rise{from{opacity:0;transform:translateY(36px)}}'
             +'.p{position:absolute;inset:0;display:flex;flex-direction:column;overflow:hidden}'
             // the header is a night sky that melts into the photos
             +'.h{position:absolute;left:0;right:0;top:0;z-index:2;padding:14px 12px 22px 18px;height:138px;background:radial-gradient(70% 120% at 88% 0,rgba(var(--a),.42),transparent 70%),linear-gradient(rgb(var(--bg)) 72%,rgba(var(--bg),0));pointer-events:none}.h>*{pointer-events:auto}'
             +'.h::before,.h::after{content:"";position:absolute;inset:0;pointer-events:none;background:radial-gradient(1px 1px at 12% 18%,rgb(var(--t)),transparent),radial-gradient(1.4px 1.4px at 34% 40%,rgb(var(--t)),transparent),radial-gradient(1px 1px at 52% 14%,rgb(var(--t)),transparent),radial-gradient(1.6px 1.6px at 71% 46%,rgb(var(--t)),transparent),radial-gradient(1px 1px at 90% 28%,rgb(var(--t)),transparent);opacity:.7;animation:tw 3.4s ease-in-out infinite alternate}'
             +'.h::after{transform:scaleX(-1) translateY(9px);animation-delay:-1.7s;animation-duration:4.6s}@keyframes tw{to{opacity:.15}}'
             +'.ti{position:absolute;left:20px;top:15px;font:400 27px/40px serif;color:rgb(var(--t));z-index:1}.h .view{position:absolute;right:12px;top:14px;z-index:1}.h .flt{position:absolute;right:58px;top:14px;z-index:1;font:600 12px sans-serif}'
             +'.ic{width:44px;height:44px;border:0;border-radius:50%;background:none;color:rgb(var(--t));display:flex;align-items:center;justify-content:center;padding:0;flex:none;transition:transform .16s,background .2s}'
             +'.ic:active{transform:scale(.84);background:rgba(var(--a),.3)}.h .ic{width:42px;height:42px}.ic.lit{background:rgb(var(--a));color:rgb(var(--k))}.ic.clr{color:#ff7a8a}'
             +'.wh{position:absolute;left:8px;bottom:8px;z-index:1;padding:4px 9px;border-radius:12px;background:rgba(var(--k),.86);color:rgb(var(--t));font:500 11px sans-serif}'
             +'.g{position:relative;flex:1;overflow-y:auto;overflow-x:hidden;overscroll-behavior:contain;padding:122px 8px 116px;scrollbar-width:none}.g::-webkit-scrollbar{display:none}'
             +'.cols{position:relative}.cols .c{position:absolute}.cols .i{height:100%}'
             // what stays out shrinks and fades; what goes is whole
             +'.i{position:relative;width:100%;height:0;border-radius:20px;overflow:hidden;background:rgba(var(--t),.07);transform:scale(.9);opacity:.42;transition:transform .26s cubic-bezier(.3,1.5,.5,1),opacity .2s}.c.on .i{transform:none;opacity:1}.c:active .i{transform:scale(.95)}'
             +'.i img{position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover;display:block;transition:opacity .22s}.i img.wait{opacity:0}'
             +'.first .c{animation:in .42s cubic-bezier(.2,.9,.3,1) backwards}@keyframes in{from{opacity:0;transform:translateY(44px) scale(.92)}}'
             +'.g.v{display:flex;flex-direction:column;gap:12px;scroll-snap-type:y mandatory;scroll-padding:122px 0 116px;padding:122px 12px 116px}'
             +'.g.v .c{flex:none;height:100%;width:100%;margin:0;scroll-snap-align:start;scroll-snap-stop:always}'
             +'.g.v .i{height:100%!important;padding-top:0!important;border-radius:28px}'
             +'.g.v .i img{object-fit:contain}.g.v .m{width:44px;height:44px;right:14px;top:14px}'
             +'.pos{position:absolute;left:16px;top:16px;z-index:1;background:rgba(var(--bg),.78);color:rgb(var(--t));font:500 13px sans-serif;padding:6px 13px;border-radius:15px;display:none}.g.v .pos{display:block}'
             +'.tb{position:absolute;left:12px;top:66px;display:flex;gap:4px;z-index:1}'
             +'.tb button{border:0;border-radius:18px;height:36px;padding:0 14px;display:flex;align-items:center;gap:7px;background:none;color:rgba(var(--t),.68);font:500 14px sans-serif;white-space:nowrap;transition:background .2s,color .2s}.tb b{font-weight:500;opacity:.66}'
             +'.tb button.on{background:rgba(var(--a),.26);color:rgb(var(--t))}'
             +'.m{position:absolute;right:8px;top:8px;width:28px;height:28px;border-radius:50%;color:transparent;display:flex;align-items:center;justify-content:center;z-index:1;box-shadow:inset 0 0 0 2px rgba(255,255,255,.9),0 0 0 1px rgba(0,0,0,.18)}.m svg{width:58%;height:58%}.c.on .m{background:rgb(var(--a));color:rgb(var(--k));box-shadow:0 2px 8px rgba(0,0,0,.35)}.pp .m{animation:pop .34s cubic-bezier(.3,1.9,.5,1)}@keyframes pop{from{transform:scale(.3) rotate(-40deg)}}'
             +'.dn{position:absolute;left:8px;bottom:8px;z-index:1;width:30px;height:30px;border-radius:50%;display:flex;align-items:center;justify-content:center;background:rgb(var(--k));color:rgb(var(--a))}.dn svg{width:18px;height:18px}'
             +'.d{position:absolute;left:0;right:0;bottom:0;z-index:2;padding:44px 0 18px;display:flex;justify-content:center;pointer-events:none;background:linear-gradient(rgba(var(--bg),0),rgb(var(--bg)))}'
             +'.dk{pointer-events:auto;display:flex;align-items:center;gap:4px;padding:6px;border-radius:32px;background:rgb(var(--k));box-shadow:0 10px 30px rgba(0,0,0,.4);animation:dock .5s .12s cubic-bezier(.2,1.3,.4,1) backwards}@keyframes dock{from{transform:translateY(90px)}}'
             +'.go{position:relative;overflow:hidden;height:52px;padding:0 24px 0 20px;border:0;border-radius:26px;background:rgb(var(--a));color:rgb(var(--k));display:flex;align-items:center;justify-content:center;gap:9px;font:600 16px sans-serif;transition:transform .16s,opacity .2s}'
             +'.go::after{content:"";position:absolute;top:0;bottom:0;left:-40%;width:30%;background:linear-gradient(100deg,transparent,rgba(255,255,255,.5),transparent);animation:shine 4.5s 1s infinite}@keyframes shine{0%{left:-40%}22%,100%{left:120%}}'
             +'.go:active{transform:scale(.94)}.go:disabled,.fg:disabled{opacity:.4}.go:disabled::after{display:none}.go svg{width:21px;height:21px}.go span{display:inline-block;min-width:1ch}'
             +'.fg{display:none;align-items:center;justify-content:center;width:44px;height:44px;padding:0;border:0;border-radius:50%;background:none;color:rgb(var(--t))}.fg.s{display:flex}.mine .inv{display:none}'
             +'</style>';
            var SIMPLE=''
             +'.w{background:rgb(var(--bg))}*{animation:none!important;transition:none!important}'
             +'.i,.g.v .i{border-radius:8px}.h::before,.h::after,.go::after{display:none}'
             +'.dk{box-shadow:none}'
             ;
            // With the animations off: everything in place, right away.
            var STILL='*,*::before,*::after{animation:none!important;transition:none!important}.go::after{display:none}';
            // What was unchecked is kept: closing and opening the screen does not re-check it.
            var off={};
            function pick(items){
             var host=document.createElement('div');host.id='b2sheet';
             // The outer element has to sit above Pinterest's own bar.
             host.style.cssText='position:fixed;left:0;top:0;right:0;bottom:0;z-index:2147483647';
             var sh=host.attachShadow({mode:'open'});
             var still=false;try{still=NeonPin.still();}catch(e){}
             var css=SHEET;try{if(NeonPin.simple())css=SHEET.replace('</style>',SIMPLE+'</style>');if(still)css=css.replace('</style>',STILL+'</style>');css=css.replace('<style>','<style>:host{'+NeonPin.colors()+'}');}catch(e){}
             sh.innerHTML=css+'<div class="w"><div class="p"><div class="h"><div class="ti"></div><button class="ic flt" aria-label="List small ones"></button><div class="tb"></div><button class="ic view" aria-label="Switch between grid and feed"></button></div><div class="g"></div><div class="d"><div class="dk"><button class="ic all" aria-label="Select or deselect all"></button><button class="ic inv" aria-label="Invert selection">'+I_INV+'</button><button class="fg" aria-label="Forget selected">'+I_BACK+'</button><button class="go"></button><button class="ic clr" aria-label="Clear list">'+I_TRASH+'</button></div></div></div></div>';
             var w=sh.querySelector('.w'),g=sh.querySelector('.g'),go=sh.querySelector('.go'),fg=sh.querySelector('.fg'),all=sh.querySelector('.all'),clr=sh.querySelector('.clr'),inv=sh.querySelector('.inv'),tb=sh.querySelector('.tb'),view=sh.querySelector('.view'),flt=sh.querySelector('.flt'),ti=sh.querySelector('.ti');
             var sel=items.map(function(it){return !done[it.k]&&!off[it.k];}),cells=[];
             var nDone=items.filter(function(it){return !!done[it.k];}).length,tab=nDone===items.length&&nDone?1:0;
             // 0 new, 1 already downloaded, 2 small (only with the filter on; it is just a list, they stay in the new ones)
             var fon=false;try{fon=localStorage.getItem('b2small')==='1';}catch(e){}
             function tiny(k){var d=dim[k];return !!d&&d[0]>0&&Math.min(d[0],d[1])<SMALL;}
             function grp(i){return done[items[i].k]?1:0;}
             function has(i,t){return t===2?fon&&!done[items[i].k]&&tiny(items[i].k):grp(i)===t;}
             function vis(i){return has(i,tab);}
             function count(t){var n=0;for(var i=0;i<items.length;i++)if(has(i,t))n++;return n;}
             function tabs_(){var l=[0];if(fon&&count(2))l.push(2);if(nDone)l.push(1);return l;}
             var mode='grid';try{if(localStorage.getItem('b2mode')==='row')mode='row';}catch(e){}
             function paint(i){var c=cells[i],n=sel[i]?'c on':'c';if(c&&c.className!==n)c.className=n;}
             function upd(){
              var n=0,tot=0,all_=0;
              for(var i=0;i<items.length;i++){if(sel[i]){all_++;delete off[items[i].k];}else off[items[i].k]=1;if(vis(i)){tot++;if(sel[i])n++;}}
              if(num.textContent!==''+all_){num.textContent=all_;if(!still&&num.animate)num.animate([{transform:'translateY(9px)',opacity:0},{transform:'none',opacity:1}],{duration:200,easing:'ease-out'});}go.disabled=!all_;
              ti.textContent=all_?all_+' of '+items.length+' chosen':'Nothing chosen';
              fg.disabled=!n;
              var a_=n===tot;if(all.__a!==a_){all.__a=a_;all.innerHTML=a_?I_ALL:I_NONE;}
             }
             // The photo changes first; the numbers come right after, without holding the tap.
             var lt=0;function later(){if(!lt)lt=requestAnimationFrame(function(){setTimeout(function(){lt=0;upd();},0);});}
             function heads(){
              var H=['New','Downloaded','Small'],nS=fon?count(2):0;
              tb.innerHTML=tabs_().map(function(t){
               return '<button data-t="'+t+'" class="t'+t+(tab===t?' on':'')+'" aria-label="'+H[t]+'">'+H[t]+' <b>'+(t===2?nS:t===1?nDone:items.length-nDone)+'</b></button>';
              }).join('');
              fltPaint();
              fg.className='fg'+(tab===1?' s':'');fg.parentNode.className='dk'+(tab===1?' mine':'');
              view.innerHTML=mode==='grid'?I_ROW:I_GRID;
             }
             function left(){var n=0;for(var i=0;i<items.length;i++)if(!done[items[i].k]&&!dim[items[i].k])n++;return n;}
             function fltPaint(){
              var l=fon?left():0,t=items.length-nDone;
              flt.className='ic flt'+(fon?' lit':'');
              flt.innerHTML=l&&t?Math.floor(100*(t-l)/t)+'%':I_SMALL;
             }
             function ask(){
              var l=[];items.forEach(function(it){if(!done[it.k]&&!dim[it.k])l.push([it.src,it.k]);});
              if(l.length)NeonPin.measure(JSON.stringify(l));
             }
             var touching=false,stale=0,ghost=null;
             // The sizes arrive gradually: the list only tidies itself from time to time, and never with a finger on the screen.
             function settle(){stale=0;if(!host.isConnected||!fon)return;if(touching){stale=setTimeout(settle,600);return;}build(true);}
             window.__lunesized=function(k,w0,h0){
              dim[k]=[w0,h0];if(!host.isConnected||!fon)return;
              fltPaint();
              if(tiny(k)&&!stale)stale=setTimeout(settle,900);
             };
             flt.addEventListener('click',function(){
              fon=!fon;try{localStorage.setItem('b2small',fon?'1':'0');}catch(e){}
              if(!fon&&tab===2)tab=0;
              build();
              if(fon){if(left()){NeonPin.toast('measuring the photos… the small ones get a list of their own too');ask();}else if(!count(2))NeonPin.toast('no small ones around here ✧');}
              else NeonPin.measureStop();
             });
             function repaint(){for(var i=0;i<cells.length;i++)paint(i);upd();}
             go.innerHTML=ICON+'<i style="font-style:normal">Download</i><span></span>';var num=go.querySelector('span');
             var closed=false;
             function close(){
              if(closed)return;closed=true;
              window.removeEventListener('popstate',close);NeonPin.measureStop();NeonPin.sheet(false);
              if(still||!w.animate){host.remove();return;}
              host.style.pointerEvents='none';
              w.animate([{opacity:1,transform:'none'},{opacity:0,transform:'translateY(40px)'}],{duration:170,easing:'ease-in',fill:'forwards'});
              setTimeout(function(){host.remove();},170);
             }
             // The chosen photos in view fly into the button, one after the other, and the screen closes behind them.
             function fly(then){
              if(still||!w.animate||mode==='row'){then();return;}
              var b=go.getBoundingClientRect(),bx=b.left+b.width/2,by=b.top+b.height/2,k=0;
              for(var i=0;i<cells.length&&k<24;i++){
               var c=cells[i];if(!c||!sel[i])continue;
               var r=c.getBoundingClientRect();if(r.bottom<60||r.top>innerHeight)continue;
               c.style.zIndex=5;
               c.animate([{transform:'none',opacity:1},{transform:'translate('+(bx-r.left-r.width/2)+'px,'+(by-r.top-r.height/2)+'px) scale(.08)',opacity:.5}],{duration:430,delay:k*16,easing:'cubic-bezier(.5,0,.8,.5)',fill:'forwards'});
               k++;
              }
              go.animate([{transform:'none'},{transform:'scale(1.12)'},{transform:'none'}],{duration:300,delay:330+k*16});
              setTimeout(then,k?500+k*16:0);
             }
             // Only what is near the view exists on screen: positions are calculations, and photos come and go as you scroll.
             var buildId=0,place=null,top_=0,mute=0,held=-1,COLS=3;try{COLS=Math.min(4,Math.max(2,+localStorage.getItem('b2cols')||3));}catch(e){}
             function cell(i,num_,tot){
              var it=items[i],c=document.createElement('div'),f=document.createElement('div'),im=document.createElement('img'),m=document.createElement('span');
              im.decoding='async';if(mode==='row')im.loading='lazy';im.src=mode==='row'?(it.src||it.thumb):COLS===2?it.thumb.replace('/236x/','/474x/'):it.thumb;
              if(!still&&!im.complete){im.className='wait';im.onload=im.onerror=function(){im.className='';};}
              m.className='m';m.innerHTML=CHECK;f.className='i';f.appendChild(im);f.appendChild(m);
              if(mode==='row'){var po=document.createElement('span');po.className='pos';po.textContent=num_+' / '+tot;f.appendChild(po);}
              if(done[it.k]){var dn=document.createElement('span');dn.className='dn';dn.innerHTML=I_MINE;f.appendChild(dn);}
              else if(tab===2){var wh=document.createElement('span');wh.className='wh';wh.textContent=dim[it.k][0]+' × '+dim[it.k][1];f.appendChild(wh);}
              c.appendChild(f);c.className=sel[i]?'c on':'c';
              c.addEventListener('click',function(){if(Date.now()<mute)return;sel[i]=!sel[i];c.className=sel[i]?'c on pp':'c';later();});
              return c;
             }
             function draw(){
              if(!place)return;
              var y=g.scrollTop-top_,v=g.clientHeight||innerHeight,lo=y-v*1.5,hi=y+v*3,add=document.createDocumentFragment();
              for(var q=0;q<place.list.length;q++){
               var r=place.list[q],in_=r.y<hi&&r.y+r.h>lo,c=cells[r.i];
               if(in_&&!c){c=cells[r.i]=cell(r.i);c.style.cssText='left:'+r.x+'px;top:'+r.y+'px;width:'+place.w+'px;height:'+r.h+'px';add.appendChild(c);}
               else if(!in_&&c&&r.i!==held){c.remove();cells[r.i]=null;}
              }
              place.box.appendChild(add);
             }
             function build(keep){
              var was=g.scrollTop;if(tabs_().indexOf(tab)<0)tab=0;
              heads();upd();
              // with a finger on the screen, the old grid stays hidden until it leaves: without it the gesture would die midway
              if(touching&&place&&!ghost){ghost=place.box;ghost.style.display='none';}
              Array.from(g.childNodes).forEach(function(x){if(x!==ghost)x.remove();});
              cells=[];place=null;g.className=mode==='row'?'g v':'g';
              var token=++buildId,list=[];
              for(var i=0;i<items.length;i++)if(vis(i))list.push(i);
              if(mode==='grid'){
               var gap=7,w_=(g.clientWidth-16-gap*(COLS-1))/COLS,colH=[],box=document.createElement('div');box.className='cols';top_=122;
               for(var z=0;z<COLS;z++)colH.push(0);
               place={w:w_,box:box,list:list.map(function(i){
                var it=items[i],ratio=it.w&&it.h?Math.min(1.9,Math.max(0.6,it.h/it.w)):1,k=0;
                for(var z=1;z<COLS;z++)if(colH[z]<colH[k]-0.5)k=z;
                var r={i:i,x:k*(w_+gap),y:colH[k],h:ratio*w_};
                colH[k]+=r.h+gap;return r;
               })};
               box.style.height=Math.max.apply(null,colH)+'px';g.appendChild(box);g.scrollTop=keep?was:0;draw();
               return;
              }
              var next=0;
              (function slice(n){
               if(token!==buildId)return;
               var fr=document.createDocumentFragment(),end=Math.min(list.length,next+n);
               for(;next<end;next++)fr.appendChild(cells[list[next]]=cell(list[next],next+1,list.length));
               g.appendChild(fr);
               if(next<list.length)requestAnimationFrame(function(){slice(30);});
              })(4);
              if(keep)g.scrollTop=was;
             }
             // Holding and dragging marks along the finger's path; reaching the edge, the list moves by itself. With two fingers, changes the columns.
             var moved=0,hold=0,drag=false,val=false,hx=0,hy=0,lx=0,ly=0,roll=0,pinch=0;
             function at(x,y){
              if(!place)return -1;
              var b=place.box.getBoundingClientRect(),px=x-b.left,py=y-b.top;
              for(var q=0;q<place.list.length;q++){var r=place.list[q];if(px>=r.x&&px<=r.x+place.w&&py>=r.y&&py<=r.y+r.h)return r.i;}
              return -1;
             }
             function mark(i){if(i>=0&&sel[i]!==val){sel[i]=val;var c=cells[i];if(c)c.className=val?'c on pp':'c';later();}}
             function sweep(x,y){
              var n=Math.max(1,Math.ceil(Math.max(Math.abs(x-lx),Math.abs(y-ly))/24));
              for(var z=1;z<=n;z++)mark(at(lx+(x-lx)*z/n,ly+(y-ly)*z/n));
              lx=x;ly=y;
             }
             function edge(){
              if(!drag){roll=0;return;}
              var h=innerHeight,up=170-ly,dn=ly-(h-130),v=up>0?-up:dn>0?dn:0;
              if(v){g.scrollTop+=Math.max(-22,Math.min(22,v*0.22));mark(at(lx,ly));}
              roll=requestAnimationFrame(edge);
             }
             function gapOf(e){var a=e.touches[0],b=e.touches[1];return Math.hypot(a.clientX-b.clientX,a.clientY-b.clientY);}
             function cols_(n,y){
              n=Math.min(4,Math.max(2,n));if(n===COLS)return;
              // the photo that was between the fingers stays in the same place
              var i=-1;for(var dx=0;i<0&&dx<innerWidth;dx+=40)i=at(dx+20,y);
              COLS=n;try{localStorage.setItem('b2cols',n);}catch(e){}
              NeonPin.buzz();build();
              if(i>=0)for(var q=0;q<place.list.length;q++)if(place.list[q].i===i){g.scrollTop=place.list[q].y+top_+place.list[q].h/2-y;draw();break;}
             }
             function drop(){clearTimeout(hold);hold=0;touching=false;pinch=0;held=-1;if(ghost){ghost.remove();ghost=null;}if(drag){drag=false;mute=Date.now()+350;}}
             g.addEventListener('touchstart',function(e){
              touching=true;clearTimeout(hold);hold=0;if(!place)return;
              if(e.touches.length===2){if(drag)drop();pinch=gapOf(e);mute=Date.now()+60000;return;}
              var t=e.touches[0],i=at(t.clientX,t.clientY);hx=lx=t.clientX;hy=ly=t.clientY;held=i;
              // stopping the scroll with the finger does not count as holding
              if(i>=0&&Date.now()-moved>150)hold=setTimeout(function(){
               hold=0;drag=true;st=0;val=!sel[i];NeonPin.buzz();mark(i);if(!roll)roll=requestAnimationFrame(edge);
              },320);
             },{passive:true});
             g.addEventListener('touchmove',function(e){
              if(pinch&&e.touches.length===2){
               if(e.cancelable)e.preventDefault();
               var d=gapOf(e),k=d/pinch,y=(e.touches[0].clientY+e.touches[1].clientY)/2;
               if(k>1.28){pinch=d;cols_(COLS-1,y);}else if(k<0.78){pinch=d;cols_(COLS+1,y);}
               return;
              }
              var t=e.touches[0];
              if(drag){if(e.cancelable)e.preventDefault();sweep(t.clientX,t.clientY);return;}
              if(hold&&Math.max(Math.abs(t.clientX-hx),Math.abs(t.clientY-hy))>9){clearTimeout(hold);hold=0;}
             },{passive:false});
             function lift(e){var two=pinch;if(e.touches.length&&two)return;drop();if(two)mute=Date.now()+350;}
             g.addEventListener('touchend',lift);g.addEventListener('touchcancel',lift);
             w.addEventListener('contextmenu',function(e){e.preventDefault();});
             var dq=0;
             g.addEventListener('scroll',function(){if(place&&!dq)dq=requestAnimationFrame(function(){dq=0;draw();});},{passive:true});
             g.addEventListener('scroll',function(){moved=Date.now();},{passive:true});
             function turned(){if(!host.isConnected){window.removeEventListener('resize',turned);return;}if(place)build();}
             window.addEventListener('resize',turned);
             view.addEventListener('click',function(){
              mode=mode==='grid'?'row':'grid';try{localStorage.setItem('b2mode',mode);}catch(e){}
              build();g.scrollTo(0,0);
             });
             all.addEventListener('click',function(){var v=!sel.every(function(s_,i){return !vis(i)||s_;});sel=sel.map(function(s_,i){return vis(i)?v:s_;});repaint();});
             inv.addEventListener('click',function(){sel=sel.map(function(v,i){return vis(i)?!v:v;});repaint();});
             tb.addEventListener('click',function(e){var b=e.target.closest&&e.target.closest('button');if(!b)return;tab=+b.getAttribute('data-t');build();g.scrollTo(0,0);});
             fg.addEventListener('click',function(){
              var c=0,fk=[];items.forEach(function(it,i){if(vis(i)&&sel[i]){fk.push(it.k);delete done[it.k];sel[i]=false;nDone--;c++;}});
              if(!c)return;
              if(fk.length){if(NeonPin.forgetAll)NeonPin.forgetAll(JSON.stringify(fk));else fk.forEach(function(k){NeonPin.forget(k);});}
              badge();marks();
              NeonPin.toast(c+(c==1?' is back in the new list ♡':' are back in the new list ♡'));
              if(!nDone)tab=0;build();g.scrollTo(0,0);
             });
             // Swiping sideways changes tab: left goes to "yours already", right goes back to "new".
             var sx=0,sy=0,st=0;
             w.addEventListener('touchstart',function(e){var t=e.touches[0];sx=t.clientX;sy=t.clientY;st=e.touches.length===1?Date.now():0;},{passive:true});
             w.addEventListener('touchend',function(e){
              if(!st||Date.now()-st>700)return;
              var t=e.changedTouches[0],dx=t.clientX-sx,dy=t.clientY-sy;
              if(Math.abs(dx)<60||Math.abs(dx)<Math.abs(dy)*1.6)return;
              var l=tabs_(),to=l[l.indexOf(tab)+(dx<0?1:-1)];if(to===undefined)return;
              tab=to;g.style.transition='none';g.style.opacity='0';g.style.transform='translateX('+(dx<0?'40px':'-40px')+')';
              build();g.scrollTo(0,0);
              requestAnimationFrame(function(){g.style.transition='opacity .18s,transform .18s';g.style.opacity='1';g.style.transform='none';});
             },{passive:true});
             // Tapping anywhere empty (outside the images and buttons) closes.
             w.addEventListener('click',function(e){
              // The buttons swap their own icon when clicked (the target leaves the page): looks at the click path, which was fixed before.
              var path=e.composedPath?e.composedPath():[e.target],hit=false;
              for(var i=0;i<path.length;i++){var el=path[i];if(el===w)break;if(el.classList&&(el.classList.contains('c')||el.classList.contains('ic')||el.classList.contains('go')||el.classList.contains('fg')||el.tagName==='BUTTON')){hit=true;break;}}
              if(!hit&&Date.now()>=mute)close();
             });
             clr.addEventListener('click',function(){off={};bag.clear();badge();close();NeonPin.toast('nice clean list ✧');});
             go.addEventListener('click',function(){
              var l=[];items.forEach(function(it,i){if(sel[i]){l.push([it.src,it.k]);done[it.k]=1;}});var n=l.length;
              if(closed||go.__sent)return;go.__sent=1;
              if(n)NeonPin.downloadAll(JSON.stringify(l));badge();fly(close);NeonPin.toast(n?('going to fetch '+n+(n==1?' little find':' little finds')+' ♡'):'you did not pick anything, huh');marks();
             });
             window.addEventListener('popstate',close);
             document.documentElement.appendChild(host);NeonPin.sheet(true);build();if(fon)ask();
             if(!still){
              // only on opening: the photos arrive in a cascade
              g.classList.add('first');var q0=0;cells.forEach(function(c){if(c)c.style.animationDelay=Math.min(q0++,16)*30+'ms';});
              setTimeout(function(){g.classList.remove('first');},1000);
             }
            }
            function visibleItems(){
             var imgs=document.querySelectorAll('img[src*="pinimg.com"],img[srcset*="pinimg.com"]'),out=[],seen={};
             for(var i=0;i<imgs.length;i++){
              var img=imgs[i],r=img.getBoundingClientRect(),k=keyOf(img);
              if(!k||seen[k]||!big(img,r)||r.bottom<0||r.top>innerHeight)continue;
              seen[k]=1;if(!isAd(img))out.push({k:k,src:src(img),thumb:img.currentSrc||img.src||src(img),pin:pinOf(img),w:img.naturalWidth||r.width,h:img.naturalHeight||r.height});
             }
             return out;
            }
            // Everything gathered while scrolling; if it gathered nothing, falls back to what is on screen.
            window.__luneopen=function(){
             var items=Array.from(bag.values());
             if(!items.length)items=visibleItems();
             if(!items.length){NeonPin.toast('nothing here yet… scroll a little ✧');return;}
             pick(items);
            };
            // Downloads everything gathered (or what is in view) at once, without opening the picker screen.
            window.__luneall=function(){
             var items=Array.from(bag.values());
             if(!items.length)items=visibleItems();
             var l=[];
             items.forEach(function(it){if(!done[it.k]&&!off[it.k]){l.push([it.src,it.k]);done[it.k]=1;}});
             var n=l.length;if(n)NeonPin.downloadAll(JSON.stringify(l));
             badge();marks();
             NeonPin.toast(n?('going to fetch '+n+(n==1?' little find':' little finds')+' ♡'):'nothing new to grab, I already got everything ✧');
            };
            // --- board: goes in and already gathers the pins through Pinterest's own feed, without scrolling the page ---
            var NOBOARD={pin:1,search:1,ideas:1,today:1,explore:1,discover:1,login:1,signup:1,settings:1,notifications:1,messages:1,home:1,following:1,business:1,resource:1,oauth:1,password:1,resetpassword:1,email:1,about:1,careers:1,press:1,blog:1,developers:1,help:1,news:1,history:1,users:1};
            function boardParts(){
             var q=location.pathname.split('/').filter(Boolean);
             if(q.length<2||q.length>3)return null;
             var u=q[0],b=q[1];
             if(u.charAt(0)==='_'||b.charAt(0)==='_'||NOBOARD[u.toLowerCase()])return null;
             try{u=decodeURIComponent(u);}catch(e){}
             try{b=decodeURIComponent(b);}catch(e){}
             // Canonical board path: opening through a section (/user/board/section/) does not break the base of the other sections.
             return {user:u,slug:b,bp:bpath(location.pathname),base:'/'+encodeURIComponent(u)+'/'+encodeURIComponent(b)+'/'};
            }
            function boardSlug(){var p=boardParts();return p?p.slug:'';}
            var boardAll=null,boardReady={},boardBusy={},boardWant={};
            function cookieVal(n){
             var a=(document.cookie||'').split(';');
             for(var i=0;i<a.length;i++){
              var s=a[i].trim();
              if(s.indexOf(n+'=')===0){try{return decodeURIComponent(s.substring(n.length+1));}catch(e){return s.substring(n.length+1);}}
             }
             return '';
            }
            function appVer(){
             try{var s=document.getElementById('__PWS_DATA__');return s?JSON.parse(s.textContent).appVersion||'':'';}catch(e){return '';}
            }
            function resourceGet(name,options,done,source){
             try{
              var src=source||location.pathname;
              var data=encodeURIComponent(JSON.stringify({options:options,context:{}}));
              var url='https://'+location.host+'/resource/'+name+'/get/?source_url='+encodeURIComponent(src)+'&data='+data+'&_='+Date.now();
              var x=new XMLHttpRequest();
              x.open('GET',url,true);
              x.setRequestHeader('Accept','application/json, text/javascript, */*, q=0.01');
              x.setRequestHeader('X-Requested-With','XMLHttpRequest');
              x.setRequestHeader('X-Pinterest-AppState','active');
              var v=appVer();if(v)x.setRequestHeader('X-APP-VERSION',v);
              var c=cookieVal('csrftoken');if(c)x.setRequestHeader('X-CSRFToken',c);
              x.setRequestHeader('X-Pinterest-Source-Url',src);
              x.setRequestHeader('X-Pinterest-PWS-Handler',source?'www/[username]/[slug]/[section_slug].js':'www/[username]/[slug].js');
              x.onload=function(){var o=null;try{o=JSON.parse(x.responseText);}catch(e){}done(o);};
              x.onerror=function(){done(null);};
              x.send();
             }catch(e){done(null);}
            }
            function pinImage(pin){
             var im=pin&&pin.images||{},ks=['orig','736x','474x','236x'];
             for(var i=0;i<ks.length;i++){var v=im[ks[i]];if(v&&v.url)return v.url;}
             return '';
            }
            function pinFrom(pin,p,seen,items,folder){
             if(!pin||!pin.images||pin.is_promoted)return;
             var bp2=pin.board&&pin.board.url?bpath(pin.board.url):p.bp;
             if(bp2!==p.bp)return;
             var u=pinImage(pin),m=u&&RX.exec(u),k=m&&m[1];
             if(!k||seen[k])return;
             seen[k]=1;items.push(folder?[u,k,folder]:[u,k]);
            }
            function collectMainPins(p,id,total,seen,items,done){
             var pages=0;
             var mainSrc=p.base||location.pathname;
             function page(bookmarks){
              if(pages++>=200){done(items.length?items:null);return;}
              // Boards with sections keep their pins inside them; here it gets the ones left without a section (or the board without sections).
              var opts={isPrefetch:false,board_id:String(id),board_url:mainSrc,field_set_key:'react_grid_pin',filter_section_pins:false,sort:'default',layout:'default',page_size:25,redux_normalize_feed:true,bookmarks:bookmarks||[]};
              resourceGet('BoardFeedResource',opts,function(r){
               var rr2=r&&r.resource_response,list=rr2&&rr2.status==='success'&&rr2.data;
               if(!Array.isArray(list)){done(items.length?items:null);return;}
               for(var i=0;i<list.length;i++)pinFrom(list[i],p,seen,items,'');
               if(p.bp===hereBoard())NeonPin.boardProgress(total?Math.min(99,Math.floor(items.length*100/total)):Math.min(99,(pages-1)*8));
               var bms=r&&r.resource&&r.resource.options&&r.resource.options.bookmarks||[];
               var next=rr2.bookmark&&rr2.bookmark!=='-end-'?rr2.bookmark:(bms.length&&bms[bms.length-1]!=='-end-'?bms[bms.length-1]:'');
               if(next&&(!total||items.length<total))page([next]);else done(items.length?items:null);
              },mainSrc);
             }
             page([]);
            }
            function collectSectionPins(p,sec,total,seen,items,done){
             var pages=0,folder=String(sec.title||sec.slug||'').trim();
             var base=p.base||location.pathname.replace(/\\/?$/,'/');
             var src=base+(sec.slug?encodeURIComponent(sec.slug)+'/':'');
             function page(bookmark){
              if(pages++>=200){done(items.length?items:null);return;}
              var opts={page_size:25,section_id:String(sec.id),gated:true};
              if(bookmark)opts.bookmarks=[bookmark];
              resourceGet('BoardSectionPinsResource',opts,function(r){
               var rr2=r&&r.resource_response,list=rr2&&rr2.status==='success'&&rr2.data;
               if(!Array.isArray(list)){done(items.length?items:null);return;}
               for(var i=0;i<list.length;i++)pinFrom(list[i],p,seen,items,folder);
               if(p.bp===hereBoard())NeonPin.boardProgress(total?Math.min(99,Math.floor(items.length*100/total)):Math.min(99,(pages-1)*8));
               var next=rr2.bookmark&&rr2.bookmark!=='-end-'?rr2.bookmark:'';
               if(next)page(next);else done(items.length?items:null);
              },src);
             }
             page('');
            }
            function collectBoardApi(p,done){
             var base=p.base||location.pathname;
             resourceGet('BoardResource',{username:p.user,slug:p.slug,field_set_key:'detailed'},function(o){
              var rr=o&&o.resource_response,d=rr&&rr.status==='success'&&rr.data;
              var id=d&&d.id;
              if(!id){done(null);return;}
              var total=d.pin_count||0,seen={},items=[],sections=[];
              if(p.bp===hereBoard())NeonPin.boardProgress(0);
              function finish(){
               if(!sections.length){collectMainPins(p,id,total,seen,items,function(){done(items.length?items:null);});return;}
               var queue=sections.slice(),active=0,ended=false;
               function maybe(){
                if(ended||active||queue.length)return;
                ended=true;
                if(items.length>=total)done(items.length?items:null);
                else collectMainPins(p,id,total,seen,items,function(){done(items.length?items:null);});
               }
               function pump(){
                while(active<2&&queue.length){
                 var sec=queue.shift();active++;
                 collectSectionPins(p,sec,total,seen,items,function(){active--;pump();maybe();});
                }
                maybe();
               }
               pump();
              }
              resourceGet('BoardSectionsResource',{board_id:String(id),redux_normalize_feed:true},function(so){
               var sr=so&&so.resource_response,sd=sr&&sr.status==='success'&&sr.data;
               if(Array.isArray(sd))sections=sd.filter(function(x){return x&&x.id;});
               finish();
              },base);
             },base);
            }
            function downloadReady(p){
             var r=boardReady[p.bp];
             if(!r||!r.items.length)return false;
             r.items.forEach(function(it){done[it[1]]=1;});
             NeonPin.downloadBoard(p.slug,JSON.stringify(r.items));badge();marks();
             NeonPin.toast('downloading '+r.items.length+' pins to pinterest/'+p.slug+' ♡');
             return true;
            }
            function startBoardCollect(p,want,tries){
             if(boardReady[p.bp]){if(want)downloadReady(p);return;}
             if(boardBusy[p.bp]){if(want){boardWant[p.bp]=1;NeonPin.toast('when the collection ends I download ✧');}return;}
             boardBusy[p.bp]=1;if(want)boardWant[p.bp]=1;
             if(p.bp===hereBoard()){NeonPin.board(1);NeonPin.boardProgress(0);NeonPin.boardReady(0);}
             collectBoardApi(p,function(items){
              if(!items||!items.length){
               if((tries||0)<2){setTimeout(function(){boardBusy[p.bp]=0;if(p.bp===hereBoard())startBoardCollect(p,!!boardWant[p.bp],(tries||0)+1);},1400);return;}
               boardBusy[p.bp]=0;
               if(p.bp===hereBoard()){NeonPin.board(0);NeonPin.boardProgress(0);}
               if(boardWant[p.bp]){delete boardWant[p.bp];NeonPin.toast('no pins found on this board…');}
               return;
              }
              boardBusy[p.bp]=0;boardReady[p.bp]={slug:p.slug,items:items};
              if(p.bp===hereBoard()){NeonPin.board(0);NeonPin.boardProgress(0);NeonPin.boardReady(items.length);}
              if(boardWant[p.bp]){delete boardWant[p.bp];if(p.bp===hereBoard())downloadReady(p);}
              else if(p.bp===hereBoard())NeonPin.toast('board ready: '+items.length+' pins ♡ tap ⇩ to download');
             });
            }
            window.__luneboardall=function(){
             var p=boardParts();
             if(!p){NeonPin.toast('this is not a board… open a board first ✧');return;}
             if(boardReady[p.bp]){downloadReady(p);return;}
             if(boardBusy[p.bp]){boardWant[p.bp]=1;NeonPin.toast('when the collection ends I download ✧');return;}
             startBoardCollect(p,true,0);
            };
            // When opening a board, it already starts gathering everything in the background; the button just waits and downloads.
            var autoBp='';
            function checkBoardPage(){
             var p=boardParts();
             if(!p){
              if(autoBp){autoBp='';NeonPin.board(0);NeonPin.boardProgress(0);NeonPin.boardReady(0);}
              return;
             }
             if(p.bp===autoBp)return;
             autoBp=p.bp;NeonPin.board(0);NeonPin.boardProgress(0);NeonPin.boardReady(0);
             setTimeout(function(){
              if(autoBp!==p.bp)return;
              var c=boardParts();
              if(!c||c.bp!==p.bp)return;
              if(boardReady[p.bp]){NeonPin.boardReady(boardReady[p.bp].items.length);return;}
              startBoardCollect(p,false,0);
             },500);
            }
            try{['pushState','replaceState'].forEach(function(k){var h=history[k];if(typeof h==='function')history[k]=function(){var r=h.apply(this,arguments);setTimeout(checkBoardPage,80);return r;};});}catch(e){}
            addEventListener('popstate',function(){setTimeout(checkBoardPage,80);});
            setInterval(function(){if(!document.hidden)checkBoardPage();},5000);
            checkBoardPage();
            // Scrolls by itself, slowly, gathering everything that shows up (Pinterest removes what leaves the screen from the page).
            // Stops when the list stops growing. With "all", downloads everything at the end.
            var auto=null;
            window.__luneauto=function(mode){
             if(mode==='more'&&auto){auto.goal=(auto.goal||bag.size)+300;NeonPin.toast('300 more: going up to '+auto.goal+' ✧');return;}if(auto){auto.stop=true;auto=null;NeonPin.auto(0);NeonPin.toast('stopped scrolling. gathered '+bag.size+' ♡');return;}
             var st={stop:false,still:0,goal:mode==='more'?bag.size+300:0};auto=st;NeonPin.auto(1);
             NeonPin.toast(st.goal?'I gather 300 more ✧':'scrolling by itself, just watch ✧');
             function end(){
              if(auto!==st)return;auto=null;NeonPin.auto(0);
              if(st.goal&&bag.size>=st.goal){NeonPin.toast('done: gathered '+bag.size+' ✧ tap the button to pick');}
              else NeonPin.toast('end of the line: gathered '+bag.size+' ✧ tap the button to pick');
             }
             function step(){
              if(st.stop||auto!==st)return;
              var before=bag.size,y=window.scrollY,h=document.documentElement.scrollHeight;
              window.scrollBy(0,Math.max(500,innerHeight*0.9));
              setTimeout(function(){
               if(st.stop||auto!==st)return;
               try{watchNew();}catch(e){}
               var grew=bag.size>before||document.documentElement.scrollHeight>h;
               st.still=grew?0:st.still+1;
               if(st.still>=8||bag.size>=bagCap||(st.goal&&bag.size>=st.goal))end();else step();
              },700);
             }
             step();
            };
            // Forget what was downloaded: images show up as new again.
            window.__lunereset=function(){done={};off={};marks();badge();};
            // Only what is in view right now.
            window.__lunevisible=function(){
             var items=visibleItems();
             if(!items.length){NeonPin.toast('nothing new in sight, not even worth looking ✧');return;}
             pick(items);
            };
            // Self-heal: Pinterest reuses and rebuilds elements while scrolling and takes the buttons with them.
            // Every second, only what is near the screen: rebuilds the button that vanished and returns how many are still missing.
            // Only looks at what is near the screen now (the observer keeps that set).
            function heal(){
             if(!ST.isConnected)(document.head||document.documentElement).appendChild(ST);
             var missing=0;
             vis.forEach(function(img){
              if(!img.isConnected){vis.delete(img);return;}
              var k=keyOf(img);if(!k)return;
              var b=img.__luneb;
              if(!b||!b.isConnected||img.__lunek!==k||!bag.has(k)){handle(img);if(!img.__luneb||!img.__luneb.isConnected)missing++;}
             });
             return missing;
            }
            window.__luneheal=heal;
            // No periodic scan: only reacts when the page changes (new nodes) or when scrolling stops.
            var pend=[],mt=0;
            new MutationObserver(function(ms){
             for(var i=0;i<ms.length;i++){var a=ms[i].addedNodes;for(var j=0;j<a.length;j++)if(a[j].nodeType===1&&pend.length<400)pend.push(a[j]);}
             if(mt||!pend.length)return;
             mt=setTimeout(function(){mt=0;var l=pend;pend=[];for(var i=0;i<l.length;i++)if(l[i].isConnected)watchIn(l[i]);},200);
            }).observe(document.documentElement,{childList:true,subtree:true});
            var sc=0;
            addEventListener('scroll',function(){
             if(sc)clearTimeout(sc);
             sc=setTimeout(function(){
              sc=0;
              if(window.requestIdleCallback)requestIdleCallback(function(){try{heal();}catch(e){}},{timeout:900});
              else {try{heal();}catch(e){}}
             },500);
            },{passive:true});
            watchNew();
            // Rescans: forces the observer to look again at everything already on the page (hydration swaps images without warning).
            window.__lunerescan=function(){
             document.querySelectorAll('img[src*="pinimg.com"],img[srcset*="pinimg.com"]').forEach(function(im){
              if(seen.has(im)){try{io.unobserve(im);}catch(e){}}
              seen.add(im);io.observe(im);
             });
            };
            // The Pinterest page builds itself gradually after opening: looks again right after, without waiting to refresh.
            [400,1200,2800,6000].forEach(function(ms){setTimeout(function(){try{window.__lunerescan();}catch(e){}},ms);});
            })();
            """;
}
