package app.lune;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/** The card fills from the inside: moves smoothly between updates and doesn't redo the layout. */
final class DownloadFill extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF bounds = new RectF();
    private float[] corners = new float[8];
    private long key = Long.MIN_VALUE;
    private float target;
    private float shown;
    private boolean unknown;
    private int color;
    private int tinted;
    private Shader tint;
    private Shader edge;

    void setCorners(float[] corners) {
        this.corners = corners.clone();
        reshape();
    }

    void set(long key, float part, boolean unknown, int color) {
        if (this.key != key) {
            this.key = key;
            shown = part;
            target = part;
            this.unknown = unknown;
            this.color = color;
            invalidateSelf();
            return;
        }
        // Nothing changed: the draw itself keeps scheduling frames while it eases toward the target.
        if (part == target && unknown == this.unknown && color == this.color) {
            return;
        }
        target = part;
        this.unknown = unknown;
        this.color = color;
        invalidateSelf();
    }

    /** Gradient across the full width: the color at the tip changes as the file arrives. */
    private Shader blendOf(int alpha) {
        Rect b = getBounds();
        int end = color == Palette.accent ? Palette.glow : color;
        return new LinearGradient(b.left, 0, b.right, 0, Palette.alpha(color, alpha), Palette.alpha(end, alpha), Shader.TileMode.CLAMP);
    }

    private void reshape() {
        tint = null;
        shape.rewind();
        bounds.set(getBounds());
        shape.addRoundRect(bounds, corners, Path.Direction.CW);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        reshape();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float w = b.width();
        if (Math.abs(target - shown) * w < 0.5f) {
            shown = target;
        } else {
            shown += (target - shown) * 0.14f;
            invalidateSelf();
        }
        if (!unknown && shown <= 0f) {
            return;
        }
        float left = b.left;
        float right = b.left + w * shown;
        if (unknown) {
            left = b.left + w * (SystemClock.uptimeMillis() % 1300L / 1300f * 1.35f - 0.35f);
            right = left + w * 0.35f;
            invalidateSelf();
        }
        canvas.save();
        canvas.clipPath(shape);
        if (tint == null || tinted != color) {
            tinted = color;
            tint = blendOf(0x40);
            edge = blendOf(0xFF);
        }
        paint.setColor(0xFFFFFFFF);
        paint.setShader(tint);
        canvas.drawRect(left, b.top, right, b.bottom, paint);
        // A lit line marks how far it got.
        float line = b.height() * 0.045f;
        paint.setShader(edge);
        canvas.drawRect(left, b.bottom - line, right, b.bottom, paint);
        paint.setShader(null);
        canvas.restore();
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
