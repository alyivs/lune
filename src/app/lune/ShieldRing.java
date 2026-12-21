package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The shield's progress ring: the arc fills up to how many protections are on, with the number in the middle. */
final class ShieldRing extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float shown;
    private int on;
    private int total = 1;
    private final int ink;

    ShieldRing(Context c, int ink) {
        super(c);
        this.ink = ink;
        float d = c.getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(6 * d);
        track.setColor(Ui.a(ink, 0x33));
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(6 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(ink);
        text.setColor(ink);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(20 * d);
        text.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD));
        small.setColor(Ui.a(ink, 0xCC));
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(9 * d);
    }

    /** From the value it was at to the new one, animated. */
    void set(int on, int total, float from) {
        this.on = on;
        this.total = Math.max(1, total);
        float to = on / (float) this.total;
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(700);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
        a.addUpdateListener(v -> {
            shown = (float) v.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float pad = 5 * d;
        box.set(pad, pad, getWidth() - pad, getHeight() - pad);
        c.drawArc(box, 0, 360, false, track);
        c.drawArc(box, -90, 360f * shown, false, arc);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        c.drawText(String.valueOf(on), cx, cy + 3 * d, text);
        c.drawText("of " + total, cx, cy + 15 * d, small);
    }
}
