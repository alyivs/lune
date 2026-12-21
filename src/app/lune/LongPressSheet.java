package app.lune;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The floating list that opens where the finger touched (from neonbrowse). */
final class LongPressSheet {
    private LongPressSheet() {
    }

    static volatile float touchX, touchY;

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Floating list with a dim header line and plain rows, opening at the last touch point. */
    static void menu(Context context, String headText, int[] icons, String[] names, Runnable[] actions) {
        android.app.Dialog dialog = new android.app.Dialog(context, android.R.style.Theme_Translucent_NoTitleBar);
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(0x33000000);
        frame.setOnClickListener(v -> dialog.dismiss());
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setElevation(Palette.dp(context, 18));
        card.setBackground(Palette.roundRect(Palette.surface, Palette.alpha(Palette.text, 0x18),
                Math.max(1, Palette.dp(context, 1) / 2), Palette.dp(context, 18)));
        card.setClipToOutline(true);
        card.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        int cardW = Math.min(Palette.dp(context, 196), screenW - Palette.dp(context, 32));
        TextView h = BrowserSheets.label(context, headText, 11, Palette.dim, false);
        h.setSingleLine();
        h.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        h.setPadding(Palette.dp(context, 14), Palette.dp(context, 10), Palette.dp(context, 14), Palette.dp(context, 6));
        card.addView(h, wrap());
        for (int i = 0; i < names.length; i++) {
            row(card, icons[i], names[i], dialog, actions[i]);
        }
        card.setPadding(0, 0, 0, Palette.dp(context, 4));
        frame.addView(card, new FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT));
        present(context, dialog, frame, card, cardW);
    }

    private static void present(Context context, android.app.Dialog dialog, FrameLayout frame, LinearLayout card, int cardW) {
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        dialog.setContentView(frame);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setWindowAnimations(0);
        }
        dialog.show();

        // The card's corner sits exactly on the touch point; it flips left or up when it would leave the screen.
        card.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
        int cardH = card.getMeasuredHeight();
        int margin = Palette.dp(context, 8);
        card.setAlpha(0f);
        frame.post(() -> {
            int[] origin = new int[2];
            frame.getLocationOnScreen(origin);
            float px = touchX - origin[0];
            float py = touchY - origin[1];
            int w2 = frame.getWidth();
            int h2 = frame.getHeight();
            boolean left = px + cardW > w2 - margin;
            boolean up = py + cardH > h2 - margin;
            float x = left ? px - cardW : px;
            float y = up ? py - cardH : py;
            x = Math.max(margin, Math.min(x, w2 - cardW - margin));
            y = Math.max(margin, Math.min(y, h2 - cardH - margin));
            card.setX(x);
            card.setY(y);
            card.setPivotX(Math.max(0, Math.min(cardW, px - x)));
            card.setPivotY(Math.max(0, Math.min(cardH, py - y)));
            card.setScaleX(0.8f);
            card.setScaleY(0.8f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160L).setInterpolator(Palette.EASE_OUT).start();
        });
    }

    /** List row: thin icon, then the name; a hairline separates it from the previous one. */
    private static void row(LinearLayout card, int iconKind, String name, android.app.Dialog dialog, Runnable action) {
        Context context = card.getContext();
        View line = new View(context);
        line.setBackgroundColor(Palette.alpha(Palette.text, 0x10));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        llp.leftMargin = Palette.dp(context, 14);
        llp.rightMargin = Palette.dp(context, 14);
        card.addView(line, llp);

        LinearLayout r = new LinearLayout(context);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Palette.dp(context, 14), Palette.dp(context, 10), Palette.dp(context, 12), Palette.dp(context, 10));
        r.setBackground(Palette.ripple(new ColorDrawable(0x00000000), Palette.alpha(Palette.text, 0x18)));
        TextView t = BrowserSheets.label(context, name, 14, Palette.text, false);
        t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        BrowserIcon icon = new BrowserIcon(context, iconKind, Palette.dim);
        icon.setThin();
        r.addView(icon, new LinearLayout.LayoutParams(Palette.dp(context, 18), Palette.dp(context, 18)));
        r.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
