package app.lune;

/** Scripts the "Download images" sheet runs on the page: find the images, the other pages of the list and the original files. */
final class ImagePickerScripts {
    private ImagePickerScripts() {
    }

    /**
     * k/id: thumbnail of a post, whose original is only discovered by asking the site ("d" Danbooru, "b" Gelbooru and relatives).
     * Icons, logos and other site pieces are left out.
     */
    static final String SCAN_DOC = """
(function(document){
var out=[],IMG=/\\.(jpe?g|png|gif|webp|avif|bmp)(\\?|#|$)/i,dan=/(^|\\.)donmai\\.us$/.test(location.hostname),
RT='gsqe'/*RT*/,
JUNK=/(^|[\\/_.-])(logo|icon|favicon|sprite|avatar|badge|emoji|button|banner-ad|placeholder)s?([\\/_.-]|\\d|$)/i;
// The sheet follows the page's rating filter: what the site hides does not enter the list.
function rated(el){
  if(!dan||RT==='gsqe')return true;
  var c=el&&el.closest?el.closest('article.post-preview[data-rating]'):null;
  var r=c?c.getAttribute('data-rating'):'';
  return !r||RT.indexOf(r)>=0;
}
function junk(u){try{var x=new URL(u,location.href);return /\\.(svg|ico)$/i.test(x.pathname)||JUNK.test(x.pathname);}catch(e){return true;}}
var absCache=Object.create(null);function abs(u){var r=absCache[u];if(r!==undefined)return r;try{r=new URL(u,location.href).href;}catch(e){r='';}absCache[u]=r;return r;}
function big(u){
  try{var x=new URL(u,location.href),m;
    if(x.hostname==='pbs.twimg.com'&&x.searchParams.has('name'))x.searchParams.set('name','orig');
    if(x.hostname==='preview.redd.it'&&(m=/([a-z0-9]+\\.(jpe?g|png|gif))$/i.exec(x.pathname)))return 'https://i.redd.it/'+m[1];
    if(x.hostname==='upload.wikimedia.org'&&(m=/^(.*)\\/thumb\\/(.+)\\/[^\\/]+$/.exec(x.pathname)))return x.origin+m[1]+'/'+m[2];
    return x.href;}catch(e){return u;}
}
function best(i){
  var u=i.currentSrc||i.src,w=0,sets=[i.srcset||''],pic=i.closest('picture');
  if(pic)pic.querySelectorAll('source').forEach(function(s){sets.push(s.srcset||'');});
  sets.forEach(function(set){set.split(/,\\s+/).forEach(function(p){var m=p.trim().split(/\\s+/),n=parseFloat(m[1]||'0');if(m[0]&&n>w&&abs(m[0])){w=n;u=abs(m[0]);}});});
  var lazy=i.dataset.original||i.dataset.full||i.dataset.src||i.dataset.lazySrc;
  return !w&&lazy&&IMG.test(lazy)?abs(lazy):u;
}
function booru(href){
  try{var x=new URL(href,location.href),q=x.searchParams,id=q.get('id');
    return x.origin===location.origin&&q.get('page')==='post'&&q.get('s')==='view'&&/^\\d+$/.test(id||'')?id:null;}catch(e){return null;}
}
function post(i,a){
  if(dan){
    var c=i.closest('article[data-id],.image-container[data-id]'),m=a&&a.origin===location.origin&&/^\\/posts\\/(\\d+)/.exec(a.pathname);
    if(m)return ['d',m[1]];
    return c&&(i.id==='image'||i.closest('.post-preview-link'))&&/^\\d+$/.test(c.dataset.id)?['d',c.dataset.id]:null;
  }
  var id=a?booru(a.href):i.id==='image'?booru(location.href):null;
  return id?['b',id]:null;
}
// The same names as gallery-dl: the post number, or author and number on X and Reddit.
function stem(i,a,u,ref){
  if(ref)return ref[1];
  var h=location.hostname,m,p;
  if(/(^|\\.)(x|twitter)\\.com$/.test(h)&&a&&(m=/^\\/([^\\/]+)\\/status\\/(\\d+)\\/photo\\/(\\d+)/.exec(a.pathname)))return m[1]+'_status_'+m[2]+'_'+m[3].padStart(2,'0');
  if(/(^|\\.)reddit\\.com$/.test(h)&&(p=i.closest('shreddit-post'))&&/^t3_/.test(p.id))return (p.getAttribute('post-title')||'').trim().slice(0,120)+'_'+p.id.slice(3);
  if(/(^|\\.)pinterest\\./.test(h)&&(m=/^\\/pin\\/(\\d+)/.exec(a?a.pathname:location.pathname)))return m[1];
  return (m=/wallhaven-([a-z0-9]{6})\\./.exec(u))?m[1]:'';
}
// Video or GIF, with the duration when the site shows it.
function kind(i,a){
  var c=i.closest('[data-tags]'),t=((c&&c.dataset.tags)||'')+' '+(i.title||'')+' '+(i.alt||'')+' '+i.className,box=i.closest('article')||a;
  var d=box&&box.querySelector('.post-duration,.post-animation-icon'),time=d&&/\\d+:\\d\\d/.exec(d.textContent);
  if(/(^|[\\s,])animated_gif($|[\\s,])/.test(t))return 'GIF';
  if(d||/(^|[\\s,])(video|ugoira|webm|mp4)($|[\\s,])/i.test(t)||/webm-thumb/.test(i.className))return 'v'+(time?time[0]:'');
  return '';
}
function add(full,thumb,w,h,ref,linked,name,ratio,media){
  if(/^https?:/.test(full)&&out.length<600)out.push({u:big(full),t:/^https?:/.test(thumb)?thumb:full,w:w,h:h,l:!!linked,k:ref?ref[0]:'',id:ref?ref[1]:'',n:name||'',r:ratio||0,m:media||''});
}
document.querySelectorAll('img').forEach(function(i){
  // On Wallhaven the list only has thumbnails; the original's address comes from the wallpaper code.
  var f=/(^|\\.)wallhaven\\.cc$/.test(location.hostname)&&i.closest('figure[data-wallpaper-id]'),wid=f?f.dataset.wallpaperId:'';
  if(/^[a-z0-9]{6}$/.test(wid)){
    var dir=wid.slice(0,2)+'/',res=f.querySelector('.wall-res'),r=/(\\d+)\\s*x\\s*(\\d+)/.exec(res?res.textContent:'')||[0,1920,1080];
    add('https://w.wallhaven.cc/full/'+dir+'wallhaven-'+wid+(f.querySelector('.thumb-info .png')?'.png':'.jpg'),
      'https://th.wallhaven.cc/lg/'+dir+wid+'.jpg',+r[1],+r[2],null,true,wid,16/9);
    return;
  }
  var s=i.currentSrc||i.src;if(!s)return;
  if(!rated(i))return;
  // The tag wiki examples come before the posts and are the same on every page.
  if(dan&&document.querySelector('#posts')&&(!i.closest('#posts')||i.closest('#excerpt,.dtext,.dtext-container,.prose,media-gallery,media-embed')))return;
  var a=i.closest('a[href]'),linked=!!a&&IMG.test(a.pathname),ref=post(i,a),b=best(i);
  if(!ref){
    // On Danbooru only posts matter; on the others, whatever belongs to the site itself is dropped.
    if(dan||junk(s)||i.closest('header,nav,footer,[role=navigation],[role=banner],[role=contentinfo]'))return;
    if(!linked&&i.width>0&&Math.max(i.width,i.height)<=72)return;
  }
  add(linked&&!ref?a.href:b,ref?b:s,Math.max(i.naturalWidth,i.width),Math.max(i.naturalHeight,i.height),ref,linked,stem(i,a,linked&&!ref?a.href:b,ref),
    i.naturalHeight?i.naturalWidth/i.naturalHeight:i.height?i.width/i.height:0,ref?kind(i,a):'');
});
// Danbooru video page: there's no <img>, only the player.
if(dan)document.querySelectorAll('.image-container[data-id]').forEach(function(c){
  var v=c.querySelector('video,canvas'),o=document.querySelector('meta[property="og:image"]');
  if(v&&/^\\d+$/.test(c.dataset.id))add(location.href,v.poster||(o?o.content:''),999,999,['d',c.dataset.id],false,c.dataset.id,v.clientHeight?v.clientWidth/v.clientHeight:0,'v');
});
if(!dan)document.querySelectorAll('[style*="background"]').forEach(function(e){
  var m=/url\\(["']?(.*?)["']?\\)/.exec(e.style.backgroundImage||''),u=m&&abs(m[1]);
  if(u&&!junk(u)&&Math.max(e.offsetWidth,e.offsetHeight)>72&&!e.closest('header,nav,footer'))add(u,u,e.offsetWidth,e.offsetHeight,null,false,'',e.offsetWidth/e.offsetHeight);
});
return out;
})""";

