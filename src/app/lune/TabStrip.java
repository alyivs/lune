package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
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
    static final int STRIP_DP = 32;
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
    /** Kept so the listener can be dropped on detach instead of accumulating on every buildUi(). */
    private Runnable updateListener;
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
    /** Curves reused per chip animation (were allocated on every rebuild/switch). */
    private static final android.view.animation.Interpolator POP2 = new android.view.animation.OvershootInterpolator(2f);
    private static final android.view.animation.Interpolator POP14 = new android.view.animation.OvershootInterpolator(1.4f);
    private static final android.view.animation.Interpolator UNROLL_EASE = new android.view.animation.DecelerateInterpolator(1.8f);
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
        row.setPadding(dp(10), dp(2), dp(38), dp(2));
        scroller.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(scroller, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        session = makeSession();
        plus = makePlus();
        closeOthers = makeCloseOthers();
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.END | Gravity.CENTER_VERTICAL);
        clp.rightMargin = dp(6);
        addView(closeOthers, clp);
        updateBtn = new FrameLayout(act);
        updateBtn.setBackground(Ui.round(Ui.HONEY, dp(11)));
        ((FrameLayout) updateBtn).addView(new Icons(act, Icons.DOWNLOAD, Ui.BAR), new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER));
        updateBtn.setContentDescription("Download update");
        updateBtn.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        updateBtn.setOnClickListener(v -> UpdateCheck.download(act));
        Ui.press(updateBtn);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(22), dp(22));
        ulp.leftMargin = dp(6);
        ulp.gravity = Gravity.CENTER_VERTICAL;
        updateBtn.setLayoutParams(ulp);
        updateListener = () -> updateBtn.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        UpdateCheck.addListener(updateListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        UpdateCheck.removeListener(updateListener);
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
        int names = names(act);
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
            sig.append(names).append(cur ? '*' : '-').append(lbl).append(host)
                    .append(t.loading ? 'L' : '.').append(t.incognito ? 'i' : 'n').append('|');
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
        // The look is read once per rebuild instead of once per chip (Settings-backed reads per chip).
        int rawLook = TabArt.look(act);
        int chipLook = Math.min(TabArt.SIGHT, rawLook);
        int at = 0;
        for (Tab t : tabs) {
            String lbl = lbls.get(at);
            String host = hosts.get(at);
            at++;
            // The chip face is only built now that the signature is known to have changed.
            boolean named = names == 2 || names == 1 && t == active;
            String face = lbl + '\n' + host + '\n' + t.loading + t.incognito + (t == active) + named;
            boolean cur = t == active;
            Object[] old = kept.get(t);
            View chip;
            if (old != null && old[0].equals(face)) {
                chip = (View) old[1];
            } else {
                chip = chip(t, cur, lbl, host, named, chipLook);
                if (old != null) {
                    if (named && !Boolean.TRUE.equals(old[2])) {
                        unroll(chip, dp(TabArt.wide(rawLook)));
                    } else if (cur && active != drawnActive) {
                        // the chosen one lights up with a small jump
                        chip.setScaleX(0.75f);
                        chip.setScaleY(0.75f);
                        chip.animate().scaleX(1f).scaleY(1f).setDuration(220)
                                .setInterpolator(POP2).start();
                    }
                    old[0] = face;
                    old[1] = chip;
                    old[2] = named;
                } else {
                    kept.put(t, new Object[]{face, chip, named});
                    if (drawnActive != null) {
                        // a new tab grows into the strip
                        chip.setAlpha(0f);
                        chip.setScaleX(0.7f);
                        chip.setScaleY(0.7f);
                        chip.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                                .setInterpolator(POP14).start();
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), dp(26));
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
        session.setBackground(Ui.round(anon ? 0xFFB48EAD : 0, dp(13)));
        session.setContentDescription(anon ? "back to normal tabs" : "go to incognito tabs");
        session.addView(new Icons(act, anon ? Icons.MASK : Icons.GLOBE, anon ? 0xFF161017 : Ui.DIM),
                new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
    }

    private View makePlus() {
        FrameLayout p = new FrameLayout(act);
        // the x turned becomes a plus, in the same thin stroke as the rest
        Icons cross = new Icons(act, Icons.CLOSE, Ui.HONEY);
        cross.setRotation(45f);
        p.addView(cross, new FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER));
        p.setContentDescription("new tab");
        p.setOnClickListener(v -> act.newTabHere());
        Ui.press(p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(28));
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
        b.addView(new Icons(act, Icons.BROOM, Ui.DIM), new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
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

    private View chip(Tab tab, boolean current, String lbl, String hostRaw, boolean named, int look) {
        View chip = face(act, look, current, lbl, Tab.noWww(hostRaw), tab.incognito, tab.loading, named);
        chip.setOnClickListener(v -> {
            if (tab != act.current()) {
                afterFrame(() -> act.pickTab(tab));
            } else {
                // already open: no names, only its own, all of them
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                names(act, (names(act) + 1) % 3);
                refresh();
            }
        });
        // no close button: holding (or flicking up) closes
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

    /** Which tabs show their name: 0 none, 1 only the open one, 2 all of them. */
    static int names(Context c) {
        return Math.max(0, Math.min(2, Store.num(c, "tabname_mode", Store.flag(c, "tabname_open", false) ? 1 : 0)));
    }

    static void names(Context c, int mode) {
        Store.setNum(c, "tabname_mode", mode);
    }

    /** The name slides out from behind the icon. */
    private void unroll(View chip, int from) {
        if (!Motion.moving()) {
            return;
        }
        chip.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(dp(28), MeasureSpec.EXACTLY));
        int full = chip.getMeasuredWidth();
        ViewGroup.LayoutParams lp = chip.getLayoutParams();
        View name = ((FrameLayout) chip).getChildAt(((FrameLayout) chip).getChildCount() - 1);
        lp.width = from;
        final int slide = dp(10);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(260);
        a.setInterpolator(UNROLL_EASE);
        a.addUpdateListener(v -> {
            float k = (float) v.getAnimatedValue();
            lp.width = k >= 1f ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(from + (full - from) * k);
            name.setAlpha(k * k);
            name.setTranslationX(-slide * (1f - k));
            chip.requestLayout();
        });
        a.start();
    }

    /** How a tab looks, with nothing that answers to touch: the strip and the samples of the picker use it. */
    static View face(Context c, int look, boolean current, String lbl, String host, boolean incognito, boolean loading, boolean named) {
        float u = c.getResources().getDisplayMetrics().density;
        FrameLayout chip = new FrameLayout(c);
        chip.setContentDescription(lbl);
        chip.setSelected(current);
        chip.setBackground(new TabArt(c, look, current, named));
        int size = Math.round(TabArt.icon(look, current) * u);
        // with a name, the icon keeps its place at the start
        int zone = Math.round(TabArt.wide(look) * u);
        View mark;
        if (incognito || host.isEmpty()) {
            mark = new Icons(c, incognito ? Icons.MASK : Icons.HOME, Ui.TEXT);
        } else {
            ImageView fav = new ImageView(c);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Favicons.into(c, host, fav, () -> {
                // a black drawing with no background would vanish on a dark bar
                android.graphics.Bitmap b = Favicons.peek(host);
                if (!Ui.light() && b != null && Planet.darkGlyph(b)) {
                    fav.setColorFilter(Ui.TEXT, android.graphics.PorterDuff.Mode.SRC_IN);
                }
            });
            Ui.clip(fav, Math.round(4 * u));
            mark = fav;
        }
        // the others step back; the current one is the only one in full light
        mark.setAlpha(current ? 1f : 0.55f);
        chip.addView(mark, spot(size, zone, named));
        if (loading) {
            int ring = Math.round(22 * u);
            chip.addView(new Ring(c, incognito ? Ui.PINK : Ui.HONEY), spot(ring, zone, named));
        }
        if (named) {
            TextView name = new TextView(c);
            name.setText(lbl);
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            name.setTextColor(current ? Ui.TEXT : Ui.a(Ui.TEXT, 0xA0));
            name.setTypeface(look == TabArt.SIGHT ? android.graphics.Typeface.MONOSPACE : Ui.medium());
            name.setSingleLine(true);
            name.setIncludeFontPadding(false);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setMaxWidth(Math.round((current ? 130 : 88) * u));
            FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
            np.leftMargin = zone + Math.round(2 * u);
            np.rightMargin = Math.round(10 * u);
            chip.addView(name, np);
        }
        chip.setLayoutParams(new LinearLayout.LayoutParams(named ? ViewGroup.LayoutParams.WRAP_CONTENT : zone, ViewGroup.LayoutParams.MATCH_PARENT));
        return chip;
    }

    private static FrameLayout.LayoutParams spot(int size, int zone, boolean named) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, named ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
        lp.leftMargin = named ? (zone - size) / 2 : 0;
        return lp;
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
