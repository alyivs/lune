package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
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
    static final int HALO = 2;
    static final int ECLIPSE = 3;
    static final int BEADS = 4;
    static final int DOTS = 5;
    static final int LINE = 6;
    static final int GLASS = 7;
    static final int SIGHT = 8;
    /** Big cards with the page's photo: another strip altogether. */
    static final int PHOTO = 9;
    static final String[] NAMES = {"moon", "orbit", "halo", "eclipse", "beads", "dots", "line", "glass", "sight", "photos"};

    private final Context c;
    private final int look;
    private final boolean current;
    private final int tint;
    private final boolean named;
    private final float u;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    /** tint: the site's colour, for the look where the other tabs are only points. named: the name comes after the icon. */
    TabArt(Context c, int look, boolean current, int tint, boolean named) {
        this.named = named;
        this.c = c;
        this.look = look;
        this.current = current;
        this.tint = tint;
        u = c.getResources().getDisplayMetrics().density;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    static int look(Context c) {
        return Store.tabPhoto(c) ? PHOTO : Math.max(0, Math.min(SIGHT, Store.num(c, "tablook2", MOON)));
    }

    /** How wide a tab is, in dp. */
    static int wide(int look, boolean current) {
        return look == DOTS && !current ? 17 : look == BEADS ? 33 : 30;
    }

    /** The size of the icon, in dp; 0 when the tab doesn't show it. */
    static int icon(int look, boolean current) {
        return look == DOTS && !current ? 0 : current ? look == MOON || look == ECLIPSE ? 12 : look == ORBIT ? 13 : 15 : 14;
    }

    private int bright() {
        return Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.5f);
    }

    private void glow(Canvas k, float x, float y, float r, float solid, int alpha) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x, y, r, new int[]{Ui.a(Ui.HONEY, alpha), Ui.a(Ui.HONEY, alpha), Ui.a(Ui.HONEY, 0)}, new float[]{0f, solid, 1f}, Shader.TileMode.CLAMP));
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
        float w = getBounds().width(), h = getBounds().height(), x = named ? wide(look, current) * u / 2f : w / 2f, y = h / 2f;
        if (look == BEADS) {
            // a thread through all the tabs, open around each icon
            float gap = 10.5f * u;
            line(1f, Ui.a(Ui.HONEY, 0x70));
            k.drawLine(0, y, x - gap, y, p);
            k.drawLine(named ? w - 6 * u : x + gap, y, w, y, p);
        } else if (look == DOTS && !current) {
            dot(k, x, y, 3.2f, dotColor());
        } else if (look == GLASS && !current) {
            float e = 11.5f * u;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.a(Ui.TEXT, 0x10));
            k.drawRoundRect(x - e, y - e, named ? w - 3 * u : x + e, y + e, 7.5f * u, 7.5f * u, p);
        }
        if (current) {
            now(k, x, y, w, h);
        }
        k.restore();
    }

    /** The site's colour, light enough to be seen on the bar. */
    private int dotColor() {
        float[] hsv = new float[3];
        Color.colorToHSV(tint, hsv);
        return !Ui.light() && hsv[2] < 0.4f || hsv[1] < 0.12f ? Ui.a(Ui.TEXT, 0xA0) : tint | 0xFF000000;
    }

    private void now(Canvas k, float x, float y, float w, float h) {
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
                float ox = x + 11 * u * 0.707f, oy = y - 11 * u * 0.707f;
                glow(k, ox, oy, 5 * u, 0.2f, 0xB0);
                dot(k, ox, oy, 2f, bright());
                break;
            case HALO:
                glow(k, x, y, 14 * u, 0.35f, Ui.light() ? 0x70 : 0x98);
                break;
            case ECLIPSE:
                glow(k, x, y, 14.5f * u, 0.66f, 0xD0);
                dot(k, x, y, 10.2f, Ui.light() ? 0xFFFFFFFF : MoonSky.mix(Ui.DEEP, 0xFF000000, 0.55f));
                line(1.1f, bright());
                k.drawCircle(x, y, 10.2f * u, p);
                break;
            case BEADS:
                glow(k, x, y, 13.5f * u, 0.5f, 0x60);
                line(1.2f, bright());
                k.drawCircle(x, y, 10.5f * u, p);
                break;
            case DOTS:
                break;
            case LINE:
                float low = h - 1.5f * u, half = 5 * u;
                line(4.5f, Ui.a(Ui.HONEY, 0x40));
                k.drawLine(x - half, low, x + half, low, p);
                line(1.8f, bright());
                k.drawLine(x - half, low, x + half, low, p);
                break;
            case GLASS:
                float e = 11.5f * u, right = named ? w - 3 * u : x + e;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF000000);
                p.setShader(new LinearGradient(x - e, y - e, right, y + e, Ui.a(Ui.HONEY, 0x90), Ui.a(Ui.HONEY, 0x20), Shader.TileMode.CLAMP));
                k.drawRoundRect(x - e, y - e, right, y + e, 7.5f * u, 7.5f * u, p);
                p.setShader(null);
                line(1f, Ui.a(bright(), 0x90));
                k.drawRoundRect(x - e, y - e, right, y + e, 7.5f * u, 7.5f * u, p);
                break;
            default:
                // the corners of a sight
                line(1.4f, bright());
                float s = 11 * u, arm = 4.5f * u;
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
