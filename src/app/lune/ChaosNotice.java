package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * The "prism" notice: a glass panel with angled facets behind the picture, a segmented
 * progress bar and a shine sweep when it finishes.
 */
final class ChaosNotice extends View {
    private static final int N = 8;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    /** Per shard: when it fits in, where it orbits, with what radius and which way it spins. */
    private final float[][] bit = new float[N * N][4];
    private Bitmap pic;
    private String number = "";
    private float target, now;
    private boolean bad, done;
    private long doneAt;
    private final float[] hsv = new float[3];
    private android.graphics.LinearGradient panelGrad;
    private float panelW = -1f;
    private int panelTheme = -1;
    private final android.graphics.Path facet = new android.graphics.Path();
    private final android.graphics.Path panelPath = new android.graphics.Path();
    /** Label width cached per text: measureText ran on every 32 ms frame while the number stays for ~250 ms ticks. */
    private String labelText;
    private float labelWide;
    /** Cached screen density: was looked up on every animation frame. */
    private final float u;

    ChaosNotice(Context c) {
        super(c);
        u = Ui.dp(c, 1);
        java.util.Random r = new java.util.Random();
        for (float[] b : bit) {
            b[0] = r.nextFloat() * 0.86f;
            b[1] = r.nextFloat() * (float) Math.PI * 2;
            b[2] = 0.35f + r.nextFloat() * 0.65f;
            b[3] = (r.nextBoolean() ? 1 : -1) * (0.5f + r.nextFloat());
        }
    }

    void set(Bitmap pic, String number, float part, boolean bad, boolean done) {
        if (this.pic == pic && this.bad == bad && this.done == done && this.target == part
                && this.number.equals(number)) {
            return;
        }
        this.pic = pic;
        this.number = number;
        this.target = part;
        this.bad = bad;
        if (done && !this.done) {
            doneAt = android.os.SystemClock.uptimeMillis();
        }
        this.done = done;
        invalidate();
    }

    private int rainbow(float turn, int alpha) {
        hsv[0] = (turn % 1f + 1f) % 1f * 360f;
        hsv[1] = 0.65f;
        hsv[2] = 1f;
        return Color.HSVToColor(alpha, hsv);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = 52 * u;
        long time = android.os.SystemClock.uptimeMillis();
        now += (target - now) * 0.1f;
        if (Math.abs(target - now) < 0.003f) {
            now = target;
        }
        float since = done ? (time - doneAt) / 900f : 0f;

        // glass panel with a hairline gradient edge
        panelPath.reset();
        panelPath.addRoundRect(cx - 78 * u, 12 * u, cx + 78 * u, 104 * u, 16 * u, 16 * u, android.graphics.Path.Direction.CW);
        p.setColor(Ui.a(Ui.BAR, 0xE6));
        c.drawPath(panelPath, p);
        if (panelGrad == null || panelW != getWidth() || panelTheme != Ui.theme) {
            panelW = getWidth();
            panelTheme = Ui.theme;
            panelGrad = new android.graphics.LinearGradient(cx - 78 * u, 0, cx + 78 * u, 0,
                    new int[]{Ui.a(Ui.HONEY, 0xB3), Ui.a(Ui.BLUSH, 0xB3)}, null, android.graphics.Shader.TileMode.CLAMP);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, 1.2f * u));
        p.setShader(panelGrad);
        c.drawPath(panelPath, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);

        c.save();
        c.clipPath(panelPath);
        // angled glass facets behind the picture, shifting a little with the progress
        int[] facetCols = {Ui.a(Ui.HONEY, 0x1F), Ui.a(Ui.BLUSH, 0x1A), Ui.a(Ui.TEXT, 0x12)};
        for (int k = 0; k < 3; k++) {
            float x0 = cx - 72 * u + k * 26 * u + (now - 0.5f) * 8 * u * (k - 1);
            facet.reset();
            facet.moveTo(x0, 104 * u);
            facet.lineTo(x0 + 20 * u, 12 * u);
            facet.lineTo(x0 + 40 * u, 12 * u);
            facet.lineTo(x0 + 20 * u, 104 * u);
            facet.close();
            p.setColor(facetCols[k]);
            c.drawPath(facet, p);
        }
        // picture, rounded, on the left of the panel
        float tx0 = cx - 70 * u, ty0 = 22 * u, tx1 = cx - 14 * u, ty1 = 78 * u;
        android.graphics.Path thumbPath = new android.graphics.Path();
        thumbPath.addRoundRect(tx0, ty0, tx1, ty1, 10 * u, 10 * u, android.graphics.Path.Direction.CW);
        if (pic != null) {
            c.save();
            c.clipPath(thumbPath);
            int cut = Math.min(pic.getWidth(), pic.getHeight());
            int sx = (pic.getWidth() - cut) / 2, sy = (pic.getHeight() - cut) / 4;
            src.set(sx, sy, sx + cut, sy + cut);
            dst.set(tx0, ty0, tx1, ty1);
            p.setColor(0xFFFFFFFF);
            c.drawBitmap(pic, src, dst, p);
            c.restore();
        } else {
            p.setColor(Ui.a(Ui.HONEY, 0x59));
            c.drawPath(thumbPath, p);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(20 * u);
            c.drawText("⇣", (tx0 + tx1) / 2, (ty0 + ty1) / 2 - (p.ascent() + p.descent()) / 2f, p);
        }
        // shine sweep across the panel when it finishes
        if (done && !bad && since < 1.1f) {
            float kx = cx - 78 * u + 176 * u * (since / 1.1f);
            facet.reset();
            facet.moveTo(kx, 104 * u);
            facet.lineTo(kx + 26 * u, 12 * u);
            facet.lineTo(kx + 48 * u, 12 * u);
            facet.lineTo(kx + 22 * u, 104 * u);
            facet.close();
            p.setColor(Ui.a(0xFFFFFFFF, (int) (0x66 * (1 - since / 1.1f))));
            c.drawPath(facet, p);
        }
        c.restore();

        // segmented progress along the bottom of the panel
        int segs = 8;
        float segW = (140 * u - (segs - 1) * 4 * u) / segs;
        for (int i = 0; i < segs; i++) {
            float x0 = cx - 70 * u + i * (segW + 4 * u);
            boolean lit = !bad && (i + 0.5f) / segs <= now;
            int act = (int) (now * segs);
            int col = bad ? 0xFFF38BA8 : lit ? (i == act ? Ui.BLUSH : Ui.HONEY) : Ui.a(Ui.TEXT, 0x24);
            if (bad) col = Ui.a(0xFFF38BA8, i < (int) (now * segs) ? 0xE6 : 0x40);
            dst.set(x0, 86 * u, x0 + segW, 91 * u);
            p.setColor(col);
            c.drawRoundRect(dst, 2.5f * u, 2.5f * u, p);
        }

        // percent / check at the top right of the panel
        String text = done ? bad ? "✕" : "✓" : number;
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(Ui.mediumBold());
        p.setTextSize(15 * u);
        p.setColor(bad ? 0xFFF38BA8 : Ui.TEXT);
        c.drawText(text, cx + 70 * u, 42 * u, p);
        p.setTypeface(Typeface.DEFAULT);

        if ((!done || since < 1.1f || now != target) && isAttachedToWindow()) {
            postInvalidateDelayed(32);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        invalidate();
    }
}
