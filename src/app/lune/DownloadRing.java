package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.FrameLayout;

/** Circle with progress around the symbol. */
final class DownloadRing extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float target;
    private float shown;
    private int color;
    private boolean unknown;
    /** The missing part; 0 uses its own color, faded. */
    private int track;
    /** Reused: the ring animates every frame and used to create a new gradient each time. */
    private android.graphics.SweepGradient sweep;
    private int sweepKey, sweepW = -1, sweepH = -1;

    DownloadRing(Context context) {
        super(context);
        setWillNotDraw(false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Palette.dp(context, 5) / 2f);
    }

    void setStroke(int px) {
        paint.setStrokeWidth(px);
    }

    void setTrack(int color) {
        track = color;
    }

    /** Without knowing how much is left, a segment keeps spinning. */
    void setUnknown(boolean unknown) {
        if (this.unknown != unknown) {
            this.unknown = unknown;
            invalidate();
        }
    }

    void set(float part, int color) {
        if (part < shown) {
            shown = part;
        }
        // Same target and color: the ongoing animation already schedules its own frames.
        if (part == target && color == this.color) {
            return;
        }
        target = part;
        this.color = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float in = paint.getStrokeWidth() / 2f;
        float w = getWidth() - in;
        float h = getHeight() - in;
        paint.setColor(track != 0 ? track : Palette.alpha(color, 0x2E));
        canvas.drawOval(in, in, w, h, paint);
        if (unknown) {
            paint.setColor(color);
            canvas.drawArc(in, in, w, h, (Motion.moving() ? android.os.SystemClock.uptimeMillis() % 900L / 900f * 360f : -90f), 90f, false, paint);
            if (Motion.moving()) {
                postInvalidateOnAnimation();
            }
            return;
        }
        if (!Motion.moving() || Math.abs(target - shown) < 0.004f) {
            shown = target;
        } else {
            shown += (target - shown) * 0.16f;
            postInvalidateOnAnimation();
        }
        if (shown > 0f) {
            paint.setColor(color);
            // Theme gradient; red and gray stay flat, because they mean something.
            if (color != Palette.accent) {
                paint.setShader(null);
            } else {
                int key = (color * 31) ^ Palette.glow;
                int cw = getWidth(), ch = getHeight();
                if (sweep == null || sweepKey != key || sweepW != cw || sweepH != ch) {
                    sweep = new android.graphics.SweepGradient(cw / 2f, ch / 2f,
                            new int[]{Palette.accent, Palette.glow, Palette.accent}, null);
                    sweepKey = key;
                    sweepW = cw;
                    sweepH = ch;
                }
                paint.setShader(sweep);
            }
            canvas.drawArc(in, in, w, h, -90f, 360f * shown, false, paint);
            paint.setShader(null);
        }
    }
}
