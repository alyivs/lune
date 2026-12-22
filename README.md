<div align="center">

<img src="docs/lune.webp" width="100%" alt="lune: a small browser, made for quiet nights. Six moons on an orbit, one for each theme: aurora, eclipse, dawn, nebula, midnight and blossom.">

<br><br>

<img src="docs/icon.webp" width="88" alt="The lune icon: the moon rising behind an address bar">

<h3>(づ｡◕‿‿◕｡)づ ☾ hello, night owl!</h3>

A tiny, cozy Android browser written in pure Java over WebView ♡<br>
No Gradle, no Kotlin, and an APK of only about 1 MB. So smol! (ﾉ◕ヮ◕)ﾉ

<br>

[![Download](https://img.shields.io/github/v/release/alyivs/lune-browser?style=flat-square&label=download&labelColor=1D1433&color=B794FF)](https://github.com/alyivs/lune-browser/releases/latest)
![Android 11 or newer](https://img.shields.io/badge/android-11%2B-B794FF?style=flat-square&labelColor=1D1433)
[![GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-B794FF?style=flat-square&labelColor=1D1433)](LICENSE)

[☾ Install](#install) &nbsp;♡&nbsp; [✦ What it does](#what-it-does) &nbsp;♡&nbsp; [◐ Make it yours](#make-it-yours) &nbsp;♡&nbsp; [⌘ Build](#build)

</div>

<br>

<p align="center">
  <img src="docs/home.webp" width="48%" alt="The start page in the blossom theme">
  &nbsp;
  <img src="docs/tabs.webp" width="48%" alt="Choosing how the tabs look: ten styles, each shown with real tabs">
</p>

<br>

<a name="install"></a>

## ☾ Install &nbsp;ヽ(・∀・)ﾉ

1. Download `lune.apk` from the [latest release](https://github.com/alyivs/lune-browser/releases/latest).
2. Open it on a phone with Android 11 or newer and allow the installation.
3. Enjoy your quiet night ٩(◕‿◕｡)۶

When a new version comes out, an update button shows up beside the tabs, waving at you (＾▽＾)／

<br>

<a name="what-it-does"></a>

## ✦ What it does &nbsp;(•̀ᴗ•́)و

| | |
|:--|:--|
| **⌕ &nbsp;Browse** <br><sub>(・ω・)</sub> | Tiny tabs, incognito, a strip of favorites, history that knows which video you watched, desktop mode, full screen and a QR scanner |
| **◈ &nbsp;Protect** <br><sub>(ง •̀_•́)ง</sub> | Blocks ads and trackers, with filter lists you can add. Cleans tracking out of copied links. Asks before a site uses the camera, microphone or location |
| **⤓ &nbsp;Download** <br><sub>(っ˘ω˘ς)</sub> | Its own download engine, with a small notice that follows each file. Pick many images from a page at once, and choose the folder they go to |
| **❡ &nbsp;Read** <br><sub>(￣ω￣)</sub> | A reader that leaves only the article, page translation, dark mode for any site and a CBZ comic reader |
| **▷ &nbsp;Watch** <br><sub>(☆▽☆)</sub> | Full-screen player with gestures, and playback that goes on in the background |
| **⌂ &nbsp;Know the site** <br><sub>(¬‿¬)</sub> | Extra buttons and pickers for sites such as X, Pinterest and Danbooru |

<br>

<a name="make-it-yours"></a>

## ◐ Make it yours &nbsp;(ﾉ´ヮ´)ﾉ

Every choice is shown with the real thing, and the browser changes as you tap or drag across it. Dress it up however you like (｡♥‿♥｡)

| | |
|:--|:--|
| **☾ &nbsp;Themes** | aurora ‧ eclipse ‧ dawn ‧ nebula ‧ midnight ‧ blossom |
| **▭ &nbsp;Address bar** | quiet ‧ aurora ‧ midnight ‧ frost ‧ dusk ‧ orbit |
| **◌ &nbsp;Tabs** | hologram ‧ reactor ‧ hex ‧ glitch ‧ chip ‧ sight ‧ orbit ‧ moon ‧ eclipse ‧ photos |
| **✧ &nbsp;Favorites strip** | moon ‧ phases ‧ mini ‧ capsule ‧ planets ‧ stars ‧ glass ‧ neon ‧ names ‧ words |
| **⤓ &nbsp;Download notice** | hologram ‧ reactor ‧ console ‧ signal ‧ warp ‧ decoder |

Prefer stillness? One switch turns every animation off (－ω－) zzZ

<br>

<a name="build"></a>

## ⌘ Build &nbsp;(⌐■_■)

You need JDK 17 and the Android SDK with platform 35 and build-tools 35.0.0. Point `JAVA_HOME` and `ANDROID_HOME` at them, and you are ready to cook! (ﾉ◕ヮ◕)ﾉ ✧

```bash
git clone https://github.com/alyivs/lune-browser.git
cd lune-browser

./build.sh            # builds and signs lune.apk
./build.sh install    # builds and installs over adb
./build.sh clean      # removes build/ and the APK, keeps your keystore
```

`android-build.sh` calls `javac`, `aapt2`, R8 and `apksigner` directly and skips the steps that did not change.

<details>
<summary><b>Signing</b></summary>

<br>

If there is no `keystore.jks`, the script makes one and stores its random password in `keystore.pass`. Git ignores both files. Keep them safe (；・∀・): an app signed with another key cannot update the one already installed.

</details>

<details>
<summary><b>Where things are</b></summary>

<br>

```text
lune-browser
├─ src/app/lune/          all the code, in one package
│  ├─ MainActivity.java   screens and settings
│  └─ Tab.java            a tab and its WebView
├─ res/                   moons, icons and two notification layouts
├─ libs/                  bundled libraries
├─ docs/                  images of this page
├─ build.sh               name, version and options of the app
└─ android-build.sh       the build itself
```

</details>

<details>
<summary><b>Bundled libraries</b></summary>

<br>

| Library | Version | For |
|:--|:--|:--|
| AndroidX Core | 1.1.0 | system utilities |
| AndroidX WebKit | 1.15.0 | newer WebView features |
| ZXing Core | 3.5.3 | reading QR codes |

All three are under Apache-2.0. The site icons in `res/drawable-nodpi/` belong to their owners.

</details>

<br>

<a name="license"></a>

## ❖ License &nbsp;(￣▽￣)ノ

[GPL-3.0](LICENSE). Use it, study it, change it and share it under the same terms. Sharing is caring ♡(˘▽˘)っ

<br>

<div align="center">

● &nbsp; ◕ &nbsp; ◑ &nbsp; ◔ &nbsp; ○

<sub>made for quiet nights</sub>

<br>

<sub>(￣o￣) . z Z &nbsp; good night, sweet dreams ☆彡</sub>

</div>
