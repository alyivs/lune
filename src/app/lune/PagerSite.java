package app.lune;

/**
 * The neonbrowse media script, whole: a copy-link button on every image and video, enlarge thumbnails,
 * filter (all, videos, images, gifs), the ‹ › and ↩ previous/next page buttons and swipe to change page.
 * The colors come from Ui. The bridge is NeonBridge.copyLink (NhentaiSite.Bridge).
 */
final class PagerSite {
    private PagerSite() {
    }

    static final String JS = """
(function(){
if(window.__lunemedia)return;
window.__lunemedia=1;
var LITE=false;
function boot(){
var root=document.documentElement;if(!root){setTimeout(boot,30);return;}
// On Pinterest the buttons are the app's job (search, scroll, download): the ones from here stacked on top of them.
if(/(^|\\.)pinterest\\./.test(location.hostname))root.classList.add('nm-pin');
var RX=/\\.(jpe?g|png|gif|webp|avif|bmp|webm|mp4|mov|mkv|m4v|avi)(\\?|#|$)/i;
var VID=/\\.(webm|mp4|mov|mkv|m4v|avi)(\\?|#|$)/i;
var Z='2147483646';
var NS='http://www.w3.org/2000/svg';
var st=document.createElement('style');
st.textContent='.nm-fab{position:fixed;top:14px;right:14px;z-index:'+Z+';display:none;align-items:center;padding:9px 14px;border-radius:22px;background:rgba(33,25,21,.9);color:#fff;font:600 13px sans-serif;border:1px solid rgba(255,255,255,.2);box-shadow:0 6px 20px rgba(0,0,0,.45)}'
+'.nm-nolinks .nm-layer{display:none!important}'
+'.nm-pin .nm-layer,.nm-pin .nm-pager button,.nm-pin .nm-menu,.nm-pin .nm-fab{display:none!important}'
+'.nm-nopager .nm-prev,.nm-nopager .nm-next{display:none!important}'
+'.nm-layer{position:absolute;left:0;top:0;width:0;height:0;z-index:'+Z+';pointer-events:none;contain:layout style}'
+'.nm-dl{position:absolute;left:0;top:0;pointer-events:auto;height:18px;padding:0 6px 0 5px;gap:4px;border-radius:9px;display:flex;align-items:center;color:#e8e8f0;background:rgba(33,25,21,.86);border:1px solid rgba(255,255,255,.16);box-shadow:0 2px 6px rgba(0,0,0,.35);font:800 8px/1 sans-serif;letter-spacing:.3px;transition:background .15s}'
+'.nm-dl svg{width:12px;height:12px;fill:none;stroke:currentColor;stroke-width:2.2;stroke-linecap:round;stroke-linejoin:round;pointer-events:none;display:block}'
+'.nm-k{pointer-events:none}.nm-dl.v .nm-k{color:#6cb4ff}.nm-dl.g .nm-k{color:#d29bff}.nm-dl.i .nm-k{color:#b8bccb}'
+'.nm-dl.nm-ok{background:rgba(52,199,89,.95)}.nm-dl.nm-ok .nm-k{color:#fff}'
+'.nm-big{max-width:100%!important;width:auto!important;height:auto!important;max-height:none!important}';
root.appendChild(st);
function mkSvg(type){
  var s=document.createElementNS(NS,'svg');s.setAttribute('viewBox','0 0 24 24');
  if(type===1){
    var p=document.createElementNS(NS,'path');p.setAttribute('d','M5 12.5l4.5 4.5L19 7.5');s.appendChild(p);
  }else{
    var r=document.createElementNS(NS,'rect');r.setAttribute('x','9');r.setAttribute('y','9');r.setAttribute('width','11');r.setAttribute('height','11');r.setAttribute('rx','2.5');s.appendChild(r);
    var d=document.createElementNS(NS,'path');d.setAttribute('d','M5 15V6.5A2.5 2.5 0 0 1 7.5 4H15');s.appendChild(d);
  }
  return s;
}
var linkTpl=mkSvg(0),okTpl=mkSvg(1);
var KP={v:['M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z','M10 9l5 3-5 3z'],
g:['M7.2 8.4C5 8.4 3.2 10 3.2 12s1.8 3.6 4 3.6c3.9 0 5.7-7.2 9.6-7.2 2.2 0 4 1.6 4 3.6s-1.8 3.6-4 3.6c-3.9 0-5.7-7.2-9.6-7.2z'],
i:['M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z','M8.5 8a1.5 1.5 0 1 0 0 3 1.5 1.5 0 1 0 0-3z','M21 16l-5-5-9 9'],
a:['M8 4h11a2 2 0 0 1 2 2v9','M5 8h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z']};
function kindSvg(k){
  var s=document.createElementNS(NS,'svg');s.setAttribute('viewBox','0 0 24 24');
  KP[k].forEach(function(d){var p=document.createElementNS(NS,'path');p.setAttribute('d',d);s.appendChild(p);});
  return s;
}
function setKind(el,k){while(el.firstChild)el.removeChild(el.firstChild);el.appendChild(kindSvg(k));}
function setIcon(b,ok){var c=b._icon;while(c.firstChild)c.removeChild(c.firstChild);c.appendChild((ok?okTpl:linkTpl).cloneNode(true));}
function postLink(el){
  var c=el.closest('.postContainer,.post,article,[data-testid="cellInnerDiv"]');
  if(c){
    var q=c.querySelector('a[href*="#p"]');if(q)return q.href;
    var t=c.querySelector('a[href*="/status/"]');if(t)return t.href.replace(/\\/(photo|video)\\/\\d+.*$/,'');
  }
  var a=el.closest('a[href]');
  if(a&&!RX.test(a.href)&&a.href.indexOf('javascript:')!==0)return a.href;
  return location.href;
}
var layer=document.createElement('div');layer.className='nm-layer';root.appendChild(layer);
var pool=[],live=new Map(),seen=new WeakSet(),dirty=new Set(),raf=0;
function grab(){
  var b=pool.pop();
  if(!b){
    b=document.createElement('button');b.className='nm-dl';
    b._kind=document.createElement('span');b._kind.className='nm-k';b.appendChild(b._kind);
    b._icon=document.createElement('span');b.appendChild(b._icon);setIcon(b,false);
    b.addEventListener('click',function(e){
      e.preventDefault();e.stopPropagation();if(!b._el)return;
      NeonBridge.copyLink(postLink(b._el));setIcon(b,true);b.classList.add('nm-ok');
      setTimeout(function(){setIcon(b,false);b.classList.remove('nm-ok');},950);
    },true);
    layer.appendChild(b);
  }
  return b;
}
function hide(b){if(b._vis!==0){b._vis=0;b.style.display='none';}}
function ext(u){var m=/\\.([a-z0-9]{3,4})(\\?|#|$)/i.exec(u||'');return m&&RX.test('.'+m[1])?m[1].toUpperCase():null;}
function kind(el){
  if(el.tagName==='VIDEO')return ['v',ext(el.currentSrc||el.src)||'VIDEO'];
  var a=el.closest('a[href]'),e=a&&ext(a.href);
  if(e)return [VID.test('.'+e)?'v':e==='GIF'?'g':'i',e];
  var src=el.currentSrc||el.src||'';
  if(/\\.gif(\\?|#|$)/i.test(src))return ['g','GIF'];
  var hint=((el.title||'')+' '+(el.alt||'')+' '+el.className+' '+(el.parentNode&&el.parentNode.className||'')+' '+(a&&a.className||'')).toLowerCase();
  if(/\\b(video|webm|mp4|animated_webm|has_audio|sound)\\b/.test(hint))return ['v','VIDEO'];
  if(/\\b(gif|animated|animated_gif)\\b/.test(hint))return ['g','GIF'];
  return ['i',ext(src)||'IMG'];
}
function flush(){
  raf=0;if(!dirty.size||document.hidden)return;
  var sx=scrollX,sy=scrollY,jobs=[],show=[];
  dirty.forEach(function(el){
    var b=live.get(el);if(!b)return;
    if(!el.isConnected){jobs.push([el,b,null]);return;}
    jobs.push([el,b,el.getBoundingClientRect()]);
  });
  dirty.clear();
  for(var i=0;i<jobs.length;i++){
    var j=jobs[i],el=j[0],b=j[1],r=j[2];
    if(!r){ro.unobserve(el);hide(b);b._el=null;live.delete(el);pool.push(b);continue;}
    if(r.width<70||r.height<50){hide(b);continue;}
    var src=el.currentSrc||el.src||'';
    if(!el._nk||el._nkSrc!==src){
      el._nk=kind(el);el._nkSrc=src;
      var k=el._nk[0];
      setKind(b._kind,k);
      b.className='nm-dl '+k;b._w=0;
    }
    if(b._vis!==1){b._vis=1;b.style.display='flex';b._w=0;}
    show.push([b,r]);
  }
  // Write everything first, then measure everything: alternating forces the page to redo the layout on every badge.
  show.forEach(function(p){if(!p[0]._w)p[0]._w=p[0].offsetWidth||44;});
  for(var n=0;n<show.length;n++){
    var b=show[n][0],r=show[n][1],top=r.top+sy+4;
    var bx='translate('+Math.round(r.right+sx-b._w-4)+'px,'+Math.round(top)+'px)';
    if(b._pos!==bx){b._pos=bx;b.style.transform=bx;}
  }
}
function queue(el){dirty.add(el);if(!raf)raf=requestAnimationFrame(flush);}
function relayout(){live.forEach(function(b,el){dirty.add(el);});if(dirty.size&&!raf)raf=requestAnimationFrame(flush);}
var ro=new ResizeObserver(function(es){for(var i=0;i<es.length;i++)queue(es[i].target);});
var io=new IntersectionObserver(function(entries){
  for(var i=0;i<entries.length;i++){
    var en=entries[i],el=en.target,b=live.get(el);
    if(en.isIntersecting){
      if(!b){b=grab();b._el=el;live.set(el,b);ro.observe(el);}
      dirty.add(el);
    }else if(b){
      dirty.delete(el);ro.unobserve(el);hide(b);b._el=null;live.delete(el);pool.push(b);
    }
  }
  if(dirty.size&&!raf)raf=requestAnimationFrame(flush);
},{rootMargin:LITE?'120px 0px':'200px 0px'});
var fab=document.createElement('button');fab.className='nm-fab';root.appendChild(fab);
var expanded=[],thumbCount=0,rt=0,mt=0,newMedia=true,newLinks=true;
function scheduleRefresh(){clearTimeout(rt);rt=setTimeout(refresh,320);}
// On X, avatars, emojis and icons are hundreds of images with nothing to download: only media ones are observed.
function worth(el){
  if(!LITE||el.tagName!=='IMG')return true;
  var u=el.currentSrc||el.src||'';
  return u.indexOf('/media/')>0||u.indexOf('video_thumb')>0||u.indexOf('/card_img/')>0;
}
function watch(el){
  if(seen.has(el)||!worth(el))return;seen.add(el);io.observe(el);
  if(el.tagName==='IMG'&&!expanded.length){var a=el.closest('a[href]');if(a&&RX.test(a.href)&&!a.dataset.nmDone){thumbCount++;scheduleRefresh();}}
}
function scan(){
  var list=document.getElementsByTagName('img');for(var i=0;i<list.length;i++)watch(list[i]);
  list=document.getElementsByTagName('video');for(var k=0;k<list.length;k++)watch(list[k]);
}
function thumbs(){var out=[];document.querySelectorAll('a[href] img').forEach(function(img){var a=img.closest('a[href]');if(RX.test(a.href)&&!a.dataset.nmDone)out.push([a,img]);});return out;}
function refresh(){
  if(expanded.length){fab.style.display='flex';fab.textContent='▣';return;}
  var list=thumbs();thumbCount=list.length;
  fab.style.display=thumbCount>=3?'flex':'none';
  if(thumbCount>=3)fab.textContent='⤢ '+thumbCount;
}
var target=document.body||root;
// Page changes are left for idle moments: touch and video come first.
var pend=[],pt=0;
function drain(){pt=0;var m=pend;pend=[];process(m);}
function process(muts){
  var found=false;
  for(var i=0;i<muts.length;i++){
    var ns=muts[i].addedNodes,gone=muts[i].removedNodes;
    // Just a text swap (clocks, counters) does not ask for a new scan.
    for(var g=0;!(newLinks&&newMedia)&&g<gone.length;g++)if(gone[g].nodeType===1)newMedia=newLinks=true;
    for(var j=0;j<ns.length;j++){
      var n=ns[j];if(n.nodeType!==1||n===layer||n===fab||layer.contains(n)||!n.isConnected)continue;
      newMedia=newLinks=true;
      if(n.tagName==='IMG'||n.tagName==='VIDEO'){watch(n);found=true;}
      else if(n.getElementsByTagName){
        var a=n.getElementsByTagName('img');for(var x=0;x<a.length;x++){watch(a[x]);found=true;}
        a=n.getElementsByTagName('video');for(var y=0;y<a.length;y++){watch(a[y]);found=true;}
      }
    }
  }
  if(newMedia)schedMedia();
  if(newLinks)schedLinks();
  if(found){clearTimeout(mt);mt=setTimeout(relayout,160);}
}
new MutationObserver(function(muts){
  for(var i=0;i<muts.length;i++)pend.push(muts[i]);
  if(!pt)pt=window.requestIdleCallback?requestIdleCallback(drain,{timeout:LITE?500:250}):setTimeout(drain,150);
}).observe(target,{childList:true,subtree:true});
function onMedia(e){var t=e.target;if(t&&(t.tagName==='IMG'||t.tagName==='VIDEO')){newMedia=true;schedMedia();if(live.has(t))queue(t);else watch(t);}}
document.addEventListener('load',onMedia,true);
document.addEventListener('loadedmetadata',onMedia,true);
document.addEventListener('DOMContentLoaded',function(){scan();relayout();refresh();});
addEventListener('load',function(){scan();relayout();refresh();});
addEventListener('resize',function(){clearTimeout(mt);mt=setTimeout(relayout,140);});
scan();refresh();
fab.onclick=function(){
  if(expanded.length){
    expanded.forEach(function(x){if(x.media!==x.img)x.media.replaceWith(x.img);x.img.src=x.src;x.img.className=x.cls;x.img.removeAttribute('style');if(x.style)x.img.setAttribute('style',x.style);delete x.a.dataset.nmDone;});
    expanded=[];refresh();setTimeout(relayout,180);return;
  }
  thumbs().forEach(function(p){
    var a=p[0],img=p[1],x={a:a,img:img,src:img.src,cls:img.className,style:img.getAttribute('style'),media:img};
    a.dataset.nmDone='1';
    if(VID.test(a.href)){var v=document.createElement('video');v.src=a.href;v.controls=true;v.loop=true;v.preload='metadata';v.className='nm-big';v.addEventListener('click',function(e){e.stopPropagation();},true);img.replaceWith(v);x.media=v;}
    else{img.removeAttribute('srcset');img.src=a.href;img.className=(img.className+' nm-big').trim();}
    expanded.push(x);
  });
  refresh();setTimeout(relayout,180);
};
var NEXT=['>','»','›','→','next','next ›','next »','next page','próxima','proxima','próximo','proximo','seguinte'];
var PREV=['<','«','‹','←','prev','previous','‹ prev','« prev','previous page','anterior'];
function label(el){return ((el.value||el.textContent||'')+'').trim().toLowerCase();}
function hint(el){return ((el.getAttribute('name')||'')+' '+(el.getAttribute('aria-label')||'')+' '+(el.getAttribute('title')||'')+' '+(el.getAttribute('alt')||'')+' '+(el.className&&el.className.baseVal===undefined?el.className:'')).toLowerCase();}
function inPagination(el){
  var box=el.parentElement;
  for(var up=0;box&&up<4;up++,box=box.parentElement){
    var id=((box.id||'')+' '+(typeof box.className==='string'?box.className:'')).toLowerCase();
    if(id.indexOf('pag')>=0)return true;
    var numbers=0,links=box.querySelectorAll('a,button,input[type=submit]');
    for(var i=0;i<links.length&&i<60;i++){if(/^[0-9]{1,4}$/.test(label(links[i])))numbers++;}
    if(numbers>=2)return true;
  }
  return false;
}
function findPager(words,rel,keys){
  var r=document.querySelector('a[rel~="'+rel+'"][href]');if(r)return r;
  var l=document.querySelector('link[rel~="'+rel+'"][href]');if(l)return l;
  var all=document.querySelectorAll('a[href],button,input[type=submit],input[type=button]');
  for(var i=0;i<all.length;i++){
    var el=all[i],t=label(el);if(t.length>=20)continue;
    var hit=words.indexOf(t)>=0;
    if(!hit){var h=hint(el);for(var k=0;!hit&&k<keys.length;k++){if(h.indexOf(keys[k])>=0)hit=true;}}
    if(hit&&!el.closest('.nm-layer,.nm-pager')&&inPagination(el))return el;
  }
  return null;
}
var pager=document.createElement('div');pager.className='nm-pager';
var pst=document.createElement('style');
pst.textContent='.nm-pager button{position:fixed;top:50%;margin-top:-17px;z-index:'+Z+';display:none}'
+'.nm-hide{display:none!important}.nm-filter svg{width:20px;height:20px;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round;pointer-events:none;display:block;margin:auto}'
+'.nm-pager .nm-prev{left:6px}.nm-pager .nm-next{right:6px}.nm-pager .nm-back{top:10px;margin-top:0;left:6px;font-size:15px}'
+'.nm-pager button{width:34px;height:34px;border-radius:17px;border:1px solid rgba(255,255,255,.18);background:rgba(33,25,21,.62);color:#fff;font:700 17px/1 sans-serif;padding:0;box-shadow:0 2px 8px rgba(0,0,0,.35)}'
+'.nm-pager button:active{background:rgba(232,201,135,.9)}'
// Filter: a tab docked to the edge, in the app's theme (--nm-* come from Tab); lit in the accent color while it hides something.
+'.nm-pager .nm-filter,.nm-pager .nm-filter:active{right:0;margin-top:-66px;width:42px;height:44px;border-radius:22px 0 0 22px;border:1px solid rgba(var(--nm-fg,255,255,255),.16);border-right:0;background:rgba(var(--nm-bg,24,24,37),.9);color:rgb(var(--nm-ac,203,166,247));box-shadow:0 3px 14px rgba(0,0,0,.22);transition:background .18s,color .18s}'
// "only light": the forced dark mode must not repaint colors that already follow the theme.
+'.nm-pager .nm-filter,.nm-menu,.nm-tip{color-scheme:only light}'
+'.nm-pager .nm-filter.lit{background:rgb(var(--nm-ac,203,166,247));color:rgb(var(--nm-on,30,30,46))}'
+'.nm-pager .nm-reload{top:52px;left:6px;opacity:.32}';
root.appendChild(pst);
var prevBtn=document.createElement('button');prevBtn.textContent='‹';prevBtn.className='nm-prev';
var nextBtn=document.createElement('button');nextBtn.textContent='›';nextBtn.className='nm-next';
var backBtn=document.createElement('button');backBtn.textContent='↩';backBtn.className='nm-back';
backBtn.onclick=function(e){e.stopPropagation();history.back();};
var reloadBtn=document.createElement('button');reloadBtn.textContent='\u21bb';reloadBtn.className='nm-reload';reloadBtn.setAttribute('aria-label','reload page');
reloadBtn.onclick=function(e){e.stopPropagation();location.reload();};
reloadBtn.style.display='block';
pager.appendChild(prevBtn);pager.appendChild(nextBtn);pager.appendChild(backBtn);pager.appendChild(reloadBtn);root.appendChild(pager);
var pNext=null,pPrev=null;
function go(el){if(!el)return;var h=el.getAttribute('href')||'';if(el.tagName==='LINK'||(el.tagName==='A'&&h&&h.charAt(0)!=='#'&&h.indexOf('javascript:')!==0)){location.href=el.href;}else{el.click();}}
prevBtn.onclick=function(e){e.stopPropagation();go(pPrev);};
nextBtn.onclick=function(e){e.stopPropagation();go(pNext);};
function scanPager(){
  pNext=findPager(NEXT,'next',['next page','próxima','proxima','page_next','next-page','pagination-next']);
  pPrev=findPager(PREV,'prev',['previous page','anterior','page_prev','prev-page','pagination-previous']);
  if(!pPrev)pPrev=document.querySelector('a[rel~="previous"][href],link[rel~="previous"][href]');
  nextBtn.style.display=pNext?'block':'none';
  prevBtn.style.display=pPrev?'block':'none';
  backBtn.style.display=history.length>1?'block':'none';
}
// The download images sheet changes page through here: 1 has previous, 2 has next.
window.__neonPager=function(d){if(LITE)return 0;scanPager();var el=d>0?pNext:d<0?pPrev:null;if(el){window.__neonTurn=1;go(el);}return (pPrev?1:0)|(pNext?2:0);};
// Address of the next page, if it is a normal link of the same site: the download images sheet already fetches its thumbnails.
window.__neonNext=function(){var h=!LITE&&pNext&&pNext.getAttribute('href')||'';return h&&h.charAt(0)!=='#'&&pNext.href.indexOf(location.origin+'/')===0&&pNext.href!==location.href?pNext.href:'';};
var filterBtn=document.createElement('button');filterBtn.className='nm-filter';filterBtn.setAttribute('aria-label','filter media');pager.appendChild(filterBtn);
var FILTERS=[['a',''],['v','ig'],['i','vg'],['g','vi']];
var filterMode=0;
try{filterMode=parseInt(localStorage.getItem('nmFilter')||'0',10)||0;}catch(e){}
if(filterMode>=FILTERS.length)filterMode=0;
function holderOf(el){return el.closest('.postContainer,article,[data-testid="cellInnerDiv"],.thumb,.post-preview')||el.closest('a[href]')||el;}
function applyFilter(){
  var hidden=FILTERS[filterMode][1];
  document.querySelectorAll('.nm-hide').forEach(function(h){if(!hidden)h.classList.remove('nm-hide');});
  var media=document.querySelectorAll('img,video'),count=0,jobs=[];
  // Read everything first and only then write: mixing the two redoes the layout on every media item and lags.
  for(var i=0;i<media.length;i++){
    var el=media[i];if(el.closest('.nm-layer,.nm-pager'))continue;
    if(el.tagName==='IMG'){var w=el.offsetWidth,h=el.offsetHeight;if(w>0&&w<40&&h<40)continue;}
    count++;
    if(!hidden){if(count>=3)break;continue;}
    var cur=el._nk&&el._nkSrc===(el.currentSrc||el.src||'')?el._nk:(el._nk=kind(el),el._nkSrc=el.currentSrc||el.src||'',el._nk);
    jobs.push([holderOf(el),hidden.indexOf(cur[0])>=0]);
  }
  for(var j=0;j<jobs.length;j++)jobs[j][0].classList.toggle('nm-hide',jobs[j][1]);
  if(filterBtn._k!==FILTERS[filterMode][0]){filterBtn._k=FILTERS[filterMode][0];setKind(filterBtn,filterBtn._k);}
  filterBtn.classList.toggle('lit',filterMode>0);
  filterBtn.style.display=(count>=3||filterMode)?'block':'none';
}
function setMode(m){filterMode=m%FILTERS.length;try{localStorage.setItem('nmFilter',String(filterMode));}catch(x){}applyFilter();relayout();}
var LABELS=['All','Videos','Images','GIFs'];
var menu=document.createElement('div');menu.className='nm-menu';pager.appendChild(menu);
var mst=document.createElement('style');
// Holding the tab opens a capsule of four symbols beside it; a disc slides to the option under the finger and its name floats above.
mst.textContent='.nm-menu{position:fixed;right:50px;top:calc(50% - 70px);z-index:'+Z+';display:none;padding:3px;border-radius:26px;background:rgba(var(--nm-bg,24,24,37),.86);border:1px solid rgba(var(--nm-fg,255,255,255),.16);box-shadow:0 8px 28px rgba(0,0,0,.32);-webkit-backdrop-filter:blur(16px) saturate(1.4);backdrop-filter:blur(16px) saturate(1.4);transform-origin:100% 50%}'
+'.nm-menu.on{display:flex;animation:nmopen .2s cubic-bezier(.2,.9,.3,1.12)}@keyframes nmopen{from{opacity:0;transform:translateX(14px) scaleX(.45)}}'
+'.nm-menu .nm-opt{position:relative;display:flex;align-items:center;justify-content:center;width:48px;height:44px;color:rgba(var(--nm-fg,255,255,255),.72);transition:color .15s}'
+'.nm-menu .nm-opt.sel{color:rgb(var(--nm-on,30,30,46))}'
+'.nm-menu .nm-disc{position:absolute;left:5px;top:3px;width:44px;height:44px;border-radius:22px;background:rgb(var(--nm-ac,203,166,247));transition:transform .2s cubic-bezier(.2,.9,.3,1.15)}'
+'.nm-menu svg{width:21px;height:21px;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round;display:block;pointer-events:none}'
+'.nm-tip{position:fixed;z-index:'+Z+';padding:6px 11px;border-radius:13px;background:rgba(var(--nm-bg,24,24,37),.94);color:rgb(var(--nm-fg,255,255,255));font:600 12px/1.2 system-ui,sans-serif;white-space:nowrap;pointer-events:none;opacity:0;transition:opacity .15s}.nm-tip.on{opacity:1}';
pager.appendChild(mst);
var disc=document.createElement('div');disc.className='nm-disc';menu.appendChild(disc);
var tip=document.createElement('div');tip.className='nm-tip';pager.appendChild(tip);
var opts=[],tipT=0;
// With the capsule open the name sits above option i; closed, beside the tab, and leaves on its own.
function showTip(i,open){
  clearTimeout(tipT);tip.textContent=LABELS[i];
  tip.style.right=open?(78+(3-i)*48)+'px':'50px';
  tip.style.top=open?'calc(50% - 104px)':'calc(50% - 44px)';
  tip.style.transform=open?'translateX(50%)':'translateY(-50%)';
  tip.classList.add('on');
  if(!open)tipT=setTimeout(function(){tip.classList.remove('on');},1100);
}
function mark(i){
  for(var k=0;k<opts.length;k++)opts[k].classList.toggle('sel',k===i);
  disc.style.transform='translateX('+i*48+'px)';showTip(i,true);
}
function closeMenu(){menu.classList.remove('on');tip.classList.remove('on');}
FILTERS.forEach(function(F,i){
  var it=document.createElement('div');it.className='nm-opt';it.setAttribute('role','button');it.setAttribute('aria-label',LABELS[i]);it.appendChild(kindSvg(F[0]));opts.push(it);
  it.addEventListener('click',function(e){e.stopPropagation();e.preventDefault();closeMenu();setMode(i);},true);
  menu.appendChild(it);
});
function openMenu(){
  mark(filterMode);menu.classList.add('on');
}
document.addEventListener('touchstart',function(e){if(menu.classList.contains('on')&&!menu.contains(e.target))closeMenu();},true);
var lpTimer=0,lpDone=false;
filterBtn.addEventListener('touchstart',function(){lpDone=false;clearTimeout(lpTimer);lpTimer=setTimeout(function(){lpDone=true;openMenu();},450);},{passive:true});
// Holding opens the list; dragging the finger over it marks the option and releasing chooses.
var hov=-1;
function hoverAt(x,y){
  var el=document.elementFromPoint(x,y),n=-1;
  for(var i=0;i<opts.length;i++){if(el&&(el===opts[i]||opts[i].contains(el)))n=i;}
  if(n!==hov)mark(n<0?filterMode:n);
  hov=n;
}
filterBtn.addEventListener('touchmove',function(e){
  if(menu.classList.contains('on')){e.preventDefault();var t=e.touches[0];hoverAt(t.clientX,t.clientY);}
  else clearTimeout(lpTimer);
},{passive:false});
['touchend','touchcancel'].forEach(function(n){filterBtn.addEventListener(n,function(){
  clearTimeout(lpTimer);
  if(lpDone&&menu.classList.contains('on')){
    if(n==='touchend'&&hov>=0){closeMenu();setMode(hov);}
    else if(hov<0&&n==='touchend'){/* released outside: leaves the list open to tap */}
    hov=-1;
  }
},{passive:true});});
filterBtn.addEventListener('contextmenu',function(e){e.preventDefault();});
filterBtn.onclick=function(e){e.stopPropagation();if(lpDone){lpDone=false;return;}closeMenu();setMode(filterMode+1);showTip(filterMode,false);};
applyFilter();if(LITE)setTimeout(applyFilter,4000);
newMedia=newLinks=true;
function calm(f){if(window.requestIdleCallback)requestIdleCallback(function(){f();},{timeout:1000});else f();}
var mediaT=0,linksT=0;
// No fixed polling: only schedules when the page changes or becomes visible again.
function schedMedia(delay){
  if(mediaT)return;
  mediaT=setTimeout(function(){
    mediaT=0;
    if(document.hidden)return;
    if(!(filterMode||(newMedia&&!LITE)))return;
    newMedia=false;calm(applyFilter);
  },delay||900);
}
function schedLinks(delay){
  if(linksT)return;
  linksT=setTimeout(function(){
    linksT=0;
    if(document.hidden)return;
    if(newLinks&&!LITE){newLinks=false;calm(scanPager);}
    else backBtn.style.display=history.length>1?'block':'none';
  },delay||1200);
}
document.addEventListener('visibilitychange',function(){
  if(document.hidden)return;
  if(filterMode||newMedia)schedMedia(150);
  if(newLinks||!LITE)schedLinks(150);else backBtn.style.display=history.length>1?'block':'none';
});
addEventListener('popstate',function(){backBtn.style.display=history.length>1?'block':'none';if(!LITE)schedLinks(200);});

if(!LITE)scanPager();
schedMedia(900);schedLinks(900);
var sw=null;
function scrollsX(el){for(;el&&el!==document.body;el=el.parentElement){if(el.scrollWidth>el.clientWidth+4){var o=getComputedStyle(el).overflowX;if(o==='auto'||o==='scroll')return true;}}return false;}
document.addEventListener('touchstart',function(e){var t=e.target;sw=!root.classList.contains('nm-noswipe')&&e.touches.length===1&&!(visualViewport&&visualViewport.scale>1.05)&&!(t.closest&&t.closest('video,input,textarea,select,[contenteditable]'))?{el:t,x:e.touches[0].clientX,y:e.touches[0].clientY,t:Date.now()}:null;},{passive:true,capture:true});
document.addEventListener('touchend',function(e){if(!sw)return;var c=e.changedTouches[0],dx=c.clientX-sw.x,dy=c.clientY-sw.y,dt=Date.now()-sw.t,el=sw.el;sw=null;if(dt>700||Math.abs(dx)<110||Math.abs(dy)>Math.abs(dx)*0.4||scrollsX(el))return;scanPager();go(dx<0?pNext:pPrev);},{passive:true,capture:true});
// On X, holding the video plays it right there, without opening the viewer. Holding again (or another video) pauses it.
if(LITE){(function(){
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
})();}
if(!LITE)addEventListener('load',scanPager);
}
boot();
})();
"ok";
""";
}
