package app.lune;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One open tab, as a card (the page as it was left, the site's planet resting on its lower edge and the name) or as a line of the list.
 * The current one has a ring of light. Sliding it to the side or holding it closes the tab.
 */
final class TabCard extends FrameLayout {
    /** What goes under the page: half of the planet and the name. */
    static final int FOOT = 50;

    /** Height of a line of the list. */
    static final int LINE = 66;

    private final Runnable close;
    private final float slop;
    private float downX, downY;
    private boolean sliding, leaving;
    private VelocityTracker speed;

    /** pageHeight 0: a line of the list. */
    TabCard(Context c, Tab t, boolean current, int width, int pageHeight, Runnable select, Runnable close) {
        super(c);
        this.close = close;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClipChildren(false);
        String host = t.url.startsWith("http") ? Tab.noWww(t.pageHost()) : "";
        String name = !host.isEmpty() ? t.title.isEmpty() ? host : t.title : t.incognito ? "Incognito" : "Home";
        setContentDescription(name);
        setSelected(current);
        setOnClickListener(v -> select.run());
        setOnLongClickListener(v -> {
            leave(0);
            return true;
        });
        Ui.press(this);
        if (pageHeight == 0) {
            line(c, t, current, host, name);
            return;
        }
        int round = Ui.dp(c, 18);

        FrameLayout page = new FrameLayout(c);
        page.setBackgroundColor(MoonSky.mix(MoonSky.ground(), Ui.HONEY, 0.12f));
        Ui.clip(page, round);
        if (t.snap != null) {
            ImageView shot = new ImageView(c);
            shot.setImageBitmap(t.snap);
            shot.setScaleType(ImageView.ScaleType.MATRIX);
            float zoom = Math.max(width / (float) t.snap.getWidth(), pageHeight / (float) t.snap.getHeight());
            Matrix m = new Matrix();
            m.setScale(zoom, zoom);
            m.postTranslate((width - t.snap.getWidth() * zoom) / 2f, 0);
            shot.setImageMatrix(m);
            page.addView(shot, new LayoutParams(-1, -1));
        } else {
            // not opened yet since the app started: a small sky in place of the page
            MoonSky sky = new MoonSky(c, false);
            page.addView(sky, new LayoutParams(-1, -1));
        }
        GradientDrawable ring = Ui.round(0, round);
        ring.setStroke(Ui.dp(c, current ? 2 : 1), current ? Ui.HONEY : Ui.a(Ui.TEXT, 0x1E));
        page.setForeground(ring);
        addView(page, new LayoutParams(width, pageHeight));

        if (!host.isEmpty()) {
            Planet planet = new Planet(c, 15);
            planet.set(t.favicon(), host.substring(0, 1).toUpperCase(java.util.Locale.ROOT), Palette.tileColor(host));
            LayoutParams lp = new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = pageHeight - Ui.dp(c, 24);
            addView(planet, lp);
        }

        TextView title = Ui.label(c, name, 13, current ? Ui.TEXT : Ui.DIM);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tp = new LayoutParams(-1, -2);
        tp.topMargin = pageHeight + Ui.dp(c, host.isEmpty() ? 8 : 20);
        tp.leftMargin = tp.rightMargin = Ui.dp(c, 4);
        addView(title, tp);

        // the disc is small, the touch around it is not
        FrameLayout x = new FrameLayout(c);
        View disc = new View(c);
        disc.setBackground(Ui.round(0x99000000, Ui.dp(c, 12)));
        x.addView(disc, new LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24), Gravity.CENTER));
        x.addView(new Icons(c, Icons.CLOSE, 0xFFFFFFFF), new LayoutParams(Ui.dp(c, 10), Ui.dp(c, 10), Gravity.CENTER));
        x.setContentDescription("Close tab");
        Ui.press(x);
        addView(x, new LayoutParams(Ui.dp(c, 38), Ui.dp(c, 38), Gravity.TOP | Gravity.END));
        x.setOnClickListener(v -> leave(0));
    }

    private void line(Context c, Tab t, boolean current, String host, String name) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        if (current) {
            GradientDrawable lit = Ui.round(Ui.a(Ui.HONEY, 0x24), Ui.dp(c, 20));
            lit.setStroke(Ui.dp(c, 1), Ui.a(Ui.HONEY, 0xB0));
            row.setBackground(lit);
        }
        int side = Ui.dp(c, 52);
        if (host.isEmpty()) {
            BrowserIcon mark = new BrowserIcon(c, t.incognito ? BrowserIcon.INCOGNITO : BrowserIcon.HOME, Ui.HONEY);
            mark.setThin();
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28));
            mp.leftMargin = mp.rightMargin = Ui.dp(c, 12);
            row.addView(mark, mp);
        } else {
            Planet planet = new Planet(c, 18);
            planet.set(t.favicon(), host.substring(0, 1).toUpperCase(java.util.Locale.ROOT), Palette.tileColor(host));
            row.addView(planet, new LinearLayout.LayoutParams(side, side));
        }
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.label(c, name, 15, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(title);
        if (!host.isEmpty() && !host.equals(name)) {
            TextView site = Ui.label(c, host, 12, Ui.DIM);
            site.setGravity(Gravity.START);
            site.setSingleLine(true);
            words.addView(site);
        }
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
        wp.leftMargin = wp.rightMargin = Ui.dp(c, 8);
        row.addView(words, wp);
        FrameLayout x = new FrameLayout(c);
        x.addView(new Icons(c, Icons.CLOSE, Ui.DIM), new LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12), Gravity.CENTER));
        x.setContentDescription("Close tab");
        x.setOnClickListener(v -> leave(0));
        Ui.press(x);
        row.addView(x, new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)));
        LayoutParams lp = new LayoutParams(-1, -1);
        lp.bottomMargin = Ui.dp(c, 6);
        addView(row, lp);
    }

    /** Goes away and closes: to a side (-1, 1), or shrinking in place (0). */
    private void leave(int side) {
        if (leaving) {
            return;
        }
        leaving = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (!Motion.moving()) {
            close.run();
            return;
        }
        animate().cancel();
        animate().alpha(0f).setStartDelay(0).setDuration(170).withEndAction(close);
        if (side == 0) {
            animate().scaleX(0.7f).scaleY(0.7f);
        } else {
            animate().translationX(side * getWidth() * 1.2f);
        }
        animate().start();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getRawX();
            downY = e.getRawY();
            sliding = false;
        }
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && slides(e);
    }

    private boolean slides(MotionEvent e) {
        float dx = Math.abs(e.getRawX() - downX);
        if (!sliding && !leaving && dx > slop && dx > Math.abs(e.getRawY() - downY) * 1.2f) {
            sliding = true;
            downX = e.getRawX();
            animate().cancel();
            cancelLongPress();
            setPressed(false);
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return sliding;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (speed == null) {
            speed = VelocityTracker.obtain();
        }
        // measured on the screen: the card itself is moving
        MotionEvent still = MotionEvent.obtain(e);
        still.setLocation(e.getRawX(), e.getRawY());
        speed.addMovement(still);
        still.recycle();
        int action = e.getActionMasked();
        boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        if (!leaving && (action == MotionEvent.ACTION_MOVE && slides(e) || end && sliding)) {
            float dx = e.getRawX() - downX;
            if (!end) {
                setTranslationX(dx);
                setAlpha(1f - 0.6f * Math.min(1f, Math.abs(dx) / getWidth()));
                return true;
            }
            speed.computeCurrentVelocity(1000);
            float v = speed.getXVelocity();
            boolean thrown = Math.abs(v) > 900 * getResources().getDisplayMetrics().density && v * dx > 0;
            speed.recycle();
            speed = null;
            sliding = false;
            if (action == MotionEvent.ACTION_UP && (thrown || Math.abs(dx) > Math.min(getWidth() * 0.45f, Ui.dp(getContext(), 130)))) {
                leave(dx > 0 ? 1 : -1);
            } else {
                animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(200).start();
            }
            // the tap doesn't count
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        if (end && speed != null) {
            speed.recycle();
            speed = null;
        }
        return super.onTouchEvent(e);
    }
}
