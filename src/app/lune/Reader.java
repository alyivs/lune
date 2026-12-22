package app.lune;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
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
                // sections folded by the page (Wikipedia on phones) are part of the article: open them to read, fold them back at the end
                var folded=[];document.querySelectorAll('[hidden="until-found"],.mw-collapsible-content,.collapsible-block,details:not([open])').forEach(function(e){folded.push([e,e.getAttribute('hidden'),e.getAttribute('style'),e.tagName==='DETAILS']);e.removeAttribute('hidden');if(e.tagName==='DETAILS')e.open=true;if(getComputedStyle(e).display==='none')e.style.display='block';});
                // MediaWiki keeps each section in its own box: the whole text is the root, not the longest box
                var root=document.querySelector('#mw-content-text .mw-parser-output')||document.querySelector('[itemprop=articleBody]')||document.querySelector('article');
                if(!root||text(root).length<400){var sc=new Map(),best=null,score=0;document.querySelectorAll('p').forEach(function(p){var l=text(p).length;if(l<=60)return;var e=p.parentElement,w=1;for(var k=0;e&&k<3;k++){sc.set(e,(sc.get(e)||0)+l*w);w/=2;e=e.parentElement;}});sc.forEach(function(v,el){if(v>score&&!bad(el)&&!hidden(el)){score=v;best=el;}});root=best||document.body;}
                var out=[],seen={},imgs={};
                function src(im){return im.currentSrc||im.getAttribute('data-src')||im.getAttribute('data-original')||im.getAttribute('data-lazy-src')||im.src||'';}
                function esc(s){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}
                function clean(n){var c=n.cloneNode(true);c.querySelectorAll('script,style,noscript,svg,iframe').forEach(function(e){e.remove();});c.querySelectorAll('*').forEach(function(e){if(!/^(A|B|STRONG|I|EM|BR|SUP|SUB)$/.test(e.tagName)){e.replaceWith.apply(e,Array.from(e.childNodes));return;}var h=e.tagName==='A'?e.href:'';while(e.attributes.length)e.removeAttribute(e.attributes[0].name);if(/^https?:/.test(h))e.setAttribute('href',h);});return c.innerHTML;}
                function para(tag,n){var t=text(n);if(!t)return;var r=n.getBoundingClientRect();if(r.width<3||r.height<3)return;var bare=t.replace(/^[^\\p{L}\\p{N}]+/u,'');if(JUNK.test(bare))return;if(t.length<160&&linkRatio(n)>0.5)return;if(seen[t])return;seen[t]=1;var up=n.closest('a[href]'),h=up&&/^https?:/.test(up.href)?up.href:'';out.push(h?'<'+tag+' class="go"><a href="'+esc(h)+'">'+esc(t)+'</a></'+tag+'>':'<'+tag+'>'+clean(n)+'</'+tag+'>');}
                function capOf(im){var f=im.closest('figure'),c=f&&f.querySelector('figcaption');if(c)return text(c);for(var p=im.parentElement,i=0;p&&i<4&&p!==root;p=p.parentElement,i++){if(p.querySelectorAll('img').length>1)break;var e=p.querySelector('figcaption,[class*="caption"],[class*="Caption"],[class*="credit"]');if(e){var t=text(e);if(t&&t.length<500)return t;}}return '';}
                function img(im){var u=src(im);if(!u||/^data:/.test(u)||imgs[u])return;var w=im.naturalWidth||im.width||0;if(w&&w<200)return;imgs[u]=1;var ct=capOf(im);if(ct)seen[ct]=1;out.push('<figure><img loading="lazy" decoding="async" src="'+esc(u)+'">'+(ct?'<figcaption>'+esc(ct)+'</figcaption>':'')+'</figure>');}
                function walk(n){for(var c=n.firstElementChild;c;c=c.nextElementSibling){var t=c.tagName;if(/^(SCRIPT|STYLE|NOSCRIPT|IFRAME|VIDEO|AUDIO|NAV|ASIDE|FOOTER|FORM|BUTTON|SVG|CANVAS|HEADER|SELECT|INPUT)$/.test(t))continue;if(hidden(c)||bad(c)||c.getAttribute('aria-hidden')==='true'||c.matches('.navbox,.toc,#toc,.mw-editsection'))continue;
                if(t==='P')para('p',c);else if(/^H[2-4]$/.test(t)){var n0=out.length;para('h3',c);if(t!=='H2'&&out.length>n0)out[n0]=out[n0].replace('<h3','<h3 data-sub="1"');}else if(t==='BLOCKQUOTE'){var q=text(c);if(q&&!seen[q]){seen[q]=1;out.push('<blockquote>'+esc(q)+'</blockquote>');}}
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
                folded.forEach(function(f){var e=f[0];if(f[1]!==null)e.setAttribute('hidden',f[1]);if(f[2]!==null)e.setAttribute('style',f[2]);else e.removeAttribute('style');if(f[3])e.open=false;});
                return JSON.stringify({title:title,host:location.hostname,author:an,date:dt,html:out.join('')});
                })();
                """;

    /** News-list detection: many headline links and few long paragraphs means this page is a cover, not an article. */
    private static final String HEADLINES_JS = """
                (function(){
                var seen={},used={},out=[],longp=0;
                function pic(a){for(var e=a,i=0;e&&i<7&&e!==document.body;e=e.parentElement,i++){var ims=e.querySelectorAll('img');if(!ims.length)continue;if(ims.length>2)return '';
                for(var k=0;k<ims.length;k++){var m=ims[k],w=m.offsetWidth||0;if(w&&w<90)continue;var s=m.currentSrc||m.src||'';if(!/^https?:/.test(s))s=m.getAttribute('data-src')||'';
                if(/^https?:/.test(s)&&!used[s]){used[s]=1;return s;}}return '';}return '';}
                document.querySelectorAll('p').forEach(function(p){if(longp>=2)return;var tx=(p.innerText||p.textContent||'').trim();if(tx.length>200)longp++;});
                // tryHeadlines already treats longp>=2 as an article: skip the link scan (and pic()'s ancestor walks) on those pages
                if(longp>=2)return JSON.stringify({items:[],longp:longp});
                document.querySelectorAll('a[href]').forEach(function(a){
                if(out.length>=40)return;
                if(!a.getClientRects().length||a.closest('nav,footer,[role=navigation],[class*=menu i],[id*=menu i]'))return;
                var tx=(a.innerText||a.textContent||'').replace(/\\s+/g,' ').trim();
                if(tx.length<25||tx.length>220)return;
                var u=a.href;if(!/^https?:/.test(u))return;
                try{var p=new URL(u);if(p.hostname!==location.hostname)return;if(/\\/(tag|author|user|login|register|search|category|section|topic|channel|videos?|photos)\\//i.test(p.pathname))return;}catch(e){return;}
                if(seen[u])return;seen[u]=1;out.push([tx,u,pic(a)]);});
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
        PHOTO_CACHE.evictAll();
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
            java.util.List<String> pics = new java.util.ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONArray it = items.optJSONArray(i);
                if (it != null && it.length() >= 2) {
                    titles.add(it.optString(0));
                    urls.add(it.optString(1));
                    pics.add(it.optString(2));
                }
            }
            if (titles.size() < 6) {
                return false;
            }
            MAIN.post(() -> showHeadlines(act, tab, titles, urls, pics));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The cover: same paper as the reader, a lead story with its photo and the others with a thumbnail. */
    private static void showHeadlines(MainActivity act, Tab tab, java.util.List<String> titles, java.util.List<String> urls, java.util.List<String> pics) {
        int[] ink = ReaderOverlay.paper(act);
        int bg = ink[0], fg = ink[1], sub = ink[2];
        int side = Ui.dp(act, 22);
        Dialog d = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(0x73000000);
        root.setOnClickListener(v -> d.dismiss());

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(Palette.roundRect(bg, Ui.a(fg, 0x1A), Math.max(1, Ui.dp(act, 1)), Ui.dp(act, 26)));
        card.setClipToOutline(true);
        card.setElevation(Ui.dp(act, 18));

        LinearLayout head = new LinearLayout(act);
        head.setGravity(Gravity.BOTTOM);
        head.setPadding(side, Ui.dp(act, 18), side, Ui.dp(act, 12));
        TextView h = Ui.label(act, "Top stories", 26, fg);
        h.setTypeface(Ui.serif());
        h.setGravity(Gravity.START);
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView site = Ui.label(act, Tab.noWww(Tab.host(urls.get(0))), 12, sub);
        site.setPadding(Ui.dp(act, 12), 0, 0, Ui.dp(act, 5));
        head.addView(site);
        card.addView(head);
        card.addView(hairline(act, fg), hairlineLp(act, side));

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Ui.dp(act, 20));
        String ua = tab == null ? null : tab.userAgent();
        for (int i = 0; i < titles.size(); i++) {
            boolean lead = i == 0;
            if (!lead) {
                list.addView(hairline(act, fg), hairlineLp(act, side));
            }
            String pic = pics.get(i);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(lead ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            row.setGravity(lead ? Gravity.START : Gravity.CENTER_VERTICAL);
            row.setPadding(side, Ui.dp(act, lead ? 16 : 14), side, Ui.dp(act, lead ? 18 : 14));
            TextView t = Ui.label(act, titles.get(i), lead ? 23 : 16, fg);
            t.setTypeface(Ui.serif());
            t.setGravity(Gravity.START);
            t.setLineSpacing(0, lead ? 1.08f : 1.14f);
            t.setMaxLines(4);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            android.widget.ImageView photo = null;
            if (!pic.isEmpty()) {
                photo = new android.widget.ImageView(act);
                photo.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                photo.setBackground(Ui.round(Ui.a(fg, 0x14), Ui.dp(act, lead ? 14 : 10)));
                photo.setClipToOutline(true);
            }
            if (lead) {
                if (photo != null) {
                    LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(act, 190));
                    pl.bottomMargin = Ui.dp(act, 14);
                    row.addView(photo, pl);
                }
                row.addView(t, new LinearLayout.LayoutParams(-1, -2));
            } else {
                row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
                if (photo != null) {
                    LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(act, 92), Ui.dp(act, 68));
                    pl.leftMargin = Ui.dp(act, 16);
                    row.addView(photo, pl);
                }
            }
            if (photo != null) {
                loadPhoto(photo, pic, ua, urls.get(i), Ui.dp(act, lead ? 520 : 92));
            }
            final int idx = i;
            row.setOnClickListener(v -> {
                d.dismiss();
                openUrl(act, tab, urls.get(idx), urls, idx);
            });
            Ui.press(row);
            list.addView(row);
        }
        sv.addView(list, new android.view.ViewGroup.LayoutParams(-1, -2));
        card.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Same place and size as the reader that opens from it.
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, (int) (act.getResources().getDisplayMetrics().heightPixels * 0.74f), Gravity.BOTTOM);
        cp.setMargins(Ui.dp(act, 12), 0, Ui.dp(act, 12), Ui.dp(act, 16));
        root.addView(card, cp);
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, -1);
            w.setWindowAnimations(0);
            w.setDimAmount(0f);
        }
        d.show();
        root.setAlpha(0f);
        card.setTranslationY(Ui.dp(act, 70));
        root.animate().alpha(1f).setDuration(110L).start();
        card.animate().translationY(0f).setDuration(150L).setInterpolator(Palette.EASE_OUT).start();
    }

    private static View hairline(MainActivity act, int fg) {
        View line = new View(act);
        line.setBackgroundColor(Ui.a(fg, 0x29));
        return line;
    }

    private static LinearLayout.LayoutParams hairlineLp(MainActivity act, int side) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(act, 1) / 2));
        lp.setMargins(side, 0, side, 0);
        return lp;
    }

    private static final java.util.concurrent.ExecutorService PHOTOS = java.util.concurrent.Executors.newFixedThreadPool(3);
    /** Byte-sized (12 MB), not 32 entries: a lead photo decoded at wantPx can weigh several MB, so a count cap let
     *  the cache grow unbounded (a Bitmap evicted mid-display is not recycled, only dropped, same as before). */
    private static final android.util.LruCache<String, android.graphics.Bitmap> PHOTO_CACHE = new android.util.LruCache<String, android.graphics.Bitmap>(12 * 1024) {
        @Override
        protected int sizeOf(String key, android.graphics.Bitmap b) {
            return Math.max(1, b.getByteCount() / 1024);
        }
    };

    /** Photo of the cover, decoded near the size it is shown at; without one, its space goes away. */
    private static void loadPhoto(android.widget.ImageView into, String src, String ua, String page, int wantPx) {
        String key = wantPx + "|" + src;
        android.graphics.Bitmap hit = PHOTO_CACHE.get(key);
        if (hit != null) {
            into.setImageBitmap(hit);
            return;
        }
        PHOTOS.execute(() -> {
            android.graphics.Bitmap bmp = null;
            try {
                byte[] data = PageFetch.fetch(src, ua, page, android.webkit.CookieManager.getInstance(), 4_000_000);
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= wantPx) {
                    sample *= 2;
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample;
                bmp = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            } catch (Exception | OutOfMemoryError ignored) {
            }
            android.graphics.Bitmap done = bmp;
            if (done != null) {
                PHOTO_CACHE.put(key, done);
            }
            MAIN.post(() -> {
                if (done == null) {
                    into.setVisibility(View.GONE);
                } else {
                    into.setImageBitmap(done);
                }
            });
        });
    }
}
