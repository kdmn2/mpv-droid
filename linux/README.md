# mpv-bridge (Linux)

A small mpv script for watching [stream-bridge](https://github.com/kdmn2/stream-bridge)
games at a desk. It is not a port of the Android app: mpv does the playing, and
one Lua script adds what the app does for games.

| Key | Where | What it does |
| --- | --- | --- |
| `g` | anywhere | Opens the game list: followed teams first, then live games by group, then upcoming ones by start time. Each row says "started 41 min ago" or "starts 20:15, in 2 h". |
| `Enter` | list | Plays the game. An unstarted game needs a second `Enter`. |
| `f` | list | Follow or stop following a team of the highlighted game. |
| `/` | list | Search: type words of the title, the list narrows as you type. |
| `r` | list | Records on stream-bridge: an upcoming game is scheduled, a live one is recorded until it ends (plus 30 minutes). |
| `u` | list | Shows or hides upcoming games. |
| `F`, `R` | while playing | Follow a team, or record, for the game now playing. |
| `Esc` | list | Closes it. |

The list is fetched again every few minutes, and a message appears when a game
of a followed team goes live. When a channel fails, the script asks the bridge
why (not started, ended, struggling, or unreachable). The "why" needs the
`/api/channel-health` endpoint of a newer stream-bridge; with an older one you
only get "cannot be reached".

Each game appears once even though the bridge lists it once per feed.

## Install

```sh
sudo apt install mpv curl        # or your distribution's equivalent
linux/install.sh http://YOUR-BRIDGE:8788
mpv-bridge
```

The installer copies the script to `~/.local/share/mpv-bridge`, puts a
launcher in `~/.local/bin/mpv-bridge`, adds a menu entry, and writes
`~/.config/mpv/script-opts/mpv-bridge.conf` if it does not exist:

```
base_url=http://YOUR-BRIDGE:8788
refresh_minutes=5      # 0 turns the refresh off
upcoming=yes           # also list games that have not started
rows=16                # rows shown in the list
```

Followed teams are kept in `~/.config/mpv/mpv-bridge-teams.txt`, one per line.
Hardware decoding is on (`--hwdec=auto-safe`); change the launcher for anything else.

## What it does not have

The groups browser, the guide on every channel, favorites, several sources and
the second-stream inset of the Android app. Normal mpv keys (`Space`, `f` for
fullscreen outside the list, `m`, `[` `]`) all work as usual.

## Tests

The logic that does not need mpv is tested with plain Lua through `lupa`:

```sh
python3 -m venv venv && venv/bin/pip install lupa
venv/bin/python linux/test/core_test.py
BRIDGE=http://YOUR-BRIDGE:8788 venv/bin/python linux/test/main_test.py   # uses a real bridge
```

The second test drives the script with a stand-in for mpv; playing video and
the on-screen drawing have to be checked in mpv itself.
