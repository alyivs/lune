package app.lune;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The download notice sits at the top in eight looks: "minimal" (one line), "aurora"
 * (soft ribbons), "hologram" (neon panel), "prism" (glass panels), "moon" (a moon that
 * fills), "kitty" (a sitting cat), "orbit" (a moon circling the picture) and "eclipse"
 * (a shadow that slides off the light). It goes away by itself and, on tap, opens the list.
 */
final class DownloadNotice {
    static final String[] STAYS = {"3 seconds", "5 seconds", "10 seconds", "until done", "fixed"};
    private static final long[] MS = {3000, 5000, 10000};

    private static View shown;
    private static final android.util.LruCache<String, Bitmap> PICS = new android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };
    private static final java.util.Set<String> ASKED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newFixedThreadPool(3);

    private DownloadNotice() {
    }

    /** The picture already in memory: ours, or the one the images picker just showed. */
    static Bitmap ready(Downloader.Item it) {
        Bitmap b = PICS.get(String.valueOf(it.id));
        return b == null && it.thumb != null ? LibrarySheet.cachedThumb(it.thumb) : b;
    }

    /** Fetches the picture for a batch file; done runs (off the screen) when it arrives. */
    private static void load(android.content.Context app, Downloader.Item it, Runnable done) {
        if (it.id < 0 || ready(it) != null) {
            return;
        }
        String name = it.name.toLowerCase(java.util.Locale.ROOT);
        boolean image = it.mime.startsWith("image/") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")
                || name.endsWith(".gif") || name.endsWith(".webp") || name.endsWith(".avif") || name.endsWith(".bmp") || name.endsWith(".heic");
        boolean video = it.mime.startsWith("video/") || name.endsWith(".mp4") || name.endsWith(".webm") || name.endsWith(".mkv") || name.endsWith(".mov");
        boolean saved = it.state == 1 && !it.uri.isEmpty() && (image || video);
        String key = String.valueOf(it.id);
        String web = it.thumb != null ? it.thumb : image ? it.src : null;
        String ua = it.ua, ref = it.ref, uri = it.uri;
        if (!saved && (web == null || !web.startsWith("http"))) {
            return;
        }
        // one attempt at a time; if the network fails, tries again when the file is saved
        if (!ASKED.add(key + (saved ? "+" : "-"))) {
            return;
        }
        IO.execute(() -> {
            Bitmap b = null;
            try {
                if (saved) {
                    b = app.getContentResolver().loadThumbnail(android.net.Uri.parse(uri), new android.util.Size(320, 320), null);
                }
            } catch (Exception ignored) {
            }
            if (b == null && web != null && web.startsWith("http")) {
                try {
                    byte[] data = PageFetch.fetch(web, ua, ref, null, 8 * 1024 * 1024);
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    o.inSampleSize = 1;
                    while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 240) {
                        o.inSampleSize *= 2;
                    }
                    o.inJustDecodeBounds = false;
                    b = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
                } catch (java.io.IOException | RuntimeException ignored) {
                }
            }
            if (b != null) {
                PICS.put(key, b);
                done.run();
            }
        });
    }

    /** The picture (or an arrow) inside the ring that closes. */
    private static final class Dot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Matrix m = new android.graphics.Matrix();
        private final float u;
        private Downloader.Item item;
        private Bitmap sample;
        /** Bitmap and size already skinned: the notice updates four times a second and used to recreate it each time. */
        private android.graphics.BitmapShader skin;
        private Bitmap skinOf;
        private int skinW = -1, skinH = -1;
        Dot(android.content.Context c) {
            super(c);
            u = Ui.dp(c, 1);
        }

        void set(Downloader.Item it) {
            if (it == item) {
                return;
            }
            item = it;
            invalidate();
        }

        private Bitmap picture() {
            if (item == null) {
                return null;
            }
            if (item.id >= 0) {
                return ready(item);
            }
            if (Ui.THUMBS.length == 0) {
                return fallback();
            }
            if (sample == null) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 2;
                // no inScaled: the 320 px thumbnail became ~840 px just from screen density.
                o.inScaled = false;
                sample = android.graphics.BitmapFactory.decodeResource(getResources(), Ui.THUMBS[0], o);
            }
            return sample;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            Bitmap b = picture();
            if (b != null) {
                if (skin == null || skinOf != b || skinW != (int) w || skinH != (int) h) {
                    skin = new android.graphics.BitmapShader(b,
                            android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                    skinOf = b;
                    skinW = (int) w;
                    skinH = (int) h;
                }
                float scale = Math.max(w / b.getWidth(), h / b.getHeight());
                m.setScale(scale, scale);
                m.postTranslate((w - b.getWidth() * scale) / 2f, (h - b.getHeight() * scale) * 0.25f);
                skin.setLocalMatrix(m);
                p.setShader(skin);
                float round = w > 30 * u ? w / 2f : w * 0.22f;
                c.drawRoundRect(0, 0, w, h, round, round, p);
                p.setShader(null);
            } else {
                p.setColor(Ui.DIM);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(15 * u);
                c.drawText("⇣", w / 2f, h / 2f - (p.ascent() + p.descent()) / 2f, p);
            }
        }
    }

    /** The progress line at the base of the tag. */
    private static final class Line extends View {
        private final Paint p = new Paint();
        private float part;
        private boolean bad;
        private android.graphics.LinearGradient grad;
        private float gradW = -1f;
        private boolean gradBad;

        Line(android.content.Context c) {
            super(c);
        }

        void set(float v, boolean bad) {
            if (part == v && this.bad == bad) {
                return;
            }
            part = v;
            this.bad = bad;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            p.setShader(null);
            p.setColor(Ui.a(Ui.TEXT, 0x24));
            c.drawRoundRect(0, 0, w, h, h / 2f, h / 2f, p);
            if (part <= 0f) return;
            if (grad == null || gradW != w || gradBad != bad) {
                gradW = w;
                gradBad = bad;
                grad = new android.graphics.LinearGradient(0, 0, w, 0,
                        new int[]{bad ? 0xFFF38BA8 : Ui.HONEY, bad ? 0xFFF38BA8 : Ui.BLUSH}, null, android.graphics.Shader.TileMode.CLAMP);
            }
            p.setShader(grad);
            float fw = Math.max(h, w * part);
            c.drawRoundRect(0, 0, fw, h, h / 2f, h / 2f, p);
            p.setShader(null);
            p.setColor(bad ? 0xFFF38BA8 : Ui.BLUSH);
            c.drawCircle(fw, h / 2f, h * 0.85f, p);
        }
    }

    static final String[] LOOKS = {"minimal", "aurora", "hologram", "prism", "moon", "kitty", "orbit", "eclipse"};

    /** 0 minimal, 1 aurora, 2 hologram, 3 prism, 4 moon, 5 onward the SceneNotice little scenes. */
    static int look(android.content.Context c) {
        return Math.max(0, Math.min(LOOKS.length - 1, Store.num(c, "dl_tag8", 7)));
    }

    private static android.graphics.Bitmap demoBitmap;
    /** Tiny placeholder reused when there are no thumbnails installed (used to allocate an 8x8 bitmap per draw). */
    private static android.graphics.Bitmap missingBitmap;

    private static android.graphics.Bitmap fallback() {
        if (missingBitmap == null) {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
            b.eraseColor(Ui.BAR);
            missingBitmap = b;
        }
        return missingBitmap;
    }

    /** Thumbnail used by the notice preview; decoded only once, not on every update. */
    private static android.graphics.Bitmap demoPic(android.content.Context c) {
        if (demoBitmap == null) {
            if (Ui.THUMBS.length == 0) {
                demoBitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
                demoBitmap.eraseColor(Ui.BAR);
                return demoBitmap;
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            // no inScaled: the thumbnail is 320 px; screen density would blow the bitmap up for nothing.
            o.inScaled = false;
            demoBitmap = android.graphics.BitmapFactory.decodeResource(c.getResources(), Ui.THUMBS[0], o);
        }
        return demoBitmap;
    }

    /** Water rising behind the card: two waves, at the height of what already arrived. */
    private static final class Tide extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final float u;
        private float target, now;
        private boolean bad;
        /** Horizontal gradients: the same for every drop height, so they only change with size/bad/theme. */
        private android.graphics.LinearGradient grad0, grad1;
        private float gradW = -1f;
        private boolean gradBad;
        private int gradTheme = -1;

        Tide(android.content.Context c) {
            super(c);
            u = Ui.dp(c, 1);
        }

        void set(float v, boolean bad) {
            if (target == v && this.bad == bad) {
                return;
            }
            target = v;
            this.bad = bad;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            now += (target - now) * 0.08f;
            if (Math.abs(target - now) < 0.003f) {
                now = target;
            }
            // full, the water goes past the top and the wave calms down
            float level = h * (1f - now) - 6 * u * now;
            float high = 3.5f * u * (1f - now * now) + 0.4f * u;
            float t = (android.os.SystemClock.uptimeMillis() % 2400L) / 2400f * (float) (Math.PI * 2);
            // aurora ribbons: soft diagonal bands that brighten as the download grows
            float glow = 0.25f + 0.75f * now;
            int[] bandCols = {Ui.a(Ui.HONEY, (int) (0x4D * glow)), Ui.a(Ui.BLUSH, (int) (0x38 * glow)), Ui.a(Ui.TEXT, (int) (0x24 * glow))};
            float[] bandThick = {10 * u, 7 * u, 5 * u};
            for (int k = 0; k < bandCols.length; k++) {
                int col = bandCols[k];
                float thick = bandThick[k];
                float baseY = level * (0.45f + k * 0.22f) + k * 3 * u;
                float amp = (2.5f + k * 1.5f) * u * (0.4f + glow);
                path.reset();
                for (float x = -8 * u; x <= w + 8 * u; x += 8 * u) {
                    double ph = x / Math.max(1f, w) * Math.PI * (1.1f + k * 0.35f)
                            + (k == 1 ? -t : t) * (1f - k * 0.25f) + k * 2.1f;
                    float y = baseY + (float) Math.sin(ph) * amp + x * 0.045f;
                    if (x <= -8 * u) path.moveTo(x, y); else path.lineTo(x, y);
                }
                for (float x = w + 8 * u; x >= -8 * u; x -= 8 * u) {
                    double ph = x / Math.max(1f, w) * Math.PI * (1.1f + k * 0.35f)
                            + (k == 1 ? -t : t) * (1f - k * 0.25f) + k * 2.1f;
                    float y = baseY + (float) Math.sin(ph) * amp + x * 0.045f + thick;
                    path.lineTo(x, y);
                }
                path.close();
                p.setColor(col);
                c.drawPath(path, p);
            }
            if ((now < 0.999f || Math.abs(target - now) > 0f) && isAttachedToWindow()) {
                postInvalidateDelayed(32);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            invalidate();
        }
    }

    private static boolean looping;
    /** Only downloads with an id above this one count in the notice (the batch that just started). */
    private static int baseId;
    /** The batch the notice counts still has something downloading (seen in the notice's last cycle). */
    private static boolean batchLive;

    /** Shows the real notice, on a stage, repeating a fake download (to choose by looking). */
    static void preview(MainActivity act, FrameLayout stage) {
        looping = true;
        baseId = -2;
        newFake();
        show(act, stage);
    }

    static void stopPreview() {
        looping = false;
        hide();
    }

    private static void newFake() {
        fake = new Downloader.Item(-1, "photo.jpg");
        fake.total = 8L * 1024 * 1024;
        fake.mime = "image/jpeg";
        fakeFrom = android.os.SystemClock.elapsedRealtime();
    }

    private static Downloader.Item fake;
    private static long fakeFrom;

    /** A fake six-second download, to see the chosen format. */
    static void demo(MainActivity act, FrameLayout host) {
        fake = new Downloader.Item(-1, "photo.jpg");
        fake.total = 8L * 1024 * 1024;
        fake.mime = "image/jpeg";
        fakeFrom = android.os.SystemClock.elapsedRealtime();
        show(act, host);
    }

    private static List<Downloader.Item> source(android.content.Context c) {
        if (fake == null) {
            return Downloader.items(c);
        }
        float part = (android.os.SystemClock.elapsedRealtime() - fakeFrom) / 6000f;
        fake.done = (long) (fake.total * Math.max(0f, Math.min(1f, part)));
        fake.state = part >= 1f ? 1 : 0;
        List<Downloader.Item> one = new java.util.ArrayList<>();
        one.add(fake);
        return one;
    }

    static void hide() {
        fake = null;
        if (shown != null && shown.getParent() instanceof android.view.ViewGroup) {
            View v = shown;
            v.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                if (v.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) v.getParent()).removeView(v);
                }
            });
        }
        shown = null;
        Downloader.watcher = null;
    }

    /** A real download started. */
    static void start(MainActivity act, FrameLayout host) {
        fake = null;
        // Several at once: the notice already on screen stays and starts counting the whole batch,
        // but only while the batch is still downloading. If the previous one finished, the count restarts from zero.
        if (shown != null && shown.getParent() != null && Downloader.running() > 1 && batchLive) {
            return;
        }
        List<Downloader.Item> now = Downloader.items(act);
        int firstLive = Integer.MAX_VALUE;
        for (Downloader.Item it : now) {
            if (it.state == 0) {
                firstLive = Math.min(firstLive, it.id);
            }
        }
        baseId = firstLive != Integer.MAX_VALUE ? firstLive - 1 : now.isEmpty() ? 0 : now.get(0).id - 1;
        batchLive = true;
        show(act, host);
    }

    private static void show(MainActivity act, FrameLayout host) {
        if (host == null) {
            return;
        }
        if (shown != null && shown.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) shown.getParent()).removeView(shown);
        }
        int stay = Math.max(0, Math.min(4, Store.noticeStay(act)));
        // Ticks are dropped when the notice leaves the window; while detached the delayed post would just pile up.
        final Runnable[] onDetach = new Runnable[1];
        FrameLayout box = new FrameLayout(act) {
            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                if (onDetach[0] != null) {
                    removeCallbacks(onDetach[0]);
                }
            }
        };
        TextView side = Ui.label(act, "", 13, Ui.TEXT);
        side.setSingleLine();
        side.setMinWidth(Ui.dp(act, 40));
        side.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 4), 0);
        Dot dot = new Dot(act);
        Line line = new Line(act);

        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 6));
        row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)));
        row.addView(side);

        LinearLayout tag = new LinearLayout(act);
        tag.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable tagBg = Ui.round(Ui.a(Ui.BAR, 0xF2), Ui.dp(act, 18));
        tagBg.setStroke(Math.max(1, Ui.dp(act, 1) / 2), Ui.a(Ui.TEXT, 0x1A));
        tag.setBackground(tagBg);
        tag.setClipToOutline(true);
        tag.addView(row, new LinearLayout.LayoutParams(-2, -2));
        // the line doesn't enter the width measurement: it follows the one of the row above
        tag.addView(line, new LinearLayout.LayoutParams(-1, Math.max(2, Ui.dp(act, 2))));
        boolean big = look(act) == 1 && !Store.simple(act);
        HoloNotice holo = look(act) == 2 && !Store.simple(act) ? new HoloNotice(act) : null;
        ChaosNotice chaos = look(act) == 3 && !Store.simple(act) ? new ChaosNotice(act) : null;
        CuteNotice cute = look(act) == 4 && !Store.simple(act) ? new CuteNotice(act) : null;
        SceneNotice scene = Store.simple(act) ? null : SceneNotice.of(act, look(act));
        Tide tide = new Tide(act);
        TextView name = Ui.label(act, "", 13, Ui.TEXT);
        TextView sub = Ui.label(act, "", 10, Ui.DIM);
        if (big) {
            name.setTypeface(Ui.medium());
            name.setSingleLine();
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            sub.setSingleLine();
            name.setGravity(Gravity.START);
            sub.setGravity(Gravity.START);
            row.removeAllViews();
            row.setPadding(Ui.dp(act, 6), 0, Ui.dp(act, 16), 0);
            row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 40)));
            LinearLayout words = new LinearLayout(act);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
            words.addView(name);
            words.addView(sub);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            side.setTextSize(17);
            side.setMinWidth(0);
            side.setPadding(0, 0, 0, 0);
            side.setTypeface(Ui.sansLight());
            row.addView(side);
            FrameLayout card = new FrameLayout(act);
            android.graphics.drawable.GradientDrawable shell = Ui.round(Ui.BAR, Ui.dp(act, 26));
            shell.setStroke(Math.max(1, Ui.dp(act, 1) / 2), Ui.a(Ui.TEXT, 0x1C));
            card.setBackground(shell);
            card.setClipToOutline(true);
            card.setElevation(Ui.dp(act, 6));
            card.addView(tide, new FrameLayout.LayoutParams(-1, -1));
            tag.removeView(row);
            card.addView(row, new FrameLayout.LayoutParams(-1, -1));
            box.addView(card, new FrameLayout.LayoutParams(-1, Ui.dp(act, 52)));
        } else if (holo != null) {
            box.addView(holo, new FrameLayout.LayoutParams(-1, Ui.dp(act, 68)));
        } else if (scene != null) {
            box.addView(scene, new FrameLayout.LayoutParams(-1, Ui.dp(act, scene.tall())));
        } else if (cute != null) {
            box.addView(cute, new FrameLayout.LayoutParams(-1, Ui.dp(act, 118)));
        } else if (chaos != null) {
            box.addView(chaos, new FrameLayout.LayoutParams(-1, Ui.dp(act, 124)));
        } else {
            box.addView(tag, new FrameLayout.LayoutParams(-2, -2));
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(scene != null ? Ui.dp(act, scene.wide()) : cute != null ? Ui.dp(act, 160) : chaos != null ? Ui.dp(act, 180) : holo != null ? Ui.dp(act, 276) : big ? Ui.dp(act, 252) : -2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(act, looping ? 16 : 10);

        long born = android.os.SystemClock.elapsedRealtime();
        final android.content.Context app = act.getApplicationContext();
        final android.view.animation.Interpolator ease = new android.view.animation.DecelerateInterpolator(2f);
        long[] doneAt = {0};
        long[] lastT = {0};
        long[] lastB = {0};
        long[] speed = {0};
        // Lists and Runnable reused: the notice redraws four times a second and doesn't need to create others every turn.
        final java.util.ArrayList<Downloader.Item> items = new java.util.ArrayList<>();
        final java.util.ArrayList<Downloader.Item> running = new java.util.ArrayList<>();
        // Last text put in each label (name, sub, side, shown side): the notice ticks four times a second and an unchanged TextView would relayout for nothing.
        final String[] lastText = new String[4];
        final Runnable redrawDot = dot::postInvalidate;
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            items.clear();
            for (Downloader.Item it : source(act)) {
                if (it.id > baseId) {
                    items.add(it);
                }
            }
            if (items.isEmpty()) {
                hide();
                return;
            }
            // Progress is for the whole batch: finished ones count fully, downloading ones count the piece that already came.
            Downloader.Item cur = null;
            int live = 0, bad = 0, ok = 0, count = items.size();
            long done = 0;
            float frac = 0f;
            for (Downloader.Item it : items) {
                if (it.state == 0) {
                    live++;
                    done += it.done;
                    frac += it.total > 0 ? Math.min(1f, it.done / (float) it.total) : 0f;
                    if (cur == null) {
                        cur = it;
                    }
                } else if (it.state == 1) {
                    ok++;
                    done += it.total;
                    frac += 1f;
                } else {
                    bad++;
                }
            }
            running.clear();
            for (int i = items.size() - 1; i >= 0; i--) {
                Downloader.Item it = items.get(i);
                if (it.state == 0 && it.done > 0) {
                    running.add(it);
                }
            }
            if (!running.isEmpty()) {
                cur = running.get((int) (android.os.SystemClock.uptimeMillis() / 700 % running.size()));
            } else {
                // nobody has started receiving yet: the next in the queue; no queue, the one that finished last
                for (int i = items.size() - 1; i >= 0; i--) {
                    if (items.get(i).state == 0) {
                        cur = items.get(i);
                        break;
                    }
                }
                if (cur == null) {
                    cur = items.get(0);
                }
            }
            long total = count == 1 && cur.total > 0 ? cur.total : 0;
            boolean unknown = live > 0 && (count == 1 ? cur.total <= 0 : done == 0);
            float part = Math.min(1f, frac / count);
            batchLive = live > 0;
            boolean simple = Store.simple(act);
            if (!simple) {
                load(app, cur, redrawDot);
                int ahead = 0;
                for (int i = items.size() - 1; i >= 0; i--) {
                    Downloader.Item it = items.get(i);
                    if (it.state == 0 && ahead++ < 6) {
                        load(app, it, redrawDot);
                    }
                }
            }
            dot.set(simple ? null : cur);
            line.set(unknown ? 0.25f : part, bad > 0);
            tide.set(unknown ? 0.25f : part, bad > 0);
            String nameNow = count > 1 ? (live > 0 ? "⇣ " : "✓ ") + count : cur.name.isEmpty() ? "…" : cur.name;
            if (!nameNow.equals(lastText[0])) {
                lastText[0] = nameNow;
                name.setText(nameNow);
            }
            String subNow = (Downloader.paused() && live > 0 ? "⏸ " : "") + DownloadNote.size(done) + (live > 0 && total > 0 ? " / " + DownloadNote.size(total) : "");
            if (!subNow.equals(lastText[1])) {
                lastText[1] = subNow;
                sub.setText(subNow);
            }
            String sideShown = lastText[2] == null ? "" : lastText[2];
            if (scene != null) {
                Bitmap pic = cur.id >= 0 ? ready(cur) : demoPic(act);
                scene.bytes = DownloadNote.size(done) + (live > 0 && total > 0 ? "/" + DownloadNote.size(total) : "");
                scene.set(pic, sideShown, unknown ? 0.25f : part, bad > 0, live == 0);
            }
            if (cute != null) {
                Bitmap pic = cur.id >= 0 ? ready(cur) : demoPic(act);
                cute.set(pic, sideShown, unknown ? 0.25f : part, bad > 0, live == 0);
            }
            if (chaos != null) {
                Bitmap pic = cur.id >= 0 ? ready(cur) : demoPic(act);
                chaos.set(pic, sideShown, unknown ? 0.25f : part, bad > 0, live == 0);
            }
            if (holo != null) {
                Bitmap pic = cur.id >= 0 ? ready(cur) : demoPic(act);
                holo.set(pic, nameNow, subNow, sideShown,
                        unknown ? 0.25f : part, bad > 0, live == 0);
            }
            // on the right only the essentials: how much is left, how many came or the size
            String sideNow = live > 0 ? Downloader.paused() ? "⏸" : count > 1 ? ok + "/" + count : unknown ? DownloadNote.size(done) : (int) (part * 100) + "%"
                    : bad > 0 ? "✕" : "✓";
            if (!sideNow.equals(lastText[2])) {
                lastText[2] = sideNow;
                side.setText(sideNow);
            }
            long now = android.os.SystemClock.elapsedRealtime();
            if (live == 0 && doneAt[0] == 0) {
                doneAt[0] = now;
            }
            if (live > 0) {
                doneAt[0] = 0;
            }
            if (shown != box) {
                return;
            }
            if (looping) {
                if (live == 0 && doneAt[0] != 0 && now >= doneAt[0] + 1800) {
                    newFake();
                    doneAt[0] = 0;
                    lastT[0] = 0;
                    speed[0] = 0;
                }
                box.removeCallbacks(tick[0]);
                box.postDelayed(tick[0], 250);
                return;
            }
            long next = 250;
            if (stay != 4) {
                long end = Long.MAX_VALUE;
                if (stay < 3) {
                    end = born + MS[stay];
                }
                if (doneAt[0] != 0) {
                    end = Math.min(end, doneAt[0] + (bad > 0 ? 5000 : 1500));
                }
                if (now >= end) {
                    hide();
                    return;
                }
                next = Math.max(50, Math.min(next, end - now));
            }
            // Live: rereads progress 4 times a second, like the browser/'s.
            box.removeCallbacks(tick[0]);
            if (!box.isAttachedToWindow() && box.isLaidOut()) {
                return;
            }
            if (live > 0 || stay != 4) {
                box.postDelayed(tick[0], next);
            }
        };
        onDetach[0] = tick[0];
        box.setOnClickListener(v -> {
            if (looping) {
                return;
            }
            hide();
            Library.show(act, 2);
        });
        box.setAlpha(0f);
        box.setTranslationY(-Ui.dp(act, 60));
        host.addView(box, lp);
        box.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(ease).start();
        shown = box;
        Downloader.watcher = tick[0];
        tick[0].run();
    }
}
