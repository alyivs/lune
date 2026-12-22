package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * The sky of the first-run setup: the moon waxes as the person advances, so it is the progress indicator.
 * The lit side is on the right and the terminator is half an ellipse, as on a real waxing moon.
 */
final class MoonPhase extends View {
    /** Lit fraction of the disc at phase 0: a crescent that is thin but still reads as a moon. */
    private static final float CRESCENT = 0.13f;
    private static final int STARS = 38;
    private static final int TWINKLE_MS = 50;

    /** Maria as x, y, radius (all in moon radii, from the center) and strength. */
    private static final float[] SEAS = {
            0.22f, -0.38f, 0.34f, 0.80f,
            0.48f, -0.08f, 0.29f, 0.65f,
            -0.36f, -0.22f, 0.44f, 0.70f,
            -0.18f, 0.20f, 0.30f, 0.50f,
            0.56f, 0.30f, 0.19f, 0.55f,
    };
    /** Craters, laid out the same way. */
    private static final float[] CRATERS = {
            0.60f, -0.46f, 0.085f, 0.9f,
            0.74f, 0.12f, 0.060f, 0.8f,
            0.38f, 0.54f, 0.135f, 1.0f,
            0.66f, 0.50f, 0.045f, 0.7f,
            0.10f, 0.02f, 0.050f, 0.6f,
            -0.30f, 0.56f, 0.095f, 0.8f,
            -0.62f, 0.16f, 0.060f, 0.7f,
            -0.08f, -0.66f, 0.070f, 0.7f,
    };

    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint lit = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint sea = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path spark = new Path();
    private final RectF disc = new RectF();
    private final RectF oval = new RectF();

    /** x and y (fractions of the view), radius in dp, base opacity, twinkle speed, twinkle offset. */
    private final float[] stars = new float[STARS * 6];
    private final float dp;

    private float cx;
    private float cy;
    private float r;

    private float phase;
    private float target;
    private ValueAnimator wax;

    MoonPhase(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        // one star per column cell, so the field stays sparse and even, without clumps
        java.util.Random random = new java.util.Random(29);
        int columns = STARS / 2;
        for (int n = 0; n < STARS; n++) {
            int i = n * 6;
            stars[i] = (n / 2 + 0.1f + random.nextFloat() * 0.8f) / columns;
            stars[i + 1] = 0.06f + (n % 2) * 0.45f + random.nextFloat() * 0.43f;
            stars[i + 2] = 0.55f + random.nextFloat() * random.nextFloat() * 0.85f;
            stars[i + 3] = 0.25f + random.nextFloat() * 0.55f;
            stars[i + 4] = 0.0007f + random.nextFloat() * 0.0012f;
            stars[i + 5] = random.nextFloat() * 6.2832f;
        }

        // a four-pointed sparkle of radius 1
        spark.moveTo(0f, -1f);
        spark.quadTo(0.11f, -0.11f, 1f, 0f);
        spark.quadTo(0.11f, 0.11f, 0f, 1f);
        spark.quadTo(-0.11f, 0.11f, -1f, 0f);
        spark.quadTo(-0.11f, -0.11f, 0f, -1f);
        spark.close();
    }

    /** 0 is a thin crescent, 1 the full moon. */
    void setPhase(float k) {
        k = Math.max(0f, Math.min(1f, k));
        if (k == target && wax != null && wax.isRunning()) {
            return;
        }
        target = k;
        stopWaxing();
        if (!Motion.moving() || !isAttachedToWindow() || k == phase) {
            phase = k;
            invalidate();
            return;
        }
        wax = ValueAnimator.ofFloat(phase, k);
        wax.setDuration(600);
        wax.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
        wax.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        wax.start();
    }

    /** The theme colors changed. */
    void refresh() {
        build();
        invalidate();
    }

