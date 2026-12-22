package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** What is behind a tab of the thin strip, in each of its looks. All of them are tiny and only have the site's icon. */
final class TabArt extends Drawable {
    static final int MOON = 0;
    static final int ORBIT = 1;
    static final int ECLIPSE = 2;
    static final int SIGHT = 3;
    static final int HOLOGRAM = 4;
    static final int HEX = 5;
    static final int REACTOR = 6;
    static final int CHIP = 7;
    static final int GLITCH = 8;
    /** Big cards with the page's photo: another strip altogether. */
    static final int PHOTO = 9;
    static final String[] NAMES = {"moon", "orbit", "eclipse", "sight", "hologram", "hex", "reactor", "chip", "glitch", "photos"};
    /** The order in the picker: the saved number of each look never changes. */
    static final int[] ORDER = {HOLOGRAM, REACTOR, HEX, GLITCH, CHIP, SIGHT, ORBIT, MOON, ECLIPSE, PHOTO};
    private static final long ENTER = 520;

    private final Context c;
    private final int look;
    private final boolean current;
    private final boolean named;
    private final float u;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    /** Reused HEX enter segment (was a new Path per draw); the PathMeasure still wraps the path per enter frame. */
    private final Path segment = new Path();
    // Cached shaders: draw() runs on every strip scroll frame and during the enter animation,
    // and a fresh gradient (plus its color arrays) per call was pure churn. Keyed by every input.
    private RadialGradient glowShade;
    private float glowX, glowY, glowR, glowSolid;
    private int glowAlpha, glowHoney;
    private LinearGradient holoShade;
    private float holoFoot, holoEnd;
    private int holoHoney;
    private final long born = android.os.SystemClock.uptimeMillis();

    /** named: the name comes after the icon. */
    TabArt(Context c, int look, boolean current, boolean named) {
        this.named = named;
        this.c = c;
        this.look = look;
        this.current = current;
        u = c.getResources().getDisplayMetrics().density;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    static int look(Context c) {
        if (Store.tabPhoto(c)) {
            return PHOTO;
        }
        int saved = Store.num(c, "tablook3", -1);
        if (saved < 0) {
            // the looks that stayed from the previous set keep being the chosen one
            int was = Store.num(c, "tablook2", 1);
            saved = was == 0 ? MOON : was == 3 ? ECLIPSE : was == 8 ? SIGHT : ORBIT;
        }
        return Math.min(GLITCH, saved);
    }

    /** How wide a tab is, in dp. */
    static int wide(int look) {
        return look == CHIP || look == HEX ? 32 : 30;
    }

    /** The size of the icon, in dp. */
    static int icon(int look, boolean current) {
        return look == HEX || look == CHIP ? 12 : !current ? 14 : look == MOON || look == ECLIPSE ? 12 : look == ORBIT || look == REACTOR ? 13 : 14;
    }

    private int bright() {
        return Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.5f);
    }

    private void glow(Canvas k, float x, float y, float r, float solid, int alpha) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        int honey = Ui.HONEY;
        if (glowShade == null || glowX != x || glowY != y || glowR != r || glowSolid != solid || glowAlpha != alpha || glowHoney != honey) {
            glowShade = new RadialGradient(x, y, r, new int[]{Ui.a(honey, alpha), Ui.a(honey, alpha), Ui.a(honey, 0)}, new float[]{0f, solid, 1f}, Shader.TileMode.CLAMP);
            glowX = x;
            glowY = y;
            glowR = r;
            glowSolid = solid;
            glowAlpha = alpha;
            glowHoney = honey;
        }
        p.setShader(glowShade);
        k.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private void line(float wide, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(wide * u);
        p.setColor(color);
    }

    private void dot(Canvas k, float x, float y, float r, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        k.drawCircle(x, y, r * u, p);
    }

    @Override
    public void draw(Canvas k) {
        k.save();
        k.translate(getBounds().left, getBounds().top);
        float w = getBounds().width(), h = getBounds().height(), x = named ? wide(look) * u / 2f : w / 2f, y = h / 2f;
        if (look == HEX && !current) {
            hex(x, y, 12 * u);
            line(1f, Ui.a(Ui.TEXT, 0x30));
            k.drawPath(path, p);
        } else if (look == CHIP && !current) {
            chip(k, x, y, 1f, Ui.a(Ui.TEXT, 0x38), Ui.a(Ui.TEXT, 0x0C));
        }
        if (current) {
            now(k, x, y, w, h);
        }
        k.restore();
    }

    private void hex(float x, float y, float r) {
        path.rewind();
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i - Math.PI / 2;
            float px = x + r * (float) Math.cos(a), py = y + r * (float) Math.sin(a);
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.close();
    }

    /** A microchip: the body and three pins on each side. */
    private void chip(Canvas k, float x, float y, float grown, int edge, int body) {
        float e = 9 * u;
        p.setStyle(Paint.Style.FILL);
        p.setColor(body);
        k.drawRoundRect(x - e, y - e, x + e, y + e, 3 * u, 3 * u, p);
        line(1.1f, edge);
        k.drawRoundRect(x - e, y - e, x + e, y + e, 3 * u, 3 * u, p);
        float pin = 3.2f * u * grown;
        for (int i = -1; i <= 1; i++) {
            float at = i * 5 * u;
            k.drawLine(x - e, y + at, x - e - pin, y + at, p);
            k.drawLine(x + e, y + at, x + e + pin, y + at, p);
        }
    }

