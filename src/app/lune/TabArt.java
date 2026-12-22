package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** What is behind a tab of the thin strip, in each of its looks. */
final class TabArt extends Drawable {
    static final int GLOW = 0;
    static final int MOON = 1;
    static final int PLANETS = 2;
    static final int NEON = 3;
    static final int GLASS = 4;
    static final int FOLDER = 5;
    static final int WORDS = 6;
    static final int SOLID = 7;
    static final int SIGHT = 8;
    /** Big cards with the page's photo: another strip altogether. */
    static final int PHOTO = 9;
    static final String[] NAMES = {"glow", "moon", "planets", "neon", "glass", "folder", "words", "solid", "sight", "photos"};
    /** The order in the picker: the saved number of each look never changes. */
    static final int[] ORDER = {MOON, GLOW, PLANETS, NEON, GLASS, SIGHT, FOLDER, SOLID, WORDS, PHOTO};

    private final Context c;
    private final int look;
    private final boolean current;
    private final float u;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    TabArt(Context c, int look, boolean current) {
        this.c = c;
        this.look = look;
        this.current = current;
        u = c.getResources().getDisplayMetrics().density;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    static int look(Context c) {
        return Store.tabPhoto(c) ? PHOTO : Math.max(0, Math.min(SIGHT, Store.num(c, "tablook", GLOW)));
    }

    private void pill(Canvas k, float w, float h, float round, int from, int to, boolean across) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, 0, w, across ? 0 : h, from, to, Shader.TileMode.CLAMP));
        k.drawRoundRect(0, 0, w, h, round, round, p);
        p.setShader(null);
    }

    private void edge(Canvas k, float w, float h, float round, float wide, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(wide);
        p.setColor(color);
        k.drawRoundRect(wide / 2f, wide / 2f, w - wide / 2f, h - wide / 2f, round, round, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override
    public void draw(Canvas k) {
        k.save();
        k.translate(getBounds().left, getBounds().top);
        float w = getBounds().width(), h = getBounds().height(), round = h / 2f;
        if (look == GLASS) {
            pill(k, w, h, 11 * u, Ui.a(Ui.TEXT, current ? 0x3C : 0x20), Ui.a(Ui.TEXT, current ? 0x14 : 0x08), false);
            edge(k, w, h, 11 * u, current ? 1.2f * u : Math.max(1f, u / 2f), current ? Ui.HONEY : Ui.a(Ui.TEXT, 0x30));
        } else if (look == FOLDER) {
            float r = 11 * u;
            path.rewind();
            path.addRoundRect(0, 0, w, h, new float[]{r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            p.setColor(current ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.24f) : Ui.a(Ui.TEXT, 0x0E));
            k.drawPath(path, p);
            if (current) {
                k.clipPath(path);
                p.setColor(Ui.HONEY);
                k.drawRect(0, 0, w, 2 * u, p);
            }
        } else if (current) {
            now(k, w, h, round);
        }
        k.restore();
    }

    private void now(Canvas k, float w, float h, float round) {
        switch (look) {
            case MOON:
                // a piece of night with the moon at the end of the tab
                path.rewind();
                path.addRoundRect(0, 0, w, h, round, round, Path.Direction.CW);
                k.clipPath(path);
                pill(k, w, h, round, MoonSky.mix(Ui.BG, Ui.HONEY, 0.12f), MoonSky.mix(Ui.BG, Ui.HONEY, 0.32f), true);
                for (int i = 0; i < 7; i++) {
                    p.setColor(Ui.a(Ui.TEXT, 0x50 + i % 3 * 0x28));
                    k.drawCircle(w - (28 + i * 11 % 47) * u, (4 + i * 13 % 24) * u, (i % 2 == 0 ? 0.8f : 0.5f) * u, p);
                }
                MoonDot.lit(k, p, box, c, w - 15 * u, h / 2f, 11.5f * u, 4);
                edge(k, w, h, round, u, Ui.a(Ui.HONEY, 0x60));
                break;
            case PLANETS:
                pill(k, w, h, round, Ui.a(Ui.HONEY, 0x30), Ui.a(Ui.HONEY, 0x08), true);
                edge(k, w, h, round, u, Ui.a(Ui.HONEY, 0x70));
                break;
            case NEON:
                float y = h - 2.5f * u, in = 9 * u;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(5 * u);
                p.setColor(Ui.a(Ui.HONEY, 0x38));
                k.drawLine(in, y, w - in, y, p);
                p.setStrokeWidth(1.8f * u);
                p.setColor(Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.45f));
                k.drawLine(in, y, w - in, y, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case SOLID:
                p.setColor(Ui.HONEY);
                k.drawRoundRect(0, 0, w, h, round, round, p);
                break;
            case SIGHT:
                // corners of a sight, as in the hologram
                p.setColor(Ui.a(Ui.HONEY, 0x1C));
                k.drawRoundRect(3 * u, 3 * u, w - 3 * u, h - 3 * u, 3 * u, 3 * u, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f * u);
                p.setColor(Ui.HONEY);
                float e = u, arm = 6 * u;
                for (int i = 0; i < 4; i++) {
                    float x = i % 2 == 0 ? e : w - e, z = i < 2 ? e : h - e;
                    path.rewind();
                    path.moveTo(x + (i % 2 == 0 ? arm : -arm), z);
                    path.lineTo(x, z);
                    path.lineTo(x, z + (i < 2 ? arm : -arm));
                    k.drawPath(path, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            case WORDS:
                break;
            default:
                // the theme's light coming from the left, over a soft pill
                pill(k, w, h, round, MoonSky.mix(Ui.BG, Ui.HONEY, 0.36f), MoonSky.mix(Ui.BG, Ui.HONEY, 0.14f), true);
        }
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
