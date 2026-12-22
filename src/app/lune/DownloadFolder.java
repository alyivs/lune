package app.lune;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.MediaStore;

import java.io.IOException;

/** Where downloads are saved: Android's Download folder or another one chosen by the user. */
final class DownloadFolder {
    private static final String STORAGE = "com.android.externalstorage.documents";

    private DownloadFolder() {
    }

    /** Its folder, at the device root. */
    static final String HOME_TREE = "content://" + STORAGE + "/tree/primary%3Alune";

    /** Switches to saving in its folder, if Android still keeps its permission. */
    static boolean useHome(Context context) {
        for (android.content.UriPermission p : context.getContentResolver().getPersistedUriPermissions()) {
            if (p.isWritePermission() && HOME_TREE.equalsIgnoreCase(p.getUri().toString())) {
                Store.setDownloadTree(context, p.getUri().toString());
                return true;
            }
        }
        return false;
    }

    /** Stores the chosen folder; false if it isn't on the device or Android didn't grant access. */
    static boolean choose(Context context, Uri tree) {
        if (!take(context, tree)) {
            return false;
        }
        Store.setDownloadTree(context, tree.toString());
        return true;
    }

    /** Folder for Danbooru downloads only, chosen in the lock. */
    static boolean chooseDanbooru(Context context, Uri tree) {
        if (!take(context, tree)) {
            return false;
        }
        Store.setDanbooruTree(context, tree.toString());
        return true;
    }

    private static boolean take(Context context, Uri tree) {
        if (!STORAGE.equals(tree.getAuthority())) {
            return false;
        }
        try {
            // Old permissions stay: files already downloaded still depend on them.
            context.getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            return false;
        }
        return true;
    }

    /** Only on "back to default": Danbooru in the home danbooru subfolder and Pinterest in the home pinterest subfolder. */
    static void useSiteDefaults(Context context) {
        if (useHome(context)) {
            // the subfolder goes after the #: the permission is still the home folder's
            String home = Store.downloadTree(context);
            Store.setDanbooruTree(context, home + "#danbooru");
            Store.setPinterestTree(context, home + "#pinterest");
        }
    }

    static boolean choosePinterest(Context context, Uri tree) {
        if (!take(context, tree)) {
            return false;
        }
        Store.setPinterestTree(context, tree.toString());
        return true;
    }

    static String pinterestLabel(Context context) {
        String tree = Store.pinterestTree(context);
        return labelOf(tree.isEmpty() ? Store.downloadTree(context) : tree);
    }

    static String label(Context context) {
        return labelOf(Store.downloadTree(context));
    }

    /** Danbooru folder name; without a choice in the lock, the same as other downloads. */
    static String danbooruLabel(Context context) {
        String tree = Store.danbooruTree(context);
        return labelOf(tree.isEmpty() ? Store.downloadTree(context) : tree);
    }

