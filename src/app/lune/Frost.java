package app.lune;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Frosted glass done right here: draws the windows as thumbnails and blurs. Doesn't depend on the system blur. */
final class Frost {
    private static final int SHRINK = 8;

    private Frost() {
    }

    /** The windows go from bottom to top; tint is the color over everything. Never fails: worst case it's just the color. */
    static Drawable of(Context c, int base, int tint, View... windows) {
        int w = 1, h = 1;
        for (View v : windows) {
            if (v != null) {
                w = Math.max(w, v.getWidth() / SHRINK);
                h = Math.max(h, v.getHeight() / SHRINK);
            }
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(base);
        boolean first = true;
        for (View v : windows) {
            if (v == null || v.getWidth() == 0) {
                continue;
            }
            if (!first) {
                canvas.drawColor(0x80000000);
            }
            first = false;
            int save = canvas.save();
            try {
                canvas.scale(1f / SHRINK, 1f / SHRINK);
                v.draw(canvas);
            } catch (RuntimeException ignored) {
                // something only the GPU draws: keeps what already came out
            }
            canvas.restoreToCount(save);
        }
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < 2; i++) {
            px = blur(px, w, h, 3);
            px = blur(px, h, w, 3);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        canvas.drawColor(tint);
        BitmapDrawable d = new BitmapDrawable(c.getResources(), b);
        d.setFilterBitmap(true);
        return d;
    }

    /** Horizontal average, returning the image on its side: twice in a row blurs both directions. */
    private static int[] blur(int[] in, int w, int h, int r) {
        int[] out = new int[in.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int red = 0, green = 0, blue = 0, n = 0;
                for (int k = Math.max(0, x - r); k <= Math.min(w - 1, x + r); k++) {
                    int p = in[y * w + k];
                    red += p >> 16 & 255;
                    green += p >> 8 & 255;
                    blue += p & 255;
                    n++;
                }
                out[x * h + y] = 0xFF000000 | red / n << 16 | green / n << 8 | blue / n;
            }
        }
        return out;
    }
}
