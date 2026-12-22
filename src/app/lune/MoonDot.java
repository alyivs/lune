package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A theme shown as a small real moon: the night side is its background, the light its accent; the chosen one gets a ring. */
final class MoonDot extends View {
    private static final int[] PHASES = {R.drawable.moon_0, R.drawable.moon_1, R.drawable.moon_2, R.drawable.moon_3, R.drawable.moon_4, R.drawable.moon_5};
    private static final int[] THEME_PHASE = {1, 3, 5, 2, 0, 4};
    private static final Bitmap[] SMALL = new Bitmap[PHASES.length];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final int theme;
    private final boolean chosen;
    private final float r;
    private final float dp;

    MoonDot(Context c, int theme, float radiusDp, boolean chosen) {
        super(c);
        this.theme = theme;
        this.chosen = chosen;
        dp = c.getResources().getDisplayMetrics().density;
        r = radiusDp * dp;
    }

    /** Each theme's phase, in the order of the themes. */
    static int phaseOf(int theme) {
        return THEME_PHASE[Math.max(0, Math.min(THEME_PHASE.length - 1, theme))];
    }

    /** The moon from a thin crescent (0) to almost full (5), in shades of gray to be tinted. */
    static Bitmap phase(Context c, int level, boolean small) {
        int i = Math.max(0, Math.min(PHASES.length - 1, level));
        if (small && SMALL[i] != null) {
            return SMALL[i];
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inSampleSize = small ? 2 : 1;
        Bitmap b = BitmapFactory.decodeResource(c.getResources(), PHASES[i], o);
        if (small) {
            SMALL[i] = b;
        }
        return b;
    }

    static void draw(Canvas canvas, Paint paint, RectF box, Bitmap moon, float cx, float cy, float r, int night, int light) {
        paint.setShader(null);
        paint.setColorFilter(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(night);
        canvas.drawCircle(cx, cy, r * 0.99f, paint);
        if (moon != null) {
            box.set(cx - r, cy - r, cx + r, cy + r);
            paint.setColor(0xFFFFFFFF);
            paint.setColorFilter(new LightingColorFilter(light & 0xFFFFFF, 0));
            canvas.drawBitmap(moon, null, box, paint);
            paint.setColorFilter(null);
        }
    }

    /** The moon in the theme's light, with its glow. */
    static void lit(Canvas canvas, Paint paint, RectF box, Context c, float x, float y, float r, int phase) {
        int shine = Ui.light() ? 0xFFFFFFFF : Ui.HONEY;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(new android.graphics.RadialGradient(x, y, r * 1.4f, new int[]{Ui.a(shine, 0x78), Ui.a(shine, 0x78), Ui.a(shine, 0)},
                new float[]{0f, 0.7f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r * 1.4f, paint);
        draw(canvas, paint, box, phase(c, phase, true), x, y, r,
                Ui.light() ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.42f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.13f), MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, Ui.light() ? 0.9f : 0.62f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        int[] pal = Ui.palette(theme);
        draw(canvas, paint, box, phase(getContext(), phaseOf(theme), true), cx, cy, r, pal[0], MoonSky.mix(pal[4], 0xFFFFFFFF, 0.4f));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp));
        paint.setColor(Ui.a(Ui.TEXT, 0x2A));
        canvas.drawCircle(cx, cy, r, paint);
        if (chosen) {
            paint.setStrokeWidth(1.5f * dp);
            paint.setColor(Ui.HONEY);
            canvas.drawCircle(cx, cy, r + 4.5f * dp, paint);
        }
    }
}
