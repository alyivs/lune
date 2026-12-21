package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.webkit.WebView;
import android.widget.FrameLayout;

/** Where the page lives: pull down to reload, drag from the left edge to go back and from the right edge to go forward. */
final class PullHost extends FrameLayout {
    interface Gate {
        /** The current tab accepts the gestures (it isn't the home screen, and the suggestions list isn't open). */
        boolean on();

        void reload();

        void back();

        void forward();

        boolean canBack();

        boolean canForward();
    }

    /** The page warns (via JS) that the touch started inside something that scrolls on its own. */
    static volatile boolean innerScroll;
    private static final int NONE = 0, PULL = 1, EDGE = 2;
    private final Gate gate;
    private final int slop;
    private final int edge;
    private final int maxPull;
    private final int trigger;
    /** Measurements in px saved in the constructor: they used to be recomputed (Ui.dp) on every frame of the gesture. */
    private final int radius;
    private final int shownY;
    private final int dragMax;
    private final int edgeGo;
    private final int topPad;
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int mode = NONE;
    private float downX, downY, pull, drag;
    private boolean atTop, fromLeft, spinning;
    private float spin;

    PullHost(Context c, Gate gate) {
        super(c);
        this.gate = gate;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        edge = Ui.dp(c, 26);
        maxPull = Ui.dp(c, 120);
        trigger = Ui.dp(c, 80);
        radius = Ui.dp(c, 18);
        shownY = Ui.dp(c, 56);
        dragMax = Ui.dp(c, 90);
        edgeGo = Ui.dp(c, 48);
        topPad = Ui.dp(c, 4);
        disc.setColor(Ui.BAR);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(Ui.dp(c, 3));
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Ui.HONEY);
        setClipChildren(false);
    }

    private WebView web() {
        View v = getChildCount() > 0 ? getChildAt(0) : null;
        return v instanceof WebView ? (WebView) v : null;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        WebView w = web();
        if (w == null || !gate.on() || spinning) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                atTop = w.getScrollY() == 0 && !w.canScrollVertically(-1);
                fromLeft = downX < edge;
                mode = NONE;
                innerScroll = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                boolean onEdge = downX < edge || downX > getWidth() - edge;
                if (onEdge && Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    boolean ok = fromLeft ? dx > 0 && gate.canBack() : dx < 0 && gate.canForward();
                    if (ok) {
                        mode = EDGE;
                        drag = 0;
                        return true;
                    }
                }
                if (atTop && !innerScroll && dy > slop * 2 && dy > Math.abs(dx) * 1.5f) {
                    mode = PULL;
                    pull = 0;
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        WebView w = web();
        if (w == null || mode == NONE) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (mode == PULL) {
                    float dy = Math.max(0, e.getY() - downY - slop * 2);
                    pull = Math.min(maxPull, dy * 0.5f);
                    w.setTranslationY(pull);
                } else {
                    float dx = Math.abs(e.getX() - downX) - slop * 2;
                    drag = Math.max(0, Math.min(dx * 0.6f, dragMax));
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode == PULL) {
                    boolean go = e.getActionMasked() == MotionEvent.ACTION_UP && pull * 1.6f >= trigger;
                    if (go) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                        gate.reload();
                        spinning = true;
                        w.animate().translationY(shownY).setDuration(110).start();
                        spin = 0;
                        postOnAnimation(spinner);
                        postDelayed(() -> {
                            spinning = false;
                            w.animate().translationY(0).setDuration(140).start();
                            pull = 0;
                            invalidate();
                        }, 450);
                    } else {
                        w.animate().translationY(0).setDuration(130).start();
                        pull = 0;
                    }
                } else if (mode == EDGE) {
                    boolean go = e.getActionMasked() == MotionEvent.ACTION_UP && drag >= edgeGo;
                    if (go) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                        if (fromLeft) {
                            gate.back();
                        } else {
                            gate.forward();
                        }
                    }
                    drag = 0;
                }
                mode = NONE;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private final Runnable spinner = new Runnable() {
        @Override
        public void run() {
            if (!spinning) {
                return;
            }
            spin += 9f;
            invalidate();
            postOnAnimation(this);
        }
    };

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        float r = radius;
        if (mode == PULL || spinning) {
            float shown = spinning ? shownY : pull;
            float p = Math.min(1f, pull * 1.6f / trigger);
            float cy = Math.max(r + topPad, shown / 2f);
            float cx = getWidth() / 2f;
            disc.setAlpha(255);
            c.drawCircle(cx, cy, r, disc);
            box.set(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f);
            arc.setColor(p >= 1f || spinning ? Ui.PINK : Ui.HONEY);
            c.drawArc(box, spinning ? spin : -90 + p * 90, spinning ? 240 : p * 300, false, arc);
        } else if (mode == EDGE && drag > 0) {
            float p = Math.min(1f, drag / edgeGo);
            float cx = fromLeft ? drag - r : getWidth() - drag + r;
            float cy = getHeight() / 2f;
            disc.setAlpha((int) (120 + 135 * p));
            c.drawCircle(cx, cy, r, disc);
            arc.setColor(p >= 1f ? Ui.PINK : Ui.HONEY);
            float d = fromLeft ? -1f : 1f;
            float tip = cx + d * r * 0.4f;
            float tail = cx - d * r * 0.4f;
            c.drawLine(tail, cy, tip, cy, arc);
            c.drawLine(tip, cy, tip - d * r * 0.35f, cy - r * 0.35f, arc);
            c.drawLine(tip, cy, tip - d * r * 0.35f, cy + r * 0.35f, arc);
        }
    }
}
