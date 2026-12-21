package app.lune;

import android.webkit.JavascriptInterface;

/**
 * nhentai: downloads the whole gallery as a .cbz. The script and bridge are from neonbrowse (copied); the page asks the
 * site for the gallery data (with its session, which goes through Cloudflare) and hands it to the app; Downloader.gallery downloads the pages and builds the file.
 * The file name (ID, title, both) comes from the site's sheet (Store.nhName).
 */
final class NhentaiSite {
    private NhentaiSite() {
    }

    static boolean isSite(String host) {
        return host != null && (host.equals("nhentai.net") || host.endsWith(".nhentai.net"));
    }

    static final String[] NAMES = {"ID", "Title", "ID and title"};

    /** Name of the .cbz by the chosen mode, without what Android doesn't accept. */
    static String fileName(int mode, String title, String id) {
        String num = digits(id) ? id : "nhentai";
        String t = safeTitle(title);
        String n = mode == 1 ? (t.isEmpty() ? num : t) : mode == 2 ? (t.isEmpty() ? num : num + " - " + t) : num;
        return n.substring(0, Math.min(120, n.length())) + ".cbz";
    }

    /** Same result as removing < > : " / \\ | ? * and control chars, collapsing spaces, trimming and stripping leading dots, without regex. */
    private static String safeTitle(String title) {
        if (title == null) {
            return "";
        }
        StringBuilder kept = new StringBuilder(title.length());
        for (int i = 0; i < title.length(); i++) {
            char c = title.charAt(i);
            if (c < 0x20 || c == 0x7f || c == '<' || c == '>' || c == ':' || c == '"' || c == '/' || c == '\\' || c == '|' || c == '?' || c == '*') {
                continue;
            }
            kept.append(c);
        }
        StringBuilder out = new StringBuilder(kept.length());
        boolean gap = false;
        for (int i = 0; i < kept.length(); i++) {
            char c = kept.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0B) {
                gap = true;
                continue;
            }
            if (gap && out.length() > 0) {
                out.append(' ');
            }
            gap = false;
            out.append(c);
        }
        int start = 0;
        while (start < out.length() && out.charAt(start) == '.') {
            start++;
        }
        return out.substring(start);
    }

    private static boolean digits(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** The same bridge from neonbrowse, with the name the script expects. */
    static final class Bridge {
        private final Tab tab;

        Bridge(Tab tab) {
            this.tab = tab;
        }

        @JavascriptInterface
        public void copyLink(String link) {
            tab.act.runOnUiThread(() -> {
                String clean = Store.flag(tab.act, "clean", true) ? LinkCleaner.clean(link) : link;
                tab.act.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("url", clean));
                tab.act.toast("copied the link ✧");
            });
        }

        @JavascriptInterface
        public void imagesReady(String token, String json) {
            tab.act.runOnUiThread(() -> ImagePicker.resolved(token, json));
        }

        @JavascriptInterface
        public void openTab(String url) {
            tab.act.runOnUiThread(() -> tab.act.newTab(url, true, tab.incognito));
        }

        @JavascriptInterface
        public void siteThumb(String fileUrl, String thumb) {
            tab.act.runOnUiThread(() -> {
                String site = SiteButtons.site(tab.url);
                if (site != null && SiteButtons.isFileOf(site, fileUrl) && SiteButtons.isFileOf(site, thumb)) {
                    Downloader.thumb(fileUrl, thumb);
                }
            });
        }

        /** Download-original button for a site (Danbooru): the file must belong to the page's own site. */
        @JavascriptInterface
        public void siteDownload(String fileUrl, String name) {
            tab.act.runOnUiThread(() -> {
                if (tab.web == null || !SiteButtons.isFile(tab.url, fileUrl)) {
                    return;
                }
                String clean = name == null ? "" : name.replace("mp4/", "");
                tab.act.download(fileUrl, SiteButtons.named(tab.act, tab.url, clean), null, tab.web.getSettings().getUserAgentString(), tab.url);
            });
        }

        /** Whole album (Erome): each one goes to the folder named after the album. */
        @JavascriptInterface
        public void siteDownloadAll(String filesJson, String name, String id) {
            tab.act.runOnUiThread(() -> {
                if (tab.web == null) {
                    return;
                }
                try {
                    org.json.JSONArray in = new org.json.JSONArray(filesJson);
                    String folder = EromeSite.albumFolder(name, id, tab.url);
                    String ua = tab.web.getSettings().getUserAgentString();
                    String site = SiteButtons.site(tab.url);
                    int n = 0;
                    for (int i = 0; i < in.length(); i++) {
                        String f = in.getString(i);
                        if (SiteButtons.isFileOf(site, f)) {
                            Downloader.start(tab.act, f, null, null, ua, tab.url, folder);
                            n++;
                        }
                    }
                    if (n > 0) {
                        tab.act.toast(n == 1 ? "fetching 1 file ✧" : "fetching " + n + " files ✧");
                    }
                } catch (org.json.JSONException ignored) {
                }
            });
        }

        @JavascriptInterface
        public void fdroidInfo(String id) {
            withUa(ua -> FDroid.IO.execute(() -> {
                String size = "";
                String error = null;
                try {
                    FDroid.Apk apk = FDroid.find(id, ua);
                    if (apk == null) {
                        error = "Incompatible";
                    } else {
                        size = apk.size;
                    }
                } catch (Throwable e) {
                    error = "Failed";
                }
                String js = "window.__neonFd&&__neonFd.info(" + org.json.JSONObject.quote(id) + "," + org.json.JSONObject.quote(size) + ","
                        + (error == null ? "null" : org.json.JSONObject.quote(error)) + "," + org.json.JSONObject.quote(FDroid.icon(id)) + ")";
                evalOnPage(js);
            }));
        }

        @JavascriptInterface
        public boolean fdroidStartsAll() {
            return Store.flag(tab.act, "fdroid_all", true);
        }

        /** The saved list goes out right away; if it's more than a day old, the fresh one is saved for the next visit. */
        @JavascriptInterface
        public void fdroidAll() {
            if (!FDroid.matches(tab.url)) {
                return;
            }
            withUa(ua -> FDroid.IO.execute(() -> {
                android.content.Context c = tab.act;
                String saved = FDroid.savedList(c);
                if (saved != null) {
                    evalOnPage("window.__neonFd&&__neonFd.all(" + saved + ")");
                    if (!FDroid.listStale(c)) {
                        return;
                    }
                }
                String fresh = null;
                try {
                    fresh = FDroid.fetchList(c, ua);
                } catch (java.io.IOException | RuntimeException ignored) {
                }
                if (saved == null) {
                    evalOnPage("window.__neonFd&&__neonFd.all(" + fresh + ")");
                }
            }));
        }

        @JavascriptInterface
        public void fdroidDownload(String id, String name) {
            if (!FDroid.matches(tab.url)) {
                return;
            }
            String page = tab.url;
            withUa(ua -> FDroid.TAP.execute(() -> {
                FDroid.Apk apk = null;
                String error = "no version works on this device";
                try {
                    apk = FDroid.find(id, ua);
                } catch (java.io.IOException | RuntimeException e) {
                    error = "couldn't reach F-Droid";
                }
                FDroid.Apk found = apk;
                String message = error;
                tab.act.runOnUiThread(() -> {
                    if (found != null) {
                        tab.act.downloadApk(found.url, FDroid.fileName(name, found.url), ua, page);
                    } else {
                        tab.act.toast(message);
                    }
                });
            }));
        }

        /** The user agent can only be read on the UI thread: the bridge runs on another one and the WebView refuses. */
        private void withUa(java.util.function.Consumer<String> next) {
            tab.act.runOnUiThread(() -> next.accept(tab.userAgent()));
        }

        private void evalOnPage(String js) {
            tab.act.runOnUiThread(() -> {
                if (tab.web != null && FDroid.matches(tab.url)) {
                    tab.web.evaluateJavascript(js, null);
                }
            });
        }

        @JavascriptInterface
        public void danbooruFilter() {
            tab.act.runOnUiThread(() -> {
                if (DanbooruSite.listing(tab.url)) {
                    tab.act.danbooruFilter(tab);
                }
            });
        }

        @JavascriptInterface
        public String nhentaiOptions() {
            return "{\"p\":true,\"t\":true,\"a\":true}";
        }

        @JavascriptInterface
        public String nhentaiState() {
            return isSite(Tab.host(tab.url)) ? Downloader.galleries() : "{}";
        }

        @JavascriptInterface
        public void nhentaiDownload(String gallery) {
            tab.act.runOnUiThread(() -> {
                if (isSite(Tab.host(tab.url))) {
                    tab.act.gallery(gallery, tab);
                }
            });
        }
    }

    static final String JS = """
(function(){
if(window.__neonNh||!window.NeonBridge)return;
window.__neonNh=1;
// The app may inject before the page has a <body>: wait for it.
function boot(){
var OPT={p:true,t:true,a:true};try{OPT=JSON.parse(NeonBridge.nhentaiOptions());}catch(e){}
var DONE='neon-nh-done',SERVERS=[1,2,3,4].map(function(n){return 'https://i'+n+'.nhentai.net';}),LANG={japanese:'ja',english:'en',chinese:'zh'};
var SVG='<svg viewBox="0 0 24 24" aria-hidden="true">',ICON={
get:SVG+'<path d="M12 4v11"/><path d="M7.5 10.8 12 15.3l4.5-4.5"/><path d="M5 19.5h14"/></svg>',
wait:SVG+'<path class="nnh-spin" d="M12 4a8 8 0 1 1-8 8"/></svg>',
done:SVG+'<path d="M5.5 12.5l4.3 4.3 8.7-9.3"/></svg>',
fail:SVG+'<path d="M19 12a7 7 0 1 1-2.2-5.1"/><path d="M19.5 3.5v4h-4"/></svg>',
run:''};
function done(){try{return JSON.parse(localStorage.getItem(DONE)||'[]');}catch(e){return [];}}
function mark(id){try{var l=done().filter(function(x){return x!==id;});l.unshift(id);localStorage.setItem(DONE,JSON.stringify(l.slice(0,2000)));}catch(e){}}
function sleep(ms){return new Promise(function(r){setTimeout(r,ms);});}
function api(path){
  var n=0;
  return (function again(){
    // No response in 20 s, give up: a stuck request would leave the button spinning forever.
    var stop=new AbortController(),timer=setTimeout(function(){stop.abort();},20000);
    return fetch(path,{credentials:'same-origin',signal:stop.signal}).finally(function(){clearTimeout(timer);}).then(function(r){
      if(r.ok)return r.json();
      if((r.status===429||r.status>=500)&&n++<5)return sleep(r.status===429?8000:1500*n).then(again);
      throw new Error(r.status===404?'The gallery doesn\\'t exist':'The site refused ('+r.status+')');
    });
  })();
}
function xml(t){return String(t).replace(/[<>&"']/g,function(c){return {'<':'&lt;','>':'&gt;','&':'&amp;','"':'&quot;',"'":'&apos;'}[c];});}
function comic(id,g,pages){
  function names(t){return (g.tags||[]).filter(function(x){return x.type===t;}).map(function(x){return x.name;});}
  var who=names('artist').length?names('artist'):names('group'),lang=names('language').map(function(l){return LANG[l];}).filter(Boolean)[0]||'',d=g.upload_date?new Date(g.upload_date*1000):null;
  return '<?xml version="1.0" encoding="utf-8"?>\\n<ComicInfo xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:xsd="http://www.w3.org/2001/XMLSchema">\\n'
    +'  <Title>'+xml(g.title&&(g.title.pretty||g.title.english)||id)+'</Title>\\n  <Writer>'+xml(who.join(', '))+'</Writer>\\n  <LanguageISO>'+lang+'</LanguageISO>\\n'
    +'  <Characters>'+xml(names('character').join(', '))+'</Characters>\\n  <Tags>'+xml(names('tag').join(', '))+'</Tags>\\n'
    +(d?'  <Year>'+d.getFullYear()+'</Year>\\n  <Month>'+(d.getMonth()+1)+'</Month>\\n  <Day>'+d.getDate()+'</Day>\\n':'')
    +'  <PageCount>'+pages+'</PageCount>\\n  <Web>https://nhentai.net/g/'+id+'/</Web>\\n  <Manga>YesAndRightToLeft</Manga>\\n</ComicInfo>\\n';
}
function paint(b,state){if(b.dataset.state===state)return;b.dataset.state=state;b.querySelector('.nnh-i').innerHTML=ICON[state];}
function get(id,b){
  // Waiting too long is a sign something got stuck: the tap counts again.
  if(b.dataset.state==='run'||(b.dataset.state==='wait'&&Date.now()-(b.since||0)<25000))return;
  if(OPT.a&&b.dataset.state==='done'&&Date.now()-(b.asked||0)>3000){b.asked=Date.now();toast('Already downloaded. Tap again to download again');return;}
  paint(b,'wait');b.since=Date.now();
  setTimeout(function(){if(b.dataset.state==='wait'&&Date.now()-b.since>=24000){paint(b,'get');toast('It didn\\'t work. Tap again');}},25000);
  Promise.all([api('/api/v2/galleries/'+id),api('/api/v2/cdn').then(function(c){return c.image_servers;}).catch(function(){return null;})]).then(function(r){
    var g=r[0],pages=(g.pages||[]).map(function(p){return p.path.replace(/^\\//,'');});
    if(!pages.length)throw new Error('Gallery has no pages');
    var title=g.title&&(g.title.pretty||g.title.english)||'nhentai '+id;
    NeonBridge.nhentaiDownload(JSON.stringify({id:id,title:title,pages:pages,servers:r[1]&&r[1].length?r[1]:SERVERS,comic:comic(id,g,pages.length)}));
    poll();
  }).catch(function(e){paint(b,'fail');toast(e.message||'Failed');});
}
var toastTimer;
function toast(t){var n=document.querySelector('.nnh-toast');if(!n){n=document.createElement('div');n.className='nnh-toast';document.body.append(n);}
  n.textContent=t;n.classList.add('on');clearTimeout(toastTimer);toastTimer=setTimeout(function(){n.classList.remove('on');},2600);}
function button(id,cls,label){
  var b=document.createElement('button');b.type='button';b.className='nnh '+cls;b.dataset.id=id;b.setAttribute('aria-label','Download CBZ');
  b.innerHTML='<span class="nnh-i"></span>'+(label?'<span class="nnh-t">'+label+'</span>':'');
  paint(b,done().indexOf(id)>=0?'done':'get');
  // The site's ads listen to taps on the page and sometimes swallow the click: the button also responds on finger lift.
  var down=null,last=0;
  function fire(e){e.preventDefault();e.stopPropagation();if(Date.now()-last<700)return;last=Date.now();get(b.dataset.id,b);}
  b.addEventListener('pointerdown',function(e){down={x:e.clientX,y:e.clientY};e.stopPropagation();},true);
  b.addEventListener('pointerup',function(e){if(down&&Math.abs(e.clientX-down.x)<12&&Math.abs(e.clientY-down.y)<12)fire(e);down=null;},true);
  b.addEventListener('click',fire,true);
  return b;
}
// Progress comes from the app, which does the downloading: ring on the cover and percentage on the gallery button.
var known={};
function show(b){
  var s=known[b.dataset.id],t=b.querySelector('.nnh-t');
  if(!s){if(b.dataset.state==='run')paint(b,done().indexOf(b.dataset.id)>=0?'done':'get');if(t)t.textContent='CBZ';return;}
  var state=s[0],pct=Math.round(s[3]/10);
  if(state===3){if(done().indexOf(b.dataset.id)<0)mark(b.dataset.id);paint(b,'done');if(t)t.textContent='CBZ';return;}
  if(state===4||state===2){paint(b,state===4?'fail':'get');if(t)t.textContent=state===4?'Failed':'Paused';return;}
  paint(b,'run');
  b.style.setProperty('--p',pct+'%');
  b.querySelector('.nnh-i').textContent=state===0?'…':pct+'%';
  if(t)t.textContent=s[2]?s[1]+' of '+s[2]+' pages':'Starting…';
}
function poll(){
  try{known=JSON.parse(NeonBridge.nhentaiState()||'{}');}catch(e){known={};}
  document.querySelectorAll('.nnh').forEach(show);
}
setInterval(function(){if(!document.hidden&&document.querySelector('.nnh'))poll();},700);
// Page counts for each gallery: they come in the API responses the site itself already requests (embedded in the page and the following ones).
var PAGES='neon-nh-pages',pages={};
try{pages=JSON.parse(localStorage.getItem(PAGES)||'{}');}catch(e){}
var saveDue=0;
function learn(data){
  if(!data||typeof data!=='object')return;
  var list=Array.isArray(data)?data:[data].concat(data.result||[],data.related||[]),got=false;
  list.forEach(function(g){if(g&&g.id&&g.num_pages&&pages[g.id]!==g.num_pages){pages[g.id]=g.num_pages;got=true;}});
  if(!got)return;
  var ids=Object.keys(pages);if(ids.length>4000)ids.slice(0,ids.length-3000).forEach(function(k){delete pages[k];});
  clearTimeout(saveDue);saveDue=setTimeout(function(){try{localStorage.setItem(PAGES,JSON.stringify(pages));}catch(e){}},500);
  scan();
}
var API=/\\/api\\/v2\\/(galleries|search|favorites)\\b/;
document.querySelectorAll('script[data-sveltekit-fetched]').forEach(function(s){
  if(API.test(s.dataset.url||''))try{learn(JSON.parse(JSON.parse(s.textContent).body));}catch(e){}
});
var siteFetch=window.fetch;
window.fetch=function(){
  var r=siteFetch.apply(this,arguments),u=String(arguments[0]&&arguments[0].url||arguments[0]);
  if(API.test(u))r.then(function(x){if(x.ok)x.clone().json().then(learn).catch(function(){});}).catch(function(){});
  return r;
};
var fab=null;
function scan(){
  var m=/^\\/g\\/(\\d+)\\/?$/.exec(location.pathname),id=m&&m[1];
  if(id&&(!fab||fab.dataset.id!==id)){if(fab)fab.remove();fab=button(id,'nnh-fab','CBZ');document.body.append(fab);show(fab);}
  else if(!id&&fab){fab.remove();fab=null;}
  document.querySelectorAll('.gallery a.cover[href^="/g/"]').forEach(function(a){
    var card=a.closest('.gallery'),g=/\\/g\\/(\\d+)/.exec(a.getAttribute('href')),b=card&&card.querySelector('.nnh-thumb');
    if(!card||!g)return;
    if(!OPT.t){}else if(!b){b=button(g[1],'nnh-thumb','');card.append(b);}
    else if(b.dataset.id!==g[1]){b.dataset.id=g[1];paint(b,done().indexOf(g[1])>=0?'done':'get');}
    var n=card.querySelector('.nnh-pages');
    if(!n){n=document.createElement('span');n.className='nnh-pages';card.append(n);}
    var count=pages[g[1]];
    n.hidden=!count||!OPT.p;n.textContent=count?String(count):'';
  });
}
var s=document.createElement('style');
s.textContent='.gallery{position:relative}.nnh{display:flex;align-items:center;justify-content:center;gap:6px;padding:0;border:0;cursor:pointer;color:#fff;background:linear-gradient(135deg,#ed2553,#ff6b8b);box-shadow:0 4px 14px rgba(0,0,0,.35);-webkit-tap-highlight-color:transparent;transition:transform .16s ease-out,background .2s}'
+'.nnh:active{transform:scale(.92)}.nnh svg{display:block;width:18px;height:18px;fill:none;stroke:currentColor;stroke-width:2.2;stroke-linecap:round;stroke-linejoin:round}'
+'.nnh[data-state=done]{background:linear-gradient(135deg,#1f9d55,#3ccf7a)}.nnh[data-state=fail]{background:linear-gradient(135deg,#7a7f8c,#a1a6b3)}'
+'.nnh-fab{position:fixed;right:16px;bottom:104px;z-index:2147483000;height:52px;padding:0 20px 0 16px;border-radius:26px;font:600 15px/1 system-ui,sans-serif}'
+'.nnh-thumb{position:absolute;right:6px;bottom:6px;z-index:10;width:40px;height:40px;border-radius:50%}.nnh-thumb svg{width:16px;height:16px}'
+'.nnh-pages{position:absolute;left:6px;top:6px;z-index:10;padding:3px 8px;border-radius:10px;background:rgba(20,21,26,.82);color:#fff;font:600 11.5px/1.2 system-ui,sans-serif;font-variant-numeric:tabular-nums;pointer-events:none}.nnh-pages[hidden]{display:none}'
+'.nnh[data-state=run]{background:conic-gradient(#ff6b8b var(--p,0%),rgba(20,21,26,.85) 0);font:700 11px/1 system-ui,sans-serif;font-variant-numeric:tabular-nums}'
+'.nnh-thumb[data-state=run] .nnh-i{display:flex;align-items:center;justify-content:center;width:30px;height:30px;border-radius:50%;background:rgba(20,21,26,.9)}'
+'.nnh-fab[data-state=run]{background:linear-gradient(90deg,#ed2553 var(--p,0%),rgba(20,21,26,.92) var(--p,0%));font-variant-numeric:tabular-nums}'
+'.nnh-fab .nnh-i{font:700 14px/1 system-ui,sans-serif}'
+'.nnh-spin{transform-origin:12px 12px;animation:nnh-spin .9s linear infinite}@keyframes nnh-spin{to{transform:rotate(360deg)}}'
+'.nnh-toast{position:fixed;left:50%;bottom:170px;z-index:2147483001;max-width:84vw;padding:10px 16px;border-radius:18px;background:rgba(20,21,26,.92);color:#fff;font:500 14px/1.35 system-ui,sans-serif;text-align:center;transform:translate(-50%,12px);opacity:0;pointer-events:none;transition:opacity .2s,transform .2s}'
+'.nnh-toast.on{opacity:1;transform:translate(-50%,0)}@media (prefers-reduced-motion:reduce){.nnh,.nnh-toast{transition:none}.nnh-spin{animation-duration:2.4s}}';
document.head.append(s);
scan();
poll();
var due=0;
new MutationObserver(function(){if(!due)due=setTimeout(function(){due=0;scan();},120);}).observe(document.body,{childList:true,subtree:true});
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',boot,{once:true});else boot();
})();
""";
}
