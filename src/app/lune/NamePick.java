package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** Which tabs show their name, chosen by a drawing of the strip: only icons, a name on the open tab, names on all. A light slides to the chosen one. */
final class NamePick extends View {
    private static final String[] WORDS = {"Icons only", "Open tab", "Every tab"};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float u;
    private final IntConsumer pick;
    private int mode;
    /** Where the light is, from 0 to 2. */
    private float at;
    private ValueAnimator slide;
    private float downX;
    private float downAt;
    private boolean dragging;

    NamePick(Context c, int mode, IntConsumer pick) {
        super(c);
        this.mode = mode;
        this.pick = pick;
        at = mode;
        u = c.getResources().getDisplayMetrics().density;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Ui.medium());
        p.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        describe();
    }

    private void describe() {
        setContentDescription("Tab names: " + WORDS[mode]);
    }

    private void choose(int to) {
        turn(to);
        settle(to);
    }

    private void turn(int to) {
        if (to != mode) {
            mode = to;
            describe();
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            pick.accept(to);
        }
    }

    /** The light goes to a place, from wherever it is. */
    private void settle(float to) {
        if (slide != null) {
            slide.cancel();
        }
        slide = ValueAnimator.ofFloat(at, to);
        slide.setDuration(260);
        slide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        slide.addUpdateListener(a -> {
            at = (float) a.getAnimatedValue();
            invalidate();
        });
        slide.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float cell = getWidth() / 3f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downAt = at;
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getX() - downX) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                    // a finger that starts away from the light pulls it under itself
                    downAt = Math.abs(downX / cell - 0.5f - at) > 0.5f ? downX / cell - 0.5f : at;
                    if (slide != null) {
                        slide.cancel();
                    }
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    at = Math.max(0f, Math.min(2f, downAt + (e.getX() - downX) / cell));
                    turn(Math.round(at));
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    settle(mode);
                } else {
                    performClick();
                    choose(Math.max(0, Math.min(2, (int) (e.getX() / cell))));
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                settle(mode);
                break;
            default:
        }
        return true;
    }

    @Override
    public boolean performClick() {
        // a screen reader has no position: it goes to the next one
        boolean spoken = isAccessibilityFocused();
        super.performClick();
        if (spoken) {
            choose((mode + 1) % 3);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cell = w / 3f, round = 18 * u;
        p.setStyle(Paint.Style.FILL);
        p.setColor(MoonSky.mix(Ui.BAR, Ui.HONEY, 0.03f));
        c.drawRoundRect(0, 0, w, h, round, round, p);
        // the light
        float in = 3 * u, l = cell * at + in;
        box.set(l, in, l + cell - in * 2, h - in);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, in, 0, h - in, Ui.a(Ui.HONEY, 0x20), Ui.a(Ui.HONEY, 0x58), Shader.TileMode.CLAMP));
        c.drawRoundRect(box, round - in, round - in, p);
        p.setShader(null);
        // its brightest part, at the bottom
        float mid = box.centerX(), low = h - in - 1.2f * u;
        p.setStrokeWidth(5 * u);
        p.setColor(Ui.a(Ui.HONEY, 0x38));
        c.drawLine(mid - 13 * u, low, mid + 13 * u, low, p);
        p.setStrokeWidth(2 * u);
        p.setColor(Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.45f));
        c.drawLine(mid - 13 * u, low, mid + 13 * u, low, p);
        for (int i = 0; i < 3; i++) {
            float near = Math.max(0f, 1f - Math.abs(at - i));
            strip(c, cell * (i + 0.5f), 20 * u, i, near);
            p.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
            p.setColor(MoonSky.mix(Ui.DIM, Ui.TEXT, near));
            c.drawText(WORDS[i], cell * (i + 0.5f), h - 13 * u, p);
        }
    }

    /** Three tabs in small: a point for the icon and a stroke for the name. */
    private void strip(Canvas c, float x, float y, int kind, float near) {
        float dot = 3.2f * u, gap = 7 * u, name = (kind == 2 ? 11 : 20) * u;
        float wide = dot * 6 + gap * 2;
        for (int i = 0; i < 3; i++) {
            wide += kind == 2 || kind == 1 && i == 1 ? name + 4 * u : 0;
        }
        x -= wide / 2f;
        for (int i = 0; i < 3; i++) {
            boolean open = i == 1;
            p.setColor(MoonSky.mix(MoonSky.mix(Ui.BAR, Ui.DIM, open ? 0.9f : 0.55f), open ? Ui.HONEY : Ui.TEXT, near * (open ? 1f : 0.45f)));
            c.drawCircle(x + dot, y, dot, p);
            x += dot * 2;
            if (kind == 2 || kind == 1 && open) {
                p.setStrokeWidth(2.6f * u);
                // the names stretch out when the light arrives
                float long_ = name * (0.55f + 0.45f * near);
                c.drawLine(x + 5 * u, y, x + 3 * u + long_, y, p);
                x += name + 4 * u;
            }
            x += gap;
        }
    }
}
