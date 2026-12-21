package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Thumbnail of a screen showing what each download notice looks like. */
final class NoticeCard extends View {
    private final int look;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    /** The thumbnail's scene and picture: used to be created and decoded again on every draw. */
    private SceneNotice scene;
    private android.graphics.Bitmap thumb;
    /** Size/thumbnail already handed to the scene: layout + still used to run on every draw. */
    private int laidW = -1, laidH = -1;
    private android.graphics.Bitmap laidThumb;

    NoticeCard(Context c, int look) {
        super(c);
        this.look = look;
        density = c.getResources().getDisplayMetrics().density;
    }

    /** Density captured once: onDraw used to look up resources on every repaint. */
    private final float density;

    private void box(Canvas c, float l, float t, float rr, float b, float round, int color) {
        p.setColor(color);
        r.set(l, t, rr, b);
        c.drawRoundRect(r, round, round, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float u = w / 58f;
        box(c, 0, 0, w, getHeight(), 8 * u, Ui.BG);
        for (int i = 0; i < 6; i++) {
            float y = (52 + i * 6) * u;
            box(c, 7 * u, y, w - (i % 3 == 2 ? 20 : 8) * u, y + 2 * u, u, Ui.a(Ui.TEXT, 0x30));
        }
        SceneNotice scene = this.scene != null ? this.scene : (this.scene = SceneNotice.of(getContext(), look));
        if (scene != null && Ui.THUMBS.length > 0) {
            // the scene itself, stopped midway, at thumbnail size
            int sw = Math.round(scene.wide() * density), sh = Math.round(scene.tall() * density);
            if (thumb == null) {
                // the thumbnail is drawn at ~40dp: 320 native px are enough (without density upscaling).
                android.graphics.BitmapFactory.Options to = new android.graphics.BitmapFactory.Options();
                to.inScaled = false;
                thumb = android.graphics.BitmapFactory.decodeResource(getResources(), Ui.THUMBS[0], to);
            }
            if (laidW != sw || laidH != sh || laidThumb != thumb) {
                laidW = sw;
                laidH = sh;
                laidThumb = thumb;
                scene.layout(0, 0, sw, sh);
                scene.still(thumb, 0.62f);
            }
            float k = Math.min((w - 6 * u) / sw, 38 * u / sh);
            c.save();
            c.translate((w - sw * k) / 2f, 7 * u);
            c.scale(k, k);
            scene.draw(c);
            c.restore();
        } else if (look == 0) {
            box(c, 8 * u, 9 * u, w - 8 * u, 26 * u, 8 * u, Ui.BAR);
            box(c, 11 * u, 12 * u, 21 * u, 22 * u, 3 * u, Ui.HONEY);
            box(c, 24 * u, 14 * u, 40 * u, 16 * u, u, Ui.TEXT);
            box(c, 24 * u, 18 * u, 34 * u, 19.5f * u, u, Ui.DIM);
            box(c, 11 * u, 23 * u, w - 11 * u, 24.5f * u, 0.75f * u, Ui.a(Ui.TEXT, 0x26));
            box(c, 11 * u, 23 * u, 11 * u + (w - 22 * u) * 0.62f, 24.5f * u, 0.75f * u, Ui.HONEY);
            p.setColor(Ui.BLUSH);
            c.drawCircle(11 * u + (w - 22 * u) * 0.62f, 23.75f * u, 1.6f * u, p);
        } else if (look == 4) {
            p.setColor(Ui.a(Ui.BLUSH, 0x33));
            c.drawCircle(29 * u, 23 * u, 19 * u, p);
            p.setColor(Ui.BLUSH);
            c.drawCircle(29 * u, 23 * u, 15 * u, p);
            path.reset();
            path.addCircle(29 * u, 23 * u, 15 * u, Path.Direction.CW);
            c.save();
            c.clipPath(path);
            box(c, 35 * u, 6 * u, 46 * u, 40 * u, 0, Ui.BAR);
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * u);
            p.setColor(Ui.a(Ui.HONEY, 0xB3));
            c.drawCircle(29 * u, 23 * u, 15 * u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.a(Ui.TEXT, 0xB3));
            c.drawCircle(10 * u, 11 * u, 1.3f * u, p);
            c.drawCircle(48 * u, 34 * u, 1.1f * u, p);
            box(c, 21 * u, 40 * u, 37 * u, 48 * u, 4 * u, Ui.HONEY);
        } else if (look == 3) {
            box(c, 6 * u, 7 * u, w - 6 * u, 37 * u, 6 * u, Ui.a(Ui.BAR, 0xE6));
            p.setColor(Ui.a(Ui.HONEY, 0x26));
            path.reset();
            path.moveTo(30 * u, 37 * u); path.lineTo(38 * u, 7 * u); path.lineTo(46 * u, 7 * u); path.lineTo(38 * u, 37 * u); path.close();
            c.drawPath(path, p);
            p.setColor(Ui.a(Ui.BLUSH, 0x24));
            path.reset();
            path.moveTo(42 * u, 37 * u); path.lineTo(48 * u, 7 * u); path.lineTo(54 * u, 7 * u); path.lineTo(48 * u, 37 * u); path.close();
            c.drawPath(path, p);
            box(c, 9 * u, 10 * u, 25 * u, 28 * u, 3 * u, Ui.HONEY);
            box(c, 11 * u, 12 * u, 23 * u, 24 * u, 2 * u, Ui.BLUSH);
            box(c, 38 * u, 11 * u, 48 * u, 13 * u, u, Ui.TEXT);
            box(c, 38 * u, 15 * u, 45 * u, 16.5f * u, u, Ui.DIM);
            for (int i = 0; i < 5; i++) {
                box(c, (9 + i * 9) * u, 31 * u, (16 + i * 9) * u, 33.5f * u, 1.2f * u, i < 3 ? Ui.HONEY : Ui.a(Ui.TEXT, 0x26));
            }
            box(c, 21 * u, 39 * u, 37 * u, 47 * u, 4 * u, Ui.BAR);
        } else if (look == 2) {
            box(c, 4 * u, 8 * u, w - 4 * u, 32 * u, 2 * u, 0xFF0D0F1E);
            box(c, 4 * u, 8 * u, w - 16 * u, 9 * u, 0, 0xFF5EF2FF);
            box(c, w - 5 * u, 8 * u, w - 4 * u, 24 * u, 0, 0xFFFF5FD2);
            box(c, 8 * u, 13 * u, 22 * u, 27 * u, u, 0xFF9D7CFF);
            box(c, 8 * u, 19 * u, 22 * u, 20 * u, 0, 0xFF5EF2FF);
            box(c, 26 * u, 15 * u, 38 * u, 17.5f * u, 0, 0xFFEAF6FF);
            box(c, 42 * u, 14 * u, 50 * u, 19 * u, 0, 0xFFFFFFFF);
            for (int i = 0; i < 8; i++) {
                box(c, (26 + i * 3) * u, 25 * u, (28 + i * 3) * u, 27 * u, 0, i < 5 ? 0xFF5EF2FF : 0x335EF2FF);
            }
        } else if (look == 5) {
            // kitty mini: round head with ears, paw-knob bar
            for (int s = -1; s <= 1; s += 2) {
                path.reset();
                path.moveTo(29 * u + s * 8 * u, 15 * u);
                path.lineTo(29 * u + s * 7 * u, 7 * u);
                path.lineTo(29 * u + s * 2 * u, 12 * u);
                path.close();
                p.setColor(0xFFF5A65B);
                c.drawPath(path, p);
            }
            p.setColor(0xFFF5A65B);
            c.drawCircle(29 * u, 21 * u, 10 * u, p);
            p.setColor(0xFF3B2418);
            c.drawCircle(25 * u, 20 * u, 1.1f * u, p);
            c.drawCircle(33 * u, 20 * u, 1.1f * u, p);
            p.setColor(0xFFF28BA8);
            c.drawCircle(29 * u, 24 * u, 1.2f * u, p);
            box(c, 10 * u, 34 * u, w - 10 * u, 37 * u, 1.5f * u, Ui.a(Ui.TEXT, 0x26));
            box(c, 10 * u, 34 * u, 10 * u + (w - 20 * u) * 0.62f, 37 * u, 1.5f * u, Ui.HONEY);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(10 * u + (w - 20 * u) * 0.62f, 35.5f * u, 3 * u, p);
            p.setColor(0xFFFF9DB0);
            c.drawCircle(10 * u + (w - 20 * u) * 0.62f, 36.5f * u, 1.3f * u, p);
        } else if (look == 6) {
            // orbit mini: planet, tilted orbit line, moon dot
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * u);
            p.setColor(Ui.a(Ui.TEXT, 0x59));
            c.drawCircle(29 * u, 22 * u, 13 * u, p);
            p.setColor(Ui.a(Ui.BLUSH, 0xB3));
            r.set(6 * u, 14 * u, 52 * u, 30 * u);
            c.drawOval(r, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.HONEY);
            c.drawCircle(29 * u, 22 * u, 8 * u, p);
            p.setColor(Ui.BLUSH);
            c.drawCircle(47 * u, 17 * u, 2.6f * u, p);
            box(c, 21 * u, 39 * u, 37 * u, 47 * u, 4 * u, Ui.BAR);
        } else if (look == 7) {
            // eclipse mini: sun disc half covered by its shadow
            box(c, 12 * u, 6 * u, 46 * u, 38 * u, 6 * u, Ui.BAR);
            p.setColor(Ui.BLUSH);
            c.drawCircle(29 * u, 21 * u, 11 * u, p);
            p.setColor(Ui.BAR);
            c.drawCircle(33 * u, 21 * u, 10 * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * u);
            p.setColor(Ui.a(Ui.HONEY, 0xB3));
            c.drawCircle(29 * u, 21 * u, 14 * u, p);
            p.setStyle(Paint.Style.FILL);
            box(c, 21 * u, 40 * u, 37 * u, 48 * u, 4 * u, Ui.HONEY);
        } else {
            // aurora mini: two soft ribbons over the card
            box(c, 4 * u, 8 * u, w - 4 * u, 32 * u, 7 * u, Ui.BAR);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.a(Ui.HONEY, 0x99));
            path.reset();
            path.moveTo(6 * u, 20 * u);
            path.cubicTo(18 * u, 12 * u, 34 * u, 26 * u, w - 6 * u, 17 * u);
            c.drawPath(path, p);
            p.setColor(Ui.a(Ui.BLUSH, 0x80));
            path.reset();
            path.moveTo(6 * u, 25 * u);
            path.cubicTo(18 * u, 18 * u, 34 * u, 31 * u, w - 6 * u, 22 * u);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            box(c, 8 * u, 13 * u, 22 * u, 27 * u, 3.5f * u, Ui.HONEY);
            box(c, 26 * u, 16 * u, 40 * u, 18.5f * u, u, Ui.TEXT);
            box(c, 26 * u, 22 * u, 35 * u, 23.5f * u, u, Ui.DIM);
            box(c, 43 * u, 17 * u, 50 * u, 23 * u, 2 * u, Ui.TEXT);
        }
    }
}
