package app.lune;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Screen time: a ring for the day against a goal, the last seven days, time per site and the all-time total. */
final class ScreenTime {
    private static final int[] GOALS = {30, 60, 120, 180, 240, 360};
    private static final int WEEK = 7;

    private final MainActivity a;
    private final String here;
    private int picked;
    private boolean allSites;
    private Ring ring;
    private Week week;
    private TextView dayName, goalLine, hereTime, totalTime, avgLine;
    private LinearLayout list;
    private int ticks;

    private ScreenTime(MainActivity a, Tab tab) {
        this.a = a;
        String h = "";
        if (tab != null && !tab.incognito && !tab.isHome() && tab.url != null && tab.url.startsWith("http")) {
            h = tab.pageHost();
            h = h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        }
        here = h;
    }

    static void show(MainActivity a, Tab tab) {
        Store.flushStats(a);
        new ScreenTime(a, tab).open();
    }

    private int dp(int v) {
        return Ui.dp(a, v);
    }

    private TextView text(String s, int sp, int color) {
        TextView t = Ui.label(a, s, sp, color);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.medium());
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout panel(LinearLayout body) {
        LinearLayout p = column();
        p.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), dp(22)));
        p.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        body.addView(p, lp);
        return p;
    }

    private void open() {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(a);
        root.setOnClickListener(v -> d.dismiss());

        LinearLayout card = column();
        card.setBackground(Ui.round(Ui.BAR, dp(28)));
        Ui.clip(card, dp(28));
        card.setElevation(dp(18));
        card.setClickable(true);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(16), dp(14), dp(4));
        TextView title = text("Screen time", 22, Ui.TEXT);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        View close = Ui.badge(a, "✕", 34, 14, Ui.DIM, Ui.a(Ui.PANEL, 0x99));
        Ui.press(close);
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(34), dp(34)));
        card.addView(head);

        LinearLayout body = column();
        body.setPadding(dp(14), 0, dp(14), dp(18));
        ScrollView sv = new ScrollView(a);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        dayName = text("", 13, Ui.DIM);
        dayName.setGravity(Gravity.CENTER);
        body.addView(dayName, new LinearLayout.LayoutParams(-1, -2));
        ring = new Ring(a);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(dp(196), dp(196));
        rp.gravity = Gravity.CENTER_HORIZONTAL;
        rp.topMargin = dp(8);
        body.addView(ring, rp);
        goalLine = text("", 12, Ui.HONEY);
        goalLine.setGravity(Gravity.CENTER);
        goalLine.setPadding(dp(14), dp(7), dp(14), dp(7));
        goalLine.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), dp(16)));
        Ui.press(goalLine);
        goalLine.setOnClickListener(v -> {
            Store.setScreenGoal(a, nextGoal(Store.screenGoal(a)));
            refresh(false);
            week.invalidate();
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(8);
        gp.bottomMargin = dp(4);
        body.addView(goalLine, gp);

        if (!here.isEmpty()) {
            LinearLayout now = panel(body);
            now.setOrientation(LinearLayout.HORIZONTAL);
            now.setGravity(Gravity.CENTER_VERTICAL);
            now.addView(a.bareIcon(here, dp(36)), new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout mid = column();
            mid.setPadding(dp(12), 0, dp(8), 0);
            mid.addView(text("on this site today", 11, Ui.DIM));
            TextView h = text(here, 13, Ui.TEXT);
            h.setSingleLine();
            h.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(h);
            now.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            hereTime = text("", 18, Ui.HONEY);
            now.addView(hereTime);
        }

        LinearLayout w = panel(body);
        LinearLayout wh = new LinearLayout(a);
        wh.addView(text("Last 7 days", 14, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        avgLine = text("", 11, Ui.DIM);
        wh.addView(avgLine);
        w.addView(wh);
        week = new Week(a);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, dp(120));
        wp.topMargin = dp(10);
        w.addView(week, wp);

        LinearLayout sites = panel(body);
        sites.addView(text("Most visited", 14, Ui.TEXT));
        list = column();
        sites.addView(list);

        LinearLayout all = panel(body);
        all.addView(text("Total, all time", 11, Ui.DIM));
        totalTime = text("", 26, Ui.HONEY);
        all.addView(totalTime);
        String since = new java.text.SimpleDateFormat("MMMM d, yyyy", Locale.US).format(new Date(Store.firstRun(a)));
        all.addView(text("since " + since + " · " + java.text.NumberFormat.getIntegerInstance(Locale.US).format(Store.blockedTotal(a))
                + " ads blocked", 11, Ui.DIM));

        TextView clear = text("clear site history", 12, Ui.BLUSH);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(14), 0, dp(4));
        // Two taps: the first only asks.
        clear.setOnClickListener(v -> {
            if (!"sure".equals(clear.getTag())) {
                clear.setTag("sure");
                clear.setText("tap again to erase the days and sites");
                return;
            }
            Store.clearSites(a);
            clear.setTag(null);
            clear.setText("clear site history");
            refresh(false);
            fillList();
            week.invalidate();
        });
        body.addView(clear, new LinearLayout.LayoutParams(-1, -2));
        TextView foot = text("Stays on this phone. Incognito is not counted.", 11, Ui.DIM);
        foot.setGravity(Gravity.CENTER);
        body.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        refresh(true);
        fillList();

        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(20), dp(420));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(width, -2, Gravity.CENTER);
        cp.setMargins(0, dp(36), 0, dp(36));
        root.addView(card, cp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        Motion.window(win);
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.6f);

        Runnable tick = new Runnable() {
            @Override
            public void run() {
                refresh(false);
                if (++ticks % 5 == 0) {
                    fillList();
                    week.invalidate();
                }
                root.postDelayed(this, 1000);
            }
        };
        root.postDelayed(tick, 1000);
        d.setOnDismissListener(x -> root.removeCallbacks(tick));
        d.show();
        if (Motion.moving()) {
            card.setAlpha(0f);
            card.setTranslationY(dp(24));
            card.animate().alpha(1f).translationY(0).setDuration(140).start();
        }
    }

    private static int nextGoal(int now) {
        for (int g : GOALS) {
            if (g > now) {
                return g;
            }
        }
        return GOALS[0];
    }

    /** "2h 05m", "14m 07s" or "9s". */
    private static String time(long ms) {
        long s = ms / 1000;
        if (s >= 3600) {
            return s / 3600 + "h " + String.format(Locale.US, "%02dm", s / 60 % 60);
        }
        if (s >= 60) {
            return s / 60 + "m " + String.format(Locale.US, "%02ds", s % 60);
        }
        return s + "s";
    }

    private static String weekday(int ago, String pattern) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, -ago);
        return new java.text.SimpleDateFormat(pattern, Locale.US).format(c.getTime());
    }

    private void refresh(boolean sweep) {
        long today = Store.dayTotal(a, Store.dayKey(picked));
        long goal = Store.screenGoal(a) * 60000L;
        dayName.setText(picked == 0 ? "Today" : picked == 1 ? "Yesterday" : weekday(picked, "EEEE, MMM d"));
        ring.set(today, goal, sweep);
        String g = goal >= 3600000 ? goal / 3600000 + "h" : goal / 60000 + "m";
        goalLine.setText((today > goal ? time(today - goal) + " over your " + g + " goal" : time(goal - today) + " left of your " + g + " goal") + "  ›");
        goalLine.setTextColor(today > goal ? Ui.BLUSH : Ui.HONEY);
        if (hereTime != null) {
            Long v = Store.day(a, Store.dayKey(0)).get(here);
            hereTime.setText(time(v == null ? 0 : v));
        }
        totalTime.setText(time(Store.useMs(a)));
        long sum = 0;
        int used = 0;
        for (int i = 0; i < WEEK; i++) {
            long v = Store.dayTotal(a, Store.dayKey(i));
            sum += v;
            used += v > 0 ? 1 : 0;
        }
        avgLine.setText("daily average " + time(used == 0 ? 0 : sum / used));
    }

    private void fillList() {
        list.removeAllViews();
        List<Map.Entry<String, Long>> rows = new ArrayList<>(Store.day(a, Store.dayKey(picked)).entrySet());
        rows.removeIf(e -> e.getKey().isEmpty());
        rows.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        if (rows.isEmpty()) {
            TextView none = text("No sites on this day.", 12, Ui.DIM);
            none.setPadding(0, dp(10), 0, 0);
            list.addView(none);
            return;
        }
        long best = Math.max(1, rows.get(0).getValue());
        int shown = allSites ? rows.size() : Math.min(5, rows.size());
        for (int i = 0; i < shown; i++) {
            Map.Entry<String, Long> e = rows.get(i);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(11), 0, 0);
            row.addView(a.bareIcon(e.getKey(), dp(32)), new LinearLayout.LayoutParams(dp(32), dp(32)));
            LinearLayout mid = column();
            mid.setPadding(dp(12), 0, 0, 0);
            LinearLayout line = new LinearLayout(a);
            TextView h = text(e.getKey(), 13, Ui.TEXT);
            h.setSingleLine();
            h.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
            line.addView(text(time(e.getValue()), 11, Ui.DIM));
            mid.addView(line);
            LinearLayout bar = new LinearLayout(a);
            bar.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), dp(4)));
            View fill = new View(a);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
            g.setCornerRadius(dp(4));
            fill.setBackground(g);
            float f = Math.max(0.04f, e.getValue() / (float) best);
            bar.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
            bar.addView(new View(a), new LinearLayout.LayoutParams(0, -1, 1f - f));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(7));
            bp.topMargin = dp(6);
            mid.addView(bar, bp);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            list.addView(row);
        }
        if (rows.size() > 5) {
            TextView more = text(allSites ? "show less" : "show all " + rows.size(), 12, Ui.HONEY);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, dp(12), 0, 0);
            more.setOnClickListener(v -> {
                allSites = !allSites;
                fillList();
            });
            list.addView(more, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** The day's time as an arc that fills toward the goal, with a small moon at its tip. */
    private final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private String label = "";
        private int percent;
        private float shown, target;
        private ValueAnimator run;

        Ring(Context c) {
            super(c);
        }

        void set(long ms, long goal, boolean sweep) {
            label = time(ms);
            percent = (int) (ms * 100 / goal);
            target = Math.min(1f, ms / (float) goal);
            if (run != null) {
                run.cancel();
            }
            if (Motion.moving() && Math.abs(target - shown) > 0.01f) {
                run = ValueAnimator.ofFloat(sweep ? 0f : shown, target);
                run.setDuration(sweep ? 600 : 250);
                run.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
                run.addUpdateListener(v -> {
                    shown = (float) v.getAnimatedValue();
                    invalidate();
                });
                run.start();
            } else {
                shown = target;
            }
            setContentDescription(label + ", " + percent + "% of the daily goal");
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = dp(16);
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - w;
            box.set(cx - r, cy - r, cx + r, cy + r);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.a(Ui.TEXT, 0x14));
            c.drawCircle(cx, cy, r, p);
            float sweep = 360f * shown;
            if (sweep > 0.5f) {
                SweepGradient g = new SweepGradient(cx, cy, new int[]{Ui.HONEY, Ui.PINK, Ui.HONEY}, null);
                c.save();
                c.rotate(-90, cx, cy);
                p.setColor(Color.WHITE);
                p.setShader(g);
                c.drawArc(box, 0, sweep, false, p);
                p.setShader(null);
                c.restore();
                double end = Math.toRadians(sweep - 90);
                float ex = cx + r * (float) Math.cos(end), ey = cy + r * (float) Math.sin(end);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.TEXT);
                c.drawCircle(ex, ey, w * 0.36f, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.medium());
            p.setColor(Ui.TEXT);
            p.setTextSize(dp(32));
            c.drawText(label, cx, cy + dp(6), p);
            p.setColor(Ui.DIM);
            p.setTextSize(dp(13));
            c.drawText(percent + "% of goal", cx, cy + dp(30), p);
        }
    }

    /** Seven bars, oldest on the left, with the goal as a dashed line. A tap picks the day. */
    private final class Week extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float downX;

        Week(Context c) {
            super(c);
            setClickable(true);
            setOnClickListener(v -> {
                int col = Math.max(0, Math.min(WEEK - 1, (int) (downX / (getWidth() / (float) WEEK))));
                picked = WEEK - 1 - col;
                refresh(false);
                fillList();
                invalidate();
            });
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            downX = e.getX();
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            long[] v = new long[WEEK];
            long goal = Store.screenGoal(a) * 60000L;
            long max = goal;
            for (int i = 0; i < WEEK; i++) {
                v[i] = Store.dayTotal(a, Store.dayKey(WEEK - 1 - i));
                max = Math.max(max, v[i]);
            }
            float col = getWidth() / (float) WEEK, bw = Math.min(col * 0.5f, dp(22));
            float base = getHeight() - dp(18), tall = base - dp(4);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.medium());
            p.setTextSize(dp(11));
            for (int i = 0; i < WEEK; i++) {
                int ago = WEEK - 1 - i;
                float x = col * i + col / 2;
                float h = Math.max(dp(4), tall * v[i] / max);
                box.set(x - bw / 2, base - h, x + bw / 2, base);
                int color = v[i] > goal ? Ui.BLUSH : Ui.HONEY;
                p.setColor(ago == picked ? color : Ui.a(color, 0x66));
                c.drawRoundRect(box, bw / 3, bw / 3, p);
                p.setColor(ago == picked ? Ui.TEXT : Ui.DIM);
                c.drawText(weekday(ago, "EEE"), x, getHeight() - dp(3), p);
            }
            float y = base - tall * goal / max;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(Ui.a(Ui.TEXT, 0x55));
            p.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(4)}, 0));
            c.drawLine(0, y, getWidth(), y, p);
            p.setPathEffect(null);
        }
    }
}
