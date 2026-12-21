# lune

A small, fast Android browser in pure Java over WebView — no Gradle, no layout XML,
screens are built in code. Package `app.lune`, minimum Android 11 (API 30).

Highlights: photo tab cards, ad blocking (fixed domains + downloadable filter lists),
its own download engine with a floating progress notice in eight styles, a reader
overlay, background-keep for playing media, site-specific download buttons, and a
six-style address bar. The first-run wizard previews every choice live.

## Build

Requirements: JDK 17 and Android SDK platform 35 + build-tools 35.0.0
(`ANDROID_HOME` pointing at the SDK, `JAVA_HOME` at the JDK).

```bash
./build.sh          # produces lune.apk, signed
./build.sh install  # also installs via adb
```

Signing: if `keystore.jks` is missing, the build script generates a new keystore
(alias `lune`, random password stored in `keystore.pass`, both gitignored) and signs
with it. Keep your own keystore safe — a different key cannot update an installed copy.

## Layout

- `src/app/lune/` — everything (single package, ~96 Java files, no resources beyond
  styles, two layouts and bundled favicon assets)
- `MainActivity.java` — UI shell, settings, welcome wizard; `Tab.java` — a tab's WebView
- `android-build.sh` — the (vendored) javac/aapt2/d8/R8/apksigner pipeline
- `add-photos.sh` — optional: installs local photos as home/tab-card backgrounds

Classic WebView samples are in `libs/` (built offline):
AndroidX Core 1.1.0, AndroidX WebKit 1.15.0 and ZXing core 3.5.3 — all Apache-2.0.

Favicon assets in `res/drawable-nodpi/` were fetched from Google's favicon service
for use in previews; the respective site trademarks belong to their owners.

## License

GPL-3.0 — see [LICENSE](LICENSE).
