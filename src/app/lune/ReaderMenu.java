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
        panel.setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10));
        panel.setBackground(Palette.roundRect(Palette.alpha(Palette.surface, 0xFA), Palette.alpha(Palette.text, 0x14), Math.max(1, dp(context, 1)), dp(context, 26)));
        panel.setElevation(dp(context, 14));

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

        // Settings: round buttons that light up in the accent color; the symbol shows what they do.
        LinearLayout chips = new LinearLayout(context);
        chips.setGravity(Gravity.CENTER);
        chips.addView(chip(context, BrowserIcon.SWIPE, "Pinch", host.pinch(), host::setPinch), weight(0));
        chips.addView(chip(context, BrowserIcon.FAST, "Auto", host.auto(), host::setAuto), weight(dp(context, 8)));
        chips.addView(action(context, BrowserIcon.IMAGES, "Image", () -> {
            dialog.dismiss();
            host.saveImage();
        }), weight(dp(context, 8)));
        chips.addView(action(context, BrowserIcon.FILE, "Page", () -> {
            dialog.dismiss();
            host.savePage();
        }), weight(dp(context, 8)));
        chips.addView(action(context, BrowserIcon.SHARE, "Share", () -> {
            dialog.dismiss();
            host.share();
        }), weight(dp(context, 8)));
        LinearLayout.LayoutParams chipsLp = wide();
        chipsLp.topMargin = dp(context, 6);
        panel.addView(chips, chipsLp);

        if (host.hasPrev()) {
            LinearLayout prev = new LinearLayout(context);
            prev.setGravity(Gravity.CENTER);
            prev.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(Palette.text, 0x14), 0, 0, dp(context, 18)), Palette.alpha(Palette.accent, 0x44)));
            BrowserIcon back = new BrowserIcon(context, BrowserIcon.BACK, Palette.text);
            prev.addView(back, new LinearLayout.LayoutParams(dp(context, 16), dp(context, 16)));
            TextView prevText = BrowserSheets.label(context, "Previous", 14, Palette.text, true);
            prevText.setPadding(dp(context, 6), 0, 0, 0);
            prev.addView(prevText);
            prev.setOnClickListener(v -> {
                dialog.dismiss();
                host.prev();
            });
            Palette.springy(prev);
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(0, dp(context, 44), 1f);
            prevLp.topMargin = dp(context, 8);
            panel.addView(prev, prevLp);
        }
        if (host.hasNext()) {
            LinearLayout next = new LinearLayout(context);
            next.setGravity(Gravity.CENTER);
            next.setBackground(Palette.ripple(Palette.roundRect(Palette.accent, 0, 0, dp(context, 18)), 0x44FFFFFF));
            TextView nextText = BrowserSheets.label(context, "Next news", 14, Palette.onAccent, true);
            next.addView(nextText);
            BrowserIcon arrow = new BrowserIcon(context, BrowserIcon.FORWARD, Palette.onAccent);
            LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(context, 16), dp(context, 16));
            arrowLp.leftMargin = dp(context, 6);
            next.addView(arrow, arrowLp);
            next.setOnClickListener(v -> {
                dialog.dismiss();
                host.next();
            });
            Palette.springy(next);
            LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 44));
            nextLp.topMargin = dp(context, 8);
            panel.addView(next, nextLp);
        }

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        panelLp.setMargins(dp(context, 14), 0, dp(context, 14), dp(context, 22));
        frame.addView(panel, panelLp);
        dialog.setContentView(frame);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(0x40000000));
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

    private static final class ImageChevron {
        final View view;

        ImageChevron(Context context) {
            BrowserIcon icon = new BrowserIcon(context, BrowserIcon.FORWARD, Palette.alpha(Palette.dim, 0xAA));
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 18), dp(context, 18)));
            view = icon;
        }
    }

    /** Round button with just the symbol and a small name underneath. */
    private static View action(Context context, int icon, String name, Runnable run) {
        return round(context, icon, name, false, false, run);
    }

    private static View round(Context context, int icon, String name, boolean lit, boolean toggle, Runnable run) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout disc = new FrameLayout(context);
        BrowserIcon glyph = new BrowserIcon(context, icon, Palette.text);
        glyph.setThin();
        disc.addView(glyph, new FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER));
        box.addView(disc, new LinearLayout.LayoutParams(dp(context, 46), dp(context, 46)));
        TextView label = BrowserSheets.label(context, name, 11, Palette.dim, false);
        label.setPadding(0, dp(context, 5), 0, 0);
        box.addView(label);
        boolean[] on = {lit};
        Runnable paint = () -> {
            disc.setBackground(Palette.ripple(Palette.roundRect(on[0] ? Palette.accent : Palette.alpha(Palette.text, 0x14), 0, 0, dp(context, 23)), Palette.alpha(Palette.accent, 0x55)));
            glyph.setColor(on[0] ? Palette.onAccent : Palette.alpha(Palette.text, 0xD0));
            label.setTextColor(on[0] ? Palette.accent : Palette.dim);
        };
        paint.run();
        box.setContentDescription(name);
        box.setOnClickListener(v -> {
            if (toggle) {
                on[0] = !on[0];
                paint.run();
            }
            run.run();
        });
        Palette.springy(box);
        return box;
    }

    private static View step(Context context, String letter, int sp, Runnable run) {
        TextView tv = BrowserSheets.label(context, letter, sp, Palette.text, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(Palette.text, 0x14), 0, 0, dp(context, 12)), Palette.alpha(Palette.text, 0x33)));
        tv.setOnClickListener(v -> run.run());
        tv.setContentDescription(sp < 15 ? "Smaller text" : "Larger text");
        Palette.springy(tv);
        return tv;
    }

    /** Row with a thin icon in a soft chip, name and the control on the right; tapping the row uses the click, if any. */
    private static View row(Context context, int icon, String name, View trailing, Runnable click) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 12), dp(context, 8), dp(context, 14), dp(context, 8));
        row.setMinimumHeight(dp(context, 50));
        FrameLayout chip = new FrameLayout(context);
        chip.setBackground(Palette.roundRect(Palette.alpha(Palette.accent, 0x22), 0, 0, dp(context, 11)));
        BrowserIcon glyph = new BrowserIcon(context, icon, Palette.accent);
        glyph.setThin();
        chip.addView(glyph, new FrameLayout.LayoutParams(dp(context, 18), dp(context, 18), Gravity.CENTER));
        row.addView(chip, new LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)));
        TextView label = BrowserSheets.label(context, name, 14, Palette.text, false);
        label.setMaxLines(2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(context, 12), 0, dp(context, 10), 0);
        row.addView(label, lp);
        row.addView(trailing);
        if (click != null) {
            row.setOnClickListener(v -> click.run());
            Palette.touchSoft(row);
        } else if (trailing.hasOnClickListeners()) {
            row.setOnClickListener(v -> trailing.performClick());
        }
        return row;
    }

    private static View toggle(Context context, boolean start, java.util.function.Consumer<Boolean> apply) {
        FrameLayout track = new FrameLayout(context);
        View thumb = new View(context);
        FrameLayout.LayoutParams thumbLp = new FrameLayout.LayoutParams(dp(context, 18), dp(context, 18), Gravity.CENTER_VERTICAL);
        thumbLp.leftMargin = dp(context, 3);
        track.addView(thumb, thumbLp);
        track.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 40), dp(context, 24)));
        boolean[] on = {start};
        Runnable paint = () -> {
            track.setBackground(Palette.roundRect(on[0] ? Palette.accent : Palette.alpha(Palette.text, 0x30), 0, 0, dp(context, 12)));
            thumb.setBackground(Palette.roundRect(on[0] ? Palette.onAccent : 0xFFFFFFFF, 0, 0, dp(context, 9)));
            thumb.animate().translationX(on[0] ? dp(context, 16) : 0f).setDuration(120L).setInterpolator(Palette.SPRING).start();
        };
        paint.run();
        thumb.animate().cancel();
        thumb.setTranslationX(on[0] ? dp(context, 16) : 0f);
        track.setOnClickListener(v -> {
            on[0] = !on[0];
            paint.run();
            apply.accept(on[0]);
        });
        return track;
    }

    private static View rule(Context context) {
        View line = new View(context);
        line.setBackgroundColor(Palette.alpha(Palette.text, 0x12));
        line.setLayoutParams(marginLeft(context));
        return line;
    }

    private static LinearLayout.LayoutParams marginLeft(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 1) / 2));
        lp.leftMargin = dp(context, 56);
        return lp;
    }

    private static LinearLayout.LayoutParams weight(int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = left;
        return lp;
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context context, int v) {
        return Palette.dp(context, v);
    }
}
