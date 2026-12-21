package app.lune;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** lune's downloads in the format the library (copied from neonbrowse) expects. */
final class Dl {
    static final int QUEUED = 0;
    static final int RUNNING = 1;
    static final int PAUSED = 2;
    static final int DONE = 3;
    static final int FAILED = 4;

    private Dl() {
    }

    static final class Item {
        final Downloader.Item src;
        long id;
        long legacyId = -1;
        String url = "";
        String name;
        String mime;
        String folder = "";
        String uri;
        String thumb;
        String referer;
        String error;
        boolean insist;
        long time;
        long total = -1;
        long got;
        long speed;
        long turn;
        int state;
        int pagesDone;
        int pagesAll;

        Item(Downloader.Item s) {
            src = s;
            id = s.id;
            url = s.src == null ? "" : s.src;
            name = s.name;
            mime = s.mime;
            uri = s.uri == null || s.uri.isEmpty() ? null : s.uri;
            referer = s.ref;
            time = s.time;
            total = s.total > 0 ? s.total : -1;
            got = s.done;
            state = s.state == 1 ? DONE : s.state == 2 ? (s.paused1 ? PAUSED : FAILED) : RUNNING;
            error = s.state == 2 && !s.paused1 ? s.note : null;
            speed = s.speed;
            insist = s.insist;
            thumb = s.thumb;
            folder = s.folder == null ? "" : s.folder;
            turn = s.id;
        }

        boolean active() {
            return state == QUEUED || state == RUNNING;
        }
    }

    static final class Wave {
        int count;
        int done;
        int failed;
        int active;
        long speed;
        float part;
        long left = -1;
        Item now;
    }

