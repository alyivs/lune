package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;

/** One line of favorites in the sky: three places at different heights, tied to each other and to the lines above and below. */
final class Constellation extends ViewGroup {
    static final int COLS = 3;
    private static final int[][] DROP = {{14, 46, 2}, {36, 4, 44}};
    /** Where the planet's center is inside its cell, and how much room it needs before a tie starts. */
    static final int CENTER = 46, CLEAR = 40, HEIGHT = 158;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float u = getResources().getDisplayMetrics().density;
    private int line, count, below;

    Constellation(Context c) {
        super(c);
        setWillNotDraw(false);
        paint.setStrokeWidth(1.2f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** line: which one it is, from the top; below: how many favorites the next one has. */
    void place(int line, int count, int below) {
        if (this.line != line || this.count != count || this.below != below) {
            this.line = line;
            this.count = count;
            this.below = below;
            requestLayout();
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w / COLS, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }
        setMeasuredDimension(w, Math.round(HEIGHT * u));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int cell = getWidth() / COLS;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int y = Math.round(DROP[line & 1][i] * u);
            v.layout(cell * i, y, cell * i + cell, y + v.getMeasuredHeight());
        }
    }

    private float x(int col) {
        return getWidth() / (float) COLS * (col + 0.5f);
    }

    private float y(int line, int col) {
        return (DROP[line & 1][col] + CENTER) * u;
    }

    @Override
    protected void onDraw(Canvas c) {
        paint.setColor(Ui.a(Ui.HONEY, 0x6A));
        for (int i = 0; i + 1 < count; i++) {
            tie(c, x(i), y(line, i), x(i + 1), y(line, i + 1));
        }
        float step = HEIGHT * u;
        if (below > 0) {
            int from = below > 1 ? 2 : 1;
            tie(c, x(from), y(line, from), x(from - 1), y(line + 1, from - 1) + step);
        }
        if (line > 0) {
            int from = count > 1 ? 2 : 1;
            tie(c, x(from), y(line - 1, from) - step, x(from - 1), y(line, from - 1));
        }
    }

    /** A thread from edge to edge of two planets, with a tiny star in the middle. */
    private void tie(Canvas c, float ax, float ay, float bx, float by) {
        float len = (float) Math.hypot(bx - ax, by - ay), cut = CLEAR * u;
        if (len <= cut * 2) {
            return;
        }
        float kx = (bx - ax) / len, ky = (by - ay) / len;
        c.drawLine(ax + kx * cut, ay + ky * cut, bx - kx * cut, by - ky * cut, paint);
        c.drawCircle((ax + bx) / 2f, (ay + by) / 2f, 2.2f * u, paint);
    }
}
