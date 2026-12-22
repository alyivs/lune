package app.lune;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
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

/**
 * Screen time: the real moon waxes as the day's time gets closer to the daily limit, the last seven days are
 * seven small moons, then time per site and the all-time total.
 */
final class ScreenTime {
    private static final int[] GOALS = {30, 60, 120, 180, 240, 360};
    private static final int WEEK = 7;

    private final MainActivity a;
    private final String here;
    private int picked;
    private boolean allSites;
    private Sky sky;
    private Week week;
    private TextView dayName, bigTime, leftLine, goalLine, hereLine, totalTime, avgLine;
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

    private TextView serif(String s, int sp, int color, android.graphics.Typeface face) {
        TextView t = Ui.label(a, s, sp, color);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(face);
        return t;
    }

    private TextView centered(String s, int sp, int color) {
        TextView t = text(s, sp, color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void open() {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(a);
        root.setOnClickListener(v -> d.dismiss());

        LinearLayout card = column();
        card.setBackground(Ui.round(Ui.BAR, dp(30)));
        Ui.clip(card, dp(30));
        card.setElevation(dp(18));
        card.setClickable(true);

        LinearLayout body = column();
        ScrollView sv = new ScrollView(a);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body);

        // The sky: title, the moon and the day's number, all on one gradient.
        FrameLayout top = new FrameLayout(a);
        sky = new Sky(a);
        top.addView(sky, new FrameLayout.LayoutParams(-1, dp(270)));
        TextView title = serif("Screen time", 22, Ui.TEXT, Ui.serifItalic());
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, dp(48), Gravity.TOP | Gravity.START);
        tp.leftMargin = dp(22);
        tp.topMargin = dp(8);
        top.addView(title, tp);
        TextView close = serif("✕", 15, Ui.DIM, Ui.medium());
        close.setContentDescription("close");
        Ui.press(close);
        close.setOnClickListener(v -> d.dismiss());
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
        xp.topMargin = dp(8);
        xp.rightMargin = dp(8);
        top.addView(close, xp);
        body.addView(top);

        bigTime = serif("", 50, Ui.TEXT, Ui.serif());
        bigTime.setIncludeFontPadding(false);
        body.addView(bigTime, new LinearLayout.LayoutParams(-1, -2));
        dayName = centered("", 13, Ui.DIM);
        dayName.setPadding(0, dp(2), 0, 0);
        body.addView(dayName, new LinearLayout.LayoutParams(-1, -2));
        leftLine = centered("", 13, Ui.DIM);
        body.addView(leftLine, new LinearLayout.LayoutParams(-1, -2));

        goalLine = centered("", 12, Ui.HONEY);
        goalLine.setPadding(dp(18), dp(9), dp(18), dp(9));
        goalLine.setBackground(Ui.round(Ui.a(Ui.PANEL, 0xAA), dp(20)));
        Ui.press(goalLine);
        goalLine.setOnClickListener(v -> {
            Store.setScreenGoal(a, nextGoal(Store.screenGoal(a)));
            refresh(false);
            week.invalidate();
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(12);
        body.addView(goalLine, gp);

        week = new Week(a);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, dp(72));
        wp.setMargins(dp(10), dp(20), dp(10), 0);
        body.addView(week, wp);
        avgLine = centered("", 11, Ui.DIM);
        body.addView(avgLine, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout sites = column();
        sites.setPadding(dp(22), dp(18), dp(22), 0);
        if (!here.isEmpty()) {
            hereLine = centered("", 12, Ui.HONEY);
            hereLine.setPadding(0, 0, 0, dp(6));
            sites.addView(hereLine, new LinearLayout.LayoutParams(-1, -2));
        }
        list = column();
        sites.addView(list);
        body.addView(sites);

        totalTime = serif("", 34, Ui.HONEY, Ui.serifItalic());
        totalTime.setPadding(0, dp(34), 0, 0);
        body.addView(totalTime, new LinearLayout.LayoutParams(-1, -2));
        String since = new java.text.SimpleDateFormat("MMMM d, yyyy", Locale.US).format(new Date(Store.firstRun(a)));
        body.addView(centered("under the moon since " + since, 11, Ui.DIM), new LinearLayout.LayoutParams(-1, -2));
        body.addView(centered(java.text.NumberFormat.getIntegerInstance(Locale.US).format(Store.blockedTotal(a)) + " ads blocked on the way", 11, Ui.DIM),
                new LinearLayout.LayoutParams(-1, -2));

        TextView clear = centered("clear site history", 12, Ui.BLUSH);
        clear.setPadding(0, dp(22), 0, dp(8));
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
        TextView foot = centered("Stays on this phone. Incognito is not counted.", 11, Ui.DIM);
        foot.setPadding(dp(16), 0, dp(16), dp(22));
        body.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        refresh(true);
        fillList();

        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(16), dp(420));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(width, -2, Gravity.CENTER);
        cp.setMargins(0, dp(30), 0, dp(30));
        root.addView(card, cp);
        d.setContentView(root);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        Motion.window(win);
        win.setLayout(-1, -1);
        win.setWindowAnimations(0);
        win.setDimAmount(0.65f);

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
        String day = picked == 0 ? "today" : picked == 1 ? "yesterday" : "on " + weekday(picked, "EEEE");
        bigTime.setText(time(today));
        dayName.setText(day);
        String g = goal >= 3600000 ? goal / 3600000 + "h" : goal / 60000 + "m";
        leftLine.setText(today > goal ? time(today - goal) + " past the full moon" : time(goal - today) + " until the full moon");
        leftLine.setTextColor(today > goal ? Ui.BLUSH : Ui.DIM);
        goalLine.setText("Daily limit " + g);
        sky.set(today / (float) goal, sweep);
        sky.setContentDescription(time(today) + " " + day + ", daily limit " + g);
        if (hereLine != null) {
            Long v = Store.day(a, Store.dayKey(0)).get(here);
            hereLine.setText(time(v == null ? 0 : v) + " today on " + here + ", where you are");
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
            row.setPadding(0, dp(14), 0, 0);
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
            bar.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), dp(2)));
            View fill = new View(a);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
            g.setCornerRadius(dp(2));
            fill.setBackground(g);
            float f = Math.max(0.04f, e.getValue() / (float) best);
            bar.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
            bar.addView(new View(a), new LinearLayout.LayoutParams(0, -1, 1f - f));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(3));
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

    /** Paints the real moon lit from the right up to {@code f} of the disc, the rest in earthshine. */
    private static final class Moon {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path lit = new Path();
        private final RectF box = new RectF();
        private final RectF oval = new RectF();
        private final Matrix m = new Matrix();
        private final Bitmap face;
        private final BitmapShader shader;

        Moon(Context c, boolean small) {
            face = MoonDot.phase(c, 5, small);
            shader = new BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }

        void draw(Canvas c, float x, float y, float r, float f, int tint) {
            f = Math.max(0.06f, Math.min(1f, f));
            box.set(x - r, y - r, x + r, y + r);
            p.setShader(null);
            p.setMaskFilter(null);
            p.setColorFilter(null);
            p.setColor(Ui.light() ? MoonSky.mix(Ui.BG, Ui.HONEY, 0.42f) : MoonSky.mix(Ui.DEEP, Ui.HONEY, 0.13f));
            c.drawCircle(x, y, r * 0.99f, p);
            p.setColor(0x2AFFFFFF);
            c.drawBitmap(face, null, box, p);

            // The lit part: the right half of the limb, closed by the terminator (half an ellipse).
            float w = Math.abs(r * (1f - 2f * f));
            oval.set(x - w, y - r, x + w, y + r);
            lit.rewind();
            lit.arcTo(box, -90, 180, true);
            lit.arcTo(oval, 90, f < 0.5f ? -180 : 180, false);
            lit.close();
            m.setScale(2 * r / face.getWidth(), 2 * r / face.getHeight());
            m.postTranslate(box.left, box.top);
            shader.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            p.setShader(shader);
            p.setColorFilter(new LightingColorFilter(tint & 0xFFFFFF, 0));
            p.setMaskFilter(new BlurMaskFilter(Math.max(1f, r * 0.025f), BlurMaskFilter.Blur.NORMAL));
            c.drawPath(lit, p);
        }
    }

    /** Moonlight in the theme's color; past the limit it turns to the blush tone. */
    private static int tint(boolean over) {
        return over ? MoonSky.mix(Ui.BLUSH, 0xFFFFFFFF, 0.3f) : MoonSky.mix(Ui.HONEY, 0xFFFFFFFF, Ui.light() ? 0.9f : 0.72f);
    }

    /** Night sky with the big moon; it waxes from new to where the day is. */
    private final class Sky extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Moon moon;
        private final float[] stars = new float[70 * 4];
        private float shown, target;
        private ValueAnimator run;

        Sky(Context c) {
            super(c);
            moon = new Moon(c, false);
            java.util.Random random = new java.util.Random(11);
            for (int i = 0; i < stars.length; i += 4) {
                stars[i] = random.nextFloat();
                stars[i + 1] = random.nextFloat();
                stars[i + 2] = 0.4f + random.nextFloat() * random.nextFloat() * 1.1f;
                stars[i + 3] = 0.2f + random.nextFloat() * 0.6f;
            }
        }

        void set(float f, boolean sweep) {
            if (run != null && run.isRunning() && Math.abs(f - target) < 0.02f) {
                return;
            }
            target = f;
            if (run != null) {
                run.cancel();
            }
            if (Motion.moving() && (sweep || Math.abs(f - shown) > 0.02f)) {
                run = ValueAnimator.ofFloat(sweep ? 0f : shown, f);
                run.setDuration(sweep ? 900 : 350);
                run.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
                run.addUpdateListener(v -> {
                    shown = (float) v.getAnimatedValue();
                    invalidate();
                });
                run.start();
            } else {
                shown = f;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), x = w / 2f, y = dp(158), r = dp(88);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(0, 0, 0, h, Ui.DEEP, Ui.BAR, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            if (!Ui.light()) {
                for (int i = 0; i < stars.length; i += 4) {
                    p.setColor(Ui.a(Ui.TEXT, (int) (255 * stars[i + 3])));
                    c.drawCircle(stars[i] * w, stars[i + 1] * h * 0.92f, dp(1) * stars[i + 2], p);
                }
            }
            // The halo grows with the moon.
            boolean over = target > 1f;
            int glow = over ? Ui.BLUSH : Ui.HONEY;
            float far = r * 1.75f;
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(x, y, far, new int[]{Ui.a(glow, 0x20 + (int) (0x40 * Math.min(1f, shown))), Ui.a(glow, 0)},
                    new float[]{0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, far, p);
            moon.draw(c, x, y, r, shown, tint(over));
        }
    }

    /** Seven small moons, oldest on the left; each one's phase is that day against the limit. A tap picks the day. */
    private final class Week extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Moon moon;
        private float downX;

        Week(Context c) {
            super(c);
            moon = new Moon(c, true);
            setContentDescription("last seven days");
            setOnClickListener(v -> {
                int col = Math.max(0, Math.min(WEEK - 1, (int) (downX / (getWidth() / (float) WEEK))));
                picked = WEEK - 1 - col;
                refresh(true);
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
            long goal = Store.screenGoal(a) * 60000L;
            float col = getWidth() / (float) WEEK, r = Math.min(col * 0.32f, dp(16)), y = dp(26);
            for (int i = 0; i < WEEK; i++) {
                int ago = WEEK - 1 - i;
                float x = col * i + col / 2;
                long v = Store.dayTotal(a, Store.dayKey(ago));
                moon.draw(c, x, y, r, v / (float) goal, tint(v > goal));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1) * 1.5f);
                p.setColor(Ui.HONEY);
                if (ago == picked) {
                    c.drawCircle(x, y, r + dp(5), p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.medium());
                p.setTextSize(dp(11));
                p.setColor(ago == picked ? Ui.TEXT : Ui.DIM);
                c.drawText(ago == 0 ? "Today" : weekday(ago, "EEE"), x, dp(64), p);
            }
        }
    }
}
