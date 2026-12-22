package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

/** Choices as moons on an orbit: they slide with the finger, and the one that reaches the middle grows and lights up. */
final class MoonDial extends View {
    private static final int[] PHASE = {1, 3, 5, 4, 2, 0};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final String[] names;
    private final java.util.function.IntConsumer chosen;
    private final float u = getResources().getDisplayMetrics().density;
    private final float step = 132 * u;
    private final RadialGradient glow;
    private float at;
    private int current;
    private float downX, downAt;
    private boolean dragging;
    private VelocityTracker speed;
    private ValueAnimator slide;

    MoonDial(Context c, String[] names, int start, java.util.function.IntConsumer chosen) {
        super(c);
        this.names = names;
        this.chosen = chosen;
        at = current = start;
        paint.setTextAlign(Paint.Align.CENTER);
        glow = new RadialGradient(0, 0, 61 * u, new int[]{Ui.a(Ui.HONEY, 0x70), Ui.a(Ui.HONEY, 0x20), Ui.a(Ui.HONEY, 0)},
                new float[]{0.5f, 0.75f, 1f}, Shader.TileMode.CLAMP);
        setContentDescription(names[start]);
    }

    private float x(float place) {
        return getWidth() / 2f + place * step;
    }

    /** The orbit is highest in the middle. */
    private float y(float place) {
        return (62 + 16 * place * place) * u;
    }

    @Override
    protected void onDraw(Canvas c) {
        paint.setShader(null);
        paint.setColorFilter(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(u);
        paint.setColor(Ui.a(Ui.TEXT, 0x30));
        float edge = getWidth() / 2f / step, last = -edge;
        for (int i = 1; i <= 32; i++) {
            float next = -edge + 2 * edge * i / 32f;
            c.drawLine(x(last), y(last), x(next), y(next), paint);
            last = next;
        }
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < names.length; i++) {
            float place = i - at, near = Math.max(0f, 1f - Math.abs(place)), cx = x(place), cy = y(place), r = (17 + 21 * near) * u;
            if (near > 0f) {
                c.save();
                c.translate(cx, cy);
                paint.setColor(0xFF000000);
                paint.setAlpha(Math.round(255 * near));
                paint.setShader(glow);
                c.drawCircle(0, 0, 61 * u, paint);
                paint.setShader(null);
                c.restore();
            }
            paint.setAlpha(255);
            boolean light = Ui.light();
            MoonDot.draw(c, paint, box, MoonDot.phase(getContext(), PHASE[i % PHASE.length], false), cx, cy, r,
                    light ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.42f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.13f),
                    MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, light ? 0.9f : 0.3f + 0.35f * near));
            paint.setTypeface(near > 0.5f ? Ui.serif() : android.graphics.Typeface.DEFAULT);
            paint.setTextSize((13 + 9 * near) * u);
            paint.setColor(MoonSky.mix(Ui.DIM, Ui.TEXT, near));
            c.drawText(names[i], cx, cy + r + (22 + 8 * near) * u, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (speed == null) {
            speed = VelocityTracker.obtain();
        }
        speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (slide != null) {
                    slide.cancel();
                }
                downX = e.getX();
                downAt = at;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getX() - downX) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                    downX = e.getX();
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    move(downAt - (e.getX() - downX) / step);
                }
                return true;
            case MotionEvent.ACTION_UP:
                speed.computeCurrentVelocity(1000);
                float v = speed.getXVelocity();
                if (dragging) {
                    go(Math.abs(v) > 500 * u ? (int) (v < 0 ? Math.ceil(at) : Math.floor(at)) : Math.round(at));
                } else {
                    // a tap on a moon at the side brings it to the middle
                    go(Math.round(at + (e.getX() - getWidth() / 2f) / step));
                    performClick();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                go(Math.round(at));
                break;
            default:
                return true;
        }
        speed.recycle();
        speed = null;
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void move(float to) {
        at = Math.max(-0.3f, Math.min(names.length - 0.7f, to));
        int now = Math.max(0, Math.min(names.length - 1, Math.round(at)));
        if (now != current) {
            current = now;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            setContentDescription(names[now]);
            chosen.accept(now);
        }
        invalidate();
    }

    private void go(int to) {
        int end = Math.max(0, Math.min(names.length - 1, to));
        if (!Motion.moving()) {
            move(end);
            return;
        }
        slide = ValueAnimator.ofFloat(at, end);
        slide.setDuration(260);
        slide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        slide.addUpdateListener(a -> move((float) a.getAnimatedValue()));
        slide.start();
    }
}
