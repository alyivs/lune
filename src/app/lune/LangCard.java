package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Preview of a target language: its greeting big, its own name under it and its code in a honey pill. */
final class LangCard extends View {
    private final String greeting;
    private final String nativeName;
    private final String code;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    LangCard(Context c, String greeting, String nativeName, String code) {
        super(c);
        this.greeting = greeting;
        this.nativeName = nativeName;
        this.code = code;
    }

    private void box(Canvas c, float l, float t, float rr, float b, float round, int color) {
        p.setColor(color);
        r.set(l, t, rr, b);
        c.drawRoundRect(r, round, round, p);
    }

    private void centered(Canvas c, String s, float cx, float baseline, float size, int color, android.graphics.Typeface face) {
        p.setTypeface(face);
        p.setTextSize(size);
        float w = p.measureText(s);
        float fit = w > 0 ? Math.min(1f, (44 * (getWidth() / 58f)) / w) : 1f;
        if (fit < 1f) {
            p.setTextSize(size * fit);
        }
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(color);
        c.drawText(s, cx - p.measureText(s) / 2f, baseline, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float u = w / 58f;
        box(c, 0, 0, w, h, 8 * u, Ui.BG);
        // inner panel
        box(c, 5 * u, 5 * u, w - 5 * u, h - 5 * u, 6 * u, Ui.BAR);
        float cx = w / 2f;
        // honey code pill at the top
        String top = code.toUpperCase(java.util.Locale.ROOT);
        p.setTypeface(Ui.monoBold());
        p.setTextSize(4.2f * u);
        float tw = p.measureText(top);
        box(c, cx - tw / 2f - 5 * u, 12 * u, cx + tw / 2f + 5 * u, 20 * u, 4 * u, Ui.a(Ui.HONEY, 0x2E));
        p.setColor(Ui.HONEY);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText(top, cx - tw / 2f, 17.6f * u, p);
        // greeting, big and serene
        centered(c, greeting, cx, 42 * u, 9 * u, Ui.TEXT, Ui.serifBold());
        // the language in its own name
        centered(c, nativeName, cx, 52 * u, 4.6f * u, Ui.DIM, Ui.sansLight());
        // a small honey rule
        box(c, cx - 6 * u, 58 * u, cx + 6 * u, 59.4f * u, 0.7f * u, Ui.HONEY);
        // lines of a page already translated, quiet at the bottom
        for (int i = 0; i < 5; i++) {
            float y = (66 + i * 5.5f) * u;
            box(c, 12 * u, y, w - (i % 3 == 2 ? 22 : 12) * u, y + 1.8f * u, 0.9f * u, Ui.a(Ui.TEXT, 0x30));
        }
    }
}
