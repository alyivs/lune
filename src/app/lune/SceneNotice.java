package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Download notices that are a little scene: kitty, orbit and eclipse. */
abstract class SceneNotice extends View {
    protected final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    protected final Path path = new Path();
    protected final RectF r = new RectF();
    private final Matrix m = new Matrix();

    protected Bitmap pic;
    protected String number = "";
    /** Size in MB, for the scenes that show it. */
    String bytes = "";
    protected float now, u;
    protected boolean bad, done;
    protected long time;
    /** Seconds since it finished. */
    protected float since;
    private float target;
    private long doneAt;
    /** Bitmap shader cached per picture: `disc` used to create one on every animation frame (position lives in the matrix). */
    private BitmapShader skin;
    private Bitmap skinPic;

    private SceneNotice(Context c) {
        super(c);
        u = Ui.dp(c, 1);
    }

    /** look: 5 kitty, 6 orbit, 7 eclipse. */
    static SceneNotice of(Context c, int look) {
        switch (look) {
            case 5:
                return new Cat(c);
            case 6:
                return new Orbit(c);
            case 7:
                return new Eclipse(c);
            default:
                return null;
        }
    }

    void set(Bitmap pic, String number, float part, boolean bad, boolean done) {
        if (this.pic == pic && this.bad == bad && this.done == done && this.target == part
                && this.number.equals(number)) {
            return;
        }
        this.pic = pic;
        this.number = number;
        this.target = part;
        this.bad = bad;
        if (done && !this.done) {
            doneAt = android.os.SystemClock.uptimeMillis();
        }
        this.done = done;
        invalidate();
    }

    /** Stopped at a point, for the choice thumbnail. */
    void still(Bitmap pic, float part) {
        bytes = "3 MB/8 MB";
        set(pic, (int) (part * 100) + "%", part, false, false);
        now = part;
    }

    protected abstract void scene(Canvas c, float w, float h);

    /** Scene size, in dp. */
    int wide() {
        return 180;
    }

    int tall() {
        return 124;
    }

    @Override
    protected void onDraw(Canvas c) {
        time = android.os.SystemClock.uptimeMillis();
        now += (target - now) * 0.1f;
        if (Math.abs(target - now) < 0.003f) {
            now = target;
        }
        since = done ? (time - doneAt) / 1000f : 0f;
        scene(c, getWidth(), getHeight());
        // While detached (notice hidden, thumbnail off-screen) the delayed post just piles up in the view queue.
        if ((!done || since < 1.6f || now != target) && isAttachedToWindow()) {
            postInvalidateDelayed(32);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        invalidate();
    }

    protected final void box(Canvas c, float l, float t, float rr, float b, float round, int color) {
        p.setColor(color);
        r.set(l, t, rr, b);
        c.drawRoundRect(r, round, round, p);
    }

    protected final void text(Canvas c, String s, float x, float y, float size, int color, Typeface face) {
        p.setTypeface(face);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y - (p.ascent() + p.descent()) / 2f, p);
        p.setTypeface(Typeface.DEFAULT);
    }

    /** The picture in a circle; without it, a disc with the arrow. */
    protected final void disc(Canvas c, float x, float y, float rad, int empty) {
        if (rad <= 0) {
            return;
        }
        if (pic == null) {
            p.setColor(empty);
            c.drawCircle(x, y, rad, p);
            text(c, "⇣", x, y, rad, 0xFFFFFFFF, Typeface.DEFAULT);
            return;
        }
        if (skin == null || skinPic != pic) {
            skin = new BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            skinPic = pic;
        }
        float scale = 2 * rad / Math.min(pic.getWidth(), pic.getHeight());
        m.setScale(scale, scale);
        m.postTranslate(x - pic.getWidth() * scale / 2f, y - rad - (pic.getHeight() * scale - 2 * rad) * 0.25f);
        skin.setLocalMatrix(m);
        p.setColor(0xFFFFFFFF);
        p.setShader(skin);
        c.drawCircle(x, y, rad, p);
        p.setShader(null);
    }

    protected final String result(String ok) {
        return done ? bad ? "✕" : ok : number;
    }

