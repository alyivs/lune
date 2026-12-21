package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** All the app's icons, drawn in code: one number for each, chosen in the constructor or by setKind. */
final class BrowserIcon extends View {
    static final int BACK = 0;
    static final int FORWARD = 1;
    static final int RELOAD = 2;
    static final int CLOSE = 3;
    static final int HOME = 4;
    static final int SEARCH = 5;
    static final int ADD = 6;
    static final int BOOKMARK = 7;
    static final int BOOKMARK_ON = 8;
    static final int SHIELD = 9;
    static final int INCOGNITO = 10;
    static final int DESKTOP = 11;
    static final int MOON = 12;
    static final int DOWNLOAD = 13;
    static final int HISTORY = 14;
    static final int SHARE = 15;
    static final int SETTINGS = 16;
    static final int LOCK = 17;
    static final int MENU = 18;
    static final int COPY = 19;
    static final int FIND = 20;
    static final int UP = 21;
    static final int DOWN = 22;
    static final int TRASH = 23;
    static final int GLOBE = 24;
    static final int CHECK = 25;
    static final int READER = 26;
    static final int IMAGE_OFF = 27;
    static final int PRINT = 28;
    static final int CODE = 29;
    static final int TRANSLATE = 30;
    static final int UNDO = 31;
    static final int CAMERA = 32;
    static final int BOLT = 33;
    static final int TOP = 34;
    static final int PALETTE = 35;
    static final int BAR = 36;
    static final int SWIPE = 37;
    static final int LINK = 38;
    static final int COOKIE = 39;
    static final int LINES = 40;
    static final int SHIELD_CHECK = 41;
    static final int WINDOW = 42;
    static final int FILL = 43;
    static final int STAR = 44;
    static final int STAR_ADD = 45;
    static final int GHOST = 46;
    static final int BAG = 47;
    static final int POWER = 48;
    static final int HEX = 49;
    static final int ARROW_DOWN = 50;
    static final int PLAY = 51;
    static final int PAUSE = 52;
    static final int SCRIPT = 53;
    static final int VOLUME = 54;
    static final int SUN = 55;
    static final int REWIND = 56;
    static final int FAST = 57;
    static final int ROTATE = 58;
    static final int FILM = 59;
    static final int IMAGES = 60;
    static final int TEXT_SIZE = 61;
    static final int CLIPBOARD = 62;
    static final int FILE = 63;
    static final int QR = 64;
    static final int SORT_PAGE = 65;
    static final int SORT_DOWN = 66;
    static final int SORT_UP = 67;
    static final int CHECK_ALL = 68;
    static final int EXPAND = 69;
    static final int LAYERS = 70;
    static final int CALENDAR = 71;
    static final int DICE = 72;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int kind;
    private float weight = 0.072f;

