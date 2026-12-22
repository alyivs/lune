package app.lune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.Locale;

/**
 * Fullscreen player on top of the page's video, with the gestures of the file manager's player.
 * When the video is in an iframe from another site, the browser can't reach the video: only brightness and volume remain.
 */
@SuppressLint("ViewConstructor")
final class PlayerOverlay extends FrameLayout {
    static final String JS = """
(function(){
if(window.__neonPlayer)return;
var v=null,want=0,marked=[],ctl=false;
var A='data-nbp';
var CSS='html['+A+'],html['+A+'] body{background:#000!important}'
+'html['+A+'] *{visibility:hidden!important}'
+'html['+A+'] video['+A+'="v"],video['+A+'="v"]{visibility:visible!important;position:fixed!important;inset:0!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;margin:0!important;padding:0!important;transform:none!important;object-fit:contain!important;z-index:2147483647!important;background:#000!important;opacity:1!important}'
+'html['+A+'] ['+A+'="a"],['+A+'="a"]{transform:none!important;filter:none!important;backdrop-filter:none!important;perspective:none!important;contain:none!important;content-visibility:visible!important;will-change:auto!important;overflow:visible!important;opacity:1!important;clip-path:none!important}'
+'html['+A+'] .ytp-caption-window-container,html['+A+'] .ytp-caption-window-container *,html['+A+'] .vjs-text-track-display,html['+A+'] .vjs-text-track-display *{visibility:visible!important;z-index:2147483647!important}';
function full(){return document.fullscreenElement||document.webkitFullscreenElement;}
function collect(root,out){
  root.querySelectorAll('video').forEach(function(x){out.push(x);});
  if(!out.length)root.querySelectorAll('*').forEach(function(x){if(x.shadowRoot)collect(x.shadowRoot,out);});
  return out;
}
function area(x){var r=x.getBoundingClientRect();return Math.max(0,r.width)*Math.max(0,r.height);}
function pick(){
  var f=full();
  if(f&&f.tagName==='VIDEO')return f;
  if(f&&f.tagName==='IFRAME')return null;
  var l=f?collect(f,f.shadowRoot?collect(f.shadowRoot,[]):[]):collect(document,[]);
  if(f&&!l.length)return null;
  l=l.filter(function(x){return x.readyState>0||x.currentSrc||x.src;});
  l.sort(function(a,b){var p=(a.paused?1:0)-(b.paused?1:0);return p||area(b)-area(a);});
  return l[0]||null;
}
function sheet(root){
  if(root.querySelector('style[data-nbps]'))return;
  var s=document.createElement('style');s.setAttribute('data-nbps','');s.textContent=CSS;(root.head||root).appendChild(s);
}
function keep(){if(v&&want&&v.playbackRate!==want)v.playbackRate=want;}
function on(){
  off();v=pick();if(!v)return 0;
  sheet(document);sheet(v.getRootNode());
  var p=v.parentNode;
  while(p&&p!==document.documentElement&&p!==document){
    if(p.nodeType===11){p=p.host;sheet(p.getRootNode());continue;}
    p.setAttribute(A,'a');marked.push(p);p=p.parentNode;
  }
  v.setAttribute(A,'v');marked.push(v);
  ctl=v.controls;v.controls=false;
  document.documentElement.setAttribute(A,'');
  v.addEventListener('ratechange',keep);
  return 1;
}
function off(){
  if(v){v.removeEventListener('ratechange',keep);v.controls=ctl;}
  marked.forEach(function(e){e.removeAttribute(A);});marked=[];
  document.documentElement.removeAttribute(A);v=null;want=0;
}
window.__neonPlayer={on:on,off:off,
has:function(){return pick()?1:0;},
state:function(){
  if(!v)return null;
  if(!v.isConnected&&!on())return null;
  var b=0;for(var i=0;i<v.buffered.length;i++)if(v.buffered.start(i)<=v.currentTime+1)b=Math.max(b,v.buffered.end(i));
  return [v.currentTime,isFinite(v.duration)?v.duration:-1,b,v.paused?1:0,v.playbackRate,v.videoWidth,v.videoHeight,v.readyState];
},
toggle:function(){if(v){if(v.paused){var r=v.play();if(r&&r.catch)r.catch(function(){});}else v.pause();}},
seek:function(t){if(v){v.currentTime=Math.max(0,isFinite(v.duration)?Math.min(t,v.duration-0.1):t);}},
rate:function(r){if(v){want=r;v.playbackRate=r;}},
enter:function(){
  var x=pick();if(!x)return 0;
  var d=document.createElement('div');
  d.style.cssText='position:fixed;inset:0;z-index:2147483647;background:transparent';
  d.addEventListener('click',function(e){e.preventDefault();e.stopPropagation();d.remove();(x.requestFullscreen||x.webkitRequestFullscreen).call(x);},true);
  document.documentElement.appendChild(d);setTimeout(function(){d.remove();},1500);
  return 1;
}};
})();
""";

    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f};
    private static final int SKIP_S = 10;

    private final Activity activity;
    private final WebView page;
    private final Runnable exit;
    private final AudioManager audio;

    private final View gestureLayer;
    private final LinearLayout topBar;
    private final LinearLayout center;
    private final LinearLayout bottomBar;
    private final BrowserIcon play;
    private final TextView elapsed;
    private final TextView length;
    private final Seek seek;
    private final TextView speedPill;
    private final HorizontalScrollView speedRow;
    private final LinearLayout speeds;
    private final Hud hud;
    private final TextView badge;
    private final BrowserIcon unlock;

    private boolean controllable;
    private boolean released;
    private boolean controlsOn;
    private boolean locked;
    private boolean oriented;
    private boolean userSeeking;
    private boolean paused;
    private boolean pausedShown;
    private float rate = 1f;
    private boolean rateStyled;
    private int shownProgress = -1;
    private int shownSecondary = -1;
    private long shownSec = Long.MIN_VALUE;
    private double shownDuration = Double.NaN;
    private boolean durationStyled;

    private int mode;
    private float volumeLevel = -1f;
    private double swipeBase;
    private double swipeTarget;
    private int tapTotal;
    private boolean boosting;
    private boolean boostChanged;
    private float boostStartY;
    private float boostRate;
    private float downX;
    private float downY;
    private float lastY;

    private final Runnable hideControls = () -> showControls(false);
    private final Runnable hideHud = () -> fade(hudView(), false);
    private final Runnable hideBadge = () -> fade(badgeView(), false);
    private final Runnable hideUnlock = () -> fade(unlockView(), false);
    private final Runnable endTapSeek = () -> tapTotal = 0;
    private final Runnable poll = this::pollState;
    private final ValueCallback<String> stateCb = this::pollReply;

    private double time;
    private double duration = -1;

    PlayerOverlay(Activity activity, WebView page, View video, String title, Runnable exit) {
        super(activity);
        this.activity = activity;
        this.page = page;
        this.exit = exit;
        audio = activity.getSystemService(AudioManager.class);
        addView(video, fill());

        gestureLayer = new View(activity);
        gestureLayer.setVisibility(GONE);
        addView(gestureLayer, fill());

        topBar = new LinearLayout(activity);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(20), dp(14), dp(20), dp(34));
        topBar.setBackground(shade(GradientDrawable.Orientation.TOP_BOTTOM));
        topBar.addView(button(BrowserIcon.BACK, "Exit fullscreen", 42, exit));
        TextView name = label(title == null ? "" : title, 15);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameLp.setMargins(dp(8), 0, dp(12), 0);
        topBar.addView(name, nameLp);
        speedPill = label("1x", 14);
        speedPill.setGravity(Gravity.CENTER);
        speedPill.setContentDescription("Speed");
        speedPill.setPadding(dp(16), 0, dp(16), 0);
        speedPill.setOnClickListener(v -> toggleSpeeds());
        Palette.springy(speedPill);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        pillLp.rightMargin = dp(8);
        topBar.addView(speedPill, pillLp);
        topBar.addView(button(BrowserIcon.ROTATE, "Rotate the screen", 42, this::rotate));
        addView(topBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        center = new LinearLayout(activity);
        center.setGravity(Gravity.CENTER);
        center.addView(button(BrowserIcon.REWIND, "Back 10 seconds", 52, () -> jump(-SKIP_S)));
        play = button(BrowserIcon.PAUSE, "Play or pause", 74, this::togglePlay);
        GradientDrawable orb = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Palette.accent, Palette.glow});
        orb.setShape(GradientDrawable.OVAL);
        play.setBackground(Palette.ripple(orb, 0x55FFFFFF));
        play.setColor(Palette.contrastingText(Palette.accent));
        LinearLayout.LayoutParams playLp = (LinearLayout.LayoutParams) play.getLayoutParams();
        playLp.setMargins(dp(34), 0, dp(34), 0);
        center.addView(play);
        center.addView(button(BrowserIcon.FAST, "Forward 10 seconds", 52, () -> jump(SKIP_S)));
        addView(center, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        bottomBar = new LinearLayout(activity);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(20), dp(34), dp(20), dp(16));
        bottomBar.setBackground(shade(GradientDrawable.Orientation.BOTTOM_TOP));
        speeds = new LinearLayout(activity);
        speedRow = new HorizontalScrollView(activity);
        speedRow.setHorizontalScrollBarEnabled(false);
        speedRow.setVisibility(GONE);
        speedRow.addView(speeds);
        LinearLayout.LayoutParams speedLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        speedLp.gravity = Gravity.CENTER_HORIZONTAL;
        speedLp.bottomMargin = dp(8);
        bottomBar.addView(speedRow, speedLp);
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(button(BrowserIcon.LOCK, "Lock screen", 40, () -> setLocked(true)));
        elapsed = label("0:00", 13);
        elapsed.setPadding(dp(8), 0, 0, 0);
        line.addView(elapsed);
        seek = new Seek(activity);
        line.addView(seek, new LinearLayout.LayoutParams(0, dp(44), 1f));
        length = label("0:00", 13);
        line.addView(length);
        bottomBar.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(bottomBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        hud = new Hud(activity);
        hud.setVisibility(GONE);
        addView(hud, new LayoutParams(dp(82), dp(82), Gravity.CENTER));
        badge = label("", 15);
        badge.setPadding(dp(16), dp(8), dp(16), dp(8));
        badge.setBackground(Palette.roundRect(0xB0101018, 0, 0, dp(20)));
        badge.setVisibility(GONE);
        LayoutParams badgeLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        badgeLp.topMargin = dp(72);
        addView(badge, badgeLp);
        unlock = button(BrowserIcon.LOCK, "Unlock screen", 56, () -> setLocked(false));
        unlock.setColor(Palette.accent);
        unlock.setBackground(Palette.roundRect(0xB0101018, 0, 0, dp(28)));
        unlock.setVisibility(GONE);
        LayoutParams unlockLp = new LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL | Gravity.START);
        unlockLp.leftMargin = dp(28);
        addView(unlock, unlockLp);

        topBar.setVisibility(GONE);
        center.setVisibility(GONE);
        bottomBar.setVisibility(GONE);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    setText(elapsed, clock(progress / 1000.0));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                userSeeking = true;
                removeCallbacks(hideControls);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                seekTo(bar.getProgress() / 1000.0);
                userSeeking = false;
                keepControls();
            }
        });
        buildGestures();

        eval(JS, null);
        // The fullscreen element only appears to the page an instant after this notice.
        postDelayed(() -> {
            if (released) {
                return;
            }
            eval("window.__neonPlayer?__neonPlayer.on():0", r -> {
                if (released) {
                    return;
                }
                controllable = "1".equals(r);
                if (controllable) {
                    gestureLayer.setVisibility(VISIBLE);
                    showControls(true);
                }
            });
        }, 220L);
    }

    /** evaluateJavascript guarded: the page's WebView may be gone during a tab swap or activity teardown. */
    private void eval(String script, ValueCallback<String> callback) {
        try {
            page.evaluateJavascript(script, callback);
        } catch (RuntimeException ignored) {
        }
    }

    /** Restores the page, the brightness and the orientation to the app's setting. */
    void release() {
        if (released) {
            return;
        }
        released = true;
        removeCallbacks(poll);
        removeCallbacks(hideControls);
        removeCallbacks(hideHud);
        removeCallbacks(hideBadge);
        removeCallbacks(hideUnlock);
        removeCallbacks(endTapSeek);
        eval("window.__neonPlayer&&__neonPlayer.off()", null);
        WindowManager.LayoutParams lp = activity.getWindow().getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        activity.getWindow().setAttributes(lp);
        MainActivity.applyOrientation(activity);
    }

    // ---- Video state ----

    private void pollState() {
        removeCallbacks(poll);
        if (released) {
            return;
        }
        eval("window.__neonPlayer?__neonPlayer.state():null", stateCb);
    }

    /** Detached without release() (activity teardown): drop every queued callback instead of leaving them in the handler. */
    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(poll);
        removeCallbacks(hideControls);
        removeCallbacks(hideHud);
        removeCallbacks(hideBadge);
        removeCallbacks(hideUnlock);
        removeCallbacks(endTapSeek);
    }

    /** Player off screen (app in background): no state polling until the window is visible again. */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            removeCallbacks(poll);
        } else if (!released && controllable) {
            pollState();
        }
    }

    private void pollReply(String raw) {
        if (released) {
            return;
        }
        try {
            if (raw != null && raw.startsWith("[")) {
                apply(new JSONArray(raw));
            }
        } catch (JSONException ignored) {
        }
        if (getWindowVisibility() != VISIBLE) {
            // Hidden window: onWindowVisibilityChanged restarts polling when it comes back.
            return;
        }
        postDelayed(poll, controlsOn ? 300L : paused ? 1500L : 900L);
    }

    private void apply(JSONArray s) throws JSONException {
        duration = s.getDouble(1);
        boolean nowPaused = s.getInt(3) == 1;
        if (nowPaused != pausedShown) {
            pausedShown = nowPaused;
            play.setKind(nowPaused ? BrowserIcon.PLAY : BrowserIcon.PAUSE);
        }
        paused = nowPaused;
        if (!boosting) {
            float nextRate = (float) s.getDouble(4);
            if (!rateStyled || nextRate != rate) {
                rate = nextRate;
                rateStyled = true;
                styleSpeed(rate);
            }
        }
        if (!userSeeking && mode != 4) {
            time = s.getDouble(0);
            boolean durOk = duration > 0;
            if (seek.isEnabled() != durOk) {
                seek.setEnabled(durOk);
            }
            int max = durOk ? (int) (duration * 1000) : 1;
            if (seek.getMax() != max) {
                seek.setMax(max);
            }
            int prog = (int) (time * 1000);
            if (prog != shownProgress) {
                shownProgress = prog;
                seek.setProgress(prog);
            }
            int secProg = (int) (s.getDouble(2) * 1000);
            if (secProg != shownSecondary) {
                shownSecondary = secProg;
                seek.setSecondaryProgress(secProg);
            }
            long sec = (long) Math.floor(Math.max(0, time));
            if (sec != shownSec) {
                shownSec = sec;
                setText(elapsed, clock(time));
            }
            if (!durationStyled || duration != shownDuration) {
                durationStyled = true;
                shownDuration = duration;
                setText(length, duration > 0 ? clock(duration) : "live");
            }
        }
        int w = s.getInt(5);
        int h = s.getInt(6);
        if (!oriented && w > 0 && h > 0) {
            oriented = true;
            if (w > h * 1.05f) {
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
        }
    }

    private static void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }

    private void js(String call) {
        eval("window.__neonPlayer&&__neonPlayer." + call, null);
    }

    private void togglePlay() {
        paused = !paused;
        play.setKind(paused ? BrowserIcon.PLAY : BrowserIcon.PAUSE);
        js("toggle()");
        keepControls();
    }

    private void seekTo(double target) {
        time = Math.max(0, duration > 0 ? Math.min(target, duration) : target);
        js("seek(" + String.format(Locale.ROOT, "%.3f", time) + ")");
        shownProgress = (int) (time * 1000);
        seek.setProgress(shownProgress);
        shownSec = (long) Math.floor(Math.max(0, time));
        setText(elapsed, clock(time));
        // Only reads the time again after the video jumps, so the bar doesn't jump backwards.
        removeCallbacks(poll);
        postDelayed(poll, 500L);
    }

    private void jump(int seconds) {
        seekTo(time + seconds);
        keepControls();
    }

    private void setRate(float value) {
        rate = value;
        js("rate(" + value + ")");
        styleSpeed(value);
    }

    // ---- Gestures ----

    @SuppressLint("ClickableViewAccessibility")
    private void buildGestures() {
        GestureDetector detector = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!locked && tapTotal == 0) {
                    showControls(!controlsOn);
                }
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (locked) {
                    fade(unlock, true);
                    removeCallbacks(hideUnlock);
                    postDelayed(hideUnlock, 2200L);
                } else if (tapTotal != 0) {
                    sideTap(e);
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!locked && !sideTap(e)) {
                    togglePlay();
                    showHud(paused ? BrowserIcon.PAUSE : BrowserIcon.PLAY, -1f, Gravity.CENTER, 450L);
                }
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent first, MotionEvent now, float distanceX, float distanceY) {
                if (locked || boosting || first == null) {
                    return false;
                }
                drag(first.getX(), first.getY(), now.getX(), now.getY(), distanceY);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (locked || mode != 0) {
                    return;
                }
                boosting = true;
                boostChanged = false;
                boostStartY = e.getY();
                boostRate = 2f;
                js("rate(2)");
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showBadge(speedText(2f), 0L);
            }
        });
        gestureLayer.setOnTouchListener((v, e) -> {
            detector.onTouchEvent(e);
            int action = e.getActionMasked();
            if (boosting && action == MotionEvent.ACTION_MOVE) {
                int steps = (int) ((boostStartY - e.getY()) / dp(22));
                float value = Math.max(10, Math.min(30, 20 + steps)) / 10f;
                if (value != boostRate) {
                    boostChanged = true;
                    boostRate = value;
                    js("rate(" + value + ")");
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    showBadge(speedText(value), 0L);
                }
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                endTouch();
            }
            return true;
        });
    }

    private void endTouch() {
        if (boosting) {
            boosting = false;
            // Whoever adjusted the speed with a finger keeps it; whoever only held it goes back to the previous one.
            setRate(boostChanged ? boostRate : rate);
            postDelayed(hideBadge, boostChanged ? 1000L : 100L);
        }
        if (mode == 4) {
            seekTo(swipeTarget);
            postDelayed(hideBadge, 500L);
            keepControls();
        }
        mode = 0;
        volumeLevel = -1f;
    }

    private boolean sideTap(MotionEvent e) {
        float zone = e.getX() / Math.max(1, getWidth());
        int dir = zone < 1f / 3f ? -1 : zone > 2f / 3f ? 1 : 0;
        if (dir == 0) {
            return false;
        }
        if (tapTotal * dir < 0) {
            tapTotal = 0;
        }
        tapTotal += dir * SKIP_S;
        removeCallbacks(endTapSeek);
        postDelayed(endTapSeek, 700L);
        seekTo(time + dir * SKIP_S);
        showHud(dir < 0 ? BrowserIcon.REWIND : BrowserIcon.FAST, -1f, (dir < 0 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL, 700L);
        showBadge((dir < 0 ? "−" : "+") + Math.abs(tapTotal) + " s", 700L);
        return true;
    }

    /** mode: 1 brightness, 2 volume, 3 gesture already handled, 4 seek by dragging. */
    private void drag(float x0, float y0, float x, float y, float distanceY) {
        float dx = x - x0;
        float dy = y - y0;
        if (mode == 0) {
            if (Math.abs(dx) >= dp(16) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                if (!controllable || duration <= 0) {
                    return;
                }
                mode = 4;
                swipeBase = time;
                swipeTarget = time;
                showControls(true);
                removeCallbacks(hideControls);
            } else if (Math.abs(dy) < dp(12) || Math.abs(dy) < Math.abs(dx) * 1.2f) {
                return;
            } else {
                float zone = x0 / Math.max(1, getWidth());
                if (zone < 0.4f) {
                    mode = 1;
                } else if (zone > 0.6f) {
                    mode = 2;
                } else {
                    if (dy > dp(80)) {
                        mode = 3;
                        exit.run();
                    }
                    return;
                }
            }
        }
        if (mode == 4) {
            swipeTarget = Math.max(0, Math.min(duration, swipeBase + (int) (dx / dp(8))));
            seek.setProgress((int) (swipeTarget * 1000));
            String now = clock(swipeTarget);
            setText(elapsed, now);
            long delta = Math.round(swipeTarget - swipeBase);
            showBadge(now + "   " + (delta < 0 ? "−" : "+") + Math.abs(delta) + " s", 0L);
            return;
        }
        float delta = distanceY / Math.max(1, getHeight()) * 1.5f;
        if (mode == 1) {
            WindowManager.LayoutParams lp = activity.getWindow().getAttributes();
            float next = Math.max(0.01f, Math.min(1f, (lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness) + delta));
            lp.screenBrightness = next;
            activity.getWindow().setAttributes(lp);
            showHud(BrowserIcon.SUN, next, Gravity.START | Gravity.CENTER_VERTICAL, 900L);
        } else if (mode == 2) {
            int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int step = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (volumeLevel < 0f) {
                volumeLevel = step / (float) max;
            }
            volumeLevel = Math.max(0f, Math.min(1f, volumeLevel + delta));
            int next = Math.round(volumeLevel * max);
            if (next != step) {
                try {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                } catch (SecurityException ignored) {
                    // With Do Not Disturb on, Android may refuse.
                }
            }
            showHud(BrowserIcon.VOLUME, volumeLevel, Gravity.END | Gravity.CENTER_VERTICAL, 900L);
        }
    }

    /** Video in an iframe: taps go on to the site; only the vertical drag at the sides stays here. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (controllable) {
            return false;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            lastY = downY;
            mode = 0;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) {
            float zone = downX / Math.max(1, getWidth());
            float dy = Math.abs(e.getY() - downY);
            if ((zone < 0.4f || zone > 0.6f) && dy > dp(24) && dy > Math.abs(e.getX() - downX) * 2f) {
                lastY = e.getY();
                return true;
            }
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (controllable) {
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            drag(downX, downY, e.getX(), e.getY(), lastY - e.getY());
            lastY = e.getY();
        } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            endTouch();
        }
        return true;
    }

    // ---- Controls ----

    private void showControls(boolean on) {
        removeCallbacks(hideControls);
        controlsOn = on;
        fade(topBar, on);
        fade(center, on);
        fade(bottomBar, on);
        if (on) {
            keepControls();
            pollState();
        } else {
            speedRow.setVisibility(GONE);
        }
    }

    private void keepControls() {
        removeCallbacks(hideControls);
        postDelayed(hideControls, 3200L);
    }

    private void setLocked(boolean on) {
        locked = on;
        removeCallbacks(hideUnlock);
        if (on) {
            showControls(false);
            fade(unlock, true);
            postDelayed(hideUnlock, 1500L);
        } else {
            fade(unlock, false);
            showControls(true);
        }
    }

    private void toggleSpeeds() {
        boolean open = speedRow.getVisibility() != VISIBLE;
        speedRow.setVisibility(open ? VISIBLE : GONE);
        if (open) {
            buildSpeeds();
        }
        keepControls();
    }

    private void buildSpeeds() {
        speeds.removeAllViews();
        for (float s : SPEEDS) {
            boolean on = Math.abs(s - rate) < 0.01f;
            TextView chip = label(speedText(s), 14);
            chip.setGravity(Gravity.CENTER);
            chip.setTextColor(on ? Palette.contrastingText(Palette.accent) : 0xFFFFFFFF);
            chip.setBackground(Palette.roundRect(on ? Palette.accent : 0x33FFFFFF, 0, 0, dp(17)));
            chip.setOnClickListener(v -> {
                setRate(s);
                buildSpeeds();
                keepControls();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(34));
            lp.setMargins(dp(3), 0, dp(3), 0);
            speeds.addView(chip, lp);
        }
    }

    private void styleSpeed(float value) {
        boolean changed = Math.abs(value - 1f) > 0.01f;
        setText(speedPill, speedText(value));
        speedPill.setTextColor(changed ? Palette.contrastingText(Palette.accent) : 0xFFFFFFFF);
        speedPill.setBackground(Palette.roundRect(changed ? Palette.accent : 0x33FFFFFF, 0, 0, dp(18)));
    }

    private void rotate() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        activity.setRequestedOrientation(wide ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        keepControls();
    }

    private void showHud(int icon, float value, int gravity, long ms) {
        LayoutParams lp = (LayoutParams) hud.getLayoutParams();
        if (lp.gravity != gravity) {
            lp.gravity = gravity;
            lp.setMargins(dp(48), 0, dp(48), 0);
            hud.setLayoutParams(lp);
        }
        hud.show(icon, value);
        fade(hud, true);
        removeCallbacks(hideHud);
        postDelayed(hideHud, ms);
    }

    private void showBadge(String text, long ms) {
        setText(badge, text);
        fade(badge, true);
        removeCallbacks(hideBadge);
        if (ms > 0) {
            postDelayed(hideBadge, ms);
        }
    }

    // The Runnables are created before these screens exist.
    private View hudView() {
        return hud;
    }

    private View badgeView() {
        return badge;
    }

    private View unlockView() {
        return unlock;
    }

    private static void fade(View view, boolean on) {
        view.animate().cancel();
        if (on) {
            if (view.getVisibility() != VISIBLE) {
                view.setAlpha(0f);
                view.setVisibility(VISIBLE);
            }
            // Already fully shown (repeated calls during a drag): no new animation needed.
            if (view.getAlpha() < 1f) {
                view.animate().alpha(1f).setDuration(160L).withEndAction(null).start();
            }
        } else if (view.getVisibility() == VISIBLE) {
            view.animate().alpha(0f).setDuration(180L).withEndAction(() -> view.setVisibility(GONE)).start();
        }
    }

    private BrowserIcon button(int kind, String description, int size, Runnable run) {
        BrowserIcon icon = new BrowserIcon(activity, kind, 0xFFFFFFFF);
        icon.setContentDescription(description);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        icon.setOnClickListener(v -> run.run());
        Palette.springy(icon);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return icon;
    }

    private TextView label(String text, int sp) {
        return BrowserSheets.label(activity, text, sp, 0xFFFFFFFF, true);
    }

    private static GradientDrawable shade(GradientDrawable.Orientation from) {
        return new GradientDrawable(from, new int[]{0xC8000000, 0x70000000, 0x00000000});
    }

    private static String speedText(float value) {
        String s = String.format(Locale.ROOT, "%.2f", value);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end).replace('.', ',') + "x";
    }

    private static String clock(double seconds) {
        long s = Math.max(0, (long) seconds);
        StringBuilder b = new StringBuilder(8);
        if (s >= 3600) {
            b.append(s / 3600).append(':');
            long m = s / 60 % 60;
            if (m < 10) {
                b.append('0');
            }
            b.append(m).append(':');
        } else {
            b.append(s / 60).append(':');
        }
        long sec = s % 60;
        if (sec < 10) {
            b.append('0');
        }
        b.append(sec);
        return b.toString();
    }

    private static LayoutParams fill() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Palette.dp(activity, v);
    }

    /** Disc with an icon and level ring, like in the file manager's player. */
    private static final class Hud extends FrameLayout {
        private final BrowserIcon icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float density;
        private float value = -1f;

        Hud(Activity context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            setWillNotDraw(false);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xB8101018);
            setBackground(bg);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            icon = new BrowserIcon(context, BrowserIcon.SUN, 0xFFFFFFFF);
            int size = Math.round(38 * density);
            addView(icon, new LayoutParams(size, size, Gravity.CENTER));
        }

        void show(int kind, float level) {
            icon.setKind(kind);
            value = level;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (value < 0f) {
                return;
            }
            float pad = 5f * density;
            box.set(pad, pad, getWidth() - pad, getHeight() - pad);
            paint.setStrokeWidth(2.4f * density);
            paint.setColor(0x2EFFFFFF);
            canvas.drawOval(box, paint);
            float sweep = 360f * Math.max(0.01f, value);
            paint.setStrokeWidth(7f * density);
            paint.setColor(Palette.alpha(Palette.accent, 0x40));
            canvas.drawArc(box, -90f, sweep, false, paint);
            paint.setStrokeWidth(3f * density);
            paint.setColor(Palette.accent);
            canvas.drawArc(box, -90f, sweep, false, paint);
        }
    }

    private static final class Seek extends SeekBar {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        Seek(Activity context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            setThumb(null);
            setBackground(null);
            int pad = Math.round(14 * density);
            setPadding(pad, 0, pad, 0);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected synchronized void onDraw(Canvas canvas) {
            float left = getPaddingLeft();
            float width = getWidth() - left - getPaddingRight();
            float y = getHeight() / 2f;
            float max = Math.max(1, getMax());
            float at = left + width * getProgress() / max;
            float ahead = left + width * getSecondaryProgress() / max;
            line(canvas, left, left + width, y, 3.4f, 0x33FFFFFF);
            if (ahead > left) {
                line(canvas, left, ahead, y, 3.4f, 0x66FFFFFF);
            }
            if (at > left) {
                line(canvas, left, at, y, 8f, Palette.alpha(Palette.accent, 0x40));
                line(canvas, left, at, y, 3.6f, Palette.accent);
            }
            float grow = isPressed() ? 1.35f : 1f;
            paint.setColor(Palette.alpha(Palette.accent, 0x50));
            canvas.drawCircle(at, y, 10.5f * density * grow, paint);
            paint.setColor(Palette.accent);
            canvas.drawCircle(at, y, 6.4f * density * grow, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(at, y, 3f * density * grow, paint);
        }

        private void line(Canvas canvas, float from, float to, float y, float thickness, int color) {
            paint.setStrokeWidth(thickness * density);
            paint.setColor(color);
            canvas.drawLine(from, y, to, y, paint);
        }
    }
}
