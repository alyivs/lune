package app.lune;

import android.content.Context;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Options that can be tapped or run over with the finger. Live: each one is chosen as the finger passes.
 * Otherwise the one under the finger grows and is chosen when the finger lifts, for choices that rebuild the screen.
 */
final class SlideRow extends LinearLayout {
    private final List<View> stops = new ArrayList<>();
    private final Rect spot = new Rect();
    private final boolean live;
    private final int slop;
    private float downX;
    private float downY;
    private boolean onStop;
    private boolean sliding;
    private int over = -1;

    SlideRow(Context c, boolean live) {
        super(c);
        this.live = live;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    /** An option, somewhere inside this view: a tap on it is what choosing means. */
    void stop(View v) {
        stops.add(v);
    }

    /** The option under the point, or the nearest one. */
    private int at(float x, float y, boolean inside) {
        int best = -1;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < stops.size(); i++) {
            View v = stops.get(i);
            spot.set(0, 0, v.getWidth(), v.getHeight());
            offsetDescendantRectToMyCoords(v, spot);
            float dx = Math.max(0f, Math.max(spot.left - x, x - spot.right)), dy = Math.max(0f, Math.max(spot.top - y, y - spot.bottom));
            float far = dx * dx + dy * dy;
            if (far < least && (!inside || far == 0f)) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            sliding = false;
            onStop = at(downX, downY, true) >= 0;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && onStop && !sliding) {
            float dx = Math.abs(e.getX() - downX);
            // up and down keeps scrolling the sheet
            if (dx > slop && dx > Math.abs(e.getY() - downY)) {
                sliding = true;
                over = -1;
                getParent().requestDisallowInterceptTouchEvent(true);
                go(e);
            }
        }
        return sliding;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!sliding) {
            return super.onTouchEvent(e);
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                go(e);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                sliding = false;
                if (!live) {
                    View chosen = over < 0 ? null : stops.get(over);
                    grow(-1);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && chosen != null) {
                        post(chosen::performClick);
                    }
                }
                break;
            default:
        }
        return true;
    }

    private void go(MotionEvent e) {
        int now = at(e.getX(), e.getY(), false);
        if (now == over || now < 0) {
            return;
        }
        over = now;
        if (live) {
            stops.get(now).performClick();
        } else {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            grow(now);
        }
    }

    private void grow(int which) {
        for (int i = 0; i < stops.size(); i++) {
            float size = i == which ? 1.16f : 1f;
            stops.get(i).animate().scaleX(size).scaleY(size).alpha(which < 0 || i == which ? 1f : 0.5f).setDuration(110).start();
        }
    }
}
