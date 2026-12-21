package app.lune;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.util.List;

/** Danbooru-only rules: addresses, file names for the download-button script and appearance (ratings, cinema mode, columns, original). */
final class DanbooruSite {
    static final String DOMAIN = "donmai.us";
    /** Goes in front of the post number when the setting asks for the site name. */
    static final String LABEL = "danbooru";

    private DanbooruSite() {
    }

    /** The addresses that get buttons. */
    static boolean matches(String host) {
        return host.equals("danbooru.donmai.us") || host.equals("safebooru.donmai.us");
    }

    /** Any address in the domain, including file ones. */
    static boolean owns(String host) {
        return SiteButtons.within(host, DOMAIN);
    }

    /** File folder: videos are kept separate from images. */
    static String folder(String ext) {
        return "mp4".equals(ext) || "webm".equals(ext) ? "mp4/" : "";
    }

    /** Base folder for Danbooru downloads: "Danbooru/" when the lock asks for a custom folder, or empty. */
    static String base(Context context) {
        return Store.flag(context, "danbooru_folder", true) ? "Danbooru/" : "";
    }

    /** Folder chosen in the lock for Danbooru downloads; empty uses the app's general folder. */
    static String tree(Context context, String url, String referer) {
        String tree = Store.danbooruTree(context);
        if (tree.isEmpty()) {
            return "";
        }
        return owns(Tab.host(url)) || owns(Tab.host(referer)) ? tree : "";
    }

    /** Final folder for a Danbooru download: Danbooru/ (if enabled) and mp4/ for video; other sites stay as they are. */
    static String dir(Context context, String url, String referer, String folder, String name) {
        String sub = folder == null ? "" : folder;
        if (!owns(Tab.host(url)) && !owns(Tab.host(referer))) {
            return sub;
        }
        if (sub.isEmpty() && isVideo(url, name)) {
            sub = "mp4/";
        }
        return base(context) + sub;
    }

    private static boolean isVideo(String url, String name) {
        String s = name != null && name.contains(".") ? name : url == null ? "" : url;
        int cut = s.length();
        int q = s.indexOf('?');
        int h = s.indexOf('#');
        if (q >= 0) {
            cut = Math.min(cut, q);
        }
        if (h >= 0) {
            cut = Math.min(cut, h);
        }
        String low = s.substring(0, cut).toLowerCase(java.util.Locale.ROOT);
        return low.endsWith(".mp4") || low.endsWith(".webm") || low.endsWith(".mkv") || low.endsWith(".mov") || low.endsWith(".m4v");
    }

    /** What's in place of the number in /posts/123, or null. */
    static String postId(Uri page) {
        List<String> path = page.getPathSegments();
        return path.size() > 1 && "posts".equals(path.get(0)) ? path.get(1) : null;
    }

    private static String jsKey = "", jsCache;

    /** The buttons, if enabled, the appearance, the popular period and the filter dot. */
    static synchronized String js(Context context) {
        boolean buttons = Store.flag(context, "danbooru", true);
        boolean filter = Store.flag(context, "danbooru_filter", true);
        String key = buttons + "|" + filter + "|" + Ui.theme + "|" + ratings(context) + "|" + Store.num(context, "danbooru_columns", 0)
                + "|" + Store.flag(context, "danbooru_cinema", false) + "|" + Store.flag(context, "danbooru_search", false)
                + "|" + Store.flag(context, "danbooru_original", false) + "|" + Store.flag(context, "danbooru_user_ask", true);
        if (key.equals(jsKey) && jsCache != null) {
            return jsCache;
        }
        String out = (buttons ? SiteButtons.script(JS) : "") + view(context) + PERIOD + (filter ? filterDot() : "");
        jsKey = key;
        jsCache = out;
        return out;
    }

    /** Visible ratings: four bits (General, Sensitive, Questionable, Explicit); never zero. */
    static int ratings(Context context) {
        int r = Store.num(context, "danbooru_ratings", 15) & 15;
        return r == 0 ? 15 : r;
    }

    /** The row of posts, where the filter dot makes sense. */
    static boolean listing(String url) {
        if (url == null || !matches(Tab.host(url))) {
            return false;
        }
        String path = Uri.parse(url).getPath();
        return path != null && (path.equals("/") || path.equals("/posts") || path.equals("/posts/"));
    }

