package app.lune;

import android.app.Application;

/** Wakes the WebView engine in the background as soon as the process starts: the first tab stops waiting for it. */
public final class App extends Application {

    private static final java.util.concurrent.ExecutorService START_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "wv-start");
                t.setDaemon(true);
                return t;
            });

    /** Cached result of the startup-mode feature check: avoids throwing/catching on WebViews that don't have it. */
    private static volatile int startupSupported = -1;

    private static boolean canStartUp(android.content.Context c) {
        int v = startupSupported;
        if (v < 0) {
            try {
                boolean ok = androidx.webkit.WebViewFeature.isStartupFeatureSupported(c,
                        androidx.webkit.WebViewFeature.STARTUP_FEATURE_SET_UI_THREAD_STARTUP_MODE)
                        || androidx.webkit.WebViewFeature.isStartupFeatureSupported(c,
                        androidx.webkit.WebViewFeature.STARTUP_FEATURE_SET_UI_THREAD_STARTUP_MODE_V2);
                v = ok ? 1 : 0;
            } catch (Throwable t) {
                v = 0;
            }
            startupSupported = v;
        }
        return v == 1;
    }

    /** The UI-thread part of the startup only runs once per process (activity recreation doesn't repeat it). */
    private static final java.util.concurrent.atomic.AtomicBoolean FINISH_DONE =
            new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Completes the WebView startup on the UI thread, with the screen already built (startUpWebView docs):
     * at first it only runs what can stay off the UI thread, so it doesn't delay building the screen.
     */
    static void finishStartUp(android.content.Context c) {
        if (!canStartUp(c) || !FINISH_DONE.compareAndSet(false, true)) {
            return;
        }
        try {
            androidx.webkit.WebViewStartUpConfig cfg = new androidx.webkit.WebViewStartUpConfig.Builder(START_EXEC)
                    .setShouldRunUiThreadStartUpTasks(true)
                    .build();
            androidx.webkit.WebViewCompat.startUpWebView(c, cfg, result -> warmRenderer());
        } catch (Throwable ignored) {
            FINISH_DONE.set(false);
        }
    }

    /** Starts preparing the renderer process before the first page: the first navigation waits less. */
    private static void warmRenderer() {
        try {
            if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WARM_UP_RENDERER_PROCESS)) {
                return;
            }
            androidx.webkit.Profile p = androidx.webkit.ProfileStore.getInstance()
                    .getProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME);
            if (p != null) {
                p.warmUpRendererProcess();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Last prefetch request: the new one cancels the previous one so it doesn't download two destinations for nothing. */
    private static volatile android.os.CancellationSignal prefetchCancel;
    /** Name of the profile that already received the SpeculativeLoadingConfig (avoids reapplying on every tap). */
    private static volatile String prefetchConfig = "";
    /** Cached feature check: the prefetch call runs on every held link and the check doesn't change during the process. */
    private static volatile int prefetchSupported = -1;

    private static boolean canPrefetch() {
        int v = prefetchSupported;
        if (v < 0) {
            try {
                v = androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.PROFILE_URL_PREFETCH) ? 1 : 0;
            } catch (Throwable t) {
                v = 0;
            }
            prefetchSupported = v;
        }
        return v == 1;
    }

    /**
     * Prepares the destination of a held link (WebView speculative prefetch): when the person taps
     * "open", the HTML may already arrive ready. https only, and only when the device's WebView has the feature;
     * any failure is ignored — it's a head start, it doesn't change what the page does.
     * MainActivity.linkMenu can call it alongside Tab.preconnect.
     */
    static void prefetch(Tab t, String url) {
        if (url == null || !url.startsWith("https://")) {
            return;
        }
        try {
            if (!canPrefetch()) {
                return;
            }
            androidx.webkit.Profile profile;
            if (t != null && t.incognito) {
                profile = Incognito.profile();
            } else {
                androidx.webkit.ProfileStore store = androidx.webkit.ProfileStore.getInstance();
                profile = store.getProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME);
                if (profile == null) {
                    profile = store.getOrCreateProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME);
                }
            }
            if (profile == null) {
                return;
            }
            // Prefetch only works with the SpeculativeLoadingConfig set on the profile: few destinations at a time and short validity.
            String name = profile.getName();
            if (name != null && !name.equals(prefetchConfig)) {
                profile.setSpeculativeLoadingConfig(new androidx.webkit.SpeculativeLoadingConfig.Builder()
                        .setMaxPrefetches(2)
                        .setMaxPrerenders(0)
                        .setPrefetchTtlSeconds(60)
                        .build());
                prefetchConfig = name;
            }
            android.os.CancellationSignal old = prefetchCancel;
            android.os.CancellationSignal signal = new android.os.CancellationSignal();
            prefetchCancel = signal;
            if (old != null) {
                try {
                    old.cancel();
                } catch (Throwable ignored) {
                }
            }
            profile.prefetchUrlAsync(url, signal, START_EXEC, new androidx.webkit.OutcomeReceiverCompat<Void, androidx.webkit.PrefetchException>() {
                @Override
                public void onResult(Void result) {
                }

                @Override
                public void onError(androidx.webkit.PrefetchException error) {
                }
            });
        } catch (Throwable ignored) {
            // WebView without prefetch or address refused: just loses the advantage, nothing breaks.
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // Asks for the preference files right away: getSharedPreferences starts the load in the background and returns
        // immediately, so the XML parse overlaps with the rest of the process start instead of waiting for the screen.
        try {
            android.content.Context app = getApplicationContext();
            app.getSharedPreferences("lune", android.content.Context.MODE_PRIVATE);
            app.getSharedPreferences("my_default", android.content.Context.MODE_PRIVATE);
            app.getSharedPreferences("my_default_filters", android.content.Context.MODE_PRIVATE);
        } catch (Throwable ignored) {
        }
        // Data that the first typing/Download will read: starts loading before the screen exists (preferences included).
        try {
            Thread warm = new Thread(() -> {
                try {
                    Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
                    // The preference handles were already requested on the main thread above; this waits for the load.
                    Store.prefs(this);
                    // Smallest caches read while buildUi()/onResume run: warm them before the heavier work below.
                    Store.favs(this);
                    Store.history(this);
                    // Profile and bar photo: decoded off the main thread.
                    Ui.warm(this);
                    // The home page (html already with the theme colors) ready for the first WebView.
                    Home.warm(this);
                    Downloader.items(this);
                } catch (Throwable ignored) {
                }
            }, "b2-warm");
            warm.setDaemon(true);
            warm.start();
        } catch (Throwable ignored) {
        }
        if (canStartUp(this)) {
            try {
                // At first only the part that runs off the UI thread; the rest finishes in finishStartUp(), with the screen already built.
                androidx.webkit.WebViewStartUpConfig cfg = new androidx.webkit.WebViewStartUpConfig.Builder(START_EXEC)
                        .setShouldRunUiThreadStartUpTasks(false)
                        .build();
                androidx.webkit.WebViewCompat.startUpWebView(this, cfg, result -> {
                });
            } catch (Throwable ignored) {
                // WebView version without this feature: the first tab loads the engine on its own, as before.
            }
        }
        // The block lists already start loading before the screen exists: the first page doesn't wait for them.
        try {
            AdBlock.load(this);
            FilterLists.init(this);
            Threats.refresh(this);
        } catch (RuntimeException ignored) {
        }
    }
}
