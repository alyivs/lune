package app.lune;

import android.webkit.CookieManager;
import android.webkit.WebView;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

/**
 * Profile separate from incognito tabs: its own cookies, storage and cache.
 * Each session uses a new name, because WebView only lets you delete a profile that hasn't been opened in this process yet.
 * Main thread only.
 */
final class Incognito {
    private static final String PREFIX = "anon-";

    private static Profile current;
    private static boolean purged;

    private Incognito() {
    }

    private static volatile int support = -1;

    static boolean supported() {
        int s = support;
        if (s < 0) {
            s = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ? 1 : 0;
            support = s;
        }
        return s == 1;
    }

    /** Must come before any other use of the WebView. False if the device's WebView is old. */
    static boolean attach(WebView web) {
        if (!supported()) {
            return false;
        }
        if (current == null) {
            current = ProfileStore.getInstance().getOrCreateProfile(PREFIX + java.util.UUID.randomUUID());
        }
        WebViewCompat.setProfile(web, current.getName());
        return true;
    }

    static Profile profile() {
        return current;
    }

    /** The last incognito tab closed: wipes right away; the profile folder disappears on the next app open. */
    static void end() {
        Profile old = current;
        current = null;
        if (old != null) {
            CookieManager cookies = old.getCookieManager();
            cookies.removeAllCookies(null);
            cookies.flush();
            old.getWebStorage().deleteAllData();
            old.getGeolocationPermissions().clearAll();
        }
    }

    /** Saved for when the first page is opened: loading the WebView would delay the home screen. */
    static void purgeOnce() {
        if (!purged) {
            purged = true;
            purge();
        }
    }

    /** Deletes leftovers from previous sessions, including if the app was force-closed. */
    private static void purge() {
        if (!supported()) {
            return;
        }
        ProfileStore store = ProfileStore.getInstance();
        for (String name : store.getAllProfileNames()) {
            if (name.startsWith(PREFIX) && (current == null || !name.equals(current.getName()))) {
                try {
                    store.deleteProfile(name);
                } catch (IllegalStateException ignored) {
                    // Still open in this process; left for the next one.
                }
            }
        }
    }
}
