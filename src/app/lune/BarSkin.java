package app.lune;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Address bar surfaces, one geometry for all six styles: a 40dp-tall capsule whose
 * decoration lives only at the edges, never across the address text band.
 * 0 quiet (bare pill), 1 aurora (soft light behind the site icon, gradient hairline), 2 midnight (dark sky, small moon),
 * 3 frost (pale glass, frost glow in one corner), 4 dusk (last warm glow below the edge),
 * 5 orbit (one orbit arc along the bottom with a small moon on it).
 */
final class BarSkin extends Drawable {
    /** Stars kept outside the text band: x as a fraction of width, y in dp from the top. */
    private static final float[][] STARS = {
            {0.14f, 7f}, {0.34f, 7f}, {0.56f, 7f}, {0.74f, 7f}, {0.30f, 33f}, {0.62f, 33f}};
    private final int mode;
    private final float round;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path moonPath = new Path();
    private int cL, cT, cR, cB;
    private boolean built;
    private LinearGradient bgGrad;
    private RadialGradient glowGrad;
    private LinearGradient edgeGrad;
    private LinearGradient orbitGrad;
    private LinearGradient moonGrad;
    private int gL, gT, gR, gB, gTheme = -1;

    BarSkin(int mode, float roundPx, float density) {
        this.mode = mode;
        round = roundPx;
        dp = density;
    }

