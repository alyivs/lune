package app.lune;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;

/** The library's visual pieces (copied from neonbrowse), with theme colors coming from Ui. */
final class Palette {
    private static final int[] TILE_COLORS = {
            0xFF7AA2F7, 0xFFCBA6F7, 0xFFFF7EB6, 0xFF5CF2C2, 0xFFFF9F43, 0xFF38BDF8, 0xFFF43F5E, 0xFF34D399
    };

    static final Interpolator EASE_OUT = new DecelerateInterpolator(2.2f);
    static final Interpolator SPRING = new OvershootInterpolator(1.65f);

    static int bg;
    static int surface;
    static int text;
    static int dim;
    static int accent;
    static int onAccent;
    static int glow;

    private Palette() {
    }

    /** Grabs the current theme colors (they change with the chosen theme). */
    static void sync() {
        bg = Ui.BG;
        surface = Ui.BAR;
        text = Ui.TEXT;
        dim = Ui.DIM;
        accent = Ui.HONEY;
        onAccent = Ui.BG;
        glow = Ui.PINK;
    }

    static int alpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    static int tileColor(String key) {
        if (key == null || key.isEmpty()) {
            return accent;
        }
        return TILE_COLORS[Math.abs(key.hashCode()) % TILE_COLORS.length];
    }

    /** Average, vivid color of an icon (ignores transparent, near-white and near-black); fallback if none. */
    static int dominant(android.graphics.Bitmap icon, int fallback) {
        if (icon == null || icon.isRecycled()) {
            return fallback;
        }
        android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(icon, 8, 8, true);
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int c = small.getPixel(x, y);
                int a = c >>> 24, cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
                int max = Math.max(cr, Math.max(cg, cb)), min = Math.min(cr, Math.min(cg, cb));
                if (a < 128 || max < 40 || min > 225 || max - min < 24) {
                    continue;
                }
                r += cr;
                g += cg;
                b += cb;
                n++;
            }
        }
        if (small != icon) {
            small.recycle();
        }
        return n == 0 ? fallback : 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** Cached density: dp() is called when building rows and on drag frames. */
    private static volatile float dpDensity;
    private static volatile android.content.res.Resources dpRes;

    static int dp(Context context, int value) {
        android.content.res.Resources r = context.getResources();
        if (r != dpRes) {
            dpDensity = r.getDisplayMetrics().density;
            dpRes = r;
        }
        return Math.round(value * dpDensity);
    }

    static GradientDrawable roundRect(int fillColor, int strokeColor, int strokePx, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    static Drawable ripple(Drawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    static Drawable glassOrb(Context context, int fill, int border) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{alpha(fill, 0xCC), alpha(bg, 0xB8)});
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(Math.max(1, dp(context, 1)), border);
        return ripple(d, alpha(accent, 0x4D));
    }

    static Drawable accentOrb(Context context, int color) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{color, alpha(color, 0xD8)});
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(Math.max(1, dp(context, 1)), 0x44FFFFFF);
        return ripple(d, 0x55FFFFFF);
    }

    static void springy(View view) {
        view.setOnTouchListener(SPRINGY_TOUCH);
    }

    static void touchSoft(View view) {
        view.setOnTouchListener(SOFT_TOUCH);
    }

    /** One stateless listener per variant, shared by every view: springy() runs per bound row/item. */
    private static final TouchScale SPRINGY_TOUCH = new TouchScale(0.93f, true);
    private static final TouchScale SOFT_TOUCH = new TouchScale(0.975f, false);

    private static final class TouchScale implements android.view.View.OnTouchListener {
        private final float downScale;
        private final boolean haptic;

        TouchScale(float downScale, boolean haptic) {
            this.downScale = downScale;
            this.haptic = haptic;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(downScale).scaleY(downScale).alpha(0.90f)
                        .setDuration(60L).setInterpolator(EASE_OUT).start();
            } else if (action == MotionEvent.ACTION_UP) {
                if (haptic) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(140L).setInterpolator(SPRING).start();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(100L).setInterpolator(EASE_OUT).start();
            }
            return false;
        }
    }

    static void popIn(View view, long delayMs) {
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 14));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(150L)
                .setInterpolator(EASE_OUT)
                .start();
    }

    static int contrastingText(int bgColor) {
        double lum = (0.299 * Color.red(bgColor) + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor)) / 255.0;
        return lum > 0.62 ? 0xFF0A0B12 : 0xFFFFFFFF;
    }
}
