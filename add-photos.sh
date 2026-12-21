#!/usr/bin/env bash
# Fills the app's photos from your own folders.
#   ./add-photos.sh PHOTOS_FOLDER [PROFILES_FOLDER]
# Without the second folder, uses PHOTOS_FOLDER/profile if it exists (otherwise keeps the current profiles).
# Download the images however you like (the browser itself downloads them from Pinterest) and run this; then build with ./build.sh.
set -euo pipefail
cd "$(dirname "$0")"
PHOTOS="${1:?usage: ./add-photos.sh PHOTOS_FOLDER [PROFILES_FOLDER]}"
PROFILES="${2:-$PHOTOS/profile}"
DRAW=res/drawable
IM=""
for c in magick convert; do command -v "$c" >/dev/null && IM="$c" && break; done
[ -n "$IM" ] || { echo "needs ImageMagick (magick or convert) on PATH"; exit 1; }
[ "$IM" = convert ] || IM="magick"

list() { find "$1" -maxdepth 1 -type f \( -iname '*.jpg' -o -iname '*.jpeg' -o -iname '*.png' -o -iname '*.webp' \) | sort; }

mapfile -t ph < <(list "$PHOTOS" | head -16)
[ "${#ph[@]}" -gt 0 ] || { echo "no images in $PHOTOS"; exit 1; }
rm -f "$DRAW"/a[0-9]*.jpg "$DRAW"/t[0-9]*.jpg
i=0
for f in "${ph[@]}"; do
  i=$((i + 1))
  "$IM" "$f" -auto-orient -background white -alpha remove -resize '900x900>' -strip -quality 82 "$DRAW/a$i.jpg"
  "$IM" "$f" -auto-orient -background white -alpha remove -resize '320x320>' -strip -quality 80 "$DRAW/t$i.jpg"
done
NP=$i

NF=0
if [ -d "$PROFILES" ]; then
  mapfile -t pf < <(list "$PROFILES" | head -30)
  if [ "${#pf[@]}" -gt 0 ]; then
    rm -f "$DRAW"/p[0-9]*.jpg
    j=0
    for f in "${pf[@]}"; do
      j=$((j + 1))
      "$IM" "$f" -auto-orient -background white -alpha remove -resize '256x256^' -gravity north -extent 256x256 -strip -quality 85 "$DRAW/p$j.jpg"
    done
    NF=$j
  fi
fi
[ "$NF" -gt 0 ] || NF=$(ls "$DRAW"/p[0-9]*.jpg | wc -l)

python3 - "$NP" "$NF" <<'PY'
import re, sys
np_, nf = int(sys.argv[1]), int(sys.argv[2])
p = "src/app/lune/Ui.java"
s = open(p).read()
def arr(prefix, n):
    return ", ".join("R.drawable.%s%d" % (prefix, k) for k in range(1, n + 1))
s = re.sub(r"(PHOTOS = \{)[^}]*(\};)", lambda m: m.group(1) + arr("a", np_) + m.group(2), s, count=1)
s = re.sub(r"(THUMBS = \{)[^}]*(\};)", lambda m: m.group(1) + arr("t", np_) + m.group(2), s, count=1)
s = re.sub(r"(PROFILES = \{)[^}]*(\};)", lambda m: m.group(1) + arr("p", nf) + m.group(2), s, count=1)
open(p, "w").write(s)
PY
echo "photos: $NP · profiles: $NF — now run ./build.sh"