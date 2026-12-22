package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Symbols side by side; only the open tab says its name. The word opens and closes along with the finger while the pages are dragged. */
final class WordTabs extends LinearLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final BrowserIcon[] symbols;
    private final TextView[] names;
    private final int[] full;
    private float at;
    private boolean placed;
    private final java.util.function.IntConsumer open;
    private float downX;
    private float downY;
    private boolean sliding;
    private int want;

    WordTabs(Context context, int[] icons, String[] words, java.util.function.IntConsumer open) {
        super(context);
        this.open = open;
        int count = icons.length;
        symbols = new BrowserIcon[count];
        names = new TextView[count];
        full = new int[count];
        setWillNotDraw(false);
        for (int i = 0; i < symbols.length; i++) {
            int idx = i;
            LinearLayout cell = new LinearLayout(context);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding(Ui.dp(getContext(), 13), 0, Ui.dp(getContext(), 13), 0);
            symbols[i] = new BrowserIcon(context, icons[i], Palette.dim);
            symbols[i].setThin();
            cell.addView(symbols[i], new LinearLayout.LayoutParams(Ui.dp(getContext(), 24), Ui.dp(getContext(), 24)));
            TextView name = Ui.label(context, words[i], 15, Palette.text);
            name.setTypeface(Ui.medium());
            name.setSingleLine(true);
            name.setPadding(Ui.dp(getContext(), 8), 0, Ui.dp(getContext(), 5), 0);
            name.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            full[i] = name.getMeasuredWidth();
            // it is uncovered, not squeezed: the word keeps its size inside a window that grows
            FrameLayout window = new FrameLayout(context);
            window.addView(name, new FrameLayout.LayoutParams(full[i], ViewGroup.LayoutParams.WRAP_CONTENT));
            names[i] = name;
            cell.addView(window, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT));
            cell.setContentDescription(words[i]);
            cell.setTooltipText(words[i]);
            cell.setOnClickListener(v -> open.accept(idx));
            Palette.springy(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(getContext(), 4);
            addView(cell, lp);
        }
    }

    /** A finger dragged over the words carries the light to the next one. */
    @Override
    public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            want = Math.round(at);
            sliding = false;
        } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && !sliding) {
            float dx = Math.abs(e.getX() - downX);
            if (dx > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop() && dx > Math.abs(e.getY() - downY)) {
                sliding = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        }
        return sliding;
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (!sliding) {
            return super.onTouchEvent(e);
        }
        float dx = e.getX() - downX;
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && Math.abs(dx) > Ui.dp(getContext(), 30)) {
            int next = Math.max(0, Math.min(symbols.length - 1, want + (dx > 0 ? 1 : -1)));
            downX = e.getX();
            if (next != want) {
                want = next;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                open.accept(next);
            }
        }
        return true;
    }

    void select(int index) {
        for (int i = 0; i < symbols.length; i++) {
            getChildAt(i).setSelected(i == index);
        }
    }

    void place(float position) {
        float next = Math.max(0f, Math.min(symbols.length - 1f, position));
        if (placed && next == at) {
            return;
        }
        placed = true;
        at = next;
        for (int i = 0; i < symbols.length; i++) {
            float open = Math.max(0f, 1f - Math.abs(i - at));
            symbols[i].setColor(MoonSky.mix(Palette.dim, Palette.accent, open));
            names[i].setAlpha(open * open);
            View window = (View) names[i].getParent();
            ViewGroup.LayoutParams lp = window.getLayoutParams();
            int width = Math.round(full[i] * open);
            if (lp.width != width) {
                lp.width = width;
                window.setLayoutParams(lp);
            }
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int from = (int) at;
        View a = getChildAt(from), b = getChildAt(Math.min(symbols.length - 1, from + 1));
        float part = at - from, r = getHeight() / 2f;
        paint.setColor(Palette.alpha(Palette.accent, 0x3A));
        canvas.drawRoundRect(a.getLeft() + (b.getLeft() - a.getLeft()) * part, 0, a.getRight() + (b.getRight() - a.getRight()) * part, getHeight(), r, r, paint);
    }
}
