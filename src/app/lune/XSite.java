package app.lune;

import org.json.JSONObject;

import java.util.regex.Pattern;

/** X (Twitter): holding a video plays it right there, the light style, hiding on back, and the block button next to the name. */
final class XSite {
    /** Requests that only count what the person does on the site. */
    private static final Pattern TELEMETRY = Pattern.compile(
            "^https://([a-z0-9-]+\\.)*(x|twitter)\\.com/([^?#]*/)?(jot/|promoted_content/log)");

    private XSite() {
    }

    /** The page's host is the same instance on every request: keeps the last answer instead of rescanning it each time. */
    private static final class LastHost {
        final String raw;
        final boolean site;

        LastHost(String raw, boolean site) {
            this.raw = raw;
            this.site = site;
        }
    }

    private static volatile LastHost lastHost;

    static boolean isSite(String host) {
        if (host == null) {
            return false;
        }
        LastHost cached = lastHost;
        if (cached != null && cached.raw == host) {
            return cached.site;
        }
        String h = host;
        for (int i = 0, n = h.length(); i < n; i++) {
            char c = h.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                h = h.toLowerCase(java.util.Locale.ROOT);
                break;
            }
        }
        boolean site = h.equals("x.com") || h.endsWith(".x.com") || h.equals("twitter.com") || h.endsWith(".twitter.com");
        lastHost = new LastHost(host, site);
        return site;
    }

    /** Runs on every subresource request of the site: the two paths the expression accepts are checked first. */
    static boolean isTelemetry(String requestUrl) {
        if (requestUrl == null) {
            return false;
        }
        if (requestUrl.indexOf("jot/") < 0 && requestUrl.indexOf("promoted_content/log") < 0) {
            return false;
        }
        return TELEMETRY.matcher(requestUrl).find();
    }

    /** Both variants already built: the script used to be assembled and quoted again on every opened page. */
    private static volatile String liteAds, litePlain;

    /** Light X style: removes blur, transitions and animations and, with the blocker on, the sponsored posts. */
    static String liteStyle(boolean hideAds) {
        String hit = hideAds ? liteAds : litePlain;
        if (hit != null) {
            return hit;
        }
        String css = "*{backdrop-filter:none!important;-webkit-backdrop-filter:none!important;transition:none!important;"
                + "animation-duration:0s!important;animation-delay:0s!important;scroll-behavior:auto!important}"
                + (hideAds ? "[data-testid=\"placementTracking\"]:has(article){display:none!important}" : "");
        String out = "(function(){if(document.getElementById('b2-lite'))return;var s=document.createElement('style');s.id='b2-lite';s.textContent="
                + JSONObject.quote(css) + ";(document.head||document.documentElement).appendChild(s);"
                + "['https://video.twimg.com','https://pbs.twimg.com','https://abs.twimg.com','https://api.x.com'].forEach(function(h){var l=document.createElement('link');l.rel='preconnect';l.href=h;l.crossOrigin='';(document.head||document.documentElement).appendChild(l);});})();";
        if (hideAds) {
            liteAds = out;
        } else {
            litePlain = out;
        }
        return out;
    }

    /** Block button. Uses the site's own menu, with the taps done from here. */
    static final String JS = """
(function(){
if(window.__lunexBlock)return;window.__lunexBlock=1;
// The app may inject before the page has a documentElement: wait for it (same as nhentai/F-Droid).
function boot(){
var busy=false,NS='http://www.w3.org/2000/svg',style=document.createElement('style');
// While blocking, the site's menu opens and closes invisibly.
style.textContent='html.nb-x-busy #layers,html.nb-x-busy [data-base-ui-portal]{opacity:0!important}'
+'.nb-x-block{flex:none;display:inline-flex;align-items:center;justify-content:center;width:30px;height:30px;margin:-7px 0 -7px 2px;padding:0;border:0;border-radius:15px;background:none;color:rgb(113,118,123);cursor:pointer;align-self:center;-webkit-tap-highlight-color:transparent}'
+'.nb-x-block svg{width:17px;height:17px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round}'
+'.nb-x-block:active{background:rgba(244,33,46,.18);color:rgb(244,33,46)}.nb-x-block.on{color:rgb(244,33,46)}.nb-x-block.wait{color:rgb(244,33,46);animation:nb-x 1s ease-in-out infinite}@keyframes nb-x{50%{opacity:.25}}'
+'.nb-x-toast{position:fixed;left:50%;bottom:84px;transform:translateX(-50%);z-index:2147483647;display:flex;align-items:center;gap:14px;max-width:88vw;padding:11px 18px;border-radius:24px;background:rgba(20,23,28,.96);color:#fff;font:600 14px/1.3 sans-serif;box-shadow:0 6px 24px rgba(0,0,0,.5)}.nb-x-toast a{color:rgb(106,200,255);text-decoration:none;white-space:nowrap}';
document.documentElement.appendChild(style);

function shown(e){return e&&e.getClientRects().length>0;}
function wait(find){return new Promise(function(ok,no){
  var end=Date.now()+4000;
  (function look(){var e=find();if(e)ok(e);else if(Date.now()>end)no(new Error('menu'));else setTimeout(look,40);})();
});}
// On the post itself the menu has no "block": it gets noted, and the button no longer shows there.
var mine=[];try{mine=JSON.parse(localStorage.getItem('b2xMine')||'[]');}catch(e){}
function own(user){mine.push(user.toLowerCase());try{localStorage.setItem('b2xMine',JSON.stringify(mine.slice(-5)));}catch(e){}
  document.querySelectorAll('.nb-x-block').forEach(function(b){if(b.dataset.user.toLowerCase()===user.toLowerCase())b.remove();});}
function toast(text,user){
  var old=document.querySelector('.nb-x-toast');if(old)old.remove();
  var t=document.createElement('div');t.className='nb-x-toast';t.append(text);
  if(user){var a=document.createElement('a');a.href='/'+user;a.textContent='View profile';t.append(a);}
  document.body.append(t);setTimeout(function(){t.remove();},user?5000:3500);
}
function mentions(e,user){return new RegExp('@'+user+'(?![A-Za-z0-9_])','i').test(e.textContent);}
function block(button,user,dots){
  if(busy||!dots||!dots.isConnected)return;
  busy=true;button.classList.add('wait');document.documentElement.classList.add('nb-x-busy');
  var word='';
  dots.click();
  // Wait for the menu to mention the person from the button; without that nothing is tapped.
  wait(function(){
    var items=[].slice.call(document.querySelectorAll('[role="menuitem"]')).filter(shown);
    var theirs=items.filter(function(i){return mentions(i,user);});
    var hit=theirs.filter(function(i){return i.getAttribute('data-testid')==='block'||/^\\s*(un|des)?(block|bloque)/i.test(i.textContent);})[0];
    return hit||(items.length>1&&!theirs.length?'own':null);
  }).then(function(item){
    if(item==='own')throw new Error('own');
    if(/^\\s*(unblock|desbloque)/i.test(item.textContent))throw new Error('already');
    // "Block @someone" in the menu, "Block" in the confirmation.
    word=item.textContent.replace(/@[A-Za-z0-9_]+/g,'').trim().toLowerCase();
    item.click();
    return wait(function(){
      var old=document.querySelector('[data-testid="confirmationSheetConfirm"]');if(shown(old))return old;
      var sheets=[].slice.call(document.querySelectorAll('[role="alertdialog"],[role="dialog"]')).filter(function(d){return shown(d)&&mentions(d,user);});
      for(var i=0;i<sheets.length;i++){
        var hit=[].slice.call(sheets[i].querySelectorAll('button,[role="button"]')).filter(function(b){return b.textContent.trim().toLowerCase()===word;})[0];
        if(hit)return hit;
      }
      return null;
    });
  }).then(function(confirm){
    confirm.click();
    document.querySelectorAll('.nb-x-block').forEach(function(b){if(b.dataset.user===user)b.classList.add('on');});
    // X shows its own notice, with undo, on the new site.
    if(document.querySelector('[data-testid="confirmationSheetConfirm"]'))toast('@'+user+' blocked',user);
  }).catch(function(e){
    if(e.message==='own')own(user);else if(e.message==='already')toast('@'+user+' is already blocked',user);else toast('Couldn\\'t block @'+user);
    var at=document.activeElement||document.body;
    at.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',code:'Escape',keyCode:27,which:27,bubbles:true,cancelable:true}));
  }).then(function(){
    busy=false;button.classList.remove('wait');
    setTimeout(function(){document.documentElement.classList.remove('nb-x-busy');},300);
  });
}
function make(user,dots){
  var b=document.createElement('button'),s=document.createElementNS(NS,'svg'),p=document.createElementNS(NS,'path');
  b.type='button';b.className='nb-x-block';b.dataset.user=user;b.setAttribute('aria-label','Block @'+user);
  s.setAttribute('viewBox','0 0 24 24');p.setAttribute('d','M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM5.700 5.700l12.600 12.600');s.append(p);b.append(s);
  // The tap must not open the post.
  ['pointerdown','pointerup','mousedown','mouseup','touchstart','touchend'].forEach(function(n){b.addEventListener(n,function(e){e.stopPropagation();},{passive:true});});
  b.addEventListener('click',function(e){e.preventDefault();e.stopPropagation();block(b,user,dots());});
  return b;
}
// The post's three dots: the only header menu that is not the reply, repost and share buttons.
function dotsOf(post){
  var old=post.querySelector('[data-testid="caret"]');if(old)return old;
  return [].slice.call(post.querySelectorAll('button[aria-haspopup="menu"]')).filter(function(b){return b.closest('article')===post&&!b.closest('[data-engagement-action]');})[0];
}
// The link with the name: same destination as the @, but with other text.
function nameOf(post,dots){
  for(var box=dots.parentElement;box&&post.contains(box);box=box.parentElement){
    var links=box.querySelectorAll('a[href^="/"]');
    for(var i=0;i<links.length;i++){
      var m=/^\\/([A-Za-z0-9_]{1,15})$/.exec(links[i].getAttribute('href')),t=links[i].textContent.trim();
      if(m&&t&&t.charAt(0)!=='@'&&links[i].closest('article')===post)return {user:m[1],link:links[i]};
    }
    if(box===post)break;
  }
  return null;
}
// Only posts near the screen are examined: X keeps dozens in the DOM and examining all of them on every change was slow.
var vis=new Set(),seen=new WeakSet(),timer=0;
function later(){if(timer)return;timer=setTimeout(function(){timer=0;if(window.requestIdleCallback)requestIdleCallback(scan,{timeout:1200});else scan();},400);}
var io=new IntersectionObserver(function(es){es.forEach(function(e){if(e.isIntersecting)vis.add(e.target);else vis.delete(e.target);});later();},{rootMargin:'400px 0px'});
function watch(){document.querySelectorAll('article').forEach(function(a){if(!seen.has(a)){seen.add(a);io.observe(a);}});}
function scan(){
  watch();
  vis.forEach(function(post){
    if(!post.isConnected){vis.delete(post);return;}
    var dots=dotsOf(post);if(!dots)return;
    var name=nameOf(post,dots),now=post.querySelector('.nb-x-block');
    if(now&&now.closest('article')!==post)now=null;
    if(!name||mine.indexOf(name.user.toLowerCase())>=0){if(now)now.remove();return;}
    // The list reuses its frames: the button must always belong to the person written there.
    if(now&&now.dataset.user===name.user)return;
    if(now)now.remove();
    var spot=name.link.parentElement;
    spot.insertAdjacentElement('afterend',make(name.user,function(){return dotsOf(post);}));
  });
}
new MutationObserver(later).observe(document.documentElement,{childList:true,subtree:true});
scan();
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',boot,{once:true});else boot();
})()
""";

    static final String HOLD_JS = """
(function(){
if(window.__lunehold)return;window.__lunehold=1;
var timer=0,sx=0,sy=0,hit=null,held=false,heldAt=0,cur=null;
function pick(t,x,y){
  var box=t.closest&&(t.closest('[data-testid="videoPlayer"]')||t.closest('article'));if(!box)return null;
  var list=box.querySelectorAll('video');
  for(var i=0;i<list.length;i++){var r=list[i].getBoundingClientRect();if(x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom)return list[i];}
  return null;
}
function fire(){
  timer=0;if(!hit)return;var v=hit;hit=null;held=true;
  try{navigator.vibrate&&navigator.vibrate(14);}catch(e){}
  if(v===cur&&!v.paused){v.pause();cur=null;return;}
  if(cur&&cur!==v)cur.pause();
  cur=v;v.muted=false;var p=v.play();if(p&&p.catch)p.catch(function(){});
}
function drop(){clearTimeout(timer);timer=0;hit=null;}
document.addEventListener('touchstart',function(e){
  drop();held=false;
  if(e.touches.length!==1)return;
  var c=e.touches[0],v=pick(e.target,c.clientX,c.clientY);if(!v)return;
  hit=v;sx=c.clientX;sy=c.clientY;timer=setTimeout(fire,280);
},{passive:true,capture:true});
document.addEventListener('touchmove',function(e){
  if(!timer)return;var c=e.touches[0];
  if(Math.abs(c.clientX-sx)>10||Math.abs(c.clientY-sy)>10)drop();
},{passive:true,capture:true});
document.addEventListener('touchend',function(e){
  drop();
  if(held){heldAt=Date.now();if(e.cancelable)e.preventDefault();}
},{passive:false,capture:true});
document.addEventListener('touchcancel',drop,{passive:true,capture:true});
['click','contextmenu'].forEach(function(n){
  document.addEventListener(n,function(e){
    if(held||Date.now()-heldAt<900){e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();}
  },true);
});
})();
""";
}
