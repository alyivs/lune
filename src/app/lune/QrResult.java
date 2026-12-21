package app.lune;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import com.google.zxing.client.result.AddressBookParsedResult;
import com.google.zxing.client.result.CalendarParsedResult;
import com.google.zxing.client.result.EmailAddressParsedResult;
import com.google.zxing.client.result.GeoParsedResult;
import com.google.zxing.client.result.ParsedResult;
import com.google.zxing.client.result.ResultParser;
import com.google.zxing.client.result.SMSParsedResult;
import com.google.zxing.client.result.TelParsedResult;
import com.google.zxing.client.result.URIParsedResult;
import com.google.zxing.client.result.WifiParsedResult;

/** What to do with what the QR brought: each type (link, text, image, e-mail, phone, Wi-Fi, contact...) opens in its own way. */
final class QrResult {
    private QrResult() {
    }

    private static final java.util.regex.Pattern DOMAIN = java.util.regex.Pattern.compile("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(/\\S*)?$");
    private static final java.util.regex.Pattern HTTP = java.util.regex.Pattern.compile("(?i)^https?://\\S+$");
    private static final java.util.regex.Pattern IMAGE_URL = java.util.regex.Pattern.compile("(?i)^[^?#]*\\.(png|jpe?g|gif|webp|bmp|avif)([?#].*)?$");

