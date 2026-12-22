package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** One stop on the protection line: a moon that is fuller the stronger the level, big and glowing when it is the current one. */
final class MoonStop extends View {
    private static final int[] PHASE = {-1, 1, 3, 5};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final float u = getResources().getDisplayMetrics().density;
    private final int level, current;

    /** current: level in use, or -1 when the person mixed their own. */
    MoonStop(Context c, int level, int current) {
        super(c);
        this.level = level;
        this.current = current;
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f;
        boolean on = level == current;
        float r = (on ? 29 : 17) * u, gap = r + 9 * u;
        p.setStrokeWidth(1.5f * u);
        if (level > 0) {
            p.setColor(level <= current ? Ui.HONEY : Ui.a(Ui.TEXT, 0x2A));
            c.drawLine(0, y, x - gap, y, p);
        }
        if (level < PHASE.length - 1) {
            p.setColor(level < current ? Ui.HONEY : Ui.a(Ui.TEXT, 0x2A));
            c.drawLine(x + gap, y, getWidth(), y, p);
        }
        boolean light = Ui.light();
        if (on) {
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(x, y, r * 1.7f, Ui.a(Ui.HONEY, 0x70), Ui.a(Ui.HONEY, 0), Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 1.7f, p);
            p.setShader(null);
        }
        MoonDot.draw(c, p, box, PHASE[level] < 0 ? null : MoonDot.phase(getContext(), PHASE[level], true), x, y, r,
                light ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.4f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.14f),
                MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, light ? 0.9f : on ? 0.6f : 0.35f));
        if (PHASE[level] < 0) {
            // new moon: only its edge can be seen
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u);
            p.setColor(Ui.a(Ui.TEXT, 0x50));
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.FILL);
        }
    }
}
