package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** The "hologram" notice: panel with cut corners, light running along the edge as it downloads, and a scan over the picture. */
final class HoloNotice extends View {
    private static final int CYAN = 0xFF5EF2FF, VIOLET = 0xFF9D7CFF, MAGENTA = 0xFFFF5FD2, RED = 0xFFFF5470;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path shell = new Path(), photo = new Path(), trail = new Path();
    private final PathMeasure along = new PathMeasure();
    private final Matrix m = new Matrix();
    private Bitmap pic;
    private String name = "", sub = "", number = "";
    private float target, now;
    private boolean bad, done;
    private android.graphics.LinearGradient neon;
    private float neonW, neonH;
    private boolean neonBad;
    private android.graphics.LinearGradient shade;
    private float shadeW, shadeH;
    private android.graphics.LinearGradient scan;
    private float scanU;
    private boolean scanBad;
    private final Matrix scanMat = new Matrix();
    private final float[] tip = new float[2];
    /** Cached screen density and panel paths: the paths were rebuilt on every animation frame. */
    private final float u;
    private int pathW = -1, pathH = -1;
    private BitmapShader skin;
    private Bitmap skinPic;
    /** Ellipsized name cached: the hologram repaints every 32 ms and ellipsize used to measure and build a string each frame. */
    private String fitName, fitText;
    private float fitAvail = Float.NaN;
    /** Width of the number cached per text: the monoBold 16u measure ran on every 32 ms frame. */
    private String numFor;
    private float numTaken;

    HoloNotice(Context c) {
        super(c);
        u = Ui.dp(c, 1);
    }

    void set(Bitmap pic, String name, String sub, String number, float part, boolean bad, boolean done) {
        if (this.pic == pic && this.bad == bad && this.done == done && this.target == part
                && this.name.equals(name) && this.sub.equals(sub) && this.number.equals(number)) {
            return;
        }
        this.pic = pic;
        this.name = name;
        this.sub = sub;
        this.number = number;
        this.target = part;
        this.bad = bad;
        this.done = done;
        invalidate();
    }