    static void show(MainActivity act, String raw) {
        String text = raw == null ? "" : raw.trim();
        ParsedResult parsed = ResultParser.parseResult(new Result(text, null, null, BarcodeFormat.QR_CODE));
        LinearLayout[] holder = new LinearLayout[1];
        Runnable[] open = new Runnable[1];

        // Image inside the QR itself (data:image/...): shown in the sheet.
        if (text.toLowerCase(java.util.Locale.ROOT).startsWith("data:image/") && text.contains(";base64,")) {
            Bitmap bmp = decode(text);
            if (bmp != null) {
                LinearLayout body = act.openSheet("image", "came inside the QR", 80, open);
                ImageView iv = new ImageView(act);
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setBackground(Ui.round(Ui.a(Ui.TEXT, 0x12), Ui.dp(act, 18)));
                Ui.clip(iv, Ui.dp(act, 18));
                body.addView(iv, new LinearLayout.LayoutParams(-1, -2));
                action(act, body, "save the image", true, () -> save(act, bmp));
                action(act, body, "copy", false, () -> copy(act, text));
                open[0].run();
                return;
            }
        }

        String link = link(parsed, text);
        switch (parsed.getType()) {
            case URI:
            case TEXT:
            case PRODUCT:
            case ISBN:
            default:
                if (link != null) {
                    LinearLayout body = act.openSheet("link", "where this QR leads", 56, open);
                    card(act, body, link);
                    if (IMAGE_URL.matcher(link).matches()) {
                        preview(act, body, link);
                    }
                    action(act, body, "open", true, () -> act.newTabHere(link, true));
                    action(act, body, "copy", false, () -> copy(act, link));
                    action(act, body, "share", false, () -> share(act, link));
                    finish(act, body, text, link, open);
                } else if (parsed instanceof URIParsedResult) {
                    other(act, ((URIParsedResult) parsed).getURI(), open);
                } else {
                    LinearLayout body = act.openSheet("text", "what the QR says", 64, open);
                    card(act, body, parsed.getDisplayResult() == null || parsed.getDisplayResult().isEmpty() ? text : text);
                    action(act, body, "search", true, () -> act.go(text));
                    action(act, body, "copy", false, () -> copy(act, text));
                    action(act, body, "share", false, () -> share(act, text));
                    finish(act, body, text, link, open);
                }
                break;
            case EMAIL_ADDRESS: {
                EmailAddressParsedResult r = (EmailAddressParsedResult) parsed;
                LinearLayout body = act.openSheet("e-mail", "who the QR writes to", 60, open);
                card(act, body, r.getDisplayResult());
                action(act, body, "write e-mail", true, () -> start(act, new Intent(Intent.ACTION_SENDTO, Uri.parse(r.getMailtoURI()))));
                action(act, body, "copy", false, () -> copy(act, r.getDisplayResult()));
                finish(act, body, text, link, open);
                break;
            }
            case TEL: {
                TelParsedResult r = (TelParsedResult) parsed;
                LinearLayout body = act.openSheet("phone", "the number in the QR", 54, open);
                card(act, body, r.getNumber());
                action(act, body, "call", true, () -> start(act, new Intent(Intent.ACTION_DIAL, Uri.parse(r.getTelURI()))));
                action(act, body, "copy", false, () -> copy(act, r.getNumber()));
                finish(act, body, text, link, open);
                break;
            }
            case SMS: {
                SMSParsedResult r = (SMSParsedResult) parsed;
                LinearLayout body = act.openSheet("message", "the SMS in the QR", 62, open);
                card(act, body, r.getDisplayResult());
                action(act, body, "write the message", true, () -> {
                    Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + String.join(",", r.getNumbers())));
                    if (r.getBody() != null) {
                        i.putExtra("sms_body", r.getBody());
                    }
                    start(act, i);
                });
                action(act, body, "copy", false, () -> copy(act, r.getDisplayResult()));
                finish(act, body, text, link, open);
                break;
            }
            case GEO: {
                GeoParsedResult r = (GeoParsedResult) parsed;
                LinearLayout body = act.openSheet("place", "the coordinates in the QR", 54, open);
                card(act, body, r.getLatitude() + ", " + r.getLongitude());
                action(act, body, "open in map", true, () -> start(act, new Intent(Intent.ACTION_VIEW, Uri.parse(r.getGeoURI()))));
                action(act, body, "copy", false, () -> copy(act, r.getLatitude() + ", " + r.getLongitude()));
                finish(act, body, text, link, open);
                break;
            }
            case WIFI: {
                WifiParsedResult r = (WifiParsedResult) parsed;
                LinearLayout body = act.openSheet("Wi-Fi", "the network in the QR", 62, open);
                String shown = r.getSsid() + (r.getNetworkEncryption() == null ? "" : "\n" + r.getNetworkEncryption())
                        + (r.getPassword() == null || r.getPassword().isEmpty() ? "" : "\npassword: " + r.getPassword());
                card(act, body, shown);
                if (r.getPassword() != null && !r.getPassword().isEmpty()) {
                    action(act, body, "copy the password", true, () -> copy(act, r.getPassword()));
                }
                action(act, body, "open Wi-Fi settings", r.getPassword() == null || r.getPassword().isEmpty(),
                        () -> start(act, new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)));
                action(act, body, "copy the network name", false, () -> copy(act, r.getSsid()));
                finish(act, body, text, link, open);
                break;
            }
            case ADDRESSBOOK: {
                AddressBookParsedResult r = (AddressBookParsedResult) parsed;
                LinearLayout body = act.openSheet("contact", "the QR card", 66, open);
                card(act, body, r.getDisplayResult());
                action(act, body, "add to contacts", true, () -> {
                    Intent i = new Intent(android.provider.ContactsContract.Intents.Insert.ACTION);
                    i.setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE);
                    if (r.getNames() != null && r.getNames().length > 0) {
                        i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, r.getNames()[0]);
                    }
                    if (r.getPhoneNumbers() != null && r.getPhoneNumbers().length > 0) {
                        i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, r.getPhoneNumbers()[0]);
                    }
                    if (r.getEmails() != null && r.getEmails().length > 0) {
                        i.putExtra(android.provider.ContactsContract.Intents.Insert.EMAIL, r.getEmails()[0]);
                    }
                    if (r.getOrg() != null) {
                        i.putExtra(android.provider.ContactsContract.Intents.Insert.COMPANY, r.getOrg());
                    }
                    start(act, i);
                });
                action(act, body, "copy", false, () -> copy(act, r.getDisplayResult()));
                finish(act, body, text, link, open);
                break;
            }
            case CALENDAR: {
                CalendarParsedResult r = (CalendarParsedResult) parsed;
                LinearLayout body = act.openSheet("event", "the calendar in the QR", 62, open);
                card(act, body, r.getDisplayResult());
                action(act, body, "add to calendar", true, () -> {
                    Intent i = new Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI);
                    i.putExtra(android.provider.CalendarContract.Events.TITLE, r.getSummary());
                    i.putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, r.getLocation());
                    i.putExtra(android.provider.CalendarContract.Events.DESCRIPTION, r.getDescription());
                    i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, r.getStartTimestamp());
                    if (r.getEndTimestamp() > 0) {
                        i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, r.getEndTimestamp());
                    }
                    start(act, i);
                });
                action(act, body, "copy", false, () -> copy(act, r.getDisplayResult()));
                finish(act, body, text, link, open);
                break;
            }
        }
    }

    /** A link that opens in a tab: an address with http(s) or a site without the prefix; null if it isn't. */
    private static String link(ParsedResult parsed, String text) {
        String t = parsed instanceof URIParsedResult ? ((URIParsedResult) parsed).getURI() : text;
        if (t != null && HTTP.matcher(t).matches()) {
            return t;
        }
        if (parsed.getType() != com.google.zxing.client.result.ParsedResultType.URI && t != null && DOMAIN.matcher(t).matches()) {
            return "https://" + t;
        }
        return null;
    }

    /** Address of another kind (tg://, otpauth:, whatsapp: ...): shows it and lets you open it in another app. */
    private static void other(MainActivity act, String uri, Runnable[] open) {
        LinearLayout body = act.openSheet("app link", "this QR calls another app", 56, open);
        card(act, body, uri);
        action(act, body, "open in another app", true, () -> start(act, new Intent(Intent.ACTION_VIEW, Uri.parse(uri))));
        action(act, body, "copy", false, () -> copy(act, uri));
        finish(act, body, uri, null, open);
    }

    private static Bitmap decode(String dataUri) {
        try {
            byte[] bytes = Base64.decode(dataUri.substring(dataUri.indexOf(";base64,") + 8), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void save(MainActivity act, Bitmap b) {
        try {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "qr-" + System.currentTimeMillis() + ".png");
            cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
            cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/lune/qrcode");
            Uri out = act.getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            try (java.io.OutputStream raw = act.getContentResolver().openOutputStream(out)) {
                java.io.BufferedOutputStream os = new java.io.BufferedOutputStream(raw, 1 << 16);
                b.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.flush();
            }
            act.toast("image saved to Pictures/lune/qrcode ♡");
        } catch (Exception e) {
            act.toast("couldn't save it ✧");
        }
    }

    private static void copy(MainActivity act, String text) {
        act.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("qr", text));
        act.toast("copied ♡");
    }

    private static void share(MainActivity act, String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        act.startActivity(Intent.createChooser(i, null));
    }

    private static void start(MainActivity act, Intent i) {
        try {
            act.startActivity(i);
        } catch (RuntimeException e) {
            act.toast("no app does that ✧");
        }
    }

    /** Closes the sheet with what applies to any QR: save to file, download (link) and the raw text. */
    private static void finish(MainActivity act, LinearLayout body, String text, String link, Runnable[] open) {
        if (link != null) {
            action(act, body, "download the file", false, () -> {
                String name = Uri.parse(link).getLastPathSegment();
                String file = name == null || name.isEmpty() ? "qr-" + System.currentTimeMillis() : name;
                act.sassyConfirm("↓", "download this file?", file + "\n" + link, "download", "not now",
                        () -> act.download(link, file, null, null, null));
            });
        }
        action(act, body, "save to file", false, () -> saveText(act, text));
        TextView note = Ui.label(act, text.length() + " characters in the QR", 11, Ui.DIM);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(act, 14);
        body.addView(note, lp);
        open[0].run();
    }

    /** Downloads the image from the link and shows it in the sheet as soon as it arrives. */
    private static void preview(MainActivity act, LinearLayout body, String url) {
        ImageView iv = new ImageView(act);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(Ui.dp(act, 320));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(Ui.round(Ui.PANEL, Ui.dp(act, 20)));
        Ui.clip(iv, Ui.dp(act, 20));
        iv.setMinimumHeight(Ui.dp(act, 120));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(act, 8);
        body.addView(iv, lp);
        final int targetW = Math.max(1, act.getResources().getDisplayMetrics().widthPixels);
        final int targetH = Ui.dp(act, 320);
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(10000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0");
                byte[] data = null;
                try (java.io.InputStream in = c.getInputStream()) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(64 * 1024);
                    byte[] buf = new byte[16 * 1024];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        if (out.size() + r > 16 * 1024 * 1024) {
                            throw new java.io.IOException("image too large");
                        }
                        out.write(buf, 0, r);
                    }
                    data = out.toByteArray();
                }
                Bitmap b = null;
                if (data != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int maxSide = Math.max(targetW, targetH);
                    int sample = 1;
                    int longest = Math.max(o.outWidth, o.outHeight);
                    while (longest > 0 && longest / sample > maxSide) {
                        sample *= 2;
                    }
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = sample;
                    b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                }
                if (b != null) {
                    final Bitmap bitmap = b;
                    iv.post(() -> iv.setImageBitmap(bitmap));
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    /** Writes the read text to a .txt in Download. */
    private static void saveText(MainActivity act, String text) {
        try {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "qr-" + System.currentTimeMillis() + ".txt");
            cv.put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain");
            cv.put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/lune/qrcode");
            Uri out = act.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            try (java.io.OutputStream os = act.getContentResolver().openOutputStream(out)) {
                os.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            act.toast("saved to Download/lune/qrcode ♡");
        } catch (Exception e) {
            act.toast("couldn't save it ✧");
        }
    }

    /** The read content: solid card with a golden strip on the side, selectable. */
    private static void card(MainActivity act, LinearLayout body, String text) {
        LinearLayout box = new LinearLayout(act);
        box.setBackground(Ui.round(Ui.PANEL, Ui.dp(act, 20)));
        Ui.clip(box, Ui.dp(act, 20));
        View bar = new View(act);
        bar.setBackgroundColor(Ui.HONEY);
        box.addView(bar, new LinearLayout.LayoutParams(Ui.dp(act, 4), -1));
        TextView tv = Ui.label(act, text, 16, Ui.TEXT);
        tv.setGravity(Gravity.START);
        tv.setTextIsSelectable(true);
        tv.setLineSpacing(0, 1.15f);
        tv.setMaxLines(12);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setPadding(Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16));
        box.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(act, 14);
        lp.bottomMargin = Ui.dp(act, 6);
        body.addView(box, lp);
    }

    /** The primary is a filled golden button; the others come in pairs, side by side. */
    private static void action(MainActivity act, LinearLayout body, String label, boolean primary, Runnable run) {
        TextView b = Ui.label(act, label, primary ? 17 : 14, primary ? Ui.BG : Ui.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setTypeface(Ui.mediumBold());
        b.setBackground(Ui.round(primary ? Ui.HONEY : Ui.PANEL, Ui.dp(act, primary ? 24 : 20)));
        Ui.press(b);
        b.setOnClickListener((View v) -> {
            if (act.sheetDialog != null) {
                act.sheetDialog.dismiss();
            }
            run.run();
        });
        int gap = Ui.dp(act, 5);
        if (primary) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 58));
            lp.topMargin = Ui.dp(act, 8);
            lp.bottomMargin = Ui.dp(act, 6);
            body.addView(b, lp);
            return;
        }
        LinearLayout row = null;
        View last = body.getChildCount() > 0 ? body.getChildAt(body.getChildCount() - 1) : null;
        if (last instanceof LinearLayout && "row".equals(last.getTag()) && ((LinearLayout) last).getChildCount() == 1) {
            row = (LinearLayout) last;
        } else {
            row = new LinearLayout(act);
            row.setTag("row");
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, Ui.dp(act, 50));
            rp.topMargin = gap;
            body.addView(row, rp);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (row.getChildCount() == 1) {
            bp.leftMargin = gap * 2;
        }
        row.addView(b, bp);
    }
}
