package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Icons drawn in thin strokes (sharp at any size), instead of little letters and emojis. */
final class Icons extends View {
    static final int CLOSE = 0, CHECK = 1, TRASH = 2, COOKIE = 3, SHIELD = 4, MOON = 5, DOWNLOAD = 6, SHARE = 7,
            FIND = 8, UNDO = 9, DESKTOP = 10, BROOM = 11, COPY = 12, ALERT = 13, LIST = 14, FEED = 15, STAR = 16, STAR_ON = 17, MASK = 18, LOCK = 19, OPEN = 20,
            BARTOP = 21, BARBOT = 22, TABS = 23, HOME = 24, KEY = 25, CLOCK = 26, BOLT = 27, GLOBE = 28, EYE = 29, SLIDERS = 30, SUN = 31, LINK = 32,
            HEART = 33, SPARK = 34, GRID = 35, BELL = 36, TEXTSIZE = 37, MIC = 38, PIN = 39, BAN = 40, PERSON = 41, NEWTAB = 42, BACK = 43;

    /** Which icon represents a little letter/symbol used before; -1 if none. */
    static int forGlyph(String g) {
        switch (g) {
            case "⌕": return FIND;
            case "↺": return UNDO;
            case "⇣": return DOWNLOAD;
            case "↗": return SHARE;
            case "❁": return BROOM;
            case "☂": return SHIELD;
            case "☾": return MOON;
            case "▭": return DESKTOP;
            case "⌫": return TRASH;
            case "❐": return COPY;
            case "✕": return CLOSE;
            case "✓": return CHECK;
            case "!": return ALERT;
            case "☰": return LIST;
            case "▯": return FEED;
            case "★": return STAR;
            case "◐": return MASK;
            case "i:bartop": return BARTOP;
            case "i:barbot": return BARBOT;
            case "i:tabs": return TABS;
            case "i:home": return HOME;
            case "i:key": return KEY;
            case "i:clock": return CLOCK;
            case "i:bolt": return BOLT;
            case "i:globe": return GLOBE;
            case "i:eye": return EYE;
            case "i:sliders": return SLIDERS;
            case "i:sun": return SUN;
            case "i:link": return LINK;
            case "i:heart": return HEART;
            case "i:spark": return SPARK;
            case "i:grid": return GRID;
            case "i:bell": return BELL;
            case "i:textsize": return TEXTSIZE;
            case "i:cookie": return COOKIE;
            case "i:lock": return LOCK;
            case "i:shield": return SHIELD;
            case "i:trash": return TRASH;
            case "i:download": return DOWNLOAD;
            default: return -1;
        }
    }

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final int kind;

    Icons(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
    }