    private void stopWaxing() {
        if (wax != null) {
            wax.cancel();
            wax = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopWaxing();
        phase = target;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        cx = w / 2f;
        cy = h / 2f;
        r = h * 0.32f;
        disc.set(cx - r, cy - r, cx + r, cy + r);
        build();
    }

    /** Shaders, in the current theme's colors. */
    private void build() {
        if (r <= 0) {
            return;
        }
        boolean day = Ui.light();
        int white = 0xFFFFFFFF;

        // halo: strongest just outside the limb, then a long soft fall; its radius is 1.55 moons
        int glow = day ? MoonSky.mix(Ui.BLUSH, Ui.PINK, 0.35f) : MoonSky.mix(Ui.HONEY, Ui.BLUSH, 0.45f);
        int peak = day ? 92 : 70;
        halo.setShader(new RadialGradient(cx, cy, r * 1.55f,
                new int[]{Ui.a(glow, peak), Ui.a(glow, peak), Ui.a(glow, peak * 45 / 100), Ui.a(glow, peak * 14 / 100), Ui.a(glow, 0)},
                new float[]{0f, 0.62f, 0.72f, 0.86f, 1f}, Shader.TileMode.CLAMP));

        // earthshine: barely there, a touch brighter toward the far limb
        int shine = day ? Ui.HONEY : MoonSky.mix(Ui.TEXT, Ui.PINK, 0.4f);
        dark.setShader(new RadialGradient(cx + r * 0.45f, cy - r * 0.1f, r * 1.5f,
                new int[]{Ui.a(shine, day ? 14 : 13), Ui.a(shine, day ? 22 : 22), Ui.a(shine, day ? 38 : 38)},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));

        // the lit face: pale where the sun falls, warming toward the other side
        int high = day ? MoonSky.mix(white, Ui.BLUSH, 0.30f) : MoonSky.mix(white, Ui.BLUSH, 0.10f);
        int middle = day ? MoonSky.mix(white, Ui.BLUSH, 0.66f) : MoonSky.mix(white, Ui.BLUSH, 0.46f);
        int low = day ? MoonSky.mix(Ui.BLUSH, Ui.HONEY, 0.42f) : MoonSky.mix(Ui.BLUSH, Ui.HONEY, 0.55f);
        lit.setShader(new LinearGradient(cx + r * 0.75f, cy - r * 0.65f, cx - r * 0.75f, cy + r * 0.65f,
                new int[]{high, middle, low}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));

        // one soft blot of radius 1, moved and scaled for each mare
        int shade = shade();
        sea.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{Ui.a(shade, 64), Ui.a(shade, 44), Ui.a(shade, 0)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    /** What darkens the lit face. */
    private static int shade() {
        return Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, Ui.BG, 0.35f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (r <= 0) {
            return;
        }
        boolean moving = Motion.moving();
        drawStars(canvas, moving);

        float k = phase;
        float lightness = CRESCENT + (1f - CRESCENT) * k;

        // the halo grows with the phase and, while the moon is thin, leans to the lit side
        float grow = 0.8f + 0.2f * k;
        canvas.save();
        canvas.translate((1f - k) * r * 0.22f, 0f);
        canvas.scale(grow, grow, cx, cy);
        halo.setAlpha(Math.round(255 * (0.4f + 0.6f * k)));
        canvas.drawCircle(cx, cy, r * 1.55f, halo);
        canvas.restore();

        // the page color first, so that neither the halo nor a star shows through the night side
        fill.setColor(Ui.a(Ui.BG, 255));
        canvas.drawCircle(cx, cy, r - 0.5f, fill);
        canvas.drawCircle(cx, cy, r, dark);
        line.setStrokeWidth(dp * 0.8f);
        line.setColor(Ui.a(Ui.light() ? Ui.HONEY : Ui.TEXT, Ui.light() ? 52 : 30));
        canvas.drawCircle(cx, cy, r - dp * 0.4f, line);

        // two faint wider passes soften the terminator
        trace(lightness + 0.035f);
        lit.setAlpha(46);
        canvas.drawPath(shape, lit);
        trace(lightness + 0.016f);
        lit.setAlpha(100);
        canvas.drawPath(shape, lit);
        trace(lightness);
        lit.setAlpha(255);
        canvas.drawPath(shape, lit);

        canvas.save();
        canvas.clipPath(shape);
        drawSurface(canvas);
        canvas.restore();

        if (moving) {
            postInvalidateDelayed(TWINKLE_MS);
        }
    }

    /** Puts the lit part into {@link #shape}: the right limb, then back up along the terminator. */
    private void trace(float lightness) {
        shape.rewind();
        if (lightness >= 0.999f) {
            shape.addCircle(cx, cy, r, Path.Direction.CW);
            return;
        }
        // half-width of the terminator's ellipse: positive bulges to the right (crescent), negative to the left (gibbous)
        float a = r * (1f - 2f * lightness);
        float half = Math.max(0.01f, Math.abs(a));
        oval.set(cx - half, cy - r, cx + half, cy + r);
        shape.arcTo(disc, -90f, 180f, true);
        shape.arcTo(oval, 90f, a > 0 ? -180f : 180f, false);
        shape.close();
    }

    private void drawSurface(Canvas canvas) {
        for (int i = 0; i < SEAS.length; i += 4) {
            canvas.save();
            canvas.translate(cx + SEAS[i] * r, cy + SEAS[i + 1] * r);
            float size = SEAS[i + 2] * r;
            canvas.scale(size, size);
            sea.setAlpha(Math.round(255 * SEAS[i + 3]));
            canvas.drawCircle(0f, 0f, 1f, sea);
            canvas.restore();
        }
        int shade = shade();
        for (int i = 0; i < CRATERS.length; i += 4) {
            float x = cx + CRATERS[i] * r;
            float y = cy + CRATERS[i + 1] * r;
            float size = CRATERS[i + 2] * r;
            float strength = CRATERS[i + 3];
            fill.setColor(Ui.a(shade, Math.round(30 * strength)));
            canvas.drawCircle(x, y, size, fill);
            // the sun comes from the upper right: the near wall is in shadow, the far one catches it
            oval.set(x - size, y - size, x + size, y + size);
            line.setStrokeWidth(Math.max(dp * 0.6f, size * 0.16f));
            line.setColor(Ui.a(shade, Math.round(46 * strength)));
            canvas.drawArc(oval, -100f, 130f, false, line);
            line.setColor(Ui.a(0xFFFFFF, Math.round(150 * strength)));
            canvas.drawArc(oval, 80f, 130f, false, line);
        }
    }

    private void drawStars(Canvas canvas, boolean moving) {
        boolean day = Ui.light();
        long now = SystemClock.uptimeMillis();
        int w = getWidth();
        int h = getHeight();
        float clear = r * 1.4f;
        for (int n = 0; n < STARS; n++) {
            int i = n * 6;
            float x = stars[i] * w;
            float y = stars[i + 1] * h;
            float dx = x - cx;
            float dy = y - cy;
            if (dx * dx + dy * dy < clear * clear) {
                continue;
            }
            float glint = moving ? 0.78f + 0.22f * (float) Math.sin(now * stars[i + 4] + stars[i + 5]) : 0.9f;
            float alpha = stars[i + 3] * glint * (day ? 0.75f : 1f);
            int color = n % 7 == 3 ? Ui.BLUSH : n % 7 == 5 ? Ui.PINK : day ? Ui.HONEY : Ui.TEXT;
            fill.setColor(Ui.a(color, Math.round(255 * alpha)));
            if (n % 9 == 4) {
                float size = (2.6f + stars[i + 2] * 2f) * dp * (0.9f + 0.1f * glint);
                canvas.save();
                canvas.translate(x, y);
                canvas.scale(size, size);
                canvas.drawPath(spark, fill);
                canvas.restore();
            } else {
                canvas.drawCircle(x, y, stars[i + 2] * dp, fill);
            }
        }
    }
}
