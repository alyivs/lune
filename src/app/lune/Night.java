package app.lune;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** The app's questions and short menus, all on the same sheet: a piece of night sky with the moon, a serif title and clear buttons. */
final class Night {
    private Night() {
    }

    /** A question with two answers. Tapping outside or going back cancels the dialog and runs neither. */
    static Dialog ask(Context c, String title, CharSequence msg, String yes, String no, Runnable onYes, Runnable onNo) {
        return ask(c, title, msg, null, yes, no, onYes, onNo);
    }

    /** The same, with something between the text and the buttons (fields, a long text). */
    static Dialog ask(Context c, String title, CharSequence msg, View middle, String yes, String no, Runnable onYes, Runnable onNo) {
        Dialog d = dialog(c);
        LinearLayout body = body(c, title, msg);
        if (middle != null) {
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
            mp.topMargin = Ui.dp(c, 14);
            body.addView(middle, mp);
        }
        LinearLayout line = new LinearLayout(c);
        TextView stay = answer(c, no, false);
        TextView go = answer(c, yes, true);
        line.addView(stay, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, -1, 1f);
        gp.leftMargin = Ui.dp(c, 10);
        line.addView(go, gp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 22);
        body.addView(line, lp);
        long[] shown = present(d, body);
        stay.setOnClickListener(v -> finish(d, shown, onNo));
        go.setOnClickListener(v -> finish(d, shown, onYes));
        return d;
    }