    void setColor(int color) {
        stroke.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight());
        if (s <= 0f) {
            return;
        }
        path.reset();
        stroke.setStrokeWidth(Math.max(1.5f, s * 0.07f));
        switch (kind) {
            case CLOSE:
                path.moveTo(s * 0.3f, s * 0.3f);
                path.lineTo(s * 0.7f, s * 0.7f);
                path.moveTo(s * 0.7f, s * 0.3f);
                path.lineTo(s * 0.3f, s * 0.7f);
                canvas.drawPath(path, stroke);
                break;
            case BACK:
                path.moveTo(s * 0.6f, s * 0.22f);
                path.lineTo(s * 0.32f, s * 0.5f);
                path.lineTo(s * 0.6f, s * 0.78f);
                canvas.drawPath(path, stroke);
                break;
            case CHECK:
                path.moveTo(s * 0.26f, s * 0.52f);
                path.lineTo(s * 0.44f, s * 0.69f);
                path.lineTo(s * 0.74f, s * 0.33f);
                canvas.drawPath(path, stroke);
                break;
            case TRASH:
                path.moveTo(s * 0.24f, s * 0.32f);
                path.lineTo(s * 0.76f, s * 0.32f);
                path.moveTo(s * 0.4f, s * 0.32f);
                path.lineTo(s * 0.4f, s * 0.24f);
                path.lineTo(s * 0.6f, s * 0.24f);
                path.lineTo(s * 0.6f, s * 0.32f);
                path.moveTo(s * 0.32f, s * 0.32f);
                path.lineTo(s * 0.35f, s * 0.77f);
                path.lineTo(s * 0.65f, s * 0.77f);
                path.lineTo(s * 0.68f, s * 0.32f);
                path.moveTo(s * 0.45f, s * 0.43f);
                path.lineTo(s * 0.45f, s * 0.65f);
                path.moveTo(s * 0.55f, s * 0.43f);
                path.lineTo(s * 0.55f, s * 0.65f);
                canvas.drawPath(path, stroke);
                break;
            case COOKIE:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.29f, stroke);
                canvas.drawCircle(s * 0.41f, s * 0.41f, s * 0.045f, fill);
                canvas.drawCircle(s * 0.6f, s * 0.45f, s * 0.045f, fill);
                canvas.drawCircle(s * 0.46f, s * 0.61f, s * 0.045f, fill);
                break;
            case SHIELD:
                path.moveTo(s * 0.5f, s * 0.2f);
                path.lineTo(s * 0.76f, s * 0.3f);
                path.lineTo(s * 0.76f, s * 0.52f);
                path.quadTo(s * 0.76f, s * 0.72f, s * 0.5f, s * 0.81f);
                path.quadTo(s * 0.24f, s * 0.72f, s * 0.24f, s * 0.52f);
                path.lineTo(s * 0.24f, s * 0.3f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case MOON:
                // a full moon with a bite taken out of its upper right
                path.addCircle(s * 0.5f, s * 0.5f, s * 0.29f, Path.Direction.CW);
                Path bite = new Path();
                bite.addCircle(s * 0.65f, s * 0.37f, s * 0.25f, Path.Direction.CW);
                path.op(bite, Path.Op.DIFFERENCE);
                canvas.drawPath(path, stroke);
                break;
            case DOWNLOAD:
                path.moveTo(s * 0.5f, s * 0.22f);
                path.lineTo(s * 0.5f, s * 0.62f);
                path.moveTo(s * 0.33f, s * 0.47f);
                path.lineTo(s * 0.5f, s * 0.64f);
                path.lineTo(s * 0.67f, s * 0.47f);
                path.moveTo(s * 0.24f, s * 0.76f);
                path.lineTo(s * 0.76f, s * 0.76f);
                canvas.drawPath(path, stroke);
                break;
            case SHARE:
                canvas.drawCircle(s * 0.69f, s * 0.29f, s * 0.08f, fill);
                canvas.drawCircle(s * 0.31f, s * 0.5f, s * 0.08f, fill);
                canvas.drawCircle(s * 0.69f, s * 0.71f, s * 0.08f, fill);
                path.moveTo(s * 0.38f, s * 0.46f);
                path.lineTo(s * 0.62f, s * 0.33f);
                path.moveTo(s * 0.38f, s * 0.54f);
                path.lineTo(s * 0.62f, s * 0.67f);
                canvas.drawPath(path, stroke);
                break;
            case FIND:
                canvas.drawCircle(s * 0.44f, s * 0.44f, s * 0.2f, stroke);
                path.moveTo(s * 0.59f, s * 0.59f);
                path.lineTo(s * 0.77f, s * 0.77f);
                canvas.drawPath(path, stroke);
                break;
            case UNDO:
                path.moveTo(s * 0.32f, s * 0.38f);
                path.lineTo(s * 0.2f, s * 0.5f);
                path.lineTo(s * 0.32f, s * 0.62f);
                path.moveTo(s * 0.22f, s * 0.5f);
                path.lineTo(s * 0.58f, s * 0.5f);
                rect.set(s * 0.44f, s * 0.5f, s * 0.74f, s * 0.76f);
                path.arcTo(rect, -90f, 180f, false);
                path.lineTo(s * 0.42f, s * 0.76f);
                canvas.drawPath(path, stroke);
                break;
            case DESKTOP:
                rect.set(s * 0.2f, s * 0.25f, s * 0.8f, s * 0.64f);
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, stroke);
                path.moveTo(s * 0.5f, s * 0.64f);
                path.lineTo(s * 0.5f, s * 0.76f);
                path.moveTo(s * 0.34f, s * 0.76f);
                path.lineTo(s * 0.66f, s * 0.76f);
                canvas.drawPath(path, stroke);
                break;
            case BROOM:
                // Handle on the diagonal and the bristle head below.
                path.moveTo(s * 0.8f, s * 0.2f);
                path.lineTo(s * 0.52f, s * 0.48f);
                path.moveTo(s * 0.44f, s * 0.44f);
                path.lineTo(s * 0.6f, s * 0.6f);
                path.lineTo(s * 0.36f, s * 0.82f);
                path.lineTo(s * 0.18f, s * 0.64f);
                path.close();
                path.moveTo(s * 0.34f, s * 0.58f);
                path.lineTo(s * 0.46f, s * 0.7f);
                path.moveTo(s * 0.27f, s * 0.65f);
                path.lineTo(s * 0.38f, s * 0.76f);
                canvas.drawPath(path, stroke);
                break;
            case COPY:
                rect.set(s * 0.34f, s * 0.34f, s * 0.76f, s * 0.78f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                path.moveTo(s * 0.26f, s * 0.62f);
                path.lineTo(s * 0.26f, s * 0.3f);
                path.quadTo(s * 0.26f, s * 0.22f, s * 0.34f, s * 0.22f);
                path.lineTo(s * 0.62f, s * 0.22f);
                canvas.drawPath(path, stroke);
                break;
            case LIST:
                for (int k = 0; k < 3; k++) {
                    path.moveTo(s * 0.3f, s * (0.32f + 0.18f * k));
                    path.lineTo(s * 0.7f, s * (0.32f + 0.18f * k));
                }
                canvas.drawPath(path, stroke);
                break;
            case FEED:
                rect.set(s * 0.33f, s * 0.22f, s * 0.67f, s * 0.78f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                path.moveTo(s * 0.42f, s * 0.66f);
                path.lineTo(s * 0.58f, s * 0.66f);
                canvas.drawPath(path, stroke);
                break;
            case STAR:
            case STAR_ON:
                for (int k = 0; k < 10; k++) {
                    double a = -Math.PI / 2 + k * Math.PI / 5;
                    float rr = (k % 2 == 0 ? 0.3f : 0.13f) * s;
                    float px = s * 0.5f + (float) Math.cos(a) * rr;
                    float py = s * 0.53f + (float) Math.sin(a) * rr;
                    if (k == 0) {
                        path.moveTo(px, py);
                    } else {
                        path.lineTo(px, py);
                    }
                }
                path.close();
                if (kind == STAR_ON) {
                    canvas.drawPath(path, fill);
                }
                canvas.drawPath(path, stroke);
                break;
            case LOCK:
            case OPEN:
                // padlock body and the shackle (open to the side when the site isn't secure)
                rect.set(s * 0.26f, s * 0.46f, s * 0.74f, s * 0.8f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                rect.set(s * 0.34f, s * 0.18f, s * 0.66f, s * 0.7f);
                path.moveTo(s * 0.34f, s * 0.46f);
                path.lineTo(s * 0.34f, s * 0.34f);
                path.arcTo(rect, 180f, 180f, false);
                path.lineTo(s * 0.66f, kind == OPEN ? s * 0.3f : s * 0.46f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.63f, s * 0.045f, fill);
                break;
            case NEWTAB:
                // One tab (rounded square) with a + inside.
                rect.set(s * 0.21f, s * 0.21f, s * 0.79f, s * 0.79f);
                canvas.drawRoundRect(rect, s * 0.13f, s * 0.13f, stroke);
                canvas.drawLine(s * 0.5f, s * 0.36f, s * 0.5f, s * 0.64f, stroke);
                canvas.drawLine(s * 0.36f, s * 0.5f, s * 0.64f, s * 0.5f, stroke);
                break;
            case PERSON:
                // Head and shoulders: the tab of the identified one, pair of the hat with glasses.
                canvas.drawCircle(s * 0.5f, s * 0.35f, s * 0.14f, stroke);
                path.moveTo(s * 0.23f, s * 0.78f);
                path.cubicTo(s * 0.25f, s * 0.53f, s * 0.75f, s * 0.53f, s * 0.77f, s * 0.78f);
                canvas.drawPath(path, stroke);
                break;
            case MASK:
                // Sunglasses and a hat: the tab that leaves no trace.
                path.moveTo(s * 0.2f, s * 0.42f);
                path.lineTo(s * 0.8f, s * 0.42f);
                path.moveTo(s * 0.3f, s * 0.42f);
                path.lineTo(s * 0.36f, s * 0.28f);
                path.lineTo(s * 0.64f, s * 0.28f);
                path.lineTo(s * 0.7f, s * 0.42f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.35f, s * 0.62f, s * 0.11f, stroke);
                canvas.drawCircle(s * 0.65f, s * 0.62f, s * 0.11f, stroke);
                canvas.drawLine(s * 0.46f, s * 0.62f, s * 0.54f, s * 0.62f, stroke);
                break;
            case BARTOP:
                rect.set(s * 0.18f, s * 0.24f, s * 0.82f, s * 0.44f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, stroke);
                canvas.drawLine(s * 0.28f, s * 0.62f, s * 0.72f, s * 0.62f, stroke);
                canvas.drawLine(s * 0.28f, s * 0.76f, s * 0.58f, s * 0.76f, stroke);
                break;
            case BARBOT:
                rect.set(s * 0.18f, s * 0.56f, s * 0.82f, s * 0.76f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, stroke);
                canvas.drawLine(s * 0.28f, s * 0.24f, s * 0.72f, s * 0.24f, stroke);
                canvas.drawLine(s * 0.28f, s * 0.38f, s * 0.58f, s * 0.38f, stroke);
                break;
            case TABS:
                rect.set(s * 0.32f, s * 0.22f, s * 0.8f, s * 0.64f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                rect.set(s * 0.2f, s * 0.36f, s * 0.68f, s * 0.78f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                break;
            case HOME:
                path.moveTo(s * 0.2f, s * 0.5f);
                path.lineTo(s * 0.5f, s * 0.22f);
                path.lineTo(s * 0.8f, s * 0.5f);
                path.moveTo(s * 0.28f, s * 0.44f);
                path.lineTo(s * 0.28f, s * 0.78f);
                path.lineTo(s * 0.72f, s * 0.78f);
                path.lineTo(s * 0.72f, s * 0.44f);
                canvas.drawPath(path, stroke);
                break;
            case KEY:
                canvas.drawCircle(s * 0.33f, s * 0.5f, s * 0.14f, stroke);
                path.moveTo(s * 0.47f, s * 0.5f);
                path.lineTo(s * 0.8f, s * 0.5f);
                path.moveTo(s * 0.68f, s * 0.5f);
                path.lineTo(s * 0.68f, s * 0.62f);
                path.moveTo(s * 0.78f, s * 0.5f);
                path.lineTo(s * 0.78f, s * 0.58f);
                canvas.drawPath(path, stroke);
                break;
            case CLOCK:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.3f, stroke);
                path.moveTo(s * 0.5f, s * 0.32f);
                path.lineTo(s * 0.5f, s * 0.5f);
                path.lineTo(s * 0.63f, s * 0.58f);
                canvas.drawPath(path, stroke);
                break;
            case BOLT:
                path.moveTo(s * 0.56f, s * 0.2f);
                path.lineTo(s * 0.3f, s * 0.54f);
                path.lineTo(s * 0.5f, s * 0.54f);
                path.lineTo(s * 0.44f, s * 0.8f);
                path.lineTo(s * 0.7f, s * 0.44f);
                path.lineTo(s * 0.5f, s * 0.44f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case GLOBE:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.3f, stroke);
                rect.set(s * 0.37f, s * 0.2f, s * 0.63f, s * 0.8f);
                canvas.drawOval(rect, stroke);
                canvas.drawLine(s * 0.2f, s * 0.5f, s * 0.8f, s * 0.5f, stroke);
                break;
            case EYE:
                path.moveTo(s * 0.16f, s * 0.5f);
                path.quadTo(s * 0.5f, s * 0.14f, s * 0.84f, s * 0.5f);
                path.quadTo(s * 0.5f, s * 0.86f, s * 0.16f, s * 0.5f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.1f, fill);
                break;
            case SLIDERS:
                canvas.drawLine(s * 0.2f, s * 0.3f, s * 0.8f, s * 0.3f, stroke);
                canvas.drawLine(s * 0.2f, s * 0.5f, s * 0.8f, s * 0.5f, stroke);
                canvas.drawLine(s * 0.2f, s * 0.7f, s * 0.8f, s * 0.7f, stroke);
                canvas.drawCircle(s * 0.65f, s * 0.3f, s * 0.07f, fill);
                canvas.drawCircle(s * 0.35f, s * 0.5f, s * 0.07f, fill);
                canvas.drawCircle(s * 0.58f, s * 0.7f, s * 0.07f, fill);
                break;
            case SUN:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.14f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    canvas.drawLine(s * (0.5f + 0.23f * (float) Math.cos(a)), s * (0.5f + 0.23f * (float) Math.sin(a)),
                            s * (0.5f + 0.31f * (float) Math.cos(a)), s * (0.5f + 0.31f * (float) Math.sin(a)), stroke);
                }
                break;
            case LINK:
                canvas.save();
                canvas.rotate(-45f, s * 0.5f, s * 0.5f);
                rect.set(s * 0.14f, s * 0.4f, s * 0.58f, s * 0.6f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, stroke);
                rect.set(s * 0.42f, s * 0.4f, s * 0.86f, s * 0.6f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, stroke);
                canvas.restore();
                break;
            case HEART:
                path.moveTo(s * 0.5f, s * 0.78f);
                path.cubicTo(s * 0.12f, s * 0.54f, s * 0.22f, s * 0.2f, s * 0.5f, s * 0.38f);
                path.cubicTo(s * 0.78f, s * 0.2f, s * 0.88f, s * 0.54f, s * 0.5f, s * 0.78f);
                canvas.drawPath(path, stroke);
                break;
            case SPARK:
                path.moveTo(s * 0.5f, s * 0.18f);
                path.quadTo(s * 0.54f, s * 0.46f, s * 0.82f, s * 0.5f);
                path.quadTo(s * 0.54f, s * 0.54f, s * 0.5f, s * 0.82f);
                path.quadTo(s * 0.46f, s * 0.54f, s * 0.18f, s * 0.5f);
                path.quadTo(s * 0.46f, s * 0.46f, s * 0.5f, s * 0.18f);
                canvas.drawPath(path, stroke);
                break;
            case GRID:
                for (int r = 0; r < 2; r++) {
                    for (int q = 0; q < 2; q++) {
                        rect.set(s * (0.22f + q * 0.28f), s * (0.22f + r * 0.28f), s * (0.5f + q * 0.28f) - s * 0.04f, s * (0.5f + r * 0.28f) - s * 0.04f);
                        canvas.drawRoundRect(rect, s * 0.05f, s * 0.05f, stroke);
                    }
                }
                break;
            case BELL:
                path.moveTo(s * 0.26f, s * 0.68f);
                path.lineTo(s * 0.74f, s * 0.68f);
                path.lineTo(s * 0.68f, s * 0.58f);
                path.lineTo(s * 0.68f, s * 0.42f);
                path.quadTo(s * 0.68f, s * 0.24f, s * 0.5f, s * 0.24f);
                path.quadTo(s * 0.32f, s * 0.24f, s * 0.32f, s * 0.42f);
                path.lineTo(s * 0.32f, s * 0.58f);
                path.close();
                canvas.drawPath(path, stroke);
                canvas.drawLine(s * 0.44f, s * 0.78f, s * 0.56f, s * 0.78f, stroke);
                break;
            case TEXTSIZE:
                path.moveTo(s * 0.18f, s * 0.7f);
                path.lineTo(s * 0.34f, s * 0.28f);
                path.lineTo(s * 0.5f, s * 0.7f);
                path.moveTo(s * 0.24f, s * 0.56f);
                path.lineTo(s * 0.44f, s * 0.56f);
                path.moveTo(s * 0.6f, s * 0.7f);
                path.lineTo(s * 0.7f, s * 0.44f);
                path.lineTo(s * 0.8f, s * 0.7f);
                canvas.drawPath(path, stroke);
                break;
            case MIC:
                rect.set(s * 0.4f, s * 0.16f, s * 0.6f, s * 0.56f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, stroke);
                rect.set(s * 0.29f, s * 0.34f, s * 0.71f, s * 0.7f);
                canvas.drawArc(rect, 0f, 180f, false, stroke);
                path.moveTo(s * 0.5f, s * 0.7f);
                path.lineTo(s * 0.5f, s * 0.82f);
                path.moveTo(s * 0.38f, s * 0.82f);
                path.lineTo(s * 0.62f, s * 0.82f);
                canvas.drawPath(path, stroke);
                break;
            case PIN:
                path.moveTo(s * 0.5f, s * 0.84f);
                path.cubicTo(s * 0.5f, s * 0.84f, s * 0.29f, s * 0.62f, s * 0.29f, s * 0.42f);
                rect.set(s * 0.29f, s * 0.15f, s * 0.71f, s * 0.69f);
                rect.set(s * 0.29f, s * 0.21f, s * 0.71f, s * 0.63f);
                path.arcTo(rect, 180f, 180f);
                path.cubicTo(s * 0.71f, s * 0.62f, s * 0.5f, s * 0.84f, s * 0.5f, s * 0.84f);
                path.close();
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.42f, s * 0.08f, stroke);
                break;
            case BAN:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.29f, stroke);
                path.moveTo(s * 0.3f, s * 0.3f);
                path.lineTo(s * 0.7f, s * 0.7f);
                canvas.drawPath(path, stroke);
                break;
            default:
                // ALERT: triangle with exclamation mark.
                path.moveTo(s * 0.5f, s * 0.2f);
                path.lineTo(s * 0.8f, s * 0.76f);
                path.lineTo(s * 0.2f, s * 0.76f);
                path.close();
                path.moveTo(s * 0.5f, s * 0.42f);
                path.lineTo(s * 0.5f, s * 0.58f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.67f, s * 0.03f, fill);
                break;
        }
    }
}
