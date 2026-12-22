package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;

/** The download notices, small instruments of light, as if from a ship: thin strokes, neon and fixed-width digits. */
abstract class SceneNotice extends View {
    static final String[] NAMES = {"hologram", "reactor", "console", "signal", "warp", "decoder"};
    static final String[] NOTES = {"a beam builds the picture", "the core charges up", "cells light up", "a wave comes in", "light speed", "reads the file name"};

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
                return new Reactor(c);
            case 2:
                return new Console(c);
            case 3:
                return new Signal(c);
            case 4:
                return new Warp(c);
            case 5:
                return new Decoder(c);
            default:
                return new Hologram(c);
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
        ink.setTypeface(Typeface.MONOSPACE);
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

    private RadialGradient light;
    private int lightOf;

    /** Dark glass with a thin edge of light. */
    void glass(Canvas c, float w, float h) {
        p.setColor(Ui.light() ? MoonSky.mix(MoonSky.ground(), 0xFFFFFFFF, 0.4f) : MoonSky.mix(MoonSky.ground(), 0xFF000000, 0.45f));
        c.drawRect(0, 0, w, h, p);
        stroke(1f, Ui.a(accent(), 0x50));
        r.set(u / 2f, u / 2f, w - u / 2f, h - u / 2f);
        c.drawRoundRect(r, (round - 0.5f) * u, (round - 0.5f) * u, p);
        fill(accent());
    }

    /** A neon line: the light around it and the bright thread. */
    void neon(Canvas c, float x1, float y1, float x2, float y2, float wide) {
        stroke(wide * 4f, Ui.a(accent(), 0x40));
        c.drawLine(x1, y1, x2, y2, p);
        stroke(wide, bright());
        c.drawLine(x1, y1, x2, y2, p);
        fill(accent());
    }

    /** Thin strokes with round ends; back to filling with fill(). */
    void stroke(float wide, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(wide * u);
        p.setColor(color);
    }

    void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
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

    /** A beam goes up and leaves the picture behind it, as a hologram; without a picture, a globe of lines. No words. */
    private static final class Hologram extends SceneNotice {
        private LinearGradient beam;
        private int beamOf;

        Hologram(Context c) {
            super(c, 56, 56, 14);
        }

