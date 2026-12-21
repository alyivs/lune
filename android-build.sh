#!/usr/bin/env bash
set -euo pipefail

: "${APP:?}" "${ROOT:?}"
ALIAS="${ALIAS:-$APP}"
DNAME="${DNAME:-CN=$APP}"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"
D8_MODE="${D8_MODE:---debug}"
SHRINK="${SHRINK:-0}"
ABIS="${ABIS:-}"
DEPS_KEY=deps
CODE_KEY=code
if [ "$D8_MODE" = --release ]; then
    DEPS_KEY=deps-release
    CODE_KEY=code-release
fi
if [ "$SHRINK" = 1 ]; then
    CODE_KEY=code-shrink
fi

SDK="${ANDROID_HOME:-/etc/android-sdk}"
[ -d "$SDK/build-tools/35.0.0" ] || SDK=/etc/android-sdk
BT="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi

cd "$ROOT"
B=build
MODE="${1:-build}"

# clean: wipes only build/ (cache and outputs); keystore.jks and keystore.pass are never touched.
if [ "$MODE" = clean ]; then
    rm -rf "$B" "$APP.apk" "$APP.apk.idsig"
    echo "build/ cleaned (keystore kept)"
    exit 0
fi
mkdir -p "$B/cache"

# The version code only grows on install, so the cached link step is not redone on every build.
if [ "$MODE" = install ]; then
    last="$(cat .versioncode 2>/dev/null || echo "$VERSION_CODE")"
    echo $((last + 1)) > .versioncode
fi
[ -f .versioncode ] && VERSION_CODE="$(cat .versioncode)"

fingerprint() {
    { find "$@" -type f -print0 2>/dev/null | sort -z | xargs -0 -r sha1sum || true; } | sha1sum | cut -c1-40
}

stale() {
    local key="$1"
    shift
    local now
    now="$(fingerprint "$@")"
    if [ -f "$B/cache/$key.stamp" ] && [ "$(cat "$B/cache/$key.stamp")" = "$now" ]; then
        return 1
    fi
    echo "$now" > "$B/cache/$key.pending"
}

mark() {
    mv "$B/cache/$1.pending" "$B/cache/$1.stamp"
}

step() {
    printf '\033[36m▸ %s\033[0m\n' "$1"
}

