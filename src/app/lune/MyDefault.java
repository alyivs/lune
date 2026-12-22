package app.lune;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The saved "default": a copy of the settings as they were, for the "Reset to default" button to restore.
 * Favorites stay out, and so does anything that is data (tabs, history, accounts).
 */
final class MyDefault {
    private static final Set<String> KEYS = new HashSet<>(Arrays.asList(
            "ads", "dark", "dark_light", "danger", "simple", "theme5", "dl_stay", "dl_tag10", "dl_motion", "motion", "pin_motion", "nh_name", "homepic",
            "tr_lang", "auto_translate", "site_rules", "engine", "textzoom", "topbar", "hidemode",
            "clipmode", "clippos", "clipstay", "fake_zone", "reader_font", "reader_theme",
            "danbooru_columns", "danbooru_ratings", "pop_mix", "pop_dice", "pin_size", "fav_look", "favlook", "tablook2", "tablook3", "tabname_mode"));

    /** Favorites and "already did this once" marks: the default neither stores nor touches them. */
    private static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            "f_starquick", "f_favs_reset1", "f_favs_seed20", "f_welcomed2",
            "f_wipe_off1", "f_layout_reset1", "f_home_folder1", "f_tabmode_photo1", "f_tabmode_fix1", "f_tabmode_thin1", "f_favs_seed5_v1", "f_favs_unseed1"));

    private MyDefault() {
    }

    private static boolean setting(String k) {
        return !SKIP.contains(k) && !k.startsWith("f_news_") && (k.startsWith("f_") || k.startsWith("talk_") || KEYS.contains(k));
    }

    private static SharedPreferences file(Context c, String name) {
        return c.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** Stores the current setup, once only. */
    static void keepOnce(Context c) {
        if (!file(c, "my_default").getBoolean("ready", false)) {
            keep(c);
        }
    }

    /** The current setup becomes the default. */
    static void keep(Context c) {
        copy(file(c, "lune"), file(c, "my_default"), true);
        copy(file(c, "filter_lists"), file(c, "my_default_filters"), false);
        file(c, "my_default").edit().putBoolean("ready", true).apply();
    }

    /** Restores everything the default stores. */
    static void restore(Context c) {
        apply(file(c, "my_default"), file(c, "lune"), true);
        apply(file(c, "my_default_filters"), file(c, "filter_lists"), false);
        // Favorites back on top, as on a fresh install.
        Store.setFlag(c, "quickbar", true);
        Store.setFlag(c, "quickbottom", false);
        // The real default is the thin strip: the appearance ↺ always goes back to it.
        Store.tabPhoto(c, false);
        Store.setFlag(c, "tabmode_thin1", true);
        DownloadFolder.useSiteDefaults(c);
    }

    private static boolean wanted(String k, boolean main) {
        return main ? setting(k) : k.startsWith("on_");
    }

    private static void copy(SharedPreferences from, SharedPreferences to, boolean main) {
        SharedPreferences.Editor e = to.edit().clear();
        for (Map.Entry<String, ?> it : from.getAll().entrySet()) {
            if (wanted(it.getKey(), main)) {
                put(e, it.getKey(), it.getValue());
            }
        }
        e.apply();
    }

    /** What was turned on later and didn't exist in the default stops existing again (that is, back to factory). */
    private static void apply(SharedPreferences from, SharedPreferences to, boolean main) {
        SharedPreferences.Editor e = to.edit();
        for (String k : to.getAll().keySet()) {
            if (wanted(k, main)) {
                e.remove(k);
            }
        }
        for (Map.Entry<String, ?> it : from.getAll().entrySet()) {
            if (wanted(it.getKey(), main)) {
                put(e, it.getKey(), it.getValue());
            }
        }
        e.apply();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor e, String k, Object v) {
        if (v instanceof Boolean) {
            e.putBoolean(k, (Boolean) v);
        } else if (v instanceof Integer) {
            e.putInt(k, (Integer) v);
        } else if (v instanceof Long) {
            e.putLong(k, (Long) v);
        } else if (v instanceof Float) {
            e.putFloat(k, (Float) v);
        } else if (v instanceof String) {
            e.putString(k, (String) v);
        } else if (v instanceof Set) {
            e.putStringSet(k, new HashSet<>((Set<String>) v));
        }
    }
}
