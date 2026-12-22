package app.lune;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Reader menu: a small floating panel with actions, settings and the next news item. */
final class ReaderMenu {
    interface Host {
        /** Steps the font size and returns the new size. */
        int step(int delta);

        int size();

        boolean pinch();

        void setPinch(boolean on);

        boolean auto();

        void setAuto(boolean on);

        boolean hasNext();

        void next();

        boolean hasPrev();

        void prev();

        void saveImage();

        void savePage();

        void share();
    }

    private ReaderMenu() {
    }

    static void show(Context context, String site, Host host) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout frame = new FrameLayout(context);
        frame.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        panel.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 14));
        panel.setBackground(Palette.roundRect(Palette.alpha(Palette.surface, 0xF0), Palette.alpha(Palette.text, 0x1F), Math.max(1, dp(context, 1)), dp(context, 26)));
        // Glass: the page shows faintly through and the shadow stays low, so it does not read as another card.
        panel.setElevation(dp(context, 4));

        // Font size: the "Aa" grows as you drag the dotted ruler.
        LinearLayout sizeRow = new LinearLayout(context);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.setPadding(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 4));
        TextView preview = BrowserSheets.label(context, "Aa", 22, Palette.text, false);
        preview.setTypeface(Ui.serif());
        preview.setGravity(Gravity.CENTER);
        TextView value = BrowserSheets.label(context, host.size() + "", 11, Palette.dim, false);
        value.setGravity(Gravity.CENTER);
        LinearLayout previewBox = new LinearLayout(context);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setGravity(Gravity.CENTER);
        previewBox.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 34)));
        previewBox.addView(value);
        sizeRow.addView(previewBox, new LinearLayout.LayoutParams(dp(context, 54), ViewGroup.LayoutParams.WRAP_CONTENT));
        Ruler ruler = new Ruler(context, 6, 20, host.size(), px -> {
            int now = host.step(px - host.size());
            value.setText(now + "");
            preview.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14 + (now - 6) * 0.6f);
        });
        preview.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14 + (host.size() - 6) * 0.6f);
        sizeRow.addView(ruler, new LinearLayout.LayoutParams(0, dp(context, 44), 1f));
        panel.addView(sizeRow, wide());

        // Symbols only. Settings (left) are rings that fill with the accent when on; actions (right) stay quiet.
        LinearLayout chips = new LinearLayout(context);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.addView(chip(context, BrowserIcon.SWIPE, "Pinch", host.pinch(), host::setPinch), disc(context, 0));
        chips.addView(chip(context, BrowserIcon.FAST, "Auto", host.auto(), host::setAuto), disc(context, 10));
        chips.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        chips.addView(action(context, BrowserIcon.IMAGES, "Image", () -> {
            dialog.dismiss();
            host.saveImage();
        }), disc(context, 0));
        chips.addView(action(context, BrowserIcon.FILE, "Page", () -> {
            dialog.dismiss();
            host.savePage();
        }), disc(context, 10));
        chips.addView(action(context, BrowserIcon.SHARE, "Share", () -> {
            dialog.dismiss();
            host.share();
        }), disc(context, 10));
        LinearLayout.LayoutParams chipsLp = wide();
        chipsLp.topMargin = dp(context, 10);
        panel.addView(chips, chipsLp);

        // Queue: one row, previous as a ghost and next in the accent color.
        if (host.hasPrev() || host.hasNext()) {
            LinearLayout queue = new LinearLayout(context);
            if (host.hasPrev()) {
                queue.addView(queueButton(context, "Previous", false, () -> {
                    dialog.dismiss();
                    host.prev();
                }), new LinearLayout.LayoutParams(0, dp(context, 46), 1f));
            }
            if (host.hasNext()) {
                LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, dp(context, 46), 1.5f);
                nextLp.leftMargin = host.hasPrev() ? dp(context, 10) : 0;
                queue.addView(queueButton(context, "Next news", true, () -> {
                    dialog.dismiss();
                    host.next();
                }), nextLp);
            }
            LinearLayout.LayoutParams queueLp = wide();
            queueLp.topMargin = dp(context, 14);
            panel.addView(queue, queueLp);
        }

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        panelLp.setMargins(dp(context, 14), 0, dp(context, 14), dp(context, 22));
        frame.addView(panel, panelLp);
        dialog.setContentView(frame);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(0x26000000));
            w.setWindowAnimations(0);
        }
        dialog.show();
        panel.setAlpha(0f);
        panel.setTranslationY(dp(context, 50));
        panel.animate().alpha(1f).translationY(0f).setDuration(130L).setInterpolator(Palette.EASE_OUT).start();
    }

    /** Round button that toggles; when on, it fills with the accent color. */
    private static View chip(Context context, int icon, String name, boolean start, java.util.function.Consumer<Boolean> apply) {
        boolean[] on = {start};
        return round(context, icon, name, start, true, () -> {
            on[0] = !on[0];
            apply.accept(on[0]);
        });
    }

    /** Dotted ruler: dragging picks the value; the chosen one is tall and in the accent color. */
    private static final class Ruler extends View {
        private final int min;
        private final int max;
        private int value;
        private final java.util.function.IntConsumer change;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float pad;
        private final float[] halves = new float[20];

        Ruler(Context context, int min, int max, int value, java.util.function.IntConsumer change) {
            super(context);
            this.min = min;
            this.max = max;
            this.value = value;
            this.change = change;
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeWidth(dp(context, 3));
            pad = dp(context, 8);
            for (int i = 0; i < halves.length; i++) {
                halves[i] = dp(context, i == 0 ? 13 : i < 3 ? 9 - i : 5);
            }
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            int n = max - min + 1;
            float step = (getWidth() - 2 * pad) / (n - 1);
            float mid = getHeight() / 2f;
            for (int i = 0; i < n; i++) {
                float x = pad + i * step;
                boolean here = min + i == value;
                float gap = Math.abs(min + i - value);
                float half = halves[here ? 0 : gap < 3 ? (int) gap : 3];
                paint.setColor(here ? Palette.accent : Palette.alpha(Palette.text, gap < 3 ? 0x70 : 0x38));
                canvas.drawLine(x, mid - half, x, mid + half, paint);
            }
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent ev) {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            float f = (ev.getX() - pad) / Math.max(1f, getWidth() - 2 * pad);
            int next = Math.max(min, Math.min(max, Math.round(min + f * (max - min))));
            if (next != value) {
                value = next;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
                change.accept(next);
            }
            return true;
        }
    }

    /** Round button that runs an action; never lit. */
    private static View action(Context context, int icon, String name, Runnable run) {
        return round(context, icon, name, false, false, run);
    }

    /** The name is only spoken by screen readers. */
    private static View round(Context context, int icon, String name, boolean lit, boolean toggle, Runnable run) {
        FrameLayout disc = new FrameLayout(context);
        BrowserIcon glyph = new BrowserIcon(context, icon, Palette.text);
        glyph.setThin();
        disc.addView(glyph, new FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER));
        boolean[] on = {lit};
        Runnable paint = () -> {
            int fill = on[0] ? Palette.accent : Palette.alpha(Palette.text, toggle ? 0x00 : 0x12);
            int ring = toggle && !on[0] ? Math.max(1, dp(context, 1)) : 0;
            disc.setBackground(Palette.ripple(Palette.roundRect(fill, Palette.alpha(Palette.text, 0x40), ring, dp(context, 24)), Palette.alpha(on[0] ? Palette.onAccent : Palette.accent, 0x55)));
            glyph.setColor(on[0] ? Palette.onAccent : Palette.alpha(Palette.text, 0xD0));
            if (toggle) {
                disc.setStateDescription(on[0] ? "On" : "Off");
            }
        };
        paint.run();
        disc.setContentDescription(name);
        disc.setOnClickListener(v -> {
            if (toggle) {
                on[0] = !on[0];
                paint.run();
            }
            run.run();
        });
        Palette.springy(disc);
        return disc;
    }

    private static View queueButton(Context context, String name, boolean solid, Runnable run) {
        int ink = solid ? Palette.onAccent : Palette.text;
        LinearLayout box = new LinearLayout(context);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Palette.ripple(solid
                ? Palette.roundRect(Palette.accent, 0, 0, dp(context, 23))
                : Palette.roundRect(0, Palette.alpha(Palette.text, 0x2E), Math.max(1, dp(context, 1)), dp(context, 23)), Palette.alpha(ink, 0x33)));
        TextView label = BrowserSheets.label(context, name, 14, ink, true);
        BrowserIcon arrow = new BrowserIcon(context, solid ? BrowserIcon.FORWARD : BrowserIcon.BACK, ink);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(context, 16), dp(context, 16));
        if (solid) {
            arrowLp.leftMargin = dp(context, 6);
            box.addView(label);
            box.addView(arrow, arrowLp);
        } else {
            arrowLp.rightMargin = dp(context, 6);
            box.addView(arrow, arrowLp);
            box.addView(label);
        }
        box.setOnClickListener(v -> run.run());
        Palette.springy(box);
        return box;
    }

    private static LinearLayout.LayoutParams disc(Context context, int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48));
        lp.leftMargin = dp(context, left);
        return lp;
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context context, int v) {
        return Palette.dp(context, v);
    }
}
