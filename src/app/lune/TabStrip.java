package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Tabs side by side at the top, like on a computer: tap switches, hold (or flick up) closes, + opens another and the fixed button at the end closes the others. */
final class TabStrip extends FrameLayout {
    static final int STRIP_DP = 40;
    /** How far the finger moves sideways before the tab switches; the address bar uses the same. */
    static final int SWIPE_DP = 20;

    private final MainActivity act;
    private final LinearLayout row;
    private final HorizontalScrollView scroller;
    private final float density;
    private final int slop;
    private View activeChip;
    private String drawn = "";
    private final FrameLayout session;
    private final View plus;
    private final View closeOthers;
    private final View updateBtn;
    private boolean sessionAnon;
    private boolean sessionSet;
    private Tab drawnActive;
    /** The tabs already built, with the look they had: only the one that changed is rebuilt. */
    private java.util.Map<Tab, Object[]> kept = new java.util.IdentityHashMap<>();
    /** Reused view list and signature: they used to be allocated on every title change. */
    private final java.util.List<View> want = new java.util.ArrayList<>();
    /** Label/host read in the signature pass, handed to chip() so a rebuilt chip does not read them again. */
    private final java.util.List<String> lbls = new java.util.ArrayList<>();
    private final java.util.List<String> hosts = new java.util.ArrayList<>();
    private final StringBuilder sigBuf = new StringBuilder();
    private float downX;
    private float downY;
    private boolean steal;
    private boolean stepped;
    private boolean couldBack;
    private boolean couldForward;

    /** The scrolling strip: the tabs and the +. The close-others button stays fixed on top, at the end of the bar. */
    private final class Scroll extends HorizontalScrollView {
        Scroll(Context c) {
            super(c);
        }