    /** A few choices, one per line. icons: kinds of BrowserIcon. */
    static Dialog menu(Context c, String title, CharSequence msg, int[] icons, String[] names, IntConsumer pick) {
        Dialog d = dialog(c);
        LinearLayout body = body(c, title, msg);
        View[] rows = new View[names.length];
        for (int i = 0; i < names.length; i++) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(c, 50));
            BrowserIcon mark = new BrowserIcon(c, icons[i], Ui.HONEY);
            mark.setThin();
            row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
            TextView name = Ui.label(c, names[i], 16, Ui.TEXT);
            name.setGravity(Gravity.START);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
            np.leftMargin = Ui.dp(c, 16);
            row.addView(name, np);
            Ui.press(row);
            rows[i] = row;
            if (i > 0) {
                View rule = new View(c);
                rule.setBackgroundColor(Ui.a(Ui.TEXT, 0x18));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(c, 1) / 2));
                rp.leftMargin = Ui.dp(c, 40);
                body.addView(rule, rp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = i == 0 ? Ui.dp(c, 10) : 0;
            body.addView(row, lp);
        }
        long[] shown = present(d, body);
        for (int i = 0; i < rows.length; i++) {
            int at = i;
            rows[i].setOnClickListener(v -> finish(d, shown, () -> pick.accept(at)));
        }
        return d;
    }

    /** A site asking for something of the phone: its planet tied to what it wants, two answers and whether an "allow" is for good. A "block" never is: the site asks again next time. */
    interface Answer {
        void give(boolean allow, boolean always);
    }

    static Dialog permit(Context c, android.graphics.Bitmap icon, String host, String title, String msg, View[] wants, boolean canRemember, Answer answer) {
        Dialog d = dialog(c);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(Ui.dp(c, 24), Ui.dp(c, 16), Ui.dp(c, 24), Ui.dp(c, 20));
        body.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.light() ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.34f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.14f), MoonSky.ground()}));

        LinearLayout tie = new LinearLayout(c);
        tie.setGravity(Gravity.CENTER);
        Planet site = new Planet(c, 28);
        site.set(icon, host.isEmpty() ? "?" : host.substring(0, 1).toUpperCase(java.util.Locale.ROOT), Palette.tileColor(host));
        tie.addView(site, new LinearLayout.LayoutParams(Ui.dp(c, 84), Ui.dp(c, 84)));
        tie.addView(new Thread(c), new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.dp(c, 84)));
        for (View want : wants) {
            FrameLayout disc = new FrameLayout(c);
            disc.setBackground(Ui.round(Ui.HONEY, Ui.dp(c, 28)));
            disc.addView(want, new FrameLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26), Gravity.CENTER));
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56));
            wp.leftMargin = Ui.dp(c, want == wants[0] ? 14 : 8);
            tie.addView(disc, wp);
        }
        body.addView(tie, new LinearLayout.LayoutParams(-1, -2));

        TextView head = Ui.label(c, title, 26, Ui.TEXT);
        head.setTypeface(Ui.serif());
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, Ui.dp(c, 8), 0, 0);
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));
        TextView say = Ui.label(c, msg, 15, Ui.DIM);
        say.setGravity(Gravity.CENTER);
        say.setPadding(0, Ui.dp(c, 4), 0, 0);
        body.addView(say, new LinearLayout.LayoutParams(-1, -2));

        boolean[] keep = {false};
        if (canRemember) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER);
            row.setMinimumHeight(Ui.dp(c, 48));
            TextView name = Ui.label(c, "Always allow this site", 14, Ui.TEXT);
            row.addView(name);
            Ui.Toggle sw = new Ui.Toggle(c, false);
            sw.setClickable(false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 28));
            tp.leftMargin = Ui.dp(c, 14);
            row.addView(sw, tp);
            row.setOnClickListener(v -> {
                keep[0] = !keep[0];
                sw.set(keep[0], Motion.moving());
                row.setContentDescription("Always allow this site, " + (keep[0] ? "on" : "off"));
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.topMargin = Ui.dp(c, 12);
            body.addView(row, rp);
        }

        LinearLayout line = new LinearLayout(c);
        TextView no = answer(c, "Block", false);
        TextView yes = answer(c, "Allow", true);
        line.addView(no, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, -1, 1f);
        yp.leftMargin = Ui.dp(c, 10);
        line.addView(yes, yp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, canRemember ? 10 : 22);
        body.addView(line, lp);
        long[] shown = present(d, body, false);
        no.setOnClickListener(v -> finish(d, shown, () -> answer.give(false, false)));
        yes.setOnClickListener(v -> finish(d, shown, () -> answer.give(true, keep[0])));
        return d;
    }

    /** The line between two stars, with a small one in the middle that travels to the other side when it appears. */
    private static final class Thread extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float at = 0.5f;

        Thread(Context c) {
            super(c);
            if (Motion.moving()) {
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f, 0.5f);
                a.setStartDelay(180);
                a.setDuration(900);
                a.addUpdateListener(v -> {
                    at = (float) v.getAnimatedValue();
                    invalidate();
                });
                a.start();
            }
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float u = getResources().getDisplayMetrics().density, y = getHeight() / 2f, w = getWidth();
            paint.setStrokeWidth(1.2f * u);
            paint.setColor(Ui.a(Ui.HONEY, 0x80));
            canvas.drawLine(0, y, w, y, paint);
            paint.setColor(Ui.HONEY);
            canvas.drawCircle(3 * u + (w - 6 * u) * at, y, 3 * u, paint);
        }
    }

    /** Choices as moons that slide on an orbit. Nothing happens until the button, which says what it will do, is tapped. */
    static void dial(Context c, String title, String sub, String[] names, String[] notes, String[] does, int start, IntConsumer pick) {
        int[] at = {start};
        Dialog d = dialog(c);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(0, Ui.dp(c, 18), 0, Ui.dp(c, 22));
        TextView head = Ui.label(c, title, 26, Ui.TEXT);
        head.setTypeface(Ui.serif());
        body.addView(head);
        if (!sub.isEmpty()) {
            body.addView(Ui.label(c, sub, 13, Ui.DIM));
        }
        TextView note = Ui.label(c, notes[start], 14, Ui.DIM);
        TextView go = answer(c, does[start], true);
        MoonDial dial = new MoonDial(c, names, start, i -> {
            at[0] = i;
            note.setText(notes[i]);
            go.setText(does[i]);
        });
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 146));
        dp.topMargin = Ui.dp(c, 8);
        body.addView(dial, dp);
        note.setPadding(Ui.dp(c, 24), 0, Ui.dp(c, 24), 0);
        body.addView(note, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Ui.dp(c, 220), -2);
        gp.topMargin = Ui.dp(c, 16);
        body.addView(go, gp);
        body.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.light() ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.34f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.14f), MoonSky.ground()}));
        long[] shown = present(d, body, false);
        go.setOnClickListener(v -> finish(d, shown, () -> pick.accept(at[0])));
    }

    /** A text field in the sheet's style. */
    static EditText field(Context c, String hint, String text) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(text);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.DIM);
        GradientDrawable box = Ui.round(Ui.a(Ui.TEXT, 0x10), Ui.dp(c, 18));
        box.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.a(Ui.HONEY, 0x70));
        e.setBackground(box);
        e.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        return e;
    }

    /** Opens the keyboard on a field of a question that is already showing. */
    static void type(Dialog d, EditText field) {
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        field.requestFocus();
        field.selectAll();
        field.postDelayed(() -> field.getContext().getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(field, 0), 120);
    }

    private static Dialog dialog(Context c) {
        return new Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
    }

    private static LinearLayout body(Context c, String title, CharSequence msg) {
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(c, 24), Ui.dp(c, 22), Ui.dp(c, 24), Ui.dp(c, 20));
        TextView head = Ui.label(c, title, 26, Ui.TEXT);
        head.setTypeface(Ui.serif());
        head.setGravity(Gravity.START | Gravity.BOTTOM);
        // beside the moon, however many lines it takes
        head.setMinHeight(Ui.dp(c, 72));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.rightMargin = Ui.dp(c, 92);
        body.addView(head, hp);
        if (msg != null && msg.length() > 0) {
            TextView say = Ui.label(c, "", 15, Ui.DIM);
            say.setText(msg);
            say.setGravity(Gravity.START);
            say.setLineSpacing(0, 1.2f);
            say.setPadding(0, Ui.dp(c, 8), 0, 0);
            body.addView(say, new LinearLayout.LayoutParams(-1, -2));
        }
        return body;
    }

    private static TextView answer(Context c, String text, boolean main) {
        TextView t = Ui.label(c, text, 15, main ? Ui.light() ? 0xFFFFFFFF : Ui.BG : Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(c, 46));
        t.setMaxLines(2);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6));
        t.setBackground(Ui.round(main ? Ui.HONEY : Ui.a(Ui.TEXT, 0x12), Ui.dp(c, 23)));
        Ui.press(t);
        return t;
    }

    /** A question that pops up under a finger already tapping doesn't get answered by accident. */
    private static void finish(Dialog d, long[] shown, Runnable then) {
        if (!d.isShowing() || SystemClock.uptimeMillis() - shown[0] < 350L) {
            return;
        }
        d.dismiss();
        if (then != null) {
            then.run();
        }
    }

    private static long[] present(Dialog d, LinearLayout body) {
        return present(d, body, true);
    }

    private static long[] present(Dialog d, LinearLayout body, boolean sky) {
        Context c = body.getContext();
        FrameLayout root = new FrameLayout(c);
        root.setOnClickListener(v -> d.cancel());
        FrameLayout sheet = new FrameLayout(c);
        sheet.setBackground(Ui.round(MoonSky.ground(), Ui.dp(c, 30)));
        sheet.setClipToOutline(true);
        sheet.setElevation(Ui.dp(c, 22));
        sheet.setClickable(true);
        // long texts and small screens scroll, with the sky along
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FrameLayout all = new FrameLayout(c);
        MoonSky night = sky ? new MoonSky(c, false) : null;
        if (sky) {
            all.addView(night, new FrameLayout.LayoutParams(-1, Ui.dp(c, 112)));
        }
        all.addView(body, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(all);
        sheet.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        sp.setMargins(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 16));
        root.addView(sheet, sp);
        d.setContentView(root);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        Motion.window(w);
        w.setLayout(-1, -1);
        w.setWindowAnimations(0);
        w.setDimAmount(0.6f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        long[] shown = {SystemClock.uptimeMillis()};
        d.show();
        if (Motion.moving()) {
            sheet.setTranslationY(Ui.dp(c, 260));
            sheet.animate().translationY(0f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
            if (sky) {
                night.rise();
            }
        }
        return shown;
    }
}
