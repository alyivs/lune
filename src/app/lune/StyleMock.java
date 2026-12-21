package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/** Thumbnail of how the top bar or the favorites strip looks, to choose by looking. */
final class StyleMock extends View {
    static final String[] BARS = {"straight"};
    static final String[] FAVS = {"mini", "capsule"};
    private final boolean favs;
    private final int style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    /** Favorites colors cached per theme: the list is only rebuilt when the theme changes. */
    private final int[] favCols = new int[5];
    private int favTheme = -1;
    private LinearGradient barGrad;
    private int barGradL, barGradR;

    StyleMock(Context c, boolean favs, int style) {
        super(c);
        this.favs = favs;
        this.style = style;
        density = c.getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = density;
        if (favTheme != Ui.theme) {
            favTheme = Ui.theme;
            favCols[0] = Ui.HONEY;
            favCols[1] = Ui.BLUSH;
            favCols[2] = Ui.PINK;
            favCols[3] = Ui.ACCENT;
            favCols[4] = Ui.BLUSH;
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.BG);
        c.drawRoundRect(0, 0, w, h, 10 * u, 10 * u, p);
        // the page underneath
        p.setColor(Ui.a(Ui.TEXT, 0x12));
        c.drawRoundRect(8 * u, h - 14 * u, w - 8 * u, h - 9 * u, 2 * u, 2 * u, p);
        if (favs) {
            drawFavs(c, w, h, u);
        } else {
            drawBar(c, w, h, u);
        }
    }

    private void drawBar(Canvas c, float w, float h, float u) {
        float top = 7 * u, bot = 25 * u, l = 6 * u, r = w - 6 * u, rad = 9 * u;
        if (style == 1) {
            l = 0;
            r = w;
            rad = 0;
        } else if (style == 3) {
            top = 9 * u;
            bot = 23 * u;
            rad = 7 * u;
        }
        if (style == 7) {
            p.setColor(Ui.BAR);
        } else if (style == 6) {
            p.setColor(Ui.a(Ui.BLUSH, 0x30));
        } else if (style == 4) {
            int il = (int) l, ir = (int) r;
            if (barGrad == null || barGradL != il || barGradR != ir) {
                barGrad = new LinearGradient(l, 0, r, 0, Ui.a(Ui.HONEY, 0x88), Ui.BAR, Shader.TileMode.CLAMP);
                barGradL = il;
                barGradR = ir;
            }
            p.setShader(barGrad);
        } else if (style == 2) {
            p.setColor(Ui.a(Ui.PANEL, 0x88));
        } else {
            p.setColor(Ui.BAR);
        }
        c.drawRoundRect(l, top, r, bot, rad, rad, p);
        p.setShader(null);
        if (style == 7) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u);
            p.setColor(Ui.a(Ui.BLUSH, 0x99));
            c.drawRoundRect(l, top, r, bot, rad, rad, p);
            p.setColor(Ui.HONEY);
            c.drawLine(l + 10 * u, bot - 3 * u, l + (r - l) * 0.6f, bot - 3 * u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.a(0xFFFFFFFF, 0x77));
            c.drawCircle(l + (r - l) * 0.3f, top + 4 * u, 0.9f * u, p);
            c.drawCircle(l + (r - l) * 0.75f, top + 5 * u, 0.9f * u, p);
        }
        if (style == 2 || style == 5 || style == 6) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(style == 5 ? 2 * u : u);
            p.setColor(style == 5 ? Ui.HONEY : style == 6 ? Ui.a(Ui.BLUSH, 0x99) : Ui.a(Ui.TEXT, 0x55));
            c.drawRoundRect(l, top, r, bot, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
        float cy = (top + bot) / 2;
        p.setColor(Ui.HONEY);
        c.drawCircle(l + 8 * u, cy, 3.5f * u, p);
        p.setColor(Ui.a(Ui.TEXT, 0x66));
        c.drawRoundRect(l + 16 * u, cy - 1.5f * u, r - 22 * u, cy + 1.5f * u, 1.5f * u, 1.5f * u, p);
        p.setColor(Ui.a(Ui.TEXT, 0xAA));
        c.drawCircle(r - 14 * u, cy, 1.6f * u, p);
        c.drawCircle(r - 8 * u, cy, 1.6f * u, p);
    }

    private void drawFavs(Canvas c, float w, float h, float u) {
        float cy = 16 * u;
        if (style == 1) {
            p.setColor(Ui.a(Ui.TEXT, 0x18));
            c.drawRoundRect(6 * u, cy - 9 * u, 82 * u, cy + 9 * u, 9 * u, 9 * u, p);
        }
        float x = (style == 1 ? 13 : 10) * u;
        for (int i = 0; i < 5; i++) {
            p.setColor(favCols[i]);
            c.drawRoundRect(x, cy - 4 * u, x + 8 * u, cy + 4 * u, 2.5f * u, 2.5f * u, p);
            x += 13 * u;
        }
    }
}
