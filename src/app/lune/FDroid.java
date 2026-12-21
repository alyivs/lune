package app.lune;

import android.content.Context;
import android.os.Build;
import android.util.Xml;

import org.json.JSONArray;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** F-Droid: download APK button in lists, search and each app's page, and the list of all apps in place of categories. */
final class FDroid {
    static final class Apk {
        final String url;
        final String size;
        final long time = System.currentTimeMillis();

        Apk(String url, String size) {
            this.url = url;
            this.size = size;
        }
    }

    private static final long FRESH = 6 * 60 * 60 * 1000L;
    /** Small caches: in an app open all day they can't grow without bound. */
    private static final int CACHE_MAX = 2048;
    private static final Map<String, Apk> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> ICONS = new ConcurrentHashMap<>();
    private static final Pattern ICON = Pattern.compile("<img class=\"package-icon\" src=\"(https://f-droid\\.org/[^\"]+)\"");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*");
    private static final Pattern ABI = Pattern.compile("class=\"package-nativecode\">\\s*([^<\\s]+)");
    private static final Pattern NAME = Pattern.compile("<b>([^<]*)</b>");
    private static final Pattern APK = Pattern.compile(
            "class=\"package-version-download\".*?href=\"(https://f-droid\\.org/[^\"]+\\.apk)\".*?</b>\\s*([^<]*?)\\s*<", Pattern.DOTALL);
    private static final Pattern VERSION = Pattern.compile("<li class=\"package-version\"");

    static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newFixedThreadPool(4);
    static final java.util.concurrent.ExecutorService TAP = java.util.concurrent.Executors.newSingleThreadExecutor();

    private FDroid() {
    }

    static boolean matches(String pageUrl) {
        String host = Tab.host(pageUrl);
        return host.equals("f-droid.org") || host.equals("search.f-droid.org");
    }

