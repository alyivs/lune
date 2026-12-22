package app.lune;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Reader mode: floating panel over the page, no buttons. Tap outside closes, pinch changes the
 * font size and tapping the title switches the theme (midnight, harvest, daylight, match app).
 */
final class ReaderOverlay extends FrameLayout {
    interface Listener {
        void onClose();
        void onOpenLink(String url);

        /** There is a next news item in the queue chosen on the cover. */
        boolean hasNext();

        void onNext();

        /** Opens the article's page (closes the reader). */
        void onOpenPage();

        boolean hasPrev();

        void onPrev();

        /** Like "2/8" when there is a queue; null outside of it. */
        String queueLabel();

        void endQueue();
    }

    /** Background, text, faint text, links. The index is saved: only append, never reorder. */
    private static final String[][] THEMES = {
            {"#10151F", "#D8DCE4", "#8790A0", "#E2C57C"},
            {"#EFE4CC", "#33291D", "#6F604A", "#17605C"},
            {"#F6F7F5", "#1D2125", "#62696F", "#2A4FB0"},
    };
    /** Last theme: no colors of its own, it follows the app's. */
    private static final int MATCH_APP = 3;
    static final int THEME_COUNT = 4;
    private static final String[] THEME_NAMES = {"Midnight", "Harvest", "Daylight", "Match app"};
    private static final String THEME_NAMES_JS = "['" + String.join("','", THEME_NAMES) + "']";

    /** The only source of theme colors: page, card, queue chip and exports all read from here. */
    private static String[] colors(int t) {
        if (t != MATCH_APP) {
            return THEMES[t];
        }
        return new String[]{hex(Ui.BG), hex(Ui.TEXT), hex(legible(Ui.DIM)), hex(legible(Ui.HONEY))};
    }

    /** Background, text, faint text and link of the chosen theme, for the cover list. */
    static int[] paper(Context context) {
        String[] t = colors(Store.readerTheme(context));
        return new int[]{Color.parseColor(t[0]), Color.parseColor(t[1]), Color.parseColor(t[2]), Color.parseColor(t[3])};
    }

    /** App colors made for icons can be too faint for text: moves them toward the text color up to 4.5:1. */
    private static int legible(int color) {
        int c = color;
        for (int i = 1; i <= 20 && contrast(c, Ui.BG) < 4.5; i++) {
            float k = i / 20f;
            c = Color.rgb(Math.round(Color.red(color) + (Color.red(Ui.TEXT) - Color.red(color)) * k),
                    Math.round(Color.green(color) + (Color.green(Ui.TEXT) - Color.green(color)) * k),
                    Math.round(Color.blue(color) + (Color.blue(Ui.TEXT) - Color.blue(color)) * k));
        }
        return c;
    }

