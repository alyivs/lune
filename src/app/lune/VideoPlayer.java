package app.lune;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.util.Locale;

/** The app's own video and audio player: opens what was downloaded without depending on another app. */
final class VideoPlayer {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final float[] SPEEDS = {1f, 1.25f, 1.5f, 2f, 0.75f};

    private final Context context;
    private final Dialog dialog;
    private final VideoView video;
    private final FrameLayout root;
    private final LinearLayout top;
    private final LinearLayout bottom;
    private final TextView play;
    private final TextView time;
    private final TextView hud;
    private final TextView speedBtn;
    private final SeekBar seek;
    private final String key;
    private final AudioManager audio;
    private MediaPlayer mp;
    private int speed;
    private boolean dragging;
    private boolean barsOn = true;
    private boolean closed;
    private boolean tickPosted;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            tickPosted = false;
            if (closed) {
                return;
            }
            if (video.isPlaying() && !dragging) {
                int pos = video.getCurrentPosition();
                int dur = video.getDuration();
                seek.setProgress(pos);
                boolean durChanged = false;
                if (dur != durShown) {
                    durShown = dur;
                    durText = clock(dur);
                    durChanged = true;
                }
                int sec = pos / 1000;
                if (sec != shownSec || durChanged) {
                    shownSec = sec;
                    String now = clock(pos) + " / " + durText;
                    if (!now.contentEquals(time.getText())) {
                        time.setText(now);
                    }
                }
            }
            // Paused with the dialog open: waking the main thread twice a second to re-check isPlaying() buys nothing.
            // The loop stops here and startTick() (play button, onPrepared) restarts it when playback resumes.
            if (video.isPlaying() || dragging) {
                tickPosted = true;
                MAIN.postDelayed(this, 500);
            }
        }
    };

    private void startTick() {
        if (!closed && !tickPosted) {
            tickPosted = true;
            MAIN.post(tick);
        }
    }
    private final Runnable hide = () -> bars(false);
    private int durShown = -1;
    private int shownSec = -1;
    private String durText = "";

    static boolean isMedia(String name, String mime) {
        if (mime != null && (mime.startsWith("video/") || mime.startsWith("audio/"))) {
            return true;
        }
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp4") || n.endsWith(".m4v") || n.endsWith(".webm") || n.endsWith(".mkv")
                || n.endsWith(".mov") || n.endsWith(".3gp") || n.endsWith(".avi") || n.endsWith(".mp3")
                || n.endsWith(".m4a") || n.endsWith(".aac") || n.endsWith(".ogg") || n.endsWith(".opus")
                || n.endsWith(".wav") || n.endsWith(".flac");
    }

    static void open(Context context, String uri, String title) {
        new VideoPlayer(context, uri, title);
    }

    private VideoPlayer(Context context, String uri, String title) {
        this.context = context;
        this.key = "vid_" + Integer.toHexString(uri.hashCode());
        Palette.sync();
        audio = context.getSystemService(AudioManager.class);
        dialog = new Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        root = new FrameLayout(context);
        root.setBackgroundColor(Color.BLACK);
        video = new VideoView(context);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        hud = BrowserSheets.label(context, "", 16, Palette.text, true);
        hud.setGravity(Gravity.CENTER);
        hud.setPadding(dp(18), dp(12), dp(18), dp(12));
        hud.setBackground(Palette.roundRect(0xCC000000, 0, 0, dp(18)));
        hud.setVisibility(View.GONE);
        root.addView(hud, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(12), dp(8));
        top.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xCC000000, 0x00000000}));
        TextView back = BrowserSheets.label(context, "‹", 26, Palette.text, false);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> dialog.dismiss());
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView name = BrowserSheets.label(context, title == null ? "" : title, 14, Palette.text, false);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        speedBtn = pill("1×");
        speedBtn.setOnClickListener(v -> {
            speed = (speed + 1) % SPEEDS.length;
            applySpeed();
            say(speedBtn.getText().toString());
        });
        top.addView(speedBtn);
        TextView rot = pill("⟳");
        rot.setOnClickListener(v -> {
            if (context instanceof Activity) {
                Activity a = (Activity) context;
                boolean land = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                a.setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.leftMargin = dp(8);
        top.addView(rot, rp);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        bottom = new LinearLayout(context);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(12), dp(10), dp(16), dp(16));
        bottom.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xCC000000, 0x00000000}));
        play = BrowserSheets.label(context, "❚❚", 20, Palette.text, true);
        play.setGravity(Gravity.CENTER);
        play.setOnClickListener(v -> toggle());
        bottom.addView(play, new LinearLayout.LayoutParams(dp(48), dp(48)));
        seek = new SeekBar(context);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Palette.accent));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Palette.accent));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) {
                    int dur = video.getDuration();
                    if (dur != durShown) {
                        durShown = dur;
                        durText = clock(dur);
                    }
                    String now = clock(p) + " / " + durText;
                    if (!now.contentEquals(time.getText())) {
                        time.setText(now);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                dragging = true;
                MAIN.removeCallbacks(hide);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                video.seekTo(s.getProgress());
                autoHide();
            }
        });
        bottom.addView(seek, new LinearLayout.LayoutParams(0, -2, 1f));
        time = BrowserSheets.label(context, "0:00", 12, Palette.text, false);
        time.setFontFeatureSettings("tnum");
        time.setPadding(dp(10), 0, 0, 0);
        bottom.addView(time);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        gestures();
        video.setOnPreparedListener(p -> {
            mp = p;
            seek.setMax(video.getDuration());
            int saved = Store.num(context, key, 0);
            if (saved > 3000 && saved < video.getDuration() - 5000) {
                video.seekTo(saved);
            }
            applySpeed();
            video.start();
            paintPlay();
            autoHide();
            startTick();
        });
        video.setOnCompletionListener(p -> {
            Store.setNum(context, key, 0);
            paintPlay();
            bars(true);
        });
        video.setOnErrorListener((p, what, extra) -> {
            say("I can't play this format");
            return true;
        });
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(-1, -1);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        dialog.setOnDismissListener(d -> {
            closed = true;
            Store.setNum(context, key, Math.max(0, video.getCurrentPosition()));
            MAIN.removeCallbacks(tick);
            tickPosted = false;
            MAIN.removeCallbacks(hide);
            MAIN.removeCallbacks(hideHud);
            video.stopPlayback();
            if (context instanceof Activity) {
                MainActivity.applyOrientation((Activity) context);
            }
        });
        dialog.show();
        video.setVideoURI(Uri.parse(uri));
        startTick();
    }

    private void toggle() {
        if (video.isPlaying()) {
            video.pause();
        } else {
            video.start();
        }
        paintPlay();
        autoHide();
        startTick();
    }

    private void paintPlay() {
        String next = video.isPlaying() ? "❚❚" : "▶";
        if (!next.contentEquals(play.getText())) {
            play.setText(next);
        }
    }

    private void applySpeed() {
        speedBtn.setText(String.format(Locale.ROOT, "%s×", SPEEDS[speed] == (int) SPEEDS[speed] ? String.valueOf((int) SPEEDS[speed]) : String.valueOf(SPEEDS[speed])));
        if (mp != null) {
            try {
                boolean was = video.isPlaying();
                mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(SPEEDS[speed]));
                if (!was) {
                    video.pause();
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void bars(boolean on) {
        barsOn = on;
        top.animate().alpha(on ? 1f : 0f).setDuration(160).start();
        bottom.animate().alpha(on ? 1f : 0f).setDuration(160).start();
        top.setVisibility(View.VISIBLE);
        if (on) {
            autoHide();
        }
    }

    private void autoHide() {
        MAIN.removeCallbacks(hide);
        if (video.isPlaying()) {
            MAIN.postDelayed(hide, 3000);
        }
    }

    /** Tap shows or hides; double tap skips 10 s; dragging on the left changes brightness and on the right the volume. */
    private void gestures() {
        final float[] start = new float[3];
        final boolean[] moved = {false};
        final int[] mode = {0};
        GestureDetector taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                bars(!barsOn);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                boolean right = e.getX() > root.getWidth() / 2f;
                int to = Math.max(0, Math.min(video.getDuration(), video.getCurrentPosition() + (right ? 10000 : -10000)));
                video.seekTo(to);
                say(right ? "+10 s" : "−10 s");
                return true;
            }
        });
        root.setOnTouchListener((v, e) -> {
            taps.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getX();
                    start[1] = e.getY();
                    moved[0] = false;
                    mode[0] = e.getX() < root.getWidth() / 2f ? 1 : 2;
                    start[2] = mode[0] == 1 ? brightness() : audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dy = start[1] - e.getY();
                    if (!moved[0] && Math.abs(dy) < dp(18)) {
                        break;
                    }
                    if (!moved[0] && Math.abs(e.getX() - start[0]) > Math.abs(dy)) {
                        break;
                    }
                    moved[0] = true;
                    float level = Math.max(0.02f, Math.min(1f, start[2] + dy / (root.getHeight() * 0.8f)));
                    if (mode[0] == 1) {
                        WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
                        lp.screenBrightness = level;
                        dialog.getWindow().setAttributes(lp);
                        say("☀ " + Math.round(level * 100) + "%");
                    } else {
                        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * max), 0);
                        say("♪ " + Math.round(level * 100) + "%");
                    }
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    private float brightness() {
        float b = dialog.getWindow().getAttributes().screenBrightness;
        if (b >= 0) {
            return b;
        }
        try {
            return android.provider.Settings.System.getInt(context.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (android.provider.Settings.SettingNotFoundException e) {
            return 0.5f;
        }
    }

    private void say(String text) {
        if (!text.contentEquals(hud.getText())) {
            hud.setText(text);
        }
        hud.setVisibility(View.VISIBLE);
        MAIN.removeCallbacks(hideHud);
        MAIN.postDelayed(hideHud, 900);
    }

    private final Runnable hideHud = new Runnable() {
        @Override
        public void run() {
            hud.setVisibility(View.GONE);
        }
    };

    private TextView pill(String text) {
        TextView t = BrowserSheets.label(context, text, 13, Palette.accent, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        t.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x22), 0, 0, dp(16)));
        return t;
    }

    private static String clock(int ms) {
        int s = Math.max(0, ms) / 1000;
        StringBuilder b = new StringBuilder(8);
        if (s >= 3600) {
            b.append(s / 3600).append(':');
            int m = s / 60 % 60;
            if (m < 10) {
                b.append('0');
            }
            b.append(m).append(':');
        } else {
            b.append(s / 60).append(':');
        }
        int sec = s % 60;
        if (sec < 10) {
            b.append('0');
        }
        b.append(sec);
        return b.toString();
    }

    private int dp(int v) {
        return Palette.dp(context, v);
    }
}
