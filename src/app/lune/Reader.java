package app.lune;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Reader mode: the neonbrowse floating panel (tap the title to switch the theme, pinch to change the font size). */
final class Reader {
    private Reader() {
    }

    private static final String JS = """
                (function(){
                var JUNK=/^(share|compartilhar|image source|image caption|media caption|fonte da imagem|legenda da|assista|toque duplo|adicione o|siga o|siga a|siga no|veja mais|veja também|veja tamb|leia também|leia mais|leia tamb|publicidade|anúncio|continua após|compartilhe|ouça|clique aqui|inscreva|receba|baixe o app|saiba mais|mais lidas|recomendado|relacionad)/i;
                var BAD=/(^|[-_ ])(video|player|share|social|related|relacionad|newsletter|promo|recommend|advert|ads?|banner|gallery|galeria|carousel|carrossel|comment|tags|breadcrumb|whatsapp|subscribe|popup|modal|cookie|toolbar|sidebar|footer|header|menu|nav|widget|sponsor|outbrain|taboola)([-_ ]|$)/i;
                function text(n){return (n.textContent||'').replace(/\\s+/g,' ').trim();}
                function hidden(n){if(n.offsetParent===null&&n.tagName!=='BODY'){var cs=getComputedStyle(n);if(cs.position!=='fixed')return true;}return false;}
                function linkRatio(n){var t=text(n).length||1,l=0;n.querySelectorAll('a').forEach(function(a){l+=text(a).length;});return l/t;}
                function bad(n){var c=(typeof n.className==='string'?n.className:'')+' '+(n.id||'')+' '+(n.getAttribute('role')||'');return BAD.test(c);}
                var root=document.querySelector('[itemprop=articleBody]')||document.querySelector('article');
                if(!root||text(root).length<400){var sc=new Map(),best=null,score=0;document.querySelectorAll('p').forEach(function(p){var l=text(p).length;if(l<=60)return;var e=p.parentElement,w=1;for(var k=0;e&&k<3;k++){sc.set(e,(sc.get(e)||0)+l*w);w/=2;e=e.parentElement;}});sc.forEach(function(v,el){if(v>score&&!bad(el)&&!hidden(el)){score=v;best=el;}});root=best||document.body;}
                var out=[],seen={},imgs={};
                function src(im){return im.currentSrc||im.getAttribute('data-src')||im.getAttribute('data-original')||im.getAttribute('data-lazy-src')||im.src||'';}
                function esc(s){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}
                function clean(n){var c=n.cloneNode(true);c.querySelectorAll('script,style,noscript,svg,iframe').forEach(function(e){e.remove();});c.querySelectorAll('*').forEach(function(e){if(!/^(A|B|STRONG|I|EM|BR|SUP|SUB)$/.test(e.tagName)){e.replaceWith.apply(e,Array.from(e.childNodes));return;}var h=e.tagName==='A'?e.href:'';while(e.attributes.length)e.removeAttribute(e.attributes[0].name);if(/^https?:/.test(h))e.setAttribute('href',h);});return c.innerHTML;}
                function para(tag,n){var t=text(n);if(!t)return;var r=n.getBoundingClientRect();if(r.width<3||r.height<3)return;var bare=t.replace(/^[^\\p{L}\\p{N}]+/u,'');if(JUNK.test(bare))return;if(t.length<160&&linkRatio(n)>0.5)return;if(seen[t])return;seen[t]=1;var up=n.closest('a[href]'),h=up&&/^https?:/.test(up.href)?up.href:'';out.push(h?'<'+tag+' class="go"><a href="'+esc(h)+'">'+esc(t)+'</a></'+tag+'>':'<'+tag+'>'+clean(n)+'</'+tag+'>');}
                function capOf(im){var f=im.closest('figure'),c=f&&f.querySelector('figcaption');if(c)return text(c);for(var p=im.parentElement,i=0;p&&i<4&&p!==root;p=p.parentElement,i++){if(p.querySelectorAll('img').length>1)break;var e=p.querySelector('figcaption,[class*="caption"],[class*="Caption"],[class*="credit"]');if(e){var t=text(e);if(t&&t.length<500)return t;}}return '';}
                function img(im){var u=src(im);if(!u||/^data:/.test(u)||imgs[u])return;var w=im.naturalWidth||im.width||0;if(w&&w<200)return;imgs[u]=1;var ct=capOf(im);if(ct)seen[ct]=1;out.push('<figure><img loading="lazy" decoding="async" src="'+esc(u)+'">'+(ct?'<figcaption>'+esc(ct)+'</figcaption>':'')+'</figure>');}
                function walk(n){for(var c=n.firstElementChild;c;c=c.nextElementSibling){var t=c.tagName;if(/^(SCRIPT|STYLE|NOSCRIPT|IFRAME|VIDEO|AUDIO|NAV|ASIDE|FOOTER|FORM|BUTTON|SVG|CANVAS|HEADER|SELECT|INPUT)$/.test(t))continue;if(hidden(c)||bad(c)||c.getAttribute('aria-hidden')==='true')continue;
                if(t==='P')para('p',c);else if(/^H[2-4]$/.test(t))para('h3',c);else if(t==='BLOCKQUOTE'){var q=text(c);if(q&&!seen[q]){seen[q]=1;out.push('<blockquote>'+esc(q)+'</blockquote>');}}
                else if((t==='UL'||t==='OL')&&c.querySelector('li p,li h2,li h3,li h4,li figure'))walk(c);else if((t==='UL'||t==='OL')&&linkRatio(c)<0.5){var li=[];c.querySelectorAll(':scope>li').forEach(function(l){var x=text(l);if(x&&!JUNK.test(x))li.push('<li>'+esc(x)+'</li>');});if(li.length)out.push('<'+t.toLowerCase()+'>'+li.join('')+'</'+t.toLowerCase()+'>');}
                else if(t==='LI'&&c.querySelector('p,h2,h3,h4,figure'))walk(c);else if(t==='IMG')img(c);else if(t==='FIGURE'){var im=c.querySelector('img');if(im)img(im);}else walk(c);}}
                walk(root);
                var h1=document.querySelector('h1');var title=(h1&&text(h1))||document.title||'Reader';
                var an='',au=document.querySelector('meta[name=author]');an=au&&au.content||'';
                if(!an){var ae=document.querySelector('[itemprop=author],[rel=author],[class*="publication-data__from"],[class*="byline"],[class*="author"],[class*="signature"]');an=ae?text(ae):'';}
                an=an.replace(/\\s+/g,' ').trim();if(an.length>90)an='';
                var te=root.querySelector('time[datetime]')||document.querySelector('[itemprop=datePublished][datetime]')||document.querySelector('h1~* time[datetime],header time[datetime]'),dm=document.querySelector('meta[property="article:published_time"],meta[itemprop=datePublished],meta[name=pubdate]'),iso=(dm&&dm.content)||(te&&te.getAttribute('datetime'))||'',d=new Date(iso);
                var dt=iso&&!isNaN(d)?d.toLocaleDateString('pt-BR',{day:'2-digit',month:'2-digit',year:'numeric'}):(te?text(te):'');
                dt=dt.replace(/\\s*[·|,-]?\\s*(às\\s*)?\\d{1,2}\\s*(h|:)\\s*\\d{2}.*$/i,'').trim();if(dt.length>40)dt='';
                return JSON.stringify({title:title,host:location.hostname,author:an,date:dt,html:out.join('')});
                })();
                """;

