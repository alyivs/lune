package app.lune;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import java.util.List;

/**
 * The download notice at the top, in one of the SceneNotice looks. It goes away by itself and, on tap, opens the list.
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
        // one attempt at a time; if the network fails, tries again when the file is saved (set capped: ids grow forever)
        if (ASKED.size() > 512) {
            ASKED.clear();
        }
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

    static final String[] LOOKS = SceneNotice.NAMES;

    static int look(android.content.Context c) {
        return Math.max(0, Math.min(LOOKS.length - 1, Store.num(c, "dl_tag10", 0)));
    }

    private static Bitmap demoBitmap;

    /** Picture used by the notice preview, decoded only once; null when no thumbnail is installed. */
    static Bitmap demoPic(android.content.Context c) {
        if (demoBitmap == null && Ui.THUMBS.length > 0) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            // no inScaled: the thumbnail is 320 px; screen density would blow the bitmap up for nothing.
            o.inScaled = false;
            demoBitmap = android.graphics.BitmapFactory.decodeResource(c.getResources(), Ui.THUMBS[0], o);
        }
        return demoBitmap;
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
            Runnable away = () -> {
                if (v.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) v.getParent()).removeView(v);
                }
            };
            if (SceneNotice.motion(v.getContext())) {
                v.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).translationY(-Ui.dp(v.getContext(), 30)).setDuration(220)
                        .setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(away).start();
            } else {
                away.run();
            }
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
        final boolean simple = Store.simple(act);
        // simple mode: always the discreet one, without a picture and without animation
        final SceneNotice scene = SceneNotice.of(act, simple ? 5 : look(act));
        final boolean motion = SceneNotice.motion(act);
        if (!motion) {
            scene.calm();
        }
        box.setClipChildren(false);
        box.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(act, scene.wide()), Ui.dp(act, scene.tall()), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(act, looping ? 20 : 12);

        long born = android.os.SystemClock.elapsedRealtime();
        final android.content.Context app = act.getApplicationContext();
        long[] doneAt = {0};
        long[] lastT = {0};
        long[] lastB = {0};
        long[] speed = {0};
        // Lists and Runnable reused: the notice redraws four times a second and doesn't need to create others every turn.
        final java.util.ArrayList<Downloader.Item> items = new java.util.ArrayList<>();
        final java.util.ArrayList<Downloader.Item> running = new java.util.ArrayList<>();
        final Runnable[] redraw = new Runnable[1];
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
            if (!simple) {
                load(app, cur, redraw[0]);
                int ahead = 0;
                for (int i = items.size() - 1; i >= 0; i--) {
                    Downloader.Item it = items.get(i);
                    if (it.state == 0 && ahead++ < 6) {
                        load(app, it, redraw[0]);
                    }
                }
            }
            String title = count > 1 ? count + " files" : cur.name.isEmpty() ? "Download" : cur.name;
            String size = DownloadNote.size(done) + (live > 0 && total > 0 ? " / " + DownloadNote.size(total) : "");
            // the number: how much is left, how many came or, without a known size, what already came
            String number = live > 0 ? Downloader.paused() ? "Paused" : count > 1 ? ok + "/" + count : unknown ? "…" : (int) (part * 100) + "%"
                    : bad > 0 ? "Failed" : "Saved";
            scene.set(simple ? null : cur.id >= 0 ? ready(cur) : demoPic(act), title, size, number, unknown ? 0.25f : part, bad > 0, live > 0);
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
        // the picture arrived: rereads right away
        redraw[0] = () -> box.post(tick[0]);
        onDetach[0] = tick[0];
        box.setOnClickListener(v -> {
            if (looping) {
                return;
            }
            hide();
            Library.show(act, 2);
        });
        host.addView(box, lp);
        if (motion) {
            // drops in small, with a light bounce
            box.setAlpha(0f);
            box.setScaleX(0.5f);
            box.setScaleY(0.5f);
            box.setTranslationY(-Ui.dp(act, 48));
            box.animate().alpha(1f).setDuration(420).scaleX(1f).scaleY(1f).translationY(0f)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
        }
        shown = box;
        Downloader.watcher = tick[0];
        tick[0].run();
    }
}
