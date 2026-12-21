package app.lune;

import android.content.pm.PackageInfo;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import java.util.List;

/** How the browser presents itself: just like the Chrome of the installed WebView version, without the device model. */
final class Identity {
    /** Only if Android doesn't say which WebView it uses. */
    private static final String FALLBACK = "160";
    private static String major;

    private Identity() {
    }

    private static synchronized String major() {
        if (major == null) {
            String found = null;
            try {
                PackageInfo info = WebView.getCurrentWebViewPackage();
                String ver = info == null ? null : info.versionName;
                if (ver != null) {
                    int dot = ver.indexOf('.');
                    found = dot < 0 ? ver : ver.substring(0, dot);
                }
            } catch (RuntimeException ignored) {
            }
            boolean digits = found != null && found.length() >= 2 && found.length() <= 4;
            if (digits) {
                for (int i = 0; i < found.length(); i++) {
                    char c = found.charAt(i);
                    if (c < '0' || c > '9') {
                        digits = false;
                        break;
                    }
                }
            }
            major = digits ? found : FALLBACK;
        }
        return major;
    }

    private static volatile String uaMobile, uaDesktop;

    /** "Android 10; K" is the fixed text every mobile Chrome sends. */
    static String userAgent(boolean desktop) {
        String cached = desktop ? uaDesktop : uaMobile;
        if (cached != null) {
            return cached;
        }
        String ua = "Mozilla/5.0 (" + (desktop ? "X11; Linux x86_64" : "Linux; Android 10; K") + ") AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + major() + ".0.0.0 " + (desktop ? "" : "Mobile ") + "Safari/537.36";
        if (desktop) {
            uaDesktop = ua;
        } else {
            uaMobile = ua;
        }
        return ua;
    }

    private static volatile UserAgentMetadata metaMobile, metaDesktop;
    private static volatile int metaSupport = -1;

    /** The text and the client hints need to tell the same story; the metadata is kept ready for each new tab. */
    static void apply(WebSettings s, boolean desktop) {
        s.setUserAgentString(userAgent(desktop));
        int sup = metaSupport;
        if (sup < 0) {
            sup = WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA) ? 1 : 0;
            metaSupport = sup;
        }
        if (sup == 0) {
            return;
        }
        UserAgentMetadata meta = desktop ? metaDesktop : metaMobile;
        if (meta == null) {
            meta = buildMeta(desktop);
            if (desktop) {
                metaDesktop = meta;
            } else {
                metaMobile = meta;
            }
        }
        WebSettingsCompat.setUserAgentMetadata(s, meta);
    }

    private static UserAgentMetadata buildMeta(boolean desktop) {
        return new UserAgentMetadata.Builder()
                .setBrandVersionList(List.of(brand("Chromium", major()), brand("Google Chrome", major()), brand("Not)A;Brand", "24")))
                .setFullVersion(major() + ".0.0.0")
                .setPlatform(desktop ? "Linux" : "Android")
                .setPlatformVersion(desktop ? "" : "14.0.0")
                .setArchitecture(desktop ? "x86" : "")
                .setBitness(desktop ? 64 : UserAgentMetadata.BITNESS_DEFAULT)
                .setModel("")
                .setMobile(!desktop)
                .build();
    }

    private static UserAgentMetadata.BrandVersion brand(String name, String version) {
        return new UserAgentMetadata.BrandVersion.Builder().setBrand(name).setMajorVersion(version).setFullVersion(version + ".0.0.0").build();
    }
}