    static final String SCAN = SCAN_DOC + "(document)";

    /** Puts the ratings Danbooru is showing into the script, so the sheet does not offer what the screen hides. */
    private static final java.util.WeakHashMap<String, String[]> RATED_CACHE = new java.util.WeakHashMap<>();

    static synchronized String rated(String script, android.content.Context context) {
        String rt = org.json.JSONObject.quote(DanbooruSite.shownRatings(context));
        String[] hit = RATED_CACHE.get(script);
        if (hit != null && hit[0].equals(rt)) {
            return hit[1];
        }
        String out = script.replace("'gsqe'/*RT*/", rt);
        RATED_CACHE.put(script, new String[]{rt, out});
        return out;
    }

    /**
     * How to reach the other pages of this list, or null if there are none. k: the parameter that changes ("/" in the path, "dan" Danbooru);
     * s: how much pid steps by; last: the highest page in sight, which can grow as the others are read;
     * now: the open page; per: posts per page, on Danbooru.
     */
    static final String RULE = """
(function(document,U,R){try{
var u=new URL(U),seen={},box='[class*="paginat" i],[id*="paginat" i],[class*="pager" i],[id*="pager" i],[class*="page-num" i],.pages';
if(/(^|\\.)donmai\\.us$/.test(u.hostname)){
  var t=/^\\/(posts\\/?)?$/.test(u.pathname)?u.searchParams.get('tags')||'':null,g=/^\\/(pools|favorite_groups)\\/(\\d+)/.exec(u.pathname);
  if(g)t=(g[1]==='pools'?'ordpool:':'ordfavgroup:')+g[2];
  if(t===null||!document.querySelector('.paginator a[href]'))return null;
  var at=+(u.searchParams.get('page')||1)||1,per=+(u.searchParams.get('limit')||0)||+((/(?:^|\\s)limit:(\\d+)/.exec(t)||[])[1]||0),end=at;
  // Without a limit in the address, counts the visible posts; only the ones the site hides are missing, so it rounds.
  if(!per)per=document.querySelector('.paginator a[rel~="next"]')?Math.ceil(document.querySelectorAll('#posts article[data-id]').length/10)*10:0;
  document.querySelectorAll('.paginator a[href]').forEach(function(a){var n=/[?&]page=(\\d+)/.exec(a.getAttribute('href'));if(n)end=Math.max(end,+n[1]);});
  return {k:'dan',t:t.replace(/(^|\\s)limit:\\d+/g,' ').trim(),u:U,last:end,now:at,per:Math.min(200,per||20)};
}
function path(p){var m=/^(.*?)(\\/page[\\/-]?)(\\d{1,6})\\/?$/.exec(p);return m?[m[1],+m[3],m[2]]:[p.replace(/\\/$/,''),0,''];}
function fits(x,k){
  if(x.origin!==u.origin||(k==='/'?path(x.pathname)[0]!==path(u.pathname)[0]:x.pathname!==u.pathname))return false;
  var ok=true;u.searchParams.forEach(function(v,q){if(v&&q!==k&&x.searchParams.get(q)!==v)ok=false;});return ok;
}
var join=path(u.pathname)[2];
document.querySelectorAll('a[href],a[onclick],link[rel~="next"][href]').forEach(function(a){
  var h=a.getAttribute('href')||'',o=/['"]([^'"]*[?&](?:amp;)?pid=\\d+[^'"]*)['"]/.exec(a.getAttribute('onclick')||''),x;
  if(o)h=o[1].replace(/&amp;/g,'&');
  try{x=new URL(h,U);}catch(e){return;}
  var sure=a.matches('[rel~="next"]')||!!a.closest(box);
  ['pid','page','paged','p','pg'].forEach(function(k){
    var v=x.searchParams.get(k)||'';
    if(/^\\d{1,7}$/.test(v)&&(k==='page'||sure)&&fits(x,k))(seen[k]=seen[k]||[]).push(+v);
  });
  var m=path(x.pathname);
  if(m[1]&&fits(x,'/')){(seen['/']=seen['/']||[]).push(m[1]);join=join||m[2];}
});
var k=R?R.k:['pid','page','/','paged','p','pg'].find(function(k){return seen[k]&&Math.max.apply(0,seen[k])>0;});
if(!k)return null;
var all=(seen[k]||[]).concat(k==='/'?path(u.pathname)[1]:+(u.searchParams.get(k)||0)||0),s=R?R.s:0,max=Math.max.apply(0,all);
if(k==='pid'&&!s)all.forEach(function(v){while(v){var rest=s%v;s=v;v=rest;}});
if(k==='pid'&&!s)return null;
var last=k==='pid'?Math.floor(max/s)+1:max,info=document.querySelector('[data-pagination]');
if(info)try{last=Math.max(last,JSON.parse(info.dataset.pagination).total||0);}catch(e){}
var at=k==='/'?path(u.pathname)[1]:+(u.searchParams.get(k)||0);
return last>1||R?{k:k,s:s,j:join,u:U,last:last,now:k==='pid'?Math.floor(at/s)+1:at||1}:null;
}catch(e){return null;}})""";

