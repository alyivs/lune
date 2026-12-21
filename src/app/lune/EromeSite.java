package app.lune;

/** Erome-only rules: addresses, each album's folder and the download button script. */
final class EromeSite {
    static final String DOMAIN = "erome.com";

    private EromeSite() {
    }

    static boolean matches(String host) {
        return SiteButtons.within(host, DOMAIN);
    }

    /** Each album goes into its own folder, with its title and code. */
    static String albumFolder(String name, String id, String pageUrl) {
        String title = name == null ? "" : name.replaceAll("[/\\\\]", " ").replaceAll("\\s+", " ").trim();
        title = title.substring(0, Math.min(60, title.length())).trim();
        return MainActivity.safeDownloadName(title.isEmpty() ? id : title + " " + id, pageUrl) + "/";
    }

    /** Runs inside SiteButtons' common script. */
    static final String JS = """
css='.album-thumbnail-container,.media-group{position:relative}'
+'.neon-dl-all{display:inline-flex!important;align-items:center;gap:6px;vertical-align:middle}.neon-dl-all b{font-variant-numeric:tabular-nums}'
+'.neon-dl-filter{display:flex;align-items:center;gap:8px;width:max-content;min-height:36px;margin:10px auto;padding:0 16px;border:0;border-radius:18px;background:rgba(127,127,140,.2);color:inherit;font:600 13px/1 sans-serif;cursor:pointer}'
+'.neon-dl-filter svg{width:13px;height:13px;fill:currentColor}.neon-dl-filter[aria-pressed=true]{background:#eb6395;color:#fff}'
+'.neon-dl-videos .album:not(:has(.album-videos)){display:none!important}';
function fileOf(group){
var best=null,top=-1;
group.querySelectorAll('video source,source').forEach(function(s){
var src=s.getAttribute('src'),res=parseInt(s.getAttribute('res')||'0',10)||0;
if(src&&/\\.mp4/i.test(src)&&res>top){best=src;top=res;}});
if(!best){var v=group.querySelector('video[src]');best=v&&/\\.mp4/i.test(v.getAttribute('src'))?v.getAttribute('src'):null;}
if(!best&&!group.querySelector('.video')){var i=group.querySelector('img.img-front');best=i&&(i.getAttribute('data-src')||i.getAttribute('src'));}
return best?new URL(best,location.href).href:null;}
function filesOf(doc){var out=[];doc.querySelectorAll('.media-group').forEach(function(g){var f=fileOf(g);if(f&&out.indexOf(f)<0)out.push(f);});return out;}
function albumId(href){var m=/\\/a\\/([A-Za-z0-9]+)/.exec(href||'');return m?m[1]:null;}
function saveAll(doc,id){
var files=filesOf(doc),h=doc.querySelector('.album-title-page');
if(!files.length)throw 0;
NeonBridge.siteDownloadAll(JSON.stringify(files),h?h.textContent.trim():'',id);}
function filter(list){
var on=false;try{on=localStorage.getItem('neonVideos')==='1';}catch(e){}
var b=document.createElement('button');b.type='button';b.className='neon-dl-filter';
b.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 4.5v15l12-7.5z"/></svg>Video only';
function show(){b.setAttribute('aria-pressed',on);document.documentElement.classList.toggle('neon-dl-videos',on);}
b.addEventListener('click',function(){on=!on;try{localStorage.setItem('neonVideos',on?'1':'0');}catch(e){}show();});
show();list.before(b);}
var here=albumId(location.pathname),filtered=false;
scan=function(){
document.querySelectorAll('.album').forEach(function(c){
var box=c.querySelector('.album-thumbnail-container'),a=c.querySelector('a.album-link'),id=a&&albumId(a.href);
if(!box||!id||!fresh(c))return;
box.append(make('neon-dl neon-dl-top','Download whole album',function(){return getDoc('/a/'+id).then(function(d){saveAll(d,id);});}));
if(!here&&!filtered){filtered=true;filter(c.parentElement);}});
if(!here)return;
document.querySelectorAll('.media-group').forEach(function(g){
var f=fileOf(g);if(!f||!fresh(g))return;
g.append(make('neon-dl neon-dl-top neon-dl-post',/\\.mp4/i.test(f)?'Download video':'Download photo',function(){
save(f,'erome_'+here+'_'+new URL(f).pathname.split('/').pop());}));});
var h=document.querySelector('.album-title-page');
if(h&&document.readyState!=='loading'&&fresh(h)){
var all=make('btn btn-grey neon-dl-all','Download whole album',function(){saveAll(document,here);}),n=document.createElement('b');
n.textContent=filesOf(document).length;all.append(n);
var share=document.querySelector('.user-info .album-share');
if(share)share.before(all,' ');else h.after(all);}
};
""";
}