    private static String labelOf(String tree) {
        if (tree.isEmpty()) {
            return "Download";
        }
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(tree));
        int colon = id.indexOf(':');
        String path = id.substring(colon + 1);
        String sub = Uri.parse(tree).getFragment();
        if (sub != null) {
            path = path.isEmpty() ? sub : path + "/" + sub;
        }
        if (id.startsWith("primary:")) {
            return path.isEmpty() ? "Internal storage" : path;
        }
        return path.isEmpty() ? "SD card" : "SD card/" + path;
    }

    /** folder: subfolder, with or without a trailing slash, or empty. Finish with publish or delete. */
    static Uri create(Context context, String name, String mime, String folder) {
        return create(context, name, mime, folder, "");
    }

    /** tree: custom folder for this download (Danbooru's); empty or broken uses the app's general folder. */
    static Uri create(Context context, String name, String mime, String folder, String tree) {
        if (tree != null && !tree.isEmpty()) {
            try {
                return createInTree(context.getContentResolver(), Uri.parse(tree), name, mime, folder);
            } catch (IOException | RuntimeException ignored) {
                // Site folder deleted or card removed: falls back to the general folder instead of losing the file.
            }
        }
        String global = Store.downloadTree(context);
        if (!global.isEmpty()) {
            try {
                return createInTree(context.getContentResolver(), Uri.parse(global), name, mime, folder);
            } catch (IOException | RuntimeException ignored) {
                // Folder deleted or card removed: saves in Download instead of losing the file.
            }
        }
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
        cv.put(MediaStore.Downloads.MIME_TYPE, mime);
        cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder);
        cv.put(MediaStore.Downloads.IS_PENDING, 1);
        return context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
    }

    /** Folders already checked/created in this session: in bulk (Danbooru, Pinterest) doesn't repeat the lookup and creation per file. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Uri> DIRS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Only the slow path (looking up/creating the subfolder) is synchronized, so simultaneous downloads don't
     *  create the same subfolder twice; once the folder is known, creating the file itself runs in parallel. */
    private static Uri createInTree(ContentResolver cr, Uri tree, String name, String mime, String folder) throws IOException {
        String sub = tree.getFragment();
        if (sub != null) {
            // no repeat: "Danbooru/mp4/" inside "danbooru" becomes "danbooru/mp4/" (plain string ops, no regex per file)
            String rest = folder;
            if (rest.equalsIgnoreCase(sub)) {
                rest = "";
            } else if (rest.length() > sub.length() && rest.regionMatches(true, 0, sub, 0, sub.length()) && rest.charAt(sub.length()) == '/') {
                rest = rest.substring(sub.length() + 1);
            }
            folder = rest.isEmpty() ? sub : sub + "/" + rest;
        }
        String key = tree.toString() + "|" + folder;
        Uri known = DIRS.get(key);
        if (known != null) {
            try {
                return made(DocumentsContract.createDocument(cr, known, mime, name));
            } catch (IOException | RuntimeException e) {
                // Folder deleted/duplicated: forgets it and redoes the path below.
                DIRS.remove(key, known);
            }
        }
        synchronized (DownloadFolder.class) {
            Uri raced = DIRS.get(key);
            if (raced != null) {
                try {
                    return made(DocumentsContract.createDocument(cr, raced, mime, name));
                } catch (IOException | RuntimeException e) {
                    DIRS.remove(key, raced);
                }
            }
            Uri dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            for (String part : folder.split("/")) {
                if (part.isEmpty()) {
                    continue;
                }
                String parent = DocumentsContract.getDocumentId(dir);
                Uri child = DocumentsContract.buildDocumentUriUsingTree(tree, parent + (parent.endsWith(":") ? "" : "/") + part);
                dir = isFolder(cr, child) ? child : made(DocumentsContract.createDocument(cr, dir, Document.MIME_TYPE_DIR, part));
            }
            Uri out = made(DocumentsContract.createDocument(cr, dir, mime, name));
            if (DIRS.size() > 200) {
                DIRS.clear();
            }
            DIRS.put(key, dir);
            return out;
        }
    }

    private static Uri made(Uri uri) throws IOException {
        if (uri == null) {
            throw new IOException("folder unavailable");
        }
        return uri;
    }

    private static boolean isFolder(ContentResolver cr, Uri uri) {
        try (Cursor q = cr.query(uri, new String[]{Document.COLUMN_MIME_TYPE}, null, null, null)) {
            return q != null && q.moveToFirst() && Document.MIME_TYPE_DIR.equals(q.getString(0));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Makes the file visible to other apps. */
    static void publish(Context context, Uri uri) {
        if (DocumentsContract.isTreeUri(uri)) {
            return;
        }
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Downloads.IS_PENDING, 0);
        context.getContentResolver().update(uri, cv, null, null);
    }

    static void delete(Context context, Uri uri) {
        try {
            if (DocumentsContract.isTreeUri(uri)) {
                DocumentsContract.deleteDocument(context.getContentResolver(), uri);
            } else {
                context.getContentResolver().delete(uri, null, null);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
