#!/bin/sh
# Installs mpv-bridge for the current user. Usage: linux/install.sh [http://BRIDGE:8788]
set -eu
here="$(cd "$(dirname "$0")" && pwd)"
command -v mpv >/dev/null || { echo "mpv is not installed. On Debian or Ubuntu: sudo apt install mpv" >&2; exit 1; }
command -v curl >/dev/null || { echo "curl is not installed. On Debian or Ubuntu: sudo apt install curl" >&2; exit 1; }

share="$HOME/.local/share/mpv-bridge"
mkdir -p "$share" "$HOME/.local/bin" "$HOME/.local/share/applications" "$HOME/.config/mpv/script-opts"
rm -rf "$share/mpv-bridge"
cp -r "$here/mpv-bridge" "$share/mpv-bridge"
install -m 755 "$here/mpv-bridge.sh" "$HOME/.local/bin/mpv-bridge"

conf="$HOME/.config/mpv/script-opts/mpv-bridge.conf"
if [ ! -f "$conf" ]; then
    printf 'base_url=%s\nrefresh_minutes=5\nupcoming=yes\n' "${1:-http://YOUR-BRIDGE:8788}" > "$conf"
    echo "Wrote $conf"
elif [ -n "${1:-}" ]; then
    echo "Kept your existing $conf; edit base_url there if it changed."
fi

cat > "$HOME/.local/share/applications/mpv-bridge.desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=mpv-bridge
Comment=Watch stream-bridge games in mpv
Exec=$HOME/.local/bin/mpv-bridge
Icon=mpv
Terminal=false
Categories=AudioVideo;Video;Player;
DESKTOP
echo "Installed. Run mpv-bridge (make sure ~/.local/bin is on your PATH) and press g."
