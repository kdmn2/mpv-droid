#!/usr/bin/env bash
# Generate the "v2" build-type TV banner from the stable banner.
#
# The v2 variant installs as a separate package next to the stable app, so its
# launcher banner must be visually distinguishable. This script copies the
# existing stable banner (app/src/main/res/drawable-nodpi/tv_banner.png) and
# draws a small "V2" badge in the top-right corner. The badge text is rendered
# into the PNG here, so the shipped resource has no font dependency.
#
# Requires: rsvg-convert (librsvg). No Python imaging library is needed.
# Output is committed; rerun only when the stable banner or the badge changes.
#
# Usage: scripts/make_v2_banner.sh [--check]
#   --check  render to a temp file and report whether the committed PNG matches
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
src="$repo_root/app/src/main/res/drawable-nodpi/tv_banner.png"
out="$repo_root/app/src/v2/res/drawable-nodpi/tv_banner.png"

check=0
if [[ ${1:-} == "--check" ]]; then
  check=1
elif [[ $# -gt 0 ]]; then
  echo "usage: $0 [--check]" >&2
  exit 2
fi

if ! command -v rsvg-convert >/dev/null 2>&1; then
  echo "rsvg-convert not found; install librsvg or keep the committed PNG" >&2
  exit 1
fi
if [[ ! -f $src ]]; then
  echo "stable banner missing: $src" >&2
  exit 1
fi

tmpdir="$(mktemp -d "${TMPDIR:-/tmp}/mpv-droid-v2-banner.XXXXXX")"
trap 'rm -rf "$tmpdir"' EXIT

# Embed the stable banner as a data URI so the SVG stays self-contained.
data_uri="data:image/png;base64,$(base64 -w0 "$src")"
cat >"$tmpdir/banner.svg" <<EOF
<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink"
     width="320" height="180" viewBox="0 0 320 180">
  <image x="0" y="0" width="320" height="180" xlink:href="$data_uri"/>
  <rect x="248" y="14" width="58" height="44" rx="12"
        fill="#1B1B22" fill-opacity="0.95" stroke="#3A3A45" stroke-width="2"/>
  <text x="277" y="46" font-family="Lato, DejaVu Sans, sans-serif" font-size="30"
        font-weight="700" text-anchor="middle" fill="#7CC7FF">V2</text>
</svg>
EOF

rsvg-convert -o "$tmpdir/tv_banner.png" "$tmpdir/banner.svg"

if (( check )); then
  if [[ -f $out ]] && cmp -s "$tmpdir/tv_banner.png" "$out"; then
    echo "v2 banner matches the committed file"
    exit 0
  fi
  echo "v2 banner differs from the committed file (or is missing)" >&2
  exit 1
fi

mkdir -p "$(dirname "$out")"
cp "$tmpdir/tv_banner.png" "$out"
echo "wrote $out"