    private void now(Canvas k, float x, float y, float w, float h) {
        // everything arrives in half a second and then stands still
        float in = Motion.moving() ? Math.min(1f, (android.os.SystemClock.uptimeMillis() - born) / (float) ENTER) : 1f;
        if (in < 1f) {
            invalidateSelf();
        }
        in = 1f - (1f - in) * (1f - in) * (1f - in);
        float e;
        switch (look) {
            case MOON:
                // the icon rests on the dark side, held by the lit edge
                if (Ui.light()) {
                    // on a light bar the dark side needs more colour for the lit edge to show
                    MoonDot.draw(k, p, box, MoonDot.phase(c, 1, true), x, y, 12.5f * u, MoonSky.mix(Ui.BG, Ui.HONEY, 0.7f), 0xFFFFFFFF);
                } else {
                    MoonDot.lit(k, p, box, c, x, y, 12.5f * u, 0);
                }
                break;
            case ORBIT:
                line(1.2f, Ui.a(Ui.HONEY, 0xA0));
                k.drawCircle(x, y, 11 * u, p);
                double turn = -Math.PI / 4 - Math.PI * 2 * (1f - in);
                float ox = x + 11 * u * (float) Math.cos(turn), oy = y + 11 * u * (float) Math.sin(turn);
                glow(k, ox, oy, 5 * u, 0.2f, 0xB0);
                dot(k, ox, oy, 2f, bright());
                break;
            case ECLIPSE:
                glow(k, x, y, 14.5f * u, 0.66f, Math.round(0xD0 * in));
                dot(k, x, y, 10.2f, Ui.light() ? 0xFFFFFFFF : MoonSky.mix(Ui.DEEP, 0xFF000000, 0.55f));
                line(1.1f, bright());
                k.drawCircle(x, y, 10.2f * u, p);
                break;
            case HOLOGRAM:
                // the icon floats in the light of a projector
                float foot = h - 2.5f * u, top = foot - (h - 4 * u) * in;
                path.rewind();
                path.moveTo(x - 4 * u, foot);
                path.lineTo(x - 12 * u, top);
                path.lineTo(x + 12 * u, top);
                path.lineTo(x + 4 * u, foot);
                path.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF000000);
                float holoEndY = foot - h + 4 * u;
                int honey = Ui.HONEY;
                if (holoShade == null || holoFoot != foot || holoEnd != holoEndY || holoHoney != honey) {
                    holoShade = new LinearGradient(0, foot, 0, holoEndY, Ui.a(honey, 0xB8), Ui.a(honey, 0x08), Shader.TileMode.CLAMP);
                    holoFoot = foot;
                    holoEnd = holoEndY;
                    holoHoney = honey;
                }
                p.setShader(holoShade);
                k.drawPath(path, p);
                p.setShader(null);
                line(4.5f, Ui.a(Ui.HONEY, 0x40));
                k.drawLine(x - 6 * u, foot, x + 6 * u, foot, p);
                line(1.8f, bright());
                k.drawLine(x - 6 * u, foot, x + 6 * u, foot, p);
                break;
            case HEX:
                // the outline is drawn, over its own light
                hex(x, y, 12.5f * u);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.a(Ui.HONEY, Math.round(0x34 * in)));
                k.drawPath(path, p);
                // Settled, the whole outline draws as-is: no PathMeasure/segment work on later redraws.
                Path part = path;
                if (in < 1f) {
                    part = segment;
                    part.rewind();
                    android.graphics.PathMeasure way = new android.graphics.PathMeasure(path, true);
                    way.getSegment(0, way.getLength() * in, part, true);
                }
                line(4f, Ui.a(Ui.HONEY, 0x38));
                k.drawPath(part, p);
                line(1.4f, bright());
                k.drawPath(part, p);
                break;
            case REACTOR:
                // marks that light up around a core
                glow(k, x, y, 13.5f * u, 0.3f, Math.round(0x68 * in));
                for (int i = 0; i < 20; i++) {
                    double a = Math.PI * 2 * i / 20 - Math.PI / 2;
                    boolean on = i < 20 * in;
                    line(1.5f, on ? i % 5 == 0 ? bright() : Ui.HONEY : Ui.a(Ui.TEXT, 0x30));
                    float dx = (float) Math.cos(a), dy = (float) Math.sin(a), from = (i % 5 == 0 ? 9.6f : 10.6f) * u;
                    k.drawLine(x + dx * from, y + dy * from, x + dx * 12.4f * u, y + dy * 12.4f * u, p);
                }
                break;
            case CHIP:
                glow(k, x, y, 15 * u, 0.4f, Math.round(0x60 * in));
                chip(k, x, y, in, bright(), Ui.light() ? 0xFFFFFFFF : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.14f));
                break;
            case GLITCH:
                // the frame splits into two colours that almost meet
                e = 10.5f * u;
                float off = (1.5f + 6f * (1f - in) * (float) Math.cos(in * 14f)) * u;
                line(1.5f, Ui.light() ? 0xFF00A5C4 : 0xFF3DE8FF);
                k.drawRoundRect(x - e - off, y - e - off * 0.4f, x + e - off, y + e - off * 0.4f, 4 * u, 4 * u, p);
                line(1.5f, Ui.light() ? 0xFFE0218A : 0xFFFF4FA3);
                k.drawRoundRect(x - e + off, y - e + off * 0.4f, x + e + off, y + e + off * 0.4f, 4 * u, 4 * u, p);
                break;
            default:
                // the corners of a sight
                line(1.4f, bright());
                float s = (11 + 5 * (1f - in)) * u, arm = 4.5f * u;
                for (int i = 0; i < 4; i++) {
                    int a = i % 2 == 0 ? -1 : 1, b = i < 2 ? -1 : 1;
                    path.rewind();
                    path.moveTo(x + a * (s - arm), y + b * s);
                    path.lineTo(x + a * s, y + b * s);
                    path.lineTo(x + a * s, y + b * (s - arm));
                    k.drawPath(path, p);
                }
        }
        p.setStyle(Paint.Style.FILL);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
