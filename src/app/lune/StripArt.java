package app.lune;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.LinearLayout;

/** What is drawn behind the icons of the favorites strip: the lines of a constellation, a neon thread, the moon with its orbits or a moon under each icon. */
final class StripArt extends Drawable {
    private final LinearLayout row;
    static final int STARS = 0;
    static final int NEON = 1;
    static final int MOON = 2;
    static final int PHASES = 3;
    /** Where the icons start when the moon comes first, in dp. */
    static final int MOON_ROOM = 62;
    private final int kind;
    private final android.graphics.RectF box = new android.graphics.RectF();
    private final float u;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    StripArt(LinearLayout row, int kind) {
        this.row = row;
        this.kind = kind;
        u = row.getResources().getDisplayMetrics().density;
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    public void draw(Canvas c) {
        int n = row.getChildCount();
        if (n == 0) {
            return;
        }
        if (kind == MOON) {
            float x = 29 * u, y = row.getHeight() / 2f;
            // each site on its own orbit
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u);
            for (int i = 0; i < n; i++) {
                View v = row.getChildAt(i);
                float far = v.getX() + v.getWidth() / 2f - x, clear = (float) Math.toDegrees((v.getHeight() / 2f + 2.5f * u) / far);
                p.setColor(Ui.a(Ui.HONEY, Math.max(0x38, 0xA0 - i * 0x12)));
                box.set(x - far, y - far, x + far, y + far);
                c.drawArc(box, clear, 40, false, p);
                c.drawArc(box, -clear - 40, 40, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            MoonDot.lit(c, p, box, row.getContext(), x, y, 14 * u, 4);
            return;
        }
        if (kind == PHASES) {
            // from new to full along the strip
            for (int i = 0; i < n; i++) {
                View v = row.getChildAt(i);
                MoonDot.lit(c, p, box, row.getContext(), v.getX() + v.getWidth() / 2f, v.getY() + v.getHeight() / 2f, 15 * u, n < 2 ? 5 : Math.round(Math.min(1f, i / (float) Math.min(5, n - 1)) * 5));
            }
            return;
        }
        if (kind == STARS) {
            for (int i = 0; i + 1 < n; i++) {
                View a = row.getChildAt(i), b = row.getChildAt(i + 1);
                float ax = a.getX() + a.getWidth() / 2f, ay = a.getY() + a.getHeight() / 2f;
                float bx = b.getX() + b.getWidth() / 2f, by = b.getY() + b.getHeight() / 2f;
                float far = (float) Math.hypot(bx - ax, by - ay), gap = a.getWidth() / 2f + 3 * u;
                if (far <= gap * 2) {
                    continue;
                }
                float dx = (bx - ax) / far * gap, dy = (by - ay) / far * gap;
                p.setStrokeWidth(1.2f * u);
                p.setColor(Ui.a(Ui.HONEY, 0x90));
                c.drawLine(ax + dx, ay + dy, bx - dx, by - dy, p);
                p.setColor(Ui.HONEY);
                c.drawCircle((ax + bx) / 2f, (ay + by) / 2f, 1.5f * u, p);
            }
            return;
        }
        float y = row.getHeight() - 5 * u;
        View first = row.getChildAt(0), last = row.getChildAt(n - 1);
        p.setStrokeWidth(u);
        p.setColor(Ui.a(Ui.HONEY, 0x38));
        c.drawLine(first.getX() - 2 * u, y, last.getX() + last.getWidth() + 2 * u, y, p);
        for (int i = 0; i < n; i++) {
            View v = row.getChildAt(i);
            float x = v.getX() + v.getWidth() / 2f, half = 6 * u;
            p.setStrokeWidth(5.5f * u);
            p.setColor(Ui.a(Ui.HONEY, 0x30));
            c.drawLine(x - half, y, x + half, y, p);
            p.setStrokeWidth(1.8f * u);
            p.setColor(Ui.light() ? Ui.HONEY : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.45f));
            c.drawLine(x - half, y, x + half, y, p);
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
