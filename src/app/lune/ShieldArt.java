package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** A shield that fills from bottom to top, with a wavy top edge and a heart in the middle. */
final class ShieldArt extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint heart = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path wave = new Path();
    private final Path love = new Path();
    private final int top, bottom;
    private float level;
    private ValueAnimator anim;
    private static final android.view.animation.Interpolator EASE = new android.view.animation.DecelerateInterpolator(1.8f);

    ShieldArt(Context c, int top, int bottom, int ink) {
        super(c);
        this.top = top;
        this.bottom = bottom;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setColor(top);
        back.setColor(Ui.a(top, 0x22));
        heart.setColor(ink);
    }

    void set(float from, float to) {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        level = to;
        if (from == to) {
            invalidate();
            return;
        }
        level = from;
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(600);
        a.setInterpolator(EASE);
        a.addUpdateListener(v -> {
            level = (float) v.getAnimatedValue();
            invalidate();
        });
        anim = a;
        a.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float p = line.getStrokeWidth();
        float l = p, r = w - p, t = p, b = h - p, cx = w / 2f, hh = b - t;
        shape.reset();
        shape.moveTo(cx, t);
        shape.cubicTo(cx + (r - cx) * 0.35f, t + hh * 0.11f, cx + (r - cx) * 0.7f, t + hh * 0.14f, r, t + hh * 0.14f);
        shape.cubicTo(r, t + hh * 0.6f, cx + (r - cx) * 0.72f, t + hh * 0.84f, cx, b);
        shape.cubicTo(cx - (cx - l) * 0.72f, t + hh * 0.84f, l, t + hh * 0.6f, l, t + hh * 0.14f);
        shape.cubicTo(cx - (cx - l) * 0.7f, t + hh * 0.14f, cx - (cx - l) * 0.35f, t + hh * 0.11f, cx, t);
        shape.close();
        float s = w * 0.17f, cy = h * 0.46f;
        love.reset();
        love.moveTo(cx, cy + s);
        love.cubicTo(cx - s * 1.9f, cy - s * 0.2f, cx - s * 0.9f, cy - s * 1.3f, cx, cy - s * 0.4f);
        love.cubicTo(cx + s * 0.9f, cy - s * 1.3f, cx + s * 1.9f, cy - s * 0.2f, cx, cy + s);
        love.close();
        fill.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawPath(shape, back);
        if (level > 0f) {
            float y = h * (1f - level), amp = level >= 1f ? 0f : h * 0.035f;
            wave.reset();
            wave.moveTo(0, y);
            wave.quadTo(w * 0.25f, y - amp * 2, w * 0.5f, y);
            wave.quadTo(w * 0.75f, y + amp * 2, w, y);
            wave.lineTo(w, h);
            wave.lineTo(0, h);
            wave.close();
            c.save();
            c.clipPath(shape);
            c.drawPath(wave, fill);
            c.restore();
        }
        c.drawPath(shape, line);
        c.drawPath(love, heart);
    }
}
