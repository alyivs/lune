package app.lune;

import android.app.Dialog;
import android.app.role.RoleManager;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The first-run setup: five short screens with one main choice each. The moon on top waxes as you advance, and the whole
 * screen takes the colors of the theme as soon as you touch it. Everything can be changed later in settings.
 */
final class Welcome {
    static final int ROLEREQ = 4720;

    private static final int LAST = 7;
    private static final String[] PICKS = {
            "google.com|Google", "youtube.com|YouTube", "music.youtube.com|YT Music", "instagram.com|Instagram",
            "x.com|X", "pinterest.com|Pinterest", "reddit.com|Reddit", "tiktok.com|TikTok",
            "web.whatsapp.com|WhatsApp", "web.telegram.org|Telegram", "spotify.com|Spotify", "netflix.com|Netflix",
            "twitch.tv|Twitch", "github.com|GitHub", "chatgpt.com|ChatGPT", "claude.ai|Claude",
            "gemini.google.com|Gemini", "pt.wikipedia.org|Wikipedia", "amazon.com.br|Amazon", "mail.google.com|Gmail"};
    private static final String[] ENGINE_NOTES = {"The one most people use", "Does not keep your searches", "Its own independent index"};

    private final MainActivity act;
    private final Dialog dialog;
    private final int themeBefore;
    private int chosen;
    private int step;
    private int painted = -1;
    private boolean uiDirty;
    private android.webkit.WebView home;

    private Welcome(MainActivity act) {
        this.act = act;
        themeBefore = Ui.theme;
        chosen = Ui.theme;
        dialog = new Dialog(act, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
    }

    static void show(MainActivity act) {
        new Welcome(act).open();
    }

    private MoonPhase moon;
    private LinearLayout shell;
    private FrameLayout stage;
    private TextView back;
    private TextView next;
    private TextView skip;

    private void open() {
        dialog.setCancelable(false);
        shell = new LinearLayout(act);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets bars = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return in;
        });

