package app.lune;

import android.content.Context;
import android.view.Gravity;
import android.widget.TextView;

/** Colors and screen pieces used throughout the app. */
final class Ui {
    // The colors change with the chosen theme (Ui.apply). Nothing outside here keeps a color in a static field.
    static int BG, BAR, TEXT, DIM, ACCENT, RAISED, HONEY, BLUSH, PINK, PANEL, DEEP;

    /** name, BG, BAR, TEXT, DIM, HONEY(primary), BLUSH, PINK(2nd gradient stop), PANEL, RAISED, DEEP */
    static final String[] THEME_NAMES = {"soft dark", "night blue", "light", "purple", "light pink", "dark pink"};
    static final String[] THEME_NOTES = {"dark in coffee tones, with lilac and pink", "night blue with discreet neon",
            "light and creamy, to use by day",
            "grape night, with lavender and orchid", "cotton candy: light and very fluffy pink",
            "the fluffy pink of dimmed lights, with pages in the dark"};
    private static final int[][] THEMES = {
            {0xFF1E1E2E, 0xFF181825, 0xFFCDD6F4, 0xFFA6ADC8, 0xFFCBA6F7, 0xFFF5C2E7, 0xFF89B4FA, 0xFF45475A, 0xFF313244, 0xFF11111B},
            {0xFF1A1B26, 0xFF16161E, 0xFFC0CAF5, 0xFF787C99, 0xFF7AA2F7, 0xFFBB9AF7, 0xFF7DCFFF, 0xFF3B4261, 0xFF24283B, 0xFF101014},
            {0xFFEFF1F5, 0xFFE6E9EF, 0xFF4C4F69, 0xFF6C6F85, 0xFF8839EF, 0xFFEA76CB, 0xFF1E66F5, 0xFFCCD0DA, 0xFFDCE0E8, 0xFFBCC0CC},
            {0xFF221833, 0xFF1B1229, 0xFFF1E8FF, 0xFFB7A6D6, 0xFFC39BFF, 0xFFF0A8F0, 0xFF9B7BFF, 0xFF4A3770, 0xFF34264F, 0xFF140D20},
            {0xFFFFF0F6, 0xFFFFE1EE, 0xFF6B2346, 0xFFA85C7E, 0xFFE8488E, 0xFFFF8FBC, 0xFFB86BD6, 0xFFFFC2DA, 0xFFFFD3E5, 0xFFF7B5D0},
            {0xFF2A1622, 0xFF21101B, 0xFFFFE4F0, 0xFFD39AB6, 0xFFFF8FC0, 0xFFFFC1DB, 0xFFE28BE0, 0xFF5C2F47, 0xFF422134, 0xFF180A13},
    };
    static int theme;

    /** Light theme: the top and bottom bars use dark icons. */
    static boolean light() {
        // light background (works for future themes, without depending on the position in the list)
        return ((BG >> 16 & 255) * 3 + (BG >> 8 & 255) * 6 + (BG & 255)) / 10 > 140;
    }

    static {
        apply(0);
    }

    static int[] palette(int i) {
        return THEMES[Math.max(0, Math.min(THEMES.length - 1, i))];
    }

    static void apply(int i) {
        theme = Math.max(0, Math.min(THEMES.length - 1, i));
        int[] t = THEMES[theme];
        BG = t[0];
        BAR = t[1];
        TEXT = t[2];
        DIM = t[3];
        ACCENT = t[4];
        HONEY = t[4];
        BLUSH = t[5];
        PINK = t[6];
        PANEL = t[7];
        RAISED = t[8];
        DEEP = t[9];
    }

    /** Background of the wheel glass: dark even in the light theme, because the wheel writes in white. */
    static int glassTop() {
        return light() ? 0xFF2A2B3C : BG;
    }

    static int glassBottom() {
        return light() ? 0xFF181825 : DEEP;
    }

    /** The same color with another transparency. */
    static int a(int color, int alpha) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    private static String hex(int c) {
        return String.format("#%06x", c & 0xFFFFFF);
    }

