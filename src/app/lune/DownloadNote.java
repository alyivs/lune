package app.lune;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;

import java.util.Locale;

/** The download notifications: a face, progress with numbers, speed, actions and the finished image. */
final class DownloadNote {
    private static final Locale LOCALE = new Locale("pt", "BR");
    private static Bitmap face;
    private static PendingIntent openTap;
    private static final java.util.Map<Bitmap, Bitmap> ROUNDED = new java.util.HashMap<>();
    private static final java.util.Map<String, PendingIntent> TAPS = new java.util.HashMap<>();

    private DownloadNote() {
    }

    private static synchronized PendingIntent openTap(Context c) {
        if (openTap == null) {
            Context app = c.getApplicationContext();
            Intent open = new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            openTap = PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_IMMUTABLE);
        }
        return openTap;
    }

    /** The profile photo in a circle, for a large icon. */
    private static synchronized Bitmap face(Context c) {
        if (Ui.PROFILES.length == 0) {
            if (face == null) {
                face = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                face.eraseColor(Ui.BAR);
            }
            return face;
        }
        if (face == null) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            // no inScaled: the profile is 256 px; density would blow the 64 px sample up to ~168 px.
            o.inScaled = false;
            Bitmap b = android.graphics.BitmapFactory.decodeResource(c.getResources(), Ui.PROFILES[new java.util.Random().nextInt(Ui.PROFILES.length)], o);
            int side = Math.min(b.getWidth(), b.getHeight());
            Bitmap sq = Bitmap.createBitmap(b, (b.getWidth() - side) / 2, Math.round((b.getHeight() - side) * 0.12f), side, side);
            Bitmap out = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            cv.drawCircle(80, 80, 80, p);
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
            cv.drawBitmap(Bitmap.createScaledBitmap(sq, 160, 160, true), 0, 0, p);
            face = out;
        }
        return face;
    }

    static String size(long b) {
        if (b < 1024) {
            return b + " B";
        }
        if (b < 1024 * 1024) {
            return Math.max(1, b / 1024) + " KB";
        }
        // Same text as String.format(pt-BR, "%.1f MB", ...) without building a Formatter on every update.
        long tenths = Math.round(b / 1048576.0 * 10.0);
        return (tenths / 10) + "," + (tenths % 10) + " MB";
    }

    private static String time(long s) {
        if (s < 60) {
            return Math.max(1, s) + " s";
        }
        if (s < 3600) {
            return s / 60 + " min " + s % 60 + " s";
        }
        return s / 3600 + " h " + s % 3600 / 60 + " min";
    }

    private static Notification.Builder base(Context c, String title) {
        return new Notification.Builder(c, Downloader.CHANNEL)
                .setLargeIcon(face(c))
                .setColor(Ui.palette(Store.theme(c))[4])
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentTitle(title)
                .setContentIntent(openTap(c));
    }

    private static PendingIntent tap(Context c, String what, int id) {
        String key = what + id;
        synchronized (TAPS) {
            PendingIntent hit = TAPS.get(key);
            if (hit == null) {
                if (TAPS.size() >= 64) {
                    TAPS.clear();
                }
                Intent i = new Intent(c, DownloadAction.class).setAction(what + id).putExtra("what", what).putExtra("id", id);
                hit = PendingIntent.getBroadcast(c, id * 4 + what.length(), i, PendingIntent.FLAG_IMMUTABLE);
                TAPS.put(key, hit);
            }
            return hit;
        }
    }

    /** The file's picture with rounded corners; while there isn't one, the face. */
    private static Bitmap picture(Context c, Downloader.Item it) {
        Bitmap b = DownloadNotice.ready(it);
        if (b == null) {
            return face(c);
        }
        synchronized (ROUNDED) {
            Bitmap cached = ROUNDED.get(b);
            if (cached != null) {
                return cached;
            }
            int cut = Math.min(b.getWidth(), b.getHeight());
            Bitmap out = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            cv.drawRoundRect(0, 0, 144, 144, 36, 36, p);
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
            int left = (b.getWidth() - cut) / 2, top = (b.getHeight() - cut) / 4;
            cv.drawBitmap(b, new android.graphics.Rect(left, top, left + cut, top + cut), new android.graphics.Rect(0, 0, 144, 144), p);
            if (ROUNDED.size() >= 6) {
                ROUNDED.clear();
            }
            ROUNDED.put(b, out);
            return out;
        }
    }

    /** In progress: thumbnail, name, gradient bar, percentage and two symbol-only buttons. Returns null when nothing in the notice changed. */
    static Notification running(Context c, Downloader.Item it, long speed, long startedAt) {
        boolean known = it.total > 0;
        boolean held = Downloader.paused();
        int pct = known ? (int) Math.min(100, it.done * 100 / it.total) : 0;
        String name = it.name.isEmpty() ? "…" : it.name;
        String info = known ? size(it.done) + " / " + size(it.total) : size(it.done);
        if (!held && speed > 0) {
            info += "  ·  " + size(speed) + "/s";
            if (known && it.total > it.done) {
                info += "  ·  " + time((it.total - it.done) / speed);
            }
        }
        String big = held ? "⏸" : known ? pct + "%" : "…";
        Bitmap pic = picture(c, it);
        // Only rebuilds the two RemoteViews and lets the system notify when some text/percentage/picture actually changes.
        String sig = name + "\u0001" + info + "\u0001" + big + "\u0001" + pct + "\u0001" + known + "\u0001" + held;
        synchronized (LAST) {
            LastNote prev = LAST.get(it.id);
            if (prev != null && prev.pic == pic && sig.equals(prev.sig)) {
                return null;
            }
        }

        android.widget.RemoteViews small = new android.widget.RemoteViews(c.getPackageName(), R.layout.dl_small);
        android.widget.RemoteViews full = new android.widget.RemoteViews(c.getPackageName(), R.layout.dl_big);
        small.setTextViewText(R.id.dl_name, name);
        small.setTextViewText(R.id.dl_pct, big);
        small.setProgressBar(R.id.dl_bar, 100, pct, !known && !held);
        full.setTextViewText(R.id.dl_name, name);
        full.setTextViewText(R.id.dl_pct, big);
        full.setProgressBar(R.id.dl_bar, 100, pct, !known && !held);
        full.setTextViewText(R.id.dl_info, info);
        full.setImageViewBitmap(R.id.dl_pic, pic);
        full.setTextViewText(R.id.dl_pause, held ? "▶" : "❚❚");
        full.setOnClickPendingIntent(R.id.dl_pause, tap(c, "pause", it.id));
        full.setOnClickPendingIntent(R.id.dl_cancel, tap(c, "cancel", it.id));

        Notification n = base(c, name)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setLargeIcon((android.graphics.drawable.Icon) null)
                .setContentText(info)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setStyle(new Notification.DecoratedCustomViewStyle())
                .setCustomContentView(small)
                .setCustomBigContentView(full)
                .build();
        synchronized (LAST) {
            LastNote put = LAST.get(it.id);
            if (put == null) {
                if (LAST.size() >= 64) {
                    LAST.clear();
                }
                put = new LastNote();
                LAST.put(it.id, put);
            }
            put.pic = pic;
            put.sig = sig;
        }
        return n;
    }

    /** Last progress notice built per download: avoids rebuilding RemoteViews every ~350 ms. */
    private static final class LastNote {
        String sig;
        Bitmap pic;
    }

    private static final java.util.Map<Integer, LastNote> LAST = new java.util.HashMap<>();

    /** Done: with the large image, if it's an image or video. */
    /** A single notification for a whole batch. */
    static Notification batch(Context c, int count) {
        return base(c, "✓  " + count + " files")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentText("Downloads")
                .setAutoCancel(true)
                .build();
    }

    static Notification done(Context c, Downloader.Item it, Uri uri, String mime) {
        forget(it.id);
        // Opens inside the app itself: comics reader and video player from here.
        Intent open = new Intent(c, MainActivity.class).putExtra("b2open", uri.toString()).putExtra("b2name", it.name).putExtra("b2mime", mime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent share = Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = base(c, it.name)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentText("✓  " + size(it.total))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, it.id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new Notification.Action.Builder(null, "↗",
                        PendingIntent.getActivity(c, it.id + 5000, share, PendingIntent.FLAG_IMMUTABLE)).build());
        if (mime.startsWith("image/") || mime.startsWith("video/")) {
            try {
                Bitmap pic = c.getContentResolver().loadThumbnail(uri, new android.util.Size(720, 480), null);
                b.setStyle(new Notification.BigPictureStyle().bigPicture(pic).bigLargeIcon((Bitmap) null));
            } catch (Exception ignored) {
            }
        }
        return b.build();
    }

    static Notification failed(Context c, Downloader.Item it, String why) {
        forget(it.id);
        return base(it.name.isEmpty() ? "download" : it.name, c)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setCategory(Notification.CATEGORY_ERROR)
                .setContentText("✕  didn't download")
                .setStyle(new Notification.BigTextStyle().bigText("✕  didn't download\n" + why))
                .setAutoCancel(true)
                .build();
    }

    private static Notification.Builder base(String title, Context c) {
        return base(c, title);
    }

    private static void forget(int id) {
        synchronized (LAST) {
            LAST.remove(id);
        }
    }

    /** The service's fixed notification, while something is downloading. */
    static Notification service(Context c) {
        return base(c, "⇣  " + Math.max(1, Downloader.running()))
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }
}
