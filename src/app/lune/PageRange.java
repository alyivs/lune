package app.lune;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Scroller;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Sheet that picks from which page to which page to join: by spinning the wheels, dragging the rail, by shortcut or by typing. */
final class PageRange {
    interface Pick {
        void picked(int from, int to);
    }

    /** Ceiling when the site does not say how many pages it has. */
    private static final int BLIND = 99999;
    private final Context context;
    /** Known pages, and how far one can ask. */
    private final int pages;
    private final int max;
    private final int per;
    private final int posts;
    private final Wheel fromWheel;
    private final Wheel toWheel;
    private final Slider slider;
    private final TextView goPages;
    private final TextView goItems;
    private final View goImages;
    /** Each shortcut and the range it picks. */
    private final Map<TextView, int[]> quick = new LinkedHashMap<>();
    private int from;
    private int to;

    /** more: there may be pages beyond pages; per and posts: 0 when it is not known. */
    PageRange(Context context, int pages, boolean more, int now, int start, int end, int per, int posts, Pick pick) {
        this.context = context;
        this.pages = pages;
        this.per = per;
        this.posts = posts;
        max = more ? BLIND : pages;
        Dialog dialog = BrowserSheets.dockDialog(context);
        LinearLayout root = BrowserSheets.dockContainer(context);
        root.setPadding(dp(16), 0, dp(16), dp(18));
        // Without this, closing the typing would move focus to the other number.
        root.setFocusableInTouchMode(true);

        FrameLayout grip = new FrameLayout(context);
        View handle = new View(context);
        handle.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x59), 0, 0, dp(2)));
        grip.addView(handle, new FrameLayout.LayoutParams(dp(38), dp(4), Gravity.CENTER));
        root.addView(grip, wide(dp(30), 0));
        BrowserSheets.dragToClose(grip, root, dialog::dismiss);

        // A single band crosses both wheels: it is what shows the range.
        FrameLayout wheels = new FrameLayout(context);
        View band = new View(context);
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Palette.alpha(Palette.accent, 0x33), Palette.alpha(Palette.glow, 0x33)});
        glass.setCornerRadius(dp(26));
        glass.setStroke(Math.max(1, dp(1)), Palette.alpha(Palette.text, 0x29));
        band.setBackground(glass);
        wheels.addView(band, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(Wheel.ROW), Gravity.CENTER));
        LinearLayout pair = new LinearLayout(context);
        fromWheel = new Wheel("From page", -1);
        toWheel = new Wheel("To page", 1);
        pair.addView(fromWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        pair.addView(toWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        wheels.addView(pair, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wheels.addView(new BrowserIcon(context, BrowserIcon.FORWARD, Palette.alpha(Palette.text, 0x8C)), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        root.addView(wheels, wide(dp(Wheel.ROW * 3), 0));

        slider = new Slider();
        root.addView(slider, wide(dp(48), dp(4)));
        slider.setVisibility(pages > 1 ? View.VISIBLE : View.GONE);

        LinearLayout row = new LinearLayout(context);
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        row.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x12), 0, 0, dp(22)));
        shortcut(row, "∞", "All pages", 1, pages);
        shortcut(row, "•", "Only the open page", now, now);
        if (now > 1 && now < pages) {
            shortcut(row, "• →", "From the open page to the end", now, pages);
        }
        for (int n : new int[]{10, 50, 100}) {
            if (now + n - 1 < max) {
                shortcut(row, "+" + n, n + " pages from the open one", now, now + n - 1);
            }
        }
        root.addView(row, wide(dp(44), dp(6)));

        LinearLayout go = new LinearLayout(context);
        go.setGravity(Gravity.CENTER);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Palette.accent, Palette.glow});
        fill.setCornerRadius(dp(28));
        go.setBackground(Palette.ripple(fill, 0x44FFFFFF));
        int ink = Palette.contrastingText(Palette.accent);
        go.addView(new BrowserIcon(context, BrowserIcon.LAYERS, ink), new LinearLayout.LayoutParams(dp(28), dp(28)));
        goPages = BrowserSheets.label(context, "", 18, ink, true);
        goPages.setFontFeatureSettings("tnum");
        goPages.setPadding(dp(6), 0, 0, 0);
        go.addView(goPages);
        goImages = new BrowserIcon(context, BrowserIcon.IMAGES, Palette.alpha(ink, 0xB3));
        LinearLayout.LayoutParams imagesLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        imagesLp.leftMargin = dp(20);
        go.addView(goImages, imagesLp);
        goItems = BrowserSheets.label(context, "", 16, Palette.alpha(ink, 0xB3), false);
        goItems.setFontFeatureSettings("tnum");
        goItems.setPadding(dp(5), 0, 0, 0);
        go.addView(goItems);
        go.setOnClickListener(v -> {
            // Closing the typing accepts what was written.
            fromWheel.close();
            toWheel.close();
            dialog.dismiss();
            pick.picked(from, to);
        });
        Palette.springy(go);
        root.addView(go, wide(dp(56), dp(14)));

        set(start, Math.max(start, end), null);
        BrowserSheets.presentDock(dialog, root, 0x73);
        if (dialog.getWindow() != null) {
            // The sheet rises with the keyboard, which only opens when tapping a number.
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
    }

    private LinearLayout.LayoutParams wide(int height, int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        lp.topMargin = topMargin;
        return lp;
    }

    private void shortcut(LinearLayout row, String symbol, String name, int a, int b) {
        TextView c = BrowserSheets.label(context, symbol, 15, Palette.text, true);
        c.setGravity(Gravity.CENTER);
        c.setSingleLine(true);
        c.setContentDescription(name);
        c.setTooltipText(name);
        c.setOnClickListener(v -> {
            fromWheel.close();
            toWheel.close();
            set(a, b, null);
        });
        Palette.springy(c);
        quick.put(c, new int[]{a, b});
        row.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }

    private int clamp(int n) {
        return Math.max(1, Math.min(max, n));
    }

    /** source: the piece being held, which is already in place and should not be moved. */
    private void set(int a, int b, View source) {
        from = clamp(a);
        to = clamp(b);
        if (source != fromWheel) {
            fromWheel.go(from, source == null);
        }
        if (source != toWheel) {
            toWheel.go(to, source == null);
        }
        slider.invalidate();
        for (Map.Entry<TextView, int[]> e : quick.entrySet()) {
            boolean on = e.getValue()[0] == from && e.getValue()[1] == to;
            if (e.getKey().isSelected() != on || e.getKey().getBackground() == null) {
                e.getKey().setSelected(on);
                e.getKey().setTextColor(on ? Palette.contrastingText(Palette.accent) : Palette.alpha(Palette.text, 0xCC));
                e.getKey().setBackground(Palette.ripple(Palette.roundRect(on ? Palette.accent : 0x00FFFFFF, 0, 0, dp(18)), Palette.alpha(Palette.text, 0x33)));
            }
        }
        int count = to - from + 1;
        long items = (long) count * per;
        if (posts > 0) {
            items = Math.max(0, Math.min(items, posts - (long) (from - 1) * per));
        }
        goPages.setText(grouped(count));
        goItems.setText(grouped(items));
        goItems.setVisibility(items > 0 ? View.VISIBLE : View.GONE);
        goImages.setVisibility(items > 0 ? View.VISIBLE : View.GONE);
    }

    private static String grouped(long n) {
        String s = Long.toString(n);
        int len = s.length();
        if (len <= 3) {
            return s;
        }
        StringBuilder b = new StringBuilder(len + len / 3);
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                b.append('.');
            }
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    private int dp(int v) {
        return Palette.dp(context, v);
    }

    /** Hand-drawn number wheel: can hold thousands of them without creating a widget for each. Tapping the middle one types. */
    private final class Wheel extends FrameLayout {
        static final int ROW = 52;
        /** -1 the start of the range, 1 the end. */
        private final int side;
        private final int row = dp(ROW);
        private final int slop = ViewConfiguration.get(PageRange.this.context).getScaledTouchSlop();
        private final int minFling = ViewConfiguration.get(PageRange.this.context).getScaledMinimumFlingVelocity();
        private final float full = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 28, getResources().getDisplayMetrics());
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Scroller scroller = new Scroller(PageRange.this.context);
        private final EditText field = new EditText(PageRange.this.context);
        private VelocityTracker speed;
        /** Number in the middle of the wheel; between two, while it spins. */
        private float at = 1f;
        private int value = 1;
        private float downY;
        private float lastY;
        private boolean dragging;
        private boolean spinning;
        /** The scroll in progress came from the finger, and not from a shortcut. */
        private boolean mine;

        Wheel(String name, int side) {
            super(PageRange.this.context);
            this.side = side;
            setWillNotDraw(false);
            setContentDescription(name);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setFontFeatureSettings("tnum");
            field.setInputType(InputType.TYPE_CLASS_NUMBER);
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
            field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            field.setBackground(null);
            field.setPadding(0, 0, 0, 0);
            field.setGravity(Gravity.CENTER);
            field.setTextColor(Palette.text);
            field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
            field.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            field.setSelectAllOnFocus(true);
            field.setContentDescription(name);
            field.setVisibility(GONE);
            field.setOnEditorActionListener((v, action, event) -> {
                close();
                return true;
            });
            field.setOnFocusChangeListener((v, on) -> {
                if (!on) {
                    close();
                }
            });
            addView(field, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, row, Gravity.CENTER));
        }

        private void type() {
            (side < 0 ? toWheel : fromWheel).close();
            field.setText(String.valueOf(value));
            field.setVisibility(VISIBLE);
            field.requestFocus();
            field.selectAll();
            invalidate();
            PageRange.this.context.getSystemService(InputMethodManager.class).showSoftInput(field, 0);
        }

        /** Accepts what was typed and goes back to being a wheel. */
        void close() {
            if (field.getVisibility() != VISIBLE) {
                return;
            }
            String text = field.getText().toString();
            PageRange.this.context.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            // Hidden before dropping focus, which would call this again.
            field.setVisibility(GONE);
            if (!text.isEmpty()) {
                // Typed digits can overflow int (or pasted text can hold a letter): neither may crash the sheet.
                boolean digits = true;
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if (ch < '0' || ch > '9') {
                        digits = false;
                        break;
                    }
                }
                if (digits) {
                    int n;
                    try {
                        n = clamp(Integer.parseInt(text));
                    } catch (NumberFormatException e) {
                        n = clamp(Integer.MAX_VALUE);
                    }
                    go(n, false);
                    push();
                }
            }
            invalidate();
        }

        /** The number that moves pushes the other, instead of passing through it. */
        private void push() {
            set(side < 0 ? value : Math.min(from, value), side < 0 ? Math.max(to, value) : value, this);
        }

        /** Spins to the number without telling anyone. */
        void go(int n, boolean smooth) {
            if (n == value && (speed != null || (spinning && mine))) {
                // Held or still spinning on its own: both can move at the same time.
                return;
            }
            mine = false;
            scroller.forceFinished(true);
            value = n;
            if (smooth && isLaidOut() && Math.abs(at - n) > 0.01f) {
                // From far away, only the last turns.
                at = Math.max(n - 6, Math.min(n + 6, at));
                scroller.startScroll(0, Math.round(at * row), 0, n * row - Math.round(at * row), 320);
                spinning = true;
            } else {
                at = n;
                spinning = false;
            }
            invalidate();
        }

        private void turned() {
            int n = clamp(Math.round(at));
            if (n != value) {
                value = n;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                push();
            }
        }

        @Override
        public void computeScroll() {
            if (!spinning) {
                return;
            }
            if (scroller.computeScrollOffset()) {
                at = scroller.getCurrY() / (float) row;
            } else {
                spinning = false;
                at = mine ? clamp(Math.round(at)) : value;
            }
            if (mine) {
                turned();
            }
            postInvalidateOnAnimation();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            return field.getVisibility() != VISIBLE;
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                fromWheel.close();
                toWheel.close();
                getParent().requestDisallowInterceptTouchEvent(true);
                // Stopping a spinning wheel does not count as a tap.
                dragging = spinning && mine;
                scroller.forceFinished(true);
                spinning = false;
                downY = lastY = ev.getY();
                speed = VelocityTracker.obtain();
                speed.addMovement(ev);
                return true;
            }
            if (speed == null) {
                return false;
            }
            speed.addMovement(ev);
            if (action == MotionEvent.ACTION_MOVE) {
                if (!dragging && Math.abs(ev.getY() - downY) > slop) {
                    dragging = true;
                    lastY = ev.getY();
                }
                if (dragging) {
                    at = Math.max(1f, Math.min(max, at + (lastY - ev.getY()) / row));
                    lastY = ev.getY();
                    turned();
                    invalidate();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                int y = Math.round(at * row);
                int target = Math.round(at) * row;
                int time = 180;
                mine = true;
                if (dragging && action == MotionEvent.ACTION_UP) {
                    speed.computeCurrentVelocity(1000);
                    int v = -Math.round(speed.getYVelocity());
                    if (Math.abs(v) > minFling) {
                        // Release it spinning and it stops right on top of a number.
                        scroller.fling(0, y, 0, v, 0, 0, row, max * row);
                        scroller.setFinalY(Math.round(scroller.getFinalY() / (float) row) * row);
                        time = 0;
                    }
                } else if (!dragging && action == MotionEvent.ACTION_UP) {
                    float off = ev.getY() - getHeight() / 2f;
                    if (Math.abs(off) <= row / 2f) {
                        speed.recycle();
                        speed = null;
                        at = value;
                        type();
                        return true;
                    }
                    target = clamp(Math.round(at) + (off > 0 ? 1 : -1)) * row;
                }
                if (time > 0) {
                    scroller.startScroll(0, y, 0, target - y, time);
                }
                spinning = true;
                dragging = false;
                speed.recycle();
                speed = null;
                postInvalidateOnAnimation();
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float middle = getHeight() / 2f;
            int near = Math.round(at);
            for (int n = Math.max(1, near - 2); n <= Math.min(max, near + 2); n++) {
                if (n == near && field.getVisibility() == VISIBLE) {
                    continue;
                }
                float off = n - at;
                float far = Math.min(1f, Math.abs(off));
                paint.setTextSize(full * (1f - 0.36f * far));
                paint.setColor(Palette.alpha(Palette.text, Math.round(0xFF * Math.max(0f, 1f - 0.68f * far - 0.5f * Math.max(0f, Math.abs(off) - 1f)))));
                canvas.drawText(grouped(n), getWidth() / 2f, middle + off * row * 0.94f - (paint.ascent() + paint.descent()) / 2f, paint);
            }
        }
    }

    /** Rail with two little balls. */
    private final class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int pad = dp(16);
        /** The ball being held: 0 none, -1 the start one, 1 the end one, 2 both together, not knowing which yet. */
        private int held;
        private float downX;

        Slider() {
            super(PageRange.this.context);
        }

        private float x(int page) {
            return pad + (getWidth() - 2f * pad) * (Math.min(page, pages) - 1) / Math.max(1, pages - 1);
        }

        private int page(float x) {
            float part = Math.max(0f, Math.min(1f, (x - pad) / Math.max(1f, getWidth() - 2f * pad)));
            return 1 + Math.round(part * (pages - 1));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            paint.setShader(null);
            shader = new LinearGradient(pad, 0, w - pad, 0, Palette.accent, Palette.glow, Shader.TileMode.CLAMP);
        }

        private Shader shader;
        private final float[] ends = new float[2];

        @Override
        protected void onDraw(Canvas canvas) {
            float y = getHeight() / 2f;
            ends[0] = x(Math.min(from, to));
            ends[1] = x(Math.max(from, to));
            float a = ends[0];
            float b = ends[1];
            float half = dp(2);
            paint.setShader(null);
            paint.setColor(Palette.alpha(Palette.text, 0x2B));
            canvas.drawRoundRect(pad, y - half, getWidth() - pad, y + half, half, half, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setShader(shader);
            canvas.drawRoundRect(a, y - half, b, y + half, half, half, paint);
            for (float at : ends) {
                paint.setShader(shader);
                paint.setAlpha(held == 0 ? 0x40 : 0x70);
                canvas.drawCircle(at, y, dp(held == 0 ? 13 : 16), paint);
                paint.setAlpha(0xFF);
                paint.setShader(null);
                canvas.drawCircle(at, y, dp(8), paint);
            }
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            float x = ev.getX();
            if (action == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                fromWheel.close();
                toWheel.close();
                if (from > to) {
                    set(to, from, this);
                }
                downX = x;
                float a = Math.abs(x - x(from));
                float b = Math.abs(x - x(to));
                // With both in the same place, the finger's direction decides.
                held = Math.abs(x(from) - x(to)) < dp(6) && Math.min(a, b) < dp(24) ? 2 : a < b || (a == b && x < x(from)) ? -1 : 1;
                if (held != 2 && Math.min(a, b) > dp(24)) {
                    drag(x);
                }
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && held != 0) {
                if (held == 2) {
                    if (Math.abs(x - downX) < dp(4)) {
                        return true;
                    }
                    held = x < downX ? -1 : 1;
                }
                drag(x);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                held = 0;
                invalidate();
            }
            return true;
        }

        private void drag(float x) {
            int n = page(x);
            int a = held < 0 ? Math.min(n, to) : from;
            int b = held < 0 ? to : Math.max(n, from);
            if (a != from || b != to) {
                set(a, b, this);
                if (pages <= 60) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        }
    }
}
