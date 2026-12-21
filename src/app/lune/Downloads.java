package app.lune;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Download manager: a sheet with a photo, each file with thumbnail, progress and actions. */
final class Downloads {
    /** Thumbnails in memory, 8 MB is enough and 80 large thumbnails don't weigh 30 MB on the heap. */
    private static final LruCache<String, Bitmap> THUMBS = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };
    /** Thumbnails already queued or that failed for good: the 160 ms redraw doesn't queue them again. */
    private static final java.util.Set<String> LOADING = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private static final java.util.Set<String> FAILED = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private static final ExecutorService IO = Executors.newFixedThreadPool(4);
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Last structure drawn for each list: while only progress changes, updates it in place. */
    private static final java.util.WeakHashMap<View, Live> LIVE = new java.util.WeakHashMap<>();

    private Downloads() {
    }

    /** Frees the thumbnails in memory when the system asks. */
    static void trim() {
        THUMBS.evictAll();
        if (LOADING.isEmpty()) {
            FAILED.clear();
        }
    }

    /** Draws the downloads in list (the downloads sheet and the library tab both use the same). Returns how many are downloading. */
    static int fill(MainActivity act, LinearLayout list, boolean compact, long[] last, Runnable redraw) {
        List<Downloader.Item> all = Downloader.items(act);
        // With hundreds, only draws the start of the list (the rest keeps downloading and counting): 300 rows at once froze the screen.
        final int CAP = 60;
        // The ones actually downloading (the oldest in the queue) come first; then the newest done ones.
        List<Downloader.Item> liveL = new java.util.ArrayList<>();
        List<Downloader.Item> rest = new java.util.ArrayList<>();
        for (Downloader.Item it : all) {
            (it.state == 0 ? liveL : rest).add(it);
        }
        java.util.Collections.sort(liveL, (x, y) -> Integer.compare(x.id, y.id));
        List<Downloader.Item> items = new java.util.ArrayList<>(liveL.subList(0, Math.min(liveL.size(), 25)));
        items.addAll(rest.subList(0, Math.min(rest.size(), Math.max(0, CAP - items.size()))));
        int hidden = all.size() - items.size();
        int live = 0;
        int failed = 0;
        for (Downloader.Item it : all) {
            if (it.state == 0) {
                live++;
            } else if (it.state == 2) {
                failed++;
            }
        }
        StringBuilder kb = new StringBuilder(64 + items.size() * 24);
        kb.append(compact ? 'c' : 'f').append('|').append(hidden).append('|').append(live).append('|').append(failed).append('|').append(all.size());
        long nowMs = System.currentTimeMillis();
        for (Downloader.Item it : items) {
            kb.append(it.id).append(':').append(it.state).append(':').append(it.mime).append(':').append(it.uri)
                    .append(':').append(it.name.length()).append(':').append(it.name);
            if (it.state == 1) {
                kb.append(':').append(day(it.time)).append(':').append((nowMs - it.time) / 60000);
            }
            kb.append(';');
        }
        String key = kb.toString();
        Live old = LIVE.get(list);
        if (old != null && key.equals(old.key)) {
            // Only progress changed: updates numbers and bars of active rows and the summary in place.
            old.update(items, all, last);
            list.removeCallbacks(redraw);
            if (live > 0) {
                list.postDelayed(redraw, 160);
            }
            return live;
        }
        Live cur = new Live();
        cur.key = key;
        cur.compact = compact;
        LIVE.put(list, cur);
        list.removeAllViews();
        if (items.isEmpty()) {
            list.addView(empty(act));
            return live;
        }
        list.removeCallbacks(redraw);
        if (live > 0) {
            list.postDelayed(redraw, 160);
        }
        if (compact) {
            for (Downloader.Item it : items) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(act, 10);
                list.addView(slim(act, it, cur), lp);
            }
            if (hidden > 0) {
                TextView more = Ui.label(act, "and " + hidden + " more way at the bottom ♡ (the list only shows the start so it doesn't lag)", 12, Ui.DIM);
                more.setPadding(0, Ui.dp(act, 16), 0, Ui.dp(act, 6));
                list.addView(more);
            }
            return live;
        }
        if (live > 0 || failed > 0) {
            list.addView(summary(act, all, last, cur));
        }
        // What still arrives comes first; the rest is organized by day, with photos and videos in a grid.
        for (Downloader.Item it : items) {
            if (it.state != 1) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(act, 8);
                list.addView(row(act, it, cur), lp);
            }
        }
        java.util.LinkedHashMap<String, java.util.List<Downloader.Item>> pics = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String, java.util.List<Downloader.Item>> files = new java.util.LinkedHashMap<>();
        for (Downloader.Item it : items) {
            if (it.state != 1) {
                continue;
            }
            String day = day(it.time);
            pics.computeIfAbsent(day, k -> new java.util.ArrayList<>());
            files.computeIfAbsent(day, k -> new java.util.ArrayList<>());
            (picture(it) ? pics : files).get(day).add(it);
        }
        for (String day : pics.keySet()) {
            TextView h = Ui.label(act, day, 15, Ui.BLUSH);
            h.setGravity(Gravity.START);
            h.setTypeface(Ui.serifItalic());
            h.setPadding(Ui.dp(act, 6), Ui.dp(act, 18), 0, Ui.dp(act, 2));
            list.addView(h);
            java.util.List<Downloader.Item> dayPics = pics.get(day);
            for (int i = 0; i < dayPics.size(); i += 3) {
                list.addView(gallery(act, dayPics.subList(i, Math.min(dayPics.size(), i + 3))));
            }
            for (Downloader.Item it : files.get(day)) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(act, 8);
                list.addView(row(act, it, cur), lp);
            }
        }
        if (hidden > 0) {
            TextView more = Ui.label(act, "and " + hidden + " more way at the bottom ♡ (the list only shows the start so it doesn't lag)", 12, Ui.DIM);
            more.setPadding(0, Ui.dp(act, 16), 0, Ui.dp(act, 6));
            list.addView(more);
        }
    
        return live;
    }

    static void show(MainActivity act) {
        show(act, false);
    }

    /** With fromSettings, back goes back to the settings menu instead of exiting everything. */
    static void show(MainActivity act, boolean fromSettings) {
        if (Downloader.items(act).isEmpty()) {
            Library.nothing(act);
            return;
        }
        Dialog d = new Dialog(act, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        android.util.DisplayMetrics dm = act.getResources().getDisplayMetrics();
        // Two ways: the full one (photo, grid by day) and the compact one (short, one row per file).
        final boolean compact = Store.flag(act, "dl_compact", false);
        int side = Ui.dp(act, 14);
        int rr = Ui.dp(act, 30);

        FrameLayout root = new FrameLayout(act);
        root.setOnClickListener(v -> d.dismiss());

        // New style: floating sheet with the theme gradient, like settings.
        final boolean fresh = !Store.flag(act, "oldsettings", false);
        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.setElevation(Ui.dp(act, 20));
        if (fresh) {
            android.graphics.drawable.GradientDrawable sg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{MainActivity.blend(Ui.BAR, Ui.ACCENT, 0.24f), MainActivity.blend(Ui.BG, Ui.ACCENT, 0.06f)});
            sg.setCornerRadius(Ui.dp(act, 32));
            sg.setStroke(Ui.dp(act, 1), Ui.a(Ui.ACCENT, 0x44));
            sheet.setBackground(sg);
            sheet.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        } else {
            sheet.setBackgroundColor(Ui.BAR);
            sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + rr, rr);
                }
            });
        }
        sheet.setClipToOutline(true);

        // Tall: the faded photo, the title and the sweep-the-list button.
        FrameLayout hero = new FrameLayout(act);
        if (fresh) {
            hero.setBackground(null);
        } else if (compact) {
            hero.setBackgroundColor(Ui.BAR);
        } else {
            hero.setBackground(Ui.backdrop(act, Ui.randomPhoto(), 0, 150));
        }
        final int hb = compact ? 11 : 10;
        View handle = new View(act);
        handle.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x66), Ui.dp(act, 2)));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(Ui.dp(act, 38), Ui.dp(act, 4), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.topMargin = Ui.dp(act, 9);
        hero.addView(handle, hp);
        LinearLayout words = new LinearLayout(act);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.label(act, "what you stole ♡", compact ? 16 : 21, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setTypeface(Ui.serif());
        TextView sub = Ui.label(act, "", compact ? 11 : 12, Ui.BLUSH);
        sub.setGravity(Gravity.START);
        sub.setTypeface(Ui.serifItalic());
        words.addView(title);
        words.addView(sub);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        wp.setMargins(side + Ui.dp(act, 6) + (fromSettings ? Ui.dp(act, 46) : 0), 0, 0, Ui.dp(act, compact ? 8 : 10));
        hero.addView(words, wp);
        if (fromSettings) {
            TextView back = Ui.label(act, "‹", 24, Ui.TEXT);
            back.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x1A), Ui.dp(act, 20)));
            back.setPadding(0, 0, 0, Ui.dp(act, 3));
            back.setOnClickListener(v -> {
                d.dismiss();
                act.reopenSettings();
            });
            Ui.press(back);
            FrameLayout.LayoutParams bk = new FrameLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 40), Gravity.BOTTOM | Gravity.START);
            bk.setMargins(side, 0, 0, Ui.dp(act, compact ? 8 : 6));
            hero.addView(back, bk);
            d.setOnKeyListener((dd, key, ev) -> {
                if (key == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                    d.dismiss();
                    act.reopenSettings();
                }
                return key == android.view.KeyEvent.KEYCODE_BACK;
            });
        }
        FrameLayout sweep = new FrameLayout(act);
        sweep.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), Ui.dp(act, 17)));
        sweep.addView(new Icons(act, Icons.TRASH, Ui.TEXT), new FrameLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18), Gravity.CENTER));
        sweep.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
            Downloader.clearFinished(act);
        });
        Ui.press(sweep);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34), Gravity.BOTTOM | Gravity.END);
        sp.setMargins(0, 0, side + Ui.dp(act, 4), Ui.dp(act, hb));
        hero.addView(sweep, sp);
        TextView gear = Ui.label(act, "⚙", 14, Ui.TEXT);
        gear.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), Ui.dp(act, 16)));
        gear.setGravity(Gravity.CENTER);
        gear.setOnClickListener(v -> noticeOptions(act));
        Ui.press(gear);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34), Gravity.BOTTOM | Gravity.END);
        gp.setMargins(0, 0, side + Ui.dp(act, 46), Ui.dp(act, hb));
        hero.addView(gear, gp);
        // Switch the list's way (full ⇄ compact).
        TextView mode = Ui.label(act, compact ? "▦" : "▤", 14, Ui.TEXT);
        mode.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x99), Ui.dp(act, 16)));
        mode.setGravity(Gravity.CENTER);
        mode.setOnClickListener(v -> {
            Store.setFlag(act, "dl_compact", !compact);
            d.dismiss();
            show(act);
        });
        Ui.press(mode);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34), Gravity.BOTTOM | Gravity.END);
        mp.setMargins(0, 0, side + Ui.dp(act, 88), Ui.dp(act, hb));
        hero.addView(mode, mp);
        sheet.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(act, compact ? 56 : 84)));

        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(side, Ui.dp(act, 4), side, Ui.dp(act, 20));
        final int cap = dm.heightPixels * 82 / 100 - Ui.dp(act, 56);
        ScrollView sv = new ScrollView(act) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, compact ? View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST) : h);
                if (compact && getMeasuredHeight() < dm.heightPixels * 50 / 100) {
                    setMeasuredDimension(getMeasuredWidth(), Math.min(cap, dm.heightPixels * 50 / 100));
                }
            }
        };
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(list);
        sheet.addView(sv, compact ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(-1, 0, 1f));

        Runnable[] render = new Runnable[1];
        Runnable[] redraw = {() -> render[0].run()};
        long[] last = new long[3];
        render[0] = () -> {
            int live = fill(act, list, compact, last, redraw[0]);
            int total = Downloader.items(act).size();
            sub.setText(total == 0 ? "all empty around here" : total + (total == 1 ? " little find" : " little finds") + (live > 0 ? " · " + live + " arriving ✧" : " saved ♡"));
            sweep.setAlpha(total > live ? 1f : 0.35f);
        };
        render[0].run();
        // Redraws when something changes, at most twice a second.
        Downloader.listener = () -> {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - last[0] > 250) {
                last[0] = now;
                render[0].run();
            }
        };
        d.setOnDismissListener(x -> Downloader.listener = null);

        int height = compact ? dm.heightPixels * 55 / 100 : dm.heightPixels * 78 / 100;
        FrameLayout.LayoutParams shp = new FrameLayout.LayoutParams(-1, compact ? -2 : height, Gravity.BOTTOM);
        if (fresh) {
            shp.setMargins(Ui.dp(act, 12), 0, Ui.dp(act, 12), Ui.dp(act, 28));
        }
        root.addView(sheet, shp);
        d.setContentView(root);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setWindowAnimations(0);
        w.setDimAmount(0.55f);
        sheet.setTranslationY(height);
        d.show();
        sheet.animate().translationY(0f).setDuration(170).setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
    }

    /** The download notice: a stage shows the real format, live, while you choose. */
    static void noticeOptions(MainActivity act) {
        Dialog d = new Dialog(act, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        FrameLayout root = new FrameLayout(act);
        root.setOnClickListener(v -> d.dismiss());
        int side = Ui.dp(act, 16);
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.ombre(Ui.dp(act, 30), Ui.dp(act, 2)));
        card.setPadding(side, Ui.dp(act, 18), side, Ui.dp(act, 16));
        card.setClickable(true);
        TextView title = Ui.label(act, "how I let you know", 22, Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setTypeface(Ui.serif());
        card.addView(title);
        TextView sub = Ui.label(act, "look up there and choose how long it stays", 12, Ui.BLUSH);
        sub.setGravity(Gravity.START);
        sub.setTypeface(Ui.serifItalic());
        sub.setPadding(0, 0, 0, Ui.dp(act, 12));
        card.addView(sub);

        // The stage: a "screen" with a photo, where the real notice loops.
        FrameLayout stage = new FrameLayout(act);
        stage.setBackground(Ui.backdrop(act, Ui.randomPhoto(), 0, 200));
        Ui.clip(stage, Ui.dp(act, 20));
        card.addView(stage, new LinearLayout.LayoutParams(-1, Ui.dp(act, 190)));

        Runnable[] mark = new Runnable[1];
        TextView how = Ui.label(act, "how long it stays on screen", 13, Ui.DIM);
        how.setGravity(Gravity.START);
        how.setPadding(Ui.dp(act, 4), Ui.dp(act, 14), 0, Ui.dp(act, 6));
        card.addView(how);
        String[] stays = {"3s", "5s", "10s", "✓", "∞"};
        TextView[] chips = new TextView[5];
        LinearLayout chipRow = new LinearLayout(act);
        for (int i = 0; i < 5; i++) {
            int idx = i;
            TextView c = Ui.label(act, stays[i], 14, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setOnClickListener(v -> {
                Store.noticeStay(act, idx);
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                mark[0].run();
            });
            Ui.press(c);
            chips[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(act, 38), 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(act, 6);
            chipRow.addView(c, lp);
        }
        card.addView(chipRow);
        TextView words = Ui.label(act, "", 12, Ui.BLUSH);
        words.setGravity(Gravity.START);
        words.setTypeface(Ui.serifItalic());
        words.setPadding(Ui.dp(act, 4), Ui.dp(act, 6), 0, 0);
        card.addView(words);

        mark[0] = () -> {
            for (int i = 0; i < 5; i++) {
                boolean on = i == Store.noticeStay(act);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        on ? new int[]{Ui.HONEY, Ui.PINK} : new int[]{Ui.a(Ui.PANEL, 0x55), Ui.a(Ui.PANEL, 0x55)});
                g.setCornerRadius(Ui.dp(act, 19));
                chips[i].setBackground(g);
                chips[i].setTextColor(on ? Ui.BAR : Ui.TEXT);
            }
            words.setText(DownloadNotice.STAYS[Store.noticeStay(act)]);
            DownloadNotice.preview(act, stage);
        };

        TextView ok = Ui.label(act, "done ✓", 14, Ui.BAR);
        android.graphics.drawable.GradientDrawable dg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
        dg.setCornerRadius(Ui.dp(act, 24));
        ok.setBackground(dg);
        ok.setOnClickListener(v -> d.dismiss());
        Ui.press(ok);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 46));
        dp.topMargin = Ui.dp(act, 14);
        card.addView(ok, dp);

        ScrollView sv = new ScrollView(act);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(card);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(act, 340), -2, Gravity.CENTER);
        cp.setMargins(0, Ui.dp(act, 24), 0, Ui.dp(act, 24));
        root.addView(sv, cp);
        d.setContentView(root);
        d.setOnDismissListener(x -> DownloadNotice.stopPreview());
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setDimAmount(0.6f);
        d.show();
        mark[0].run();
    }

    private static boolean picture(Downloader.Item it) {
        return !it.uri.isEmpty() && (it.mime.startsWith("image/") || it.mime.startsWith("video/"));
    }

    /** A clock for "today" and another reused for the item's date: before, it was two new Calendars per row on every redraw. */
    private static final java.util.Calendar TODAY = java.util.Calendar.getInstance();
    private static final java.util.Calendar WHEN = java.util.Calendar.getInstance();
    private static final java.util.Date WHEN_DATE = new java.util.Date();
    private static final java.text.SimpleDateFormat DAY_FMT = new java.text.SimpleDateFormat("d 'de' MMMM", new java.util.Locale("pt", "BR"));
    private static long todayAt;

    /** Only on the UI thread (the list redraw). */
    private static String day(long t) {
        long now = System.currentTimeMillis();
        if (todayAt == 0 || now - todayAt > 60000 || todayAt > now) {
            todayAt = now;
            java.util.TimeZone tz = java.util.TimeZone.getDefault();
            TODAY.setTimeZone(tz);
            WHEN.setTimeZone(tz);
            DAY_FMT.setTimeZone(tz);
            TODAY.setTimeInMillis(now);
        }
        java.util.Calendar b = WHEN;
        b.setTimeInMillis(t);
        int diff = (TODAY.get(java.util.Calendar.YEAR) - b.get(java.util.Calendar.YEAR)) * 366 + TODAY.get(java.util.Calendar.DAY_OF_YEAR) - b.get(java.util.Calendar.DAY_OF_YEAR);
        if (diff <= 0) {
            return "today";
        }
        if (diff == 1) {
            return "yesterday";
        }
        WHEN_DATE.setTime(t);
        return DAY_FMT.format(WHEN_DATE);
    }

    private static void thumb(MainActivity act, ImageView iv, String uri) {
        Bitmap cached = THUMBS.get(uri);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        if (FAILED.contains(uri) || !LOADING.add(uri)) {
            return;
        }
        IO.execute(() -> {
            try {
                // As soon as it finishes, the system hasn't indexed the file yet: tries its thumbnail, then reads the file itself, and tries again.
                for (int tentativa = 0; tentativa < 3; tentativa++) {
                    Bitmap b = null;
                    try {
                        b = act.getContentResolver().loadThumbnail(Uri.parse(uri), new android.util.Size(320, 320), null);
                    } catch (Exception ignored) {
                    }
                    if (b == null) {
                        b = decode(act, uri);
                    }
                    if (b != null) {
                        THUMBS.put(uri, b);
                        Bitmap done = b;
                        boolean late = tentativa > 0;
                        MAIN.post(() -> {
                            if (iv.getParent() != null) {
                                iv.setImageBitmap(done);
                            }
                            Runnable l = Downloader.listener;
                            if (late && l != null) {
                                l.run();
                            }
                        });
                        return;
                    }
                    try {
                        Thread.sleep(220);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (FAILED.size() > 400) {
                    FAILED.clear();
                }
                FAILED.add(uri);
            } finally {
                LOADING.remove(uri);
            }
        });
    }

    /** Reads the image (or a video frame) straight from the file, small. */
    private static Bitmap decode(MainActivity act, String uri) {
        try {
            android.content.ContentResolver cr = act.getContentResolver();
            String type = cr.getType(Uri.parse(uri));
            if (type != null && type.startsWith("video/")) {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(act, Uri.parse(uri));
                    return r.getFrameAtTime(0);
                } finally {
                    r.release();
                }
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = cr.openInputStream(Uri.parse(uri))) {
                android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            int s = 1;
            while (o.outWidth / (s * 2) >= 320 && o.outHeight / (s * 2) >= 320) {
                s *= 2;
            }
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = s;
            try (java.io.InputStream in = cr.openInputStream(Uri.parse(uri))) {
                return android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Photos and videos in little squares, three per row. */
    private static View gallery(MainActivity act, java.util.List<Downloader.Item> part) {
        LinearLayout row = new LinearLayout(act);
        int gap = Ui.dp(act, 6);
        row.setPadding(0, gap / 2, 0, gap / 2);
        int side = (act.getResources().getDisplayMetrics().widthPixels - Ui.dp(act, 28) - gap * 2) / 3;
        for (int i = 0; i < 3; i++) {
            FrameLayout tile = new FrameLayout(act);
            tile.setBackground(Ui.round(Ui.RAISED, Ui.dp(act, 18)));
            Ui.clip(tile, Ui.dp(act, 18));
            if (i < part.size()) {
                Downloader.Item it = part.get(i);
                ImageView iv = new ImageView(act);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tile.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                thumb(act, iv, it.uri);
                if (it.mime.startsWith("video/")) {
                    TextView play = Ui.label(act, "▶", 11, 0xFFFFFFFF);
                    play.setBackground(Ui.round(0x99000000, Ui.dp(act, 13)));
                    FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.dp(act, 26), Ui.dp(act, 26), Gravity.BOTTOM | Gravity.END);
                    pp.setMargins(0, 0, Ui.dp(act, 6), Ui.dp(act, 6));
                    tile.addView(play, pp);
                }
                tile.setOnClickListener(v -> open(act, it));
                tile.setOnLongClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    options(act, it);
                    return true;
                });
                Ui.press(tile);
            } else {
                tile.setVisibility(View.INVISIBLE);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
            lp.leftMargin = i == 0 ? 0 : gap;
            row.addView(tile, lp);
        }
        return row;
    }

    /** The card of what's arriving: the blurred photo, the ring with the percentage and the math of how much is left. */
    private static final class Stats {
        long done, total, speed;
        int live, ok, bad;
        float part;
    }

    private static final class SummaryUi {
        Ring ring;
        TextView pct, big, facts, go;
        String pctText, bigSig, factsText, goText;
        final boolean[] retry = new boolean[1];
    }

    private static final class Live {
        String key;
        boolean compact;
        final java.util.List<SummaryUi> summaries = new java.util.ArrayList<>(1);
        final java.util.List<Object[]> rows = new java.util.ArrayList<>();
        final java.util.HashMap<Integer, Downloader.Item> byId = new java.util.HashMap<>();

        void update(java.util.List<Downloader.Item> items, java.util.List<Downloader.Item> all, long[] last) {
            if (!summaries.isEmpty()) {
                Stats s = summaryStats(all, last);
                for (SummaryUi ui : summaries) {
                    applySummary(ui, s);
                }
            }
            if (rows.isEmpty()) {
                return;
            }
            byId.clear();
            for (Downloader.Item it : items) {
                byId.put(it.id, it);
            }
            for (Object[] h : rows) {
                Downloader.Item it = byId.get((Integer) h[0]);
                if (it == null) {
                    continue;
                }
                ((Downloader.Item[]) h[1])[0] = it;
                TextView label = (TextView) h[2];
                View fill = (View) h[3];
                View tail = (View) h[4];
                int pct = it.total > 0 ? (int) Math.min(100, it.done * 100 / it.total) : -1;
                // The label text is a pure function of (pct, total): the 160 ms tick used to setText (and rebuild
                // the string, size(total) included) even when neither changed, relayouting the row for nothing.
                boolean sameText = h.length > 5 && ((Integer) h[5]).intValue() == pct
                        && (compact || ((Long) h[6]).longValue() == it.total);
                float f;
                if (compact) {
                    f = it.total > 0 ? Math.max(0.04f, Math.min(1f, it.done / (float) it.total)) : 0.3f;
                } else {
                    f = pct < 0 ? 0.35f : Math.max(0.04f, pct / 100f);
                }
                if (!sameText) {
                    label.setText(compact ? (pct < 0 ? "arriving…" : pct + "% ✧")
                            : (pct < 0 ? "arriving…" : pct + "% ✧") + (it.total > 0 ? " · " + size(it.total) : ""));
                    h[5] = pct;
                    h[6] = it.total;
                }
                setWeight(fill, tail, f);
            }
        }
    }

    private static void setWeight(View fill, View tail, float f) {
        LinearLayout.LayoutParams a = (LinearLayout.LayoutParams) fill.getLayoutParams();
        if (a.weight != f) {
            a.weight = f;
            fill.setLayoutParams(a);
        }
        LinearLayout.LayoutParams b = (LinearLayout.LayoutParams) tail.getLayoutParams();
        float g = 1f - f;
        if (b.weight != g) {
            b.weight = g;
            tail.setLayoutParams(b);
        }
    }

    private static Stats summaryStats(java.util.List<Downloader.Item> items, long[] last) {
        Stats s = new Stats();
        int minLive = Integer.MAX_VALUE;
        for (Downloader.Item it : items) {
            if (it.state == 0) {
                minLive = Math.min(minLive, it.id);
            }
        }
        float frac = 0f;
        for (Downloader.Item it : items) {
            // Only the current batch: everything that came after the oldest still downloading.
            if (minLive != Integer.MAX_VALUE && it.id < minLive) {
                continue;
            }
            if (it.state == 0) {
                s.live++;
                s.done += it.done;
                frac += it.total > 0 ? Math.min(1f, it.done / (float) it.total) : 0f;
                if (it.total > 0) {
                    s.total += it.total;
                }
            } else if (it.state == 1) {
                s.ok++;
                frac += 1f;
            } else {
                s.bad++;
            }
        }
        // The speed comes from the difference between two draws.
        long now = android.os.SystemClock.elapsedRealtime();
        if (last[2] > 0 && now > last[2] && s.done >= last[1]) {
            s.speed = (s.done - last[1]) * 1000 / (now - last[2]);
        }
        last[1] = s.done;
        last[2] = now;
        s.part = s.live == 0 ? s.ok / (float) Math.max(1, s.ok + s.bad) : Math.min(1f, frac / Math.max(1, s.ok + s.live + s.bad));
        return s;
    }

    private static void applySummary(SummaryUi ui, Stats s) {
        ui.ring.set(s.part, s.live > 0 && s.done == 0);
        String p = s.live > 0 && s.done == 0 ? "⋯" : (int) (s.part * 100) + "%";
        if (!p.equals(ui.pctText)) {
            ui.pctText = p;
            ui.pct.setText(p);
        }
        String bigSig = s.ok + "/" + (s.ok + s.live + s.bad);
        if (!bigSig.equals(ui.bigSig)) {
            ui.bigSig = bigSig;
            android.text.SpannableString sp = new android.text.SpannableString(s.ok + " / " + (s.ok + s.live + s.bad));
            sp.setSpan(new android.text.style.RelativeSizeSpan(0.6f), String.valueOf(s.ok).length(), sp.length(), 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(Ui.a(Ui.TEXT, 0x99)), String.valueOf(s.ok).length(), sp.length(), 0);
            ui.big.setText(sp);
        }
        String facts = (s.live == 0 ? "stopped, but not everything made it" : Downloader.paused() ? "I held everything ⏸" : s.speed > 0 ? size(s.speed) + "/s" : "arriving…")
                + (s.speed > 0 && s.total > s.done ? " · " + left((s.total - s.done) / s.speed) + " left" : "")
                + (s.bad > 0 ? " · " + s.bad + " didn't work out" : "");
        if (!facts.equals(ui.factsText)) {
            ui.factsText = facts;
            ui.facts.setText(facts);
        }
        boolean retry = s.live == 0;
        ui.retry[0] = retry;
        String g = retry ? "⟳" : Downloader.paused() ? "▶" : "⏸";
        if (!g.equals(ui.goText)) {
            ui.goText = g;
            ui.go.setText(g);
        }
    }

    private static View summary(MainActivity act, java.util.List<Downloader.Item> items, long[] last, Live live) {
        Stats s = summaryStats(items, last);
        FrameLayout card = new FrameLayout(act);
        card.setBackground(Ui.backdrop(act, Ui.photoAt((int) (items.get(0).time / 1000)), 0, 90));
        Ui.clip(card, Ui.dp(act, 28));
        View veil = new View(act);
        android.graphics.drawable.GradientDrawable vg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.a(Ui.BAR, 0xE6), Ui.a(Ui.BAR, 0xA6)});
        veil.setBackground(vg);
        card.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(act, 16), 0, Ui.dp(act, 18), 0);
        card.addView(row, new FrameLayout.LayoutParams(-1, -1));

        Ring ring = new Ring(act);
        TextView pct = Ui.label(act, "", 15, Ui.TEXT);
        pct.setTypeface(Ui.medium());
        ring.addView(pct, new FrameLayout.LayoutParams(-1, -1));
        row.addView(ring, new LinearLayout.LayoutParams(Ui.dp(act, 64), Ui.dp(act, 64)));

        LinearLayout words = new LinearLayout(act);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(act, 16), 0, 0, 0);
        TextView big = Ui.label(act, "", 26, Ui.TEXT);
        big.setGravity(Gravity.START);
        big.setTypeface(Ui.serif());
        words.addView(big);
        TextView f = Ui.label(act, "", 12, Ui.BLUSH);
        f.setGravity(Gravity.START);
        f.setSingleLine();
        f.setTypeface(Ui.serifItalic());
        words.addView(f);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        // Hold/resume everything, or retry what didn't work out.
        TextView go = Ui.label(act, "", 18, Ui.BAR);
        android.graphics.drawable.GradientDrawable og = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, Ui.PINK});
        og.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        go.setBackground(og);
        SummaryUi ui = new SummaryUi();
        ui.ring = ring;
        ui.pct = pct;
        ui.big = big;
        ui.facts = f;
        ui.go = go;
        applySummary(ui, s);
        final boolean[] retry = ui.retry;
        go.setOnClickListener(v -> {
            if (retry[0]) {
                Downloader.retryFailed(act);
            } else if (Downloader.paused()) {
                Downloader.resumeAll();
            } else {
                Downloader.pauseAll();
            }
        });
        Ui.press(go);
        row.addView(go, new LinearLayout.LayoutParams(Ui.dp(act, 44), Ui.dp(act, 44)));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 100));
        cp.topMargin = Ui.dp(act, 6);
        card.setLayoutParams(cp);
        if (live != null) {
            live.summaries.add(ui);
        }
        return card;
    }

    private static String left(long s) {
        if (s < 60) {
            return Math.max(1, s) + " s";
        }
        if (s < 3600) {
            return s / 60 + " min";
        }
        return s / 3600 + " h";
    }

    /** Progress circle, with the gradient and a segment spinning when the size isn't known. */
    static final class Ring extends FrameLayout {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private android.graphics.SweepGradient gradient;
        private int gradW;
        private int gradH;
        private float part;
        private boolean unknown;

        Ring(android.content.Context c) {
            super(c);
            setWillNotDraw(false);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setStrokeWidth(Ui.dp(c, 5));
        }

        void set(float part, boolean unknown) {
            if (this.part == part && this.unknown == unknown) {
                return;
            }
            this.part = part;
            this.unknown = unknown;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float in = p.getStrokeWidth() / 2f;
            p.setShader(null);
            p.setColor(Ui.a(Ui.TEXT, 0x33));
            c.drawOval(in, in, getWidth() - in, getHeight() - in, p);
            int w = getWidth();
            int h = getHeight();
            if (gradient == null || gradW != w || gradH != h) {
                gradW = w;
                gradH = h;
                gradient = new android.graphics.SweepGradient(w / 2f, h / 2f, new int[]{Ui.HONEY, Ui.PINK, Ui.HONEY}, null);
            }
            p.setShader(gradient);
            if (unknown) {
                c.drawArc(in, in, getWidth() - in, getHeight() - in, android.os.SystemClock.uptimeMillis() % 900L / 900f * 360f, 90f, false, p);
                postInvalidateOnAnimation();
            } else if (part > 0f) {
                c.drawArc(in, in, getWidth() - in, getHeight() - in, -90f, 360f * part, false, p);
            }
            p.setShader(null);
        }
    }

    private static View empty(MainActivity act) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(0, Ui.dp(act, 60), 0, 0);
        TextView big = Ui.label(act, "⇣", 46, Ui.HONEY);
        c.addView(big);
        TextView t = Ui.label(act, "nothing downloaded yet…\ntoo lazy to save? ✧", 15, Ui.BLUSH);
        t.setTypeface(Ui.serifItalic());
        t.setPadding(0, Ui.dp(act, 8), 0, 0);
        c.addView(t);
        return c;
    }

    private static String size(long b) {
        if (b <= 0) {
            return "";
        }
        if (b < 1024 * 1024) {
            return Math.max(1, b / 1024) + " KB";
        }
        // Same text as String.format(new Locale("pt", "BR"), "%.1f MB", ...), without building a Formatter per call.
        long tenths = (b * 10 + (1L << 19)) / (1L << 20);
        return (tenths / 10) + "," + (tenths % 10) + " MB";
    }

    private static String ago(long t) {
        long s = (System.currentTimeMillis() - t) / 1000;
        if (s < 60) {
            return "just now";
        }
        if (s < 3600) {
            return s / 60 + " min ago";
        }
        if (s < 86400) {
            return s / 3600 + " h ago";
        }
        return s / 86400 + " d ago";
    }

    private static String glyph(String mime) {
        if (mime.startsWith("video/")) {
            return "▶";
        }
        if (mime.startsWith("audio/")) {
            return "♪";
        }
        if (mime.equals("application/pdf") || mime.startsWith("text/")) {
            return "❡";
        }
        if (mime.contains("android.package")) {
            return "❖";
        }
        if (mime.contains("zip") || mime.contains("compressed")) {
            return "▤";
        }
        return "✦";
    }

    /** A short row: thumbnail, name, state and a progress line. */
    private static View slim(MainActivity act, Downloader.Item it, Live live) {
        Downloader.Item[] cur = {it};
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x55), Ui.dp(act, 24)));
        row.setPadding(Ui.dp(act, 12), Ui.dp(act, 12), Ui.dp(act, 6), Ui.dp(act, 12));
        FrameLayout thumb = new FrameLayout(act);
        thumb.setBackground(Ui.round(Ui.RAISED, Ui.dp(act, 16)));
        Ui.clip(thumb, Ui.dp(act, 16));
        thumb.addView(Ui.label(act, glyph(it.mime), 22, Ui.HONEY), new FrameLayout.LayoutParams(-1, -1));
        if (it.state == 1 && !it.uri.isEmpty() && (it.mime.startsWith("image/") || it.mime.startsWith("video/"))) {
            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            thumb(act, iv, it.uri);
        }
        row.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(act, 58), Ui.dp(act, 58)));
        LinearLayout mid = new LinearLayout(act);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 6), 0);
        TextView name = Ui.label(act, it.name.isEmpty() ? "no name ✧" : it.name, 15, Ui.TEXT);
        name.setTypeface(Ui.serifBold());
        name.setGravity(Gravity.START);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        mid.addView(name);
        String st;
        int color = Ui.DIM;
        if (it.state == 0) {
            int pct = it.total > 0 ? (int) Math.min(100, it.done * 100 / it.total) : -1;
            st = pct < 0 ? "arriving…" : pct + "% ✧";
        } else if (it.state == 1) {
            st = (size(it.total).isEmpty() ? "" : size(it.total) + " · ") + ago(it.time);
        } else {
            st = "didn't work out";
            color = Ui.BLUSH;
        }
        TextView sub = Ui.label(act, st, 12, color);
        sub.setPadding(0, Ui.dp(act, 2), 0, 0);
        sub.setGravity(Gravity.START);
        sub.setSingleLine();
        mid.addView(sub);
        if (it.state == 0) {
            float f = it.total > 0 ? Math.max(0.04f, Math.min(1f, it.done / (float) it.total)) : 0.3f;
            LinearLayout bar = new LinearLayout(act);
            bar.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x33), Ui.dp(act, 2)));
            View fill = new View(act);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.BLUSH});
            g.setCornerRadius(Ui.dp(act, 2));
            fill.setBackground(g);
            View tail = new View(act);
            bar.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(act, 6), f));
            bar.addView(tail, new LinearLayout.LayoutParams(0, Ui.dp(act, 6), 1f - f));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 6));
            bp.topMargin = Ui.dp(act, 7);
            mid.addView(bar, bp);
            if (live != null) {
                // Slots 5/6: (pct, total) behind the initial label, for the tick guard in Live.update.
                int p0 = it.total > 0 ? (int) Math.min(100, it.done * 100 / it.total) : -1;
                live.rows.add(new Object[]{it.id, cur, sub, fill, tail, p0, it.total});
            }
        }
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = Ui.label(act, it.state == 0 ? "✕" : "⋯", 14, Ui.DIM);
        x.setOnClickListener(v -> options(act, cur[0]));
        row.addView(x, new LinearLayout.LayoutParams(Ui.dp(act, 38), Ui.dp(act, 44)));
        row.setOnClickListener(v -> open(act, cur[0]));
        row.setOnLongClickListener(v -> {
            options(act, cur[0]);
            return true;
        });
        return row;
    }

    private static View row(MainActivity act, Downloader.Item it, Live live) {
        Downloader.Item[] cur = {it};
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.round(Ui.a(Ui.PANEL, 0x55), Ui.dp(act, 22)));
        row.setPadding(Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 6), Ui.dp(act, 10));

        // Thumbnail (images and videos) or a symbol.
        FrameLayout thumb = new FrameLayout(act);
        thumb.setBackground(Ui.round(Ui.RAISED, Ui.dp(act, 16)));
        Ui.clip(thumb, Ui.dp(act, 16));
        thumb.addView(Ui.label(act, glyph(it.mime), 20, Ui.HONEY), new FrameLayout.LayoutParams(-1, -1));
        if (it.state == 1 && !it.uri.isEmpty() && (it.mime.startsWith("image/") || it.mime.startsWith("video/"))) {
            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            thumb(act, iv, it.uri);
        }
        row.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(act, 58), Ui.dp(act, 58)));

        LinearLayout mid = new LinearLayout(act);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
        TextView name = Ui.label(act, it.name.isEmpty() ? "no name ✧" : it.name, 14, Ui.TEXT);
        name.setGravity(Gravity.START);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setTypeface(Ui.serifBold());
        mid.addView(name);

        if (it.state == 0) {
            int pct = it.total > 0 ? (int) Math.min(100, it.done * 100 / it.total) : -1;
            LinearLayout bar = new LinearLayout(act);
            float f = pct < 0 ? 0.35f : Math.max(0.04f, pct / 100f);
            View fill = new View(act);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.BLUSH});
            g.setCornerRadius(Ui.dp(act, 3));
            fill.setBackground(g);
            bar.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x33), Ui.dp(act, 3)));
            View tail = new View(act);
            bar.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(act, 6), f));
            bar.addView(tail, new LinearLayout.LayoutParams(0, Ui.dp(act, 6), 1f - f));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 6));
            bp.topMargin = Ui.dp(act, 8);
            mid.addView(bar, bp);
            TextView st = Ui.label(act, (pct < 0 ? "arriving…" : pct + "% ✧") + (it.total > 0 ? " · " + size(it.total) : ""), 11, Ui.DIM);
            st.setGravity(Gravity.START);
            st.setPadding(0, Ui.dp(act, 4), 0, 0);
            mid.addView(st);
            if (live != null) {
                // Slots 5/6: (pct, total) behind the initial label, for the tick guard in Live.update.
                live.rows.add(new Object[]{it.id, cur, st, fill, tail, pct, it.total});
            }
        } else if (it.state == 1) {
            String meta = (size(it.total).isEmpty() ? "" : size(it.total) + " · ") + ago(it.time);
            TextView st = Ui.label(act, meta, 11, Ui.DIM);
            st.setGravity(Gravity.START);
            st.setPadding(0, Ui.dp(act, 3), 0, 0);
            mid.addView(st);
        } else {
            TextView st = Ui.label(act, "didn't work out · " + it.note, 11, Ui.BLUSH);
            st.setGravity(Gravity.START);
            st.setMaxLines(2);
            st.setPadding(0, Ui.dp(act, 3), 0, 0);
            mid.addView(st);
        }
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView x = Ui.label(act, it.state == 0 ? "✕" : "⋯", 16, Ui.DIM);
        x.setOnClickListener(v -> options(act, cur[0]));
        row.addView(x, new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 44)));

        row.setOnClickListener(v -> open(act, cur[0]));
        row.setOnLongClickListener(v -> {
            options(act, cur[0]);
            return true;
        });
        return row;
    }

    private static void open(MainActivity act, Downloader.Item it) {
        if (it.state != 1 || it.uri.isEmpty()) {
            return;
        }
        Runnable launch = () -> {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(it.uri), it.mime.isEmpty() ? "*/*" : it.mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } catch (RuntimeException e) {
                act.toast("couldn't find an app to open that");
            }
        };
        String mime = it.mime == null ? "" : it.mime.toLowerCase(java.util.Locale.ROOT);
        String nm = it.name == null ? "" : it.name.toLowerCase(java.util.Locale.ROOT);
        if (mime.contains("apk") || nm.endsWith(".apk")) {
            boolean update = nm.contains("lune");
            act.sassyConfirm("⇣", update ? "Update lune browser?" : "Install app?",
                    update ? "A new version was downloaded. Open the installer to update?" : "Open the installer for this app?",
                    update ? "Update" : "Install", "Cancel", launch);
            return;
        }
        launch.run();
    }

    private static void options(MainActivity act, Downloader.Item it) {
        if (it.state == 0) {
            Downloader.remove(act, it, false);
            act.toast("cancelled ✧");
            return;
        }
        String[] items = it.state == 1 ? new String[]{"open", "send to someone", "remove from list", "delete from phone"} : new String[]{"remove from list"};
        new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setItems(items, (dlg, i) -> {
            String what = items[i];
            if (what.equals("open")) {
                open(act, it);
            } else if (what.startsWith("send")) {
                try {
                    act.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(it.mime.isEmpty() ? "*/*" : it.mime)
                            .putExtra(Intent.EXTRA_STREAM, Uri.parse(it.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null));
                } catch (RuntimeException e) {
                    act.toast("couldn't send that ✧");
                }
            } else if (what.startsWith("remove")) {
                Downloader.remove(act, it, false);
            } else {
                Downloader.remove(act, it, true);
                act.toast("deleted for good ☾");
            }
        }).show();
    }
}
