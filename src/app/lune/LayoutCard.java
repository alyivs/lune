package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;

/** Thumbnail of a phone with the address bar on top or at the bottom and, or not, the button bar. */
final class LayoutCard extends View {
    private final boolean addrBottom;
    private final boolean nav;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float u;
    private final DashPathEffect dash;

    private boolean hideAddr;
    private boolean hideNav;

    /** Marks the bars that vanish on scroll: they stay dimmed and dashed. */
    void hiding(boolean addr, boolean nav) {
        hideAddr = addr;
        hideNav = nav;
    }

    LayoutCard(Context c, boolean addrBottom, boolean nav) {
        super(c);
        this.addrBottom = addrBottom;
        this.nav = nav;
        u = c.getResources().getDisplayMetrics().density;
        dash = new DashPathEffect(new float[]{3 * u, 2 * u}, 0);
    }

    /** Dims without saveLayer: multiplies the color's alpha instead of opening an off-screen layer. */
    private static int fade(int color, int factor) {
        int a = ((color >>> 24) * factor) / 255;
        return (a << 24) | (color & 0xFFFFFF);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float line = 1.2f * u;
        // the phone body
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.BG);
        c.drawRoundRect(0, 0, w, h, 10 * u, 10 * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(line);
        p.setColor(Ui.a(Ui.TEXT, 0x55));
        c.drawRoundRect(line / 2, line / 2, w - line / 2, h - line / 2, 10 * u, 10 * u, p);
        p.setStyle(Paint.Style.FILL);

        float m = 5 * u;
        float navH = 11 * u, addrH = 12 * u;
        float topEdge = 8 * u;                       // below the "notch"
        float botEdge = h - 7 * u;
        float navTop = botEdge - navH;

        // the page: a block and some lines
        p.setColor(Ui.a(Ui.TEXT, 0x14));
        float pageTop = addrBottom ? topEdge + 2 * u : topEdge + addrH + 6 * u;
        float pageBot = (nav ? navTop : botEdge) - (addrBottom ? addrH + 6 * u : 4 * u);
        c.drawRoundRect(m + 2 * u, pageTop, w - m - 2 * u, pageTop + 14 * u, 3 * u, 3 * u, p);
        for (int i = 0; i < 4; i++) {
            float y = pageTop + 20 * u + i * 6 * u;
            if (y + 2 * u > pageBot) {
                break;
            }
            c.drawRoundRect(m + 2 * u, y, w - m - (i % 2 == 0 ? 2 : 10) * u, y + 2.4f * u, 1.2f * u, 1.2f * u, p);
        }

        // the address bar (pill)
        float ay = addrBottom ? (nav ? navTop - addrH - 3 * u : botEdge - addrH) : topEdge;
        int barColor = hideAddr ? fade(Ui.BAR, 0x4D) : Ui.BAR;
        int ringColor = hideAddr ? fade(Ui.a(Ui.HONEY, 0xAA), 0x4D) : Ui.a(Ui.HONEY, 0xAA);
        int dotColor = hideAddr ? fade(Ui.HONEY, 0x4D) : Ui.HONEY;
        int lineColor = hideAddr ? fade(Ui.a(Ui.TEXT, 0x77), 0x4D) : Ui.a(Ui.TEXT, 0x77);
        int menuColor = hideAddr ? fade(Ui.a(Ui.TEXT, 0xAA), 0x4D) : Ui.a(Ui.TEXT, 0xAA);
        p.setColor(barColor);
        c.drawRoundRect(m, ay, w - m, ay + addrH, 6 * u, 6 * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(u);
        p.setColor(ringColor);
        if (hideAddr) {
            p.setPathEffect(dash);
        }
        c.drawRoundRect(m, ay, w - m, ay + addrH, 6 * u, 6 * u, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        float cy = ay + addrH / 2;
        p.setColor(dotColor);
        c.drawCircle(m + 5 * u, cy, 2.4f * u, p);
        p.setColor(lineColor);
        c.drawRoundRect(m + 11 * u, cy - 1 * u, w - m - (nav ? 6 : 18) * u, cy + 1 * u, u, u, p);
        if (!nav) {
            // without the button bar, tabs and menu move up into the address
            p.setColor(menuColor);
            c.drawCircle(w - m - 11 * u, cy, 1.3f * u, p);
            c.drawCircle(w - m - 6 * u, cy, 1.3f * u, p);
        }

        // the button bar, at the bottom
        if (nav) {
            p.setColor(hideNav ? fade(Ui.BAR, 0x4D) : Ui.BAR);
            c.drawRoundRect(m, navTop, w - m, botEdge, 5 * u, 5 * u, p);
            if (hideNav) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u);
                p.setColor(fade(Ui.a(Ui.HONEY, 0xAA), 0x4D));
                p.setPathEffect(dash);
                c.drawRoundRect(m, navTop, w - m, botEdge, 5 * u, 5 * u, p);
                p.setPathEffect(null);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(hideNav ? fade(Ui.a(Ui.TEXT, 0xAA), 0x4D) : Ui.a(Ui.TEXT, 0xAA));
            float gap = (w - 2 * m) / 6f;
            for (int i = 1; i <= 5; i++) {
                c.drawCircle(m + gap * i, navTop + navH / 2, 1.3f * u, p);
            }
        }
    }
}
