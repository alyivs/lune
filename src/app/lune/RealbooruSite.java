package app.lune;

import android.net.Uri;

/** Realbooru-only rules: addresses, bookmarking a post and the download button script. */
final class RealbooruSite {
    static final String DOMAIN = "realbooru.com";

    private RealbooruSite() {
    }

    static boolean matches(String host) {
        return SiteButtons.within(host, DOMAIN);
    }

    /** Post number of this address, or null if it isn't a post page. */
    static String postId(String url) {
        if (url == null) {
            return null;
        }
        Uri uri = Uri.parse(url);
        String host = uri.getHost();
        if (!matches(host) || !"post".equals(uri.getQueryParameter("page"))) {
            return null;
        }
        String id = uri.getQueryParameter("id");
        return id != null && digits(id) ? id : null;
    }

    private static boolean digits(String s) {
        if (s.isEmpty()) {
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

    /** Runs inside SiteButtons' common script. */
    static final String JS = """
css='.neon-dl-box{position:relative!important;display:inline-block}.imageContainer{position:relative}';
function postId(href){try{var u=new URL(href,location.href),q=u.searchParams,id=q.get('id');
return q.get('page')==='post'&&q.get('s')==='view'&&/^\\d+$/.test(id||'')?id:null;}catch(e){return null;}}
function pick(doc,id){
var list=[];
doc.querySelectorAll('a[href]').forEach(function(a){if(/^(original|original image|original file|download original)$/i.test(a.textContent.trim()))list.push(a.getAttribute('href'));});
doc.querySelectorAll('#gelcomVideoPlayer source,video source').forEach(function(s){list.push(s.getAttribute('src'));});
var image=doc.querySelector('#image');if(image)list.push(image.getAttribute('src'));
for(var i=0;i<list.length;i++){
if(!list[i])continue;
var u=new URL(list[i],location.href);
if(/\\.(mp4|webm|gif|jpe?g|png|webp|avif)$/i.test(u.pathname)&&!/\\/(thumbnails?|samples?)\\//i.test(u.pathname)){
u.protocol='https:';save(u.href,id+'.'+ext(u.pathname));return;}
}
throw 0;}
scan=function(){
document.querySelectorAll('a[href*="s=view"] img').forEach(function(img){
var a=img.closest('a'),id=postId(a.href);
if(!id||!fresh(a))return;
a.classList.add('neon-dl-box');
a.append(make('neon-dl','Download original',function(){
return getDoc('/index.php?page=post&s=view&id='+id).then(function(d){pick(d,id);});}));});
var id=postId(location.href),box=id&&document.querySelector('.imageContainer');
if(box&&box.querySelector('#image,video')&&fresh(box))
box.append(make('neon-dl neon-dl-top neon-dl-post','Download original',function(){pick(document,id);}));
};
""";
}
