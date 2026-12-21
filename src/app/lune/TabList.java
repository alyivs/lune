package app.lune;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Tab list in a glass sheet: one row per tab, with the thumbnail (the photo for that tab) in a rounded
 * square, the site icon in its corner, the title and the address. Dragging the row sideways closes the tab.
 */
final class TabList extends LinearLayout {
    private static final int ROW_DP = 74;
    private static final int MAX_ROWS = 4;

    private final MainActivity act;
    private final ScrollView scroll;
    private final LinearLayout rows;
    private final LinearLayout sessions;
    private String drawn = "";
    /** Rows already built per tab ({face, View}): only recreates the one whose title/state changed. */
    private final java.util.IdentityHashMap<Tab, Object[]> kept = new java.util.IdentityHashMap<>();
    /** Reused row list and signature: they used to be allocated on every update. */
    private final java.util.ArrayList<View> want = new java.util.ArrayList<>();
    /** Label/host read in the signature pass, handed to row() so a rebuilt row does not read them again. */
    private final java.util.ArrayList<String> lbls = new java.util.ArrayList<>();
    private final java.util.ArrayList<String> hosts = new java.util.ArrayList<>();
    private final StringBuilder sigBuf = new StringBuilder();
    private boolean sessionsBuilt;
    private boolean sessionsAnon;
    private View updateBtn;
    /** Last row that received the focus scroll: avoids animating again on every title change. */
    private View focusedRow;
    private static final android.view.animation.Interpolator BACK_SPRING = new android.view.animation.OvershootInterpolator(1.6f);

