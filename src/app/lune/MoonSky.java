package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Night sky at the top of the settings, in the theme's colors, melting into the sheet below. The moon is the real one,
 * in the theme's phase (rendered from NASA's moon maps). On the home screen the themes share an orbit and the chosen one is the big moon.
 */
final class MoonSky extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path orbit = new Path();
    private final Bitmap moon;
    private final boolean home;
    private final float dp;
    private final float[] stars = new float[60 * 4];
    private LinearGradient sky;
    private LinearGradient haze;
    private RadialGradient glow;
    /** How far the moon is from its place: rises when opening and drifts with the scroll. */
    private float shift;
    /** Where the finger holds the moon, or -1. */
    private float hold = -1f;
    private int near;
    private float downX;
    private float downY;

    MoonSky(Context c, boolean home) {
        super(c);
        this.home = home;
        dp = c.getResources().getDisplayMetrics().density;
        moon = MoonDot.phase(c, MoonDot.phaseOf(Ui.theme), false);
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < stars.length; i += 4) {
            stars[i] = random.nextFloat();
            stars[i + 1] = random.nextFloat();
            stars[i + 2] = 0.4f + random.nextFloat() * random.nextFloat() * 1.1f;
            stars[i + 3] = 0.25f + random.nextFloat() * 0.65f;
        }
        setWillNotDraw(false);
    }

    /** Color of the sheet, where the sky ends. */
    static int ground() {
        return mix(Ui.BG, Ui.HONEY, Ui.light() ? 0.03f : 0.045f);
    }

    static int mix(int a, int b, float k) {
        return 0xFF000000 | Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k) << 16
                | Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k) << 8
                | Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
    }

    void shift(float px) {
        if (shift != px) {
            shift = px;
            invalidate();
        }
    }

    void rise() {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(34 * dp, 0f);
        a.setDuration(620);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
        a.addUpdateListener(v -> shift((float) v.getAnimatedValue()));
        a.start();
    }

    private float moonX() {
        return home ? hold >= 0 ? hold : themeX(Ui.theme, Ui.THEME_NAMES.length) : getWidth() - 64 * dp;
    }

    private float moonY() {
        return home ? orbitY(moonX()) : 52 * dp;
    }

    private float moonR() {
        return (home ? 33 : 36) * dp;
    }

    private float themeX(int i, int count) {
        return getWidth() * (0.09f + 0.82f * i / Math.max(1, count - 1));
    }

    /** Height of the orbit at x: lowest in the middle. */
    private float orbitY(float x) {
        float k = (x - getWidth() / 2f) / (getWidth() / 2f);
        return (112 - 24 * k * k) * dp;
    }

    /** On the settings home the moon runs along the orbit with the finger and takes the light of each theme it passes. */
    @Override
    public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
        return home && track(e);
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (!home) {
            return super.onTouchEvent(e);
        }
        track(e);
        return true;
    }

    private boolean track(android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                near = Ui.theme;
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                float dx = Math.abs(e.getX() - downX);
                if (hold < 0 && dx > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop() && dx > Math.abs(e.getY() - downY)) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    hold = e.getX();
                }
                if (hold >= 0) {
                    int count = Ui.THEME_NAMES.length;
                    hold = Math.max(themeX(0, count), Math.min(themeX(count - 1, count), e.getX()));
                    int now = Math.round((hold - themeX(0, count)) / (themeX(1, count) - themeX(0, count)));
                    if (now != near) {
                        near = now;
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    uncover();
                }
                break;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (hold < 0) {
                    break;
                }
                boolean change = e.getActionMasked() == android.view.MotionEvent.ACTION_UP && near != Ui.theme;
                if (!change) {
                    near = Ui.theme;
                }
                int to = near;
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(hold, themeX(to, Ui.THEME_NAMES.length));
                a.setDuration(140);
                a.addUpdateListener(v -> {
                    hold = (float) v.getAnimatedValue();
                    uncover();
                });
                a.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator x) {
                        if (change) {
                            dot(to).performClick();
                        } else {
                            hold = -1f;
                            invalidate();
                        }
                    }
                });
                a.start();
                return true;
            default:
        }
        return hold >= 0;
    }

    private View dot(int which) {
        int at = 0;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof MoonDot && at++ == which) {
                return getChildAt(i);
            }
        }
        return this;
    }

    /** The small moons hide while the big one is over them. */
    private void uncover() {
        for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
            float far = Math.abs(themeX(i, Ui.THEME_NAMES.length) - hold);
            dot(i).setAlpha(Math.max(0f, Math.min(1f, (far - 26 * dp) / (18 * dp))));
        }
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int dots = 0;
        for (int i = 0; i < getChildCount(); i++) {
            dots += getChildAt(i) instanceof MoonDot ? 1 : 0;
        }
        int at = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof MoonDot) {
                float x = themeX(at++, dots);
                int left = Math.round(x - v.getMeasuredWidth() / 2f);
                int top = Math.round(orbitY(x) - v.getMeasuredHeight() / 2f);
                v.layout(left, top, left + v.getMeasuredWidth(), top + v.getMeasuredHeight());
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        boolean light = Ui.light();
        int top = light ? mix(Ui.BG, Ui.HONEY, 0.5f) : mix(Ui.DEEP, Ui.HONEY, 0.2f);
        int mid = light ? mix(Ui.BG, Ui.HONEY, 0.24f) : mix(Ui.DEEP, Ui.HONEY, 0.1f);
        sky = new LinearGradient(0, 0, 0, h, new int[]{top, mid, ground()}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        haze = new LinearGradient(0, h * 0.62f, 0, h, Ui.a(ground(), 0), ground(), Shader.TileMode.CLAMP);
        glow = new RadialGradient(0, 0, moonR() * 2.5f, new int[]{Ui.a(light ? 0xFFFFFFFF : Ui.HONEY, light ? 0x90 : 0x66), Ui.a(light ? 0xFFFFFFFF : Ui.HONEY, 0x1C), Ui.a(Ui.HONEY, 0)},
                new float[]{0.3f, 0.62f, 1f}, Shader.TileMode.CLAMP);
        orbit.reset();
        for (int i = 0; i <= 40; i++) {
            float x = w * i / 40f;
            if (i == 0) {
                orbit.moveTo(x, orbitY(x));
            } else {
                orbit.lineTo(x, orbitY(x));
            }
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(sky);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        int star = Ui.light() ? 0xFFFFFFFF : Ui.TEXT;
        for (int i = 0; i < stars.length; i += 4) {
            float y = stars[i + 1];
            // they fade out toward the ground
            paint.setColor(Ui.a(star, Math.round(255 * stars[i + 3] * (1f - y))));
            c.drawCircle(stars[i] * w, y * h + shift * 0.25f, stars[i + 2] * dp, paint);
        }
        if (home) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, dp * 0.75f));
            paint.setColor(Ui.a(Ui.TEXT, 0x38));
            c.drawPath(orbit, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        float x = moonX(), y = moonY() + shift, r = moonR();
        c.save();
        c.translate(x, y);
        paint.setColor(0xFF000000);
        paint.setShader(glow);
        c.drawCircle(0, 0, r * 2.5f, paint);
        c.restore();
        // the glow also melts into the sheet, instead of being cut at the edge
        paint.setShader(haze);
        c.drawRect(0, h * 0.62f, w, h, paint);
        paint.setShader(null);
        int night = Ui.light() ? mix(Ui.BG, Ui.HONEY, 0.42f) : mix(Ui.DEEP, Ui.HONEY, 0.13f);
        Bitmap face = moon;
        int light = Ui.HONEY;
        if (hold >= 0) {
            face = MoonDot.phase(getContext(), MoonDot.phaseOf(near), true);
            light = Ui.palette(near)[4];
        }
        MoonDot.draw(c, paint, box, face, x, y, r, night, mix(light, 0xFFFFFFFF, Ui.light() ? 0.9f : 0.62f));
    }
}
