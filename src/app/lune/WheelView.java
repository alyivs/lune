package app.lune;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Choice wheel, the same one from the file manager. */
final class WheelView extends FrameLayout {
    private final ScrollView scroll;
    private final View band;
    private final TextView[] labels;
    private final int itemH;
    private final int wheelH;
    private final int padH;
    private final Typeface regular;
    private final Typeface strong;
    private int accent;
    private int ink = 0xFFFFFFFF;
    private int onAccent;
    private boolean glass;
    private boolean flat;
    private int selected;
    private int tick;
    private int lastY = -1;
    private boolean touching;
    private IntConsumer listener;
    private final Runnable snap = new Runnable() {
        @Override
        public void run() {
            if (touching || !isAttachedToWindow()) {
                return;
            }
            int y = scroll.getScrollY();
            if (y != lastY) {
                lastY = y;
                scroll.postDelayed(this, 40);
                return;
            }
            int index = nearest(y);
            scroll.smoothScrollTo(0, index * itemH);
            if (index != selected) {
                selected = index;
                if (listener != null) {
                    listener.accept(index);
                }
            }
        }
    };

    private final float density;
    private final float lift;
    private final int shadowR;
    private final int shadowY;
    /** Last state applied to each option: avoids reapplying typeface, color and shadow every scroll frame. */
    private final byte[] typeState;
    private final byte[] shadowState;
    private final long[] colorState;
    private final float[] alphaState;
    private final float[] scaleState;
    private final float[] rotState;
    private final float[] transState;
    private static final android.view.animation.Interpolator SPRING3 = new android.view.animation.OvershootInterpolator(3f);
    private static final android.view.animation.Interpolator SPRING12 = new android.view.animation.OvershootInterpolator(1.2f);