    TabList(MainActivity act) {
        super(act);
        this.act = act;
        setOrientation(VERTICAL);
        // no panel: the tabs float directly over the dimmed page, like the images in Pinterest's download menu
        setClipChildren(false);
        setClipToPadding(false);
        // a tiny + in the corner, just to have one (the number in the bar also opens a new tab)
        // header: the session switch on the left (always at hand) and the + on the right
        FrameLayout head = new FrameLayout(act);
        sessions = new LinearLayout(act);
        sessions.setBackground(Ui.round(0x88000000, dp(16)));
        sessions.setPadding(dp(2), dp(2), dp(2), dp(2));
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, dp(26), Gravity.CENTER_VERTICAL | Gravity.START);
        sl.leftMargin = dp(14);
        head.addView(sessions, sl);
        TextView plus = Ui.label(act, "+", 18, 0xFFFFFFFF);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(Ui.round(0x55000000, dp(15)));
        plus.setContentDescription("new tab");
        plus.setOnClickListener(v -> act.newTabHere());
        Ui.press(plus);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER_VERTICAL | Gravity.END);
        pl.rightMargin = dp(18);
        head.addView(plus, pl);
        addView(head, new LayoutParams(-1, dp(34)));
        UpdateCheck.addListener(() -> {
            if (updateBtn != null) {
                updateBtn.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
            }
        });
        scroll = new ScrollView(act);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        rows = new LinearLayout(act);
        rows.setOrientation(VERTICAL);
        rows.setClipChildren(false);
        rows.setPadding(dp(14), dp(10), dp(14), dp(6));
        // a tap on the empty space between tabs closes the list
        rows.setOnClickListener(v -> act.tabPopDone());
        scroll.addView(rows);
        addView(scroll, new LayoutParams(-1, -2));
    }

    private int dp(int v) {
        return Ui.dp(act, v);
    }

    void refresh() {
        List<Tab> tabs = act.tabList();
        Tab active = act.current();
        StringBuilder sig = sigBuf;
        sig.setLength(0);
        lbls.clear();
        hosts.clear();
        sig.append(act.normalCount()).append('/').append(act.anonCount()).append('|');
        for (Tab t : tabs) {
            String lbl = label(t);
            String host = t.url.startsWith("http") ? t.pageHost() : "";
            boolean cur = t == active;
            sig.append(cur ? '*' : '-').append(lbl).append(host)
                    .append(t.loading ? 'L' : '.').append(t.incognito ? 'i' : 'n').append(t.photo).append('|');
            lbls.add(lbl);
            hosts.add(host);
        }
        if (Tab.sigEq(sig, drawn)) {
            return;
        }
        drawn = sig.toString();
        fillSessions();
        java.util.Iterator<Tab> it = kept.keySet().iterator();
        while (it.hasNext()) {
            if (!tabs.contains(it.next())) {
                it.remove();
            }
        }
        want.clear();
        View activeRow = null;
        int at = 0;
        for (Tab tab : tabs) {
            // The row face is only built now that the signature is known to have changed.
            String face = rowFace(lbls.get(at), hosts.get(at), tab, tab == active);
            String lbl = lbls.get(at);
            String host = hosts.get(at);
            at++;
            boolean cur = tab == active;
            Object[] old = kept.get(tab);
            View r;
            if (old != null && face.equals(old[0]) && old[1] instanceof View) {
                r = (View) old[1];
            } else {
                r = row(tab, cur, lbl, host);
                if (old != null) {
                    old[0] = face;
                    old[1] = r;
                } else {
                    kept.put(tab, new Object[]{face, r});
                }
            }
            want.add(r);
            if (cur) {
                activeRow = r;
            }
        }
        boolean same = rows.getChildCount() == want.size();
        if (same) {
            for (int i = 0; i < want.size(); i++) {
                if (rows.getChildAt(i) != want.get(i)) {
                    same = false;
                    break;
                }
            }
        }
        if (!same) {
            if (rows.getChildCount() == want.size()) {
                // Same number of rows: replaces only the changed row, without resetting the scroll or reattaching the rest.
                for (int i = 0; i < want.size(); i++) {
                    if (rows.getChildAt(i) != want.get(i)) {
                        rows.removeViewAt(i);
                        rows.addView(want.get(i), i);
                    }
                }
            } else {
                rows.removeAllViews();
                for (View r : want) {
                    rows.addView(r);
                }
            }
        }
        int visible = Math.min(MAX_ROWS, Math.max(1, tabs.size()));
        int height = dp(16) + visible * dp(ROW_DP + 10);
        ViewGroup.LayoutParams lp = scroll.getLayoutParams();
        if (lp.height != height) {
            lp.height = height;
            scroll.setLayoutParams(lp);
        }
        final View focus = activeRow;
        if (focus != null && focus != focusedRow) {
            focusedRow = focus;
            scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, focus.getTop() - dp(6))));
        }
    }

    private String rowFace(String lbl, String host, Tab tab, boolean current) {
        return lbl + '\n' + Tab.noWww(host) + '\n' + (tab.loading ? '1' : '0') + (tab.incognito ? '1' : '0')
                + (current ? '1' : '0') + tab.photo;
    }

    /** A single button: shows the mode in use and toggles on each tap. */
    private void fillSessions() {
        boolean anon = act.current() != null && act.current().incognito;
        if (sessionsBuilt && sessionsAnon == anon) {
            return;
        }
        sessionsBuilt = true;
        sessionsAnon = anon;
        sessions.removeAllViews();
        FrameLayout v = new FrameLayout(act);
        v.setBackground(Ui.round(anon ? 0xFFB48EAD : 0x00000000, dp(11)));
        v.setContentDescription(anon ? "back to normal tabs" : "go to incognito tabs");
        v.addView(new Icons(act, anon ? Icons.MASK : Icons.GLOBE, anon ? 0xFF161017 : 0xFFFFFFFF),
                new FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER));
        v.setOnClickListener(x -> act.switchSession());
        Ui.press(v);
        sessions.addView(v, new LayoutParams(dp(24), dp(22)));
        FrameLayout ub = new FrameLayout(act);
        ub.setBackground(Ui.round(Ui.HONEY, dp(11)));
        ub.addView(new Icons(act, Icons.DOWNLOAD, Ui.BAR), new FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER));
        ub.setContentDescription("Download update");
        ub.setVisibility(UpdateCheck.available ? View.VISIBLE : View.GONE);
        ub.setOnClickListener(x -> UpdateCheck.download(act));
        Ui.press(ub);
        LayoutParams ulp2 = new LayoutParams(dp(22), dp(22));
        ulp2.leftMargin = dp(6);
        sessions.addView(ub, ulp2);
        updateBtn = ub;
    }

    /** One tab: a floating image card, like the images in the download menu. The current one lights up pink. */
    private View row(Tab tab, boolean current, String lbl, String hostRaw) {
        FrameLayout wrap = new FrameLayout(act);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, dp(ROW_DP));
        wl.bottomMargin = dp(10);
        wrap.setLayoutParams(wl);
        wrap.setClipChildren(false);

        // what appears behind when dragging
        FrameLayout del = new FrameLayout(act);
        del.setBackground(Ui.round(0xFFE5486A, dp(24)));
        del.setVisibility(View.GONE);
        TextView delText = Ui.label(act, "✕", 20, 0xFFFFFFFF);
        del.addView(delText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        ((FrameLayout.LayoutParams) delText.getLayoutParams()).leftMargin = dp(26);
        wrap.addView(del, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout card = new FrameLayout(act);
        card.setClipChildren(false);
        card.setElevation(dp(current ? 8 : 4));
        card.setAlpha(current ? 1f : 0.6f);
        card.setScaleX(current ? 1f : 0.97f);
        card.setScaleY(current ? 1f : 0.97f);

        // the photo, covering the card, with a dark veil that grows to the left (where the text goes)
        FrameLayout face = new FrameLayout(act);
        ImageView photo = new ImageView(act);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (tab.incognito) {
            photo.setBackgroundColor(Ui.a(Ui.PINK, 0x55));
        } else if (Ui.THUMBS.length == 0) {
            photo.setBackgroundColor(Ui.BAR);
        } else {
            photo.setImageResource(Ui.thumbAt(tab.photo));
        }
        face.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(act);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE6000000, 0x99000000, 0x14000000}));
        face.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        Ui.clip(face, dp(24));
        card.addView(face, new FrameLayout.LayoutParams(-1, -1));
        if (current) {
            View ring = new View(act);
            GradientDrawable rg = new GradientDrawable();
            rg.setCornerRadius(dp(24));
            rg.setStroke(dp(3), 0xFFFF9EC0);
            ring.setBackground(rg);
            card.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        }
        wrap.addView(card, new FrameLayout.LayoutParams(-1, -1));

        // site icon on the left, in a disc; title and address beside it
        LinearLayout in = new LinearLayout(act);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setPadding(dp(14), 0, dp(16), 0);
        String host = Tab.noWww(hostRaw);
        FrameLayout disc = new FrameLayout(act);
        if (tab.incognito) {
            disc.setBackground(Ui.round(0x99000000, dp(20)));
            disc.addView(new Icons(act, Icons.MASK, 0xFFFFFFFF), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        } else if (!host.isEmpty()) {
            disc.setBackground(Ui.round(0x66000000, dp(20)));
            ImageView fav = new ImageView(act);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            fav.setPadding(dp(6), dp(6), dp(6), dp(6));
            disc.addView(fav, new FrameLayout.LayoutParams(-1, -1));
            Favicons.into(act, host, fav, () -> fav.setBackground(act.tile(Favicons.peek(host))));
        } else {
            disc.setBackground(Ui.round(0x66000000, dp(20)));
            disc.addView(new Icons(act, Icons.HOME, Ui.HONEY), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        }
        in.addView(disc, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(VERTICAL);
        col.setPadding(dp(12), 0, dp(8), 0);
        TextView title = Ui.label(act, lbl, 16, 0xFFFFFFFF);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Ui.medium());
        title.setShadowLayer(dp(4), 0, dp(1), 0xCC000000);
        col.addView(title);
        if (!host.isEmpty()) {
            TextView s = Ui.label(act, host, 12, 0xB8FFFFFF);
            s.setGravity(Gravity.START);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            s.setPadding(0, dp(1), 0, 0);
            s.setShadowLayer(dp(4), 0, dp(1), 0xCC000000);
            col.addView(s);
        }
        in.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        if (tab.loading) {
            // loading: a glowing pink dot, no words
            TextView ld = Ui.label(act, "●", 12, 0xFFFF9EC0);
            ld.setShadowLayer(dp(6), 0, 0, 0xFFFF6F9F);
            in.addView(ld);
        }
        // a small x and a tap closes: besides the swipe, there's this button for those who prefer tapping
        FrameLayout x = new FrameLayout(act);
        x.setBackground(Ui.round(0x66000000, dp(14)));
        x.addView(new Icons(act, Icons.CLOSE, 0xDDFFFFFF), new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        x.setContentDescription("close tab");
        x.setOnClickListener(v -> dismiss(wrap, card, tab));
        Ui.press(x);
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(dp(30), dp(30));
        xl.leftMargin = dp(6);
        in.addView(x, xl);
        card.addView(in, new FrameLayout.LayoutParams(-1, -1));
        card.setTag(current);

        swipeToClose(wrap, card, del, delText, tab);
        return wrap;
    }

    /** Closes right away, with no exit animation. */
    private void dismiss(View wrap, View card, Tab tab) {
        wrap.setVisibility(View.GONE);
        act.close(tab);
    }

    /** Tap switches tab; dragging sideways closes: the row follows the finger and disappears if it passes halfway. */
    private void swipeToClose(View wrap, View row, View del, TextView delText, Tab tab) {
        final int slop = ViewConfiguration.get(act).getScaledTouchSlop();
        final float[] st = new float[2];
        final boolean[] drag = {false};
        final int[] side = {0};
        final VelocityTracker[] vt = {null};
        row.setOnTouchListener((v, e) -> {
            final boolean cur = Boolean.TRUE.equals(v.getTag());
            final float ba = cur ? 1f : 0.6f, bs = cur ? 1f : 0.97f;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    st[0] = e.getRawX();
                    st[1] = e.getRawY();
                    drag[0] = false;
                    side[0] = 0;
                    vt[0] = VelocityTracker.obtain();
                    vt[0].addMovement(e);
                    v.animate().cancel();
                    v.animate().scaleX(0.985f * bs).scaleY(0.985f * bs).setDuration(70).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (vt[0] != null) {
                        vt[0].addMovement(e);
                    }
                    float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                    if (!drag[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        drag[0] = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        scroll.requestDisallowInterceptTouchEvent(true);
                    }
                    if (drag[0]) {
                        v.setTranslationX(dx);
                        v.setAlpha(Math.max(0.3f, ba - Math.abs(dx) / (v.getWidth() * 1.1f)));
                        del.setVisibility(View.VISIBLE);
                        // Only the side changes the delete label's gravity and margins: avoids a relayout on every touch move.
                        int dir = dx > 0 ? 1 : -1;
                        if (side[0] != dir) {
                            side[0] = dir;
                            FrameLayout.LayoutParams dl = (FrameLayout.LayoutParams) delText.getLayoutParams();
                            dl.gravity = Gravity.CENTER_VERTICAL | (dx > 0 ? Gravity.START : Gravity.END);
                            dl.leftMargin = dx > 0 ? dp(22) : 0;
                            dl.rightMargin = dx > 0 ? 0 : dp(22);
                            delText.setLayoutParams(dl);
                        }
                        delText.setAlpha(Math.min(1f, Math.abs(dx) / dp(80)));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    v.animate().scaleX(bs).scaleY(bs).setDuration(120).start();
                    float dx = e.getRawX() - st[0];
                    float vx = 0;
                    if (vt[0] != null) {
                        vt[0].computeCurrentVelocity(1000);
                        vx = vt[0].getXVelocity();
                        vt[0].recycle();
                        vt[0] = null;
                    }
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (drag[0]) {
                        boolean gone = up && (Math.abs(dx) > v.getWidth() * 0.38f || (Math.abs(vx) > 1400f && Math.abs(dx) > dp(40)));
                        if (gone) {
                            float to = (dx > 0 ? 1 : -1) * v.getWidth();
                            v.animate().translationX(to).alpha(0f).setDuration(70).withEndAction(() -> {
                                wrap.setVisibility(View.GONE);
                                act.close(tab);
                            }).start();
                        } else {
                            v.animate().translationX(0).alpha(ba).setDuration(200)
                                    .setInterpolator(BACK_SPRING)
                                    .withEndAction(() -> del.setVisibility(View.GONE)).start();
                        }
                    } else if (up && Math.abs(dx) < slop && Math.abs(e.getRawY() - st[1]) < slop) {
                        v.performClick();
                        act.pickTab(tab);
                        act.tabPopDone();
                    }
                    return true;
                }
                default:
                    return true;
            }
        });
    }

    private String label(Tab t) {
        boolean home = t.isHome();
        if (t.incognito && home) {
            return "incognito tab";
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
}