    private static int blend(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private void ensureGrads(Rect b) {
        if (bgGrad != null && gL == b.left && gT == b.top && gR == b.right && gB == b.bottom && gTheme == Ui.theme) {
            return;
        }
        gL = b.left;
        gT = b.top;
        gR = b.right;
        gB = b.bottom;
        gTheme = Ui.theme;
        glowGrad = null;
        orbitGrad = null;
        moonGrad = null;
        switch (mode) {
            case 1:
                int base = blend(Ui.BAR, Ui.TEXT, 0.05f);
                bgGrad = new LinearGradient(0, b.top, 0, b.bottom, new int[]{base, base}, null, Shader.TileMode.CLAMP);
                // light fading out from the site icon, never reaching the address
                glowGrad = new RadialGradient(b.left + b.height() * 0.5f, b.exactCenterY(), b.height() * 2.6f,
                        new int[]{Ui.a(Ui.HONEY, 0x40), Ui.a(Ui.HONEY, 0x16), Ui.a(Ui.HONEY, 0)}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                edgeGrad = new LinearGradient(b.left, 0, b.right, 0,
                        new int[]{Ui.a(Ui.HONEY, 0xB0), Ui.a(Ui.TEXT, 0x1C), Ui.a(Ui.TEXT, 0x1C), Ui.a(Ui.BLUSH, 0x80)},
                        new float[]{0f, 0.4f, 0.7f, 1f}, Shader.TileMode.CLAMP);
                break;
            case 2:
                bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{Ui.DEEP, blend(Ui.BAR, Ui.DEEP, 0.35f)}, null, Shader.TileMode.CLAMP);
                break;
            case 3:
                if (Ui.light()) {
                    bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                            new int[]{0xFFEDF4FF, 0xFFD6E6FA}, null, Shader.TileMode.CLAMP);
                } else {
                    bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                            new int[]{blend(Ui.BAR, Ui.TEXT, 0.18f), blend(Ui.BAR, Ui.TEXT, 0.08f)}, null, Shader.TileMode.CLAMP);
                }
                glowGrad = new RadialGradient(b.right + 4 * dp, b.top - 4 * dp, 30 * dp,
                        new int[]{Ui.a(Ui.TEXT, Ui.light() ? 0x14 : 0x2E), 0x00000000}, null, Shader.TileMode.CLAMP);
                break;
            case 4:
                bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{blend(Ui.DEEP, Ui.BLUSH, 0.12f), blend(Ui.BAR, Ui.HONEY, 0.18f)}, null, Shader.TileMode.CLAMP);
                glowGrad = new RadialGradient(b.right - 8 * dp, b.bottom + 10 * dp, 42 * dp,
                        new int[]{Ui.a(Ui.BLUSH, 0x4D), 0x00000000}, null, Shader.TileMode.CLAMP);
                break;
            case 5:
                bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{blend(Ui.BAR, Ui.HONEY, 0.05f), Ui.DEEP}, null, Shader.TileMode.CLAMP);
                orbitGrad = new LinearGradient(b.left, 0, b.right, 0,
                        new int[]{Ui.a(Ui.HONEY, 0x1A), Ui.a(Ui.HONEY, 0xB3), Ui.a(Ui.BLUSH, 0xB3), Ui.a(Ui.BLUSH, 0x1A)},
                        new float[]{0f, 0.62f, 0.86f, 1f}, Shader.TileMode.CLAMP);
                float mx = b.right - 18 * dp, my = b.bottom - 7.5f * dp, mr = 4 * dp;
                moonGrad = new LinearGradient(mx - mr, my - mr, mx + mr, my + mr,
                        new int[]{Ui.BLUSH, Ui.HONEY}, null, Shader.TileMode.CLAMP);
                break;
            default:
                bgGrad = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{blend(Ui.BAR, Ui.TEXT, 0.06f), Ui.BAR}, null, Shader.TileMode.CLAMP);
                break;
        }
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (!built || cL != b.left || cT != b.top || cR != b.right || cB != b.bottom) {
            shape.reset();
            shape.addRoundRect(b.left, b.top, b.right, b.bottom, round, round, Path.Direction.CW);
            if (mode == 2) {
                float mx = b.right - 13 * dp, my = b.top + 8 * dp;
                moonPath.reset();
                moonPath.setFillType(Path.FillType.EVEN_ODD);
                moonPath.addCircle(mx, my, 4.5f * dp, Path.Direction.CW);
                moonPath.addCircle(mx - 1.8f * dp, my + 1.2f * dp, 3.8f * dp, Path.Direction.CW);
            }
            cL = b.left;
            cT = b.top;
            cR = b.right;
            cB = b.bottom;
            built = true;
        }
        ensureGrads(b);
        c.save();
        c.clipPath(shape);
        p.setColor(0xFF000000);
        p.setShader(bgGrad);
        c.drawRect(b, p);
        p.setShader(null);
        if (mode == 2) {
            p.setColor(Ui.a(Ui.TEXT, 0x59));
            for (float[] s : STARS) {
                c.drawCircle(b.left + s[0] * b.width(), b.top + s[1] * dp, 0.7f * dp, p);
            }
            p.setColor(Ui.a(Ui.BLUSH, 0xD9));
            c.drawPath(moonPath, p);
        } else if (mode == 1 || mode == 3 || mode == 4) {
            if (glowGrad != null) {
                p.setShader(glowGrad);
                c.drawRect(b, p);
                p.setShader(null);
            }
        } else if (mode == 5) {
            float cx = b.centerX(), cy = b.centerY();
            float rx = b.width() * 0.46f, ry = b.height() * 0.78f;
            c.save();
            c.clipRect(b.left, b.bottom - 11 * dp, b.right, b.bottom);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f * dp, 1f));
            p.setShader(orbitGrad);
            c.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            float mx = b.right - 18 * dp, my = b.bottom - 7.5f * dp;
            p.setShader(moonGrad);
            c.drawCircle(mx, my, 4 * dp, p);
            p.setShader(null);
            c.restore();
        }
        if (mode <= 1) {
            float inset = 0.5f * Math.max(dp, 1f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(dp, 1f));
            p.setColor(mode == 1 ? 0xFF000000 : Ui.a(Ui.TEXT, 0x1A));
            p.setShader(mode == 1 ? edgeGrad : null);
            c.drawRoundRect(new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset), round - inset, round - inset, p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
        }
        c.restore();
    }

    @Override
    public void getOutline(Outline o) {
        o.setRoundRect(getBounds(), round);
        o.setAlpha(1f);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter f) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSPARENT;
    }
}
