package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * One language of the translation sheet, said by its own greeting. When the page is in this language the tile is filled
 * with the theme color, which spreads from where the finger touched and goes back there when it is turned off.
 */
final class LangTile extends View {
    private final String greeting;
    private final String name;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path wave = new Path();
    private final float dp;
    private final float sp;
    private boolean picked;
    private boolean on;
    private float t;
    private float px = -1, py = -1;
    private android.animation.ValueAnimator anim;

    LangTile(Context c, String greeting, String name) {
        super(c);
        this.greeting = greeting;
        this.name = name;
        dp = c.getResources().getDisplayMetrics().density;
        sp = c.getResources().getDisplayMetrics().scaledDensity;
        setContentDescription(name);
    }

    /** picked: the language used for translating. on: the open page is showing in it right now. */
    void set(boolean picked, boolean on, boolean animate) {
        if (this.picked != picked) {
            this.picked = picked;
            invalidate();
        }
        setSelected(on);
        if (this.on == on) {
            return;
        }
        this.on = on;
        if (anim != null) {
            anim.cancel();
        }
        if (!animate) {
            t = on ? 1f : 0f;
            invalidate();
            return;
        }
        anim = android.animation.ValueAnimator.ofFloat(t, on ? 1f : 0f);
        anim.setDuration(on ? 380 : 240);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            px = e.getX();
            py = e.getY();
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        shape.reset();
        shape.addRoundRect(0, 0, w, h, 24 * dp, 24 * dp, Path.Direction.CW);
        fill.setShader(new LinearGradient(0, 0, w, h, Ui.HONEY, Ui.BLUSH, Shader.TileMode.CLAMP));
    }

    private void words(Canvas c, int big, int small) {
        float left = 20 * dp;
        float room = getWidth() - 2 * left;
        float bottom = getHeight() - 18 * dp;
        text.setTypeface(android.graphics.Typeface.DEFAULT);
        text.setColor(small);
        float ns = line(name, 13 * sp, room);
        c.drawText(name, left, bottom, text);
        text.setTypeface(Ui.serif());
        text.setColor(big);
        line(greeting, 38 * sp, room);
        c.drawText(greeting, left, bottom - ns - 10 * dp, text);
    }

    /** Sets the size, smaller when the words would not fit; they are never cut. */
    private float line(String s, float size, float room) {
        text.setTextSize(size);
        float w = text.measureText(s);
        if (w > room) {
            size *= room / w;
            text.setTextSize(size);
        }
        return size;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (t < 1f) {
            text.setColor(Ui.a(Ui.TEXT, 0x0D));
            c.drawPath(shape, text);
            words(c, picked ? Ui.HONEY : Ui.TEXT, Ui.DIM);
        }
        if (t > 0f) {
            float x = px < 0 ? w / 2 : px;
            float y = py < 0 ? h / 2 : py;
            c.save();
            if (t < 1f) {
                wave.reset();
                wave.addCircle(x, y, t * (float) Math.hypot(Math.max(x, w - x), Math.max(y, h - y)), Path.Direction.CW);
                c.clipPath(wave);
            }
            c.drawPath(shape, fill);
            // the dark themes have pastel accents: white would vanish on them
            int ink = Ui.light() ? 0xFFFFFFFF : Ui.DEEP;
            words(c, ink, ink);
            c.restore();
        }
    }
}
