package app.lune;

import android.content.Context;
import android.net.Uri;


/** What the buttons to download the original have in common; each site's own is in DanbooruSite, RealbooruSite and EromeSite. */
final class SiteButtons {
    private SiteButtons() {
    }

    /** Page script, or null if the site has no buttons or they are turned off. */
    static String js(Context context, String pageUrl) {
        String site = site(pageUrl);
        if (site == null) {
            return null;
        }
        switch (site) {
            case RealbooruSite.DOMAIN:
                return Store.flag(context, "realbooru", true) ? script(RealbooruSite.JS) : null;
            case EromeSite.DOMAIN:
                return Store.flag(context, "erome", true) ? script(EromeSite.JS) : null;
            default:
                return DanbooruSite.js(context);
        }
    }

    /** The file has to belong to the site that asked for it. */
    static boolean isFile(String pageUrl, String fileUrl) {
        String site = site(pageUrl);
        return site != null && isFileOf(site, fileUrl);
    }

    /** Same as isFile, but with the page's site already known (batches for a whole album). */
    static boolean isFileOf(String site, String fileUrl) {
        if (site == null || fileUrl == null) {
            return false;
        }
        // Clean https addresses (nearly all) skip Uri.parse; anything unusual goes through it.
        if (fileUrl.startsWith("https://") && fileUrl.indexOf('%') < 0 && fileUrl.indexOf('\\') < 0) {
            int start = 8;
            int n = fileUrl.length();
            int end = start;
            boolean plain = true;
            while (end < n) {
                char c = fileUrl.charAt(end);
                if (c == '/' || c == '?' || c == '#') {
                    break;
                }
                if (c == '@' || c == ':' || c == '[' || c == ']' || c <= ' ') {
                    plain = false;
                    break;
                }
                end++;
            }
            if (plain) {
                return end > start && within(fileUrl, start, end, site);
            }
        }
        Uri u = Uri.parse(fileUrl);
        return "https".equals(u.getScheme()) && within(u.getHost(), site);
    }

    /** Puts the site in front of names that are just the post number, if the setting asks for it. Accepts the folder before the name. */
    static String named(Context context, String pageUrl, String name) {
        if (name == null || !Store.flag(context, "site_prefix", false) || !autoName(name)) {
            return name;
        }
        String host = Tab.host(pageUrl);
        String label;
        int last = host.lastIndexOf('.');
        if (last < 0) {
            return name;
        }
        if (host.charAt(0) == '.' || last == host.length() - 1 || host.indexOf("..") >= 0) {
            // Empty labels: split("\\.") keeps them (except trailing), so keep its exact result.
            String[] parts = host.split("\\.");
            if (parts.length < 2) {
                return name;
            }
            label = parts[parts.length - 2];
            // Domains like pinterest.com.br.
            if (parts.length > 2 && label.length() <= 3) {
                label = parts[parts.length - 3];
            }
        } else {
            // Every label is non-empty here, so split would give exactly the slices between dots.
            int prev = host.lastIndexOf('.', last - 1);
            if (prev < 0) {
                label = host.substring(0, last);
            } else {
                label = host.substring(prev + 1, last);
                if (label.length() <= 3) {
                    label = host.substring(host.lastIndexOf('.', prev - 1) + 1, prev);
                }
            }
        }
        int file = name.lastIndexOf('/') + 1;
        return name.substring(0, file) + (DanbooruSite.owns(host) ? DanbooruSite.LABEL : label) + "_" + name.substring(file);
    }

    /** Same as matches("(mp4/)?[A-Za-z0-9]+\\.[A-Za-z0-9]+") without compiling the expression for every file. */
    private static boolean autoName(String name) {
        int n = name.length();
        int i = name.startsWith("mp4/") ? 4 : 0;
        int start = i;
        while (i < n && asciiAlnum(name.charAt(i))) {
            i++;
        }
        if (i == start || i >= n || name.charAt(i) != '.') {
            return false;
        }
        i++;
        start = i;
        while (i < n && asciiAlnum(name.charAt(i))) {
            i++;
        }
        return i == n && i > start;
    }

    private static boolean asciiAlnum(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }

    /** Page's site (or null); exposed for batches that test many files of the same page. */
    static String site(String pageUrl) {
        String host = Tab.host(pageUrl);
        if (DanbooruSite.matches(host)) {
            return DanbooruSite.DOMAIN;
        }
        if (RealbooruSite.matches(host)) {
            return RealbooruSite.DOMAIN;
        }
        return EromeSite.matches(host) ? EromeSite.DOMAIN : null;
    }

    static boolean within(String host, String domain) {
        if (host == null) {
            return false;
        }
        int hl = host.length();
        int dl = domain.length();
        if (hl == dl) {
            return host.equals(domain);
        }
        return hl > dl && host.charAt(hl - dl - 1) == '.' && host.regionMatches(hl - dl, domain, 0, dl);
    }

