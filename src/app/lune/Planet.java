package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.LruCache;
import android.view.View;

/** A site as a small planet: its icon wrapped on a lit sphere, with a glow in the icon's own color. */
final class Planet extends View {
    /** What an icon asks for: {main color, 1 when it fills the whole disc, 1 when it has holes in the middle}. */
    private static final LruCache<Bitmap, int[]> LOOKS = new LruCache<>(96);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final float r;
    private final float u;
    private Bitmap icon;
    private String letter = "";
    private int tint;
    private int[] look;
    private boolean flat;
    private boolean tile;
    private Shader glow, shade, skin;

    Planet(Context c, float radiusDp) {
        super(c);
        u = c.getResources().getDisplayMetrics().density;
        r = radiusDp * u;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Ui.medium());
    }

    void set(Bitmap icon, String letter, int tint) {
        if (icon == this.icon && tint == this.tint && letter.equals(this.letter) && look != null) {
            return;
        }
        this.icon = icon;
        this.letter = letter;
        this.tint = tint;
        look = icon == null ? new int[]{tint, 0, 0} : lookOf(icon);
        shaders();
        invalidate();
    }

    /** Flat: just the icon on a quiet disc, with no light or glow. */
    void flat(boolean on) {
        if (flat != on) {
            flat = on;
            invalidate();
        }
    }

    /** Tile: the icon on a light rounded square. */
    void tile(boolean on) {
        tile = on;
    }

    /** An icon that is only a black drawing, with nothing behind it. */
    static boolean darkGlyph(Bitmap b) {
        int[] l = lookOf(b);
        float[] hsv = new float[3];
        Color.colorToHSV(l[0], hsv);
        return l[1] == 0 && hsv[2] < 0.25f;
    }

    private static int[] lookOf(Bitmap b) {
        int[] hit = LOOKS.get(b);
        if (hit != null) {
            return hit;
        }
        int w = b.getWidth(), h = b.getHeight(), ex = Math.max(1, w / 10), ey = Math.max(1, h / 10);
        boolean full = solid(b, ex, h / 2) && solid(b, w - 1 - ex, h / 2) && solid(b, w / 2, ey) && solid(b, w / 2, h - 1 - ey);
        int holes = 0;
        for (int i = 0; i < 49; i++) {
            holes += solid(b, w / 4 + (i % 7) * w / 14, h / 4 + (i / 7) * h / 14) ? 0 : 1;
        }
        hit = new int[]{Palette.dominant(b, 0xFF000000), full ? 1 : 0, holes > 3 ? 1 : 0};
        LOOKS.put(b, hit);
        return hit;
    }

    private static boolean solid(Bitmap b, int x, int y) {
        return Color.alpha(b.getPixel(Math.max(0, Math.min(b.getWidth() - 1, x)), Math.max(0, Math.min(b.getHeight() - 1, y)))) > 180;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        shaders();
    }

    private void shaders() {
        if (getWidth() == 0 || look == null) {
            return;
        }
        float x = getWidth() / 2f, y = getHeight() / 2f, far = Math.min(x, r * 1.5f);
        // a black icon would glow in nothing: it borrows the theme's light
        float[] hsv = new float[3];
        Color.colorToHSV(look[0], hsv);
        int light = hsv[2] < 0.35f || hsv[1] < 0.12f ? Ui.HONEY : look[0];
        glow = new RadialGradient(x, y, far, new int[]{Ui.a(light, 0x80), Ui.a(light, 0x80), Ui.a(light, 0)}, new float[]{0f, r * 0.94f / far, 1f}, Shader.TileMode.CLAMP);
        shade = new RadialGradient(x - r * 0.38f, y - r * 0.42f, r * 1.75f, new int[]{0x3CFFFFFF, 0x00FFFFFF, 0x00000000, 0x70000000},
                new float[]{0f, 0.38f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        skin = null;
        if (icon != null && look[1] == 1) {
            float zoom = 2 * r / Math.min(icon.getWidth(), icon.getHeight());
            Matrix m = new Matrix();
            m.setScale(zoom, zoom);
            m.postTranslate(x - icon.getWidth() * zoom / 2f, y - icon.getHeight() * zoom / 2f);
            skin = new BitmapShader(icon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            skin.setLocalMatrix(m);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (look == null || glow == null) {
            return;
        }
        float x = getWidth() / 2f, y = getHeight() / 2f;
        if (tile) {
            paint.setShader(null);
            paint.setColor(icon == null ? MoonSky.mix(MoonSky.ground(), tint, 0.24f) : MoonSky.mix(0xFFFFFFFF, look[0], 0.06f));
            box.set(x - r, y - r, x + r, y + r);
            c.drawRoundRect(box, r * 0.66f, r * 0.66f, paint);
            if (icon != null) {
                float half = r * 0.57f;
                box.set(x - half, y - half, x + half, y + half);
                paint.setColor(0xFFFFFFFF);
                c.drawBitmap(icon, null, box, paint);
            } else {
                paint.setColor(tint | 0xFF000000);
                paint.setTextSize(r * 0.8f);
                c.drawText(letter, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
            }
            return;
        }
        if (flat) {
            paint.setShader(null);
            paint.setColor(MoonSky.mix(MoonSky.ground(), icon == null ? tint : Ui.TEXT, icon == null ? 0.24f : 0.1f));
            c.drawCircle(x, y, r, paint);
            if (icon != null) {
                float half = r * 0.56f;
                box.set(x - half, y - half, x + half, y + half);
                paint.setColor(0xFFFFFFFF);
                c.drawBitmap(icon, null, box, paint);
            } else {
                paint.setColor(tint | 0xFF000000);
                paint.setTextSize(r * 0.9f);
                c.drawText(letter, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
            }
            return;
        }
        paint.setColor(0xFF000000);
        paint.setShader(glow);
        c.drawCircle(x, y, Math.min(x, r * 1.5f), paint);
        paint.setShader(null);
        boolean whole = skin != null;
        paint.setColor(icon == null ? MoonSky.mix(Ui.BG, tint, 0.7f) : whole && look[2] == 0 ? look[0] | 0xFF000000 : MoonSky.mix(0xFFFFFFFF, look[0], 0.06f));
        c.drawCircle(x, y, r, paint);
        paint.setColor(0xFFFFFFFF);
        if (whole) {
            paint.setShader(skin);
            c.drawCircle(x, y, r, paint);
        } else if (icon != null) {
            float half = r * 0.58f;
            box.set(x - half, y - half, x + half, y + half);
            c.drawBitmap(icon, null, box, paint);
        } else {
            paint.setTextSize(r * 0.9f);
            c.drawText(letter, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
        }
        paint.setShader(shade);
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }
}
