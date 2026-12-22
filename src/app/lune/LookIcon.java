package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Button that switches how a list looks: draws the arrangement a tap leads to. */
final class LookIcon extends View {
    static final int GRID = 0, MOSAIC = 1, ROWS = 2, GROUPED = 3, SKY = 4;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float u = getResources().getDisplayMetrics().density;
    private int kind;

    LookIcon(Context c) {
        super(c);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(1.5f * u);
    }

    void set(int kind, String name) {
        this.kind = kind;
        setContentDescription(name);
        setTooltipText(name);
        invalidate();
    }

    private void box(Canvas c, float l, float t, float r, float b) {
        c.drawRoundRect(l, t, r, b, 2 * u, 2 * u, paint);
    }

    /** A line between two stars, without touching them. */
    private void tie(Canvas c, float ax, float ay, float bx, float by) {
        float k = 4 * u / (float) Math.hypot(bx - ax, by - ay);
        c.drawLine(ax + (bx - ax) * k, ay + (by - ay) * k, bx - (bx - ax) * k, by - (by - ay) * k, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        paint.setColor(Ui.TEXT);
        float side = 17 * u, x = (getWidth() - side) / 2f, y = (getHeight() - side) / 2f, gap = 3 * u, half = (side - gap) / 2f;
        switch (kind) {
            case GRID:
                for (int i = 0; i < 4; i++) {
                    float left = x + (i % 2) * (half + gap), top = y + (i / 2) * (half + gap);
                    box(c, left, top, left + half, top + half);
                }
                break;
            case MOSAIC:
                float wide = side * 0.6f;
                box(c, x, y, x + wide, y + side);
                box(c, x + wide + gap, y, x + side, y + half);
                box(c, x + wide + gap, y + half + gap, x + side, y + side);
                break;
            case SKY:
                float ax = x + 2 * u, ay = y + side * 0.62f, bx = x + side * 0.5f, by = y + 2 * u, ex = x + side - 2 * u, ey = y + side - 3 * u;
                c.drawCircle(ax, ay, 2 * u, paint);
                c.drawCircle(bx, by, 2 * u, paint);
                c.drawCircle(ex, ey, 2 * u, paint);
                tie(c, ax, ay, bx, by);
                tie(c, bx, by, ex, ey);
                break;
            default:
                for (int i = 0; i < 3; i++) {
                    float cy = y + side * (0.12f + 0.38f * i);
                    c.drawCircle(x + 3 * u, cy, kind == ROWS ? 1.5f * u : i == 0 ? 3 * u : u, paint);
                    c.drawLine(x + 9 * u, cy, x + (kind == ROWS || i == 0 ? side : side * 0.85f), cy, paint);
                }
        }
    }
}
