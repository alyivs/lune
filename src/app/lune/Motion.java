package app.lune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.provider.Settings;
import android.view.Window;

/**
 * The general animation switch. Off, every animator in the app runs with no duration (what waits for its end still happens)
 * and the hand-drawn loops stand still.
 */
final class Motion {
    static final String KEY = "motion";
    private static boolean on = true;

    private Motion() {
    }

    /** Whether things move in lune right now. */
    static boolean moving() {
        return on;
    }

    private static float system(Context c) {
        return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
    }

    /** What the switch shows: what was chosen here or, until then, what the system does. */
    static boolean chosen(Context c) {
        return Store.flag(c, KEY, system(c) > 0f);
    }

    /** Reflective entry point looked up once: apply() runs on every return to the app. */
    private static volatile java.lang.reflect.Method scaleMethod;

    /** Applies the choice to this process. The system puts its own scale back at times, so it is called again on every return to the app. */
    static void apply(Context c) {
        // One system read serves both the stored choice's default and the scale itself (before, Settings was queried twice).
        float own = system(c);
        on = Store.flag(c, KEY, own > 0f);
        // turned on here while the system has them off: the choice made here counts
        float scale = !on ? 0f : own > 0f ? own : 1f;
        try {
            java.lang.reflect.Method m = scaleMethod;
            if (m == null) {
                m = ValueAnimator.class.getMethod("setDurationScale", float.class);
                scaleMethod = m;
            }
            m.invoke(null, scale);
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.w("lune", "animation scale not available", e);
        }
    }

    /** Sheets just show up when nothing should move. */
    static void window(Window w) {
        if (!moving()) {
            w.setWindowAnimations(0);
        }
    }
}
