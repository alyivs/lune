package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;

/** Ring spinning while the video doesn't come, or an ✕ if it didn't. */
final class LoadingRing extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float line;
    private boolean bad;
    /** Reused: the spinner repaints every frame and used to create a new gradient each time. */
    private SweepGradient spin;
    private int spinKey;
    private int spinW = -1, spinH = -1;

    LoadingRing(Context context) {
        super(context);
        paint.setStrokeCap(Paint.Cap.ROUND);
        line = Palette.dp(context, 4);
    }

    void set(boolean bad) {
        if (this.bad == bad) {
            return;
        }
        this.bad = bad;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float c = getWidth() / 2f;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x99000000);
        canvas.drawCircle(c, c, c, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line);
        if (bad) {
            float a = c * 0.35f;
            paint.setColor(0xFFFFFFFF);
            canvas.drawLine(c - a, c - a, c + a, c + a, paint);
            canvas.drawLine(c + a, c - a, c - a, c + a, paint);
            return;
        }
        paint.setColor(0xFFFFFFFF);
        int key = (Palette.accent * 31) ^ Palette.glow;
        int w = getWidth(), h = getHeight();
        if (spin == null || spinKey != key || spinW != w || spinH != h) {
            spin = new SweepGradient(c, c, new int[]{Palette.alpha(Palette.accent, 0), Palette.accent, Palette.glow}, new float[]{0f, 0.5f, 1f});
            spinKey = key;
            spinW = w;
            spinH = h;
        }
        paint.setShader(spin);
        canvas.save();
        canvas.rotate((Motion.moving() ? android.os.SystemClock.uptimeMillis() % 850L / 850f * 360f : -90f), c, c);
        canvas.drawArc(line, line, getWidth() - line, getHeight() - line, 20f, 320f, false, paint);
        canvas.restore();
        if (Motion.moving()) {
            postInvalidateOnAnimation();
        }
    }
}
