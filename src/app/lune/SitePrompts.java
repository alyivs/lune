package app.lune;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.http.SslError;
import android.text.InputType;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.MimeTypeMap;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Site requests that depend on the user: files, permissions, HTTP login and an invalid certificate. */
final class SitePrompts {
    private static final int REQ_PERMISSION_BASE = 5000;

    private static final String CAMERA = "camera";
    private static final String MIC = "mic";
    private static final String LOCATION = "location";
    private static final String[] KINDS = {CAMERA, MIC, LOCATION};

    /** Hosts opened despite an invalid certificate; valid until the app closes, like in WebView. */

    /** Answers that last until the app closes, by origin and kind. */
    private static final Map<String, Boolean> SESSION = new HashMap<>();

    private final Activity activity;
    private final Consumer<String> notice;
    private final Map<Integer, Runnable> permissionWaiters = new HashMap<>();
    private int permissionSeq;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest mediaRequest;
    private AlertDialog mediaDialog;
    private AlertDialog geoDialog;

    SitePrompts(Activity activity, Consumer<String> notice) {
        this.activity = activity;
        this.notice = notice;
    }

    // ---- Permissions per site ----

    void askMedia(PermissionRequest request, boolean incognito) {
        List<String> kinds = new ArrayList<>();
        for (String res : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) {
                kinds.add(CAMERA);
            } else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                kinds.add(MIC);
            }
        }
        if (kinds.isEmpty() || mediaRequest != null) {
            request.deny();
            return;
        }
        mediaRequest = request;
        mediaDialog = askSite(originOf(request.getOrigin()), kinds, incognito, allowed -> {
            mediaDialog = null;
            List<String> needed = new ArrayList<>();
            if (allowed.contains(CAMERA)) {
                needed.add(Manifest.permission.CAMERA);
            }
            if (allowed.contains(MIC)) {
                needed.add(Manifest.permission.RECORD_AUDIO);
            }
            withPermissions(needed, () -> {
                if (mediaRequest != request) {
                    return;
                }
                mediaRequest = null;
                List<String> grant = new ArrayList<>();
                if (allowed.contains(CAMERA) && has(Manifest.permission.CAMERA)) {
                    grant.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
                }
                if (allowed.contains(MIC) && has(Manifest.permission.RECORD_AUDIO)) {
                    grant.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                }
                if (grant.size() < allowed.size()) {
                    notice.accept("Permission denied by Android");
                }
                if (grant.isEmpty()) {
                    request.deny();
                } else {
                    request.grant(grant.toArray(new String[0]));
                }
            });
        });
    }

    void cancelMedia(PermissionRequest request) {
        if (mediaRequest != request) {
            return;
        }
        mediaRequest = null;
        if (mediaDialog != null) {
            mediaDialog.dismiss();
            mediaDialog = null;
        }
    }

    void askLocation(String origin, GeolocationPermissions.Callback callback, boolean incognito) {
        cancelLocation();
        List<String> kinds = new ArrayList<>();
        kinds.add(LOCATION);
        geoDialog = askSite(originOf(Uri.parse(origin)), kinds, incognito, allowed -> {
            geoDialog = null;
            if (allowed.isEmpty()) {
                callback.invoke(origin, false, false);
                return;
            }
            List<String> needed = new ArrayList<>();
            if (!has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
                needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            }
            withPermissions(needed, () -> {
                boolean ok = has(Manifest.permission.ACCESS_COARSE_LOCATION);
                if (!ok) {
                    notice.accept("Permission denied by Android");
                }
                callback.invoke(origin, ok, false);
            });
        });
    }

    void cancelLocation() {
        if (geoDialog != null) {
            geoDialog.dismiss();
            geoDialog = null;
        }
    }

    /** Answers with what was allowed; returns the open dialog, or null if the choice was already saved. */
    private AlertDialog askSite(String origin, List<String> kinds, boolean incognito, Consumer<List<String>> done) {
        SharedPreferences saved = sitePrefs(activity);
        List<String> allowed = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        for (String kind : kinds) {
            String key = origin + "|" + kind;
            if (!incognito && SESSION.containsKey(key)) {
                if (SESSION.get(key)) {
                    allowed.add(kind);
                }
            } else if (incognito || !saved.contains(key)) {
                pending.add(kind);
            } else if (saved.getBoolean(key, false)) {
                allowed.add(kind);
            }
        }
        if (pending.isEmpty() || activity.isFinishing()) {
            done.accept(allowed);
            return null;
        }
        StringBuilder what = new StringBuilder();
        for (String kind : pending) {
            what.append(what.length() == 0 ? "" : " and ").append(kindName(kind));
        }
        if (!incognito && true) {
            String[] choices = {"Just this once", "Until the app closes", "Always", "Block this time", "Always block"};
            return new AlertDialog.Builder(activity)
                    .setTitle(origin + " wants to use: " + what)
                    .setItems(choices, (d, which) -> {
                        boolean allow = which < 3;
                        if (which == 1) {
                            for (String kind : pending) {
                                SESSION.put(origin + "|" + kind, true);
                            }
                        } else if (which == 2 || which == 4) {
                            remember(origin, pending, allow);
                        }
                        if (allow) {
                            allowed.addAll(pending);
                        }
                        done.accept(allowed);
                    })
                    .setOnCancelListener(d -> done.accept(allowed))
                    .show();
        }
        return new AlertDialog.Builder(activity)
                .setTitle("Allow access?")
                .setMessage(origin + " wants to use: " + what + ".")
                .setPositiveButton("Allow", (d, w) -> {
                    if (!incognito) {
                        remember(origin, pending, true);
                    }
                    allowed.addAll(pending);
                    done.accept(allowed);
                })
                .setNegativeButton("Block", (d, w) -> {
                    if (!incognito) {
                        remember(origin, pending, false);
                    }
                    done.accept(allowed);
                })
                .setOnCancelListener(d -> done.accept(allowed))
                .show();
    }

    private void remember(String origin, List<String> kinds, boolean allow) {
        SharedPreferences.Editor ed = sitePrefs(activity).edit();
        for (String kind : kinds) {
            ed.putBoolean(origin + "|" + kind, allow);
        }
        ed.apply();
    }

    private boolean has(String permission) {
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    void withPermissions(List<String> permissions, Runnable then) {
        permissions.removeIf(this::has);
        if (permissions.isEmpty()) {
            then.run();
            return;
        }
        int code = REQ_PERMISSION_BASE + (permissionSeq++ % 1000);
        permissionWaiters.put(code, then);
        activity.requestPermissions(permissions.toArray(new String[0]), code);
    }

    boolean onPermissionsResult(int requestCode) {
        Runnable then = permissionWaiters.remove(requestCode);
        if (then == null) {
            return false;
        }
        then.run();
        return true;
    }

    private static SharedPreferences sitePrefs(Context context) {
        return context.getSharedPreferences("site_permissions", Context.MODE_PRIVATE);
    }

    private static String kindName(String kind) {
        return CAMERA.equals(kind) ? "camera" : MIC.equals(kind) ? "microphone" : "location";
    }

    private static String originOf(Uri uri) {
        return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
    }

    static final String[] KINDS_ALL = KINDS;
    static final String CAMERA_KIND = CAMERA, MIC_KIND = MIC;

    /** 0 ask, 1 allow, 2 block: what is stored for the site. */
    static int get(Context context, String url, String kind) {
        String key = originOf(Uri.parse(url)) + "|" + kind;
        SharedPreferences saved = sitePrefs(context);
        return !saved.contains(key) ? 0 : saved.getBoolean(key, false) ? 1 : 2;
    }

    static void put(Context context, String url, String kind, int value) {
        String key = originOf(Uri.parse(url)) + "|" + kind;
        SESSION.remove(key);
        SharedPreferences.Editor ed = sitePrefs(context).edit();
        if (value == 0) {
            ed.remove(key);
        } else {
            ed.putBoolean(key, value == 1);
        }
        ed.apply();
    }

    static String name(String kind) {
        return kindName(kind);
    }

    /** Forgets what was decided for the site: asks about camera, microphone and location again. */
    static void reset(Context context, String url) {
        for (String kind : KINDS) {
            put(context, url, kind, 0);
        }
        GeolocationPermissions.getInstance().clear(originOf(Uri.parse(url)));
    }

    static void clearAll(Context context) {
        sitePrefs(context).edit().clear().apply();
        SESSION.clear();
    }

    // ---- HTTP login and certificate ----

    void askLogin(HttpAuthHandler handler, String host, boolean encrypted) {
        if (activity.isFinishing()) {
            handler.cancel();
            return;
        }
        int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
        int gap = (int) (10 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, gap, pad, 0);
        EditText user = new EditText(activity);
        user.setHint("Username");
        EditText pass = new EditText(activity);
        pass.setHint("Password");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = gap;
        box.addView(user, lp);
        box.addView(pass, lp);
        new AlertDialog.Builder(activity)
                .setTitle("Sign in to " + host)
                .setMessage(encrypted ? "The site asks for a username and password." : "The site asks for a username and password. The connection is not encrypted: others on the network can see the password.")
                .setView(box)
                .setPositiveButton("Sign in", (d, w) -> handler.proceed(user.getText().toString(), pass.getText().toString()))
                .setNegativeButton("Cancel", (d, w) -> handler.cancel())
                .setOnCancelListener(d -> handler.cancel())
                .show();
    }

    void askCertificate(SslErrorHandler handler, SslError error, Runnable accepted) {
        if (activity.isFinishing()) {
            handler.cancel();
            return;
        }
        String host = Tab.host(error.getUrl());
        new AlertDialog.Builder(activity)
                .setTitle("Not a secure connection")
                .setMessage("The certificate for " + host + " " + reason(error.getPrimaryError())
                        + ".\n\nSomeone may be trying to read or change what you send. Only continue if you know why the error happened.")
                .setPositiveButton("Don't open", (d, w) -> handler.cancel())
                .setNegativeButton("Continue anyway", (d, w) -> {
                    handler.proceed();
                    accepted.run();
                })
                .setOnCancelListener(d -> handler.cancel())
                .show();
    }

    private static String reason(int code) {
        switch (code) {
            case SslError.SSL_EXPIRED:
                return "has expired";
            case SslError.SSL_NOTYETVALID:
                return "is not valid yet";
            case SslError.SSL_IDMISMATCH:
                return "belongs to another site";
            case SslError.SSL_UNTRUSTED:
                return "is not from a trusted authority";
            case SslError.SSL_DATE_INVALID:
                return "has an invalid date";
            default:
                return "is invalid";
        }
    }
}
