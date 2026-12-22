package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Preview of a target language: just its greeting, and its code small underneath. */
final class LangCard extends View {
    private final String greeting;
    private final String code;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    LangCard(Context c, String greeting, String code) {
        super(c);
        this.greeting = greeting;
        this.code = code;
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
        box(c, 0, 0, w, h, 8 * u, Ui.BG);
        box(c, 5 * u, 5 * u, w - 5 * u, h - 5 * u, 6 * u, Ui.BAR);
        float cx = w / 2f;
        // one honey dot
        p.setColor(Ui.HONEY);
        c.drawCircle(cx, 26 * u, 1.4f * u, p);
        // greeting, the only word on the card
        p.setTypeface(Ui.serifBold());
        p.setTextSize(15 * u);
        String s = greeting;
        float gw = p.measureText(s);
        float fit = gw > 42 * u ? (42 * u) / gw : 1f;
        if (fit < 1f) {
            p.setTextSize(15 * u * fit);
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Ui.TEXT);
        c.drawText(s, cx, 51 * u, p);
        // code, small mono letter-spaced under it (nudged by half the trailing space so it sits centred)
        p.setTypeface(Ui.mono());
        p.setTextSize(4.4f * u);
        p.setLetterSpacing(0.35f);
        p.setColor(Ui.a(Ui.HONEY, 0xD9));
        c.drawText(code.toUpperCase(java.util.Locale.ROOT), cx + 0.77f * u, 70 * u, p);
        p.setLetterSpacing(0f);
    }
}
