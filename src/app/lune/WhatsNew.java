package app.lune;

import android.app.Dialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * "What's new": shows once after an update, for a few seconds, and only what was not shown before. Each release
 * adds its own lines to NOTES, tagged with its VERSION_CODE; old lines can stay.
 */
final class WhatsNew {
    private static final Object[][] NOTES = {
            {33, "Screen time (menu › Time): the moon waxes as you get close to your daily limit."},
            {33, "Hold the address bar to copy the page link."},
            {33, "Favorites can hide after you pick one (Settings › Appearance › favorites)."},
            {36, "This card now lists only what you haven't seen yet."},
            {37, "Pages can now be translated into French and German (hold Translate in the menu)."},
    };
    private static final int SHOWN_MS = 8000;

    private WhatsNew() {
    }

    private static String version(MainActivity a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private static android.content.SharedPreferences prefs(MainActivity a) {
        return a.getSharedPreferences("whatsnew", android.content.Context.MODE_PRIVATE);
    }

    /** VERSION_CODE of the newest lines already shown. */
    private static int seen(MainActivity a) {
        int code = prefs(a).getInt("seen", 0);
        if (code != 0) {
            return code;
        }
        // 3.12 to 3.14 only left a flag per version name, and all of them showed the same lines.
        for (int minor = 14; minor >= 12; minor--) {
            if (Store.flag(a, "news_3." + minor, false)) {
                return 21 + minor;
            }
        }
        return 0;
    }

    private static int newest() {
        return (Integer) NOTES[NOTES.length - 1][0];
    }

    /** A new install has nothing "new" to read. */
    static void skip(MainActivity a) {
        prefs(a).edit().putInt("seen", newest()).apply();
    }

    static boolean pending(MainActivity a) {
        return seen(a) < newest();
    }

    static void show(MainActivity a) {
        if (a.isFinishing() || a.isDestroyed()) {
            return;
        }
        String v = version(a);
        int last = seen(a);
        skip(a);

        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(a);
        root.setOnClickListener(x -> d.dismiss());

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.BAR, Ui.dp(a, 26)));
        Ui.clip(card, Ui.dp(a, 26));
        card.setElevation(Ui.dp(a, 18));
        card.setPadding(Ui.dp(a, 22), Ui.dp(a, 20), Ui.dp(a, 22), 0);

        TextView title = Ui.label(a, "What's new", 24, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setTypeface(Ui.serifItalic());
        card.addView(title);
        TextView sub = Ui.label(a, "lune " + v, 12, Ui.DIM);
        sub.setGravity(Gravity.START);
        card.addView(sub);

        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Object[] line : NOTES) {
            if ((Integer) line[0] <= last) {
                continue;
            }
            String note = (String) line[1];
            LinearLayout row = new LinearLayout(a);
            row.setPadding(0, Ui.dp(a, 12), 0, 0);
            View dot = new View(a);
            dot.setBackground(Ui.round(Ui.HONEY, Ui.dp(a, 4)));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(a, 7), Ui.dp(a, 7));
            dp.topMargin = Ui.dp(a, 6);
            row.addView(dot, dp);
            TextView t = Ui.label(a, note, 14, Ui.TEXT);
            t.setGravity(Gravity.START);
            t.setPadding(Ui.dp(a, 12), 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            list.addView(row);
        }
        ScrollView sv = new ScrollView(a);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(list);
        card.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView hint = Ui.label(a, "tap to close", 11, Ui.DIM);
        hint.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 12));
        card.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        // The time left, draining.
        View left = new View(a);
        left.setBackgroundColor(Ui.HONEY);
        left.setPivotX(0);
        card.addView(left, new LinearLayout.LayoutParams(-1, Ui.dp(a, 3)));
        card.setOnClickListener(x -> d.dismiss());
        list.setOnClickListener(x -> d.dismiss());

        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 32), Ui.dp(a, 380));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(width, -2, Gravity.CENTER);
        cp.setMargins(0, Ui.dp(a, 40), 0, Ui.dp(a, 40));
        root.addView(card, cp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        Motion.window(win);
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.6f);

        Runnable close = () -> {
            if (d.isShowing() && !a.isDestroyed()) {
                d.dismiss();
            }
        };
        d.setOnDismissListener(x -> root.removeCallbacks(close));
        d.show();
        root.postDelayed(close, SHOWN_MS);
        if (Motion.moving()) {
            left.animate().scaleX(0f).setDuration(SHOWN_MS).setInterpolator(new android.view.animation.LinearInterpolator()).start();
        }
    }
}