    WheelView(Context context, String[] items, int start, int itemDp, int visible, float textSp, boolean mono) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        lift = 2 * density;
        shadowR = dp(5);
        shadowY = dp(1);
        itemH = dp(itemDp);
        wheelH = itemH * visible;
        padH = wheelH / 2 - itemH / 2;
        regular = mono ? Ui.mono() : Ui.sansLight();
        strong = mono ? Ui.monoBold() : Ui.medium();
        band = new View(context);
        GradientDrawable bandShape = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2EFFFFFF, 0x12FFFFFF});
        bandShape.setCornerRadius(itemH / 2f);
        bandShape.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        band.setBackground(bandShape);
        addView(band, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemH, Gravity.CENTER));
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Math.min(dp(56), padH));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(new View(context), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, padH));
        labels = new TextView[items.length];
        typeState = new byte[items.length];
        shadowState = new byte[items.length];
        colorState = new long[items.length];
        java.util.Arrays.fill(colorState, -1L);
        alphaState = new float[items.length];
        scaleState = new float[items.length];
        rotState = new float[items.length];
        transState = new float[items.length];
        java.util.Arrays.fill(alphaState, Float.NaN);
        java.util.Arrays.fill(scaleState, Float.NaN);
        java.util.Arrays.fill(rotState, Float.NaN);
        java.util.Arrays.fill(transState, Float.NaN);
        float camera = 8000 * density;
        for (int i = 0; i < items.length; i++) {
            TextView label = new TextView(context);
            label.setText(items[i]);
            label.setTextColor(0xFFFFFFFF);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
            label.setTypeface(regular);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            label.setPadding(dp(12), 0, dp(12), 0);
            label.setCameraDistance(camera);
            final int index = i;
            label.setOnClickListener(v -> {
                if (index == selected && Math.abs(scroll.getScrollY() - index * itemH) < 2 && listener != null) {
                    listener.accept(index);
                } else {
                    scroll.smoothScrollTo(0, index * itemH);
                }
            });
            column.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemH));
            labels[i] = label;
        }
        column.addView(new View(context), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, padH));
        scroll.addView(column);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wheelH));
        selected = Math.max(0, Math.min(items.length - 1, start));
        tick = selected;
        scroll.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN && getParent() != null) {
                // inside a screen that also scrolls, dragging on the wheel belongs to the wheel
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_MOVE) {
                touching = true;
                scroll.removeCallbacks(snap);
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                touching = false;
                scroll.removeCallbacks(snap);
                scroll.postDelayed(snap, 40);
            }
            return false;
        });
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            style();
            int near = nearest(y);
            if (near != tick) {
                tick = near;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (glass || flat) {
                    // the band gives a little hop for each option that passes
                    band.animate().cancel();
                    band.setScaleX(glass ? 1.04f : 1.015f);
                    band.setScaleY(glass ? 1.10f : 1.06f);
                    band.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(SPRING3).start();
                }
            }
            scroll.removeCallbacks(snap);
            if (!touching) {
                scroll.postDelayed(snap, 40);
            }
        });
        scroll.post(() -> {
            scroll.scrollTo(0, selected * itemH);
            style();
        });
    }

    /** Chooses when stopping on an option; tapping the already selected one just closes. */
    static void choose(Context context, String title, String[] names, int start, IntConsumer pick) {
        show(context, title, names, start, false, pick);
    }

    /** For actions: nothing happens until the confirm button is tapped. */
    static void confirm(Context context, String title, String[] names, IntConsumer pick) {
        show(context, title, names, 0, true, pick);
    }

    /** Wheel with a symbol next to each name; tapping or stopping on an option picks right away. */
    static void chooseWithIcons(Context context, String title, String[] names, android.graphics.drawable.Drawable[] icons, IntConsumer pick) {
        show(context, title, names, 0, false, icons, true, pick);
    }

    private static void show(Context context, String title, String[] names, int start, boolean ask, IntConsumer pick) {
        show(context, title, names, start, ask, null, false, pick);
    }

    private static void show(Context context, String title, String[] names, int start, boolean ask, android.graphics.drawable.Drawable[] icons, boolean always, IntConsumer pick) {
        int longest = 0;
        for (String name : names) {
            longest = Math.max(longest, name.length());
        }
        int width = Palette.dp(context, longest > 14 ? 300 : 272);
        int first = Math.max(0, Math.min(names.length - 1, start));
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView head = BrowserSheets.label(context, title.toUpperCase(java.util.Locale.ROOT), 12, 0xFFFFFFFF, true);
        head.setLetterSpacing(0.2f);
        head.setGravity(Gravity.CENTER);
        head.setShadowLayer(Palette.dp(context, 6), 0, Palette.dp(context, 1), 0xEE000000);
        head.setPadding(0, 0, 0, Palette.dp(context, 10));
        panel.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        WheelView wheel = new WheelView(context, names, first, 44, names.length < 4 ? 3 : 5, 16f, false);
        wheel.setAccent(Palette.accent, Palette.onAccent);
        if (icons != null) {
            wheel.setIcons(icons);
        }
        panel.addView(wheel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wheel.wheelHeight()));
        AlertDialog dialog = new AlertDialog.Builder(context).setView(panel).create();
        if (ask) {
            FrameLayout go = new FrameLayout(context);
            go.setContentDescription("Confirm");
            go.setBackground(Palette.accentOrb(context, Palette.accent));
            go.addView(new BrowserIcon(context, BrowserIcon.CHECK, Palette.onAccent),
                    new LayoutParams(Palette.dp(context, 30), Palette.dp(context, 30), Gravity.CENTER));
            go.setOnClickListener(v -> {
                dialog.dismiss();
                pick.accept(wheel.selected());
            });
            Palette.springy(go);
            LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(Palette.dp(context, 52), Palette.dp(context, 52));
            goLp.topMargin = Palette.dp(context, 14);
            goLp.bottomMargin = Palette.dp(context, 6);
            panel.addView(go, goLp);
        } else {
            wheel.setOnPick(index -> {
                // The wheel may still stop after being closed with the finger off.
                if (!dialog.isShowing()) {
                    return;
                }
                dialog.dismiss();
                if (always || index != first) {
                    pick.accept(index);
                }
            });
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
            dialog.getWindow().setDimAmount(0.6f);
            panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            dialog.getWindow().setLayout(width, panel.getMeasuredHeight());
        }
        panel.setScaleX(0.90f);
        panel.setScaleY(0.90f);
        panel.setAlpha(0f);
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(130L)
                .setInterpolator(SPRING12).start();
    }

    /** A symbol to the left of each name. */
    void setIcons(android.graphics.drawable.Drawable[] icons) {
        for (int i = 0; i < labels.length && i < icons.length; i++) {
            if (icons[i] != null) {
                icons[i].setBounds(0, 0, dp(26), dp(26));
                labels[i].setCompoundDrawables(icons[i], null, null, null);
                labels[i].setCompoundDrawablePadding(dp(12));
                labels[i].setGravity(Gravity.CENTER_VERTICAL);
                labels[i].setPadding(dp(22), 0, dp(16), 0);
            }
        }
    }

    /** Replaces each option's text with something else (a drawing inside the text, for example). */
    void setFaces(CharSequence[] faces) {
        for (int i = 0; i < labels.length && i < faces.length; i++) {
            labels[i].setText(faces[i]);
            labels[i].setEllipsize(null);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        scroll.removeCallbacks(snap);
        band.animate().cancel();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // in a section that was hidden, the initial position can only be set correctly when it appears
        if (changed && !touching) {
            scroll.post(() -> {
                scroll.scrollTo(0, selected * itemH);
                style();
            });
        }
    }

    void setOnPick(IntConsumer listener) {
        this.listener = listener;
    }

    /** Text color when the wheel has no highlight band. */
    void setInk(int color) {
        ink = color;
        style();
    }

    void setAccent(int color) {
        setAccent(color, Palette.onAccent);
    }

    void setAccent(int color, int onColor) {
        this.accent = color;
        this.onAccent = onColor;
        GradientDrawable bandShape = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Palette.alpha(color, 0xE6), Palette.alpha(color, 0xC4)});
        bandShape.setCornerRadius(itemH / 2f);
        bandShape.setStroke(Math.max(2, dp(2)), color);
        band.setBackground(bandShape);
        style();
    }

    /** Smooth, clean wheel (no 3D tilt), with a very light gradient band in the theme color. */
    void setSoft(int accentColor, int inkColor) {
        setSoft(accentColor, accentColor, inkColor);
    }

    void setSoft(int from, int to, int inkColor) {
        flat = true;
        glass = false;
        accent = from;
        onAccent = from;
        ink = inkColor;
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Palette.alpha(from, 0x26), Palette.alpha(to, 0x10)});
        shape.setCornerRadius(itemH / 2f);
        shape.setStroke(Math.max(1, dp(1) / 2), Palette.alpha(from, 0x66));
        band.setBackground(shape);
        style();
    }

    /** Without the native fade (the new sheet puts its own gradient on top and bottom). */
    void noFade() {
        scroll.setVerticalFadingEdgeEnabled(false);
    }

    /** Colored, translucent glass band with a bright edge; all text in the same ink. */
    void setGlass(int from, int to, int ink) {
        glass = true;
        accent = from;
        onAccent = ink;
        this.ink = ink;
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Palette.alpha(from, 0x78), Palette.alpha(to, 0x50)});
        shape.setCornerRadius(itemH / 2f);
        shape.setStroke(Math.max(1, dp(1)), 0x70FFFFFF);
        band.setBackground(shape);
        style();
    }

    /** Moves the wheel to an option without notifying the listener (the screen already knows). */
    void setSelected(int index) {
        index = Math.max(0, Math.min(labels.length - 1, index));
        if (index == selected) {
            return;
        }
        selected = index;
        tick = index;
        scroll.smoothScrollTo(0, index * itemH);
    }

    int selected() {
        return nearest(scroll.getScrollY());
    }

    int wheelHeight() {
        return wheelH;
    }

    private int nearest(int y) {
        return Math.max(0, Math.min(labels.length - 1, Math.round(y / (float) itemH)));
    }

    private void style() {
        float center = scroll.getScrollY() + wheelH / 2f;
        if (flat) {
            for (int i = 0; i < labels.length; i++) {
                float itemCenter = padH + i * itemH + itemH / 2f;
                float offset = (itemCenter - center) / itemH;
                float distance = Math.min(2.5f, Math.abs(offset));
                boolean sel = distance < 0.5f;
                applyAlpha(i, Math.max(0.22f, 1f - distance * 0.34f));
                float scale = sel ? 1.07f : Math.max(0.88f, 1f - distance * 0.07f);
                applyScale(i, scale);
                applyRot(i, 0f);
                applyTrans(i, 0f);
                applyFace(i, sel);
                applyColor(i, sel ? accent : ink);
                applyShadow(i, false);
            }
            return;
        }
        for (int i = 0; i < labels.length; i++) {
            float itemCenter = padH + i * itemH + itemH / 2f;
            float offset = (itemCenter - center) / itemH;
            float distance = Math.min(2.5f, Math.abs(offset));
            float scale = Math.max(0.74f, 1.06f - distance * 0.15f);
            applyAlpha(i, accent != 0 && !glass ? Math.max(0.55f, 1f - distance * 0.25f) : Math.max(0.22f, 1f - distance * 0.36f));
            applyScale(i, scale);
            applyRot(i, Math.max(-60f, Math.min(60f, offset * -22f)));
            applyTrans(i, -offset * lift);
            applyFace(i, distance < 0.5f);
            if (accent == 0) {
                applyColor(i, ink);
            } else {
                if (glass || distance < 0.5f) {
                    applyColor(i, onAccent);
                    applyShadow(i, false);
                } else {
                    applyColor(i, 0xFFFFFFFF);
                    applyShadow(i, true);
                }
            }
        }
    }

    private void applyAlpha(int i, float v) {
        if (alphaState[i] != v) {
            alphaState[i] = v;
            labels[i].setAlpha(v);
        }
    }

    private void applyScale(int i, float v) {
        if (scaleState[i] != v) {
            scaleState[i] = v;
            labels[i].setScaleX(v);
            labels[i].setScaleY(v);
        }
    }

    private void applyRot(int i, float v) {
        if (rotState[i] != v) {
            rotState[i] = v;
            labels[i].setRotationX(v);
        }
    }

    private void applyTrans(int i, float v) {
        if (transState[i] != v) {
            transState[i] = v;
            labels[i].setTranslationY(v);
        }
    }

    /** Typeface only changes when the option enters or leaves the center. */
    private void applyFace(int i, boolean strongFace) {
        byte want = (byte) (strongFace ? 2 : 1);
        if (typeState[i] == want) {
            return;
        }
        typeState[i] = want;
        labels[i].setTypeface(strongFace ? strong : regular);
    }

    /** Color is only repainted if it actually changed. */
    private void applyColor(int i, int color) {
        if (colorState[i] == color) {
            return;
        }
        colorState[i] = color;
        labels[i].setTextColor(color);
    }

    /** Shadow is only touched when it turns on or off. */
    private void applyShadow(int i, boolean on) {
        byte want = (byte) (on ? 2 : 1);
        if (shadowState[i] == want) {
            return;
        }
        shadowState[i] = want;
        if (on) {
            labels[i].setShadowLayer(shadowR, 0f, shadowY, 0xEE000000);
        } else {
            labels[i].setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    private int dp(int value) {
        return (int) (value * density);
    }
}
