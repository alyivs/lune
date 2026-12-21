package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** A toy app drawn with a theme's colors, to choose by looking. */
final class ThemePreview extends View {
    private int[] p;
    private final boolean mini;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float u;
    private LinearGradient shade;
    private int shadeW = -1;

    /** mini: only the card sample (bar, dots and gradient); otherwise, the whole "screen". */
    ThemePreview(Context c, int theme, boolean mini) {
        super(c);
        this.p = Ui.palette(theme);
        this.mini = mini;
        u = Ui.dp(c, 1);
    }

    void set(int theme) {
        p = Ui.palette(theme);
        shade = null;
        invalidate();
    }

    private LinearGradient shade(float w) {
        if (shade == null || shadeW != (int) w) {
            shade = new LinearGradient(0, 0, w, 0, p[4], p[6], Shader.TileMode.CLAMP);
            shadeW = (int) w;
        }
        return shade;
    }

    private void fill(float l, float t, float rr, float b, float rad, int color) {
        paint.setShader(null);
        paint.setColor(color);
        r.set(l, t, rr, b);
        paint.setStyle(Paint.Style.FILL);
        paintRound(rad);
    }

    private Canvas cv;

    private void paintRound(float rad) {
        cv.drawRoundRect(r, rad, rad, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        cv = c;
        float w = getWidth(), h = getHeight();
        LinearGradient gr = shade(w);
        fill(0, 0, w, h, mini ? 14 * u : 20 * u, p[0]);
        if (mini) {
            fill(6 * u, 6 * u, w - 6 * u, 20 * u, 7 * u, p[1]);
            paint.setShader(gr);
            paint.setStyle(Paint.Style.FILL);
            cv.drawCircle(15 * u, 13 * u, 4 * u, paint);
            paint.setShader(null);
            for (int i = 0; i < 3; i++) {
                fill(6 * u + i * (w - 12 * u) / 3f + 1 * u, h - 20 * u, 6 * u + (i + 1) * (w - 12 * u) / 3f - 1 * u, h - 6 * u, 5 * u, p[7]);
            }
            paint.setShader(gr);
            r.set(8 * u, 28 * u, w - 8 * u, 33 * u);
            cv.drawRoundRect(r, 3 * u, 3 * u, paint);
            paint.setShader(null);
            return;
        }
        // address bar
        fill(10 * u, 10 * u, w - 10 * u, 44 * u, 17 * u, p[1]);
        paint.setShader(gr);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f * u);
        r.set(10 * u, 10 * u, w - 10 * u, 44 * u);
        cv.drawRoundRect(r, 17 * u, 17 * u, paint);
        paint.setStyle(Paint.Style.FILL);
        cv.drawCircle(28 * u, 27 * u, 11 * u, paint);
        paint.setShader(null);
        fill(46 * u, 22 * u, 46 * u + 86 * u, 28 * u, 3 * u, Ui.a(p[2], 0xCC));
        fill(46 * u, 31 * u, 46 * u + 52 * u, 35 * u, 2 * u, Ui.a(p[5], 0x99));
        paint.setColor(p[4]);
        cv.drawCircle(w - 62 * u, 27 * u, 5 * u, paint);
        paint.setColor(p[2]);
        cv.drawCircle(w - 40 * u, 27 * u, 5 * u, paint);
        paint.setColor(p[3]);
        cv.drawCircle(w - 20 * u, 27 * u, 5 * u, paint);

        // title and phrase
        paint.setShader(null);
        paint.setColor(p[2]);
        paint.setTextSize(13 * u);
        paint.setTypeface(Ui.sansLight());
        cv.drawText("lune browser", 18 * u, 80 * u, paint);
        paint.setLetterSpacing(0f);

        // favorites
        for (int i = 0; i < 4; i++) {
            float x = 18 * u + i * 46 * u;
            paint.setShader(gr);
            r.set(x, 108 * u, x + 36 * u, 144 * u);
            cv.drawRoundRect(r, 12 * u, 12 * u, paint);
            fill(x + 2 * u, 110 * u, x + 34 * u, 142 * u, 10 * u, p[0]);
            paint.setColor(p[5]);
            cv.drawCircle(x + 18 * u, 126 * u, 6 * u, paint);
        }
        // card with a switch turned on
        fill(w - 128 * u, 106 * u, w - 14 * u, 146 * u, 14 * u, Ui.a(p[7], 0xCC));
        fill(w - 118 * u, 118 * u, w - 78 * u, 123 * u, 3 * u, Ui.a(p[2], 0xAA));
        fill(w - 118 * u, 128 * u, w - 92 * u, 132 * u, 2 * u, Ui.a(p[3], 0xAA));
        paint.setShader(gr);
        r.set(w - 56 * u, 117 * u, w - 26 * u, 135 * u);
        cv.drawRoundRect(r, 9 * u, 9 * u, paint);
        paint.setShader(null);
        paint.setColor(p[0]);
        cv.drawCircle(w - 35 * u, 126 * u, 6 * u, paint);
        // the say bubble
        fill(w / 2 - 70 * u, h - 26 * u, w / 2 + 70 * u, h - 6 * u, 10 * u, p[1]);
        paint.setColor(p[5]);
        paint.setTextSize(10 * u);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