    // ---- kitty: a sitting cat seen from the front; a paw slides along the progress bar ----
    private static final class Cat extends SceneNotice {
        private static final int FUR = 0xFFF5A65B, STRIPE = 0xFFD9823A, CREAM = 0xFFFFF1DC, DARK = 0xFF3B2418;
        private LinearGradient furGrad;
        private float furH = -1f;
        private LinearGradient barGrad;
        private float barW = -1f;
        private boolean barBad;

        Cat(Context c) {
            super(c);
        }

        @Override
        protected void scene(Canvas c, float w, float h) {
            box(c, 4 * u, 4 * u, w - 4 * u, h - 4 * u, 24 * u, 0xF21F1826);
            float cx = w / 2;
            boolean asleep = done && !bad;
            float breathe = asleep ? (float) Math.sin(time / 450.0) * 1.2f * u : 0f;
            float wag = bad ? 0f : (float) Math.sin(time / 260.0) * 2.5f * u;
            if (furGrad == null || furH != h) {
                furH = h;
                furGrad = new LinearGradient(0, 26 * u, 0, 98 * u,
                        new int[]{0xFFFFC98A, FUR}, null, Shader.TileMode.CLAMP);
            }
            // tail curling up on the right, behind the body
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(5 * u);
            p.setColor(FUR);
            path.reset();
            path.moveTo(cx + 24 * u, 92 * u);
            path.cubicTo(cx + 40 * u, 92 * u, cx + 42 * u, 70 * u + wag, cx + 31 * u, 62 * u + wag);
            c.drawPath(path, p);
            p.setStrokeWidth(5 * u);
            p.setColor(STRIPE);
            c.drawLine(cx + 36 * u, 69 * u + wag, cx + 31 * u, 62 * u + wag, p);
            // sitting body and cream chest
            float by = 86 * u + breathe * 0.4f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(furGrad);
            r.set(cx - 30 * u, by - 20 * u, cx + 30 * u, by + 20 * u);
            c.drawOval(r, p);
            p.setShader(null);
            p.setColor(CREAM);
            r.set(cx - 17 * u, by - 4 * u, cx + 17 * u, by + 18 * u);
            c.drawOval(r, p);
            // ears (behind the head)
            for (int s = -1; s <= 1; s += 2) {
                float hy = 50 * u + breathe * 0.5f;
                path.reset();
                path.moveTo(cx + s * 26 * u, hy - 10 * u);
                path.lineTo(cx + s * 21 * u, hy - 30 * u);
                path.lineTo(cx + s * 8 * u, hy - 18 * u);
                path.close();
                p.setShader(furGrad);
                c.drawPath(path, p);
                p.setShader(null);
                path.reset();
                path.moveTo(cx + s * 22 * u, hy - 13 * u);
                path.lineTo(cx + s * 20 * u, hy - 24 * u);
                path.lineTo(cx + s * 13 * u, hy - 17 * u);
                path.close();
                p.setColor(0xFFFFC7D1);
                c.drawPath(path, p);
            }
            // head
            float hy = 50 * u + breathe * 0.5f;
            p.setShader(furGrad);
            r.set(cx - 29 * u, hy - 24 * u, cx + 29 * u, hy + 24 * u);
            c.drawOval(r, p);
            p.setShader(null);
            // forehead stripes
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(STRIPE);
            for (int s = -1; s <= 1; s++) {
                c.drawLine(cx + s * 9 * u, hy - 20 * u, cx + s * 9 * u, hy - 12 * u, p);
            }
            // muzzle
            p.setStyle(Paint.Style.FILL);
            p.setColor(CREAM);
            r.set(cx - 13 * u, hy + 1 * u, cx + 13 * u, hy + 19 * u);
            c.drawOval(r, p);
            // eyes: happy arcs when asleep (or blinking), otherwise open dots
            boolean blink = asleep || (!bad && (time % 3800L) < 130L);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * u);
            p.setColor(DARK);
            if (blink) {
                for (int s = -1; s <= 1; s += 2) {
                    r.set(cx + s * 11 * u - 5 * u, hy - 6 * u, cx + s * 11 * u + 5 * u, hy + 4 * u);
                    c.drawArc(r, 180, 180, false, p);
                }
            } else {
                p.setStyle(Paint.Style.FILL);
                for (int s = -1; s <= 1; s += 2) {
                    c.drawCircle(cx + s * 11 * u, hy - 1 * u, 2.3f * u, p);
                    p.setColor(0xFFFFFFFF);
                    c.drawCircle(cx + s * 11 * u - 0.8f * u, hy - 1.8f * u, 0.8f * u, p);
                    p.setColor(DARK);
                }
            }
            // nose and mouth
            p.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(cx - 3 * u, hy + 8 * u);
            path.lineTo(cx + 3 * u, hy + 8 * u);
            path.lineTo(cx, hy + 11.5f * u);
            path.close();
            p.setColor(0xFFF28BA8);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * u);
            p.setColor(DARK);
            for (int s = -1; s <= 1; s += 2) {
                r.set(cx + s * 5 * u - 5 * u, hy + 10 * u, cx + s * 5 * u + 5 * u, hy + 18 * u);
                c.drawArc(r, 15, 150, false, p);
            }
            // whiskers and blush
            p.setStrokeWidth(1.1f * u);
            p.setColor(Ui.a(DARK, 0x80));
            for (int s = -1; s <= 1; s += 2) {
                c.drawLine(cx + s * 12 * u, hy + 9 * u, cx + s * 29 * u, hy + 5 * u, p);
                c.drawLine(cx + s * 12 * u, hy + 11 * u, cx + s * 30 * u, hy + 11 * u, p);
                c.drawLine(cx + s * 12 * u, hy + 13 * u, cx + s * 29 * u, hy + 17 * u, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.a(0xFFFF9DB0, 0x8C));
            for (int s = -1; s <= 1; s += 2) {
                r.set(cx + s * 20 * u - 5 * u, hy + 8 * u, cx + s * 20 * u + 5 * u, hy + 14 * u);
                c.drawOval(r, p);
            }
            // front paws at the base of the chest
            p.setColor(CREAM);
            for (int s = -1; s <= 1; s += 2) {
                r.set(cx + s * 13 * u - 8 * u, by + 14 * u, cx + s * 13 * u + 8 * u, by + 22 * u);
                c.drawOval(r, p);
                p.setStrokeWidth(1f * u);
                p.setColor(STRIPE);
                c.drawLine(cx + s * 13 * u, by + 16 * u, cx + s * 13 * u, by + 20 * u, p);
                p.setColor(CREAM);
            }
            // sleeping z's
            if (asleep) {
                for (int i = 0; i < 2; i++) {
                    float k = (time / 1600f + i / 2f) % 1f;
                    text(c, "z", cx + 34 * u + 10 * k * u, hy - 18 * u - 16 * k * u, (8 + 5 * k) * u,
                            Ui.a(0xFFFFFFFF, (int) (255 * (1 - k))), Typeface.DEFAULT_BOLD);
                }
            }
            // progress bar with a paw-print knob riding the filled end
            float floor = 102 * u, from = 24 * u, to = w - 24 * u;
            float fx = from + (to - from) * (done && !bad ? 1f : now);
            box(c, from - 6 * u, floor, to + 6 * u, floor + 7 * u, 3.5f * u, 0x33FFFFFF);
            if (bad) {
                box(c, from - 6 * u, floor, Math.max(from, fx), floor + 7 * u, 3.5f * u, 0xFFFF5470);
            } else {
                if (barGrad == null || barW != w || barBad != bad) {
                    barW = w;
                    barBad = bad;
                    barGrad = new LinearGradient(from, 0, to, 0, new int[]{Ui.HONEY, Ui.BLUSH}, null, Shader.TileMode.CLAMP);
                }
                p.setShader(barGrad);
                r.set(from - 6 * u, floor, Math.max(from + 4 * u, fx), floor + 7 * u);
                c.drawRoundRect(r, 3.5f * u, 3.5f * u, p);
                p.setShader(null);
            }
            float px = Math.max(from + 7 * u, Math.min(to - 7 * u, fx));
            float py = floor + 3.5f * u;
            p.setColor(0xFFFFFFFF);
            c.drawCircle(px, py, 7 * u, p);
            p.setColor(0xFFFF9DB0);
            r.set(px - 2.8f * u, py - 0.5f * u, px + 2.8f * u, py + 3.5f * u);
            c.drawOval(r, p);
            c.drawCircle(px - 4 * u, py + 2 * u, 1.4f * u, p);
            c.drawCircle(px, py + 1 * u, 1.4f * u, p);
            c.drawCircle(px + 4 * u, py + 2 * u, 1.4f * u, p);
            text(c, result("✓"), w / 2, 118 * u, 12 * u, CREAM, Typeface.DEFAULT_BOLD);
        }
    }

    // ---- orbit: a small moon circles the picture while the ring fills ----
    private static final class Orbit extends SceneNotice {
        private RadialGradient base;
        private float baseCx, baseCy, baseU;

        Orbit(Context c) {
            super(c);
        }

        @Override
        protected void scene(Canvas c, float w, float h) {
            float cx = w / 2, cy = 54 * u;
            if (base == null || baseCx != cx || baseCy != cy || baseU != u) {
                base = new RadialGradient(cx, cy, 80 * u, new int[]{Ui.a(Ui.HONEY, 0x24), Ui.a(Ui.HONEY, 0x0A), 0x00000000},
                        new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP);
                baseCx = cx;
                baseCy = cy;
                baseU = u;
            }
            p.setShader(base);
            c.drawCircle(cx, cy, 80 * u, p);
            p.setShader(null);
            // sparse twinkling stars
            for (int i = 0; i < 14; i++) {
                double a = i * 2.399963;
                float dist = (30 + (i * 17) % 52) * u;
                float x = cx + (float) Math.cos(a) * dist * 1.5f;
                float y = cy + (float) Math.sin(a) * dist * 0.62f;
                float tw = 0.25f + 0.75f * Math.abs((float) Math.sin(time / 620.0 + i * 1.31));
                p.setColor(Ui.a(i % 3 == 0 ? Ui.BLUSH : Ui.TEXT, (int) (0xCC * tw)));
                c.drawCircle(x, y, (0.9f + (i % 3) * 0.4f) * u, p);
            }
            float rad = 20 * u;
            // progress ring around the planet
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.a(Ui.TEXT, 0x26));
            c.drawCircle(cx, cy, rad + 7 * u, p);
            p.setColor(bad ? 0xFFFF5470 : Ui.HONEY);
            r.set(cx - rad - 7 * u, cy - rad - 7 * u, cx + rad + 7 * u, cy + rad + 7 * u);
            c.drawArc(r, -90, 360 * (done && !bad ? 1f : now), false, p);
            p.setStyle(Paint.Style.FILL);
            disc(c, cx, cy, rad, 0xFF3A1F6E);
            // tilted orbit: ellipse stroke, a trail and the moon riding on it by progress
            float rx = 62 * u, ry = rx * 0.30f;
            c.save();
            c.translate(cx, cy);
            c.rotate(-10f);
            RectF orb = new RectF(-rx, -ry, rx, ry);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * u);
            p.setColor(Ui.a(Ui.BLUSH, 0x73));
            c.drawOval(orb, p);
            float ang = (float) (-2.2 + (done && !bad ? 1f : now) * 4.4);
            path.reset();
            path.addArc(orb, (float) Math.toDegrees(ang) - 42, 42);
            p.setStrokeWidth(2.2f * u);
            p.setColor(Ui.a(Ui.BLUSH, 0x59));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            float mx = rx * (float) Math.cos(ang), my = ry * (float) Math.sin(ang);
            p.setColor(bad ? 0xFFFF8E9B : Ui.BLUSH);
            c.drawCircle(mx, my, 4.5f * u, p);
            p.setColor(0x66FFFFFF);
            c.drawCircle(mx - 1.5f * u, my - 1.5f * u, 1.6f * u, p);
            c.restore();
            // soft flash when it lands
            if (done && !bad && since < 1.1f) {
                float k = Math.min(1f, since / 1.1f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.5f * u * (1 - k));
                p.setColor(Ui.a(Ui.BLUSH, (int) (0xB3 * (1 - k))));
                c.drawCircle(cx, cy, rad + 10 * u + 22 * u * k, p);
                p.setStyle(Paint.Style.FILL);
            }
            box(c, cx - 30 * u, 99 * u, cx + 30 * u, 119 * u, 10 * u, 0xF20B0620);
            text(c, result("✓"), cx, 109 * u, 12.5f * u, 0xFFFFFFFF, Ui.sansLightBold());
        }
    }

    // ---- eclipse: a clean glass pill; a thin shadow outline slides off a small sun ----
    private static final class Eclipse extends SceneNotice {
        private LinearGradient sunGrad;
        private int sunTheme = -1;
        private boolean sunBad;
        private LinearGradient borderGrad;
        private float borderW = -1f;
        private int borderTheme = -1;
        private LinearGradient barGrad;
        private float barW = -1f;
        private int barTheme = -1;
        private boolean barBad;

        Eclipse(Context c) {
            super(c);
        }

        @Override
        int wide() {
            return 180;
        }

        @Override
        int tall() {
            return 64;
        }

        @Override
        protected void scene(Canvas c, float w, float h) {
            // glass pill card with a hairline gradient edge
            r.set(2 * u, 2 * u, w - 2 * u, h - 2 * u);
            p.setColor(Ui.a(Ui.BAR, 0xF2));
            c.drawRoundRect(r, 18 * u, 18 * u, p);
            if (borderGrad == null || borderW != w || borderTheme != Ui.theme) {
                borderW = w;
                borderTheme = Ui.theme;
                borderGrad = new LinearGradient(0, 0, w, 0,
                        new int[]{Ui.a(Ui.HONEY, 0x80), Ui.a(Ui.BLUSH, 0x59)}, null, Shader.TileMode.CLAMP);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 1f * u));
            p.setShader(borderGrad);
            r.inset(1 * u, 1 * u);
            c.drawRoundRect(r, 17 * u, 17 * u, p);
            r.inset(-1 * u, -1 * u);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);

            float cy = h / 2f;
            float part = done && !bad ? 1f : now;
            // little sun with its shadow outline sliding off as the download grows
            float ix = 27 * u, ir = 11 * u;
            Path sun = new Path();
            sun.addCircle(ix, cy, ir, Path.Direction.CW);
            c.save();
            c.clipPath(sun);
            if (sunGrad == null || sunTheme != Ui.theme || sunBad != bad) {
                sunTheme = Ui.theme;
                sunBad = bad;
                sunGrad = new LinearGradient(ix - ir, cy - ir, ix + ir, cy + ir,
                        new int[]{bad ? 0xFFFF8E9B : Ui.BLUSH, bad ? 0xFFF38BA8 : Ui.HONEY}, null, Shader.TileMode.CLAMP);
            }
            p.setShader(sunGrad);
            c.drawCircle(ix, cy, ir, p);
            p.setShader(null);
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f * u, 1f));
            p.setColor(Ui.a(Ui.TEXT, 0x8C));
            float sx = ix + (-0.35f + 2.1f * part) * ir;
            c.drawCircle(sx, cy, ir * 0.95f, p);
            p.setStyle(Paint.Style.FILL);

            // percent (or check) and size, left aligned
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.sansLight());
            p.setTextSize(19 * u);
            p.setColor(Ui.TEXT);
            String big = result("✓");
            c.drawText(big, 48 * u, cy - 1 * u - (p.ascent() + p.descent()) / 2f, p);
            if (!bytes.isEmpty()) {
                p.setTextSize(9.5f * u);
                p.setColor(Ui.DIM);
                c.drawText(bytes, 48 * u, cy + 11 * u - (p.ascent() + p.descent()) / 2f, p);
            }
            p.setTypeface(Typeface.DEFAULT);
            p.setTextAlign(Paint.Align.CENTER);

            // thin gradient progress line at the bottom of the pill
            float bx0 = 48 * u, bx1 = w - 14 * u, by = h - 9 * u, bh = 4 * u;
            r.set(bx0, by, bx1, by + bh);
            p.setColor(Ui.a(Ui.TEXT, 0x1A));
            c.drawRoundRect(r, bh / 2, bh / 2, p);
            if (part > 0.01f) {
                if (bad) {
                    p.setColor(0xFFF38BA8);
                } else {
                    if (barGrad == null || barW != w || barTheme != Ui.theme || barBad != bad) {
                        barW = w;
                        barTheme = Ui.theme;
                        barBad = bad;
                        barGrad = new LinearGradient(bx0, 0, bx1, 0,
                                new int[]{Ui.HONEY, Ui.BLUSH}, null, Shader.TileMode.CLAMP);
                    }
                    p.setShader(barGrad);
                }
                float fw = Math.max(bh, (bx1 - bx0) * part);
                r.set(bx0, by, bx0 + fw, by + bh);
                c.drawRoundRect(r, bh / 2, bh / 2, p);
                p.setShader(null);
            }
        }
    }
}
