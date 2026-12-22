package app.lune;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Keeps the app alive while a tab plays with the screen off or the app in the background; notification with pause and close. */
public final class PlaybackService extends Service {
    private static final String CHANNEL = "playback";
    private static final int ID = 71;
    private static final String TOGGLE = "app.lune.TOGGLE";
    private static final String CLOSE = "app.lune.CLOSE";
    private static final String TOGGLE_JS = "(function(){var m=[].slice.call(document.querySelectorAll('video,audio'));"
            + "var p=m.filter(function(x){return !x.paused;});if(p.length){p.forEach(function(x){x.pause();});return 1;}"
            + "if(m[0]){m[0].play();}return 0;})()";

    private static final String STATE_JS = "(function(){var m=[].slice.call(document.querySelectorAll('video,audio'));"
            + "var p=m.filter(function(x){return !x.paused&&!x.ended;});return p.length?'playing':m.length?'paused':'none';})()";

    private static Tab tab;
    private final Handler h = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private NotificationManager nm;
    private boolean pausedByUser;
    private int silent;

    static void start(Context c, Tab t) {
        tab = t;
        try {
            c.startForegroundService(new Intent(c, PlaybackService.class));
        } catch (RuntimeException e) {
            // Android refused: releases the tab as on a normal exit.
            if (t.web instanceof MediaWebView) {
                ((MediaWebView) t.web).releaseHidden();
            }
            tab = null;
        }
    }

    static void stop(Context c) {
        tab = null;
        c.stopService(new Intent(c, PlaybackService.class));
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        Tab t = tab;
        if (t == null || t.web == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String act = i == null ? null : i.getAction();
        if (CLOSE.equals(act)) {
            t.web.evaluateJavascript("(function(){document.querySelectorAll('video,audio').forEach(function(x){x.pause();});})()", null);
            finish();
            return START_NOT_STICKY;
        }
        if (TOGGLE.equals(act)) {
            t.web.evaluateJavascript(TOGGLE_JS, r -> {
                pausedByUser = "0".equals(r) ? false : true;
                show();
            });
        }
        show();
        h.removeCallbacks(watch);
        h.postDelayed(watch, 3000);
        return START_NOT_STICKY;
    }

    /** Ends when nothing is playing anymore (and the user did not pause on purpose). */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            Tab t = tab;
            if (t == null || t.web == null) {
                return;
            }
            t.web.evaluateJavascript(STATE_JS, r -> {
                if (tab != t) {
                    return;
                }
                String state = r == null ? "" : r.replace("\"", "").trim();
                boolean playingNow = "playing".equals(state);
                if (!playingNow) {
                    AudioManager am = audio;
                    if (am == null) {
                        am = getSystemService(AudioManager.class);
                        audio = am;
                    }
                    playingNow = am != null && am.isMusicActive();
                }
                silent = playingNow || pausedByUser ? 0 : silent + 1;
                if (silent >= 2) {
                    finish();
                    return;
                }
                String title = t.web.getTitle();
                if (title == null || title.isEmpty()) {
                    title = Tab.pretty(t.url);
                }
                if (nm != null) {
                    nm.notify(ID, build(title, playingNow));
                }
                h.postDelayed(this, 3000);
            });
        }
    };

    private void finish() {
        h.removeCallbacks(watch);
        Tab t = tab;
        tab = null;
        if (t != null && t.web instanceof MediaWebView) {
            ((MediaWebView) t.web).releaseHidden();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private static volatile boolean channelReady;

    private void show() {
        Tab t = tab;
        if (t == null || t.web == null) {
            return;
        }
        NotificationManager mgr = nm;
        if (mgr == null) {
            mgr = getSystemService(NotificationManager.class);
            nm = mgr;
        }
        if (!channelReady) {
            channelReady = true;
            mgr.createNotificationChannel(new NotificationChannel(CHANNEL, "media playback", NotificationManager.IMPORTANCE_LOW));
        }
        String title = t.web.getTitle();
        if (title == null || title.isEmpty()) {
            title = Tab.pretty(t.url);
        }
        final String titleF = title;
        final NotificationManager mgrF = mgr;
        // Start right away with the toggle-based guess, then correct it from the page itself:
        // the text must reflect what is actually playing, not assume it.
        startForeground(ID, build(title, !pausedByUser), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        t.web.evaluateJavascript(STATE_JS, r -> {
            if (tab != t) {
                return;
            }
            String state = r == null ? "" : r.replace("\"", "").trim();
            // "none" (no media elements in the main document) only rewrites the text to paused:
            // audio can still be coming from an iframe, and the watch loop decides when to finish.
            mgrF.notify(ID, build(titleF, "playing".equals(state)));
        });
    }

    private Notification build(String title, boolean playingNow) {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText(playingNow ? "playing" : "paused")
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this,
                        playingNow ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play),
                        playingNow ? "pause" : "play", action(TOGGLE)).build())
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                        "close", action(CLOSE)).build())
                .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1))
                .setOngoing(true)
                .build();
    }

    private PendingIntent action(String a) {
        return PendingIntent.getService(this, a.hashCode(), new Intent(this, PlaybackService.class).setAction(a), PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(watch);
        // The static tab (and through it the WebView/activity) must not outlive the service when the
        // system tears it down without going through finish()/stop().
        tab = null;
        super.onDestroy();
    }
}
