#!/bin/sh
# Starts mpv with the stream-bridge game list. Press g for the list.
dir="${MPV_BRIDGE_DIR:-$HOME/.local/share/mpv-bridge}"
exec mpv --idle=yes --force-window=yes --keep-open=no --hwdec=auto-safe \
    --title="stream-bridge" --script="$dir/mpv-bridge/main.lua" "$@"
