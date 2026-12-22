package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The moon as it was in the sky on a given day. */
final class DayMoon extends View {
    private static final double MONTH = 29.530588;
    /** New moon of January 6, 2000, in days since 1970. */
    private static final double NEW_MOON = 10962.76;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private long day = Long.MIN_VALUE;
    private float lit;
    private boolean waning;

    DayMoon(Context c) {
        super(c);
    }

    void set(long epochDay) {
        if (day == epochDay) {
            return;
        }
        day = epochDay;
        double age = (epochDay + 0.5 - NEW_MOON) / MONTH;
        age -= Math.floor(age);
        lit = (float) ((1 - Math.cos(2 * Math.PI * age)) / 2);
        waning = age > 0.5;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.94f;
        c.save();
        if (waning) {
            c.scale(-1, 1, x, y);
        }
        boolean dark = lit < 0.03f;
        MoonDot.draw(c, paint, box, dark ? null : MoonDot.phase(getContext(), Math.round(lit * 5), true), x, y, r,
                MoonSky.mix(Ui.BG, Ui.HONEY, Ui.light() ? 0.35f : 0.16f), MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.6f));
        c.restore();
        if (dark) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(getResources().getDisplayMetrics().density);
            paint.setColor(Ui.a(Ui.TEXT, 0x60));
            c.drawCircle(x, y, r, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