    static final String OPENED = "({l:" + SCAN + ",p:" + RULE + "(document,location.href,null)})";

    /** How many posts the Danbooru search has. */
    static final String COUNT = """
(function(T,q){
fetch('/counts/posts.json?tags='+encodeURIComponent(q),{credentials:'same-origin'}).then(function(r){return r.json();}).then(function(a){return (a.counts&&a.counts.posts)||0;})
.catch(function(){return 0;}).then(function(n){NeonBridge.imagesReady(T,JSON.stringify({n:n}));});
})""";

    /** Reads a page of the list without leaving the one that's open. On Danbooru they're batches of 200, and only posts from A to B count (0: no end). */
    static final String FETCH = """
(function(T,R,N,A,B){
var rule=""" + RULE + """
,scan=""" + SCAN_DOC + """
;
var RT='gsqe'/*RT*/;
function end(o){NeonBridge.imagesReady(T,JSON.stringify(o));}
function get(p){return fetch(p,{credentials:'same-origin'}).then(function(r){if(!r.ok)throw 0;return r;});}
function time(d){d=Math.round(d||0);return d?Math.floor(d/60)+':'+String(d%60).padStart(2,'0'):'';}
var ONLY='only=id,rating,file_ext,file_url,large_file_url,preview_file_url,file_size,image_width,image_height,media_asset';
function post(p,l){
      var zip=p.file_ext==='zip',o=zip?p.large_file_url:p.file_url,m=p.media_asset||{},t=p.preview_file_url;
      if(!o)return;
      (m.variants||[]).forEach(function(v){if(v.type==='360x360')t=v.url;});
      o=new URL(o,location.href).href;
      l.push({u:o,o:o,t:t?new URL(t,location.href).href:o,w:p.image_width,h:p.image_height,k:'d',id:''+p.id,n:''+p.id,s:zip?0:p.file_size,
        r:p.image_height?p.image_width/p.image_height:0,m:zip||/^(mp4|webm)$/.test(p.file_ext)?'v'+time(m.duration):p.file_ext==='gif'?'GIF':''});
}
function danbooru(){
  var q='tags='+encodeURIComponent(R.t);
  return get('/posts.json?limit=200&page='+N+'&'+ONLY+'&'+q).then(function(r){return r.json();}).then(function(a){
    var l=[],got=a.length;
    a.forEach(function(p,i){
      var at=(N-1)*200+i;
      if(at<A||(B&&at>=B))return;
      // Same filter as the screen: hidden ratings do not go to the list.
      if(RT!=='gsqe'&&p.rating&&RT.indexOf(p.rating)<0)return;
      post(p,l);
    });
    // The site doesn't go past page 1000.
    end({ok:1,l:l,last:Math.min(1000,got===200?N+1:got?N:0)});
  });
}
// Danbooru popular: N is the period, counted back from the chosen date. Reads the popular page of that date itself, as the sheet does with the open page.
function popular(){
  var d=new Date((R.ds?R.ds[N-1]:R.d)+'T00:00:00Z'),k=R.ds?0:N-1;
  if(R.s==='month'){d.setUTCDate(1);d.setUTCMonth(d.getUTCMonth()-k);}else d.setUTCDate(d.getUTCDate()-k*(R.s==='week'?7:1));
  var x=new URL('/explore/posts/popular',location.href);
  x.searchParams.set('date',d.toISOString().slice(0,10));
  x.searchParams.set('scale',R.s);
  x.searchParams.set('limit',R.n);
  return get(x.href).then(function(r){return r.text();}).then(function(t){
    var l=scan(page(t));
    l.forEach(function(p){if(!p.w||!p.h)p.w=p.h=100;});
    end({ok:1,l:l,last:R.last});
  });
}
function page(t){
  var doc=new DOMParser().parseFromString(t,'text/html');
  doc.querySelectorAll('img').forEach(function(i){
    var d=i.dataset,z=d.src||d.lazySrc||d.original;
    if(z&&!/^(https?:)?\\/\\//.test(i.getAttribute('src')||''))i.setAttribute('src',z);
  });
  return doc;
}
function html(){
  var x=new URL(R.u);
  if(R.k==='/'){x.pathname=(x.pathname.replace(/\\/page[\\/-]?\\d{1,6}\\/?$/,'').replace(/\\/$/,'')+(N>1?R.j+N:''))||'/';}
  else if(N>1)x.searchParams.set(R.k,R.k==='pid'?(N-1)*R.s:N);
  else x.searchParams.delete(R.k);
  return get(x.href).then(function(r){return r.text();}).then(function(t){
    var doc=page(t),l=scan(doc),next=rule(doc,x.href,R);
    // Off screen the images have no size.
    l.forEach(function(p){if(!p.w||!p.h)p.w=p.h=100;});
    end({ok:1,l:l,last:next?next.last:0});
  });
}
(R.k==='dan'?danbooru():R.k==='pop'?popular():html()).catch(function(){end({});});
})""";