JARS=()
if [ -d libs ]; then
    if stale "$DEPS_KEY" libs; then
        step "dependências (uma vez)"
        rm -rf "$B/deps" "$B/libjni" "$B/libdex"
        mkdir -p "$B/deps" "$B/libjni" "$B/libdex"
        for aar in libs/*.aar; do
            [ -e "$aar" ] || continue
            name="$(basename "$aar" .aar)"
            mkdir -p "$B/deps/$name"
            unzip -qo "$aar" -d "$B/deps/$name"
        done
        while IFS= read -r so; do
            abi="$(basename "$(dirname "$so")")"
            case "$abi" in x86*) continue ;; esac
            if [ -n "$ABIS" ] && [[ " $ABIS " != *" $abi "* ]]; then continue; fi
            mkdir -p "$B/libjni/lib/$abi"
            cp "$so" "$B/libjni/lib/$abi/"
        done < <(find "$B/deps" -path '*/jni/*/*.so')
        mapfile -t JARS < <(find "$B/deps" -name classes.jar; find "$B/deps" -path '*/libs/*.jar'; find libs -name '*.jar')
        "$BT/d8" "$D8_MODE" --lib "$PLATFORM" --min-api 30 --output "$B/libdex" "${JARS[@]}"
        mark "$DEPS_KEY"
    fi
    mapfile -t JARS < <(find "$B/deps" -name classes.jar; find "$B/deps" -path '*/libs/*.jar'; find libs -name '*.jar')
fi

CP="$PLATFORM"
D8_CP=()
for jar in "${JARS[@]}"; do
    CP="$CP:$jar"
    D8_CP+=(--classpath "$jar")
done

if [ ! -f keystore.jks ]; then
    od -An -tx1 -N16 /dev/urandom | tr -d ' \n' > keystore.pass
    chmod 600 keystore.pass
    keytool -genkeypair -keystore keystore.jks -storetype PKCS12 -alias "$ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$(cat keystore.pass)" -dname "$DNAME" -noprompt
fi
PASS="$(cat keystore.pass)"

if stale res res || [ ! -f "$B/res.zip" ]; then
    step "recursos"
    rm -f "$B/res.zip"
    "$BT/aapt2" compile --dir res -o "$B/res.zip"
    mark res
fi

ASSETS=()
[ -d assets ] && ASSETS=(-A "$ROOT/assets")
LINK_KEY="$VERSION_CODE $VERSION_NAME $ABIS $(fingerprint res AndroidManifest.xml assets python/jni "$B/cache/$DEPS_KEY.stamp")"
if [ ! -f "$B/cache/linked.apk" ] || [ ! -f "$B/aapt-rules.pro" ] || [ "$(cat "$B/cache/link.stamp" 2>/dev/null)" != "$LINK_KEY" ]; then
    step "linkando recursos"
    rm -f "$B/cache/link.stamp"
    rm -rf "$B/gen"
    mkdir -p "$B/gen"
    "$BT/aapt2" link -o "$B/cache/linked.apk" \
        --java "$B/gen" \
        --manifest AndroidManifest.xml \
        "${ASSETS[@]}" \
        -0 zip -0 so \
        -I "$PLATFORM" \
        --min-sdk-version 30 --target-sdk-version 34 \
        --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
        --proguard "$B/aapt-rules.pro" \
        "$B/res.zip"
    rm -rf "$B/jni"
    mkdir -p "$B/jni/lib"
    [ -d "$B/libjni/lib" ] && cp -r "$B/libjni/lib/." "$B/jni/lib/"
    [ -d python/jni ] && cp -r python/jni/. "$B/jni/lib/"
    if [ -n "$ABIS" ]; then
        for dir in "$B/jni/lib"/*/; do
            [ -d "$dir" ] || continue
            [[ " $ABIS " == *" $(basename "$dir") "* ]] || rm -rf "$dir"
        done
    fi
    if compgen -G "$B/jni/lib/*/*.so" >/dev/null; then
        (cd "$B/jni" && "$BT/aapt" add ../cache/linked.apk lib/*/*.so >/dev/null)
    fi
    echo "$LINK_KEY" > "$B/cache/link.stamp"
fi
# check: compiles the Java only, to see errors without producing an APK.
if [ "$MODE" = check ]; then
    step "checking for errors (no APK)"
    CHECK_DIR="$(mktemp -d)"
    trap 'rm -rf "$CHECK_DIR"' EXIT
    javac -J-XX:TieredStopAtLevel=1 --release 17 -encoding UTF-8 -nowarn -Xlint:none -cp "$CP" -d "$CHECK_DIR" \
        $(find src -name '*.java') $(find "$B/gen" -name '*.java')
    printf '\033[32m✓ no errors\033[0m\n'
    exit 0
fi
rm -rf "$B/out"
mkdir -p "$B/out"
cp "$B/cache/linked.apk" "$B/out/base.apk"

RULES=()
[ -f proguard-rules.pro ] && RULES=(proguard-rules.pro)
if stale "$CODE_KEY" src "$B/gen" libs "${RULES[@]}" "$B/aapt-rules.pro" || [ ! -d "$B/appdex" ]; then
    step "compilando java"
    rm -rf "$B/obj" "$B/appdex"
    mkdir -p "$B/obj" "$B/appdex"
    javac -J-XX:TieredStopAtLevel=1 -J-XX:+UseSerialGC --release 17 -encoding UTF-8 -nowarn -Xlint:none -cp "$CP" -d "$B/obj" \
        $(find src -name '*.java') $(find "$B/gen" -name '*.java')
    if [ "$SHRINK" = 1 ]; then
        step "encolhendo com R8"
        rm -f "$B/app.jar"
        jar cf "$B/app.jar" -C "$B/obj" .
        PG=()
        for rules in "$B/aapt-rules.pro" "${RULES[@]}" "$B"/deps/*/proguard.txt; do
            [ -f "$rules" ] && PG+=(--pg-conf "$rules")
        done
        java -Xmx4g -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 30 --lib "$PLATFORM" \
            --output "$B/appdex" "${PG[@]}" "$B/app.jar" "${JARS[@]}" 2>&1 | grep -E '^(Error|Exception)' || true
        [ -f "$B/appdex/classes.dex" ] || { echo "R8 falhou" >&2; exit 1; }
    else
        "$BT/d8" "$D8_MODE" --lib "$PLATFORM" "${D8_CP[@]}" --min-api 30 --output "$B/appdex" $(find "$B/obj" -name '*.class')
    fi
    mark "$CODE_KEY"
else
    step "código sem mudanças"
fi

step "empacotando"
mkdir -p "$B/dex"
rm -f "$B/dex"/*.dex
n=1
LIBDEX=("$B"/libdex/*.dex)
[ "$SHRINK" = 1 ] && LIBDEX=()
for dex in "$B"/appdex/*.dex "${LIBDEX[@]}"; do
    [ -e "$dex" ] || continue
    if [ "$n" -eq 1 ]; then cp "$dex" "$B/dex/classes.dex"; else cp "$dex" "$B/dex/classes$n.dex"; fi
    n=$((n + 1))
done
(cd "$B/dex" && "$BT/aapt" add ../out/base.apk classes*.dex >/dev/null)


"$BT/zipalign" -f -p 4 "$B/out/base.apk" "$B/out/aligned.apk"
"$BT/apksigner" sign --ks keystore.jks --ks-pass "pass:$PASS" \
    --ks-key-alias "$ALIAS" --key-pass "pass:$PASS" \
    --v1-signing-enabled false \
    --out "$APP.apk" "$B/out/aligned.apk"

printf '\033[32m✓ %s.apk  %s\033[0m\n' "$APP" "$(du -h "$APP.apk" | cut -f1)"
echo SIGNATURE_OK

# Optional inbox shortcut: set INBOX=/some/dir to also symlink the fresh APK there.
if [ -n "${INBOX:-}" ]; then
    mkdir -p "$INBOX"
    ln -sfn "$ROOT/$APP.apk" "$INBOX/$APP.apk"
fi

if [ "$MODE" = "install" ]; then
    step "instalando via adb"
    adb install -r "$APP.apk"
    step "compilando AOT no aparelho"
    adb shell cmd package compile -m speed -f "$("$BT/aapt2" dump packagename "$APP.apk")" || true
fi