    private static double contrast(int a, int b) {
        double x = Color.luminance(a), y = Color.luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static final String SERIF = "font-family:'Noto Serif',Georgia,serif;";
    private static final String SANS = "font-family:'Google Sans',Roboto,system-ui,sans-serif;";
    private static final String HAIRLINE = "1px solid color-mix(in srgb,var(--fg) 16%,transparent)";

    private static String vars(String[] t) {
        return "--bg:" + t[0] + ";--fg:" + t[1] + ";--sub:" + t[2] + ";--link:" + t[3] + ";";
    }

    /** The article's typography, shared by the reader and the saved page so they never drift apart. */
    private static String typeCss(boolean sansBody) {
        return "body{background:var(--bg);color:var(--fg);" + (sansBody ? SANS : SERIF)
                + "font-size:1rem;line-height:" + (sansBody ? "1.62" : "1.7") + ";word-wrap:break-word;}"
                + "main{max-width:640px;margin:0 auto;}"
                // Running head: one quiet line over a hairline, like the top of a book page.
                + ".host{" + SANS + "display:flex;align-items:center;font-size:max(.8rem,10px);line-height:1.4;color:var(--sub);"
                + "min-height:40px;border-bottom:" + HAIRLINE + ";margin:0 0 1.9rem;}"
                + ".src{flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}.src b{font-weight:600;color:var(--fg);}"
                // The title is the page's one loud element: size does the work, not weight. The vw cap keeps big font sizes on a phone.
                + "h1{" + SERIF + "font-size:min(2.1rem,9.6vw);font-weight:400;line-height:1.16;letter-spacing:-.018em;margin:0 0 1.5rem;"
                + "text-wrap:balance;overflow-wrap:break-word;}"
                + ".meta{" + SERIF + "font-style:italic;font-size:.92rem;line-height:1.5;color:var(--sub);margin:-.7rem 0 1.7rem;}"
                + "p{margin:0 0 1.1em;}"
                + "main>p:first-of-type:not(.go){font-size:1.12em;line-height:1.6;}"
                + "h3{font-size:1.22rem;font-weight:700;line-height:1.3;letter-spacing:-.005em;margin:2em 0 .55em;overflow-wrap:anywhere;}"
                + "b,strong{font-weight:700;}"
                + "a{color:var(--link);text-decoration:underline;text-decoration-thickness:1px;text-underline-offset:3px;"
                + "text-decoration-color:color-mix(in srgb,var(--link) 45%,transparent);}"
                // Headlines that lead to another article: link without underline, with an arrow; hairlines split a list of them.
                + ".go a{color:var(--fg);text-decoration:none;}.go a:after{content:' \\2192';color:var(--link);}"
                + ".go+.go{border-top:" + HAIRLINE + ";padding-top:1.1em;}"
                + "figure{margin:1.9rem 0;}"
                + "img{display:block;width:100%;height:auto!important;background:color-mix(in srgb,var(--sub) 15%,transparent);}"
                + "figcaption{" + SANS + "font-size:.8rem;line-height:1.5;color:var(--sub);margin-top:10px;}"
                + "blockquote{margin:1.9rem 0;padding:1.1rem 0;border-top:" + HAIRLINE + ";border-bottom:" + HAIRLINE + ";font-size:1.16rem;line-height:1.5;font-style:italic;}"
                + "ul,ol{padding-left:1.3em;margin:0 0 1.25em;}li{margin:.5em 0;padding-left:.2em;}li::marker{color:var(--link);}";
    }

    /** The sections button and its sheet: only in articles with three headings or more. */
    private static final String TOC_CSS = "#tocb{position:fixed;left:16px;bottom:16px;width:48px;height:48px;border-radius:24px;padding:3px;box-sizing:border-box;"
            + "background:conic-gradient(var(--link) calc(var(--p,0)*1turn),color-mix(in srgb,var(--fg) 18%,var(--bg)) 0);"
            + "box-shadow:0 6px 18px rgba(0,0,0,.35);z-index:8;transition:transform .06s,opacity .09s;}#tocb:active{transform:scale(.9);}"
            + "#tocb span{display:flex;width:100%;height:100%;border-radius:50%;align-items:center;justify-content:center;background:var(--bg);color:var(--link);}"
            + "#toc{position:fixed;inset:0;display:flex;align-items:flex-end;background:rgba(0,0,0,.5);z-index:10;opacity:0;visibility:hidden;"
            + "transition:opacity .09s,visibility .09s;}#toc.on{opacity:1;visibility:visible;}"
            + "#toc>div{width:100%;max-height:80%;display:flex;flex-direction:column;border-radius:28px 28px 0 0;"
            + "background:linear-gradient(180deg,color-mix(in srgb,var(--link) 11%,var(--bg)),var(--bg) 130px);border-top:" + HAIRLINE + ";"
            + "transform:translateY(16px);transition:transform .11s ease-out;}#toc.on>div{transform:none;}"
            + "#toc header{padding:10px 24px 12px;}#toc header i{display:block;width:36px;height:4px;border-radius:2px;margin:0 auto 14px;"
            + "background:color-mix(in srgb,var(--fg) 22%,transparent);}"
            + "#toc header div{display:flex;align-items:center;gap:14px;}#toc header svg{flex:none;width:40px;height:40px;"
            + "filter:drop-shadow(0 0 7px color-mix(in srgb,var(--link) 55%,transparent));}#toc header p{margin:0;min-width:0;}"
            + "#toc header b{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-size:1.3rem;font-weight:400;line-height:1.25;color:var(--fg);}"
            + "#toc ol{list-style:none;margin:0;padding:0 14px 22px;overflow-y:auto;overscroll-behavior:contain;}"
            // one line runs through every section; the dots on it say what was read
            + "#toc li{position:relative;margin:0;padding:2px 0;}"
            + "#toc li:before{content:'';position:absolute;left:19px;top:0;bottom:0;width:2px;background:color-mix(in srgb,var(--fg) 13%,transparent);}"
            + "#toc li:first-child:before{top:50%;}#toc li:last-child:before{bottom:50%;}"
            + "#toc li.done:before,#toc li.now:before{background:color-mix(in srgb,var(--link) 55%,transparent);}#toc li.now:before{bottom:50%;}"
            + "#toc li:after{content:'';position:absolute;left:15px;top:50%;width:10px;height:10px;margin-top:-5px;border-radius:50%;box-sizing:border-box;"
            + "background:var(--bg);border:2px solid color-mix(in srgb,var(--fg) 30%,transparent);}"
            + "#toc li.sub:after{left:17px;width:6px;height:6px;margin-top:-3px;border-width:1px;}"
            + "#toc li.done:after{background:var(--link);border-color:var(--link);}"
            // the one being read is a small crescent with a halo
            + "#toc li.now:after{left:12px;width:16px;height:16px;margin-top:-8px;border:0;background:var(--bg);box-shadow:inset 5px -2px 0 0 var(--link),"
            + "0 0 0 1px color-mix(in srgb,var(--link) 45%,transparent),0 0 14px var(--link);}"
            + "#toc a{display:flex;margin:0;padding:12px 14px 12px 42px;border-radius:16px;font-size:1rem;line-height:1.35;color:var(--fg);}"
            + "#toc a span{flex:1;min-width:0;}"
            + "#toc li.done a span{color:var(--sub);}"
            + "#toc li.sub a{padding-left:56px;font-size:.9rem;color:var(--sub);}"
            + "#toc li.now a{background:color-mix(in srgb,var(--link) 14%,transparent);color:var(--fg);font-weight:700;}"
            + "#toc a:active{background:color-mix(in srgb,var(--fg) 9%,transparent);}"
            + "@media (prefers-reduced-motion:reduce){#toc,#toc>div,#tocb{transition:none;}}"
            + "html.shot #tocb,html.shot #toc{display:none;}";

    private static final String TOC_JS = "(function(){var heads=[].slice.call(document.querySelectorAll('main h3'));if(heads.length<3)return;"
            + "var b=document.createElement('span');b.id='tocb';b.setAttribute('aria-label','Sections');"
            + "b.innerHTML=\"<span><svg viewBox='0 0 24 24' width='20' height='20' fill='none' stroke='currentColor' stroke-width='2.2' stroke-linecap='round'><path d='M9 6h11M9 12h11M9 18h8M4 6h.01M4 12h.01M4 18h.01'/></svg></span>\";"
            + "var t=document.createElement('nav');t.id='toc';t.innerHTML='<div><header><i></i><div><svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"10\" fill=\"currentColor\" opacity=\".14\"/><path fill=\"var(--link)\"/></svg><p><b></b></p></div></header><ol></ol></div>';"
            + "t.querySelector('svg').style.color='var(--fg)';"
            + "document.body.appendChild(b);document.body.appendChild(t);var l=t.querySelector('ol');"
            + "function shut(){t.className='';b.style.opacity='';}"
            // the far blocks have a guessed height until drawn: jump again once they are
            + "function go(h){var y=function(){scrollTo(0,h?h.getBoundingClientRect().top+scrollY-12:0);};y();requestAnimationFrame(function(){y();setTimeout(y,120);});}"
            + "function read(){var m=document.documentElement.scrollHeight-innerHeight;return m>0?Math.max(0,Math.min(1,scrollY/m)):1;}"
            + "var pend=0;function ring(){pend=0;b.style.setProperty('--p',read());}addEventListener('scroll',function(){if(!pend)pend=requestAnimationFrame(ring);},{passive:true});ring();"
            // lets :active answer the finger at once
            + "document.addEventListener('touchstart',function(){},{passive:true});"
            // swiping the head down closes the sheet
            + "var y0=0,head=t.querySelector('header');head.addEventListener('touchstart',function(e){y0=e.touches[0].clientY;},{passive:true});"
            + "head.addEventListener('touchmove',function(e){if(e.touches[0].clientY-y0>50)shut();},{passive:true});"
            + "function row(text,h,cls){var li=document.createElement('li'),a=document.createElement('a'),s=document.createElement('span');"
            + "s.textContent=text;a.appendChild(s);li.className=cls;"
            + "a.addEventListener('click',function(){shut();go(h);});li.appendChild(a);l.appendChild(li);return li;}"
            + "b.addEventListener('click',function(){l.textContent='';var at=-1;heads.forEach(function(h,i){if(h.getBoundingClientRect().top<innerHeight/3)at=i;});"
            + "var title=document.getElementById('t').textContent,mark=row('Introduction',null,at<0?'now':'done');"
            + "heads.forEach(function(h,i){var li=row(h.textContent,h,(h.dataset.sub?'sub ':'')+(i<at?'done':i===at?'now':''));if(i===at)mark=li;});"
            + "t.querySelector('b').textContent=title;var p=read();"
            // a waxing moon: full when the article is over
            + "t.querySelector('path').setAttribute('d','M12 2A10 10 0 0 1 12 22A'+Math.abs(10-20*p)+' 10 0 0 '+(p<.5?0:1)+' 12 2Z');"
            + "t.className='on';b.style.opacity='0';l.scrollTop=mark.offsetTop-l.offsetTop-l.clientHeight/2;});"
            + "t.addEventListener('click',function(e){if(e.target===t)shut();});})();";

    private final Listener listener;
    private final FrameLayout card;
    private WebView readerWeb;
    private String articleTitle = "";
    private String articleByline = "";
    private String articleHtml = "";

    ReaderOverlay(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(GONE);
        setClickable(true);
        setBackgroundColor(0x73000000);
        // Tapping outside the panel closes the reader and returns to the page.
        setOnClickListener(v -> hide());

        card = new FrameLayout(context);
        card.setClickable(true);
        card.setElevation(dp(18));
        card.setClipToOutline(true);
        LayoutParams cardLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (context.getResources().getDisplayMetrics().heightPixels * 0.74f), Gravity.BOTTOM);
        cardLp.setMargins(dp(12), 0, dp(12), dp(16));
        addView(card, cardLp);

        // Queue symbol: tap goes to the next one, hold ends the queue.
        queueChip = new LinearLayout(context);
        queueChip.setGravity(Gravity.CENTER_VERTICAL);
        queueChip.setPadding(dp(12), 0, dp(9), 0);
        // Children draw in elevation order: it has to be above the card (18), but glass casts no shadow.
        queueChip.setElevation(dp(19));
        queueChip.setOutlineProvider(null);
        queueCount = new TextView(context);
        queueCount.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        queueCount.setTypeface(Ui.medium());
        queueChip.addView(queueCount);
        queueArrow = new BrowserIcon(context, BrowserIcon.FORWARD, Palette.accent);
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        nextLp.leftMargin = dp(4);
        queueChip.addView(queueArrow, nextLp);
        queueChip.setContentDescription("Next news in queue");
        queueChip.setOnClickListener(v -> {
            if (listener.hasNext()) {
                listener.onNext();
            }
        });
        queueChip.setOnLongClickListener(v -> {
            listener.endQueue();
            refreshQueue();
            return true;
        });
        Palette.springy(queueChip);
        queueChip.setVisibility(GONE);
        LayoutParams chipLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28), Gravity.BOTTOM | Gravity.END);
        chipLp.setMargins(0, 0, dp(26), dp(30));
        addView(queueChip, chipLp);
    }

    /** Translation on: applies to the next articles in the queue, until you turn it off. */
    private boolean autoTranslate;

    boolean autoTranslate() {
        return autoTranslate;
    }
    private LinearLayout queueChip;
    private TextView queueCount;
    private BrowserIcon queueArrow;

    /** Shows or hides the queue symbol, with the current position. */
    void refreshQueue() {
        String label = listener.queueLabel();
        queueChip.setVisibility(label == null ? GONE : VISIBLE);
        if (label != null) {
            queueCount.setText(label);
            queueChip.setAlpha(listener.hasNext() ? 1f : 0.5f);
        }
    }

    /** Only on first read: creating a WebView when opening the app slowed down the first screen. */
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void createWeb() {
        readerWeb = new WebView(getContext());
        readerWeb.setVerticalScrollBarEnabled(false);
        readerWeb.setOverScrollMode(OVER_SCROLL_NEVER);
        WebSettings s = readerWeb.getSettings();
        // The text arrives clean (only tags and href); the script is only ours, for pinch and theme.
        s.setJavaScriptEnabled(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        readerWeb.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void translate(String textsJson, String target) {
                PageTranslator.IO.execute(() -> {
                    String result = PageTranslator.translate(textsJson, target);
                    post(() -> {
                        if (readerWeb != null) {
                            readerWeb.evaluateJavascript("window.__trDone(" + (result == null ? "null" : org.json.JSONObject.quote(result)) + ")", null);
                        }
                    });
                });
            }

            @JavascriptInterface
            public void font(int px) {
                post(() -> Store.setReaderFontSize(getContext(), px));
            }

            @JavascriptInterface
            public boolean queued() {
                return Store.readerAutoNext(getContext()) && listener.hasNext();
            }

            @JavascriptInterface
            public void end() {
                post(() -> {
                    if (isShowing() && Store.readerAutoNext(getContext()) && listener.hasNext()) {
                        listener.onNext();
                    }
                });
            }

            @JavascriptInterface
            public void openPage() {
                post(listener::onOpenPage);
            }

            @JavascriptInterface
            public void auto(boolean on) {
                autoTranslate = on;
            }

            @JavascriptInterface
            public void save() {
                post(() -> {
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    saveAsImage();
                });
            }

            @JavascriptInterface
            public void menu(float x, float y) {
                post(() -> showSaveMenu(x, y));
            }

            @JavascriptInterface
            public void theme(int t) {
                post(() -> {
                    Store.setReaderTheme(getContext(), t);
                    paintCard();
                });
            }
        }, "Reader");
        readerWeb.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    String u = request.getUrl().toString();
                    if (u.startsWith("http://") || u.startsWith("https://")) {
                        listener.onOpenLink(u);
                    }
                }
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                post(() -> {
                    if (view != readerWeb) {
                        return;
                    }
                    card.removeView(view);
                    view.destroy();
                    readerWeb = null;
                    if (isShowing()) {
                        hide();
                    }
                });
                return true;
            }
        });
        // Swiping sideways in a queue moves to the next or previous one.
        android.view.GestureDetector sideSwipe = new android.view.GestureDetector(getContext(), new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || b == null || b.getPointerCount() > 1 || Math.abs(vx) < dp(900) || Math.abs(vx) < Math.abs(vy) * 2.5f
                        || Math.abs(b.getX() - a.getX()) < dp(90)) {
                    return false;
                }
                if (vx < 0 && listener.hasNext()) {
                    listener.onNext();
                } else if (vx > 0 && listener.hasPrev()) {
                    listener.onPrev();
                }
                return false;
            }
        });
        readerWeb.setOnTouchListener((v, ev) -> {
            sideSwipe.onTouchEvent(ev);
            return false;
        });
        card.addView(readerWeb, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Menu next to the tapped site name: save the reading as a pretty image or as a PDF. */
    private void showSaveMenu(float x, float y) {
        if (readerWeb == null) {
            return;
        }
        int[] at = new int[2];
        readerWeb.getLocationOnScreen(at);
        LongPressSheet.touchX = at[0] + x;
        LongPressSheet.touchY = at[1] + y;
        String[] by = bylineParts();
        String head = by[0].isEmpty() ? "Reader" : by[0];
        ReaderMenu.show(getContext(), head, new ReaderMenu.Host() {
            @Override
            public int step(int delta) {
                int px = Math.max(6, Math.min(20, Store.readerFontSize(getContext()) + delta));
                Store.setReaderFontSize(getContext(), px);
                if (readerWeb != null) {
                    readerWeb.evaluateJavascript("document.documentElement.style.fontSize='" + px + "px';window.__size&&window.__size(" + px + ")", null);
                }
                return px;
            }

            @Override
            public int size() {
                return Store.readerFontSize(getContext());
            }

            @Override
            public boolean pinch() {
                return Store.readerPinch(getContext());
            }

            @Override
            public void setPinch(boolean on) {
                Store.setReaderPinch(getContext(), on);
                if (readerWeb != null) {
                    readerWeb.evaluateJavascript("window.__pinch=" + on, null);
                }
            }

            @Override
            public boolean auto() {
                return Store.readerAutoNext(getContext());
            }

            @Override
            public void setAuto(boolean on) {
                Store.setReaderAutoNext(getContext(), on);
            }

            @Override
            public boolean hasNext() {
                return listener.hasNext();
            }

            @Override
            public void next() {
                listener.onNext();
            }

            @Override
            public boolean hasPrev() {
                return listener.hasPrev();
            }

            @Override
            public void prev() {
                listener.onPrev();
            }

            @Override
            public void saveImage() {
                ReaderOverlay.this.saveAsImage();
            }

            @Override
            public void savePage() {
                ReaderOverlay.this.saveAsPage();
            }

            @Override
            public void share() {
                shareText();
            }
        });
    }

    /** Saves a self-contained, themed HTML copy of the reading in Downloads; opens in any browser, offline. */
    private void saveAsPage() {
        Context context = getContext();
        String[] by = bylineParts();
        String doc = "<!doctype html><html lang='pt'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'><title>" + esc(articleTitle) + "</title><style>"
                + ":root{" + vars(colors(theme())) + "}html{font-size:18px;-webkit-text-size-adjust:100%;background:var(--bg);}"
                + "body{margin:0;padding:16px 22px 56px;}" + typeCss(false)
                + "</style></head><body><main>" + (by[0].isEmpty() ? "" : "<div class='host'>" + source(by) + "</div>")
                + "<h1>" + esc(articleTitle) + "</h1>" + articleHtml + "</main></body></html>";
        String name = articleTitle.replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
        if (name.isEmpty()) {
            name = "Reader";
        }
        final String fileName = (name.length() > 70 ? name.substring(0, 70).trim() : name) + ".html";
        Screenshots.IO.execute(() -> {
            boolean ok = false;
            try {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/html");
                cv.put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                Uri uri = context.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    try (java.io.OutputStream raw = context.getContentResolver().openOutputStream(uri)) {
                        java.io.BufferedOutputStream out = new java.io.BufferedOutputStream(raw, 1 << 15);
                        out.write(doc.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        out.flush();
                        ok = true;
                    }
                }
            } catch (Exception | Error ignored) {
            }
            boolean saved = ok;
            post(() -> Notice.show(context, saved ? "Page saved to Downloads" : "Failed to save"));
        });
    }

    /** Sends the title, site and plain text of the reading to another app. */
    private void shareText() {
        if (readerWeb == null) {
            return;
        }
        readerWeb.evaluateJavascript("(function(){var m=document.querySelector('main');return m?m.innerText:''})()", raw -> {
            String text = "";
            try {
                Object v = new org.json.JSONTokener(raw == null ? "\"\"" : raw).nextValue();
                text = v instanceof String ? (String) v : "";
            } catch (Exception ignored) {
            }
            if (text.trim().isEmpty()) {
                return;
            }
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, articleTitle)
                    .putExtra(android.content.Intent.EXTRA_TEXT, text);
            try {
                getContext().startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) {
            }
        });
    }

    /** Draws the whole reading on a soft rounded card over a gradient and saves it as a PNG. */
    private void saveAsImage() {
        if (readerWeb == null || readerWeb.getWidth() <= 0) {
            return;
        }
        // The page skips drawing far-away blocks; force everything to render for the capture.
        readerWeb.evaluateJavascript("document.documentElement.classList.add('shot')", null);
        postDelayed(() -> {
            if (readerWeb == null) {
                return;
            }
            // Height up to the end of the text, not the screen: no empty band at the bottom.
            readerWeb.evaluateJavascript("(function(){var e=document.querySelector('.end');return e?Math.ceil(e.getBoundingClientRect().top+scrollY+4):0;})()", v -> {
                int css = 0;
                try {
                    css = (int) Double.parseDouble(v);
                } catch (RuntimeException ignored) {
                }
                drawImage(css);
                if (readerWeb != null) {
                    readerWeb.evaluateJavascript("document.documentElement.classList.remove('shot')", null);
                }
            });
        }, 450L);
    }

    private void drawImage(int contentCss) {
        if (readerWeb == null) {
            return;
        }
        Context context = getContext();
        int w = readerWeb.getWidth();
        int full = Math.max(readerWeb.getHeight(), (int) (readerWeb.getContentHeight() * context.getResources().getDisplayMetrics().density));
        int own = contentCss > 0 ? Math.round(contentCss * context.getResources().getDisplayMetrics().density) : full;
        int h = Math.max(dp(80), Math.min(Math.min(full, own), 14000));
        try {
            // Only the reading, as it is on screen: theme background, text and photos, no frame or site name.
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(Color.parseColor(colors(theme())[0]));
            readerWeb.draw(c);
            Screenshots.IO.execute(() -> {
                Uri saved;
                try {
                    saved = Screenshots.save(context, out, imageName());
                } finally {
                    out.recycle();
                }
                post(() -> Notice.show(context, saved == null ? "Failed to save" : "Image saved to Pictures/lune"));
            });
        } catch (RuntimeException | OutOfMemoryError e) {
            Notice.show(context, "Article too large for an image");
        }
    }

    /** E.g.: g1_07h12_13-12-2026, with Brasília time. */
    private String imageName() {
        String host = bylineParts()[0].toLowerCase(java.util.Locale.ROOT).replaceFirst("^(www|m|mobile|amp)\\.", "");
        String site = host.contains(".") ? host.substring(0, host.indexOf('.')) : host;
        site = site.replaceAll("[^a-z0-9-]", "");
        if (site.isEmpty()) {
            site = "reader";
        }
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("HH'h'mm_dd-MM-yyyy", java.util.Locale.US);
        when.setTimeZone(java.util.TimeZone.getTimeZone("America/Sao_Paulo"));
        return site + "_" + when.format(new java.util.Date());
    }

    /** Assembles the hidden article, so tapping the dot just shows the panel. */
    /** Site, author and date, in that order; whatever is missing stays empty. */
    private String[] bylineParts() {
        if (bylineCache != null && articleByline.equals(bylineCacheFor)) {
            return bylineCache;
        }
        String[] p = articleByline.split("\n", 3);
        bylineCache = new String[]{p[0], p.length > 1 ? p[1] : "", p.length > 2 ? p[2] : ""};
        bylineCacheFor = articleByline;
        return bylineCache;
    }

    private String[] bylineCache;
    private String bylineCacheFor = "";

    void prepare(String title, String byline, String bodyHtml) {
        if (isShowing()) {
            return;
        }
        articleTitle = title == null ? "" : title;
        articleByline = byline == null ? "" : byline;
        articleHtml = bodyHtml == null ? "" : bodyHtml;
        renderHtml();
    }

    /** Link tapped in the reading: the panel stays open, pulsing, until the next article arrives. */
    void loading() {
        warm();
        refreshQueue();
        articleTitle = "";
        articleHtml = "";
        paintCard();
        String[] t = colors(theme());
        String doc = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>"
                + "html,body{margin:0;height:100%;background:" + t[0] + ";}"
                + "body{display:flex;align-items:center;justify-content:center;}"
                + "i{width:10px;height:10px;border-radius:5px;background:" + t[3] + ";margin:0 5px;animation:p 1s ease-in-out infinite;}"
                + "i:nth-child(2){animation-delay:.15s}i:nth-child(3){animation-delay:.3s}"
                + "@keyframes p{0%,100%{opacity:.25;transform:scale(.8)}50%{opacity:1;transform:scale(1)}}"
                + "</style></head><body><i></i><i></i><i></i></body></html>";
        readerWeb.loadDataWithBaseURL(null, doc, "text/html", "utf-8", null);
        if (!isShowing()) {
            reveal();
        }
    }

    /** Creates the WebView before the first tap, so the reader opens without a hitch. */
    void warm() {
        if (readerWeb == null) {
            createWeb();
        }
    }

    void show(String title, String byline, String bodyHtml) {
        // The same article again: just reopens, and the text continues where it left off.
        // The site changes parts of the page on its own (ads, photos), so it compares only title and site.
        boolean same = readerWeb != null && !articleTitle.isEmpty() && articleTitle.equals(title == null ? "" : title)
                && articleByline.equals(byline == null ? "" : byline);
        if (same) {
            reveal();
            return;
        }
        this.articleTitle = title == null ? "" : title;
        this.articleByline = byline == null ? "" : byline;
        this.articleHtml = bodyHtml == null ? "" : bodyHtml;
        renderHtml();
        reveal();
    }

    boolean reopen() {
        if (readerWeb == null || articleTitle.isEmpty()) {
            return false;
        }
        reveal();
        return true;
    }

    private void reveal() {
        refreshQueue();
        setKeepScreenOn(Store.readerAwake(getContext()));
        setVisibility(VISIBLE);
        setAlpha(0f);
        card.setTranslationY(dp(70));
        animate().alpha(1f).setDuration(110L).setInterpolator(Palette.EASE_OUT).withLayer().start();
        card.animate().translationY(0f).setDuration(150L).setInterpolator(Palette.EASE_OUT).withLayer().start();
    }

    void hide() {
        setKeepScreenOn(false);
        card.animate().translationY(dp(70)).setDuration(110L).setInterpolator(Palette.EASE_OUT).withLayer().start();
        animate().alpha(0f).setDuration(110L).setInterpolator(Palette.EASE_OUT).withLayer()
                .withEndAction(() -> {
                    setVisibility(GONE);
                    listener.onClose();
                }).start();
    }

    /** Releases the reader's WebView when the panel closes. */
    void release() {
        WebView w = readerWeb;
        if (w == null) {
            return;
        }
        readerWeb = null;
        try {
            card.removeView(w);
        } catch (RuntimeException ignored) {
        }
        try {
            w.stopLoading();
            w.clearHistory();
        } catch (RuntimeException ignored) {
        }
        try {
            w.destroy();
        } catch (RuntimeException ignored) {
        }
    }

    boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    private int theme() {
        return Math.max(0, Math.min(THEME_COUNT - 1, Store.readerTheme(getContext())));
    }

    /** Paints the native pieces that sit around the page with the page's own colors. */
    private void paintCard() {
        String[] t = colors(theme());
        int paper = Color.parseColor(t[0]), ink = Color.parseColor(t[1]), link = Color.parseColor(t[3]);
        card.setBackground(Palette.roundRect(paper, Palette.alpha(ink, 0x1A), Math.max(1, dp(1)), dp(26)));
        queueChip.setBackground(Palette.roundRect(Palette.alpha(paper, 0xEB), Palette.alpha(ink, 0x29), Math.max(1, dp(1)), dp(14)));
        queueCount.setTextColor(link);
        queueArrow.setColor(link);
    }

    private static String hex(int c) {
        return String.format("#%06X", 0xFFFFFF & c);
    }

    /** Prefix (CSS/head up to the article) and suffix (end + JS) of the reader HTML are cached per configuration. */
    private static String htmlPrefixKey = "", htmlPrefix = "";
    private static String htmlTailKey = "", htmlTail = "";

    private void renderHtml() {
        paintCard();
        int fontPx = Store.readerFontSize(getContext());
        // "Match app" depends on the app theme, so its resolved colors are part of the key.
        String match = vars(colors(MATCH_APP));
        String[] by = bylineParts();
        String prefixKey = theme() + "|" + fontPx + "|" + Store.readerSans(getContext()) + "|" + match;
        if (!prefixKey.equals(htmlPrefixKey)) {
            htmlPrefixKey = prefixKey;
            StringBuilder vars = new StringBuilder();
            for (int i = 0; i < THEME_COUNT; i++) {
                vars.append("html.t").append(i).append("{").append(i == MATCH_APP ? match : vars(colors(i))).append("}");
            }
            htmlPrefix = "<!doctype html><html lang='pt' class='t" + theme() + "'><head>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>"
                + "<style>" + vars
                + "html{-webkit-text-size-adjust:100%;background:var(--bg);font-size:" + fontPx + "px;}"
                + "html.fade,html.fade *{transition:background-color .3s,color .3s,border-color .3s;}"
                + "body{margin:0;padding:8px 22px 48px;-webkit-tap-highlight-color:transparent;touch-action:pan-y;}"
                + typeCss(Store.readerSans(getContext()))
                + "main{transform-origin:50% 0;}"
                + "::selection{background:color-mix(in srgb,var(--link) 30%,transparent);}"
                + "h1{cursor:pointer;}h3{hyphens:auto;-webkit-hyphens:auto;}"
                + ".host{cursor:pointer;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;}"
                // Photos run to the edges of the panel.
                + "figure{margin-left:-22px;margin-right:-22px;}figcaption{margin-left:22px;margin-right:22px;}"
                // What is far from the screen is not drawn until it gets close.
                + "main>p,main>figure,main>ul,main>ol,main>blockquote,main>h3{content-visibility:auto;contain-intrinsic-size:auto 160px;}"
                + "html.shot main>*{content-visibility:visible!important;}html.shot .grip,html.shot #tr{display:none;}html.shot .end{visibility:hidden;}html.shot #op{display:none;}"
                + "#tr{flex:none;margin-left:10px;padding:3px 10px;border-radius:99px;font-size:12px;font-weight:600;line-height:1.4;color:var(--fg);"
                + "border:1px solid color-mix(in srgb,var(--fg) 22%,transparent);opacity:.85;}"
                + "#tr.on{opacity:1;color:var(--bg);background:linear-gradient(120deg,var(--link),color-mix(in srgb,var(--link) 55%,var(--fg)));border-color:transparent;}"
                + "#op{flex:none;display:flex;margin:0 -8px 0 4px;padding:10px 8px;}"
                // The end of the text: a small crescent moon.
                + ".end{width:12px;height:12px;border-radius:50%;box-shadow:inset 3.5px -1.5px 0 0 var(--link);margin:2.4rem auto 0;}"
                + ".toast{" + SANS + "position:fixed;left:50%;bottom:26px;transform:translate(-50%,12px);opacity:0;"
                + "padding:7px 15px;border-radius:99px;font-size:12px;font-weight:500;white-space:nowrap;color:var(--fg);"
                + "background:color-mix(in srgb,var(--fg) 7%,var(--bg));border:" + HAIRLINE + ";"
                + "pointer-events:none;transition:opacity .2s,transform .2s;}"
                + ".toast.on{opacity:1;transform:translate(-50%,0);}"
                + "#bar{position:fixed;top:0;left:0;right:0;height:2px;background:var(--link);transform-origin:0 0;"
                + "transform:scaleX(0);will-change:transform;z-index:9;}"
                + TOC_CSS
                + "</style></head><body><main>";
        }
        boolean auto = autoTranslate;
        boolean pinch = Store.readerPinch(getContext());
        boolean progress = Store.readerProgress(getContext());
        String tailKey = THEME_NAMES_JS + "|" + fontPx + "|" + auto + "|" + pinch + "|" + progress;
        if (!tailKey.equals(htmlTailKey)) {
            htmlTailKey = tailKey;
            htmlTail = "<div class='end'></div>"
                + "</main><div class='toast' id='toast'></div>"
                + (progress ? "<div id='bar'></div>" : "")
                + "<script>(function(){"
                + "var tb=document.getElementById('tr'),items=[].slice.call(document.querySelectorAll('main h1,main p,main h3,main blockquote,main li,main figcaption,.meta')),nodes=[],got=new Set();"
                + "items.forEach(function(e){var w=document.createTreeWalker(e,NodeFilter.SHOW_TEXT),n;while((n=w.nextNode())){if(n.nodeValue.trim()&&!got.has(n)){got.add(n);nodes.push(n);}}});"
                + "var orig=nodes.map(function(n){return n.nodeValue;}),plain=orig.map(function(v){return v.trim();}),shown=false,busy=false;"
                + "var sample=plain.join(' ').toLowerCase().slice(0,4000),en=(sample.match(/\\b(the|and|of|to|is|that|with|for|was|on)\\b/g)||[]).length,pt=(sample.match(/\\b(de|que|e|o|a|do|da|em|para|com|não|uma|os)\\b/g)||[]).length,goal=en>pt?'pt':'en';"
                + "tb.textContent='文';"
                + "tb.addEventListener('click',function(ev){ev.stopPropagation();if(busy)return;"
                + "if(shown){nodes.forEach(function(n,i){n.nodeValue=orig[i];});shown=false;tb.classList.remove('on');Reader.auto(false);return;}"
                + "busy=true;Reader.auto(true);tb.style.opacity='.3';Reader.translate(JSON.stringify(plain),goal);});"
                + "window.__trDone=function(json){busy=false;tb.style.opacity='';if(!json){say('No connection');return;}"
                + "var r=JSON.parse(json);nodes.forEach(function(n,i){if(r[i]){var o=orig[i];n.nodeValue=o.match(/^\\s*/)[0]+r[i]+o.match(/\\s*$/)[0];}});shown=true;tb.classList.add('on');};"
                + "var op=document.getElementById('op');if(op)op.addEventListener('click',function(ev){ev.stopPropagation();Reader.openPage();});var hs=document.getElementById('host'),lp=0,lt=0;if(hs){hs.addEventListener('touchstart',function(){lp=0;clearTimeout(lt);lt=setTimeout(function(){lp=1;Reader.save();},500);},{passive:true});['touchend','touchmove','touchcancel'].forEach(function(n){hs.addEventListener(n,function(){clearTimeout(lt);},{passive:true});});hs.addEventListener('contextmenu',function(ev){ev.preventDefault();});hs.addEventListener('click',function(ev){if(lp){lp=0;return;}Reader.menu(ev.clientX*devicePixelRatio,ev.clientY*devicePixelRatio);});}"
                + "var H=document.documentElement,N=" + THEME_NAMES_JS + ",size=" + fontPx + ",toast=document.getElementById('toast'),tt=0;"
                + "function say(m){toast.textContent=m;toast.classList.add('on');clearTimeout(tt);tt=setTimeout(function(){toast.classList.remove('on');},900);}"
                + "document.getElementById('t').addEventListener('click',function(){"
                + "var t=(+(H.className.match(/t(\\d)/)||[0,0])[1]+1)%N.length;H.className='fade t'+t;setTimeout(function(){H.classList.remove('fade');},350);Reader.theme(t);say(N[t]);});"
                // Progress: only on the next frame, never inside the scroll event.
                + "var bar=document.getElementById('bar'),pend=0;function prog(){pend=0;var m=document.documentElement.scrollHeight-innerHeight;"
                + "bar.style.transform='scaleX('+(m>0?Math.min(1,scrollY/m):1)+')';}"
                + "if(bar){addEventListener('scroll',function(){if(!pend)pend=requestAnimationFrame(prog);},{passive:true});prog();}"
                // Pinch: changes the font size, keeping the same passage on screen.
                + "var moved=false,done=false,endT=0;addEventListener('touchmove',function(){moved=true;},{passive:true});"
                + "addEventListener('scroll',function(){if(!moved||done||!Reader.queued())return;clearTimeout(endT);"
                + "if(innerHeight+scrollY>=document.documentElement.scrollHeight-6){endT=setTimeout(function(){if(done||innerHeight+scrollY<document.documentElement.scrollHeight-6)return;done=true;say('Next news…');setTimeout(function(){Reader.end();},500);},900);}},{passive:true});"
                + "window.__auto=" + autoTranslate + ";"
                + "window.__pinch=" + pinch + ";window.__size=function(p){size=p;};"
                + "var d0=0,s0=0,y0=0;function dist(e){var a=e.touches[0],b=e.touches[1];return Math.hypot(a.clientX-b.clientX,a.clientY-b.clientY);}"
                + "addEventListener('touchstart',function(e){if(window.__pinch&&e.touches.length===2){d0=dist(e);s0=size;want=size;y0=scrollY/(document.body.scrollHeight||1);}},{passive:true});"
                // All passive: scrolling never waits for the script. The browser zoom is already off.
// During the pinch only the text's image stretches (cheap); the font actually changes once, on release.
                + "var want=0,raf=0,M=document.querySelector('main');function apply(){raf=0;"
                + "M.style.transformOrigin='50% '+(scrollY+innerHeight/2)+'px';M.style.transform='scale('+(want/s0)+')';say(want+'');}"
                + "addEventListener('touchmove',function(e){if(e.touches.length!==2||!d0)return;"
                + "want=Math.round(Math.max(6,Math.min(20,s0*dist(e)/d0)));if(!raf)raf=requestAnimationFrame(apply);},{passive:true});"
                + "addEventListener('touchend',function(e){if(!d0||e.touches.length>=2)return;d0=0;if(raf){cancelAnimationFrame(raf);raf=0;}"
                + "M.style.transform='';if(want&&want!==size){size=want;H.style.fontSize=size+'px';scrollTo(0,y0*document.body.scrollHeight);Reader.font(size);}},{passive:true});"
                + "setTimeout(function(){if(window.__auto&&goal==='pt'&&!shown&&!busy)tb.click();},80);"
                + "})();" + TOC_JS + "</script>"
                + "</body></html>";
        }
        String doc = htmlPrefix
                + (articleByline.isEmpty() ? "" : "<div class='host' id='host'>" + source(by) + "<span id='tr'></span><span id='op' aria-label='Open page'><svg viewBox='0 0 24 24' width='14' height='14' fill='none' stroke='currentColor' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'><path d='M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5'/></svg></span></div>")
                + "<h1 id='t'>" + esc(articleTitle) + "</h1>"
                + (by[1].isEmpty() ? "" : "<div class='meta'>" + esc(by[1]) + "</div>")
                + articleHtml
                + htmlTail;
        if (readerWeb == null) {
            createWeb();
        }
        readerWeb.loadDataWithBaseURL(null, doc, "text/html", "utf-8", null);
    }

    /** Site and date of the running head. */
    private static String source(String[] by) {
        return "<span class='src'><b>" + esc(by[0]) + "</b>" + (by[2].isEmpty() ? "" : " · " + esc(by[2])) + "</span>";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private int dp(int v) {
        return Palette.dp(getContext(), v);
    }
}
