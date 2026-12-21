package app.lune;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.IOException;
import java.io.OutputStream;

/** Saves the page capture to the gallery, in Pictures/NeonBrowse. */
final class Screenshots {
    /** Shared background worker for saves: one thread for the app instead of a new one per capture. */
    static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "b2-shot");
        t.setDaemon(true);
        return t;
    });

    private Screenshots() {
    }

    /** Null if it failed. Slow: keep off the main thread. */
    static Uri save(Context context, Bitmap bmp) {
        return save(context, bmp, "Lune_" + System.currentTimeMillis());
    }

    /** baseName without the extension; Android appends (1) at the end if the name already exists. */
    static Uri save(Context context, Bitmap bmp, String baseName) {
        android.content.ContentResolver cr = context.getContentResolver();
        String name = baseName + ".png";
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/lune");
        Uri uri = null;
        try {
            uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                return null;
            }
            try (OutputStream os = cr.openOutputStream(uri)) {
                if (os != null) {
                    java.io.BufferedOutputStream out = new java.io.BufferedOutputStream(os, 1 << 16);
                    if (bmp.compress(Bitmap.CompressFormat.PNG, 95, out)) {
                        out.flush();
                        return uri;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // Falls through to the error notice, without leaving an empty file in the gallery.
        }
        if (uri != null) {
            try {
                cr.delete(uri, null, null);
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }
}