    /** News-list detection: many headline links and few long paragraphs means this page is a cover, not an article. */
    private static final String HEADLINES_JS = """
                (function(){
                var seen={},out=[],longp=0;
                document.querySelectorAll('p').forEach(function(p){var tx=(p.innerText||p.textContent||'').trim();if(tx.length>200)longp++;});
                document.querySelectorAll('a[href]').forEach(function(a){
                if(out.length>=40)return;
                var tx=(a.innerText||a.textContent||'').replace(/\\s+/g,' ').trim();
                if(tx.length<25||tx.length>220)return;
                var u=a.href;if(!/^https?:/.test(u))return;
                try{var p=new URL(u);if(p.hostname!==location.hostname)return;if(/\\/(tag|author|user|login|register|search|category|section|topic|channel|videos|photos)\\//i.test(p.pathname))return;}catch(e){return;}
                if(seen[u])return;seen[u]=1;out.push([tx,u]);});
                return JSON.stringify({items:out.slice(0,30),longp:longp});
                })();
                """;

    /** Kept for callers on app open; the panel creates its WebView on first read. */
    static void warm(MainActivity act) {
    }

    static void open(MainActivity act, Tab tab) {
        open(act, tab, () -> { });
    }

    private static final java.util.concurrent.ExecutorService PARSE = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Text already extracted per address: reopening the same article does not run the script or tokenize the JSON again. */
    private static final android.util.LruCache<String, Article> CACHE = new android.util.LruCache<>(8);