    /** Floating dot that opens the search filter sheet; only on the post list. */
    private static String filterDot() {
        String c = String.format("#%06X", Ui.HONEY & 0xFFFFFF);
        String bg = String.format("#%06X", Ui.BAR & 0xFFFFFF);
        return "(function(){if(window.__lunedot||!/^\\/(posts\\/?)?$/.test(location.pathname))return;window.__lunedot=1;"
                + "function go(){var b=document.createElement('button');b.type='button';b.setAttribute('aria-label','filters');"
                + "b.style.cssText='position:fixed;right:6px;bottom:92px;z-index:2147483000;width:34px;height:34px;margin:0;padding:0;border:2px solid " + c + ";border-radius:50%;background:" + bg + ";opacity:.92;';"
                + "var d=document.createElement('span');d.style.cssText='display:block;width:10px;height:10px;margin:auto;border-radius:50%;background:" + c + "';b.append(d);"
                + "b.onclick=function(e){e.preventDefault();e.stopPropagation();NeonBridge.danbooruFilter();};document.documentElement.append(b);}"
                + "if(document.body)go();else document.addEventListener('DOMContentLoaded',go,{once:true});})();";
    }

    /** Runs inside the common SiteButtons script. */
    static final String JS = """
css='#c-posts #a-show .image-container{position:relative}';
function original(id){return get('/posts/'+id+'.json').then(function(r){return r.json();}).then(function(p){
// Ugoira animation: the original is a zip of frames, so the video goes instead.
var url=p.file_ext==='zip'?p.large_file_url:p.file_url;
var e=ext(url||'');save(url,(/^(mp4|webm)$/.test(e)?'mp4/':'')+id+'.'+e);});}
function button(id,cls){return make(cls,'Download original',function(){return original(id);});}
scan=function(){
document.querySelectorAll('article.post-preview[data-id] .post-preview-link').forEach(function(a){
if(fresh(a))a.append(button(a.closest('article').dataset.id,'neon-dl'));});
var s=document.querySelector('#c-posts #a-show .image-container[data-id]');
if(s&&s.querySelector('#image,video,canvas')&&fresh(s))s.append(button(s.dataset.id,'neon-dl neon-dl-top neon-dl-post'));
};
""";


    /** With one or two per row, the list uses 720 thumbnails; for the image download sheet, 360 is enough and arrives sooner. */
    private static final java.util.regex.Pattern POST_PAGE = java.util.regex.Pattern.compile("https://[^/]+/posts/\\d+.*");
    private static final String LIGHT_CDN = "https://cdn.donmai.us/720x720/";

    /** Does the page deserve a light thumbnail (booru that isn't an individual post)? Computed once per list. */
    static boolean lightPage(String pageUrl) {
        return pageUrl != null && matches(Tab.host(pageUrl)) && !POST_PAGE.matcher(pageUrl).matches();
    }

    static String lightThumb(String thumb, boolean light) {
        if (!light || thumb == null) {
            return thumb;
        }
        // Same as ^(https://cdn\.donmai\.us)/720x720/(.+)\.webp$ -> $1/360x360/$2.jpg, without compiling the matcher per thumbnail.
        int n = thumb.length();
        int pre = LIGHT_CDN.length();
        if (thumb.startsWith(LIGHT_CDN) && thumb.endsWith(".webp") && n > pre + 5
                && thumb.indexOf('\n') < 0 && thumb.indexOf('\r') < 0) {
            return "https://cdn.donmai.us/360x360/" + thumb.substring(pre, n - 5) + ".jpg";
        }
        return thumb;
    }

    private static final java.util.regex.Pattern FILE = java.util.regex.Pattern.compile(
            "https://cdn\\.donmai\\.us/(?:original|sample)/(..)/(..)/(?:.*[_-])?([0-9a-f]{32})\\.\\w+(?:\\?.*)?");

    /** The thumbnail of a file from the site, or null if it isn't one: both have the same hash in the address. */
    static String thumbOf(String fileUrl) {
        java.util.regex.Matcher m = FILE.matcher(fileUrl == null ? "" : fileUrl);
        return m.matches() ? "https://cdn.donmai.us/360x360/" + m.group(1) + "/" + m.group(2) + "/" + m.group(3) + ".jpg" : null;
    }

    /** The popular periods: what the site calls them and the name on screen. */
    static final String[] SCALES = {"day", "week", "month"};
    static final String[] SCALE_NAMES = {"Day", "Week", "Month"};

