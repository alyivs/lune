package app.lune;

import android.webkit.JavascriptInterface;

/** Translation of the open page in place: the script swaps the texts and the bridge asks Google Translate. */
final class Translate {
    private Translate() {
    }

    static final String JS = """
            (function(){
            var body=document.body||document.documentElement;
            var t=window.__neonTr;
            if(t){
              if(t.on){t.on=false;t.obs.disconnect();t.orig.forEach(function(v,n){if(n.isConnected)n.nodeValue=v;});t.orig=new Map();t.seen=new WeakSet();t.pending={};return 'off';}
              t.on=true;t.scan(body);t.obs.observe(body,{childList:true,subtree:true});return 'on';
            }
            var skip={SCRIPT:1,STYLE:1,NOSCRIPT:1,CODE:1,PRE:1,TEXTAREA:1,INPUT:1,SVG:1};
            t=window.__neonTr={on:true,next:1,pending:{},orig:new Map(),seen:new WeakSet(),queue:[],timer:0};
            t.send=function(batch){var id=t.next++;t.pending[id]=batch;LuneTr.translate(id,JSON.stringify(batch.map(function(n){return n.nodeValue.trim();})));};
            t.scan=function(root){
              if(!root)return;
              var w=document.createTreeWalker(root,NodeFilter.SHOW_TEXT,function(n){
                var p=n.parentNode;
                while(p&&p!==body&&p!==document.documentElement){
                  if(p.nodeType===1){
                    var tag=p.nodeName.toUpperCase();
                    if(skip[tag]||p.isContentEditable)return 2;
                    if(p.classList&&(p.classList.contains('notranslate')||p.classList.contains('nm-layer')||p.classList.contains('nm-fab')))return 2;
                    if(p.getAttribute&&p.getAttribute('translate')==='no')return 2;
                  }
                  p=p.parentNode;
                }
                if(t.seen.has(n))return 2;
                var v=n.nodeValue.trim();
                return v.length>0&&/\\p{L}/u.test(v)?1:2;
              });
              var list=[],n;
              while((n=w.nextNode())){t.seen.add(n);list.push(n);}
              if(!list.length)return;
              // What is on screen goes first, in a small batch: the visible text swaps right away; the rest comes in big batches.
              var vh=innerHeight,keyed=list.map(function(x,i){var e=x.parentElement,top=e?e.getBoundingClientRect().top:1e9;return {n:x,i:i,k:(top>-80&&top<vh+250)?0:1,top:top};});
              keyed.sort(function(a,b){return a.k-b.k||(a.k?a.i-b.i:a.top-b.top);});
              var batch=[],size=0,first=true;
              for(var j=0;j<keyed.length;j++){
                var node=keyed[j],len=node.n.nodeValue.length,maxN=first?5:36,maxS=first?320:2200;
                if(batch.length&&(batch.length>=maxN||size+len>maxS)){t.send(batch);batch=[];size=0;}
                if(node.k)first=false;
                batch.push(node.n);size+=len;
              }
              if(batch.length)t.send(batch);
            };
            t.apply=function(id,arr){
              var batch=t.pending[id];delete t.pending[id];
              if(!batch||!t.on)return;
              for(var i=0;i<batch.length&&i<arr.length;i++){
                var n=batch[i];if(!n.isConnected||!arr[i])continue;
                var v=n.nodeValue,lead=v.match(/^\\s*/)[0],trail=v.match(/\\s*$/)[0],next=lead+t.decode(arr[i])+trail;
                if(next===v)continue;
                if(!t.orig.has(n))t.orig.set(n,v);
                n.nodeValue=next;
              }
            };
            t.decode=function(x){
              if(x.indexOf('&')<0)return x;
              return x.replace(/&#x([0-9a-f]+);/gi,function(m,h){return String.fromCodePoint(parseInt(h,16));})
                .replace(/&#(\\d+);/g,function(m,d){return String.fromCodePoint(+d);})
                .replace(/&quot;/g,'"').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&nbsp;/g,'\u00a0').replace(/&amp;/g,'&');
            };
            t.fail=function(id){
              var batch=t.pending[id];delete t.pending[id];
              if(!batch)return;
              for(var i=0;i<batch.length;i++)t.seen.delete(batch[i]);
            };
            t.obs=new MutationObserver(function(muts){
              for(var i=0;i<muts.length;i++){
                var ns=muts[i].addedNodes;
                for(var j=0;j<ns.length;j++){var a=ns[j];if(a.nodeType===1||a.nodeType===3)t.queue.push(a);}
              }
              if(!t.queue.length)return;
              clearTimeout(t.timer);
              t.timer=setTimeout(function(){var q=t.queue;t.queue=[];for(var i=0;i<q.length;i++){var a=q[i];if(a.isConnected)t.scan(a.nodeType===3?a.parentNode:a);}},280);
            });
            t.scan(body);
            t.obs.observe(body,{childList:true,subtree:true});
            return 'on';
            })();
            """;

    static final class Bridge {
        private final Tab tab;

        Bridge(Tab tab) {
            this.tab = tab;
        }

        @JavascriptInterface
        public void translate(int id, String textsJson) {
            PageTranslator.IO.execute(() -> {
                String result;
                try {
                    result = PageTranslator.translate(textsJson);
                } catch (Throwable e) {
                    result = null;
                }
                String done = result;
                tab.act.runOnUiThread(() -> {
                    if (tab.web == null) {
                        return;
                    }
                    if (done == null) {
                        tab.web.evaluateJavascript("window.__neonTr&&__neonTr.fail(" + id + ")", null);
                        tab.act.toast("Couldn't translate that text");
                    } else {
                        String safe = done.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
                        tab.web.evaluateJavascript("window.__neonTr&&__neonTr.apply(" + id + "," + safe + ")", null);
                    }
                });
            });
        }
    }
}