    /** Low memory hook (called by Favicons.trim()): the parsed article is derived data and is parsed again on demand. */
    static void trim() {
        CACHE.evictAll();
    }

    static final class Article {
        final String title, byline, html;

        Article(String title, String byline, String html) {
            this.title = title;
            this.byline = byline;
            this.html = html;
        }
    }

    /** done runs as soon as the text leaves the page, whether it worked or not. */
    static void open(MainActivity act, Tab tab, Runnable done) {
        if (tab == null || tab.web == null) {
            act.toast("open a page first, come on ✧");
            done.run();
            return;
        }
        Palette.sync();
        final String pageKey = tab.url == null ? "" : tab.url;
        Article cached = pageKey.isEmpty() ? null : CACHE.get(pageKey);
        if (cached != null) {
            final Article a = cached;
            MAIN.post(() -> {
                done.run();
                show(act, tab, a.title, a.byline, a.html, null, -1);
            });
            return;
        }
        final String pageHost = Tab.host(tab.url);
        tab.web.evaluateJavascript(HEADLINES_JS, hraw -> {
            if (tryHeadlines(act, tab, hraw)) {
                MAIN.post(done);
                return;
            }
            extract(act, tab, pageKey, pageHost, done);
        });
    }

    private static void extract(MainActivity act, Tab tab, String pageKey, String pageHost, Runnable done) {
        tab.web.evaluateJavascript(JS, raw -> {
            // after this callback finishes: destroying the page in here is risky
            MAIN.post(done);
            // The article JSON can be large: tokenize and check off the UI thread; only open the panel on it.
            PARSE.execute(() -> {
                String title;
                String byline;
                String html;
                try {
                    Object v = new JSONTokener(raw).nextValue();
                    JSONObject o = new JSONObject((String) v);
                    String host = o.optString("host", pageHost);
                    String author = o.optString("author", "").replace('\n', ' ');
                    String date = o.optString("date", "").replace('\n', ' ');
                    title = o.optString("title", "");
                    byline = host + (author.isEmpty() && date.isEmpty() ? "" : "\n" + author + "\n" + date);
                    html = o.optString("html", "");
                } catch (Exception e) {
                    fetchFallback(act, tab, pageKey, () -> act.toast("that page didn't want to be read ✧"));
                    return;
                }
                if (!hasText(html)) {
                    fetchFallback(act, tab, pageKey, () -> act.toast("that doesn't look like an article, dear ✧"));
                    return;
                }
                final String ft = title, fb = byline, fh = html;
                if (!pageKey.isEmpty()) {
                    CACHE.put(pageKey, new Article(ft, fb, fh));
                }
                act.runOnUiThread(() -> show(act, tab, ft, fb, fh, null, -1));
            });
        });
    }

    /** Is there text outside the tags? No regex or copy of the whole HTML. */
    private static boolean hasText(String html) {
        boolean tag = false;
        for (int i = 0, n = html.length(); i < n; i++) {
            char ch = html.charAt(i);
            if (tag) {
                if (ch == '>') {
                    tag = false;
                }
            } else if (ch == '<') {
                tag = true;
            } else if (!Character.isWhitespace(ch)) {
                return true;
            }
        }
        return false;
    }