        /** Globe of lines that turns. */
        private void globe(Canvas c, float x, float y, float ball, int color) {
            stroke(1f, color);
            c.drawCircle(x, y, ball, p);
            for (int i = 0; i < 4; i++) {
                float k = (float) Math.cos(t * 0.8f + i * Math.PI / 4);
                r.set(x - ball * Math.abs(k), y - ball, x + ball * Math.abs(k), y + ball);
                c.drawOval(r, p);
            }
            for (int i = -1; i <= 1; i++) {
                float dy = i * ball * 0.5f, dx = (float) Math.sqrt(ball * ball - dy * dy);
                c.drawLine(x - dx, y + dy, x + dx, y + dy, p);
            }
            fill(color);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            float in = 10 * u, side = w - in * 2, y = h - in - side * now;
            // what is still missing: a net of points, or the globe very faint
            if (pic == null) {
                globe(c, w / 2f, h / 2f, side * 0.46f, Ui.a(Ui.TEXT, 0x28));
            } else {
                p.setColor(Ui.a(Ui.TEXT, 0x40));
                for (int i = 0; i < 25; i++) {
                    c.drawCircle(in + side * (i % 5 + 0.5f) / 5f, in + side * (i / 5 + 0.5f) / 5f, 0.6f * u, p);
                }
            }
            c.save();
            c.clipRect(0, y, w, h);
            if (pic == null) {
                globe(c, w / 2f, h / 2f, side * 0.46f, accent());
            } else {
                p.setColor(0xFFFFFFFF);
                p.setShader(cover(in, in, side, side));
                c.drawRoundRect(in, in, in + side, in + side, 5 * u, 5 * u, p);
                p.setShader(null);
                // hologram lines, gone when it is done
                float left = 1f - fin;
                p.setColor(Ui.a(accent(), Math.round(0x30 * left)));
                c.drawRoundRect(in, in, in + side, in + side, 5 * u, 5 * u, p);
                p.setColor(Ui.a(0xFF000000, Math.round(0x50 * left)));
                for (float at = in + (t * 5 * u) % (3 * u); at < in + side; at += 3 * u) {
                    c.drawRect(in, at, in + side, at + u, p);
                }
            }
            c.restore();
            if (fin == 0f) {
                if (beam == null || beamOf != accent()) {
                    beamOf = accent();
                    beam = new LinearGradient(0, 0, 0, 9 * u, Ui.a(beamOf, 0xA0), Ui.a(beamOf, 0), Shader.TileMode.CLAMP);
                }
                c.save();
                c.translate(0, y);
                p.setColor(0xFF000000);
                p.setShader(beam);
                c.drawRect(in, 0, in + side, Math.min(9 * u, h - in - y), p);
                p.setShader(null);
                c.restore();
                neon(c, in - 2 * u, y, in + side + 2 * u, y, 1.2f);
            }
            // the four corners of the sight; they open a little at the end
            float e = in - (3.5f + 1.5f * (float) Math.sin(Math.PI * fin)) * u, arm = 6 * u;
            stroke(1.4f, accent());
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? e : w - e, z = i < 2 ? e : h - e, dx = i % 2 == 0 ? arm : -arm, dz = i < 2 ? arm : -arm;
                path.rewind();
                path.moveTo(x + dx, z);
                path.lineTo(x, z);
                path.lineTo(x, z + dz);
                c.drawPath(path, p);
            }
            fill(accent());
        }
    }

    /** A core that charges: marks light up all around and two arcs turn inside. */
    private static final class Reactor extends SceneNotice {
        private static final int MARKS = 40;

        Reactor(Context c) {
            super(c, 58, 58, 29);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            float x = w / 2f, y = h / 2f, lit = now * MARKS;
            glow(c, x, y, 26 * u, Math.round(0x20 + 0x50 * now + 0x12 * (float) Math.sin(t * 3f)));
            for (int i = 0; i < MARKS; i++) {
                double a = Math.PI * 2 * i / MARKS - Math.PI / 2;
                float k = Math.max(0f, Math.min(1f, lit - i)), dx = (float) Math.cos(a), dy = (float) Math.sin(a);
                boolean head = fin == 0f && k > 0f && lit - i < 1.5f;
                stroke(head ? 2f : 1.4f, k > 0f ? head ? bright() : accent() : Ui.a(Ui.TEXT, 0x30));
                float from = (22.5f - 1.5f * k) * u;
                c.drawLine(x + dx * from, y + dy * from, x + dx * 25 * u, y + dy * 25 * u, p);
            }
            float ring = 17.5f * u, turn = t * 70f * (1f - fin);
            r.set(x - ring, y - ring, x + ring, y + ring);
            stroke(1.2f, Ui.a(accent(), 0xC0));
            c.drawArc(r, turn, 70 + 110 * fin, false, p);
            c.drawArc(r, turn + 180, 70 + 110 * fin, false, p);
            fill(accent());
            ripple(c, x, y, 17 * u, w * 0.6f);
            float n = fit(11, 27 * u);
            digits(c, x - n / 2f, y + 4 * u);
        }
    }

    /** The number and two rows of slanted cells that light up. */
    private static final class Console extends SceneNotice {
        private static final int CELLS = 14;

        Console(Context c) {
            super(c, 148, 38, 9);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            // a mark on the edge, like the tab of a panel
            neon(c, 1.5f * u, h / 2f - 6 * u, 1.5f * u, h / 2f + 6 * u, 1.4f);
            float n = fit(15, 44 * u);
            digits(c, 13 * u + (44 * u - n) / 2f, h / 2f + 5.2f * u);
            float l = 64 * u, step = (w - 12 * u - l) / CELLS, tall = 14 * u, top = (h - tall) / 2f, lit = now * CELLS;
            for (int i = 0; i < CELLS; i++) {
                float k = Math.max(0f, Math.min(1f, lit - i)), x = l + i * step;
                // a light passes over the cells that are already on
                float pass = fin == 0f ? Math.max(0f, 1f - Math.abs(t * 9f % (CELLS + 8) - i) / 2.5f) : (float) Math.sin(Math.PI * fin);
                path.rewind();
                path.moveTo(x + 3 * u, top);
                path.lineTo(x + 3 * u + step * 0.55f, top);
                path.lineTo(x + step * 0.55f, top + tall);
                path.lineTo(x, top + tall);
                path.close();
                p.setColor(Ui.a(Ui.TEXT, 0x22));
                c.drawPath(path, p);
                if (k > 0f) {
                    p.setColor(Ui.a(MoonSky.mix(accent(), bright(), pass), Math.round(255 * k)));
                    c.drawPath(path, p);
                }
            }
        }
    }

    /** A signal being received: its wave gets light up to where it already arrived. No words. */
    private static final class Signal extends SceneNotice {
        private static final int BARS = 31;

        Signal(Context c) {
            super(c, 136, 38, 19);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            float l = 17 * u, wide = w - l * 2, y = h / 2f, lit = now * BARS;
            for (int i = 0; i < BARS; i++) {
                float at = i / (BARS - 1f), x = l + wide * at, k = Math.max(0f, Math.min(1f, lit - i));
                float wave = 0.5f + 0.5f * (float) (Math.sin(i * 0.9f + t * 3.4f) * Math.sin(i * 0.37f - t * 1.9f));
                // taller at the newest part; at the end a last wave goes through it all
                float near = fin == 0f ? Math.max(0f, 1f - Math.abs(lit - i) / 6f) : 0f;
                float last = fin > 0f && !bad ? Math.max(0f, 1f - Math.abs(fin * 1.4f - at) * 5f) : 0f;
                float tall = (1.2f + k * (2f + 5f * wave * (1f - 0.6f * fin)) + 4f * near * k + 6f * last) * u;
                if (k > 0f && near + last > 0.3f) {
                    stroke(5f, Ui.a(accent(), 0x30));
                    c.drawLine(x, y - tall, x, y + tall, p);
                }
                stroke(1.6f, k > 0f ? MoonSky.mix(accent(), bright(), Math.max(near, last)) : Ui.a(Ui.TEXT, 0x38));
                c.drawLine(x, y - tall, x, y + tall, p);
            }
            fill(accent());
        }
    }

    /** Light speed: the streaks get longer the closer it is to arriving. */
    private static final class Warp extends SceneNotice {
        Warp(Context c) {
            super(c, 116, 42, 21);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            float x = w / 2f, y = h / 2f;
            c.save();
            c.translate(x, y);
            for (int i = 0; i < 46; i++) {
                double a = i * 2.39996;
                float dx = (float) Math.cos(a), dy = (float) Math.sin(a) * 0.62f;
                float at = (t * (0.35f + 0.25f * (i % 3)) + i * 0.617f) % 1f, far = 14 * u + at * at * 60 * u;
                float len = (1f + (3f + 24f * now) * at + 16f * (float) Math.sin(Math.PI * fin)) * u;
                stroke(0.7f + 0.9f * at, Ui.a(i % 4 == 0 ? bright() : accent(), Math.round(235 * Math.min(1f, at * 2.2f) * (1f - 0.65f * (fin >= 1f ? 1f : 0f)))));
                c.drawLine(dx * far, dy * far, dx * (far + len), dy * (far + len), p);
            }
            c.restore();
            fill(accent());
            ripple(c, x, y, 8 * u, w * 0.7f);
            float n = fit(15, w - 40 * u);
            digits(c, x - n / 2f, y + 5.2f * u);
        }
    }

    /** The file name being read: a cursor goes over it and the letter under it is still in code. */
    private static final class Decoder extends SceneNotice {
        private static final String CODE = "01<>/#*+=%&$";

        Decoder(Context c) {
            super(c, 204, 42, 10);
        }

        @Override
        void paint(Canvas c, float w, float h) {
            glass(c, w, h);
            float l = 14 * u, base = 20 * u, y = h - 11 * u;
            float n = fit(13, 50 * u);
            digits(c, w - l - n, base);
            ink.setTypeface(Typeface.MONOSPACE);
            ink.setTextSize(12 * u);
            String s = TextUtils.ellipsize(name, ink, w - n - l * 2 - 10 * u, TextUtils.TruncateAt.MIDDLE).toString();
            // calm notices (and the simple mode) show the name as it is
            int cursor = fin == 0f && t > 0.6f && !s.isEmpty() ? (int) (t * 9f) % (s.length() + 6) : -9;
            float x = l;
            for (int i = 0; i < s.length(); i++) {
                String real = s.substring(i, i + 1);
                boolean code = Character.isLetterOrDigit(real.charAt(0)) && (i == cursor || i == cursor - 1);
                ink.setColor(code ? accent() : Ui.TEXT);
                int k = ((int) (t * 18f) + i * 5) % CODE.length();
                c.drawText(code ? CODE.substring(k, k + 1) : real, x, base, ink);
                x += ink.measureText(real);
            }
            // the ruler: small marks, lit by the beam that goes through them
            int marks = 45;
            float wide = w - l * 2, head = l + wide * now;
            for (int i = 0; i < marks; i++) {
                float at = l + wide * i / (marks - 1f), tall = (i % 11 == 0 ? 3f : 1.6f) * u;
                stroke(1f, at <= head ? accent() : Ui.a(Ui.TEXT, 0x34));
                c.drawLine(at, y - tall, at, y + tall, p);
            }
            glow(c, head, y, 9 * u, 0x90);
            neon(c, head, y - 4.5f * u, head, y + 4.5f * u, 1.4f);
            ripple(c, head, y, 3 * u, w);
        }
    }
}