        /** At the end of the strip, dragging sideways becomes a tab switch. */
        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                steal = false;
                stepped = false;
                couldBack = canScrollHorizontally(-1);
                couldForward = canScrollHorizontally(1);
            } else if (action == MotionEvent.ACTION_MOVE && !steal) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) && !canScrollHorizontally(dx < 0 ? 1 : -1)) {
                    steal = true;
                }
            }
            return steal || super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            // Also applies in the empty part of the strip, where touches arrive directly here: if there's nothing to scroll on that side, it switches tabs.
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = ev.getX() - downX;
                if (dx < 0 ? !couldForward : !couldBack) {
                    step(dx, ev.getY() - downY);
                    return true;
                }
            }
            return super.onTouchEvent(ev) || steal;
        }
    }

    TabStrip(MainActivity act) {
        super(act);
        this.act = act;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(act).getScaledTouchSlop();
        setBackgroundColor(Ui.BG);
        scroller = new Scroll(act);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.setClickable(true);
        scroller.setBackgroundColor(Ui.BG);
        row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // Padding on the right so the + and the last tab don't end up under the fixed button.
        row.setPadding(dp(8), dp(3), dp(44), dp(5));
        // the folder look goes down to the edge
        row.setClipToPadding(false);
        scroller.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(scroller, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        session = makeSession();
        plus = makePlus();
        closeOthers = makeCloseOthers();
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.END | Gravity.CENTER_VERTICAL);
        clp.rightMargin = dp(6);
        addView(closeOthers, clp);
        updateBtn = new FrameLayout(act);
        updateBtn.setBackground(Ui.round(Ui.HONEY, dp(13)));
        ((FrameLayout) updateBtn).addView(new Icons(act, Icons.DOWNLOAD, Ui.BAR), new FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER));
        updateBtn.setContentDescription("Download update");
        updateBtn.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        updateBtn.setOnClickListener(v -> UpdateCheck.download(act));
        Ui.press(updateBtn);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(26), dp(26));
        ulp.leftMargin = dp(6);
        ulp.gravity = Gravity.CENTER_VERTICAL;
        updateBtn.setLayoutParams(ulp);
        UpdateCheck.addListener(() -> updateBtn.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE));
    }

    /** One switch per gesture, as soon as the finger passes the threshold. */
    private void step(float dx, float dy) {
        if (!stepped && Math.abs(dx) > dp(SWIPE_DP) && Math.abs(dx) > Math.abs(dy)) {
            stepped = true;
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            act.swipeTab(dx < 0 ? 1 : -1);
        }
    }

    /** Another look was chosen: every tab is built again. */
    void relook() {
        drawn = null;
        refresh();
    }

    void refresh() {
        List<Tab> tabs = act.tabList();
        Tab active = act.current();
        boolean names = Store.flag(act, "tabnames", false);
        // The signature is built in the same pass the tabs are read, without new lists or maps.
        StringBuilder sig = sigBuf;
        sig.setLength(0);
        lbls.clear();
        hosts.clear();
        sig.append(act.normalCount()).append('/').append(act.anonCount()).append('|');
        for (Tab t : tabs) {
            boolean cur = t == active;
            String lbl = label(t);
            String host = t.url.startsWith("http") ? t.pageHost() : "";
            sig.append(cur ? '*' : '-').append(lbl).append(host)
                    .append(names ? 'N' : 'n').append(t.loading ? 'L' : '.').append(t.incognito ? 'i' : 'n').append('|');
            lbls.add(lbl);
            hosts.add(host);
        }
        if (Tab.sigEq(sig, drawn)) {
            return;
        }
        // null means someone touched the tabs' look directly: none can be reused
        if (drawn == null) {
            kept.clear();
        }
        drawn = sig.toString();
        activeChip = null;
        updateSession(active != null && active.incognito);
        // removes only the closed tabs from the map: the rest stay in the same place
        java.util.Iterator<Tab> it = kept.keySet().iterator();
        while (it.hasNext()) {
            if (!tabs.contains(it.next())) {
                it.remove();
            }
        }
        want.clear();
        want.add(session);
        want.add(updateBtn);
        int at = 0;
        for (Tab t : tabs) {
            String lbl = lbls.get(at);
            String host = hosts.get(at);
            at++;
            // The chip face is only built now that the signature is known to have changed.
            String face = lbl + '\n' + host + '\n' + names + t.loading + t.incognito + (t == active);
            boolean cur = t == active;
            Object[] old = kept.get(t);
            View chip;
            if (old != null && old[0].equals(face)) {
                chip = (View) old[1];
            } else {
                chip = chip(t, cur, lbl, host, names);
                if (old != null) {
                    old[0] = face;
                    old[1] = chip;
                } else {
                    kept.put(t, new Object[]{face, chip});
                    if (drawnActive != null) {
                        // a new tab grows into the strip
                        chip.setAlpha(0f);
                        chip.setScaleX(0.7f);
                        chip.setScaleY(0.7f);
                        chip.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
                    }
                }
            }
            if (cur) {
                activeChip = chip;
            }
            want.add(chip);
        }
        want.add(plus);
        // The "close the others" button only appears when there's more than one tab to close.
        closeOthers.setVisibility(tabs.size() > 1 ? VISIBLE : GONE);
        // Only touches the strip when something actually changed: the rest stays built and the fixed buttons are the same.
        boolean same = row.getChildCount() == want.size();
        if (same) {
            for (int i = 0; i < want.size(); i++) {
                if (row.getChildAt(i) != want.get(i)) {
                    same = false;
                    break;
                }
            }
        }
        if (!same) {
            if (row.getChildCount() == want.size()) {
                // Same number of children: swaps only the changed chip instead of detaching and reattaching all of them.
                for (int i = 0; i < want.size(); i++) {
                    if (row.getChildAt(i) != want.get(i)) {
                        row.removeViewAt(i);
                        row.addView(want.get(i), i);
                    }
                }
            } else {
                row.removeAllViews();
                for (View v : want) {
                    row.addView(v);
                }
            }
        }
        boolean moved = active != drawnActive;
        drawnActive = active;
        if (moved) {
            post(() -> {
                if (activeChip != null) {
                    scroller.smoothScrollTo(Math.max(0, activeChip.getLeft() - (scroller.getWidth() - activeChip.getWidth()) / 2), 0);
                }
            });
        }
    }

    /** First in the strip, always there: a single button that shows the mode in use and toggles on each tap. */
    private FrameLayout makeSession() {
        FrameLayout v = new FrameLayout(act);
        v.setOnClickListener(x -> act.switchSession());
        Ui.press(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
        lp.rightMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private void updateSession(boolean anon) {
        if (sessionSet && sessionAnon == anon) {
            return;
        }
        sessionSet = true;
        sessionAnon = anon;
        session.removeAllViews();
        session.setBackground(Ui.round(anon ? 0xFFB48EAD : 0, dp(15)));
        session.setContentDescription(anon ? "back to normal tabs" : "go to incognito tabs");
        session.addView(new Icons(act, anon ? Icons.MASK : Icons.GLOBE, anon ? 0xFF161017 : Ui.DIM),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
    }

    private View makePlus() {
        FrameLayout p = new FrameLayout(act);
        // the x turned becomes a plus, in the same thin stroke as the rest
        Icons cross = new Icons(act, Icons.CLOSE, Ui.HONEY);
        cross.setRotation(45f);
        p.addView(cross, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        p.setContentDescription("new tab");
        p.setOnClickListener(v -> act.newTabHere());
        Ui.press(p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(32));
        lp.leftMargin = dp(2);
        lp.gravity = Gravity.CENTER_VERTICAL;
        p.setLayoutParams(lp);
        return p;
    }

    /** At the end of the bar, fixed: closes all tabs except the current one (little broom, so it doesn't look like the tab's close ✕). */
    private View makeCloseOthers() {
        FrameLayout b = new FrameLayout(act);
        b.setBackground(Ui.round(Ui.BG, dp(15)));
        b.setContentDescription("close the other tabs");
        b.addView(new Icons(act, Icons.BROOM, Ui.DIM), new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        b.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            act.closeOthers();
        });
        Ui.press(b);
        return b;
    }

    /** Runs after the screen shows the response to the tap. */
    private void afterFrame(Runnable work) {
        // the strip must redraw even if the result looks the same as before
        drawn = null;
        postOnAnimation(() -> post(work));
    }

    /** The tab disappears right away; tearing down the page waits for the next frame. */
    private void shut(View chip, Tab tab) {
        chip.setVisibility(GONE);
        afterFrame(() -> act.close(tab));
    }

    /** Flicking the tab up closes it without having to enter it. Also does the press sink. */
    private void flickToClose(View chip, Tab tab) {
        float[] from = new float[2];
        boolean[] up = {false};
        chip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    from[0] = e.getRawX();
                    from[1] = e.getRawY();
                    up[0] = false;
                    v.animate().cancel();
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(50).start();
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - from[1];
                    if (!up[0] && dy < -dp(8) && -dy > Math.abs(e.getRawX() - from[0]) * 1.3f) {
                        up[0] = true;
                        v.cancelLongPress();
                        v.setPressed(false);
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (up[0]) {
                        v.setTranslationY(Math.min(0, dy));
                        v.setAlpha(Math.max(0.25f, 1f + dy / dp(48)));
                    }
                    return up[0];
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean gone = up[0] && e.getActionMasked() == MotionEvent.ACTION_UP && e.getRawY() - from[1] < -dp(18);
                    v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                    if (gone) {
                        shut(v, tab);
                    } else if (up[0]) {
                        v.animate().translationY(0f).alpha(1f).setDuration(90).start();
                    }
                    return up[0];
                }
                default:
                    return false;
            }
        });
    }

    private View chip(Tab tab, boolean current, String lbl, String hostRaw, boolean names) {
        int look = Math.min(TabArt.SIGHT, TabArt.look(act));
        LinearLayout chip = face(act, look, current, lbl, Tab.noWww(hostRaw), names, tab.incognito, tab.loading);
        chip.setOnClickListener(v -> {
            if (tab == act.current()) {
                return;
            }
            v.setBackground(new TabArt(act, look, true));
            afterFrame(() -> act.pickTab(tab));
        });
        chip.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            shut(chip, tab);
            return true;
        });
        flickToClose(chip, tab);
        if (current) {
            activeChip = chip;
        }
        return chip;
    }

    /** How a tab looks, with nothing that answers to touch: the strip and the samples of the picker use it. */
    static LinearLayout face(Context c, int look, boolean current, String lbl, String host, boolean names, boolean incognito, boolean loading) {
        float u = c.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator dp = v -> Math.round(u * v);
        boolean words = look == TabArt.WORDS;
        // Icon only by default: the phone screen is small. The name is optional (settings > bar), except where the look is made of it.
        boolean named = words || (look == TabArt.PLANETS ? names && current : names);
        LinearLayout chip = new LinearLayout(c);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        // no close button: holding (or flicking up) closes
        int end = named ? 13 : 7;
        if (look == TabArt.MOON && current) {
            end = 34;
        }
        chip.setPadding(dp.applyAsInt(words ? 6 : look == TabArt.PLANETS ? 4 : named ? 10 : 7), 0, dp.applyAsInt(words ? 6 : look == TabArt.PLANETS && !named ? 4 : end), 0);
        chip.setBackground(new TabArt(c, look, current));
        int solid = Ui.light() ? 0xFFFFFFFF : Ui.BG;
        int ink = look == TabArt.SOLID && current ? solid : current ? Ui.TEXT : Ui.a(Ui.TEXT, 0xA0);

        if (words) {
            // the current one has a point of light before its name
            View dot = new View(c);
            dot.setBackground(Ui.round(loading ? Ui.PINK : current ? Ui.HONEY : 0, dp.applyAsInt(3)));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp.applyAsInt(current || loading ? 5 : 0), dp.applyAsInt(5));
            dl.rightMargin = dp.applyAsInt(current || loading ? 7 : 0);
            chip.addView(dot, dl);
        } else {
            FrameLayout nest = new FrameLayout(c);
            boolean planet = look == TabArt.PLANETS && !incognito && !host.isEmpty();
            if (planet) {
                Planet ball = new Planet(c, 10);
                String letter = host.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                int tint = Palette.tileColor(host);
                ball.set(Favicons.peek(host), letter, tint);
                Favicons.ensure(c, host, () -> ball.set(Favicons.peek(host), letter, tint));
                ball.setAlpha(current ? 1f : 0.8f);
                nest.addView(ball, new FrameLayout.LayoutParams(-1, -1));
            } else if (incognito || host.isEmpty()) {
                nest.addView(new Icons(c, incognito ? Icons.MASK : Icons.HOME, look == TabArt.SOLID && current ? solid : Ui.a(Ui.TEXT, 0xAA)),
                        new FrameLayout.LayoutParams(dp.applyAsInt(18), dp.applyAsInt(18), Gravity.CENTER));
            } else {
                ImageView fav = new ImageView(c);
                fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Favicons.into(c, host, fav, () -> {
                    // a black drawing with no background would vanish on a dark bar
                    android.graphics.Bitmap b = Favicons.peek(host);
                    if (!Ui.light() && !(look == TabArt.SOLID && current) && b != null && Planet.darkGlyph(b)) {
                        fav.setColorFilter(Ui.TEXT, android.graphics.PorterDuff.Mode.SRC_IN);
                    }
                });
                Ui.clip(fav, dp.applyAsInt(5));
                nest.addView(fav, new FrameLayout.LayoutParams(dp.applyAsInt(17), dp.applyAsInt(17), Gravity.CENTER));
            }
            int size = dp.applyAsInt(planet ? 30 : 24);
            if (loading) {
                nest.addView(new Ring(c, look == TabArt.SOLID && current ? solid : incognito ? Ui.PINK : Ui.HONEY), new FrameLayout.LayoutParams(dp.applyAsInt(24), dp.applyAsInt(24), Gravity.CENTER));
            }
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(size, size);
            ilp.rightMargin = named ? dp.applyAsInt(planet ? 4 : 7) : 0;
            chip.addView(nest, ilp);
        }
        if (named) {
            TextView name = new TextView(c);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, words ? current ? 17 : 14 : look == TabArt.SIGHT ? 12 : 13);
            name.setSingleLine(true);
            name.setIncludeFontPadding(false);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(dp.applyAsInt(current ? 150 : 92));
            name.setText(lbl);
            name.setTextColor(ink);
            if (words) {
                name.setTypeface(Ui.serif());
            } else if (look == TabArt.SIGHT) {
                name.setTypeface(Typeface.MONOSPACE);
            } else if (current) {
                name.setTypeface(Ui.medium());
            }
            chip.addView(name);
        } else {
            chip.setContentDescription(lbl);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.rightMargin = dp.applyAsInt(look == TabArt.GLASS ? 6 : look == TabArt.FOLDER ? 3 : 4);
        if (look == TabArt.FOLDER) {
            lp.gravity = Gravity.TOP;
            lp.bottomMargin = -dp.applyAsInt(5);
        }
        chip.setLayoutParams(lp);
        return chip;
    }

    private String label(Tab t) {
        boolean home = t.isHome();
        if (t.incognito && home) {
            return "incognito";
        }
        if (home) {
            return "home";
        }
        if (t.title != null && !t.title.isEmpty()) {
            return t.title;
        }
        String h = t.pageHost();
        return h.isEmpty() ? t.url : h;
    }

    private int dp(int v) {
        return Math.round(density * v);
    }

    /** Thin ring that spins around the icon while the tab loads. */
    private static final class Ring extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float line;
        private final float in;

        Ring(Context c, int color) {
            super(c);
            line = Math.max(1f, c.getResources().getDisplayMetrics().density * 1.4f);
            in = line / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(line);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setAlpha(0x33);
            canvas.drawArc(in, in, getWidth() - in, getHeight() - in, 0f, 360f, false, paint);
            paint.setAlpha(0xFF);
            float turn = (Motion.moving() ? android.os.SystemClock.uptimeMillis() % 900L / 900f * 360f : -90f);
            canvas.drawArc(in, in, getWidth() - in, getHeight() - in, turn, 96f, false, paint);
            if (Motion.moving()) {
                postInvalidateOnAnimation();
            }
        }
    }
}