    private static String rgb(int c) {
        return ((c >> 16) & 255) + "," + ((c >> 8) & 255) + "," + (c & 255);
    }

    /** Color swap table for the current theme; before it was rebuilt (with String.format) on every home screen. */
    private static String[][] skinPairs;
    private static int skinPairsTheme = -1;

    private static synchronized String[][] skinTable(int th) {
        String[][] m = skinPairs;
        if (m != null && skinPairsTheme == th) {
            return m;
        }
        int[] t = THEMES[th];
        int bg = t[0], bar = t[1], text = t[2], dim = t[3], honey = t[4], blush = t[5], deep = t[9];
        m = new String[][]{
                {"#120c0e", hex(deep)}, {"#f6ebe3", hex(text)}, {"#f0c987", hex(honey)}, {"#e9a3a0", hex(blush)},
                {"#1b1416", hex(bg)}, {"#271C1E", hex(bar)}, {"#b09a98", hex(dim)}, {"#c9b2ae", hex(dim)},
                {"rgba(18,12,14", "rgba(" + rgb(deep)}, {"rgba(27,20,22", "rgba(" + rgb(bg)}, {"rgba(39,28,30", "rgba(" + rgb(bar)},
                {"rgba(240,201,135", "rgba(" + rgb(honey)},
        };
        skinPairs = m;
        skinPairsTheme = th;
        return m;
    }

    /** Swaps the default-theme colors written in the HTML (home screen, reader) for the current theme's. */
    static String skin(String s) {
        return skin(Math.max(0, Math.min(THEMES.length - 1, theme)), s);
    }

    /** The same, for any theme (used to get the home page ready in the background). */
    static String skin(int th, String s) {
        String[][] m = skinTable(Math.max(0, Math.min(THEMES.length - 1, th)));
        for (String[] p : m) {
            s = s.replace(p[0], p[1]);
        }
        return s;
    }

    /** App fonts created only once: Typeface.create was called dozens of times when building sheets and cards. */
    static android.graphics.Typeface medium() {
        return Faces.MEDIUM;
    }

    static android.graphics.Typeface mediumBold() {
        return Faces.MEDIUM_BOLD;
    }

    static android.graphics.Typeface serif() {
        return Faces.SERIF;
    }

    static android.graphics.Typeface serifItalic() {
        return Faces.SERIF_ITALIC;
    }

    static android.graphics.Typeface serifBold() {
        return Faces.SERIF_BOLD;
    }

    static android.graphics.Typeface serifBoldItalic() {
        return Faces.SERIF_BOLD_ITALIC;
    }

    static android.graphics.Typeface mono() {
        return Faces.MONO;
    }

    static android.graphics.Typeface monoBold() {
        return Faces.MONO_BOLD;
    }

    static android.graphics.Typeface sansLight() {
        return Faces.SANS_LIGHT;
    }

    static android.graphics.Typeface sansLightBold() {
        return Faces.SANS_LIGHT_BOLD;
    }

    static android.graphics.Typeface blackItalic() {
        return Faces.BLACK_ITALIC;
    }

