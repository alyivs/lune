package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/**
 * The "moon" notice: a moon disc that fills left to right as the download grows, the
 * picture revealed inside the lit part, with soft stars twinkling around it.
 */
final class CuteNotice extends View {
    private static final int PINK = 0xFFFF7BAC, SOFT = 0xFFFFD3E2, ROSE = 0xFFE8467F, SAD = 0xFF9A8FB0;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path big = new Path(), small = new Path(), wave = new Path();
    private final Matrix m = new Matrix();
    private final RectF r = new RectF();
    private Bitmap pic;
    private String number = "";
    private float target, now;
    private boolean bad, done;
    private long doneAt;
    /** Cached screen density and bitmap shader: both were looked up/created on every animation frame. */
    private final float u;
    private BitmapShader skin;
    private Bitmap skinPic;
    private android.graphics.RadialGradient glowGrad;
    private float glowR = -1f;
    private int glowTheme = -1;
    private android.graphics.LinearGradient litGrad;
    private float litW = -1f;
    private int litTheme = -1;
    private boolean litBad;
    /** Label width cached per text: measureText ran on every 32 ms frame while the number changes on ~250 ms ticks. */
    private String labelText;
    private float labelWide;

    CuteNotice(Context c) {
        super(c);
        u = Ui.dp(c, 1);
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

    /** Heart of width 2s centered at (x, y). */
    static void heart(Path path, float x, float y, float s) {
        path.reset();
        path.moveTo(x, y - s * 0.45f);
        path.cubicTo(x + s * 0.25f, y - s * 1.0f, x + s * 1.05f, y - s * 0.95f, x + s, y - s * 0.25f);
        path.cubicTo(x + s * 0.97f, y + s * 0.25f, x + s * 0.4f, y + s * 0.55f, x, y + s * 0.9f);
        path.cubicTo(x - s * 0.4f, y + s * 0.55f, x - s * 0.97f, y + s * 0.25f, x - s, y - s * 0.25f);
        path.cubicTo(x - s * 1.05f, y - s * 0.95f, x - s * 0.25f, y - s * 1.0f, x, y - s * 0.45f);
        path.close();
    }

    private void little(Canvas c, float x, float y, float s, int color, float alpha) {
        heart(small, x, y, s);
        p.setColor(color);
        p.setAlpha((int) (255 * Math.max(0f, Math.min(1f, alpha))));
        c.drawPath(small, p);
        p.setAlpha(255);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = 52 * u, rad = 40 * u;
        long time = android.os.SystemClock.uptimeMillis();
        now += (target - now) * 0.1f;
        if (Math.abs(target - now) < 0.003f) {
            now = target;
        }
        float since = done ? (time - doneAt) / 1000f : 0f;
        float part = done && !bad ? 1f : now;

        // twinkling four-point stars around the moon
        for (int i = 0; i < 10; i++) {
            double ang = i * 2.399963;
            float dist = (46 + (i * 13) % 34) * u;
            float x = cx + (float) Math.cos(ang) * dist * 1.45f;
            float y = cy + (float) Math.sin(ang) * dist * 0.72f;
            float tw = 0.3f + 0.7f * Math.abs((float) Math.sin(time / 620.0 + i * 1.7));
            float r = (2f + (i % 3) * 1.2f) * u * tw;
            if (r <= 0.4f) continue;
            small.reset();
            for (int k = 0; k < 8; k++) {
                double sa = Math.PI * k / 4 - Math.PI / 2;
                double sr = (k % 2 == 0) ? r : r * 0.25;
                float px = (float) (x + sr * Math.cos(sa)), py = (float) (y + sr * Math.sin(sa));
                if (k == 0) small.moveTo(px, py); else small.lineTo(px, py);
            }
            small.close();
            p.setColor(Ui.a(i % 3 == 0 ? Ui.BLUSH : Ui.TEXT, (int) (0xB3 * tw)));
            c.drawPath(small, p);
        }

        // soft glow behind the disc
        if (glowGrad == null || glowR != rad || glowTheme != Ui.theme) {
            glowR = rad;
            glowTheme = Ui.theme;
            glowGrad = new android.graphics.RadialGradient(cx, cy, rad * 1.9f,
                    new int[]{Ui.a(Ui.HONEY, 0x30), 0x00000000}, null, android.graphics.Shader.TileMode.CLAMP);
        }
        p.setShader(glowGrad);
        c.drawCircle(cx, cy, rad * 1.9f, p);
        p.setShader(null);

        // unlit disc, then the lit part revealed left to right (picture inside, or gradient)
        p.setColor(Ui.a(Ui.BAR, 0xB3));
        c.drawCircle(cx, cy, rad, p);
        Path discPath = new Path();
        discPath.addCircle(cx, cy, rad, Path.Direction.CW);
        c.save();
        c.clipPath(discPath);
        if (pic != null) {
            if (skin == null || skinPic != pic) {
                skin = new BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                skinPic = pic;
            }
            float scale = 2 * rad / Math.min(pic.getWidth(), pic.getHeight());
            m.setScale(scale, scale);
            m.postTranslate(cx - pic.getWidth() * scale / 2f, cy - pic.getHeight() * scale / 2f);
            skin.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            p.setShader(skin);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
        } else {
            if (litGrad == null || litW != getWidth() || litTheme != Ui.theme || litBad != bad) {
                litW = getWidth();
                litTheme = Ui.theme;
                litBad = bad;
                litGrad = new android.graphics.LinearGradient(cx - rad, cy - rad, cx + rad, cy + rad,
                        new int[]{bad ? SAD : Ui.BLUSH, bad ? SAD : Ui.HONEY}, null, android.graphics.Shader.TileMode.CLAMP);
            }
            p.setShader(litGrad);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
        }
        // terminator: three soft shadow bands past the lit edge
        float xTerm = cx - rad + 2 * rad * Math.max(0f, Math.min(1f, part));
        int[] bandCols = {Ui.a(Ui.BAR, 0x59), Ui.a(Ui.BAR, 0x99), Ui.a(Ui.BAR, 0xEB)};
        for (int sBand = 0; sBand < 3; sBand++) {
            float bx = xTerm + (sBand - 1) * 4 * u;
            p.setColor(bandCols[sBand]);
            c.drawRect(bx, cy - rad, Math.min(cx + rad, bx + 4 * u), cy + rad, p);
        }
        // the full shadow covers whatever is past the last band
        p.setColor(bandCols[2]);
        if (xTerm + 6 * u < cx + rad) {
            c.drawRect(xTerm + 6 * u, cy - rad, cx + rad, cy + rad, p);
        }
        c.restore();

        // thin ring around the moon
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * u);
        p.setColor(Ui.a(Ui.HONEY, 0x8C));
        c.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.FILL);

