package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Text size: a line with one stop per size, and a full moon that slides (dragged or tapped) and grows with the text. */
final class SizeLine extends View {
    interface Pick {
        /** done: the finger was lifted, the choice is final. */
        void at(int index, boolean done);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final float u = getResources().getDisplayMetrics().density;
    private final int count;
    private final Pick pick;
    private int at;
    private float shown;
    private float downX;

    SizeLine(Context c, int count, int at, Pick pick) {
        super(c);
        this.count = count;
        this.at = at;
        this.pick = pick;
        shown = at;
    }

    private float x(float stop) {
        float edge = 20 * u;
        return edge + stop * (getWidth() - 2 * edge) / (count - 1);
    }

    @Override
    protected void onDraw(Canvas c) {
        float y = getHeight() / 2f;
        if (!Motion.moving()) {
            shown = at;
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3 * u);
        p.setColor(Ui.a(Ui.TEXT, 0x24));
        c.drawLine(x(0), y, x(count - 1), y, p);
        p.setColor(Ui.HONEY);
        c.drawLine(x(0), y, x(shown), y, p);
        for (int i = 0; i < count; i++) {
            p.setColor(i <= shown ? Ui.HONEY : MoonSky.mix(Ui.BG, Ui.TEXT, 0.3f));
            c.drawCircle(x(i), y, 3.5f * u, p);
        }
        float r = (12 + 1.6f * shown) * u;
        p.setColor(MoonSky.ground());
        c.drawCircle(x(shown), y, r + 3 * u, p);
        MoonDot.draw(c, p, box, MoonDot.phase(getContext(), 5, true), x(shown), y, r, MoonSky.mix(Ui.BG, Ui.HONEY, 0.4f),
                MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.6f));
        if (Motion.moving() && Math.abs(at - shown) > 0.004f) {
            shown += (at - shown) * 0.28f;
            postInvalidateOnAnimation();
        } else {
            shown = at;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                return true;
            case MotionEvent.ACTION_MOVE:
                // only a sideways drag holds the finger: up and down keeps scrolling the settings
                if (Math.abs(e.getX() - downX) > 8 * u) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    go(e.getX(), false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                go(e.getX(), true);
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pick.at(at, true);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void go(float px, boolean done) {
        int to = Math.max(0, Math.min(count - 1, Math.round((px - x(0)) / (x(1) - x(0)))));
        boolean moved = to != at;
        if (moved) {
            at = to;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
        }
        if (moved || done) {
            pick.at(at, done);
        }
    }
}
