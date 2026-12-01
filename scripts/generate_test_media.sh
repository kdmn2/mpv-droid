#!/usr/bin/env bash
# Generate local HLS + MP4 test media with ffmpeg.
#
# ffmpeg is an optional generation-time dependency only. The fixture server
# itself requires nothing beyond Python's standard library. This script never
# installs packages, never uses sudo and refuses to write into a non-empty
# output directory.

set -euo pipefail

usage() {
    cat <<'EOF'
Usage: generate_test_media.sh [--out DIR] [--help]

Generate a small HLS stream (index.m3u8 + segment_*.ts) and clip.mp4.

Options:
  --out DIR   Output directory. Default: a new temporary directory.
              The directory must be missing or empty; existing files are
              never overwritten.
  --help      Show this help.

Environment:
  FFMPEG      ffmpeg executable to use (default: ffmpeg)

Requires ffmpeg with libx264 and aac support. No network access is used.
EOF
}

fail() {
    printf 'error: %s\n' "$*" >&2
    exit 1
}

OUT=""
while (($# > 0)); do
    case "$1" in
        --out)
            (($# >= 2)) || fail "--out requires a directory"
            OUT="$2"
            shift 2
            ;;
        --help | -h)
            usage
            exit 0
            ;;
        *)
            fail "unknown argument: $1 (try --help)"
            ;;
    esac
done

FFMPEG_BIN="${FFMPEG:-ffmpeg}"
command -v "$FFMPEG_BIN" >/dev/null 2>&1 ||
    fail "ffmpeg not found (set FFMPEG=/path/to/ffmpeg); it is optional and only needed to generate media"

OUT_CREATED=0
if [[ -z "$OUT" ]]; then
    OUT="$(mktemp -d "${TMPDIR:-/tmp}/mpv-droid-fixtures.XXXXXX")"
    OUT_CREATED=1
else
    OUT="${OUT%/}"
    [[ -n "$OUT" ]] || fail "output directory must not be empty"
    if [[ -e "$OUT" && ! -d "$OUT" ]]; then
        fail "output path exists and is not a directory: $OUT"
    fi
    if [[ -d "$OUT" ]] && [[ -n "$(find "$OUT" -mindepth 1 -maxdepth 1 -print -quit)" ]]; then
        fail "output directory is not empty; refusing to overwrite: $OUT"
    fi
    if [[ ! -d "$OUT" ]]; then
        mkdir -p -- "$OUT"
        OUT_CREATED=1
    fi
fi

STAGE="$OUT/.staging.$$"
cleanup() {
    rm -rf -- "$STAGE"
    # Remove only a directory this script created and only if still empty.
    if [[ "$OUT_CREATED" == 1 ]]; then
        rmdir -- "$OUT" 2>/dev/null || true
    fi
}
trap cleanup EXIT

mkdir -p -- "$STAGE"

COMMON_INPUTS=(
    -hide_banner -loglevel error -y
    -f lavfi -i "testsrc2=size=640x360:rate=30"
    -f lavfi -i "sine=frequency=1000:sample_rate=48000"
    -t 12
    -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 60
    -c:a aac -b:a 96k
)

printf 'Generating HLS segments...\n'
"$FFMPEG_BIN" "${COMMON_INPUTS[@]}" \
    -f hls -hls_time 2 -hls_playlist_type vod \
    -hls_segment_filename "$STAGE/segment_%03d.ts" \
    "$STAGE/index.m3u8"

printf 'Generating MP4...\n'
"$FFMPEG_BIN" "${COMMON_INPUTS[@]}" \
    -movflags +faststart \
    "$STAGE/clip.mp4"

{
    printf 'mpv-droid local test media\n'
    printf 'generated_by=scripts/generate_test_media.sh\n'
    printf 'ffmpeg=%s\n' "$FFMPEG_BIN"
    printf 'note=generated test pattern and tone; not real content\n'
} >"$STAGE/fixture-info.txt"

# Move generated files into the user-visible output directory only after all
# commands succeeded.
shopt -s dotglob nullglob
mv -- "$STAGE"/* "$OUT"/
shopt -u dotglob nullglob
rmdir -- "$STAGE"

printf 'Generated test media in: %s\n' "$OUT"
printf 'Fixture server example:\n'
printf '  python3 scripts/fixture_server.py --media-dir %q\n' "$OUT"
printf 'Direct HLS URL from the fixture server:\n'
printf '  http://127.0.0.1:8765/media/index.m3u8\n'