package app.lune;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** The library: favorites, history and downloads in a single sheet, with search. */
final class Library {
    private static final int FAVS = 0, HIST = 1, DOWN = 2;

    private Library() {
    }

    /** Favorites, history and downloads: the sheet is neonbrowse's (LibrarySheet). */
    static void show(MainActivity act, int start) {
        Palette.sync();
        LibrarySheet.show(act, start, new BrowserSheets.Actions() {
            @Override
            public String[] page() {
                Tab t = act.currentTab();
                return t == null || t.url == null || !t.url.startsWith("http") ? new String[]{"", ""} : new String[]{t.title == null ? "" : t.title, t.url};
            }

            @Override
            public void showAddBookmark(String title, String url) {
                if (url == null || url.isEmpty()) {
                    act.toast("open a site before bookmarking ✧");
                    return;
                }
                Store.favAdd(act, url, title == null || title.isEmpty() ? Tab.pretty(url) : title);
                act.updateStar();
                act.toast("bookmarked ♡");
            }

            @Override
            public void openUrl(String url) {
                act.openUrl(url);
            }

            @Override
            public void openUrlInBackground(String url) {
                act.newTabHere(url, false);
            }

            @Override
            public void newTab(boolean incognito, String url) {
                act.newTab(url, true, incognito);
            }
        });
    }

    private static final java.util.Random RANDOM = new java.util.Random();
    /** Faces cropped per profile: decoding and cropping on every empty card was expensive. */
    private static final android.util.LruCache<Integer, android.graphics.Bitmap> FACES = new android.util.LruCache<Integer, android.graphics.Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(Integer key, android.graphics.Bitmap value) {
            return Math.max(1024, value.getByteCount());
        }
    };

    /** The face, cropped into a circle. */
    static View face(android.content.Context c, int dp) {
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        if (Ui.PROFILES.length == 0) {
            iv.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x14), Ui.dp(c, dp) / 2));
            Ui.clip(iv, Ui.dp(c, dp) / 2);
            return iv;
        }
        int index = RANDOM.nextInt(Ui.PROFILES.length);
        android.graphics.Bitmap cut = FACES.get(index);
        if (cut == null) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            // no inScaled: the profile is 256 px; density upscaled the 64 px sample to ~168 px.
            o.inScaled = false;
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeResource(c.getResources(), Ui.PROFILES[index], o);
            int side = Math.min(b.getWidth(), b.getHeight());
            cut = android.graphics.Bitmap.createBitmap(b, (b.getWidth() - side) / 2, Math.round((b.getHeight() - side) * 0.12f), side, side);
            FACES.put(index, cut);
        }
        iv.setImageBitmap(cut);
        Ui.clip(iv, Ui.dp(c, dp) / 2);
        return iv;
    }

    /** An "nothing here yet" card, with the face looking sideways. */
    static View emptyCard(android.content.Context c, String title, String text) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(c, 28), Ui.dp(c, 34), Ui.dp(c, 28), Ui.dp(c, 8));
        FrameLayout ring = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Ui.HONEY, Ui.PINK});
        g.setShape(GradientDrawable.OVAL);
        ring.setBackground(g);
        ring.setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
        ring.addView(face(c, 84), new FrameLayout.LayoutParams(Ui.dp(c, 84), Ui.dp(c, 84)));
        col.addView(ring, new LinearLayout.LayoutParams(Ui.dp(c, 90), Ui.dp(c, 90)));
        TextView t = Ui.label(c, title, 20, Ui.TEXT);
        t.setTypeface(Ui.serif());
        t.setPadding(0, Ui.dp(c, 16), 0, Ui.dp(c, 6));
        col.addView(t);
        TextView s = Ui.label(c, text, 14, Ui.BLUSH);
        s.setTypeface(Ui.serifItalic());
        s.setLineSpacing(0, 1.15f);
        col.addView(s);
        return col;
    }

    /** Downloads empty: doesn't even open the screen, just notifies. */
    static void nothing(MainActivity act) {
        Dialog d = new Dialog(act, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.ombre(Ui.dp(act, 30), Ui.dp(act, 2)));
        card.addView(emptyCard(act, "nothing stolen yet", "you haven't downloaded anything, you lazy thing.\ndownload something first, then we'll talk ♡"));
        TextView ok = Ui.label(act, "fine, I'll go steal something ✧", 14, Ui.BAR);
        GradientDrawable og = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.HONEY, Ui.PINK});
        og.setCornerRadius(Ui.dp(act, 24));
        ok.setBackground(og);
        ok.setOnClickListener(v -> d.dismiss());
        Ui.press(ok);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 48));
        lp.setMargins(Ui.dp(act, 24), Ui.dp(act, 14), Ui.dp(act, 24), Ui.dp(act, 24));
        card.addView(ok, lp);
        d.setContentView(card);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        w.setLayout(Ui.dp(act, 310), -2);
        w.setDimAmount(0.6f);
        d.show();
    }
}