    /** Rectangle with the top-left and bottom-right corners cut and the others just nicked. */
    private static void cut(Path path, float l, float t, float r, float b, float big, float small) {
        path.reset();
        path.moveTo(l + big, t);
        path.lineTo(r - small, t);
        path.lineTo(r, t + small);
        path.lineTo(r, b - big);
        path.lineTo(r - big, b);
        path.lineTo(l + small, b);
        path.lineTo(l, b - small);
        path.lineTo(l, t + big);
        path.close();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        long time = android.os.SystemClock.uptimeMillis();
        now += (target - now) * 0.14f;
        if (Math.abs(target - now) < 0.003f) {
            now = target;
        }
        int hot = bad ? RED : CYAN;
        int far = bad ? RED : MAGENTA;
        if (neon == null || neonW != w || neonH != h || neonBad != bad) {
            neon = new LinearGradient(0, 0, w, h, new int[]{hot, bad ? RED : VIOLET, far}, null, Shader.TileMode.CLAMP);
            neonW = w;
            neonH = h;
            neonBad = bad;
        }
        Shader neonShader = neon;

        // near-black glass background, with a very faint grid
        float in = 3 * u;
        float side = h - 20 * u, left = 12 * u, top = 10 * u;
        if (pathW != (int) w || pathH != (int) h) {
            pathW = (int) w;
            pathH = (int) h;
            cut(shell, in, in, w - in, h - in, 14 * u, 4 * u);
            // the picture, also cut out, with the scan line
            cut(photo, left, top, left + side, top + side, 9 * u, 3 * u);
        }
        if (shade == null || shadeW != w || shadeH != h) {
            shade = new LinearGradient(0, 0, w, h, 0xF20A0E1C, 0xF2170B24, Shader.TileMode.CLAMP);
            shadeW = w;
            shadeH = h;
        }
        p.setShader(shade);
        c.drawPath(shell, p);
        p.setShader(null);
        c.save();
        c.clipPath(shell);
        p.setColor(0x0FFFFFFF);
        for (float x = 8 * u; x < w; x += 14 * u) {
            c.drawRect(x, 0, x + u / 2, h, p);
        }
        for (float y = 8 * u; y < h; y += 14 * u) {
            c.drawRect(0, y, w, y + u / 2, p);
        }
        c.restore();

        // dim outline and, on top of it, the light that goes around as it downloads
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(u);
        p.setColor(0x33FFFFFF);
        c.drawPath(shell, p);
        along.setPath(shell, false);
        float length = along.getLength();
        trail.reset();
        along.getSegment(0, length * now, trail, true);
        p.setShader(neonShader);
        p.setAlpha(70);
        p.setStrokeWidth(5 * u);
        c.drawPath(trail, p);
        p.setAlpha(255);
        p.setStrokeWidth(1.6f * u);
        c.drawPath(trail, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        float[] tip = this.tip;
        if (!done && along.getPosTan(length * now, tip, null)) {
            p.setColor((hot & 0xFFFFFF) | 0x55000000);
            c.drawCircle(tip[0], tip[1], 5 * u, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(tip[0], tip[1], 2 * u, p);
        }

        // the picture, also cut out, with the scan line
        c.save();
        c.clipPath(photo);
        if (pic != null) {
            if (skin == null || skinPic != pic) {
                skin = new BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                skinPic = pic;
            }
            float scale = side / Math.min(pic.getWidth(), pic.getHeight());
            m.setScale(scale, scale);
            m.postTranslate(left + (side - pic.getWidth() * scale) / 2f, top + (side - pic.getHeight() * scale) * 0.25f);
            skin.setLocalMatrix(m);
            p.setShader(skin);
            c.drawRect(left, top, left + side, top + side, p);
            p.setShader(null);
        } else {
            p.setColor(0x22FFFFFF);
            c.drawRect(left, top, left + side, top + side, p);
            t.setColor(hot);
            t.setTextSize(18 * u);
            t.setTypeface(Typeface.DEFAULT);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText("⇣", left + side / 2, top + side / 2 - (t.ascent() + t.descent()) / 2f, t);
        }
        if (!done) {
            float y = top + side * ((time % 1400L) / 1400f);
            if (scan == null || scanU != u || scanBad != bad) {
                scan = new LinearGradient(0, -12 * u, 0, 0, hot & 0xFFFFFF, (hot & 0xFFFFFF) | 0x77000000, Shader.TileMode.CLAMP);
                scanU = u;
                scanBad = bad;
            }
            scanMat.setTranslate(0, y);
            scan.setLocalMatrix(scanMat);
            p.setShader(scan);
            c.drawRect(left, y - 12 * u, left + side, y, p);
            p.setShader(null);
            p.setColor(hot);
            c.drawRect(left, y, left + side, y + u, p);
        }
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(u);
        p.setShader(neonShader);
        c.drawPath(photo, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);

        // number in a panel font, on the right
        t.setTypeface(Ui.monoBold());
        t.setTextSize(16 * u);
        t.setTextAlign(Paint.Align.RIGHT);
        t.setColor(0xFFFFFFFF);
        t.setShadowLayer(6 * u, 0, 0, hot);
        float right = w - 14 * u;
        c.drawText(number, right, h * 0.46f, t);
        t.clearShadowLayer();
        float taken;
        if (number.equals(numFor)) {
            taken = numTaken;
        } else {
            numFor = number;
            taken = numTaken = t.measureText(number);
        }

        // name and size
        float x = left + side + 10 * u;
        t.setTextAlign(Paint.Align.LEFT);
        t.setTypeface(Ui.medium());
        t.setTextSize(12.5f * u);
        t.setColor(0xFFEAF6FF);
        float avail = Math.max(0, right - taken - 8 * u - x);
        if (fitText == null || avail != fitAvail || !name.equals(fitName)) {
            fitAvail = avail;
            fitName = name;
            fitText = TextUtils.ellipsize(name, t, avail, TextUtils.TruncateAt.MIDDLE).toString();
        }
        c.drawText(fitText, x, h * 0.44f, t);
        t.setTypeface(Ui.mono());
        t.setTextSize(9.5f * u);
        t.setColor((hot & 0xFFFFFF) | 0xCC000000);
        c.drawText(sub, x, h * 0.64f, t);

        // segmented bar
        int parts = 24;
        float room = right - x, gap = 2 * u, each = (room - gap * (parts - 1)) / parts;
        float y = h - 13 * u;
        p.setShader(neonShader);
        for (int i = 0; i < parts; i++) {
            float fill = now * parts - i;
            p.setAlpha(fill >= 1 ? 255 : fill > 0 ? 140 : 38);
            float at = x + i * (each + gap);
            c.drawRect(at, y, at + each, y + 3 * u, p);
        }
        p.setShader(null);
        p.setAlpha(255);

        if ((!done || now != target) && isAttachedToWindow()) {
            postInvalidateDelayed(32);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        invalidate();
    }
}
