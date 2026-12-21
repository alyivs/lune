package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Thumbnail of a screen showing how the top bar looks. */
final class BarCard extends View {
    private final int style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** Bars and gradient cached per width: the thumbnail is redrawn on every screen change. */
    private int builtW = -1;
    private int gradTheme = -1;
    private LinearGradient edgeGrad;
    private BarSkin skin;

    BarCard(Context c, int style) {
        super(c);
        this.style = style;
    }

    private void box(Canvas c, float l, float t, float rr, float b, float round, int color) {
        p.setColor(color);
        r.set(l, t, rr, b);
        c.drawRoundRect(r, round, round, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float u = w / 58f;
        if (builtW != getWidth()) {
            builtW = getWidth();
            skin = null;
            edgeGrad = null;
            gradTheme = -1;
        }
        box(c, 0, 0, w, h, 8 * u, Ui.BG);
        if (skin == null) {
            float densFactor = style == 3 ? 0.62f : style >= 4 ? 0.36f : 1f;
            skin = new BarSkin(style, 6 * u, u * densFactor);
        }
        skin.setBounds(Math.round(4 * u), Math.round(3 * u), Math.round(w - 4 * u), Math.round(18 * u));
        skin.draw(c);
        float mid = 10.5f * u;
        p.setColor(Ui.HONEY);
        c.drawCircle(11 * u, mid, 3 * u, p);
        box(c, 17 * u, mid - u, 40 * u, mid + u, u, Ui.a(Ui.TEXT, 0x88));
        p.setColor(Ui.a(Ui.TEXT, 0xAA));
        c.drawCircle(46 * u, mid, 1.5f * u, p);
        c.drawCircle(51 * u, mid, 1.5f * u, p);
        box(c, 7 * u, 25 * u, w - 7 * u, 46 * u, 3 * u, Ui.a(Ui.TEXT, 0x1E));
        for (int i = 0; i < 6; i++) {
            float y = (52 + i * 6) * u;
            box(c, 7 * u, y, w - (i % 3 == 2 ? 20 : 8) * u, y + 2 * u, u, Ui.a(Ui.TEXT, 0x30));
        }
    }
}