    /** Asks the site itself, with the page's session, for the original address of each post. */
    static final String RESOLVE = """
(function(T,D,B,quick){
var out={};
function get(p){return fetch(p,{credentials:'same-origin'}).then(function(r){if(!r.ok)throw 0;return r;});}
function keep(p){
  // Ugoira animation: the original is a zip of frames, so the video goes instead.
  var u=p&&(p.file_ext==='zip'?p.large_file_url:p.file_url);
  if(!u)return;
  out['d'+p.id]=new URL(u,location.href).href;
  out['#d'+p.id]=[p.file_ext==='zip'?0:p.file_size,p.image_width,p.image_height];
}
function page(id){
  return get('/index.php?page=post&s=view&id='+id).then(function(r){return r.text();}).then(function(t){
    var doc=new DOMParser().parseFromString(t,'text/html'),list=[];
    doc.querySelectorAll('a[href]').forEach(function(a){if(/^(original|original image|original file|download original)$/i.test(a.textContent.trim()))list.push(a.getAttribute('href'));});
    doc.querySelectorAll('video source').forEach(function(s){list.push(s.getAttribute('src'));});
    var i=doc.querySelector('#image');if(i)list.push(i.getAttribute('src'));
    for(var k=0;k<list.length;k++){
      if(!list[k])continue;
      var u=new URL(list[k],location.href);
      if(/\\.(mp4|webm|gif|jpe?g|png|webp|avif)$/i.test(u.pathname)&&!/\\/(thumbnails?|samples?)\\//i.test(u.pathname)){u.protocol=location.protocol;out['b'+id]=u.href;return;}
    }
  });
}
function all(ids,run){
  var at=0;
  function next(){if(at>=ids.length)return Promise.resolve();return run(ids[at++]).catch(function(){}).then(next);}
  return Promise.all([next(),next(),next(),next()]);
}
var lots=[];
for(var i=0;i<D.length;i+=100)lots.push(D.slice(i,i+100));
all(lots,function(ids){
  return get('/posts.json?limit=100&only=id,file_ext,file_url,large_file_url,file_size,image_width,image_height&tags='+encodeURIComponent('id:'+ids.join(','))).then(function(r){return r.json();}).then(function(l){l.forEach(keep);});
}).then(function(){
  return quick?0:all(D.filter(function(id){return !out['d'+id];}),function(id){return get('/posts/'+id+'.json').then(function(r){return r.json();}).then(keep);});
}).then(function(){return all(B,page);}).then(function(){NeonBridge.imagesReady(T,JSON.stringify(out));});
})""";

    /** Null while the next page isn't ready; f: it's another document, not the same one with the list swapped. */
    static final String ARRIVED = """
(function(look){
var f=!window.__neonTurn,r=document.readyState;
if(location.protocol==='about:')return null;
if(f){
  if(r==='loading')return null;
  // Danbooru thumbnails already carry the aspect ratio; on other sites it's better to wait for the images.
  if(r!=='complete'&&!/(^|\\.)donmai\\.us$/.test(location.hostname)&&(window.__neonWait=(window.__neonWait||0)+1)<14)return null;
}else if(!look)return null;
return {f:f,l:""" + SCAN + """
,p:""" + RULE + """
(document,location.href,null)};})""";
}