    /** Position in SCALES of the open period, or -1 outside popular. */
    static int scale(String pageUrl) {
        if (pageUrl == null || !matches(Tab.host(pageUrl))) {
            return -1;
        }
        Uri u = Uri.parse(pageUrl);
        String path = u.getPath();
        if (path == null || !(path.equals("/explore/posts/popular") || path.equals("/explore/posts/popular/"))) {
            return -1;
        }
        String scale = u.getQueryParameter("scale");
        for (int i = 0; i < SCALES.length; i++) {
            if (SCALES[i].equals(scale)) {
                return i;
            }
        }
        return 0;
    }

    /** Opens another period on the same date. The marker tells the image download sheet that the page is switching. */
    static String openScale(int scale) {
        return "(function(){var u=new URL(location.href);u.searchParams.set('scale','" + SCALES[scale] + "');window.__neonTurn=1;location.href=u.href;})()";
    }

    /** In popular, holding ‹ or › (from TabScripts) chooses day, week or month, without leaving the open date. */
    private static final String PERIOD = """
(function(){
if(window.__neonPeriod||!/^\\/explore\\/posts\\/popular\\/?$/.test(location.pathname))return;window.__neonPeriod=1;
var menu=null,timer=0,held=false;
function button(e){return e.target.closest&&e.target.closest('.nm-pager .nm-prev,.nm-pager .nm-next');}
function close(){if(menu){menu.remove();menu=null;}}
function open(b){
var at=new URL(location.href),now=at.searchParams.get('scale')||'day',box=b.getBoundingClientRect();
menu=document.createElement('div');
menu.style.cssText='position:fixed;top:'+(box.top+box.height/2)+'px;transform:translateY(-50%);z-index:2147483647;display:flex;flex-direction:column;gap:4px;padding:6px;border-radius:20px;background:rgba(14,16,26,.95);box-shadow:0 8px 28px rgba(0,0,0,.5);'
+(b.classList.contains('nm-prev')?'left:'+(box.right+8)+'px':'right:'+(document.documentElement.clientWidth-box.left+8)+'px');
[['day','Day'],['week','Week'],['month','Month']].forEach(function(o){
var c=document.createElement('button'),on=o[0]===now;
c.type='button';c.textContent=o[1];c.setAttribute('aria-pressed',on);
c.style.cssText='min-width:104px;height:44px;margin:0;padding:0 16px;border:0;border-radius:14px;font:600 15px/1 sans-serif;color:#fff;background:'+(on?'#3d8bfd':'transparent');
c.onclick=function(){close();if(on)return;at.searchParams.set('scale',o[0]);location.href=at.href;};
menu.append(c);
});
document.documentElement.append(menu);
}
function stop(){clearTimeout(timer);}
document.addEventListener('touchstart',function(e){
stop();held=false;
if(menu&&!menu.contains(e.target))close();
var b=button(e);
if(b&&e.touches.length===1)timer=setTimeout(function(){held=true;open(b);},400);
},{passive:true,capture:true});
document.addEventListener('touchmove',function(e){if(!button(e)||e.touches.length>1)return;var t=e.touches[0],r=button(e).getBoundingClientRect();if(t.clientX<r.left-12||t.clientX>r.right+12||t.clientY<r.top-12||t.clientY>r.bottom+12)stop();},{passive:true,capture:true});
document.addEventListener('touchend',stop,{passive:true,capture:true});
document.addEventListener('touchcancel',stop,{passive:true,capture:true});
document.addEventListener('contextmenu',function(e){if(button(e))e.preventDefault();},true);
// Releasing after holding doesn't switch pages.
document.addEventListener('click',function(e){if(held&&button(e)){held=false;e.preventDefault();e.stopImmediatePropagation();}},true);
})();
""";

    /** Site letters for General, Sensitive, Questionable and Explicit; the position is the bit in settings. */
    private static final String RATINGS = "gsqe";
    static final String[] ORIGINS = {"https://danbooru.donmai.us", "https://safebooru.donmai.us"};

