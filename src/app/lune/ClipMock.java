package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Little profile phone, with the copied-link pill on top or at the bottom: shows where it's going to appear. */
final class ClipMock extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF pill = new RectF();
    private final float d;
    private final boolean top;
    private boolean on;

    ClipMock(Context c, boolean top) {
        super(c);
        this.top = top;
        d = c.getResources().getDisplayMetrics().density;
    }

    void setOn(boolean on) {
        this.on = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = Math.min(getWidth(), 46 * d), h = getHeight();
        float x0 = (getWidth() - w) / 2f;
        // phone body
        r.set(x0, 2 * d, x0 + w, h - 2 * d);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.a(Ui.TEXT, on ? 0x1E : 0x12));
        c.drawRoundRect(r, 9 * d, 9 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * d);
        p.setColor(on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x55));
        c.drawRoundRect(r, 9 * d, 9 * d, p);
        // content lines
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.a(Ui.TEXT, 0x30));
        float ly = r.top + (top ? 26 : 12) * d;
        for (int i = 0; i < 3; i++) {
            c.drawRoundRect(r.left + 7 * d, ly, r.right - (i == 2 ? 18 : 7) * d, ly + 3.5f * d, 2 * d, 2 * d, p);
            ly += 9 * d;
        }
        // the pill
        float pw = w - 14 * d, ph = 11 * d;
        float py = top ? r.top + 7 * d : r.bottom - 7 * d - ph;
        pill.set(r.left + 7 * d, py, r.left + 7 * d + pw, py + ph);
        p.setColor(on ? Ui.HONEY : Ui.a(Ui.TEXT, 0x88));
        c.drawRoundRect(pill, ph / 2, ph / 2, p);
        p.setColor(on ? Ui.BAR : Ui.a(Ui.BAR, 0xCC));
        c.drawCircle(pill.left + ph / 2, pill.centerY(), 2 * d, p);
    }
}
