package app.lune;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The few sheet pieces the library uses (from neonbrowse). */
final class BrowserSheets {
    static TextView pillButton(Context context, String text, int color, Runnable action) {
        TextView tv = label(context, text, 13, Palette.contrastingText(color), true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        tv.setBackground(Palette.ripple(Palette.roundRect(color, 0, 0, dp(context, 16)), 0x44FFFFFF));
        tv.setOnClickListener(v -> action.run());
        Palette.springy(tv);
        return tv;
    }

    static android.app.Dialog dockDialog(Context context) {
        return new android.app.Dialog(context, android.R.style.Theme_Translucent_NoTitleBar);
    }

    /** Sheet flush against the sides and bottom of the screen, with only the top rounded. */
    static LinearLayout dockContainer(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClickable(true);
        root.setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12));
        root.setBackground(dockBackground(context));
        return root;
    }

    private static final android.animation.ArgbEvaluator EVAL = new android.animation.ArgbEvaluator();
    /** Created once instead of per label: sheets build dozens of them. */
    private static Typeface medium;

    static GradientDrawable dockBackground(Context context) {
        int top = (int) EVAL.evaluate(0.10f, Palette.surface, Palette.accent);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, Palette.surface, Palette.surface});
        float r = dp(context, 26);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return bg;
    }

    /** shade: opacity of the dimming behind the sheet, from 0 to 255. */
    static void presentDock(android.app.Dialog dialog, LinearLayout root, int shade) {
        Context context = root.getContext();
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(shade << 24);
        frame.setOnClickListener(v -> dialog.dismiss());
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        dialog.setContentView(frame);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setWindowAnimations(0);
            // Dims along with it, without a strip of another color at the top.
            w.setStatusBarColor(shade << 24);
            w.setNavigationBarColor(Palette.surface);
        }
        dialog.show();
        root.setAlpha(0f);
        root.setTranslationY(dp(context, 72));
        root.animate().alpha(1f).translationY(0f).setDuration(110L).setInterpolator(Palette.EASE_OUT).withEndAction(() -> root.setAlpha(1f)).start();
    }

    /** Dragging this part of the sheet down closes it. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void dragToClose(View grip, View sheet, Runnable dismiss) {
        float[] from = new float[1];
        grip.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            float dy = Math.max(0f, ev.getRawY() - from[0]);
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                sheet.animate().cancel();
                sheet.setAlpha(1f);
                from[0] = ev.getRawY();
            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                sheet.setTranslationY(dy);
            } else if (action == android.view.MotionEvent.ACTION_UP && dy > dp(sheet.getContext(), 90)) {
                sheet.animate().translationY(sheet.getHeight()).setDuration(100L).withEndAction(dismiss).start();
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                sheet.animate().translationY(0f).setDuration(140L).setInterpolator(Palette.EASE_OUT).start();
            }
            return true;
        });
    }

    /** Sheet title with optional back and close. Returns the bottom line, hidden while empty. */
    static TextView dockHeader(Context context, LinearLayout header, String title, Runnable back, Runnable close) {
        header.removeAllViews();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(context, 10));
        if (back != null) {
            header.addView(roundIcon(context, BrowserIcon.BACK, "Back", back), new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)));
        }
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setGravity(Gravity.CENTER_VERTICAL);
        titles.setMinimumHeight(dp(context, 40));
        titles.setPadding(dp(context, back == null ? 6 : 12), 0, dp(context, 12), 0);
        titles.addView(label(context, title, 20, Palette.text, true));
        TextView sub = label(context, "", 12, Palette.dim, false);
        sub.setVisibility(View.GONE);
        titles.addView(sub);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (close != null) {
            header.addView(roundIcon(context, BrowserIcon.CLOSE, "Close", close), new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)));
        }
        return sub;
    }

    private static BrowserIcon roundIcon(Context context, int kind, String description, Runnable action) {
        BrowserIcon icon = new BrowserIcon(context, kind, Palette.text);
        icon.setContentDescription(description);
        icon.setPadding(dp(context, 9), dp(context, 9), dp(context, 9), dp(context, 9));
        icon.setBackground(Palette.ripple(Palette.roundRect(Palette.alpha(Palette.text, 0x12), 0, 0, dp(context, 20)), Palette.alpha(Palette.text, 0x33)));
        icon.setOnClickListener(v -> action.run());
        Palette.springy(icon);
        return icon;
    }



    static final int DANGER = 0xFFFF453A;

    /** What the library asks the app for. */
    interface Actions {
        /** Title and address of the current tab; empty on the home screen. */
        String[] page();

        void showAddBookmark(String title, String url);

        void openUrl(String url);

        void openUrlInBackground(String url);

        void newTab(boolean incognito, String url);
    }

    private BrowserSheets() {
    }

    static EditText field(Context context, String hint, String value) {
        EditText et = new EditText(context);
        et.setHint(hint);
        et.setText(value);
        et.setHintTextColor(Palette.dim);
        et.setTextColor(Palette.text);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setSingleLine(true);
        et.setPadding(dp(context, 14), dp(context, 11), dp(context, 14), dp(context, 11));
        et.setBackground(Palette.roundRect(Palette.alpha(Palette.surface, 0xE6), Palette.alpha(Palette.accent, 0x44), Math.max(1, dp(context, 1)), dp(context, 14)));
        return et;
    }

    static LinearLayout sheetContainer(Context context, int padDp) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, padDp), dp(context, padDp), dp(context, padDp), dp(context, padDp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Palette.surface);
        bg.setCornerRadius(dp(context, 28));
        root.setBackground(bg);
        return root;
    }

    static void presentBottomSheet(AlertDialog dialog, LinearLayout root) {
        FrameLayout wrapper = new FrameLayout(root.getContext());
        int margin = dp(root.getContext(), 10);
        wrapper.setPadding(margin, margin, margin, margin);
        wrapper.addView(root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setView(wrapper);
        dialog.show();
        root.setAlpha(0f);
        root.setTranslationY(dp(root.getContext(), 56));
        root.animate().alpha(1f).translationY(0f).setDuration(110L).setInterpolator(Palette.EASE_OUT).start();
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.58f);
            w.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        }
    }

    static TextView label(Context context, String text, int sp, int color, boolean bold) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) {
            if (medium == null) {
                medium = Typeface.create("sans-serif-medium", Typeface.BOLD);
            }
            tv.setTypeface(medium);
        }
        return tv;
    }

    private static int dp(Context context, int v) {
        return Palette.dp(context, v);
    }
}
