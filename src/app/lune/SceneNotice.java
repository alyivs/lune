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

/** The download notices, each a tiny scene of the night sky that the download completes. */
abstract class SceneNotice extends View {
    static final String[] NAMES = {"planet", "eclipse", "moonrise", "stars", "aurora", "comet"};
    static final String[] NOTES = {"a ring closes around it", "the sun is covered", "the moon comes up", "a constellation is drawn", "lights cross the sky", "flies under the name"};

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
                return new Eclipse(c);
            case 2:
                return new Moonrise(c);
            case 3:
                return new Stars(c);
            case 4:
                return new Aurora(c);
            case 5:
                return new Comet(c);
            default:
                return new Planet(c);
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
        return Store.flag(c, "dl_motion", true) && !Store.simple(c) && Motion.moving();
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

    private LinearGradient air;
    private int airOf;
    private RadialGradient light;
    private int lightOf;

    /** The sky at the top of the notice; it gets darker down to the ground colour. */
    int high() {
        return Ui.light() ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.30f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.20f);
    }

    void sky(Canvas c, float w, float h) {
        int top = high();
        if (air == null || airOf != top) {
            airOf = top;
            air = new LinearGradient(0, 0, 0, h, top, MoonSky.ground(), Shader.TileMode.CLAMP);
        }
        p.setColor(0xFF000000);
        p.setShader(air);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    /** A thin edge of light, so that the notice stands out on any page. */
    void rim(Canvas c, float w, float h) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(u);
        p.setColor(Ui.a(accent(), 0x48));
        r.set(u / 2f, u / 2f, w - u / 2f, h - u / 2f);
        c.drawRoundRect(r, (round - 0.5f) * u, (round - 0.5f) * u, p);
        p.setStyle(Paint.Style.FILL);
    }

    void glow(Canvas c, float x, float y, float radius, int alpha) {
        if (light == null || lightOf != accent()) {
            lightOf = accent();
            light = new RadialGradient(0, 0, 1f, Ui.a(lightOf, 0xFF), Ui.a(lightOf, 0), Shader.TileMode.CLAMP);
        }
        c.save();
        c.translate(x, y);
        c.scale(radius, radius);
        p.setColor(0xFF000000);
        p.setAlpha(Math.max(0, Math.min(255, alpha)));
        p.setShader(light);
        c.drawCircle(0, 0, 1f, p);
        p.setShader(null);
        c.restore();
    }

    /** The lightest tone of the notice: what shines. */
    int bright() {
        return Ui.light() ? accent() : MoonSky.mix(accent(), 0xFFFFFFFF, 0.72f);
    }

    /** Fixed little stars that twinkle; places come in pairs, from 0 to 1. */
    void twinkle(Canvas c, float w, float h, float[] places, float strength) {
        for (int i = 0; i + 1 < places.length; i += 2) {
            float a = 0.55f + 0.45f * (float) Math.sin(t * 2.2f + i * 1.7f);
            p.setColor(Ui.a(Ui.TEXT, Math.round(200 * a * strength)));
            c.drawCircle(places[i] * w, places[i + 1] * h, (i % 4 == 0 ? 0.9f : 0.6f) * u, p);
        }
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

    /** The picture is a planet; its ring closes with the download, passing in front and then behind. No words. */
    private static final class Planet extends SceneNotice {
        private static final float[] SKY = {0.12f, 0.3f, 0.24f, 0.8f, 0.84f, 0.2f, 0.9f, 0.7f, 0.68f, 0.88f};
        private RadialGradient shade;

        Planet(Context c) {
            super(c, 80, 48, 24);
        }

        /** Half of the ring: the one in front of the planet or the one behind. */
        private void half(Canvas c, float rx, float ry, boolean front) {
            r.set(-rx, -ry, rx, ry);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f * u);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setColor(Ui.a(Ui.TEXT, front ? 0x38 : 0x20));
            c.drawArc(r, front ? 0 : 180, 180, false, p);
            float part = Math.max(0f, Math.min(1f, front ? now * 2f : now * 2f - 1f));
            if (part > 0f) {
                p.setColor(front ? accent() : Ui.a(accent(), 0xA0));
                c.drawArc(r, front ? 0 : 180, 180 * part, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            // the small moon that draws the ring
            if (fin == 0f && (now < 0.5f) == front) {
                double a = Math.PI * 2 * now;
                float x = rx * (float) Math.cos(a), y = ry * (float) Math.sin(a);
                glow(c, x, y, 7 * u, 0xC0);
                p.setColor(bright());
                c.drawCircle(x, y, 2.3f * u, p);
            }
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            twinkle(c, w, h, SKY, 0.8f);
            float body = 13.5f * u, rx = 28 * u, ry = 7.5f * u;
            c.save();
            c.translate(w / 2f, h / 2f);
            glow(c, 0, 0, 25 * u, Math.round((0x48 + 0x48 * now) * (1f + 0.15f * (float) Math.sin(t * 2f))));
            float tilt = -17f + 3f * (float) Math.sin(t * 0.9f);
            c.rotate(tilt);
            half(c, rx, ry, false);
            c.rotate(-tilt);
            if (pic != null) {
                p.setColor(0xFFFFFFFF);
                p.setShader(cover(-body, -body, body * 2, body * 2));
                c.drawCircle(0, 0, body, p);
                if (shade == null) {
                    shade = new RadialGradient(-body * 0.4f, -body * 0.45f, body * 1.75f,
                            new int[]{0x38FFFFFF, 0x00000000, 0xB8000000}, new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP);
                }
                p.setShader(shade);
                c.drawCircle(0, 0, body, p);
                p.setShader(null);
            } else {
                moon(c, 0, 0, body, 1f);
            }
            c.rotate(tilt);
            half(c, rx, ry, true);
            c.restore();
            ripple(c, w / 2f, h / 2f, body, w * 0.6f);
            rim(c, w, h);
        }
    }

    /** The moon covers the sun; when it is done only the crown is left, with the diamond flash. */
    private static final class Eclipse extends SceneNotice {
        Eclipse(Context c) {
            super(c, 108, 44, 22);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            float x = h / 2f + 2 * u, y = h / 2f, sun = 10.5f * u;
            glow(c, x, y, (21 + 5 * now) * u, Math.round(0x70 + 0x70 * now));
            // the crown grows as the light goes away
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.1f * u);
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI * 2 / 28 + t * 0.18f;
                float wave = 0.5f + 0.5f * (float) Math.sin(i * 2.4f + t * 2f);
                float from = sun + 1.6f * u, to = from + (1f + (1.5f + 4.5f * now) * wave) * u;
                p.setColor(Ui.a(accent(), Math.round(70 + 150 * now * (0.4f + 0.6f * wave))));
                float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
                c.drawLine(x + dx * from, y + dy * from, x + dx * to, y + dy * to, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(bright());
            c.drawCircle(x, y, sun, p);
            path.rewind();
            path.addCircle(x, y, sun, Path.Direction.CW);
            c.save();
            c.clipPath(path);
            p.setColor(Ui.light() ? MoonSky.mix(Ui.TEXT, Ui.HONEY, 0.25f) : MoonSky.mix(Ui.DEEP, 0xFF000000, 0.35f));
            c.drawCircle(x - sun * 2.05f * (1f - now), y, sun * 1.01f, p);
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * u);
            p.setColor(bright());
            c.drawCircle(x, y, sun, p);
            p.setStyle(Paint.Style.FILL);
            if (fin > 0f && !bad) {
                float flash = fin < 1f ? (float) Math.sin(Math.PI * Math.min(1f, fin * 1.3f)) : 0f;
                float size = 0.35f + 0.65f * Math.max(0f, flash), dx = x + sun * 0.7f, dy = y - sun * 0.7f;
                glow(c, dx, dy, 13 * u * size, 0xFF);
                p.setColor(Ui.light() ? accent() : 0xFFFFFFFF);
                c.drawCircle(dx, dy, 2.6f * u * size, p);
            }
            ripple(c, x, y, sun, w);
            middle(c, (h + 6 * u + w - 14 * u) / 2f, h, w - h - 18 * u);
            rim(c, w, h);
        }
    }

    /** The moon comes up from behind the hills, and the stars with it. */
    private static final class Moonrise extends SceneNotice {
        private static final float[] SKY = {0.1f, 0.3f, 0.2f, 0.16f, 0.46f, 0.18f, 0.55f, 0.42f, 0.7f, 0.14f, 0.82f, 0.2f, 0.92f, 0.38f};

        Moonrise(Context c) {
            super(c, 124, 46, 23);
        }

        private void hills(Canvas c, float w, float h, float top, float tall, float wide, float from, int color) {
            path.rewind();
            path.moveTo(0, h);
            for (int i = 0; i <= 24; i++) {
                float x = w * i / 24f;
                path.lineTo(x, top - tall * (float) Math.sin(from + i / 24f * wide));
            }
            path.lineTo(w, h);
            path.close();
            p.setColor(color);
            c.drawPath(path, p);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            twinkle(c, w, h, SKY, 0.25f + 0.75f * now);
            float x = w * (0.18f + 0.12f * now), y = h * (0.98f - 0.54f * now);
            glow(c, x, y, 30 * u, Math.round(0x50 + 0x60 * now));
            moon(c, x, y, 10.5f * u, 1f);
            ripple(c, x, y, 10 * u, w);
            int low = MoonSky.ground();
            hills(c, w, h, h * 0.86f, 3.2f * u, 7.5f, 0.6f, MoonSky.mix(low, accent(), Ui.light() ? 0.42f : 0.34f));
            hills(c, w, h, h * 0.95f, 3f * u, 5.2f, 3.4f, MoonSky.mix(low, accent(), Ui.light() ? 0.62f : 0.16f));
            float n = fit(17, w * 0.42f);
            digits(c, w * 0.70f - n / 2f, h * 0.44f + 5.5f * u);
            rim(c, w, h);
        }
    }

    /** The Big Dipper, joined star by star. */
    private static final class Stars extends SceneNotice {
        private static final float[] AT = {0f, 0.22f, 0.2f, 0.06f, 0.37f, 0.27f, 0.55f, 0.42f, 0.62f, 0.86f, 0.93f, 0.94f, 1f, 0.45f};
        private final Path way = new Path(), piece = new Path();
        private final PathMeasure measure = new PathMeasure();
        private final float[] reach = new float[7], spot = new float[2];

        Stars(Context c) {
            super(c, 142, 44, 22);
        }

        private float x(int i) {
            return 18 * u + AT[i * 2] * 54 * u;
        }

        private float y(int i) {
            return 9 * u + AT[i * 2 + 1] * 26 * u;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            way.rewind();
            way.moveTo(x(0), y(0));
            float gone = 0f;
            for (int i = 1; i < 7; i++) {
                way.lineTo(x(i), y(i));
                gone += (float) Math.hypot(x(i) - x(i - 1), y(i) - y(i - 1));
                reach[i] = gone;
            }
            // the bowl closes
            way.lineTo(x(3), y(3));
            measure.setPath(way, false);
            for (int i = 1; i < 7; i++) {
                reach[i] /= measure.getLength();
            }
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(u);
            p.setColor(Ui.a(Ui.TEXT, 0x1E));
            c.drawPath(way, p);
            float gone = measure.getLength() * now;
            piece.rewind();
            measure.getSegment(0, gone, piece, true);
            p.setStrokeWidth(1.5f * u);
            p.setColor(accent());
            c.drawPath(piece, p);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 7; i++) {
                // each star lights up with a small jump
                float k = Math.max(0f, Math.min(1f, (now - reach[i]) * 14f + (i == 0 ? 0.3f : 0f)));
                if (k > 0f) {
                    float beat = 1f + 0.18f * (float) Math.sin(t * 2.6f + i * 1.9f);
                    glow(c, x(i), y(i), 7.5f * u * k * beat * (1f + 0.7f * (float) Math.sin(Math.PI * fin)), 0xB0);
                    p.setColor(bright());
                    c.drawCircle(x(i), y(i), (1.2f + 1.2f * k + 0.9f * (float) Math.sin(Math.PI * k)) * u, p);
                } else {
                    p.setColor(Ui.a(Ui.TEXT, 0x70));
                    c.drawCircle(x(i), y(i), 1.2f * u, p);
                }
            }
            if (fin == 0f && now > 0f && measure.getPosTan(gone, spot, null)) {
                glow(c, spot[0], spot[1], 6 * u, 0xE0);
                p.setColor(Ui.light() ? accent() : 0xFFFFFFFF);
                c.drawCircle(spot[0], spot[1], 1.6f * u, p);
            }
            ripple(c, x(3), y(3), 4 * u, w);
            middle(c, (86 * u + w - 14 * u) / 2f, h, w - 100 * u);
            rim(c, w, h);
        }
    }

    /** Curtains of light that cross the sky from one side to the other. */
    private static final class Aurora extends SceneNotice {
        private static final float[] SKY = {0.1f, 0.24f, 0.26f, 0.14f, 0.42f, 0.26f, 0.63f, 0.13f, 0.78f, 0.28f, 0.9f, 0.16f, 0.7f, 0.74f, 0.88f, 0.66f};
        private final LinearGradient[] veil = new LinearGradient[2];
        private final Matrix place = new Matrix();
        private int veilOf;

        Aurora(Context c) {
            super(c, 132, 44, 22);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            twinkle(c, w, h, SKY, 0.8f);
            if (veil[0] == null || veilOf != accent()) {
                veilOf = accent();
                int[] tones = {accent(), bad ? accent() : MoonSky.mix(Ui.PINK, Ui.BLUSH, 0.5f)};
                for (int k = 0; k < 2; k++) {
                    veil[k] = new LinearGradient(0, 0, 0, 1f, new int[]{Ui.a(tones[k], 0), Ui.a(tones[k], 0x90), Ui.a(tones[k], 0xFF), Ui.a(tones[k], 0)},
                            new float[]{0f, 0.45f, 0.86f, 1f}, Shader.TileMode.CLAMP);
                }
            }
            int strips = 66;
            float wide = w / strips, front = now * 1.12f;
            for (int k = 1; k >= 0; k--) {
                for (int i = 0; i < strips; i++) {
                    float at = (i + 0.5f) / strips;
                    // the front of the light fades out instead of being cut
                    float near = Math.max(0f, Math.min(1f, (front - at) * 8f));
                    if (near <= 0f) {
                        break;
                    }
                    float fold = (float) Math.sin(at * 9f + t * (0.9f + k * 0.4f) + k * 2f);
                    float ray = 0.5f + 0.5f * (float) Math.sin(at * 41f - t * 1.7f + k * 3f + fold * 2f);
                    float low = h * (0.80f - k * 0.10f + 0.10f * fold), tall = h * (0.42f + 0.26f * ray);
                    place.setScale(1f, tall);
                    place.postTranslate(0, low - tall);
                    veil[k].setLocalMatrix(place);
                    p.setColor(0xFF000000);
                    p.setAlpha(Math.round((Ui.light() ? 165 : 180) * near * (0.35f + 0.65f * ray) + 70 * near * (float) Math.sin(Math.PI * fin)));
                    p.setShader(veil[k]);
                    c.drawRect(i * wide, low - tall, (i + 1) * wide, low, p);
                }
            }
            p.setShader(null);
            ripple(c, w / 2f, h / 2f, 6 * u, w * 0.7f);
            middle(c, w / 2f, h, w - 30 * u);
            rim(c, w, h);
        }
    }

    /** The file name, with a comet flying under it. */
    private static final class Comet extends SceneNotice {
        private final Matrix place = new Matrix();
        private LinearGradient trail;
        private int trailOf;

        Comet(Context c) {
            super(c, 208, 44, 22);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            sky(c, w, h);
            float l = 20 * u, y = h - 11 * u, x = l + (w - l * 2) * now;
            p.setColor(Ui.a(Ui.TEXT, 0x1E));
            c.drawRoundRect(l, y - u * 0.5f, w - l, y + u * 0.5f, u, u, p);
            if (x - l > u) {
                if (trail == null || trailOf != accent()) {
                    trailOf = accent();
                    trail = new LinearGradient(0, 0, 1f, 0, Ui.a(trailOf, 0x30), trailOf, Shader.TileMode.CLAMP);
                }
                place.setScale(x - l, 1f);
                place.postTranslate(l, 0);
                trail.setLocalMatrix(place);
                path.rewind();
                path.moveTo(l, y);
                path.lineTo(x, y - 2 * u);
                path.lineTo(x, y + 2 * u);
                path.close();
                p.setColor(0xFF000000);
                p.setShader(trail);
                c.drawPath(path, p);
                p.setShader(null);
                // dust left behind
                for (int i = 0; fin == 0f && i < 7; i++) {
                    float age = (t * 0.8f + i / 7f) % 1f, dx = x - age * Math.min(x - l, 46 * u);
                    p.setColor(Ui.a(bright(), Math.round(220 * (1f - age))));
                    c.drawCircle(dx, y + (i % 2 == 0 ? -1 : 1) * (1.5f + 3.5f * age) * u, (1.1f - 0.6f * age) * u, p);
                }
            }
            glow(c, x, y, (9 + 1.2f * (float) Math.sin(t * 6f)) * u, 0xD0);
            p.setColor(bright());
            c.drawCircle(x, y, 2.6f * u, p);
            ripple(c, x, y, 3 * u, w);
            float n = fit(15, 54 * u);
            digits(c, w - l - n, 22 * u);
            text(c, name, l, 21.5f * u, 13, Ui.medium(), Ui.TEXT, w - n - l * 2 - 10 * u, false);
            rim(c, w, h);
        }
    }
}