    /** Same as within(s.substring(from, to), domain), without copying the host out of the address. */
    private static boolean within(String s, int from, int to, String domain) {
        int hl = to - from;
        int dl = domain.length();
        if (hl == dl) {
            return s.regionMatches(from, domain, 0, dl);
        }
        return hl > dl && s.charAt(to - dl - 1) == '.' && s.regionMatches(to - dl, domain, 0, dl);
    }

    private static final java.util.Map<String, String> SCRIPT_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static String script(String site) {
        String hit = SCRIPT_CACHE.get(site);
        if (hit != null) {
            return hit;
        }
        String out = CORE.replace("/*SITE*/", site);
        SCRIPT_CACHE.put(site, out);
        return out;
    }

    /** make creates the button; run returns a promise that ends when the download was requested. */
    private static final String CORE = """
(function(){
if(window.__neonDl)return;window.__neonDl=1;
var SVG='<svg viewBox="0 0 24 24" aria-hidden="true">';
var ICON={
ready:SVG+'<path d="M12 4v11"/><path d="M7.5 10.8 12 15.3l4.5-4.5"/><path d="M5 19.5h14"/></svg>',
loading:SVG+'<path class="neon-dl-spin" d="M12 4a8 8 0 1 1-8 8"/></svg>',
error:SVG+'<path d="M19 12a7 7 0 1 1-2.2-5.1"/><path d="M19.5 3.5v4h-4"/></svg>',
done:SVG+'<path d="M5.5 12.5l4.3 4.3 8.7-9.3"/></svg>'};
var seen=new WeakSet(),css='',shot='';
function fresh(el){if(!el||seen.has(el))return false;seen.add(el);return true;}
function make(cls,label,run){
var b=document.createElement('button'),i=document.createElement('span'),state='';
b.type='button';b.className=cls;i.className='neon-dl-icon';b.append(i);
function set(s){state=s;b.dataset.state=s;i.innerHTML=ICON[s];b.setAttribute('aria-label',s==='error'?'Couldn\\'t download. Try again':label);}
set('ready');
b.addEventListener('click',function(e){
e.preventDefault();e.stopPropagation();
if(state==='loading'||state==='done')return;
set('loading');
// The image next to the button becomes the thumbnail in the download notice.
var m=b.parentElement&&b.parentElement.querySelector('img,video');shot=m?(m.tagName==='VIDEO'?m.poster:m.currentSrc||m.src)||'':'';
Promise.resolve().then(run).then(function(){set('done');setTimeout(function(){set('ready');},1600);},function(){set('error');});
});
return b;}
function get(path){return fetch(path,{credentials:'same-origin'}).then(function(r){if(!r.ok)throw 0;return r;});}
function getDoc(path){return get(path).then(function(r){return r.text();}).then(function(t){return new DOMParser().parseFromString(t,'text/html');});}
function ext(url){var m=/\\.([a-z0-9]{2,5})(?:[?#]|$)/i.exec(url);return m?m[1].toLowerCase():'jpg';}
function save(url,name){if(!url)throw 0;if(shot)NeonBridge.siteThumb(url,shot);NeonBridge.siteDownload(url,name);}
var scan=function(){};
/*SITE*/
function boot(){
var s=document.createElement('style');
s.textContent='.neon-dl{position:absolute;right:6px;bottom:6px;z-index:5;display:flex;align-items:center;justify-content:center;width:28px;height:28px;margin:0;padding:0;border:0;border-radius:50%;background:rgba(16,18,28,.68);color:#fff;cursor:pointer;transition:transform .16s ease-out,background .16s;-webkit-tap-highlight-color:transparent}'
+'.neon-dl::before{content:"";position:absolute;inset:-6px}'
+'.neon-dl-icon{display:inline-flex}.neon-dl-icon svg{display:block;width:15px;height:15px;fill:none;stroke:currentColor;stroke-width:2.2;stroke-linecap:round;stroke-linejoin:round}'
+'.neon-dl-top{left:8px;top:8px;right:auto;bottom:auto}'
+'.neon-dl-post{width:34px;height:34px}.neon-dl-post svg{width:18px;height:18px}'
+'.neon-dl:active{transform:scale(.9)}.neon-dl:focus-visible{outline:2px solid #fff;outline-offset:1px}'
+'.neon-dl[data-state=done]{background:#1b7a3e}.neon-dl[data-state=error]{background:#b3302f}'
+'.neon-dl-spin{transform-origin:12px 12px;animation:neon-dl-spin .9s linear infinite}@keyframes neon-dl-spin{to{transform:rotate(360deg)}}'+css;
document.head.append(s);
scan();
var due=0;
new MutationObserver(function(){if(!due)due=requestAnimationFrame(function(){due=0;scan();});}).observe(document.body,{childList:true,subtree:true});
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',boot,{once:true});else boot();
})();
""";
}
