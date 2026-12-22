package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;

/** The download notices, all tiny: moon, line, ring, number and name. */
abstract class SceneNotice extends View {
    static final String[] NAMES = {"moon", "line", "ring", "number", "name"};
    static final String[] NOTES = {"fills up as it downloads", "a moon slides along", "no words at all", "the edge closes", "fills with color"};

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    final Path path = new Path();
    final float u = getResources().getDisplayMetrics().density;
    private final Matrix m = new Matrix();
    private final int wide, tall, round;
    private BitmapShader skin;
    private Bitmap skinOf;

    Bitmap pic;
    String name = "", sub = "", number = "";
    boolean bad;
    /** Progress on screen: slides to the real one. */
    float now;
    private float target;
    private boolean moving = true, live = true;
    /** Seconds, for what moves by itself; stopped when the animations are off. */
    float t = 0.6f;
    /** The ending, from 0 to 1; stays at 0 while downloading. */
    float fin;
    private long frame, doneAt, rolledAt;
    private String before = "";
    private RadialGradient halo;
    private int haloOf;

    private SceneNotice(Context c, int wide, int tall, int round) {
        super(c);
        this.wide = wide;
        this.tall = tall;
        this.round = round;
        setElevation(4 * u);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), round * u);
            }
        });
    }

    static SceneNotice of(Context c, int look) {
        switch (look) {
            case 1:
                return new Thread(c);
            case 2:
                return new Ring(c);
            case 3:
                return new Count(c);
            case 4:
                return new Name(c);
            default:
                return new Moon(c);
        }
    }

    int wide() {
        return wide;
    }

    int tall() {
        return tall;
    }

    /** Whether the notices move: the person's choice, and the system's "remove animations". */
    static boolean motion(Context c) {
        return Store.flag(c, "dl_motion", true) && !Store.simple(c) && android.animation.ValueAnimator.areAnimatorsEnabled();
    }

    /** No animation at all: each state just replaces the other. */
    void calm() {
        moving = false;
    }

    void set(Bitmap pic, String name, String sub, String number, float part, boolean bad, boolean live) {
        if (this.pic == pic && this.name.equals(name) && this.sub.equals(sub) && this.number.equals(number)
                && target == part && this.bad == bad && this.live == live) {
            return;
        }
        if (part < now - 0.3f) {
            now = part;
        }
        long clock = android.os.SystemClock.uptimeMillis();
        if (moving && !this.number.isEmpty() && !this.number.equals(number)) {
            before = this.number;
            rolledAt = clock;
        }
        if (live) {
            fin = 0f;
        } else if (this.live) {
            doneAt = clock;
            fin = moving ? 0f : 1f;
            if (moving && isAttachedToWindow()) {
                ending(bad);
            }
        }
        this.pic = pic;
        this.name = name;
        this.sub = sub;
        this.number = number;
        this.bad = bad;
        this.live = live;
        target = part;
        if (!moving) {
            now = part;
        }
        setContentDescription(name + ", " + number);
        invalidate();
    }

    abstract void paint(Canvas c, float w, float h);

    /** The whole notice answers the ending: a pulse when it worked, a shake when it didn't. */
    private void ending(boolean bad) {
        View all = getParent() instanceof View ? (View) getParent() : this;
        if (bad) {
            android.animation.ObjectAnimator.ofFloat(all, TRANSLATION_X, 0, 7 * u, -6 * u, 4 * u, -2 * u, 0).setDuration(380).start();
            return;
        }
        android.animation.ObjectAnimator.ofPropertyValuesHolder(all,
                android.animation.PropertyValuesHolder.ofFloat(SCALE_X, 1f, 1.14f, 0.97f, 1f),
                android.animation.PropertyValuesHolder.ofFloat(SCALE_Y, 1f, 1.14f, 0.97f, 1f)).setDuration(520).start();
    }

    @Override
    protected void onDraw(Canvas c) {
        long clock = android.os.SystemClock.uptimeMillis();
        boolean runs = moving && isAttachedToWindow();
        // by the time that passed, not by frame: the same pace on any screen
        float dt = frame == 0 ? 0.016f : Math.min(0.1f, (clock - frame) / 1000f);
        frame = clock;
        now = runs ? now + (target - now) * (1f - (float) Math.exp(-dt * 5f)) : target;
        if (Math.abs(target - now) < 0.002f) {
            now = target;
        }
        boolean paused = number.equals("Paused");
        if (runs) {
            if (!paused) {
                t += dt;
            }
            if (!live) {
                fin = Math.min(1f, (clock - doneAt) / 900f);
            }
        }
        float w = getWidth(), h = getHeight();
        if (!c.isHardwareAccelerated()) {
            // the miniatures are drawn on a bitmap, where the outline doesn't clip
            path.rewind();
            path.addRoundRect(0, 0, w, h, round * u, round * u, Path.Direction.CW);
            c.clipPath(path);
        }
        p.setStyle(Paint.Style.FILL);
        paint(c, w, h);
        if (runs && (live && !paused || now != target || !live && fin < 1f || clock - rolledAt < ROLL)) {
            postInvalidateOnAnimation();
        }
    }

    // ---- shared strokes

    private static final long ROLL = 230;

    /** A light that spreads from a point at the end, and is gone. */
    void ripple(Canvas c, float x, float y, float from, float to) {
        if (fin <= 0f || fin >= 1f || bad) {
            return;
        }
        float k = 1f - (1f - fin) * (1f - fin);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((1f + 5f * (1f - fin)) * u);
        p.setColor(Ui.a(accent(), Math.round(190 * (1f - fin))));
        c.drawCircle(x, y, from + (to - from) * k, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** The number starting at x: the digits that changed roll up, the others stay. */
    void digits(Canvas c, float x, float y) {
        float k = moving ? Math.min(1f, (android.os.SystemClock.uptimeMillis() - rolledAt) / (float) ROLL) : 1f;
        ink.setColor(Ui.TEXT);
        if (k >= 1f || before.isEmpty()) {
            c.drawText(number, x, y, ink);
            return;
        }
        k = 1f - (1f - k) * (1f - k);
        float rise = 11 * u;
        boolean same = before.length() == number.length();
        for (int i = 0; i < number.length(); i++) {
            String a = number.substring(i, i + 1), b = same ? before.substring(i, i + 1) : "";
            if (a.equals(b)) {
                ink.setAlpha(255);
                c.drawText(a, x, y, ink);
            } else {
                ink.setAlpha(Math.round(255 * k));
                c.drawText(a, x, y + rise * (1f - k), ink);
                if (same) {
                    ink.setAlpha(Math.round(255 * (1f - k)));
                    c.drawText(b, x, y - rise * k, ink);
                }
            }
            x += ink.measureText(a);
        }
        ink.setAlpha(255);
    }

    /** Prepares the ink for the number, smaller if it doesn't fit; returns its width. */
    float fit(float size, float max) {
        ink.setTypeface(Ui.serif());
        ink.setTextSize(size * u);
        float w = ink.measureText(number);
        if (w > max) {
            ink.setTextSize(size * u * max / w);
            w = ink.measureText(number);
        }
        return w;
    }

    int accent() {
        return bad ? 0xFFF38BA8 : Ui.HONEY;
    }

    void ground(Canvas c, float w, float h) {
        p.setColor(MoonSky.ground());
        c.drawRect(0, 0, w, h, p);
    }

    /** The number centered at x. */
    void middle(Canvas c, float x, float h, float max) {
        float w = fit(16, max);
        digits(c, x - w / 2f, h / 2f + 5.5f * u);
    }

    /** The real moon, lit up to part (0 new, 1 full), with its glow. */
    void moon(Canvas c, float x, float y, float radius, float part) {
        boolean light = Ui.light();
        int shine = light ? 0xFFFFFFFF : accent();
        if (halo == null || haloOf != shine) {
            haloOf = shine;
            halo = new RadialGradient(0, 0, 1f, new int[]{Ui.a(shine, 0xFF), Ui.a(shine, 0)}, new float[]{0.35f, 1f}, Shader.TileMode.CLAMP);
        }
        // the glow breathes
        float breath = 1f + 0.22f * (float) Math.sin(t * 2.4f);
        c.save();
        c.translate(x, y);
        c.scale(radius * 2.2f, radius * 2.2f);
        p.setColor(0xFF000000);
        p.setAlpha(Math.round((0x2C + 0x54 * part) * breath));
        p.setShader(halo);
        c.drawCircle(0, 0, 1f, p);
        p.setShader(null);
        c.restore();
        p.setColor(light ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.42f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.13f));
        c.drawCircle(x, y, radius * 0.99f, p);
        // from one phase to the next, one fades into the other
        float at = Math.max(0f, Math.min(1f, part)) * 6f;
        int i = (int) at;
        p.setColorFilter(new LightingColorFilter(MoonSky.mix(accent(), 0xFFFFFFFF, light ? 0.9f : 0.62f) & 0xFFFFFF, 0));
        r.set(x - radius, y - radius, x + radius, y + radius);
        if (i > 0) {
            p.setColor(0xFFFFFFFF);
            c.drawBitmap(MoonDot.phase(getContext(), i - 1, true), null, r, p);
        }
        if (i < 6 && at > i) {
            p.setColor(0xFFFFFFFF);
            p.setAlpha(Math.round(255 * (at - i)));
            c.drawBitmap(MoonDot.phase(getContext(), i, true), null, r, p);
        }
        p.setColor(0xFFFFFFFF);
        p.setColorFilter(null);
    }

    /** Shader with the picture covering the rectangle. */
    BitmapShader cover(float l, float t, float w, float h) {
        if (skinOf != pic) {
            skin = new BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            skinOf = pic;
        }
        float k = Math.max(w / pic.getWidth(), h / pic.getHeight());
        m.setScale(k, k);
        m.postTranslate(l + (w - pic.getWidth() * k) / 2f, t + (h - pic.getHeight() * k) * 0.3f);
        skin.setLocalMatrix(m);
        return skin;
    }

    /** A line of text that never goes past max: words lose the middle, the number gets smaller. */
    float text(Canvas c, String s, float x, float y, float size, Typeface face, int color, float max, boolean right) {
        ink.setTypeface(face);
        ink.setTextSize(size * u);
        ink.setColor(color);
        if (face == Ui.serif()) {
            float w = ink.measureText(s);
            if (w > max) {
                ink.setTextSize(size * u * max / w);
            }
        } else {
            s = TextUtils.ellipsize(s, ink, Math.max(0, max), TextUtils.TruncateAt.MIDDLE).toString();
        }
        float w = ink.measureText(s);
        c.drawText(s, right ? x - w : x, y, ink);
        return w;
    }

    /** A small moon that fills, and the number. */
    private static final class Moon extends SceneNotice {
        Moon(Context c) {
            super(c, 96, 38, 19);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            ground(c, w, h);
            float x = h / 2f + u, y = h / 2f;
            c.save();
            c.rotate(9f * (float) Math.sin(t * 1.3f), x, y);
            moon(c, x, y, 11.5f * u, now);
            c.restore();
            if (fin == 0f) {
                // two sparks in orbit, each with its trail
                for (int i = 0; i < 12; i++) {
                    double a = t * 2.6f + (i % 2) * Math.PI - (i / 2) * 0.16f;
                    p.setColor(Ui.a(accent(), 235 - (i / 2) * 40));
                    c.drawCircle(x + 15 * u * (float) Math.cos(a), y + 15 * u * (float) Math.sin(a), (1.5f - (i / 2) * 0.18f) * u, p);
                }
            }
            ripple(c, x, y, 12 * u, w);
            middle(c, (h + 14 * u + w - 12 * u) / 2f, h, w - h - 14 * u);
        }
    }

    /** Only a thread, with the moon sliding on it. */
    private static final class Thread extends SceneNotice {
        private final Matrix place = new Matrix();
        private LinearGradient trail;
        private int trailOf;

        Thread(Context c) {
            super(c, 172, 24, 12);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            ground(c, w, h);
            float l = 14 * u, y = h / 2f, x = l + (w - l * 2) * now;
            p.setColor(Ui.a(Ui.TEXT, 0x2A));
            c.drawRoundRect(l, y - u * 0.75f, w - l, y + u * 0.75f, u, u, p);
            // stars twinkle on the way that is left
            for (int i = 0; i < 9; i++) {
                float sx = l + (w - l * 2) * (i + 0.5f) / 9f, sy = y + (i % 2 == 0 ? -5.5f : 5.5f) * u;
                if (sx > x + 9 * u) {
                    p.setColor(Ui.a(Ui.TEXT, Math.round(90 + 80 * (float) Math.sin(t * 3.1f + i * 2.3f))));
                    c.drawCircle(sx, sy, 0.8f * u, p);
                }
            }
            p.setColor(Ui.a(accent(), 0xA0));
            c.drawRoundRect(l, y - u * 0.75f, x, y + u * 0.75f, u, u, p);
            // comet tail: wide by the moon, a thread at the end
            float tail = Math.min(x - l, 52 * u);
            if (tail > u && fin == 0f) {
                path.rewind();
                path.moveTo(x - tail, y);
                path.lineTo(x, y - 5 * u);
                path.lineTo(x, y + 5 * u);
                path.close();
                if (trail == null || trailOf != accent()) {
                    trailOf = accent();
                    trail = new LinearGradient(0, 0, 1f, 0, Ui.a(trailOf, 0), Ui.a(trailOf, 0xB0), Shader.TileMode.CLAMP);
                }
                place.setScale(tail, 1f);
                place.postTranslate(x - tail, 0);
                trail.setLocalMatrix(place);
                p.setColor(0xFF000000);
                p.setShader(trail);
                c.drawPath(path, p);
                p.setShader(null);
            }
            ripple(c, x, y, 7 * u, w);
            c.save();
            // rolls over the thread
            c.rotate((x - l) / (6.5f * u) * 57.3f * 0.5f, x, y);
            moon(c, x, y, 6.5f * u, 1f);
            c.restore();
        }
    }

    /** The picture (or the moon) in a ring that closes; no words. */
    private static final class Ring extends SceneNotice {
        private final PathMeasure check = new PathMeasure();
        private final Path part = new Path();

        Ring(Context c) {
            super(c, 44, 44, 22);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            ground(c, w, h);
            float x = w / 2f, y = h / 2f, in = 15 * u, ring = 19 * u;
            if (pic != null) {
                p.setColor(0xFFFFFFFF);
                p.setShader(cover(x - in, y - in, in * 2, in * 2));
                c.drawCircle(x, y, in, p);
                p.setShader(null);
            } else {
                c.save();
                c.rotate(9f * (float) Math.sin(t * 1.3f), x, y);
                moon(c, x, y, 13 * u, now);
                c.restore();
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2 * u);
            p.setColor(Ui.a(Ui.TEXT, 0x20));
            c.drawCircle(x, y, ring, p);
            p.setColor(accent());
            r.set(x - ring, y - ring, x + ring, y + ring);
            c.drawArc(r, -90, 360 * now, false, p);
            if (fin == 0f && now > 0.04f) {
                // a light runs along what is already closed
                float lap = 360 * now, at = t * 0.55f % 1f;
                p.setColor(Ui.a(0xFFFFFFFF, Math.round(230 * (float) Math.sin(Math.PI * at))));
                c.drawArc(r, -90 + (lap - 14) * at, 14, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (fin > 0f && !bad) {
                // the check draws itself over the picture
                p.setColor(Ui.a(0xFF000000, Math.round(120 * Math.min(1f, fin * 2.5f))));
                c.drawCircle(x, y, in, p);
                path.rewind();
                path.moveTo(x - 6.5f * u, y + 0.5f * u);
                path.lineTo(x - 1.8f * u, y + 5 * u);
                path.lineTo(x + 7 * u, y - 4.8f * u);
                check.setPath(path, false);
                part.rewind();
                check.getSegment(0, check.getLength() * Math.min(1f, fin * 2f), part, true);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * u);
                p.setColor(0xFFFFFFFF);
                c.drawPath(part, p);
                p.setStyle(Paint.Style.FILL);
            }
            ripple(c, x, y, 6 * u, 22 * u);
        }
    }

    /** Only the number; the edge closes around it. */
    private static final class Count extends SceneNotice {
        private final Path way = new Path(), piece = new Path();
        private final PathMeasure measure = new PathMeasure();

        Count(Context c) {
            super(c, 78, 38, 19);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            // clockwise from the top middle, so that both sides meet there
            float e = 1.5f * u, d = h - e * 2;
            way.rewind();
            way.moveTo(w / 2f, e);
            way.lineTo(w - e - d / 2, e);
            way.arcTo(w - e - d, e, w - e, h - e, -90, 180, false);
            way.lineTo(e + d / 2, h - e);
            way.arcTo(e, e, e + d, h - e, 90, 180, false);
            way.close();
            measure.setPath(way, false);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            ground(c, w, h);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.75f * u);
            p.setColor(Ui.a(Ui.TEXT, 0x1C));
            c.drawPath(way, p);
            piece.rewind();
            measure.getSegment(0, measure.getLength() * now, piece, true);
            p.setColor(accent());
            c.drawPath(piece, p);
            float gone = measure.getLength() * now, spark = 12 * u;
            if (fin == 0f && gone > spark * 1.5f) {
                // a light runs along the edge that is already closed
                float at = t * 0.6f % 1f, from = (gone - spark) * at;
                piece.rewind();
                measure.getSegment(from, from + spark, piece, true);
                p.setColor(Ui.a(0xFFFFFFFF, Math.round(235 * (float) Math.sin(Math.PI * at))));
                c.drawPath(piece, p);
            }
            p.setStyle(Paint.Style.FILL);
            ripple(c, w / 2f, h / 2f, 4 * u, w * 0.7f);
            middle(c, w / 2f, h, w - 24 * u);
        }
    }

    /** The file name in a capsule that fills with color. */
    private static final class Name extends SceneNotice {
        Name(Context c) {
            super(c, 208, 36, 18);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            ground(c, w, h);
            p.setColor(Ui.a(accent(), Ui.light() ? 0x2C : 0x34));
            // two waves, one behind the other, that calm down when it fills
            for (int k = 0; k < 2; k++) {
                float high = 4 * u * Math.min(1f, (1f - now) * 6f) * Math.min(1f, now * 12f);
                float edge = w * now + (now < 1f ? k * 5 * u : 0);
                path.rewind();
                path.moveTo(0, 0);
                for (int i = 0; i <= 12; i++) {
                    float y = h * i / 12f;
                    path.lineTo(edge + high * (float) Math.sin(i * 0.52f + t * (3.4f - k) + k * 2f), y);
                }
                path.lineTo(0, h);
                path.close();
                c.drawPath(path, p);
            }
            ripple(c, w - 30 * u, h / 2f, 4 * u, w);
            float n = fit(14, 52 * u);
            digits(c, w - 14 * u - n, h / 2f + 5 * u);
            text(c, name, 16 * u, h / 2f + 4.5f * u, 13, Ui.medium(), Ui.TEXT, w - n - 42 * u, false);
        }
    }
}