        // finishing ripple
        if (done && !bad && since < 1.1f) {
            float k = Math.min(1f, since / 1.1f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * u * (1 - k));
            p.setColor(Ui.a(Ui.HONEY, (int) (0xB3 * (1 - k))));
            c.drawCircle(cx, cy, rad + 8 * u + 26 * u * k, p);
            p.setStyle(Paint.Style.FILL);
        }

        // pill with the number
        String text = done ? bad ? "✕" : "✓" : number;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Ui.mediumBold());
        p.setTextSize(13 * u);
        float wide;
        if (text.equals(labelText)) {
            wide = labelWide;
        } else {
            labelText = text;
            labelWide = wide = Math.max(44 * u, p.measureText(text) + 22 * u);
        }
        float y = 103 * u;
        r.set(cx - wide / 2, y - 11 * u, cx + wide / 2, y + 11 * u);
        p.setColor(bad ? SAD : Ui.HONEY);
        p.setShadowLayer(5 * u, 0, 2 * u, 0x55000000);
        c.drawRoundRect(r, 11 * u, 11 * u, p);
        p.clearShadowLayer();
        p.setColor(bad ? 0xFFFFFFFF : Ui.BAR);
        c.drawText(text, cx, y - (p.ascent() + p.descent()) / 2f, p);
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
