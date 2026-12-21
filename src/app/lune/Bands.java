package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Loading: a track with brown and blond diagonal bands that move while the page loads. */
final class Bands extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final Path stripe = new Path();
    /** Cached measurements: used to be computed (resources + display metrics) on every frame. */
    private final float bandDp;
    private final float stepDp;
    private int progress;
    private float shown;
    private float phase;

    Bands(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        bandDp = Math.round(12f * d);
        stepDp = Math.round(1f * d) * 0.9f;
        track.setColor(Ui.a(Ui.TEXT, 0x40));
        dark.setColor(0xFFB9706F);
        light.setColor(Ui.HONEY);
        glow.setColor(0x55FFFFFF);
    }

    void setProgress(int p) {
        if (p == progress) {
            return;
        }
        if (p < progress - 30) {
            shown = 0;
        }
        progress = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float r = h / 2f;
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, track);
        // The tip moves smoothly to the real value.
        float target = w * progress / 100f;
        shown += (target - shown) * 0.18f;
        if (Math.abs(target - shown) < 0.5f) {
            shown = target;
        }
        if (shown > 0) {
            clip.reset();
            rect.set(0, 0, Math.max(shown, h), h);
            clip.addRoundRect(rect, r, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(0, 0, shown, h, dark);
            float band = bandDp;
            phase = (phase + stepDp) % (band * 2);
            for (float x = -band * 2 + phase; x < shown + h; x += band * 2) {
                stripe.reset();
                stripe.moveTo(x, h);
                stripe.lineTo(x + h, 0);
                stripe.lineTo(x + h + band, 0);
                stripe.lineTo(x + band, h);
                stripe.close();
                canvas.drawPath(stripe, light);
            }
            canvas.drawRect(0, 0, shown, h / 3f, glow);
            canvas.restore();
        }
        if (getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }
}