    static List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        for (Downloader.Item s : Downloader.items(c)) {
            out.add(new Item(s));
        }
        return out;
    }

    private static int stateOf(Downloader.Item s) {
        return s.state == 1 ? DONE : s.state == 2 ? (s.paused1 ? PAUSED : FAILED) : RUNNING;
    }

    /** Everything that moves together: what's downloading and what already finished since the batch started. */
    static Wave wave(Context c) {
        // Reads the raw items: before, each summary redraw built a Dl.Item for every download.
        List<Downloader.Item> items = Downloader.items(c);
        long since = Long.MAX_VALUE;
        for (Downloader.Item s : items) {
            if (s.state == 0) {
                since = Math.min(since, s.time);
            }
        }
        Wave w = new Wave();
        long bytes = 0;
        long got = 0;
        double frac = 0;
        for (Downloader.Item s : items) {
            int st = stateOf(s);
            boolean active = st == QUEUED || st == RUNNING;
            boolean mine = active || (since != Long.MAX_VALUE && s.time >= since);
            if (!mine) {
                continue;
            }
            w.count++;
            if (st == DONE) {
                w.done++;
                frac += 1;
            } else if (st == FAILED) {
                w.failed++;
            } else if (st == PAUSED) {
                // paused: counts in the batch, but doesn't move
            } else {
                w.active++;
                w.speed += s.speed;
                if (w.now == null) {
                    w.now = new Item(s);
                }
                // Each file is worth 1/N of the total: those still queued (no size) are worth 0 until they start,
                // instead of being left out of the count and the percentage jumping to 98% then dropping when the next one enters.
                frac += s.total > 0 ? Math.min(1.0, s.done / (double) s.total) : 0;
            }
            long total = s.total > 0 ? s.total : -1;
            if (total > 0) {
                bytes += total;
                got += Math.min(s.done, total);
            }
        }
        if (Downloader.paused()) {
            // Everything held: nothing moves until resuming.
            w.active = 0;
            w.speed = 0;
        }
        w.part = w.count == 0 ? 0f : (float) Math.min(1.0, frac / w.count);
        if (w.speed > 0 && bytes > got) {
            w.left = (bytes - got) / w.speed;
        }
        return w;
    }

    static void open(Context c, Item it) {
        openFile(c, it.uri, it.name, it.mime);
    }

    /** APKs ask in English first (update vs fresh install), then go to the system installer. */
    static void openApk(MainActivity act, String uri, String name, String mime) {
        boolean update = name != null && name.toLowerCase(java.util.Locale.ROOT).contains("lune");
        android.app.AlertDialog.Builder ask = new android.app.AlertDialog.Builder(act)
                .setTitle(update ? "Update lune browser?" : "Install app?")
                .setMessage(update ? "A new version was downloaded. Open the installer to update?" : "Open the installer for this app?");
        ask.setNegativeButton("Cancel", null);
        if (!act.getPackageManager().canRequestPackageInstalls()) {
            ask.setTitle("Allow installs");
            ask.setMessage("Lune needs permission to install APKs. Open Settings to allow it?");
            ask.setPositiveButton("Open Settings", (dlg, w) -> {
                try {
                    act.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + act.getPackageName())));
                } catch (RuntimeException e) {
                    android.widget.Toast.makeText(act, "couldn't open Settings", android.widget.Toast.LENGTH_SHORT).show();
                }
            });
            ask.show();
            return;
        }
        ask.setPositiveButton(update ? "Update" : "Install", (dlg, w) -> {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse(uri), "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                android.widget.Toast.makeText(act, "couldn't find an app to open that", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        ask.show();
    }

    /** Comics and videos open right here, without depending on another app; the rest goes to whoever knows how to open it. */
    static void openFile(Context c, String uri, String name, String mime) {
        if (uri == null || uri.isEmpty()) {
            return;
        }
        if (CbzReader.isCbz(name, mime)) {
            CbzReader.open(c, uri, name);
            return;
        }
        if (VideoPlayer.isMedia(name, mime)) {
            VideoPlayer.open(c, uri, name);
            return;
        }
        String lowName = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        String lowMime = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
        if (lowName.endsWith(".apk") || lowMime.contains("apk")) {
            if (c instanceof MainActivity) {
                openApk((MainActivity) c, uri, name, mime);
            } else {
                try {
                    c.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    android.widget.Toast.makeText(c, "couldn't find an app to open that", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
            return;
        }
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime == null ? "*/*" : mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(c, "no app opens that ✧", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    static void remove(Context c, Item it, boolean deleteFile) {
        Downloader.remove(c, it.src, deleteFile);
    }

    /** Cancels what's downloading and clears the list. */
    static void clear(Context c) {
        for (Downloader.Item s : Downloader.items(c)) {
            if (s.state == 0) {
                Downloader.cancel(s.id);
            }
        }
        Downloader.clearFinished(c);
    }

    static void clearFinished(Context c) {
        Downloader.clearFinished(c);
    }

    static void pauseAll(Context c) {
        Downloader.pauseAll();
    }

    static void resumeAll(Context c) {
        Downloader.resumeAll();
        for (Downloader.Item s : Downloader.items(c)) {
            if (s.paused1) {
                Downloader.resume(c, s);
            }
        }
        Downloader.retryFailed(c);
    }

    /** The retry button: downloads again the ones that didn't work out. */
    static void insistAll(Context c, boolean on) {
        Downloader.insisting = on;
        if (on) {
            Downloader.retryFailed(c);
        }
    }

    static boolean insisting(Context c) {
        return Downloader.insisting;
    }

    static void insist(Context c, Item it, boolean on) {
        it.src.insist = on;
        it.insist = on;
        if (on && it.state == FAILED) {
            Downloader.retryFailed(c);
        }
    }

    static void pause(Context c, Item it) {
        Downloader.pause(it.src);
    }

    /** Continues the paused one from where it stopped; the failed one downloads again. */
    static void resume(Context c, Item it) {
        Downloader.Item s = it.src;
        if (s.paused1) {
            Downloader.resume(c, s);
        } else if (s.src != null) {
            Downloader.remove(c, s, false);
            Downloader.start(c, s.src, s.wanted, s.hdr, s.ua, s.ref, s.folder, s.tree);
        }
    }

    static byte[] fetchThumb(Item it) throws java.io.IOException {
        if (it.thumb == null) {
            throw new java.io.IOException("no thumbnail");
        }
        return PageFetch.fetch(it.thumb, it.src == null ? null : it.src.ua, it.referer, null, 4 * 1024 * 1024);
    }
}
