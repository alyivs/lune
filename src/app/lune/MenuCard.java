package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Thumbnail showing how each three-dot menu looks: 0 new (switch cards), 1 old (icon row + list). */
final class MenuCard extends View {
    private final int style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    MenuCard(Context c, int style) {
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
        float u = w / 58f;
        box(c, 0, 0, w, getHeight(), 8 * u, Ui.BG);
        // the menu panel
        box(c, 8 * u, 5 * u, w - 8 * u, 50 * u, 7 * u, Ui.BAR);
        if (style == 0) {
            // header: avatar dot and two lines
            p.setColor(Ui.HONEY);
            c.drawCircle(14 * u, 11 * u, 3.5f * u, p);
            box(c, 20 * u, 8.5f * u, 38 * u, 10.5f * u, u, Ui.a(Ui.TEXT, 0xBF));
            box(c, 20 * u, 12.5f * u, 32 * u, 14 * u, 0.75f * u, Ui.a(Ui.TEXT, 0x66));
            // four switch cells, two per row
            for (int i = 0; i < 4; i++) {
                float x0 = (i % 2 == 0 ? 12 : 31) * u;
                float y0 = (i < 2 ? 19 : 32) * u;
                box(c, x0, y0, x0 + 17 * u, y0 + 11 * u, 3 * u, Ui.a(Ui.TEXT, 0x14));
                p.setColor(Ui.a(Ui.TEXT, 0x59));
                c.drawCircle(x0 + 4 * u, y0 + 5.5f * u, 2 * u, p);
                box(c, x0 + 8 * u, y0 + 4.5f * u, x0 + 13 * u, y0 + 6.5f * u, u, Ui.a(Ui.TEXT, 0x73));
                // tiny switch on the right of the cell
                box(c, x0 + 13.5f * u, y0 + 4 * u, x0 + 16 * u, y0 + 7 * u, 1.5f * u, Ui.HONEY);
            }
            // shortcut tiles row
            for (int i = 0; i < 4; i++) {
                float cx = (15 + i * 10) * u;
                p.setColor(Ui.a(Ui.TEXT, 0x26));
                c.drawCircle(cx, 47 * u, 3 * u, p);
            }
        } else {
            // header: small icon and two lines
            box(c, 12 * u, 8 * u, 20 * u, 16 * u, 2 * u, Ui.a(Ui.TEXT, 0x26));
            box(c, 24 * u, 9.5f * u, 40 * u, 11.5f * u, u, Ui.a(Ui.TEXT, 0xBF));
            box(c, 24 * u, 13.5f * u, 33 * u, 15 * u, 0.75f * u, Ui.a(Ui.TEXT, 0x66));
            // icon row in one pill
            box(c, 12 * u, 20 * u, w - 12 * u, 29 * u, 4.5f * u, Ui.a(Ui.TEXT, 0x12));
            for (int i = 0; i < 5; i++) {
                p.setColor(i == 0 ? Ui.HONEY : Ui.a(Ui.TEXT, 0x59));
                c.drawCircle((17 + i * 7.5f) * u, 24.5f * u, 2 * u, p);
            }
            // plain list rows with chevrons
            for (int i = 0; i < 3; i++) {
                float y = (34 + i * 5.5f) * u;
                p.setColor(Ui.a(Ui.TEXT, 0x59));
                c.drawCircle(14 * u, y + 1.5f * u, 1.6f * u, p);
                box(c, 19 * u, y, (30 + (i % 3) * 4) * u, y + 2 * u, u, Ui.a(Ui.TEXT, 0x73));
                box(c, w - 16 * u, y + 0.5f * u, w - 13 * u, y + 2.5f * u, 0.5f * u, Ui.a(Ui.TEXT, 0x73));
            }
        }
        // fake page lines below the panel
        for (int i = 0; i < 6; i++) {
            float y = (54 + i * 6) * u;
            box(c, 7 * u, y, w - (i % 3 == 2 ? 20 : 8) * u, y + 2 * u, u, Ui.a(Ui.TEXT, 0x30));
        }
    }
}