    BrowserIcon(Context context, int kind, int color) {
        super(context);
        this.kind = kind;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    void setThin() {
        weight = 0.042f;
        invalidate();
    }

    void setKind(int kind) {
        if (this.kind != kind) {
            this.kind = kind;
            invalidate();
        }
    }

    void setColor(int color) {
        if (stroke.getColor() == color && fill.getColor() == color) {
            return;
        }
        stroke.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    /** Alternating points and notches; index 0 is the top point. */
    private void star(float s, int from, int to) {
        for (int i = from; i <= to; i++) {
            double a = Math.toRadians(-90 + 36 * i);
            float r = s * (i % 2 == 0 ? 0.3f : 0.15f);
            float x = s * 0.5f + (float) Math.cos(a) * r;
            float y = s * 0.52f + (float) Math.sin(a) * r;
            if (i == from) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight());
        if (s <= 0f) {
            return;
        }
        path.reset();
        float sw = Math.max(1.5f, s * weight);
        stroke.setStrokeWidth(sw);

        switch (kind) {
            case BACK:
                path.moveTo(s * 0.62f, s * 0.26f);
                path.lineTo(s * 0.36f, s * 0.5f);
                path.lineTo(s * 0.62f, s * 0.74f);
                canvas.drawPath(path, stroke);
                break;
            case FORWARD:
                path.moveTo(s * 0.38f, s * 0.26f);
                path.lineTo(s * 0.64f, s * 0.5f);
                path.lineTo(s * 0.38f, s * 0.74f);
                canvas.drawPath(path, stroke);
                break;
            case RELOAD:
                rect.set(s * 0.24f, s * 0.24f, s * 0.76f, s * 0.76f);
                path.arcTo(rect, -65f, 295f, true);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(s * 0.58f, s * 0.16f);
                path.lineTo(s * 0.72f, s * 0.29f);
                path.lineTo(s * 0.54f, s * 0.35f);
                canvas.drawPath(path, stroke);
                break;
            case CLOSE:
                path.moveTo(s * 0.3f, s * 0.3f);
                path.lineTo(s * 0.7f, s * 0.7f);
                path.moveTo(s * 0.7f, s * 0.3f);
                path.lineTo(s * 0.3f, s * 0.7f);
                canvas.drawPath(path, stroke);
                break;
            case HOME:
                path.moveTo(s * 0.5f, s * 0.23f);
                path.lineTo(s * 0.76f, s * 0.43f);
                path.lineTo(s * 0.76f, s * 0.76f);
                path.lineTo(s * 0.24f, s * 0.76f);
                path.lineTo(s * 0.24f, s * 0.43f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case SEARCH:
            case FIND:
                canvas.drawCircle(s * 0.44f, s * 0.44f, s * 0.2f, stroke);
                path.moveTo(s * 0.59f, s * 0.59f);
                path.lineTo(s * 0.77f, s * 0.77f);
                canvas.drawPath(path, stroke);
                break;
            case ADD:
                path.moveTo(s * 0.5f, s * 0.25f);
                path.lineTo(s * 0.5f, s * 0.75f);
                path.moveTo(s * 0.25f, s * 0.5f);
                path.lineTo(s * 0.75f, s * 0.5f);
                canvas.drawPath(path, stroke);
                break;
            case BOOKMARK:
            case BOOKMARK_ON:
                path.moveTo(s * 0.31f, s * 0.22f);
                path.lineTo(s * 0.69f, s * 0.22f);
                path.lineTo(s * 0.69f, s * 0.78f);
                path.lineTo(s * 0.5f, s * 0.63f);
                path.lineTo(s * 0.31f, s * 0.78f);
                path.close();
                canvas.drawPath(path, kind == BOOKMARK_ON ? fill : stroke);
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
            case INCOGNITO:
                path.moveTo(s * 0.18f, s * 0.52f);
                path.lineTo(s * 0.82f, s * 0.52f);
                path.moveTo(s * 0.3f, s * 0.52f);
                path.lineTo(s * 0.36f, s * 0.28f);
                path.lineTo(s * 0.64f, s * 0.28f);
                path.lineTo(s * 0.7f, s * 0.52f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.35f, s * 0.67f, s * 0.1f, stroke);
                canvas.drawCircle(s * 0.65f, s * 0.67f, s * 0.1f, stroke);
                path.reset();
                path.moveTo(s * 0.45f, s * 0.67f);
                path.lineTo(s * 0.55f, s * 0.67f);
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
            case MOON:
                path.moveTo(s * 0.57f, s * 0.23f);
                rect.set(s * 0.23f, s * 0.22f, s * 0.77f, s * 0.78f);
                path.arcTo(rect, -70f, 240f, false);
                rect.set(s * 0.38f, s * 0.22f, s * 0.78f, s * 0.62f);
                path.arcTo(rect, 130f, -155f, false);
                path.close();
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
            case HISTORY:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.26f, stroke);
                path.moveTo(s * 0.5f, s * 0.35f);
                path.lineTo(s * 0.5f, s * 0.52f);
                path.lineTo(s * 0.63f, s * 0.6f);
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
            case SETTINGS:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.13f, stroke);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3.0;
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    path.moveTo(s * 0.5f + cos * s * 0.21f, s * 0.5f + sin * s * 0.21f);
                    path.lineTo(s * 0.5f + cos * s * 0.29f, s * 0.5f + sin * s * 0.29f);
                }
                canvas.drawPath(path, stroke);
                break;
            case LOCK:
                rect.set(s * 0.29f, s * 0.47f, s * 0.71f, s * 0.77f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                path.moveTo(s * 0.37f, s * 0.47f);
                path.lineTo(s * 0.37f, s * 0.35f);
                rect.set(s * 0.37f, s * 0.23f, s * 0.63f, s * 0.47f);
                path.arcTo(rect, 180f, 180f, false);
                path.lineTo(s * 0.63f, s * 0.47f);
                canvas.drawPath(path, stroke);
                break;
            case MENU:
                canvas.drawCircle(s * 0.5f, s * 0.28f, s * 0.055f, fill);
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.055f, fill);
                canvas.drawCircle(s * 0.5f, s * 0.72f, s * 0.055f, fill);
                break;
            case COPY:
                rect.set(s * 0.35f, s * 0.24f, s * 0.74f, s * 0.63f);
                canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, stroke);
                path.moveTo(s * 0.26f, s * 0.38f);
                path.lineTo(s * 0.26f, s * 0.74f);
                path.lineTo(s * 0.62f, s * 0.74f);
                canvas.drawPath(path, stroke);
                break;
            case UP:
                path.moveTo(s * 0.28f, s * 0.6f);
                path.lineTo(s * 0.5f, s * 0.36f);
                path.lineTo(s * 0.72f, s * 0.6f);
                canvas.drawPath(path, stroke);
                break;
            case DOWN:
                path.moveTo(s * 0.28f, s * 0.4f);
                path.lineTo(s * 0.5f, s * 0.64f);
                path.lineTo(s * 0.72f, s * 0.4f);
                canvas.drawPath(path, stroke);
                break;
            case TRASH:
                path.moveTo(s * 0.26f, s * 0.33f);
                path.lineTo(s * 0.74f, s * 0.33f);
                path.moveTo(s * 0.41f, s * 0.24f);
                path.lineTo(s * 0.59f, s * 0.24f);
                path.moveTo(s * 0.32f, s * 0.33f);
                path.lineTo(s * 0.36f, s * 0.76f);
                path.lineTo(s * 0.64f, s * 0.76f);
                path.lineTo(s * 0.68f, s * 0.33f);
                canvas.drawPath(path, stroke);
                break;
            case CHECK:
                path.moveTo(s * 0.26f, s * 0.52f);
                path.lineTo(s * 0.44f, s * 0.69f);
                path.lineTo(s * 0.74f, s * 0.33f);
                canvas.drawPath(path, stroke);
                break;
            case READER:
                path.moveTo(s * 0.24f, s * 0.3f);
                path.lineTo(s * 0.76f, s * 0.3f);
                path.moveTo(s * 0.24f, s * 0.46f);
                path.lineTo(s * 0.76f, s * 0.46f);
                path.moveTo(s * 0.24f, s * 0.62f);
                path.lineTo(s * 0.58f, s * 0.62f);
                canvas.drawPath(path, stroke);
                break;
            case IMAGE_OFF:
                rect.set(s * 0.22f, s * 0.26f, s * 0.78f, s * 0.74f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                path.moveTo(s * 0.26f, s * 0.64f);
                path.lineTo(s * 0.43f, s * 0.48f);
                path.lineTo(s * 0.58f, s * 0.6f);
                path.lineTo(s * 0.67f, s * 0.52f);
                path.lineTo(s * 0.75f, s * 0.62f);
                path.moveTo(s * 0.2f, s * 0.2f);
                path.lineTo(s * 0.8f, s * 0.8f);
                canvas.drawPath(path, stroke);
                break;
            case PRINT:
                rect.set(s * 0.32f, s * 0.2f, s * 0.68f, s * 0.38f);
                canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, stroke);
                rect.set(s * 0.2f, s * 0.38f, s * 0.8f, s * 0.66f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                rect.set(s * 0.32f, s * 0.55f, s * 0.68f, s * 0.78f);
                canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, stroke);
                break;
            case PLAY:
                path.moveTo(s * 0.36f, s * 0.26f);
                path.lineTo(s * 0.74f, s * 0.5f);
                path.lineTo(s * 0.36f, s * 0.74f);
                path.close();
                canvas.drawPath(path, fill);
                canvas.drawPath(path, stroke);
                break;
            case PAUSE:
                rect.set(s * 0.31f, s * 0.26f, s * 0.43f, s * 0.74f);
                canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, fill);
                rect.set(s * 0.57f, s * 0.26f, s * 0.69f, s * 0.74f);
                canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, fill);
                break;
            case SCRIPT:
                rect.set(s * 0.2f, s * 0.24f, s * 0.8f, s * 0.76f);
                canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, stroke);
                path.moveTo(s * 0.34f, s * 0.41f);
                path.lineTo(s * 0.44f, s * 0.5f);
                path.lineTo(s * 0.34f, s * 0.59f);
                path.moveTo(s * 0.52f, s * 0.6f);
                path.lineTo(s * 0.66f, s * 0.6f);
                canvas.drawPath(path, stroke);
                break;
            case VOLUME:
                path.moveTo(s * 0.22f, s * 0.42f);
                path.lineTo(s * 0.33f, s * 0.42f);
                path.lineTo(s * 0.48f, s * 0.29f);
                path.lineTo(s * 0.48f, s * 0.71f);
                path.lineTo(s * 0.33f, s * 0.58f);
                path.lineTo(s * 0.22f, s * 0.58f);
                path.close();
                canvas.drawPath(path, stroke);
                rect.set(s * 0.42f, s * 0.36f, s * 0.66f, s * 0.64f);
                canvas.drawArc(rect, -50f, 100f, false, stroke);
                rect.set(s * 0.38f, s * 0.25f, s * 0.8f, s * 0.75f);
                canvas.drawArc(rect, -50f, 100f, false, stroke);
                break;
            case SUN:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.14f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(45 * i);
                    path.moveTo(s * (0.5f + 0.23f * (float) Math.cos(a)), s * (0.5f + 0.23f * (float) Math.sin(a)));
                    path.lineTo(s * (0.5f + 0.31f * (float) Math.cos(a)), s * (0.5f + 0.31f * (float) Math.sin(a)));
                }
                canvas.drawPath(path, stroke);
                break;
            case REWIND:
            case FAST:
                for (int i = 0; i < 2; i++) {
                    float tip = kind == FAST ? 0.5f + 0.24f * i : 0.5f - 0.24f * i;
                    float base = kind == FAST ? tip - 0.2f : tip + 0.2f;
                    path.moveTo(s * base, s * 0.3f);
                    path.lineTo(s * tip, s * 0.5f);
                    path.lineTo(s * base, s * 0.7f);
                }
                canvas.drawPath(path, stroke);
                break;
            case ROTATE:
                rect.set(s * 0.36f, s * 0.3f, s * 0.64f, s * 0.7f);
                canvas.drawRoundRect(rect, s * 0.05f, s * 0.05f, stroke);
                rect.set(s * 0.18f, s * 0.18f, s * 0.82f, s * 0.82f);
                canvas.drawArc(rect, -75f, 70f, false, stroke);
                canvas.drawArc(rect, 105f, 70f, false, stroke);
                break;
            case FILM:
                rect.set(s * 0.2f, s * 0.27f, s * 0.8f, s * 0.73f);
                canvas.drawRoundRect(rect, s * 0.09f, s * 0.09f, stroke);
                path.moveTo(s * 0.44f, s * 0.4f);
                path.lineTo(s * 0.6f, s * 0.5f);
                path.lineTo(s * 0.44f, s * 0.6f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case IMAGES:
                rect.set(s * 0.2f, s * 0.34f, s * 0.68f, s * 0.78f);
                canvas.drawRoundRect(rect, s * 0.07f, s * 0.07f, stroke);
                path.moveTo(s * 0.34f, s * 0.22f);
                path.lineTo(s * 0.72f, s * 0.22f);
                path.quadTo(s * 0.8f, s * 0.22f, s * 0.8f, s * 0.3f);
                path.lineTo(s * 0.8f, s * 0.64f);
                path.moveTo(s * 0.26f, s * 0.7f);
                path.lineTo(s * 0.4f, s * 0.54f);
                path.lineTo(s * 0.5f, s * 0.64f);
                path.lineTo(s * 0.56f, s * 0.58f);
                path.lineTo(s * 0.64f, s * 0.68f);
                canvas.drawPath(path, stroke);
                break;
            case TEXT_SIZE:
                path.moveTo(s * 0.18f, s * 0.72f);
                path.lineTo(s * 0.37f, s * 0.26f);
                path.lineTo(s * 0.56f, s * 0.72f);
                path.moveTo(s * 0.25f, s * 0.57f);
                path.lineTo(s * 0.49f, s * 0.57f);
                path.moveTo(s * 0.6f, s * 0.72f);
                path.lineTo(s * 0.71f, s * 0.46f);
                path.lineTo(s * 0.82f, s * 0.72f);
                path.moveTo(s * 0.64f, s * 0.63f);
                path.lineTo(s * 0.78f, s * 0.63f);
                canvas.drawPath(path, stroke);
                break;
            case CLIPBOARD:
                rect.set(s * 0.27f, s * 0.28f, s * 0.73f, s * 0.8f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                rect.set(s * 0.39f, s * 0.2f, s * 0.61f, s * 0.35f);
                canvas.drawRoundRect(rect, s * 0.05f, s * 0.05f, stroke);
                path.moveTo(s * 0.39f, s * 0.5f);
                path.lineTo(s * 0.61f, s * 0.5f);
                path.moveTo(s * 0.39f, s * 0.64f);
                path.lineTo(s * 0.54f, s * 0.64f);
                canvas.drawPath(path, stroke);
                break;
            case SORT_PAGE:
                for (int i = 0; i < 3; i++) {
                    path.moveTo(s * 0.25f, s * (0.33f + i * 0.17f));
                    path.lineTo(s * 0.75f, s * (0.33f + i * 0.17f));
                }
                canvas.drawPath(path, stroke);
                break;
            case SORT_DOWN:
            case SORT_UP:
                // Bars from biggest to smallest, or the other way around, next to the arrow.
                for (int i = 0; i < 3; i++) {
                    float end = kind == SORT_DOWN ? 0.8f - i * 0.12f : 0.56f + i * 0.12f;
                    path.moveTo(s * 0.46f, s * (0.33f + i * 0.17f));
                    path.lineTo(s * end, s * (0.33f + i * 0.17f));
                }
                path.moveTo(s * 0.28f, s * 0.3f);
                path.lineTo(s * 0.28f, s * 0.7f);
                float tip = kind == SORT_DOWN ? 0.7f : 0.3f;
                float wing = kind == SORT_DOWN ? 0.6f : 0.4f;
                path.moveTo(s * 0.19f, s * wing);
                path.lineTo(s * 0.28f, s * tip);
                path.lineTo(s * 0.37f, s * wing);
                canvas.drawPath(path, stroke);
                break;
            case CHECK_ALL:
                path.moveTo(s * 0.17f, s * 0.53f);
                path.lineTo(s * 0.31f, s * 0.67f);
                path.lineTo(s * 0.59f, s * 0.36f);
                path.moveTo(s * 0.46f, s * 0.62f);
                path.lineTo(s * 0.51f, s * 0.67f);
                path.lineTo(s * 0.82f, s * 0.36f);
                canvas.drawPath(path, stroke);
                break;
            case CALENDAR:
                rect.set(s * 0.2f, s * 0.26f, s * 0.8f, s * 0.8f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                path.moveTo(s * 0.2f, s * 0.43f);
                path.lineTo(s * 0.8f, s * 0.43f);
                path.moveTo(s * 0.36f, s * 0.18f);
                path.lineTo(s * 0.36f, s * 0.32f);
                path.moveTo(s * 0.64f, s * 0.18f);
                path.lineTo(s * 0.64f, s * 0.32f);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.38f, s * 0.58f, s * 0.035f, fill);
                canvas.drawCircle(s * 0.62f, s * 0.58f, s * 0.035f, fill);
                canvas.drawCircle(s * 0.5f, s * 0.68f, s * 0.035f, fill);
                break;
            case DICE:
                rect.set(s * 0.2f, s * 0.2f, s * 0.8f, s * 0.8f);
                canvas.drawRoundRect(rect, s * 0.14f, s * 0.14f, stroke);
                canvas.drawCircle(s * 0.36f, s * 0.36f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.64f, s * 0.36f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.36f, s * 0.64f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.64f, s * 0.64f, s * 0.04f, fill);
                break;
            case LAYERS:
                path.moveTo(s * 0.5f, s * 0.2f);
                path.lineTo(s * 0.8f, s * 0.36f);
                path.lineTo(s * 0.5f, s * 0.52f);
                path.lineTo(s * 0.2f, s * 0.36f);
                path.close();
                path.moveTo(s * 0.2f, s * 0.51f);
                path.lineTo(s * 0.5f, s * 0.67f);
                path.lineTo(s * 0.8f, s * 0.51f);
                path.moveTo(s * 0.2f, s * 0.65f);
                path.lineTo(s * 0.5f, s * 0.81f);
                path.lineTo(s * 0.8f, s * 0.65f);
                canvas.drawPath(path, stroke);
                break;
            case EXPAND:
                path.moveTo(s * 0.56f, s * 0.26f);
                path.lineTo(s * 0.74f, s * 0.26f);
                path.lineTo(s * 0.74f, s * 0.44f);
                path.moveTo(s * 0.74f, s * 0.26f);
                path.lineTo(s * 0.55f, s * 0.45f);
                path.moveTo(s * 0.44f, s * 0.74f);
                path.lineTo(s * 0.26f, s * 0.74f);
                path.lineTo(s * 0.26f, s * 0.56f);
                path.moveTo(s * 0.26f, s * 0.74f);
                path.lineTo(s * 0.45f, s * 0.55f);
                canvas.drawPath(path, stroke);
                break;
            case QR:
                for (int i = 0; i < 3; i++) {
                    float x = s * (i == 1 ? 0.56f : 0.23f);
                    float y = s * (i == 2 ? 0.56f : 0.23f);
                    rect.set(x, y, x + s * 0.21f, y + s * 0.21f);
                    canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, stroke);
                }
                canvas.drawCircle(s * 0.59f, s * 0.59f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.75f, s * 0.59f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.67f, s * 0.67f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.59f, s * 0.75f, s * 0.04f, fill);
                canvas.drawCircle(s * 0.75f, s * 0.75f, s * 0.04f, fill);
                break;
            case FILE:
                path.moveTo(s * 0.57f, s * 0.2f);
                path.lineTo(s * 0.29f, s * 0.2f);
                path.lineTo(s * 0.29f, s * 0.8f);
                path.lineTo(s * 0.71f, s * 0.8f);
                path.lineTo(s * 0.71f, s * 0.34f);
                path.close();
                path.moveTo(s * 0.56f, s * 0.21f);
                path.lineTo(s * 0.56f, s * 0.35f);
                path.lineTo(s * 0.7f, s * 0.35f);
                canvas.drawPath(path, stroke);
                break;
            case CODE:
                path.moveTo(s * 0.39f, s * 0.33f);
                path.lineTo(s * 0.22f, s * 0.5f);
                path.lineTo(s * 0.39f, s * 0.67f);
                path.moveTo(s * 0.61f, s * 0.33f);
                path.lineTo(s * 0.78f, s * 0.5f);
                path.lineTo(s * 0.61f, s * 0.67f);
                path.moveTo(s * 0.54f, s * 0.26f);
                path.lineTo(s * 0.46f, s * 0.74f);
                canvas.drawPath(path, stroke);
                break;
            case TRANSLATE:
                path.moveTo(s * 0.22f, s * 0.32f);
                path.lineTo(s * 0.52f, s * 0.32f);
                path.moveTo(s * 0.37f, s * 0.23f);
                path.lineTo(s * 0.37f, s * 0.32f);
                path.moveTo(s * 0.46f, s * 0.32f);
                path.quadTo(s * 0.42f, s * 0.53f, s * 0.24f, s * 0.61f);
                path.moveTo(s * 0.3f, s * 0.43f);
                path.quadTo(s * 0.37f, s * 0.54f, s * 0.49f, s * 0.59f);
                path.moveTo(s * 0.52f, s * 0.77f);
                path.lineTo(s * 0.65f, s * 0.45f);
                path.lineTo(s * 0.78f, s * 0.77f);
                path.moveTo(s * 0.57f, s * 0.67f);
                path.lineTo(s * 0.73f, s * 0.67f);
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
            case CAMERA:
                rect.set(s * 0.2f, s * 0.3f, s * 0.8f, s * 0.74f);
                canvas.drawRoundRect(rect, s * 0.09f, s * 0.09f, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.53f, s * 0.13f, stroke);
                path.moveTo(s * 0.36f, s * 0.3f);
                path.lineTo(s * 0.42f, s * 0.22f);
                path.lineTo(s * 0.58f, s * 0.22f);
                path.lineTo(s * 0.64f, s * 0.3f);
                canvas.drawPath(path, stroke);
                break;
            case BOLT:
                path.moveTo(s * 0.55f, s * 0.2f);
                path.lineTo(s * 0.31f, s * 0.53f);
                path.lineTo(s * 0.49f, s * 0.53f);
                path.lineTo(s * 0.44f, s * 0.8f);
                path.lineTo(s * 0.69f, s * 0.47f);
                path.lineTo(s * 0.51f, s * 0.47f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case TOP:
                path.moveTo(s * 0.26f, s * 0.26f);
                path.lineTo(s * 0.74f, s * 0.26f);
                path.moveTo(s * 0.5f, s * 0.76f);
                path.lineTo(s * 0.5f, s * 0.38f);
                path.moveTo(s * 0.33f, s * 0.52f);
                path.lineTo(s * 0.5f, s * 0.36f);
                path.lineTo(s * 0.67f, s * 0.52f);
                canvas.drawPath(path, stroke);
                break;
            case PALETTE:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.29f, stroke);
                canvas.drawCircle(s * 0.38f, s * 0.45f, s * 0.05f, fill);
                canvas.drawCircle(s * 0.5f, s * 0.36f, s * 0.05f, fill);
                canvas.drawCircle(s * 0.62f, s * 0.45f, s * 0.05f, fill);
                canvas.drawCircle(s * 0.56f, s * 0.63f, s * 0.07f, stroke);
                break;
            case BAR:
                rect.set(s * 0.28f, s * 0.2f, s * 0.72f, s * 0.8f);
                canvas.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke);
                path.moveTo(s * 0.4f, s * 0.67f);
                path.lineTo(s * 0.6f, s * 0.67f);
                canvas.drawPath(path, stroke);
                break;
            case SWIPE:
                path.moveTo(s * 0.2f, s * 0.5f);
                path.lineTo(s * 0.8f, s * 0.5f);
                path.moveTo(s * 0.34f, s * 0.36f);
                path.lineTo(s * 0.2f, s * 0.5f);
                path.lineTo(s * 0.34f, s * 0.64f);
                path.moveTo(s * 0.66f, s * 0.36f);
                path.lineTo(s * 0.8f, s * 0.5f);
                path.lineTo(s * 0.66f, s * 0.64f);
                canvas.drawPath(path, stroke);
                break;
            case LINK:
                path.moveTo(s * 0.44f, s * 0.36f);
                path.lineTo(s * 0.32f, s * 0.36f);
                rect.set(s * 0.18f, s * 0.36f, s * 0.46f, s * 0.64f);
                path.arcTo(rect, -90f, -180f, false);
                path.lineTo(s * 0.44f, s * 0.64f);
                path.moveTo(s * 0.56f, s * 0.36f);
                path.lineTo(s * 0.68f, s * 0.36f);
                rect.set(s * 0.54f, s * 0.36f, s * 0.82f, s * 0.64f);
                path.arcTo(rect, -90f, 180f, false);
                path.lineTo(s * 0.56f, s * 0.64f);
                path.moveTo(s * 0.38f, s * 0.5f);
                path.lineTo(s * 0.62f, s * 0.5f);
                canvas.drawPath(path, stroke);
                break;
            case LINES:
                path.moveTo(s * 0.24f, s * 0.29f);
                path.lineTo(s * 0.76f, s * 0.29f);
                path.moveTo(s * 0.24f, s * 0.5f);
                path.lineTo(s * 0.76f, s * 0.5f);
                path.moveTo(s * 0.24f, s * 0.71f);
                path.lineTo(s * 0.66f, s * 0.71f);
                canvas.drawPath(path, stroke);
                break;
            case SHIELD_CHECK:
                path.moveTo(s * 0.3f, s * 0.25f);
                path.lineTo(s * 0.7f, s * 0.25f);
                path.quadTo(s * 0.75f, s * 0.25f, s * 0.75f, s * 0.31f);
                path.lineTo(s * 0.75f, s * 0.62f);
                path.lineTo(s * 0.5f, s * 0.77f);
                path.lineTo(s * 0.25f, s * 0.62f);
                path.lineTo(s * 0.25f, s * 0.31f);
                path.quadTo(s * 0.25f, s * 0.25f, s * 0.3f, s * 0.25f);
                path.close();
                path.moveTo(s * 0.4f, s * 0.48f);
                path.lineTo(s * 0.48f, s * 0.56f);
                path.lineTo(s * 0.62f, s * 0.42f);
                canvas.drawPath(path, stroke);
                break;
            case WINDOW:
                rect.set(s * 0.25f, s * 0.26f, s * 0.75f, s * 0.75f);
                canvas.drawRoundRect(rect, s * 0.09f, s * 0.09f, stroke);
                path.moveTo(s * 0.25f, s * 0.42f);
                path.lineTo(s * 0.75f, s * 0.42f);
                canvas.drawPath(path, stroke);
                break;
            case FILL:
                path.moveTo(s * 0.7f, s * 0.7f);
                path.lineTo(s * 0.31f, s * 0.31f);
                path.moveTo(s * 0.57f, s * 0.31f);
                path.lineTo(s * 0.31f, s * 0.31f);
                path.lineTo(s * 0.31f, s * 0.57f);
                canvas.drawPath(path, stroke);
                break;
            case STAR:
                star(s, 0, 9);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case STAR_ADD:
                // Open at the bottom right, where the plus sign goes.
                star(s, 5, 13);
                path.moveTo(s * 0.7f, s * 0.59f);
                path.lineTo(s * 0.7f, s * 0.81f);
                path.moveTo(s * 0.59f, s * 0.7f);
                path.lineTo(s * 0.81f, s * 0.7f);
                canvas.drawPath(path, stroke);
                break;
            case GHOST:
                path.moveTo(s * 0.25f, s * 0.76f);
                path.lineTo(s * 0.25f, s * 0.48f);
                rect.set(s * 0.25f, s * 0.22f, s * 0.75f, s * 0.74f);
                path.arcTo(rect, 180f, 180f, false);
                path.lineTo(s * 0.75f, s * 0.76f);
                path.quadTo(s * 0.67f, s * 0.8f, s * 0.6f, s * 0.75f);
                path.quadTo(s * 0.5f, s * 0.8f, s * 0.4f, s * 0.75f);
                path.quadTo(s * 0.33f, s * 0.8f, s * 0.25f, s * 0.76f);
                path.close();
                path.moveTo(s * 0.42f, s * 0.43f);
                path.lineTo(s * 0.42f, s * 0.51f);
                path.moveTo(s * 0.58f, s * 0.43f);
                path.lineTo(s * 0.58f, s * 0.51f);
                canvas.drawPath(path, stroke);
                break;
            case BAG:
                rect.set(s * 0.23f, s * 0.34f, s * 0.77f, s * 0.76f);
                canvas.drawRoundRect(rect, s * 0.09f, s * 0.09f, stroke);
                rect.set(s * 0.37f, s * 0.23f, s * 0.63f, s * 0.45f);
                path.arcTo(rect, 180f, 180f, true);
                canvas.drawPath(path, stroke);
                break;
            case POWER:
                rect.set(s * 0.25f, s * 0.26f, s * 0.75f, s * 0.76f);
                path.arcTo(rect, -58f, 296f, true);
                path.moveTo(s * 0.5f, s * 0.22f);
                path.lineTo(s * 0.5f, s * 0.48f);
                canvas.drawPath(path, stroke);
                break;
            case HEX:
                path.moveTo(s * 0.5f, s * 0.21f);
                path.lineTo(s * 0.75f, s * 0.355f);
                path.lineTo(s * 0.75f, s * 0.645f);
                path.lineTo(s * 0.5f, s * 0.79f);
                path.lineTo(s * 0.25f, s * 0.645f);
                path.lineTo(s * 0.25f, s * 0.355f);
                path.close();
                canvas.drawPath(path, stroke);
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.11f, stroke);
                break;
            case ARROW_DOWN:
                path.moveTo(s * 0.39f, s * 0.24f);
                path.lineTo(s * 0.61f, s * 0.24f);
                path.lineTo(s * 0.61f, s * 0.48f);
                path.lineTo(s * 0.76f, s * 0.48f);
                path.lineTo(s * 0.5f, s * 0.77f);
                path.lineTo(s * 0.24f, s * 0.48f);
                path.lineTo(s * 0.39f, s * 0.48f);
                path.close();
                canvas.drawPath(path, stroke);
                break;
            case COOKIE:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.29f, stroke);
                canvas.drawCircle(s * 0.41f, s * 0.41f, s * 0.045f, fill);
                canvas.drawCircle(s * 0.6f, s * 0.45f, s * 0.045f, fill);
                canvas.drawCircle(s * 0.46f, s * 0.61f, s * 0.045f, fill);
                break;
            default:
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.27f, stroke);
                path.moveTo(s * 0.25f, s * 0.5f);
                path.lineTo(s * 0.75f, s * 0.5f);
                canvas.drawPath(path, stroke);
                rect.set(s * 0.38f, s * 0.23f, s * 0.62f, s * 0.77f);
                canvas.drawOval(rect, stroke);
                break;
        }
    }
}