    /** Letters of the ratings the user left visible; the image download sheet follows the same ones. */
    static String shownRatings(Context context) {
        int ratings = ratings(context);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < RATINGS.length(); i++) {
            if ((ratings & 1 << i) != 0) {
                out.append(RATINGS.charAt(i));
            }
        }
        return out.toString();
    }

    private static String viewKey = "", viewCache;

    /** Appearance chosen in settings. Can run again on the same page: replaces the previous one. */
    static synchronized String view(Context context) {
        int ratings = ratings(context);
        int columns = Math.max(0, Math.min(3, Store.num(context, "danbooru_columns", 0)));
        boolean cinemaOn = Store.flag(context, "danbooru_cinema", false);
        boolean searchOn = Store.flag(context, "danbooru_search", false);
        boolean original = Store.flag(context, "danbooru_original", false);
        boolean userAsk = Store.flag(context, "danbooru_user_ask", true);
        String key = ratings + "|" + columns + "|" + cinemaOn + "|" + searchOn + "|" + original + "|" + userAsk;
        if (key.equals(viewKey) && viewCache != null) {
            return viewCache;
        }
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < RATINGS.length(); i++) {
            if ((ratings & 1 << i) == 0) {
                css.append("article.post-preview[data-rating=\"").append(RATINGS.charAt(i)).append("\"]{display:none!important}");
            }
        }
        if (columns > 0) {
            css.append(COLUMNS_CSS.replace("COUNT", String.valueOf(columns)));
        }
        String cinema = !cinemaOn ? "" : CINEMA_CSS + (searchOn ? SEARCH_CSS : "#sidebar{display:none!important}");
        // With one or two per row, the regular thumbnail looks blurry.
        String out = VIEW + "(" + JSONObject.quote(css.toString()) + "," + JSONObject.quote(cinema) + "," + (columns == 1 || columns == 2) + "," + original + "," + userAsk + ");";
        viewKey = key;
        viewCache = out;
        return out;
    }

    private static final String COLUMNS_CSS = """
.posts-container{display:grid!important;grid-template-columns:repeat(COUNT,minmax(0,1fr))!important}
.posts-container .post-preview{width:auto!important;max-width:none!important}
.posts-container .post-preview-container{width:100%!important;height:auto!important}
.posts-container .post-preview-link{display:block!important;position:relative}
.posts-container .post-preview-image{display:block;width:100%!important;height:auto!important;max-width:none!important;max-height:none!important}
""";

    /** What cinema mode hides. */
    private static final String CINEMA_CSS = """
html,body{background:#000!important;color:#d6d6d6!important;--body-background-color:#000;--text-color:#d6d6d6}
header#top,#page-footer,#post-sections,#comments,#edit,#artist-commentary,#excerpt,#news-updates{display:none!important}
#page,#content{margin:0!important;padding:0!important}
#content{width:auto!important}
.sidebar-container{display:block!important}
""";

    /** Search lives in the same column as the tags; here it sits alone at the top. */
    private static final String SEARCH_CSS = """
.sidebar-container{display:flex!important;flex-direction:column!important}
#sidebar{order:-1;width:auto!important;margin:0!important;padding:8px!important}
#sidebar>:not(#search-box){display:none!important}
""";

    private static final String VIEW = """
(function(css,cinema,sharp,original,ask){
var post=/^\\/posts\\/(\\d+)\\/?$/.exec(location.pathname),V=window.__neonView;
if(!V){
V=window.__neonView={sheet:new CSSStyleSheet()};document.addEventListener('click',userLink,true);
document.adoptedStyleSheets=document.adoptedStyleSheets.concat(V.sheet);
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',ready,{once:true});else ready();
}
V.sharp=sharp;V.original=original;V.ask=ask;
// Cinema mode only applies to lists and posts: on other pages the menu is missed.
V.sheet.replaceSync(css+(post||/^\\/(posts|explore\\/posts\\/\\w+)?\\/?$/.test(location.pathname)?cinema:''));
if(V.update)V.update();
function ready(){
var due=0;
V.update=function(){due=0;if(V.sharp)enlarge();if(V.original&&post&&!V.asked){V.asked=true;full(post[1]);}};
new MutationObserver(function(){if(!due)due=requestAnimationFrame(V.update);}).observe(document.body,{childList:true,subtree:true});
V.update();
}
// Tapping a user's name asks whether you want their posts or favorites.
function userLink(e){
if(!V.ask||e.defaultPrevented)return;
var a=e.target.closest&&e.target.closest('a[href]');
if(!a||!/^\\/users\\/\\d+\\/?$/.test(a.getAttribute('href').replace(/^https?:\\/\\/[^/]+/,'')))return;
var name=(a.dataset.userName||a.textContent||'').trim().replace(/\\s+/g,'_');
if(!name)return;
e.preventDefault();e.stopImmediatePropagation();
var tag=encodeURIComponent(name),box=document.createElement('div');
box.style.cssText='position:fixed;inset:0;z-index:2147483647;display:flex;align-items:flex-end;justify-content:center;padding:0 14px 28px;box-sizing:border-box;background:rgba(0,0,0,.45);-webkit-backdrop-filter:blur(6px);backdrop-filter:blur(6px);opacity:0;transition:opacity .18s';
var card=document.createElement('div');
card.style.cssText='box-sizing:border-box;width:100%;max-width:440px;padding:14px;border-radius:30px;background:rgba(22,24,34,.88);-webkit-backdrop-filter:blur(24px);backdrop-filter:blur(24px);border:1px solid rgba(255,255,255,.14);box-shadow:0 18px 60px rgba(0,0,0,.65),0 2px 0 rgba(255,255,255,.06) inset;color:#fff;font:600 16px/1.2 system-ui,sans-serif;display:flex;flex-direction:column;gap:8px;transform:translateY(24px) scale(.97);transition:transform .26s cubic-bezier(.2,1.3,.4,1)';
var head=document.createElement('div');
head.textContent=name.replace(/_/g,' ');head.style.cssText='padding:6px 10px 8px;font-size:15px;font-weight:600;color:rgba(255,255,255,.6);text-align:center;overflow:hidden;text-overflow:ellipsis;white-space:nowrap';
card.append(head);
function item(label,svg,href,c1,c2){
var b=document.createElement('button');b.type='button';
b.innerHTML='<span style="display:flex;width:38px;height:38px;border-radius:13px;align-items:center;justify-content:center;background:linear-gradient(135deg,'+c1+','+c2+')"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="#0a0f1e" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">'+svg+'</svg></span><span style="flex:1;text-align:left">'+label+'</span>';
b.style.cssText='display:flex;align-items:center;gap:14px;height:60px;margin:0;padding:0 14px 0 11px;border:1px solid rgba(255,255,255,.1);border-radius:20px;font:inherit;color:#fff;background:rgba(255,255,255,.07)';
b.ontouchstart=function(){b.style.background='rgba(255,255,255,.16)';};
b.ontouchend=b.ontouchcancel=function(){b.style.background='rgba(255,255,255,.07)';};
b.onclick=function(){box.remove();var u=new URL(href,location.href).href;if(window.NeonBridge&&NeonBridge.openTab)NeonBridge.openTab(u);else location.href=u;};
card.append(b);
}
item('Uploaded posts','<path d="M12 16V4M7 9l5-5 5 5M5 20h14"/>','/posts?tags='+encodeURIComponent('user:')+tag,'#7ea9ff','#86e1ff');
item('Favorites','<path d="M12 20s-7-4.6-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.4-7 10-7 10z"/>','/posts?tags='+encodeURIComponent('ordfav:')+tag,'#ff7eb6','#ffb38a');
item('Open profile','<circle cx="12" cy="8" r="4"/><path d="M4 21c1-4 4-6 8-6s7 2 8 6"/>',a.href,'#cbd5e1','#e2e8f0');
box.onclick=function(ev){if(ev.target===box)box.remove();};
box.append(card);document.documentElement.append(box);requestAnimationFrame(function(){requestAnimationFrame(function(){box.style.opacity=1;card.style.transform='none';});});
}
function swap(img,url){
if(img.parentNode.tagName==='PICTURE')img.parentNode.querySelectorAll('source').forEach(function(s){s.remove();});
img.removeAttribute('srcset');img.src=url;
}
function enlarge(){
document.querySelectorAll('.posts-container img.post-preview-image:not([data-neon-big])').forEach(function(img){
img.dataset.neonBig=1;
var old=img.src,big=old.replace(/\\/(180x180|360x360)\\/(.+)\\.\\w+$/,'/720x720/$2.webp');
if(big===old)return;
img.addEventListener('error',function(){img.src=old;},{once:true});
swap(img,big);
});
}
// The sample stays on screen until the full original arrives.
function full(id){
fetch('/posts/'+id+'.json',{credentials:'same-origin'}).then(function(r){return r.json();}).then(function(p){
var img=document.querySelector('img#image');
if(!img||!p.file_url||!/^(jpe?g|png|gif|webp|avif)$/.test(p.file_ext)||img.currentSrc===p.file_url)return;
var next=new Image();
next.onload=function(){swap(img,p.file_url);};
next.src=p.file_url;
}).catch(function(){});
}
})""";
}
