#!/usr/bin/env bash
set -euo pipefail
# Pinned source from the archived, OFL-licensed Tajawal font project.
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
dest="$root/mobile-flutter/assets/fonts"
mkdir -p "$dest"
base="https://raw.githubusercontent.com/googlefonts/tajawal/2085b8942f234e7afb83dc03c77713d0d5471cc9"
for weight in Regular Medium Bold ExtraBold; do
  curl --fail --silent --show-error --location --retry 3 --max-time 45 "$base/fonts/ttf/Tajawal-$weight.ttf" -o "$dest/Tajawal-$weight.ttf.tmp"
  test "$(wc -c < "$dest/Tajawal-$weight.ttf.tmp")" -gt 10000
  mv "$dest/Tajawal-$weight.ttf.tmp" "$dest/Tajawal-$weight.ttf"
done
curl --fail --silent --show-error --location --retry 3 --max-time 45 "$base/OFL.txt" -o "$dest/OFL.txt"
