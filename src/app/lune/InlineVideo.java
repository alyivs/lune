package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

/** A video that plays inside the thumbnail itself. It's a WebView so the site sees the same session and the same browser as the tab. */
final class InlineVideo extends WebView {
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    static final int WAIT = 0;
    static final int SHOWN = 1;
    static final int BAD = 2;

    interface Listener {
        void state(int state);

        void time(float at, float length);
    }

    /** Only code from the app itself, and only the video: wait, bar and time are drawn by the grid. n identifies each request, so delayed notices don't count. */
    private static final String PAGE = """
<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<style>*{margin:0}html,body{height:100%;background:transparent;overflow:hidden}#v{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}.near{display:none}</style>
<body><video id="v" loop muted playsinline preload="auto"></video>
<script>
var v=document.getElementById('v'),now='',n=0,on=false,want=null,close={},vis=true,timer=0;
function tell(s){if(on)Host.state(n,s);}
function play(){var p=v.play();if(p)p.catch(function(){});}
function load(u){if(now!==u){now=u;v.src=u;v.load();}}
function shown(){if(v.requestVideoFrameCallback)v.requestVideoFrameCallback(function(){tell(1);});else tell(1);}
function tick(){timer=0;if(!(on&&vis))return;if(v.duration>0&&isFinite(v.duration))Host.time(n,v.currentTime,v.duration);timer=setTimeout(tick,120);}
function tickOn(){if(!timer&&on&&vis)timer=setTimeout(tick,120);}
function start(u,id,loud){n=id;on=true;v.muted=!loud;load(u);if(v.error){tell(2);return;}shown();play();tickOn();}
function reset(){on=false;want=null;if(timer){clearTimeout(timer);timer=0;}v.pause();now='';v.removeAttribute('src');v.load();}
function sound(loud){v.muted=!loud;}
function hide(){vis=false;if(timer){clearTimeout(timer);timer=0;}v.pause();}
function resume(){vis=true;if(on&&!v.error&&v.paused)play();if(on&&v.duration>0&&isFinite(v.duration))Host.time(n,v.currentTime,v.duration);tickOn();}
function bad(){tell(2);}
// One jump at a time: the ones in the middle of the drag are dropped, and the last one always counts.
function seek(x){if(!(v.duration>0))return;if(v.seeking){want=x;return;}want=null;v.currentTime=Math.min(x*v.duration,v.duration-.05);}
v.onseeked=function(){if(want!==null)seek(want);else tell(1);};
v.onwaiting=function(){tell(0);};
v.onplaying=shown;
v.onerror=function(){if(now)tell(2);};
// The videos in view have their start read before the tap.
function near(list){
  for(var u in close)if(list.indexOf(u)<0){close[u].removeAttribute('src');close[u].load();close[u].remove();delete close[u];}
  list.forEach(function(u){if(close[u])return;var e=document.createElement('video');e.className='near';e.muted=true;e.preload='metadata';e.src=u;document.body.appendChild(e);close[u]=e;});
}
</script>
""";

    private final Listener listener;
    private int run;
    private boolean loaded;
    private volatile boolean destroyed;
    /** Messages that arrived before the page opened. */
    private final StringBuilder pending = new StringBuilder();

    /** gone: the WebView process died and this piece needs to be replaced. */
    InlineVideo(Context context, String page, String userAgent, boolean incognito, Listener listener, Runnable gone) {
        super(context);
        this.listener = listener;
        if (incognito) {
            // Must come before any other use.
            Incognito.attach(this);
        }
        setBackgroundColor(0);
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        setFocusable(false);
        setKeepScreenOn(true);
        WebSettings s = getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        Shield.hideApp(s);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        Identity.apply(s, !userAgent.contains("Mobile"));
        setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                // The default is a gray frame.
                return POSTER;
            }
        });
        setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                loaded = true;
                tell(pending.toString());
                pending.setLength(0);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Without this the whole app would close with it.
                gone.run();
                return true;
            }
        });
        addJavascriptInterface(new Host(), "Host");
        // With the page's address, the site gets the request as if it came from the tab itself.
        loadDataWithBaseURL(page, PAGE, "text/html", "utf-8", null);
    }

    /** The same 1×1 transparent poster for every piece instead of a new bitmap per media load. */
    private static final Bitmap POSTER = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);

    /** Starts loading without tapping. */
    void warm(String url) {
        send("load(" + JSONObject.quote(url) + ")");
    }

    void near(java.util.List<String> urls) {
        send("near(" + new org.json.JSONArray(urls) + ")");
    }

    void play(String url, boolean loud) {
        send("start(" + JSONObject.quote(url) + "," + ++run + "," + loud + ")");
    }

    /** Drops the video, but stays ready for the next one. */
    void reset() {
        run++;
        send("reset()");
    }

    void sound(boolean on) {
        send("sound(" + on + ")");
    }

    void seek(float part) {
        send("seek(" + part + ")");
    }

    private final class Host {
        @android.webkit.JavascriptInterface
        public void state(int id, int state) {
            if (destroyed) {
                return;
            }
            post(() -> {
                if (id == run && !destroyed) {
                    listener.state(state);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void time(int id, float at, float length) {
            if (destroyed) {
                return;
            }
            post(() -> {
                if (id == run && !destroyed) {
                    listener.time(at, length);
                }
            });
        }
    }

    private void send(String script) {
        if (loaded) {
            tell(script);
        } else {
            pending.append(script).append(';');
        }
    }

    private void tell(String script) {
        if (!destroyed) {
            evaluateJavascript(script, null);
        }
    }

    @Override
    public void destroy() {
        destroyed = true;
        super.destroy();
    }

    /** The touch belongs to the thumbnail: marking, scrolling and switching pages stay the same while the video plays. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        return false;
    }

    /** Out of the window, the notice waits in the main thread's queue, not the piece's. */
    @Override
    public boolean post(Runnable action) {
        return MAIN.post(action);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (loaded) {
            // Off screen it doesn't keep playing.
            tell(visibility == View.VISIBLE ? "resume()" : "hide()");
        }
    }
}