        moon = new MoonPhase(act);
        shell.addView(moon, new LinearLayout.LayoutParams(-1, dp(200)));
        stage = new FrameLayout(act);
        shell.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout nav = new LinearLayout(act);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(dp(24), dp(10), dp(24), dp(20));
        back = Ui.label(act, "Back", 15, Ui.DIM);
        back.setGravity(Gravity.CENTER);
        skip = Ui.label(act, "Skip setup", 15, Ui.DIM);
        skip.setGravity(Gravity.CENTER);
        next = Ui.label(act, "", 16, Ui.BAR);
        next.setGravity(Gravity.CENTER);
        next.setTypeface(Ui.medium());
        nav.addView(back, new LinearLayout.LayoutParams(dp(72), dp(54)));
        nav.addView(skip, new LinearLayout.LayoutParams(dp(96), dp(54)));
        nav.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(dp(180), dp(54)));
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        Ui.press(back);
        Ui.press(skip);
        Ui.press(next);
        back.setOnClickListener(v -> go(step - 1));
        skip.setOnClickListener(v -> finish());
        next.setOnClickListener(v -> {
            if (step < LAST) {
                go(step + 1);
            } else {
                finish();
            }
        });
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != KeyEvent.KEYCODE_BACK || step == 0) {
                return false;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                go(step - 1);
            }
            return true;
        });
        dialog.setOnDismissListener(d -> {
            act.welcomeRepaint = null;
            DownloadNotice.stopPreview();
            dropHome();
        });
        dialog.setContentView(shell);
        dialog.getWindow().setLayout(-1, -1);
        go(0);
        dialog.show();
        tint();
    }

    /** Colors of the frame around the screens; called again when the theme changes. */
    private void tint() {
        android.view.Window w = dialog.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            int dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(Ui.light() ? dark : 0, dark);
        }
        shell.setBackgroundColor(Ui.BG);
        back.setTextColor(Ui.DIM);
        skip.setTextColor(Ui.DIM);
        next.setTextColor(Ui.BAR);
        next.setBackground(Ui.round(Ui.HONEY, dp(27)));
        moon.refresh();
    }

    private void go(int to) {
        boolean forward = to >= step;
        step = to;
        act.welcomeRepaint = null;
        paint();
        // the first screen is all sky; the others need the room
        moon.getLayoutParams().height = dp(step == 0 ? 200 : 76);
        moon.requestLayout();
        moon.setPhase(step / (float) LAST);
        if (Motion.moving()) {
            View page = stage.getChildAt(0);
            page.setAlpha(0f);
            page.setTranslationX(dp(forward ? 32 : -32));
            page.animate().alpha(1f).translationX(0f).setDuration(220);
        }
    }

    private void paint() {
        // a choice repaints the screen: stay where the person had scrolled to
        View old = stage.getChildAt(0);
        int at = old != null && painted == step ? old.getScrollY() : 0;
        painted = step;
        DownloadNotice.stopPreview();
        dropHome();
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(4), dp(24), dp(12));
        if (step == 0) {
            hello(body);
        } else if (step == 1) {
            theme(body);
        } else if (step == 2) {
            bar(body);
        } else if (step == 3) {
            tabs(body);
        } else if (step == 4) {
            favorites(body);
        } else if (step == 5) {
            downloads(body);
        } else if (step == 6) {
            search(body);
        } else {
            ready(body);
        }
        ScrollView sv = new ScrollView(act);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        stage.removeAllViews();
        stage.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        sv.post(() -> sv.scrollTo(0, at));
        back.setVisibility(step == 0 ? View.GONE : View.VISIBLE);
        skip.setVisibility(step == 0 ? View.VISIBLE : View.GONE);
        next.setText(step == 0 ? "Get started" : step == LAST ? "Start browsing" : "Continue");
    }

    private void heading(LinearLayout body, String title, String sub) {
        TextView t = Ui.label(act, title, 30, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setTypeface(Ui.serif());
        body.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = Ui.label(act, sub, 15, Ui.DIM);
        s.setGravity(Gravity.START);
        s.setPadding(0, dp(6), 0, dp(20));
        s.setLineSpacing(0, 1.2f);
        body.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private void hello(LinearLayout body) {
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView name = Ui.label(act, "lune browser", 42, Ui.TEXT);
        name.setGravity(Gravity.CENTER);
        name.setTypeface(Ui.sansLight());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(24);
        body.addView(name, lp);
        TextView tag = Ui.label(act, "A small browser for quiet nights.\nLet's make it yours.", 17, Ui.DIM);
        tag.setGravity(Gravity.CENTER);
        tag.setTypeface(Ui.serifItalic());
        tag.setLineSpacing(0, 1.4f);
        tag.setPadding(0, dp(14), 0, 0);
        body.addView(tag, new LinearLayout.LayoutParams(-1, -2));
    }

    private void theme(LinearLayout body) {
        heading(body, "Pick your night", "This is your real start page. " + Ui.THEME_NAMES[chosen] + ": " + Ui.THEME_NOTES[chosen] + ".");
        LinearLayout mock = new LinearLayout(act);
        mock.setOrientation(LinearLayout.VERTICAL);
        mock.setBackground(Ui.round(Ui.BAR, dp(22)));
        mock.setPadding(dp(8), dp(8), dp(8), dp(8));
        mock.addView(address(act.barLook()), new LinearLayout.LayoutParams(-1, dp(40)));
        home = new android.webkit.WebView(act);
        home.getSettings().setJavaScriptEnabled(true);
        home.getSettings().setUseWideViewPort(true);
        home.getSettings().setLoadWithOverviewMode(true);
        home.setBackgroundColor(Ui.BG);
        home.setOnTouchListener((v, e) -> true);
        home.setFocusable(false);
        home.setVerticalScrollBarEnabled(false);
        Ui.clip(home, dp(16));
        // a wider page than the card, so the whole start page fits in small
        home.loadDataWithBaseURL(Home.BASE, Home.html(act).replace("width=device-width,initial-scale=1", "width=600"), "text/html", "utf-8", null);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, dp(190));
        hp.topMargin = dp(8);
        mock.addView(home, hp);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.bottomMargin = dp(10);
        body.addView(mock, mp);
        LinearLayout row = null;
        for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(act);
                body.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final int idx = i;
            int[] p = Ui.palette(i);
            LinearLayout cell = new LinearLayout(act);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(6), 0, dp(6));
            FrameLayout ring = new FrameLayout(act);
            GradientDrawable outer = new GradientDrawable();
            outer.setShape(GradientDrawable.OVAL);
            outer.setStroke(dp(2), i == chosen ? Ui.HONEY : 0);
            ring.setBackground(outer);
            // each theme is its own little moon: its night sky, with its two colors on the lit side
            GradientDrawable disc = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{p[0], p[0], p[4], p[6]});
            disc.setShape(GradientDrawable.OVAL);
            disc.setStroke(dp(1), Ui.a(Ui.TEXT, 0x33));
            View face = new View(act);
            face.setBackground(disc);
            ring.addView(face, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            cell.addView(ring, new LinearLayout.LayoutParams(dp(54), dp(54)));
            TextView label = Ui.label(act, Ui.THEME_NAMES[i], 13, i == chosen ? Ui.TEXT : Ui.DIM);
            label.setGravity(Gravity.CENTER);
            cell.addView(label);
            cell.setSelected(i == chosen);
            cell.setOnClickListener(v -> {
                if (chosen == idx) {
                    return;
                }
                tick(v);
                chosen = idx;
                Ui.apply(idx);
                tint();
                paint();
            });
            Ui.press(cell);
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    private void dropHome() {
        if (home != null) {
            android.webkit.WebView w = home;
            home = null;
            if (w.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) w.getParent()).removeView(w);
            }
            w.destroy();
        }
    }

    /** The address bar as the browser draws it. */
    private LinearLayout address(int look) {
        LinearLayout address = new LinearLayout(act);
        address.setGravity(Gravity.CENTER_VERTICAL);
        address.setPadding(dp(8), 0, dp(12), 0);
        address.setBackground(new BarSkin(look, dp(20), act.getResources().getDisplayMetrics().density));
        address.addView(Ui.avatar(act, 28), new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView hint = Ui.label(act, "Search or type an address", 13, Ui.TEXT);
        hint.setGravity(Gravity.START);
        hint.setSingleLine(true);
        hint.setPadding(dp(10), 0, 0, 0);
        address.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        address.addView(new Icons(act, Icons.STAR, Ui.TEXT), new LinearLayout.LayoutParams(dp(18), dp(18)));
        return address;
    }

    private void bar(LinearLayout body) {
        heading(body, "Address bar", "Tap the one you like. These are drawn exactly as in the browser.");
        for (int i = 0; i < MainActivity.BAR_NAMES.length; i++) {
            final int idx = i;
            sample(body, MainActivity.BAR_NAMES[i], address(i), dp(40), i == act.barLook(), () -> {
                Store.setNum(act, "topbar", idx);
                act.barSig = "";
                uiDirty = true;
                paint();
            });
        }
        body.addView(act.toggleRow("▭", "Button bar at the bottom", "Home, tabs, favorite and downloads within reach of your thumb", Store.flag(act, "navbar", true), on -> {
            Store.setFlag(act, "navbar", on);
            uiDirty = true;
        }), spaced());
    }

    private void tabs(LinearLayout body) {
        heading(body, "Tabs", "Real tabs in each style.");
        body.addView(act.toggleRow("i:tabs", "Show tabs at the top", "Side by side, under the address bar", Store.flag(act, "tabstrip", true), on -> {
            Store.setFlag(act, "tabstrip", on);
            uiDirty = true;
        }), spaced());
        java.util.List<String[]> sites = act.sampleSites();
        for (int i : TabArt.ORDER) {
            final int idx = i;
            LinearLayout row = new LinearLayout(act);
            row.setGravity(Gravity.CENTER_VERTICAL);
            act.fillTabSample(row, i, sites);
            sample(body, TabArt.NAMES[i], row, dp(i == TabArt.PHOTO ? 36 : 30), i == TabArt.look(act), () -> {
                Store.tabPhoto(act, idx == TabArt.PHOTO);
                Store.setFlag(act, "tabmode_thin1", true);
                if (idx != TabArt.PHOTO) {
                    Store.setNum(act, "tablook3", idx);
                }
                uiDirty = true;
                paint();
            });
        }
    }

    private void favorites(LinearLayout body) {
        heading(body, "Your favorites", "Tap the sites you want one touch away.");
        java.util.Set<String> mine = new java.util.HashSet<>();
        for (String[] f : Store.favs(act)) {
            mine.add(MainActivity.favHost(f[0]));
        }
        java.util.List<String[]> all = new java.util.ArrayList<>();
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (String one : PICKS) {
            String[] a = one.split("\\|", 2);
            all.add(a);
            listed.add(a[0]);
        }
        // sites typed by hand join the grid
        for (String[] f : Store.favs(act)) {
            String host = MainActivity.favHost(f[0]);
            if (listed.add(host)) {
                all.add(new String[]{host, MainActivity.favName(f, 12)});
            }
        }
        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(act);
                body.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(site(all.get(i)[0], all.get(i)[1], mine.contains(all.get(i)[0])), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        for (int i = all.size(); i % 4 != 0; i++) {
            row.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        android.widget.EditText own = new android.widget.EditText(act);
        own.setHint("Another site, like example.com");
        own.setSingleLine(true);
        own.setTextSize(15);
        own.setTextColor(Ui.TEXT);
        own.setHintTextColor(Ui.DIM);
        own.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        own.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        own.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x0E), dp(18)));
        own.setPadding(dp(18), dp(12), dp(18), dp(12));
        own.setOnEditorActionListener((v, action, e) -> {
            String host = MainActivity.favHost(v.getText().toString().trim());
            if (host.indexOf('.') < 1 || host.indexOf(' ') >= 0) {
                Toast.makeText(act.getApplicationContext(), "Type a site address, like example.com", Toast.LENGTH_SHORT).show();
                return true;
            }
            Store.favAdd(act, "https://" + host + "/", host);
            act.quickSig = null;
            paint();
            return true;
        });
        body.addView(own, spaced());

        label(body, "How the strip looks");
        java.util.List<String[]> sites = act.sampleSites();
        java.util.List<String[]> shown = sites.subList(0, Math.min(6, sites.size()));
        int current = Store.num(act, "favlook", 1);
        for (int i : MainActivity.STRIP_ORDER) {
            final int idx = i;
            LinearLayout strip = new LinearLayout(act);
            strip.setGravity(Gravity.CENTER_VERTICAL);
            act.fillQuick(strip, shown, i, false);
            sample(body, MainActivity.STRIPS[i], strip, dp(MainActivity.STRIP_H[i]), i == current, () -> {
                Store.setNum(act, "favlook", idx);
                act.quickSig = null;
                uiDirty = true;
                paint();
            });
        }
    }

    /** One site of the grid: its real icon, lit when it is a favorite. */
    private View site(String host, String name, boolean on) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(8), 0, dp(6));
        FrameLayout tile = new FrameLayout(act);
        GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x33) : Ui.a(Ui.TEXT, 0x0E), dp(18));
        g.setStroke(dp(2), on ? Ui.HONEY : 0);
        tile.setBackground(g);
        tile.addView(act.bareIcon(host, dp(30)), new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        cell.addView(tile, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView t = Ui.label(act, name, 12, on ? Ui.TEXT : Ui.DIM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(0, dp(4), 0, 0);
        cell.addView(t);
        cell.setContentDescription(name);
        cell.setSelected(on);
        cell.setOnClickListener(v -> {
            tick(v);
            if (on) {
                for (String[] f : Store.favs(act)) {
                    if (MainActivity.favHost(f[0]).equals(host)) {
                        Store.favRemove(act, f[0]);
                    }
                }
            } else {
                Store.favAdd(act, "https://" + host + "/", name);
            }
            act.quickSig = null;
            uiDirty = true;
            paint();
        });
        Ui.press(cell);
        return cell;
    }

    private void downloads(LinearLayout body) {
        heading(body, "Download notice", "This is the real notice, running an example download.");
        FrameLayout notice = new FrameLayout(act);
        notice.setBackground(Ui.round(Ui.BAR, dp(22)));
        Ui.clip(notice, dp(22));
        body.addView(notice, new LinearLayout.LayoutParams(-1, dp(140)));
        label(body, "Style");
        chips(body, DownloadNotice.LOOKS, DownloadNotice.look(act), i -> {
            Store.setNum(act, "dl_tag10", i);
            notice.post(() -> DownloadNotice.preview(act, notice));
        });
        notice.post(() -> DownloadNotice.preview(act, notice));
    }

    /** A choice shown with the real thing inside: the name on top, the sample below. */
    private void sample(LinearLayout body, String name, View real, int height, boolean on, Runnable pick) {
        LinearLayout card = card(on);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.START);
        card.setPadding(dp(12), dp(8), dp(12), dp(10));
        TextView t = Ui.label(act, on ? name + "  ✓" : name, 13, on ? Ui.HONEY : Ui.DIM);
        t.setGravity(Gravity.START);
        t.setPadding(dp(4), 0, 0, dp(6));
        card.addView(t);
        FrameLayout box = new FrameLayout(act) {
            @Override
            public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                return true;
            }
        };
        box.addView(real, new FrameLayout.LayoutParams(-1, height));
        card.addView(box, new LinearLayout.LayoutParams(-1, -2));
        card.setContentDescription(name);
        card.setSelected(on);
        View.OnClickListener tap = v -> {
            tick(v);
            pick.run();
        };
        card.setOnClickListener(tap);
        box.setOnClickListener(tap);
        body.addView(card, spaced());
    }

    private void search(LinearLayout body) {
        heading(body, "Choose your search", "Used when you type in the address bar.");
        int current = act.engineIndex();
        for (int i = 0; i < MainActivity.ENGINE_NAMES.length; i++) {
            final int idx = i;
            boolean on = i == current;
            LinearLayout row = card(on);
            LinearLayout words = words(MainActivity.ENGINE_NAMES[i], ENGINE_NOTES[i]);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(Ui.label(act, on ? "●" : "○", 18, on ? Ui.HONEY : Ui.DIM));
            row.setSelected(on);
            row.setOnClickListener(v -> {
                tick(v);
                Store.setNum(act, "engine", idx);
                paint();
            });
            body.addView(row, spaced());
        }
    }

    private void ready(LinearLayout body) {
        heading(body, "Full moon", "Three last things, and you're ready.");
        RoleManager roles = act.getSystemService(RoleManager.class);

        LinearLayout browser = card(false);
        browser.addView(words("Default browser", ""), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView browserNote = (TextView) ((LinearLayout) browser.getChildAt(0)).getChildAt(1);
        TextView set = Ui.label(act, "", 14, Ui.HONEY);
        set.setTypeface(Ui.medium());
        browser.addView(set);
        body.addView(browser, spaced());

        LinearLayout folder = card(false);
        folder.addView(words("Download folder", ""), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView folderNote = (TextView) ((LinearLayout) folder.getChildAt(0)).getChildAt(1);
        TextView change = Ui.label(act, "Change", 14, Ui.HONEY);
        change.setTypeface(Ui.medium());
        folder.addView(change);
        body.addView(folder, spaced());

        body.addView(act.toggleRow("☂", "Block ads and trackers", "On every website", Store.ads(act), on -> Store.ads(act, on)), spaced());

        Runnable repaint = () -> {
            boolean held = roles.isRoleHeld(RoleManager.ROLE_BROWSER);
            browserNote.setText(held ? "lune opens your links" : "Open links from other apps in lune");
            set.setText(held ? "Done ✓" : "Set");
            browser.setEnabled(!held);
            folderNote.setText(Store.downloadTree(act).isEmpty() ? "Download" : DownloadFolder.label(act));
        };
        act.welcomeRepaint = repaint;
        repaint.run();
        browser.setOnClickListener(v -> {
            try {
                act.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), ROLEREQ);
            } catch (RuntimeException e) {
                Toast.makeText(act.getApplicationContext(), "Set it in Android settings, under default apps", Toast.LENGTH_LONG).show();
            }
        });
        folder.setOnClickListener(v -> act.pickDownloadFolder());
    }

    private void finish() {
        Store.setFlag(act, "welcomed2", true);
        dialog.dismiss();
        // the preview painted with the new colors; put the old ones back so the app notices the change
        Ui.apply(themeBefore);
        for (Tab x : act.allTabs()) {
            x.applyDark();
            x.applyShield();
        }
        act.quickSig = null;
        if (chosen != themeBefore) {
            act.applyTheme(chosen);
        } else if (uiDirty) {
            act.reskin(false);
        } else {
            act.updateBook();
        }
    }

    private LinearLayout card(boolean on) {
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));
        GradientDrawable g = Ui.round(on ? Ui.a(Ui.HONEY, 0x26) : Ui.a(Ui.TEXT, 0x0E), dp(18));
        g.setStroke(dp(1), on ? Ui.HONEY : 0);
        row.setBackground(g);
        Ui.press(row);
        return row;
    }

    private LinearLayout words(String title, String note) {
        LinearLayout w = new LinearLayout(act);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(0, 0, dp(12), 0);
        TextView t = Ui.label(act, title, 16, Ui.TEXT);
        t.setGravity(Gravity.START);
        TextView n = Ui.label(act, note, 13, Ui.DIM);
        n.setGravity(Gravity.START);
        w.addView(t);
        w.addView(n);
        return w;
    }

    private void label(LinearLayout body, String text) {
        TextView t = Ui.label(act, text, 14, Ui.DIM);
        t.setGravity(Gravity.START);
        t.setPadding(0, dp(18), 0, dp(8));
        body.addView(t);
    }

    private void chips(LinearLayout body, String[] names, int selected, java.util.function.IntConsumer pick) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(act);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(act);
        TextView[] all = new TextView[names.length];
        java.util.function.IntConsumer mark = at -> {
            for (int i = 0; i < all.length; i++) {
                all[i].setBackground(Ui.round(i == at ? Ui.HONEY : Ui.a(Ui.TEXT, 0x12), dp(19)));
                all[i].setTextColor(i == at ? Ui.BAR : Ui.TEXT);
                all[i].setSelected(i == at);
            }
        };
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = Ui.label(act, names[i], 14, Ui.TEXT);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(16), 0, dp(16), 0);
            c.setOnClickListener(v -> {
                tick(v);
                mark.accept(idx);
                pick.accept(idx);
            });
            Ui.press(c);
            all[i] = c;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
            lp.rightMargin = dp(8);
            row.addView(c, lp);
        }
        mark.accept(selected);
        hs.addView(row);
        body.addView(hs, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        return lp;
    }

    private static void tick(View v) {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
    }

    private int dp(int v) {
        return Ui.dp(act, v);
    }
}
