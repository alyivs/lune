package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Loading: a thin line of light that grows with the page, like a comet with its tail. */
final class Bands extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix place = new Matrix();
    private final LinearGradient tail;
    private final RadialGradient head;
    private final float u;
    private int progress;
    private float shown;

    Bands(Context c) {
        super(c);
        u = c.getResources().getDisplayMetrics().density;
        tail = new LinearGradient(0, 0, 1, 0, new int[]{Ui.a(Ui.HONEY, 0x30), Ui.a(Ui.HONEY, 0xB0), Ui.HONEY}, new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP);
        head = new RadialGradient(0, 0, 1, new int[]{MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, 0.6f), Ui.a(Ui.HONEY, 0x80), Ui.a(Ui.HONEY, 0)},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP);
    }

    void setProgress(int p) {
        if (p == progress) {
            return;
        }
        if (p < progress - 30) {
            shown = 0;
        }
        progress = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), y = getHeight() / 2f, thick = Math.min(getHeight() / 2f, 1.1f * u);
        // The tip moves smoothly to the real value.
        float target = w * progress / 100f;
        boolean moving = Motion.moving();
        shown = moving ? shown + (target - shown) * 0.12f : target;
        if (Math.abs(target - shown) < 0.5f) {
            shown = target;
        }
        if (shown > 0) {
            place.setScale(shown, 1);
            tail.setLocalMatrix(place);
            paint.setShader(tail);
            canvas.drawRoundRect(0, y - thick, shown, y + thick, thick, thick, paint);
            // the tip breathes, so a slow page doesn't look stuck
            float beat = !moving ? 1f : 1f + 0.25f * (float) Math.sin(android.os.SystemClock.uptimeMillis() % 100000L / 170f);
            float wide = 13 * u * beat, high = getHeight() / 2f;
            place.setScale(wide, high);
            place.postTranslate(shown - 2 * u, y);
            head.setLocalMatrix(place);
            paint.setShader(head);
            canvas.drawRect(shown - 2 * u - wide, 0, shown - 2 * u + wide, getHeight(), paint);
            paint.setShader(null);
        }
        if (moving && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }
}
