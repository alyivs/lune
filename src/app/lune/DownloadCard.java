package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.animation.ArgbEvaluator;
import android.view.View;

/** Pieces of the download notices that the images sheet also uses. */
final class DownloadCard {
    private DownloadCard() {
    }

    /** A number in emphasis and a smaller one beside it, no background: the dark outline keeps them readable over a light page. */
    static final class Caption extends View {
        private final Paint main = paint(10f, android.graphics.Typeface.BOLD);
        private final Paint side = paint(9f, android.graphics.Typeface.NORMAL);
        private final int edge = Palette.dp(getContext(), 3);
        private final int gap = Palette.dp(getContext(), 3);
        private String text = "";
        private String small = "";
        private float mainWidth;
        private float smallWidth;
        private int outlineColor;
        private int smallFill;
        /** Ascent/descent captured once: Paint.getFontMetricsInt() allocates a FontMetricsInt on every measure and draw. */
        private final int ascent;
        private final int descent;
        private static final Paint.Style[] STYLES = {Paint.Style.STROKE, Paint.Style.FILL};
        private static final ArgbEvaluator ARGB = new ArgbEvaluator();

        Caption(Context context) {
            super(context);
            android.graphics.Paint.FontMetricsInt m = main.getFontMetricsInt();
            ascent = m.ascent;
            descent = m.descent;
        }

        private Paint paint(float sp, int weight) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
            p.setTypeface(android.graphics.Typeface.create("sans-serif-medium", weight));
            p.setFontFeatureSettings("tnum");
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Palette.dp(getContext(), 2));
            return p;
        }

        void set(String text, String small) {
            if (!text.equals(this.text) || !small.equals(this.small)) {
                this.text = text;
                this.small = small;
                requestLayout();
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            mainWidth = main.measureText(text);
            smallWidth = small.isEmpty() ? 0f : side.measureText(small);
            float width = mainWidth + (small.isEmpty() ? 0f : gap + smallWidth);
            // Palette lookups and the evaluator only change with the theme/layout: computed here instead of every draw.
            outlineColor = Palette.alpha(Palette.bg, 0xCC);
            smallFill = (int) ARGB.evaluate(0.35f, Palette.text, Palette.accent);
            setMeasuredDimension((int) Math.ceil(width) + edge * 2, descent - ascent + edge);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float y = edge / 2f - ascent;
            // Both outlines before the letters, so one doesn't go over the other.
            for (int i = 0; i < STYLES.length; i++) {
                Paint.Style style = STYLES[i];
                boolean outline = i == 0;
                main.setStyle(style);
                side.setStyle(style);
                main.setColor(outline ? outlineColor : Palette.text);
                side.setColor(outline ? outlineColor : smallFill);
                canvas.drawText(text, edge, y, main);
                if (smallWidth > 0f) {
                    canvas.drawText(small, edge + mainWidth + gap, y, side);
                }
            }
        }
    }

}