    /** Holds the fonts created the first time they're asked for (not when the app opens). */
    private static final class Faces {
        static final android.graphics.Typeface MEDIUM = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);
        static final android.graphics.Typeface MEDIUM_BOLD = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD);
        static final android.graphics.Typeface SERIF = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL);
        static final android.graphics.Typeface SERIF_ITALIC = android.graphics.Typeface.create("serif", android.graphics.Typeface.ITALIC);
        static final android.graphics.Typeface SERIF_BOLD = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD);
        static final android.graphics.Typeface SERIF_BOLD_ITALIC = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD_ITALIC);
        static final android.graphics.Typeface MONO = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL);
        static final android.graphics.Typeface MONO_BOLD = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD);
        static final android.graphics.Typeface SANS_LIGHT = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL);
        static final android.graphics.Typeface SANS_LIGHT_BOLD = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.BOLD);
        static final android.graphics.Typeface BLACK_ITALIC = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.ITALIC);
    }

    /** The photos used in the background of the reader and the home page and of the tab cards. */
    static final int[] PHOTOS = {};

    /** Small versions (320 px) of the same photos, for cards and backgrounds: decoding the big one blocks opening. */
    static final int[] THUMBS = {};

    /** Profile photos: the circle in the bar, the menu and the home page. */
    static final int[] PROFILES = {};
    static int profile = -1;

    /** Photo/thumbnail at index (wraps), or 0 when no photos are installed — add-photos.sh fills the arrays above. */
    static int photoAt(int index) {
        return PHOTOS.length == 0 ? 0 : PHOTOS[Math.floorMod(index, PHOTOS.length)];
    }

    static int thumbAt(int index) {
        return THUMBS.length == 0 ? 0 : THUMBS[Math.floorMod(index, THUMBS.length)];
    }

    static int randomPhoto() {
        return PHOTOS.length == 0 ? 0 : PHOTOS[java.util.concurrent.ThreadLocalRandom.current().nextInt(PHOTOS.length)];
    }

    /** Which profile is in use; the first time it draws one and stores it. */
    static int profile(Context c) {
        if (PROFILES.length == 0) {
            profile = -1;
            return -1;
        }
        if (profile < 0) {
            profile = Store.profile(c);
            if (profile < 0 || profile >= PROFILES.length) {
                profile = new java.util.Random().nextInt(PROFILES.length);
                Store.profile(c, profile);
            }
        }
        return profile;
    }

    static int nextProfile(Context c) {
        if (PROFILES.length == 0) {
            return -1;
        }
        profile = (profile(c) + 1) % PROFILES.length;
        Store.profile(c, profile);
        return profile;
    }

    /** Spring for the touch return: reused on every release (before, one was created per touch). */
    private static final android.view.animation.Interpolator PRESS_BACK = new android.view.animation.OvershootInterpolator(2f);
    /** Easing for the switches: just one for the whole app. */
    private static final android.view.animation.Interpolator TOGGLE_EASE = new android.view.animation.DecelerateInterpolator();

    /** Springy touch: shrinks a bit on press and returns on release (doesn't get in the way of the click). */
    static void press(android.view.View v) {
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x.animate().cancel();
                    x.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    x.animate().scaleX(1f).scaleY(1f).setDuration(110).setInterpolator(PRESS_BACK).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Circle with the icon: uses the Icons drawing when there's one for the glyph, otherwise the text itself. */
    static android.view.View badge(Context c, String glyph, int sizeDp, int sp, int color, int bg) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        f.setBackground(round(bg, dp(c, sizeDp / 2)));
        int k = Icons.forGlyph(glyph);
        if (k >= 0) {
            int in = Math.round(sizeDp * 0.62f);
            f.addView(new Icons(c, k, color), new android.widget.FrameLayout.LayoutParams(dp(c, in), dp(c, in), Gravity.CENTER));
        } else {
            f.addView(label(c, glyph, sp, color), new android.widget.FrameLayout.LayoutParams(-1, -1));
        }
        return f;
    }

    private Ui() {
    }

    /** Cached screen density: dp() is called hundreds of times when building each screen and on every scroll frame. */
    private static volatile float dpDensity;
    private static volatile android.content.res.Resources dpRes;

    static int dp(Context c, int v) {
        android.content.res.Resources r = c.getResources();
        if (r != dpRes) {
            dpDensity = r.getDisplayMetrics().density;
            dpRes = r;
        }
        return Math.round(v * dpDensity);
    }

    static TextView label(Context c, String text, int size, int color) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static TextView button(Context c, String text, int size, Runnable action) {
        TextView t = label(c, text, size, TEXT);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    /** Already-decoded profile photo: before, every first paint of the circle decoded the jpg on the main thread. */
    private static final android.util.LruCache<Integer, android.graphics.Bitmap> PROFILE_BMP =
            new android.util.LruCache<Integer, android.graphics.Bitmap>(4 * 1024) {
                @Override
                protected int sizeOf(Integer k, android.graphics.Bitmap b) {
                    return Math.max(1, b.getByteCount() / 1024);
                }
            };

    static android.graphics.Bitmap profileBitmap(Context c, int res) {
        if (res == 0) {
            return null;
        }
        android.graphics.Bitmap bmp;
        synchronized (PROFILE_BMP) {
            bmp = PROFILE_BMP.get(res);
        }
        if (bmp == null) {
            // without inScaled: the jpg already has 256 px (plenty for 36dp) and was decoded scaled up by the screen density.
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inScaled = false;
            bmp = android.graphics.BitmapFactory.decodeResource(c.getResources(), res, o);
            if (bmp != null) {
                synchronized (PROFILE_BMP) {
                    PROFILE_BMP.put(res, bmp);
                }
            }
        }
        return bmp;
    }

    /** Warms what the first paint will need (called by the App's warming thread). */
    static void warm(Context c) {
        if (PROFILES.length > 0) {
            profileBitmap(c, PROFILES[profile(c)]);
        }
    }

    private static final android.view.ViewOutlineProvider OVAL_OUTLINE = new android.view.ViewOutlineProvider() {
        @Override
        public void getOutline(android.view.View view, android.graphics.Outline o) {
            o.setOval(0, 0, view.getWidth(), view.getHeight());
        }
    };

    /** The app's photo, cropped in a circle. */
    static android.widget.ImageView avatar(Context c, int sizeDp) {
        android.widget.ImageView v = new android.widget.ImageView(c);
        if (PROFILES.length == 0) {
            v.setBackground(round(a(TEXT, 0x14), dp(c, sizeDp) / 2));
            return v;
        }
        int pr = profile(c);
        android.graphics.Bitmap bmp = profileBitmap(c, PROFILES[pr]);
        if (bmp != null) {
            v.setImageBitmap(bmp);
        } else {
            v.setImageResource(PROFILES[pr]);
        }
        v.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        v.setClipToOutline(true);
        v.setOutlineProvider(OVAL_OUTLINE);
        return v;
    }

    /** Rounded background of one color. */
    static android.graphics.drawable.GradientDrawable round(int color, int radiusPx) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    /** Pill with a honey-to-pinkish gradient border (the hair "ombré") and a slightly pinkish core. */
    static android.graphics.drawable.Drawable ombre(int radiusPx, int ringPx) {
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{HONEY, BLUSH});
        ring.setCornerRadius(radiusPx);
        android.graphics.drawable.GradientDrawable core = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PANEL, BAR});
        core.setCornerRadius(radiusPx - ringPx);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, core});
        l.setLayerInset(1, ringPx, ringPx, ringPx, ringPx);
        return l;
    }

    /** Clips the view with rounded corners. */
    static void clip(android.view.View v, int radiusPx) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(android.view.View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
    }

    /** Background with the photo (center-cropped, more toward the top) fading into the card's color. Doesn't affect the view's size. */
    static android.graphics.drawable.Drawable backdrop(Context c, int res, int radiusPx) {
        return backdrop(c, res, radiusPx, 190);
    }

    /** Background photos stay in memory: before, every screen that opened decoded the jpg again on the main thread. */
    private static final android.util.LruCache<Integer, android.graphics.Bitmap> BACKDROPS =
            new android.util.LruCache<Integer, android.graphics.Bitmap>(16 * 1024) {
                @Override
                protected int sizeOf(Integer k, android.graphics.Bitmap b) {
                    return Math.max(1, b.getByteCount() / 1024);
                }
            };

    /** Drops the backgrounds from memory when the system asks: the next one is decoded again. */
    static void trimBackdrops() {
        synchronized (BACKDROPS) {
            BACKDROPS.evictAll();
        }
    }

    /** Drops the decoded profile photos under memory pressure: the next avatar decodes again. */
    static void trimProfiles() {
        synchronized (PROFILE_BMP) {
            PROFILE_BMP.evictAll();
        }
    }

    static android.graphics.drawable.Drawable backdrop(Context c, int res, int radiusPx, int alpha) {
        android.graphics.Bitmap bmp = null;
        if (res != 0) {
            synchronized (BACKDROPS) {
                bmp = BACKDROPS.get(res);
            }
            if (bmp == null) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                // inScaled=false: the jpg already has 900 px; before, the screen density scaled it up (up to ~3x) and the bitmap took tens of MB.
                o.inScaled = false;
                bmp = android.graphics.BitmapFactory.decodeResource(c.getResources(), res, o);
                if (bmp != null) {
                    synchronized (BACKDROPS) {
                        BACKDROPS.put(res, bmp);
                    }
                }
            }
        }
        final android.graphics.Bitmap photoBmp = bmp;
        return new android.graphics.drawable.Drawable() {
            final android.graphics.Paint photo = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
            final android.graphics.Paint veil = new android.graphics.Paint();
            final android.graphics.Path clip = new android.graphics.Path();
            final android.graphics.RectF box = new android.graphics.RectF();
            final android.graphics.RectF dst = new android.graphics.RectF();

            @Override
            protected void onBoundsChange(android.graphics.Rect b) {
                box.set(b);
                clip.reset();
                clip.addRoundRect(box, radiusPx, radiusPx, android.graphics.Path.Direction.CW);
                veil.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{a(BAR, 0x22), a(BAR, 0xAA), a(BAR, 0xF2)}, null, android.graphics.Shader.TileMode.CLAMP));
            }

            @Override
            public void draw(android.graphics.Canvas cv) {
                if (box.isEmpty()) {
                    return;
                }
                cv.save();
                cv.clipPath(clip);
                cv.drawColor(BAR);
                if (photoBmp != null) {
                    float s = Math.max(box.width() / photoBmp.getWidth(), box.height() / photoBmp.getHeight());
                    float dw = photoBmp.getWidth() * s;
                    float dh = photoBmp.getHeight() * s;
                    float left = box.left + (box.width() - dw) / 2f;
                    float top = box.top - (dh - box.height()) * 0.2f;
                    dst.set(left, top, left + dw, top + dh);
                    photo.setAlpha(alpha);
                    cv.drawBitmap(photoBmp, null, dst, photo);
                }
                cv.drawRect(box, veil);
                cv.restore();
            }

            @Override
            public void setAlpha(int a) {
            }

            @Override
            public void setColorFilter(android.graphics.ColorFilter f) {
            }

            @Override
            public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Switch: a knob that slides and a track that turns into the honey-to-pinkish gradient. */
    /** Thin switch: glass track, light knob; when on it turns into a honey and copper gradient. */
    static final class Flip extends android.view.View {
        private final android.graphics.Paint track = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint glow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint knob = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint halo = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final float density;
        private android.graphics.LinearGradient glowGrad;
        private int glowW = -1, glowA, glowB;
        private boolean on;
        private float t;
        private android.animation.ValueAnimator anim;

        Flip(Context c, boolean on) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            this.on = on;
            t = on ? 1f : 0f;
            halo.setColor(0x26000000);
        }

        boolean isOn() {
            return on;
        }

        void set(boolean value, boolean animate) {
            on = value;
            if (!animate) {
                if (anim != null) {
                    anim.cancel();
                    anim = null;
                }
                t = value ? 1f : 0f;
                invalidate();
                return;
            }
            if (anim != null) {
                // two quick taps in a row don't stack animations: the old one stops and the new one starts from where it is
                anim.cancel();
            }
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(t, value ? 1f : 0f);
            anim = a;
            a.setDuration(200);
            a.setInterpolator(TOGGLE_EASE);
            a.addUpdateListener(v -> {
                t = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(50 * density), Math.round(30 * density));
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth();
            float h = getHeight();
            rect.set(0, 0, w, h);
            track.setColor(a(TEXT, 0x1A));
            c.drawRoundRect(rect, h / 2, h / 2, track);
            if (t > 0f) {
                if (glowGrad == null || glowW != (int) w || glowA != HONEY || glowB != PINK) {
                    glowGrad = new android.graphics.LinearGradient(0, 0, w, 0, HONEY, PINK, android.graphics.Shader.TileMode.CLAMP);
                    glowW = (int) w;
                    glowA = HONEY;
                    glowB = PINK;
                    glow.setShader(glowGrad);
                }
                glow.setAlpha(Math.round(255 * t));
                c.drawRoundRect(rect, h / 2, h / 2, glow);
            }
            float pad = 3.5f * density;
            float d = h - pad * 2;
            float cx = pad + d / 2 + (w - pad * 2 - d) * t;
            c.drawCircle(cx, h / 2 + density * 0.7f, d / 2 + density * 0.8f, halo);
            knob.setColor(t > 0.5f ? 0xFFFFF7F0 : a(TEXT, 0xB0));
            c.drawCircle(cx, h / 2, d / 2, knob);
        }
    }

    static final class Toggle extends android.view.View {
        private final android.graphics.Paint track = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint glow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint knob = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint halo = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final android.graphics.Path trackPath = new android.graphics.Path();
        private final float density;
        private android.graphics.LinearGradient glowGrad;
        private int glowW = -1, glowA, glowB;
        private boolean on;
        private float t;
        private android.animation.ValueAnimator anim;

        Toggle(Context c, boolean on) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            this.on = on;
            t = on ? 1f : 0f;
            halo.setColor(0x26000000);
        }

        boolean isOn() {
            return on;
        }

        void set(boolean value, boolean animate) {
            on = value;
            if (!animate) {
                if (anim != null) {
                    anim.cancel();
                    anim = null;
                }
                t = value ? 1f : 0f;
                invalidate();
                return;
            }
            if (anim != null) {
                // two quick taps in a row don't stack animations: the old one stops and the new one starts from where it is
                anim.cancel();
            }
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(t, value ? 1f : 0f);
            anim = a;
            a.setDuration(180);
            a.setInterpolator(TOGGLE_EASE);
            a.addUpdateListener(v -> {
                t = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(52 * density), Math.round(30 * density));
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float cut = h * 0.26f;
            trackPath.reset();
            trackPath.moveTo(cut, 0);
            trackPath.lineTo(w - cut, 0);
            trackPath.lineTo(w, cut);
            trackPath.lineTo(w, h - cut);
            trackPath.lineTo(w - cut, h);
            trackPath.lineTo(cut, h);
            trackPath.lineTo(0, h - cut);
            trackPath.lineTo(0, cut);
            trackPath.close();
            track.setStyle(android.graphics.Paint.Style.FILL);
            track.setColor(a(TEXT, 0x2E));
            c.drawPath(trackPath, track);
            if (t > 0f) {
                if (glowGrad == null || glowW != (int) w || glowA != HONEY || glowB != BLUSH) {
                    glowGrad = new android.graphics.LinearGradient(0, 0, w, 0, HONEY, BLUSH, android.graphics.Shader.TileMode.CLAMP);
                    glowW = (int) w;
                    glowA = HONEY;
                    glowB = BLUSH;
                    glow.setShader(glowGrad);
                }
                glow.setAlpha(Math.round(255 * t));
                c.drawPath(trackPath, glow);
            }
            track.setStyle(android.graphics.Paint.Style.STROKE);
            track.setStrokeWidth(Math.max(1f * density, 1f));
            track.setColor(a(HONEY, (int) (0x59 + 0x66 * t)));
            c.drawPath(trackPath, track);
            track.setStyle(android.graphics.Paint.Style.FILL);
            float pad = 3 * density;
            float d = h - pad * 2;
            float cx = pad + d / 2 + (w - pad * 2 - d) * t;
            c.drawCircle(cx, h / 2 + density * 0.75f, d / 2 + density * 0.9f, halo);
            if (t > 0f) {
                glow.setShader(null);
                glow.setStyle(android.graphics.Paint.Style.STROKE);
                glow.setStrokeWidth(1.5f * density);
                glow.setAlpha(Math.round(255 * t));
                glow.setColor(a(BLUSH, 0xCC));
                c.drawCircle(cx, h / 2, d / 2 + 2 * density, glow);
                glow.setStyle(android.graphics.Paint.Style.FILL);
            }
            knob.setColor(t > 0.5f ? 0xFFFFF7F0 : a(TEXT, 0xB0));
            c.drawCircle(cx, h / 2, d / 2, knob);
        }
    }
}