    private static byte[] fetch(String url, String userAgent, int max) throws IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        if (userAgent != null) {
            c.setRequestProperty("User-Agent", userAgent);
        }
        boolean keep = false;
        try (java.io.InputStream in = c.getInputStream()) {
            byte[] out = readAll(in, max);
            keep = true;
            return out;
        } finally {
            if (!keep) {
                c.disconnect();
            }
        }
    }

    private static byte[] readAll(java.io.InputStream in, int max) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(Math.max(4096, Math.min(max, 1 << 16)));
        byte[] buf = new byte[65536];
        for (int n = in.read(buf); n >= 0; n = in.read(buf)) {
            out.write(buf, 0, n);
            if (out.size() > max) {
                throw new IOException("too large");
            }
        }
        return out.toByteArray();
    }

    /** Does network I/O. Null when no version fits this device. */
    static Apk find(String id, String userAgent) throws IOException {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IOException("invalid app");
        }
        Apk known = CACHE.get(id);
        if (known != null && System.currentTimeMillis() - known.time < FRESH) {
            return known;
        }
        byte[] page = fetch("https://f-droid.org/en/packages/" + id + "/", userAgent, 4 * 1024 * 1024);
        String html = new String(page, StandardCharsets.UTF_8);
        Matcher icon = ICON.matcher(html);
        if (icon.find()) {
            if (ICONS.size() > CACHE_MAX) {
                ICONS.clear();
            }
            ICONS.put(id, icon.group(1));
        }
        Apk found = pick(html);
        if (found != null) {
            if (CACHE.size() > CACHE_MAX) {
                CACHE.clear();
            }
            CACHE.put(id, found);
        }
        return found;
    }

    /** Icon seen on the app page, or empty. */
    static String icon(String id) {
        return id == null ? "" : ICONS.getOrDefault(id, "");
    }

    // ---- All apps ----

    private static final long LIST_FRESH = 24 * 60 * 60 * 1000L;

    private static File listFile(Context context) {
        return new File(context.getCacheDir(), "fdroid-all.json");
    }

    /** Last list read/written: avoids reading the whole saved JSON from disk again while the file didn't change. */
    private static volatile String listCache;
    private static volatile long listCacheTime;
    private static volatile long listCacheLen;

    /** Frees the cached list text under memory pressure; the next read loads it from disk again. */
    static void trim() {
        listCache = null;
        listCacheTime = 0;
        listCacheLen = 0;
    }

    /** The saved list, even if stale, or null. */
    static String savedList(Context context) {
        File f = listFile(context);
        String cached = listCache;
        if (cached != null && listCacheTime == f.lastModified() && listCacheLen == f.length()) {
            return cached;
        }
        try (FileInputStream in = new FileInputStream(f)) {
            String s = new String(readAll(in, 16 * 1024 * 1024), StandardCharsets.UTF_8);
            listCacheTime = f.lastModified();
            listCacheLen = f.length();
            listCache = s;
            return s;
        } catch (IOException e) {
            return null;
        }
    }

    static boolean listStale(Context context) {
        return Math.abs(System.currentTimeMillis() - listFile(context).lastModified()) > LIST_FRESH;
    }

    /**
     * Does network I/O and stores [id, name, summary, icon, entry, update] for each app. Uses the old F-Droid index,
     * four times smaller than the new one; it doesn't include every app's icon, and what's missing comes from the app's page.
     */
    static synchronized String fetchList(Context context, String userAgent) throws IOException {
        if (!listStale(context)) {
            String saved = savedList(context);
            if (saved != null) {
                return saved;
            }
        }
        byte[] jar = fetch("https://f-droid.org/repo/index.jar", userAgent, 40 * 1024 * 1024);
        JSONArray out = new JSONArray();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            ZipEntry entry = zip.getNextEntry();
            while (entry != null && !entry.getName().equals("index.xml")) {
                entry = zip.getNextEntry();
            }
            if (entry == null) {
                throw new IOException("no index");
            }
            XmlPullParser xml = Xml.newPullParser();
            xml.setInput(zip, "UTF-8");
            String[] app = null;
            for (int e = xml.next(); e != XmlPullParser.END_DOCUMENT; e = xml.next()) {
                if (e == XmlPullParser.START_TAG && xml.getDepth() == 2) {
                    app = xml.getName().equals("application") ? new String[]{"", "", "", "", "", ""} : null;
                } else if (e == XmlPullParser.START_TAG && xml.getDepth() == 3 && app != null) {
                    int at = FIELDS.indexOf(xml.getName());
                    if (at >= 0) {
                        app[at] = xml.nextText().trim();
                    }
                } else if (e == XmlPullParser.END_TAG && xml.getDepth() == 2 && app != null) {
                    if (ID.matcher(app[0]).matches() && !app[1].isEmpty()) {
                        out.put(new JSONArray(Arrays.asList(app)));
                    }
                    app = null;
                }
            }
        } catch (XmlPullParserException e) {
            throw new IOException(e);
        }
        if (out.length() == 0) {
            throw new IOException("empty list");
        }
        String json = out.toString();
        File file = listFile(context);
        File tmp = new File(file.getPath() + ".tmp");
        try (FileOutputStream w = new FileOutputStream(tmp)) {
            w.write(json.getBytes(StandardCharsets.UTF_8));
        }
        tmp.renameTo(file);
        listCacheTime = file.lastModified();
        listCacheLen = file.length();
        listCache = json;
        return json;
    }

    private static final List<String> FIELDS = Arrays.asList("id", "name", "summary", "icon", "added", "lastupdated");

    /** Part of the suggested version; each processor may have its own APK of the same version. */
    private static Apk pick(String html) {
        String[] parts = VERSION.split(html);
        int first = 0;
        for (int i = 1; i < parts.length && first == 0; i++) {
            first = parts[i].contains("class=\"suggested-badge\"") ? i : 0;
        }
        for (int i = 1; i < parts.length && first == 0; i++) {
            first = parts[i].contains("class=\"beta-badge\"") ? 0 : i;
        }
        List<String> abis = Arrays.asList(Build.SUPPORTED_ABIS);
        Apk best = null;
        int bestRank = Integer.MAX_VALUE;
        String bestName = null;
        for (int i = Math.max(1, first); i < parts.length; i++) {
            Matcher n = NAME.matcher(parts[i]);
            String name = n.find() ? n.group(1) : "";
            if (best != null && !name.equals(bestName)) {
                break;
            }
            int rank = rank(parts[i], abis);
            Matcher m = APK.matcher(parts[i]);
            if (rank < bestRank && m.find()) {
                best = new Apk(m.group(1), m.group(2));
                bestRank = rank;
                bestName = name;
            }
        }
        return best;
    }

    private static int rank(String version, List<String> abis) {
        Matcher m = ABI.matcher(version);
        int best = Integer.MAX_VALUE;
        boolean any = false;
        while (m.find()) {
            any = true;
            int at = abis.indexOf(m.group(1));
            best = at >= 0 ? Math.min(best, at) : best;
        }
        return any ? best : 0;
    }

    static String fileName(String appName, String url) {
        String file = url.substring(url.lastIndexOf('/') + 1);
        String name = appName == null ? "" : appName.replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", "").replaceAll("\\s+", " ").trim();
        name = name.replaceAll("^\\.+", "");
        return name.isEmpty() ? file : name.substring(0, Math.min(80, name.length())) + "_" + file;
    }

    static final String JS = """
(function(){
if(window.__neonFd)return;
var tools={},seen=new WeakSet();
var SVG='<svg viewBox="0 0 24 24" aria-hidden="true">';
var ICON={
ready:SVG+'<g class="neon-fd-arrow"><path d="M12 4v11"/><path d="M7.5 10.8 12 15.3l4.5-4.5"/></g><path d="M5 19.5h14"/></svg>',
loading:SVG+'<path class="neon-fd-spin" d="M12 4a8 8 0 1 1-8 8"/></svg>',
error:SVG+'<path d="M19 12a7 7 0 1 1-2.2-5.1"/><path d="M19.5 3.5v4h-4"/></svg>',
done:SVG+'<path d="M5.5 12.5l4.3 4.3 8.7-9.3"/></svg>'};
function set(t,state,text){t.state=state;t.b.dataset.state=state;t.icon.innerHTML=ICON[state];t.label.textContent=text;
t.b.setAttribute('aria-label',(state==='error'?'Try again: ':'Download APK from ')+t.name+(text?', '+text:''));}
window.__neonFd={all:function(list){fill(list);},info:function(id,size,error,icon){if(icon&&waiting[id]){waiting[id].src=icon;delete waiting[id];}(tools[id]||[]).forEach(function(t){
t.size=error?'':size;set(t,error?'error':'ready',error||size);});}};
function ask(id){(tools[id]||[]).forEach(function(t){set(t,'loading','');});NeonBridge.fdroidInfo(id);}
function make(id,name){
var b=document.createElement('button');b.type='button';b.className='neon-fd';
var i=document.createElement('span'),l=document.createElement('span');i.className='neon-fd-icon';l.className='neon-fd-size';
b.append(i,l);
var t={b:b,icon:i,label:l,name:name,size:'',state:''};
set(t,'ready','');
(tools[id]=tools[id]||[]).push(t);
b.addEventListener('click',function(e){
e.preventDefault();e.stopPropagation();
if(t.state==='error'){ask(id);return;}
if(t.state==='done')return;
NeonBridge.fdroidDownload(id,name);
if(t.state!=='ready')return;
set(t,'done',t.size);setTimeout(function(){if(t.state==='done')set(t,'ready',t.size);},1600);
});
return b;}
function idOf(path){var m=/\\/packages\\/([A-Za-z0-9_.]+)\\/?$/.exec(path);return m?m[1]:null;}
function nameOf(el){var n=el.querySelector('.package-name');return n?n.textContent.trim():'';}
var io=new IntersectionObserver(function(es){es.forEach(function(e){
var a=e.target;clearTimeout(a.__neonWait);
// Something just flying past the screen doesn't spend a request.
if(e.isIntersecting)a.__neonWait=setTimeout(function(){io.unobserve(a);ask(a.__neonId);},250);});},{rootMargin:'300px'});
function scan(){
document.querySelectorAll('a.package-header,a.package').forEach(function(a){
if(seen.has(a))return;
var id=idOf(a.pathname);if(!id||!a.querySelector('.package-name'))return;
seen.add(a);a.__neonId=id;a.append(make(id,nameOf(a)));io.observe(a);});
var d=document.querySelector('article.package'),id=idOf(location.pathname);
if(d&&id&&!seen.has(d)){
seen.add(d);var h=d.querySelector('.package-header'),b=make(id,nameOf(d));
if(h)h.append(b);else d.prepend(b);
ask(id);}
}
// ---- All apps, in place of categories ----
var SORTS=[['Updated',5],['New',4],['A–Z',1]],STEP=40;
var waiting={},apps=null,view=[],shown=0,sort=0,ui=null,lang='en',open=false,back=null;
function el(tag,cls,text){var n=document.createElement(tag);if(cls)n.className=cls;if(text)n.textContent=text;return n;}
function button(cls,text,run){var b=el('button',cls,text);b.type='button';b.onclick=run;return b;}
function age(day){
var d=Math.floor((Date.now()-Date.parse(day))/864e5);
if(!(d>=0))return '';
if(d<1)return 'today';if(d<2)return 'yesterday';if(d<30)return d+' days ago';
var m=Math.floor(d/30);if(d<365)return m+(m===1?' month':' months')+' ago';
var y=Math.floor(d/365);return y+(y===1?' year':' years')+' ago';}
function card(a){
var link=el('a','package-header neon-all-card');link.href='/'+lang+'/packages/'+a[0]+'/';
var hue=0;for(var i=0;i<a[0].length;i++)hue=(hue*31+a[0].charCodeAt(i))%360;
var icon=el('span','neon-all-icon',(Array.from(a[1])[0]||'?').toUpperCase());
icon.style.background='hsl('+hue+' 45% 88%)';icon.style.color='hsl('+hue+' 45% 30%)';
var img=el('img');img.alt='';img.decoding='async';
img.onload=function(){icon.classList.add('on');};
if(a[3])img.src='https://f-droid.org/repo/icons-320/'+encodeURIComponent(a[3]);else waiting[a[0]]=img;
icon.append(img);
var info=el('span','package-info'),meta=el('span','neon-all-meta'),fresh=Date.now()-Date.parse(a[4])<30*864e5;
if(fresh)meta.append(el('b','','New'));
var when=age(sort===1?a[4]:a[5]);
if(when)meta.append((sort===1?'Added ':'Updated ')+when);
info.append(el('span','package-name',a[1]),el('span','package-summary',a[2]),meta);
link.append(icon,info);return link;}
function more(n){
var f=document.createDocumentFragment();
view.slice(shown,shown+n).forEach(function(a){f.append(card(a));});
shown=Math.min(view.length,shown+n);
ui.list.append(f);
feed.unobserve(ui.end);
var left=shown<view.length;
ui.end.hidden=!left;
// Observing again makes it fire again if the end is still in view.
if(left)feed.observe(ui.end);}
var feed=new IntersectionObserver(function(es){if(open&&es.some(function(e){return e.isIntersecting;}))more(STEP);},{rootMargin:'1500px'});
function plain(s){return s.normalize('NFD').replace(/[̀-ͯ]/g,'').toLowerCase();}
function refresh(){
if(!apps)return;
var words=plain(ui.find.value).split(' ').filter(Boolean);
view=words.length?apps.filter(function(a){
var t=a.text||(a.text=plain(a[1]+' '+a[2]+' '+a[0]));return words.every(function(w){return t.includes(w);});}):apps.slice();
var by=SORTS[sort][1],names=new Intl.Collator('pt');
view.sort(function(a,b){return by!==1&&a[by]!==b[by]?(a[by]<b[by]?1:-1):names.compare(a[1],b[1]);});
waiting={};shown=0;ui.list.textContent='';
ui.count.textContent=view.length?view.length.toLocaleString('pt-BR')+(view.length===1?' app':' apps'):'No apps found';
more(STEP);}
function skeleton(){ui.list.textContent='';for(var i=0;i<8;i++){var c=el('div','neon-all-card neon-all-wait');c.append(el('span','neon-all-icon'),el('span','neon-all-bone'));ui.list.append(c);}}
function load(){ui.count.textContent='Loading…';ui.retry.hidden=true;skeleton();NeonBridge.fdroidAll();}
function fill(list){
if(!ui)return;
if(!list){if(!apps){ui.list.textContent='';ui.count.textContent='Could not load';ui.retry.hidden=false;}return;}
apps=list;refresh();
if(back){if(back.shown>shown)more(back.shown-shown);var y=back.y;back=null;requestAnimationFrame(function(){scrollTo(0,y);});}}
function show(all){
open=all;
ui.box.classList.toggle('neon-all-on',all);
ui.root.hidden=!all;ui.enter.hidden=all;
if(all&&!apps)load();}
function choose(all){show(all);scrollTo(0,0);}
function allApps(){
var m=/^\\/(?:([A-Za-z_]+)\\/)?packages\\/?(?:index\\.html)?$/.exec(location.pathname),box=document.querySelector('.post-content');
if(!m||!box)return;
lang=m[1]||'en';
try{sort=Math.max(0,Math.min(2,+localStorage.getItem('neon-fd-sort')||0));}catch(e){}
ui={box:box,root:el('section','neon-all'),count:el('span','neon-all-count'),find:el('input','neon-all-find'),list:el('div','neon-all-list'),end:el('div','neon-all-end')};
ui.end.hidden=true;
ui.enter=button('neon-all-enter','Show all apps',function(){choose(true);});
ui.retry=button('neon-all-retry','Try again',load);
ui.find.type='search';ui.find.placeholder='Search all apps';ui.find.enterKeyHint='search';
var head=el('div','neon-all-head'),title=el('div','neon-all-title'),top=el('div','neon-all-top'),bar=el('div','neon-all-bar');
title.append(el('strong','','All apps'),ui.count);
head.append(title,button('neon-all-lists','View lists',function(){choose(false);}));
var chips=SORTS.map(function(s,i){
var c=button('neon-all-chip',s[0],function(){
sort=i;chips.forEach(function(o,j){o.setAttribute('aria-pressed',j===i);});
try{localStorage.setItem('neon-fd-sort',i);}catch(e){}
refresh();scrollTo(0,0);});
c.setAttribute('aria-pressed',i===sort);bar.append(c);return c;});
top.append(ui.find,bar);
var wait=0;ui.find.oninput=function(){clearTimeout(wait);wait=setTimeout(refresh,200);};
ui.find.onkeydown=function(e){if(e.key==='Enter')ui.find.blur();};
var up=button('neon-all-up','',function(){scrollTo({top:0,behavior:'smooth'});});
up.setAttribute('aria-label','Back to top');up.innerHTML=SVG+'<path d="M12 19V5"/><path d="M6 11l6-6 6 6"/></svg>';
addEventListener('scroll',function(){up.classList.toggle('on',open&&scrollY>1600);},{passive:true});
ui.root.append(head,top,ui.retry,ui.list,ui.end,up);
box.prepend(ui.enter,ui.root);
ui.retry.hidden=true;
// Coming back from an app page returns to the same spot in the list.
var start=NeonBridge.fdroidStartsAll(),nav=performance.getEntriesByType('navigation')[0];
try{
var saved=JSON.parse(sessionStorage.getItem('neon-fd-at')||'null');
if(saved&&nav&&nav.type==='back_forward'){start=saved.open;if(start){back=saved;ui.find.value=saved.find||'';}}
}catch(e){}
addEventListener('pagehide',function(){try{sessionStorage.setItem('neon-fd-at',JSON.stringify({open:open,find:ui.find.value,shown:shown,y:scrollY}));}catch(e){}});
show(!!start);}
function boot(){
var s=document.createElement('style');
s.textContent='.neon-fd{display:inline-flex;flex-direction:column;align-items:center;gap:3px;flex-shrink:0;align-self:center;min-width:46px;margin:0;margin-inline-start:auto;padding:0;border:0;background:none;cursor:pointer;-webkit-tap-highlight-color:transparent}'
+'.neon-fd-icon{display:flex;align-items:center;justify-content:center;width:32px;height:32px;border-radius:50%;background:#dff3e4;color:#1b7a3e;transition:transform .16s ease-out,background .16s,color .16s}'
+'.neon-fd svg{display:block;width:16px;height:16px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}'
+'.neon-fd-size{min-height:12px;font:500 10px/12px sans-serif;color:#6b6f7b;white-space:nowrap;font-variant-numeric:tabular-nums}'
+'.neon-fd:active .neon-fd-icon{transform:scale(.92)}.neon-fd:active .neon-fd-arrow{transform:translateY(2px)}.neon-fd-arrow{transition:transform .16s ease-out}'
+'.neon-fd:focus-visible{outline:none}.neon-fd:focus-visible .neon-fd-icon{outline:2px solid #1b7a3e;outline-offset:3px}'
+'.neon-fd[data-state=done] .neon-fd-icon{background:#1b7a3e;color:#fff}.neon-fd[data-state=error] .neon-fd-icon{background:#fde7e7;color:#b3302f}'
+'.neon-fd-spin{transform-origin:12px 12px;animation:neon-fd-spin .9s linear infinite}@keyframes neon-fd-spin{to{transform:rotate(360deg)}}'
+'@media (prefers-reduced-motion:reduce){.neon-fd *{transition:none!important;animation-duration:2.4s!important}}'
+'.neon-all[hidden],.neon-all [hidden],.neon-all-enter[hidden]{display:none!important}.post-content.neon-all-on>:not(.neon-all){display:none!important}'
+'.neon-all{font-family:system-ui,sans-serif;color:#1d2129}.neon-all button,.neon-all-enter{font-family:inherit;cursor:pointer;-webkit-tap-highlight-color:transparent;transition:transform .16s ease-out,background .16s,color .16s}.neon-all button:active,.neon-all-enter:active{transform:scale(.96)}'
+'.neon-all-enter{display:block;width:100%;min-height:52px;margin:4px 0 22px;border:0;border-radius:16px;background:#1b7a3e;color:#fff;font-size:16px;font-weight:600}'
+'.neon-all-head{display:flex;align-items:center;justify-content:space-between;gap:12px;margin:4px 0 10px}.neon-all-title{display:flex;flex-direction:column;min-width:0}.neon-all-title strong{font-size:23px;line-height:28px;letter-spacing:-.3px}.neon-all-count{font-size:13px;line-height:18px;color:#5f6673}'
+'.neon-all-lists,.neon-all-retry{flex-shrink:0;min-height:40px;padding:0 16px;border:0;border-radius:20px;background:#dff3e4;color:#14602f;font-size:14px;font-weight:600}'
+'.neon-all-top{position:sticky;top:0;z-index:5;margin:0 -6px;padding:8px 6px;background:#fff}'
+'.neon-all-find{box-sizing:border-box;display:block;width:100%;height:46px;margin:0;padding:0 18px;border:1.5px solid transparent;border-radius:23px;background:#eef1f3;color:#1d2129;font:16px system-ui,sans-serif;outline:none;-webkit-appearance:none}.neon-all-find:focus{border-color:#1b7a3e;background:#fff}.neon-all-find::placeholder{color:#5f6673}'
+'.neon-all-bar{display:flex;gap:8px;margin-top:8px;overflow-x:auto;scrollbar-width:none}.neon-all-chip{flex-shrink:0;min-height:36px;padding:0 15px;border:0;border-radius:18px;background:#eef1f3;color:#3b414d;font-size:14px;font-weight:500}.neon-all-chip[aria-pressed=true]{background:#1b7a3e;color:#fff}'
+'.neon-all-list{margin-top:4px}.neon-all .neon-all-card{display:flex;align-items:center;gap:14px;min-height:60px;margin:0;padding:13px 2px;border:0;border-bottom:1px solid #eceff1;background:none;color:inherit;text-decoration:none;content-visibility:auto;contain-intrinsic-size:auto 88px}'
+'.neon-all-icon{position:relative;display:flex;align-items:center;justify-content:center;flex-shrink:0;width:54px;height:54px;border-radius:14px;overflow:hidden;font-size:23px;font-weight:600}.neon-all-icon img{position:absolute;inset:0;width:100%;height:100%;margin:0;object-fit:contain;opacity:0;transition:opacity .2s}.neon-all-icon.on{background:none!important;color:transparent!important}.neon-all-icon.on img{opacity:1}'
+'.neon-all .package-info{display:flex;flex-direction:column;flex:1;min-width:0;margin:0;gap:2px}.neon-all .package-name{margin:0;font-size:16px;line-height:21px;font-weight:600;color:#1d2129;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}'
+'.neon-all .package-summary{display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;font-size:13.5px;line-height:18px;color:#4d5462}.neon-all-meta{font-size:12px;line-height:17px;color:#5f6673}.neon-all-meta b{margin-inline-end:6px;padding:1px 7px;border-radius:8px;background:#dff3e4;color:#14602f;font-weight:600}'
+'.neon-all-end{height:64px;margin:8px 0;background:radial-gradient(circle,transparent 8px,#1b7a3e 9px,transparent 11px) center/24px 24px no-repeat;animation:neon-all-pulse 1s ease-in-out infinite alternate}@keyframes neon-all-pulse{from{opacity:.25}to{opacity:.9}}'
+'.neon-all-wait .neon-all-icon,.neon-all-bone{background:#e8ebee;animation:neon-all-pulse 1s ease-in-out infinite alternate}.neon-all-bone{flex:1;height:38px;border-radius:10px}'
+'.neon-all .neon-all-up{position:fixed;right:16px;bottom:100px;z-index:6;display:flex;align-items:center;justify-content:center;width:48px;height:48px;padding:0;border:0;border-radius:50%;background:#1b7a3e;color:#fff;box-shadow:0 4px 14px #0003;opacity:0;pointer-events:none;transition:opacity .2s}.neon-all .neon-all-up.on{opacity:1;pointer-events:auto}.neon-all-up svg{width:22px;height:22px;fill:none;stroke:currentColor;stroke-width:2.2;stroke-linecap:round;stroke-linejoin:round}'
+'@media (prefers-reduced-motion:reduce){.neon-all *{animation:none!important;transition:none!important}}'
+'a.package-header .package-info,article.package .package-title{min-width:0;margin-inline-end:10px}';
document.head.append(s);
allApps();
scan();
var due=0;
new MutationObserver(function(){if(!due)due=requestAnimationFrame(function(){due=0;scan();});}).observe(document.body,{childList:true,subtree:true});
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',boot,{once:true});else boot();
})();
""";
}
