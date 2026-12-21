package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Thumbnail of the tab strip: 0 thin strip (icons only), 1 photo tabs (cards with the page image). */
final class TabStyleCard extends View {
    private static final float[] THUMB_TINTS = {0xFF8E6FB8, 0xFFC26A8A, 0xFF5E8FB8};
    private final int style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    TabStyleCard(Context c, int style) {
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
        // address pill
        box(c, 5 * u, 4 * u, w - 5 * u, 13 * u, 4.5f * u, Ui.BAR);
        p.setColor(Ui.a(Ui.TEXT, 0x8C));
        c.drawCircle(10 * u, 8.5f * u, 1.8f * u, p);
        box(c, 15 * u, 7.5f * u, 38 * u, 9.5f * u, u, Ui.a(Ui.TEXT, 0x73));
        if (style == 0) {
            // thin strip: small icon tabs only
            for (int i = 0; i < 3; i++) {
                float x0 = (5 + i * 13) * u;
                box(c, x0, 16 * u, x0 + 12 * u, 25 * u, 3 * u, i == 0 ? Ui.a(Ui.HONEY, 0x40) : Ui.a(Ui.PANEL, 0xB3));
                p.setColor(i == 0 ? Ui.HONEY : Ui.a(Ui.TEXT, 0x99));
                c.drawCircle(x0 + 6 * u, 20.5f * u, 2.2f * u, p);
            }
            box(c, 46 * u, 17 * u, 52 * u, 24 * u, 3.5f * u, Ui.a(Ui.HONEY, 0x33));
        } else {
            // photo tabs: cards with a tinted thumb and a name line
            for (int i = 0; i < 3; i++) {
                float x0 = (5 + i * 17.5f) * u;
                box(c, x0, 16 * u, x0 + 16 * u, 34 * u, 3 * u, i == 0 ? Ui.a(Ui.HONEY, 0x40) : Ui.a(Ui.PANEL, 0xB3));
                box(c, x0 + 1.5f * u, 17.5f * u, x0 + 14.5f * u, 27 * u, 2 * u, THUMB_TINTS[i]);
                box(c, x0 + 2 * u, 29.5f * u, x0 + (i == 1 ? 10 : 13) * u, 31.5f * u, u, Ui.a(Ui.TEXT, 0x8C));
            }
            box(c, 5 * u, 36 * u, w - 5 * u, 38 * u, 2 * u, Ui.a(Ui.TEXT, 0x12));
        }
        // fake page lines below
        int from = style == 0 ? 28 : 41;
        for (int i = 0; i < 6; i++) {
            float y = (from + i * 6) * u;
            box(c, 7 * u, y, w - (i % 3 == 2 ? 20 : 8) * u, y + 2 * u, u, Ui.a(Ui.TEXT, 0x30));
        }
    }
}