    private static void show(MainActivity act, Tab tab, String title, String byline, String html, java.util.List<String> queue, int index) {
        Dialog d = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        ReaderOverlay[] box = new ReaderOverlay[1];
        box[0] = new ReaderOverlay(act, new ReaderOverlay.Listener() {
            @Override
            public void onClose() {
                d.dismiss();
            }

            @Override
            public void onOpenLink(String url) {
                box[0].hide();
                act.newTabHere(url, true);
            }

            @Override
            public boolean hasNext() {
                return queue != null && index < queue.size() - 1;
            }

            @Override
            public void onNext() {
                if (hasNext()) {
                    d.dismiss();
                    openUrl(act, tab, queue.get(index + 1), queue, index + 1);
                }
            }

            @Override
            public void onOpenPage() {
                box[0].hide();
            }

            @Override
            public boolean hasPrev() {
                return queue != null && index > 0;
            }

            @Override
            public void onPrev() {
                if (hasPrev()) {
                    d.dismiss();
                    openUrl(act, tab, queue.get(index - 1), queue, index - 1);
                }
            }

            @Override
            public String queueLabel() {
                return queue == null ? null : (index + 1) + "/" + queue.size();
            }

            @Override
            public void endQueue() {
                d.dismiss();
            }
        });
        d.setContentView(box[0]);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, -1);
            w.setWindowAnimations(0);
            w.setDimAmount(0f);
        }
        d.setOnKeyListener((x, code, e) -> {
            if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                box[0].hide();
                return true;
            }
            return code == KeyEvent.KEYCODE_BACK;
        });
        d.setOnDismissListener(x -> box[0].release());
        d.show();
        box[0].show(title, byline, html);
    }

    /** Direct fetch first (fast, no page render); the article cache makes queue steps instant. */
    static void openUrl(MainActivity act, Tab tab, String url, java.util.List<String> queue, int index) {
        Article cached = CACHE.get(url);
        if (cached != null) {
            show(act, tab, cached.title, cached.byline, cached.html, queue, index);
            return;
        }
        act.toast("loading article\u2026");
        PARSE.execute(() -> {
            String ua = null;
            try {
                ua = tab != null ? tab.userAgent() : null;
            } catch (Exception ignored) {
            }
            Article a = ReaderFetch.fetchParse(url, ua);
            if (a == null) {
                act.runOnUiThread(() -> act.toast("couldn't load that article"));
                return;
            }
            CACHE.put(url, a);
            act.runOnUiThread(() -> show(act, tab, a.title, a.byline, a.html, queue, index));
        });
    }

    /** WebView extraction found nothing: try the direct fetch before giving up. */
    private static void fetchFallback(MainActivity act, Tab tab, String pageKey, Runnable onFail) {
        PARSE.execute(() -> {
            String ua = null;
            try {
                ua = tab.userAgent();
            } catch (Exception ignored) {
            }
            Article a = ReaderFetch.fetchParse(pageKey, ua);
            if (a == null) {
                act.runOnUiThread(onFail);
                return;
            }
            if (!pageKey.isEmpty()) {
                CACHE.put(pageKey, a);
            }
            act.runOnUiThread(() -> show(act, tab, a.title, a.byline, a.html, null, -1));
        });
    }

    private static boolean tryHeadlines(MainActivity act, Tab tab, String raw) {
        try {
            Object v = new JSONTokener(raw).nextValue();
            JSONObject o = new JSONObject((String) v);
            if (o.optInt("longp", 0) >= 2) {
                return false;
            }
            JSONArray items = o.optJSONArray("items");
            if (items == null || items.length() < 6) {
                return false;
            }
            java.util.List<String> titles = new java.util.ArrayList<>();
            java.util.List<String> urls = new java.util.ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONArray it = items.optJSONArray(i);
                if (it != null && it.length() >= 2) {
                    titles.add(it.optString(0));
                    urls.add(it.optString(1));
                }
            }
            if (titles.size() < 6) {
                return false;
            }
            MAIN.post(() -> showHeadlines(act, tab, titles, urls));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void showHeadlines(MainActivity act, Tab tab, java.util.List<String> titles, java.util.List<String> urls) {
        Dialog d = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(Ui.round(Ui.BAR, Ui.dp(act, 20)));
        col.setPadding(Ui.dp(act, 18), Ui.dp(act, 16), Ui.dp(act, 18), Ui.dp(act, 12));
        TextView h = Ui.label(act, "Top stories", 17, Ui.TEXT);
        h.setGravity(Gravity.START);
        h.setTypeface(Ui.medium());
        col.addView(h);
        ScrollView sv = new ScrollView(act);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < titles.size(); i++) {
            if (i > 0) {
                View div = new View(act);
                div.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x12), 0));
                list.addView(div, new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(act, 1))));
            }
            TextView row = Ui.label(act, titles.get(i), 15, Ui.TEXT);
            row.setGravity(Gravity.START);
            row.setTypeface(Ui.medium());
            row.setMaxLines(2);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setPadding(0, Ui.dp(act, 11), 0, Ui.dp(act, 11));
            final int idx = i;
            row.setOnClickListener(v -> {
                d.dismiss();
                openUrl(act, tab, urls.get(idx), urls, idx);
            });
            Ui.press(row);
            list.addView(row);
        }
        sv.addView(list, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        svLp.topMargin = Ui.dp(act, 8);
        col.addView(sv, svLp);
        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, Ui.dp(act, 480));
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(0);
        }
        d.show();
    }
}
