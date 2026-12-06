# Testing and manual checklist

> **Implemented and built; latest stable + `v2` artifacts not installed;
> runtime unverified.**
> The latest combined run (stable + `v2`) passed `BUILD SUCCESSFUL` in **51s**
> with **173 unit tests per variant** (0 failed, 0 skipped, 18 suites) and lint
> 0 issues on 2026-12-06; see [VERIFICATION.md](VERIFICATION.md). The new `v2`
> `armeabi-v7a` artifact is 26,003,417 bytes with SHA-256
> `fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2`, package
> `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, debug signer. **This artifact was
> not installed.** The earlier 150-test `v2` build (25,920,469 bytes, SHA-256
> `1b5212a871397967dc96c24b862b8e860d73e654d55a583f00f3686674871508`) was
> installed fresh and launched, and was previously reported working on a newer
> Chromecast; it predates the swap feature and does not verify this code. The
> previous 115-test four-fix stable build remains the last installed stable
> artifact: `adb install -r` (data preserved; `firstInstallTime` unchanged) and
> foreground launch on the Chromecast. **No playback, menu, settings, seekbar,
> track, grouping, overlay, picture, version, exit-confirmation, double-Down
> recall/swap, second-stream or remote check has been run**, and no logs,
> screenshots or preference files were read. Leave the manual result fields blank
> until a check is actually executed. Do not record fixture-server results as
> Android tests.

The player overlay, configurable menu, native diagnostics, seekbar transport,
grouped browser, compact stats, picture settings, version list and experimental
second-stream inset are all compiled in the current build; mpv and its
configuration remain unchanged. The double-Down channel recall and stream swap,
Back exit confirmation, overlay cleanup and 52 dp transport buttons are also
compiled but unobserved. None of this has been observed on a device. The
pure-helper JVM tests run on the host and do not verify focus, long-press timing,
key timing, track switching, grouping, diagnostics, picture settings, Back
routing, second-stream z-order/focus, swap event identity or device playback.

The checks in T5 and T11-T27 cover menu/group settings, Settings entry points,
Stream information/Statistics, the focusable seekbar, lifecycle/focus restore,
channel grouping and browser overlays, compact stats, picture settings, component
versions, Back exit confirmation, icon-button sizing, double-Down recall, the
experimental second stream and `v2` side-by-side preference isolation. They are
**all unexecuted**. The recorded 61-test
build included 13 diagnostics tests and 6 settings tests; the prior 110-test and
115-test builds and the current 173-test tree add further pure tests, including
Back routing, double-Down/recall, 18 `StreamSwap` transaction tests, 5 behavior
store tests and second-stream geometry/target/profile tests, that have not been
run, and no runtime claim is made for any of them.

## Linux test paths and host checks

The per-ABI APK is an Android package. It cannot be run by a desktop Linux
`mpv` and this project has no desktop Linux target. Use the narrowest path that
answers the question:

| Path | Requires | What it can verify | What it cannot verify |
|---|---|---|---|
| Host-only | JDK 21, Android SDK, Gradle wrapper | build, JVM unit tests, lint, APK contents, Python fixtures | Android runtime, UI or `libmpv` playback |
| Android TV emulator on Linux | host setup + emulator + Android TV x86_64 image + KVM | install/launch, focus/Back, fixture playback on x86_64 | TV/Chromecast codecs, HDR, tuner, remote, performance |
| `adb`-connected TV/box | host setup + accessible adb device | behavior on that device | other devices or hardware classes |

The exact host-only command block, including
`./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`, the 11
Python fixture tests, `bash -n scripts/generate_test_media.sh` and the optional
ShellCheck step, is in [the README](../README.md#testing-on-a-linux-host).
Toolchain paths and SDK/JDK setup are in [BUILD.md](BUILD.md). The unit tests
cover only pure JVM helpers; they do not load Android `libmpv` or prove playback.

**No runtime instruction in this document was executed for this checkout.** A
paired device is reachable; the previous 115-test stable APK was installed with
`adb install -r` (data preserved) and launched to the foreground on it, and the
separate experimental `v2` variant was installed fresh and launched alongside
it. No remote or control check was run, the current 173-test stable and `v2`
builds were not installed, no emulator package or system image was installed,
and KVM is not usable by the current user. Treat all runtime results below as
blank until a check is actually run.

The user-facing behaviors that must be checked are:

1. URL persistence across process death/restart, including a URL with a token.
2. Native playlist/channel handling for M3U and HLS, with relative references.
3. TV remote focus, D-pad navigation, player Back Exit/Cancel confirmation,
   browser Back to the running stream, and retry.
4. Representative playback and error/retry against local fixtures.
5. Player transport overlay, long-press context menu, track selection,
   seekability handling and Back layering before the exit confirmation.
6. Playback-menu visibility toggles: persistence, hide-all recovery, Settings
   reachable from the URL screen, menu and transport.
7. Stream information / Statistics: safe missing values, no URL/metadata leak,
   no stacked menu/OSC scrim over the panel, and ticker cancellation when the
   window closes.
8. Seekbar D-pad/keyboard focus and large-TV accessibility of fixed 52 dp
   icon-only transport controls.
9. Channel group mapping: `group-title`/`#EXTGRP`, exact and duplicate-URL
   matching, reorder stability, fallback to `Ungrouped`, HLS ignored.
10. Group visibility: show/hide persistence, ungrouped toggle, hide-all
    recovery through Settings.
11. Channel browser overlay: Back returns to the running stream and playback
    (including audio) continues underneath.
12. Compact stats: unavailable markers and bit/s versus B/s units.
13. Picture settings: every aspect/scale/zoom preset and a picture-only reset
    that preserves group, menu and URL preferences.
14. Component versions: app package, runtime mpv/FFmpeg values and the pinned
    bundled fallback.
15. `v2` coexistence: both packages present, stable package unchanged, and the
    v2 app starts with its own empty URL/preference state.

Items 6-15 cover the overlay/menu/grouping/stats/picture/version and v2 checks
(T14-T23, T26); all are unexecuted.

## Fixture tooling

`scripts/fixture_server.py` is a local-only Python standard-library server. It
does not fetch remote content and contains no real provider URL or credential.
The Python tests and the server do **not** require ffmpeg.
`scripts/generate_test_media.sh` is only an optional way to create HLS/MP4
media when ffmpeg is already installed.

### Start the fixture server without ffmpeg

The empty, malformed, offline, 404 and stalled fixtures do not need media:

```bash
# Serve on localhost. Use another --port if 8765 is busy.
python3 scripts/fixture_server.py --port 8765 \
  --media-dir /tmp/mpv-droid-fixtures/media

# In another terminal:
curl -fsS http://127.0.0.1:8765/health
```

`media_ready` will be `false` without generated media. Playlists that reference
`/media/...` then return 404, so mark media-dependent playback `Blocked`, not
`Failed`. To enable those checks, generate media only if ffmpeg is present:

```bash
if command -v ffmpeg >/dev/null 2>&1; then
  scripts/generate_test_media.sh --out /tmp/mpv-droid-fixtures/media
else
  echo "ffmpeg not installed; media-dependent playback remains blocked"
fi
```

### Make the fixture server reachable from the app

The server defaults to `--host 127.0.0.1 --port 8765`; confirm the current
defaults with `python3 scripts/fixture_server.py --help`. The port in the app
URL must match the server.

For an emulator or USB-attached device that supports `adb reverse`:

```bash
PORT=8765  # change only if the server was started with another --port
adb reverse --list
adb reverse "tcp:$PORT" "tcp:$PORT"
```

Use `http://127.0.0.1:$PORT/...` in the app. For example, if you start the
server with `--port 8000`, reverse `tcp:8000` and open
`http://127.0.0.1:8000/...`; do not leave 8765 in the URL.

If reverse is unsupported or fails, an Android emulator can reach the host
loopback through its special alias:

```
http://10.0.2.2:8765/playlists/relative.m3u
```

`10.0.2.2` is the emulator's alias for the host, not a LAN address. The same
`--port` rule applies.

For a physical TV over the LAN, expose the server only intentionally:

```bash
python3 scripts/fixture_server.py --host 0.0.0.0 --port 8765 \
  --media-dir /tmp/mpv-droid-fixtures/media
```

Then use `http://<host-lan-ip>:8765/...` on the TV and restrict access with the
host firewall. The default `127.0.0.1` bind keeps fixtures local. Never put real
credentials in a fixture URL. The generated HLS playlist uses relative segment
names, so the same origin/port serves its segments.

### Endpoint reference

| Endpoint | Purpose |
|---|---|
| `/playlists/relative.m3u` | Valid M3U, LF, `EXTINF`, relative channel references |
| `/playlists/relative-crlf.m3u` | Same content with CRLF line endings |
| `/playlists/empty.m3u` | Valid but empty M3U (no channels) |
| `/playlists/empty.m3u8` | Empty HLS media playlist |
| `/playlists/malformed.m3u` | Deliberately malformed playlist |
| `/playlists/malformed.m3u8` | Deliberately malformed HLS manifest |
| `/playlists/offline.m3u` | Channel points to refused `127.0.0.1:9` |
| `/playlists/not-found.m3u` | Channel points to a local 404 |
| `/playlists/stall.m3u` | Channel points to `/stall?seconds=60` |
| `/playlists/hls-master.m3u8` | HLS master with relative variant reference |
| `/media/index.m3u8` | Generated HLS media playlist (needs ffmpeg media) |
| `/media/clip.mp4` | Generated MP4 (needs ffmpeg media) |
| `/media/segment_*.ts` | Generated HLS segments |
| `/health` | JSON status, media presence, endpoint list |
| `/missing/...` | HTTP 404 |
| `/stall?seconds=N` | Sleeps before responding (default 60, capped 300) |

All failure fixtures are local. Do not replace them with a real third-party
playlist or a real credential.

## Android TV emulator on Linux

This path is optional and was **not executed**. It requires user-installed
emulator and system-image packages plus usable KVM. It does not justify
installing packages, using `sudo`, or changing system permissions automatically.

### 1. Check KVM before downloading an image

```bash
if [ -r /dev/kvm ] && [ -w /dev/kvm ]; then
  echo "KVM usable by $(id -un)"
else
  echo "KVM blocked for $(id -un)"
  ls -l /dev/kvm
  id
fi
```

Observed in this environment: `/dev/kvm` is `root:kvm` mode `660` and the
current user is not in the `kvm` group, so KVM is **blocked**. Do not use
`sudo` or edit device permissions/group membership automatically; that requires
explicit administrator approval. If KVM is unavailable, record
`Blocked: KVM permissions` and use an adb-connected device instead. Software
emulation is slow and is not a substitute for device validation.

After the emulator package is installed, this additional check is available:

```bash
"$ANDROID_HOME/emulator/emulator" -accel-check
```

### 2. Discover an actually available Android TV x86_64 image

Do not guess an API level. On 2026-12-01 this host's `sdkmanager --list`
contained Android TV x86_64 images only for API 36; it did **not** list an API 37
Android TV x86_64 image. Query the current listing and select explicitly:

```bash
IMAGE_PATH="$(sdkmanager --sdk_root="$ANDROID_HOME" --list 2>/dev/null \
  | grep -o 'system-images/android-[0-9][0-9]*/android-tv/x86_64' \
  | sort -uV | tail -n1)"
if [ -z "$IMAGE_PATH" ]; then
  echo "No Android TV x86_64 image is listed; inspect sdkmanager --list and stop." >&2
  exit 1
fi
IMAGE_ID="$(printf '%s\n' "$IMAGE_PATH" | tr '/' ';')"
printf 'Selected image path: %s\nAVD package ID: %s\n' "$IMAGE_PATH" "$IMAGE_ID"
```

The observed image was
`system-images/android-36/android-tv/x86_64` in the listing format used by this
`cmdline-tools` version, corresponding to the AVD package ID
`system-images;android-36;android-tv;x86_64`. This version's `sdkmanager` help
documents slash-style SDK paths, while `avdmanager -k` still documents the
semicolon package ID. If your installed tools disagree, use the form printed by
that tool's own help; do not silently mix them. API 36 is newer than the app's
`minSdk` 26 and can install a `targetSdk` 37 APK. Re-run the query rather than
reusing a stale package name.

After reviewing SDK licenses as described in [BUILD.md](BUILD.md), the
corresponding install command is:

```bash
# NOT run by the documentation worker.
sdkmanager --sdk_root="$ANDROID_HOME" "emulator" "$IMAGE_PATH"
```

The `emulator` package is listed by `sdkmanager --list` but is not installed in
this environment.

### 3. Create and start the AVD

Use a new AVD name. Do not overwrite an AVD you did not create.

```bash
API="${IMAGE_ID#system-images;android-}"
API="${API%%;*}"
AVD="mpv-droid-tv-api${API}"
avdmanager create avd -n "$AVD" -k "$IMAGE_ID" -d tv_1080p
"$ANDROID_HOME/emulator/emulator" -avd "$AVD" -no-snapshot -no-boot-anim
```

`tv_1080p` is an available device definition (`avdmanager list device` also
lists `tv_720p` and `tv_4k`). Leave the emulator running and use a second
terminal:

```bash
adb wait-for-device
adb shell getprop sys.boot_completed   # wait until this prints 1
adb devices -l
```

### 4. Confirm the emulator ABI, not the host CPU

```bash
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abilist
```

Expect `x86_64` (or an abilist containing it) on the x86_64 TV image. Do not
infer the Android ABI from the host CPU. An emulator pass says nothing about
Chromecast/TV hardware codec, HDR, tuner, remote-control, or performance
compatibility.

## Prerequisites for the app checks

Use the values from the current checkout; confirm them against the APK recorded
in [VERIFICATION.md](VERIFICATION.md):

```bash
# Values from the checkout at the time of writing; confirm if the build changes.
PKG='dev.kdmn.mpvdroid'
ACTIVITY='dev.kdmn.mpvdroid/.MainActivity'
# Choose from the device's abilist (do not infer from host CPU/model):
#   armeabi-v7a,armeabi  -> app-armeabi-v7a-debug.apk
#   arm64-v8a,...        -> app-arm64-v8a-debug.apk
#   x86_64,...           -> app-x86_64-debug.apk
APK='app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk'

adb devices -l
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abilist
adb shell getprop ro.build.version.sdk
adb install -r "$APK"
adb shell am start -n "$ACTIVITY"
```

`ACTIVITY` is the exported launcher activity declared in
`app/src/main/AndroidManifest.xml`; re-check it there if the manifest changes.
Do not assume the device is `arm64-v8a`. If the device reports only
`armeabi-v7a` (as the identified Chromecast `sabrina` on Android 14/API 34
does), use `app-armeabi-v7a-debug.apk`. A 64-bit-capable Chromecast that runs a
32-bit userspace must still get the 32-bit APK. Android may reject a mismatched
APK with `INSTALL_FAILED_NO_MATCHING_ABIS`; there is no automatic fallback.
The feature APK has been installed and launched to the foreground on the
identified device, but no control test was run there. See
[BUILD.md](BUILD.md) and [ARCHITECTURE.md](ARCHITECTURE.md).

## End-to-end smoke sequence (emulator or adb device)

This compact sequence connects persistence, playlist/keyevent navigation, Back,
offline/retry and log-privacy checks against the local fixtures. It was **not
executed**. Record the detailed outcomes in T1-T9.

Use two terminals. Start the fixture server first (media generation is
optional; see above):

```bash
# Terminal 1
python3 scripts/fixture_server.py --port 8765 \
  --media-dir /tmp/mpv-droid-fixtures/media
```

```bash
# Terminal 2
source "$HOME/.local/opt/android-toolchain/env.sh"
PKG='dev.kdmn.mpvdroid'
ACTIVITY='dev.kdmn.mpvdroid/.MainActivity'
# Select by `adb shell getprop ro.product.cpu.abilist`; this Chromecast is 32-bit-only.
APK='app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk'
BASE='http://127.0.0.1:8765'   # emulator without adb reverse: http://10.0.2.2:8765

adb devices -l
adb install -r "$APK"
adb shell am start -n "$ACTIVITY"
```

### 1. URL persistence with a fake token

Enter this local fixture URL in the app, replacing nothing in the server path:

```
http://127.0.0.1:8765/playlists/relative.m3u?token=TEST-TOKEN-123
```

Use `$BASE` instead if the server is on another port or reached via `10.0.2.2`.
Select the save/open control. If generated media is unavailable, use
`/playlists/empty.m3u` for the persistence check instead; playback is then
`Blocked`, not `Failed`. Confirm the exact URL and fake token are accepted.

```bash
adb shell am force-stop "$PKG"
adb shell am start -n "$ACTIVITY"
```

Confirm the same URL/token is still present. For a debuggable build, the saved
value can be inspected without guessing the preference filename:

```bash
adb shell run-as "$PKG" cat shared_prefs/mpv_droid.xml
```

This demonstrates persistence, not encryption. Never use a real token.

### 2. Playlist navigation and Back

Open `http://127.0.0.1:8765/playlists/relative.m3u` (or `$BASE/...`). With
generated media present, confirm the two fixture channels appear.

```bash
adb shell input keyevent 20   # D-pad down
adb shell input keyevent 19   # D-pad up
adb shell input keyevent 23   # D-pad center / OK
adb shell input keyevent 4    # Back
```

Use 20/19 to move through the channel list, 23 to open the selected channel,
and 4 to go back. Confirm focus is visible and never trapped. The player
controls are: short OK toggles pause/play on release (or activates the focused
transport button when the transport is visible), long OK opens the
Audio/Subtitles/Video/Channels menu without pausing, Up shows the transport and
Down hides it (while not inside the menu). Verify the actual key timing and
layering at runtime rather than treating this as tested.

Expected Back path from the source is: overlay/menu first. With nothing open, a
loaded player asks Exit/Cancel instead of opening the channel browser; Cancel
returns to the stream and Exit pauses then closes. Back from the channel browser
returns to the running stream, and the URL screen applies only when no stream is
loaded (Back there exits). Confirm the actual screen transitions on the device;
repeated player Back never reopens the browser. Repeat with
`/playlists/relative-crlf.m3u` and `/playlists/hls-master.m3u8`, then open
`/media/index.m3u8` directly for T3.

### 3. Offline, 404, stall and retry

Open `http://127.0.0.1:8765/playlists/offline.m3u`, select its channel, and
confirm an error is surfaced rather than an indefinite hang. The retry control
is focused automatically when it becomes visible; press 23 to invoke it and
confirm a new load is attempted.

Repeat with `/playlists/not-found.m3u` (its channel returns HTTP 404),
`/playlists/malformed.m3u` (malformed playlist), and `/playlists/stall.m3u` (its
channel stalls for 60 seconds). For a shorter stall, use a temporary copy of the
playlist with `../stall?seconds=15` as the channel, or open `/stall?seconds=15`
directly; do not change production code for the fixture. The offline fixture
points at `127.0.0.1:9` on the device itself, so it remains a failure fixture
whether the app uses `adb reverse` or `10.0.2.2`.

### 4. Log privacy

Clear logcat, then save/open and play the fake-token URL again:

```bash
adb logcat -c
# reproduce the fake-token save/open/playback
adb logcat -d > /tmp/mpv-droid-logcat.txt
grep -F 'SECRET_552a8714' /tmp/mpv-droid-logcat.txt
grep -F 'playlists/relative.m3u' /tmp/mpv-droid-logcat.txt
adb logcat -d | grep -Ei 'mpv|libmpv'
```

Expect no app/libmpv line containing the token or source URL. Unrelated system
lines may mention other URLs; judge only app/libmpv output. Check that native
mpv messages are not dumped verbosely. Do not attach logs containing tokens.

Fill the T1-T9 result fields only after running the corresponding check. A
command list in this document is not a result.

## Manual test checklist

Record `Pass`, `Fail`, or `Blocked` only after running the check. Include a
short note and redact tokens from any attached log.

### T1 - URL persistence across force-stop

Use a test URL that includes a fake token, for example:

```
http://127.0.0.1:8765/playlists/relative.m3u?token=TEST-TOKEN-123
```

If no generated media is available, use
`http://127.0.0.1:8765/playlists/empty.m3u?token=TEST-TOKEN-123` for the
persistence check only; media-dependent channel playback then remains blocked.

Steps:

1. Enter/save the URL and start playback or load the playlist.
2. Confirm the app accepts the URL and the fake token is present in the field
   or saved state.
3. Force-stop the app:
   ```bash
   adb shell am force-stop "$PKG"
   ```
4. Relaunch:
   ```bash
   adb shell am start -n "$PKG/.MainActivity"
   ```
5. Confirm the URL (including `SECRET_552a8714`) survived and can be selected
   and played again.

Expected: the exact URL persists because it is stored in private preferences.
The app does not need to store the token separately. This is persistence, not
encryption: a debuggable build may show the value in
`shared_prefs/mpv_droid.xml` via `run-as`. Never use a real token for this
check.

Result: `__________`

### T2 - Playlist and channels via mpv

Precondition: generated media is available and `/health` reports
`media_ready: true`.

Steps:

1. Open `http://127.0.0.1:8765/playlists/relative.m3u`.
2. Confirm the app loads it through mpv and shows the two channels
   (`Channel One (HLS)`, `Channel Two (MP4)`) using mpv's playlist properties.
3. Select the second channel and confirm the MP4 loads.
4. Repeat with `/playlists/relative-crlf.m3u`.
5. Open `/playlists/hls-master.m3u8` and confirm nested relative HLS works.

Expected: mpv performs playback playlist loading, relative URL resolution,
EXTINF and HLS handling. The app's supplemental reader may read display
metadata, but it must never resolve or select playback URLs. A channel
count/list mismatch is a real failure, not something to paper over with a
parser. See T19 for the display-grouping checks.

Result: `__________`

### T3 - Direct HLS

Steps:

1. Open `http://127.0.0.1:8765/media/index.m3u8` directly.
2. Confirm one stream plays and basic controls still work.
3. Optionally seek and confirm playback continues.

Expected: mpv/FFmpeg detects and plays the stream. The app should not decide
that something is HLS merely from a `.m3u8` filename, and this test is one
direct stream per mpv load. The supplemental group reader also ignores an HLS
playlist (its URLs are segments), so the browser should remain `Ungrouped`. If
media generation was skipped, mark this `Blocked`, not `Pass`.

These HTTP fixtures do **not** exercise TLS. The source's system-CA export and
`tls-verify=yes`/`tls-ca-file` path is not proven by T3. Do not record an HTTPS
trust pass without a separate HTTPS source test on a device.

Result: `__________`

### T4 - Empty playlist and empty media

Steps:

1. Open `/playlists/empty.m3u`.
2. Open `/playlists/empty.m3u8`.
3. Confirm the app does not crash, does not show stale channels, and exposes a
   way to enter/play another URL.

Expected: empty/clear state or a clear "no channels" result. Exact UI wording
is up to the app and must be observed.

Result: `__________`

### T5 - Remote control, focus, Back, retry

Use `adb shell input keyevent` while watching the TV:

| Key | Keyevent code |
|---|---|
| D-pad up | `19` |
| D-pad down | `20` |
| D-pad left | `21` |
| D-pad right | `22` |
| D-pad center/OK | `23` |
| Back | `4` |
| Media play/pause (optional) | `85` |

Steps:

1. Move focus through the URL field, list and play/retry controls with up/down.
2. Confirm focus is visible and does not get trapped.
3. Select a channel with center.
4. Press Back during playback; confirm the Exit/Cancel confirmation appears,
   Cancel returns to the stream, and only Exit pauses and closes the app.
5. Open the channel browser from the transport or playback menu, then press
   Back; confirm it returns to the running stream rather than exiting or
   reopening the URL.
6. Trigger an error (see T6), focus the retry control, press center, and confirm
   retry is actually invoked.
7. In the player, short-press OK and confirm pause/play toggles only once.
8. Long-press OK and confirm the Audio/Subtitles/Video/Channels menu opens
   without pausing or repeating.
9. Press Up and confirm the transport overlay appears; press Down and confirm it
   hides. With the menu open, confirm Down moves menu focus instead of hiding
   the menu.

Expected: D-pad navigation works, Back is handled without crashing, retry is
focusable and actionable. The source registers an API 33+ `OnBackInvokedCallback`
(targetSdk 37) with a legacy `onBackPressed` fallback, but this has not been
runtime tested. The player controls are covered in detail by T11-T13. The
source-level Back path is overlay/menu first, then a loaded player asks
Exit/Cancel (otherwise URL), the browser returns to the running stream, and the
URL screen exits; verify those transitions on the device. A keyboard or emulator
D-pad is not a substitute for the final TV remote check.

Result: `__________`

### T6 - Error and retry

Run each case, clearing or replacing the source between cases as needed. Clear
logcat first and redact logs before sharing:

```bash
adb logcat -c
# ... run one case ...
adb logcat -d > /tmp/mpv-droid-logcat.txt
```

Cases and expected outcome:

| Case | Input | Expected |
|---|---|---|
| HTTP 404 | `/playlists/not-found.m3u` | Error is surfaced; retry reissues the load; no crash/ANR |
| Connection refused | `/playlists/offline.m3u` | Error is surfaced; retry does not hang forever |
| Malformed playlist | `/playlists/malformed.m3u` or `.m3u8` | Error is surfaced; no crash |
| Stall | `/playlists/stall.m3u`, optionally `/stall?seconds=15` | Player does not silently hang without UI feedback; Back remains usable |
| Empty | `/playlists/empty.m3u` | Handled as empty state, not a crash |

For a shorter stall, edit only the test URL to `/stall?seconds=15` (or use a
temporary copy of the playlist); do not change production code to special-case
the fixture.

Result: `__________`

### T7 - No URL/token logging

1. Save and play the fake-token URL from T1.
2. Force-stop/relaunch and play again.
3. Collect logs:
   ```bash
   adb logcat -c
   # reproduce playback
   adb logcat -d | grep -F 'SECRET_552a8714'
   ```
4. Confirm the grep returns no app/native log line containing the token or the
   source URL. System logs may mention unrelated URLs; judge only app/libmpv
   output. Also check that native mpv messages are not being dumped verbosely.

Expected: no token/source-URL logging. libmpv 1.1.0 can echo mpv messages to
logcat, so this is a required check, not an assumption. If it fails, report it
and fix log level/redaction before using real tokens.

Result: `__________`

### T8 - ABI and install sanity

Each split APK contains exactly one ABI. Choose the APK from the device list:

```bash
adb shell getprop ro.product.cpu.abilist
adb shell dumpsys package "$PKG" | grep -i primaryCpuAbi
unzip -l "$APK" | grep 'lib/'
```

Expected: the single `lib/<abi>/` directory in the selected APK matches an ABI
in the device's supported list, and the installed package's primary ABI is also
in that list. The identified Chromecast reports `armeabi-v7a,armeabi`, so its
APK is `app-armeabi-v7a-debug.apk`; it contains only
`lib/armeabi-v7a/`, not both ARM ABIs. A 64-bit-capable Chromecast that runs a
32-bit OS must still get the 32-bit library. Installing the wrong split may
fail with `INSTALL_FAILED_NO_MATCHING_ABIS`; do not assume Android will fall
back.

Result: `__________`

### T9 - Backup setting

This is primarily a build/manifest check; see [BUILD.md](BUILD.md). The current
source manifest declares `android:allowBackup="false"`,
`android:fullBackupContent="@xml/backup_rules"` and
`android:dataExtractionRules="@xml/data_extraction_rules"` (both exclude all
domains). The decoded APK was reported to retain those references and
exclusions, but that is not a runtime test. If the device/tooling permits,
confirm the app is not included in Android backup and that no preferences
containing the source URL are exported. Do not claim a runtime backup test
just because the manifest and decoded resources look correct.

Result: `__________`

### T10 - Optional emulator

Follow [Android TV emulator on Linux](#android-tv-emulator-on-linux) above.
Create an AVD from an actually listed Android TV x86_64 image (the observed
image was API 36; no API 37 TV x86_64 image was listed), boot it, and confirm
the app installs and launches. KVM is currently blocked for this user; do not
use `sudo` to change that without explicit approval. If the emulator cannot
start, record `Blocked: KVM permissions`. An emulator pass does not establish
real TV/Chromecast codec, HDR, tuner, remote or performance compatibility.

Result: `__________`

### T11 - Transport overlay and long-press menu

Precondition: a fixture stream is playing with media available. These are the
focused checks for the overlay; none has been run.

1. With the player visible and no overlay, short-press OK. Confirm pause/play
   toggles once on release and playback does not also toggle on the long press.
2. Press and hold OK for the menu threshold, then release. Confirm the
   Audio/Subtitles/Video/Channels menu opens, playback keeps running and did not
   pause, and the menu did not open more than once or repeat.
3. Press Up. Confirm the bottom transport shows play/pause, the time display,
   -10 s/+10 s, Tracks and Channels, and that focus is visible. Press OK on a
   focused transport button and confirm only that button activates.
4. Press Down. Confirm the transport hides and does not fire a second action.
5. Open the Playback menu with long OK and press Down. Confirm Down moves to the
   next menu item instead of hiding the menu.
6. While the menu or transport is open, press Back. Confirm a category Back
   returns to the menu root, a root Back closes the menu, and a transport Back
   hides the transport before the loaded-player Exit/Cancel confirmation (or
   the URL screen when no stream is loaded).
7. On an unseekable stream, or one with no known duration, confirm -10 s/+10 s
   are disabled rather than issuing a seek. Do not assume the stream is live
   merely because duration is unknown.
8. Confirm the transport has no timed auto-hide and stays open until Down or
   Back.

Expected: short and long OK do not share side effects, Up/Down behave
differently inside and outside the menu, Back peels one layer at a time, and
unseekable/unknown-duration streams do not get a broken seek. This behavior is
implemented but not runtime verified until observed on a device.

Result: `__________`

### T12 - Track selection menus

Precondition: a fixture stream with at least one audio and one subtitle track.
If the generated media does not contain multiple tracks, record which cases are
`Blocked` rather than `Pass`.

1. Long-press OK and open Audio. Confirm the menu lists Off, Auto and the actual
   audio tracks mpv reports, with the current selection marked.
2. Select Audio Off. Confirm audio stops without a crash and the current marker
   moves to Off. Select Auto or an actual track and confirm audio returns.
3. Open Video. Select Video Off and confirm video output is disabled while
   playback/audio continues, then restore an actual video track or Auto and
   confirm video recovers.
4. Open Subtitles. Confirm Off, Auto and actual subtitle tracks are listed.
   Select Off, then Auto and an actual track, and confirm subtitles change
   without a crash or stale menu state.
5. Change to another channel with a different track set. Reopen the menu and
   confirm it reflects the new stream; no prior Off/Auto/track choice was
   persisted across the channel change.
6. Force-stop/relaunch and confirm no track choice was persisted.
7. Use a stream with no selectable audio or subtitle tracks and confirm the
   category shows `No tracks reported by this stream` instead of an empty or
   broken menu.

Expected: Off/Auto/actual choices work, the current marker is accurate, choices
are stream-scoped and not persisted, and missing tracks produce a clear state.
Track indices are whatever mpv reports for that stream; do not hardcode them.

Result: `__________`

### T13 - Overlay lifecycle, focus and channel changes

1. Move focus through the transport and every track menu with the D-pad.
   Confirm focus is visible, never trapped, and returns sensibly after closing a
   menu.
2. Open the menu, then trigger a channel change from the Channels entry or the
   list. Confirm the menu/transport does not remain stale over the new stream.
3. Trigger a load failure or empty stream while an overlay is open. Confirm the
   error/retry overlay replaces or cleanly covers the player overlay, retry is
   focusable, and Back still dismisses one layer at a time.
4. Confirm an unseekable/unknown-duration stream leaves the timeline disabled
   and does not mislabel the stream as live.
5. Confirm no mpv OSC or Lua script is visible or loaded. The overlay must be
   the app's own UI; mpv configuration/scripts remain disabled.
6. Open Stream information or Statistics from the playback menu. Confirm the
   menu closes and the transport/OSC hides before the panel appears, no
   full-screen menu scrim remains over the panel, and the panel uses the same
   translucent right-side background as the channel browser. Press Back and
   confirm only the panel closes.

Expected: overlay state follows the current stream and error state, focus
remains usable, Back is layered, diagnostics do not open under a lingering scrim
or transport, and the UI does not expose an mpv-osc-modern asset or script. None
of this has been runtime verified.

Result: `__________`

### T14 - Playback-menu visibility settings and persistence

These checks target the configurable menu added in the final build.

1. On the URL screen, open Settings before any stream is loaded. Confirm rows
   for Audio, Subtitles, Video, Channels, Stream information and Statistics are
   listed, and that Settings is not itself offered as a hideable row.
2. Hide one item (for example Statistics), close Settings, open the playback
   menu with long OK, and confirm that item is absent while the others remain.
3. Force-stop and relaunch the app. Reopen the playback menu and confirm the
   same item is still hidden.
4. On a debuggable build, inspect the dedicated preference file without
   guessing its name:
   ```bash
   adb shell run-as "$PKG" cat shared_prefs/mpv_droid_menu.xml
   ```
   Expect one `visible_<stable-id>` boolean per changed entry (for example
   `visible_statistics=false`), with ids `audio`, `subtitles`, `video`,
   `channels`, `stream_information` and `statistics`. Confirm these flags are
   not in the saved-URL preference file.
5. Hide every selectable item. Confirm the playback menu still exposes a
   Settings entry from the URL screen, the menu and the transport, so the items
   can be restored. Re-enable them and confirm all return.
6. Confirm a missing preference value starts visible (fresh install) and that
   no crash occurs if a preference key is unknown.

Expected: toggles persist across process death, hide-all never removes the way
back to Settings, ids stay stable, and the saved URL is not copied into this
preference file. No result has been recorded; all of this is unexecuted.

Result: `__________`

### T15 - Settings reachability and Back layering

1. Open Settings from the URL screen. Press Back once. Confirm only Settings
   closes and the URL screen with focused URL input/button remains.
2. During playback, open Settings from the playback menu. Press Back once and
   confirm it returns to the menu layer that opened it rather than leaving the
   player.
3. Open Settings from the transport Settings button. Press Back once and
   confirm it returns to the transport/player layer, with visible focus.
4. Reopen Settings, trigger a channel change or playback failure, and confirm
   no stale Settings panel covers the new state incorrectly.
5. Confirm focus is visible in Settings, D-pad up/down reaches every row and
   Back closes only one layer at a time.

Expected: Settings is reachable from all three entry points, Back is layered,
and focus is never trapped. Unexecuted.

Result: `__________`

### T16 - Stream information and Statistics safety

Precondition: a fixture stream is playing with media available. Open Stream
information and Statistics from the playback menu.

1. Confirm each opens as a bounded right-side panel over the still-running
   video rather than a full-screen replacement, and that displayed values are
   plausible scalar rows (codec, resolution, pixel format, frame rate, hardware
   decode, sample rate/channels, and live counters). A property mpv does not
   report must be absent, not shown as zero or a guess.
2. Confirm no source URL, host/path, filename, media title, raw metadata, tag,
   header or log text appears in either window.
3. Confirm there are no CPU/GPU utilisation or temperature rows. Their absence
   is expected because the published libmpv AAR does not expose them.
4. Confirm Stream information is a one-shot snapshot and Statistics updates
   while its window stays open.
5. While Statistics is open, pause playback. Confirm the values stop changing
   but the window stays open and does not crash. Resume and confirm updates
   continue.
6. Close the window, wait, and confirm it does not reopen or crash. Source
   inspection should show the diagnostics ticker callbacks are removed on
   close/destroy; runtime cannot easily prove "no JNI reads" but must show no
   stale refresh or leak.
7. Use a stream with missing properties (for example audio-only or not yet
   loaded) and confirm absent rows are omitted and the empty message appears
   only when nothing is available.

Expected: scalar, bounded, display-safe values only; no URL/metadata/CPU/GPU
leak; ticker stops with the window. Unexecuted and not verified at runtime.

Result: `__________`

### T17 - Seekbar, D-pad/keyboard focus and large-TV legibility

Precondition: a seekable fixture stream with known duration, plus one
unseekable or unknown-duration stream.

1. Press Up to show the transport. Confirm initial focus is on play/pause with
   a visible focus state.
2. Press Up from the button row to reach the seekbar. Confirm the seekbar shows
   its focused background. Press Left/Right (keyevents `21`/`22`) and confirm
   each press performs a fixed 10 s seek and the time label updates.
3. Press Down from the focused timeline and confirm focus moves to the
   play/pause button row without hiding the transport. Press Up from each
   button and confirm focus returns to the timeline. Press Down on a focused
   transport button and confirm the transport hides; this button-row case is
   the documented exception to "Down hides the transport". Press Left/Right at
   the first and last button and confirm focus wraps or remains on a reachable
   control instead of disappearing or trapping.
4. Repeat the Up/Down sequence with the actual TV remote, not only
   `adb shell input keyevent`, and confirm focus is always visible.
5. On the unseekable/unknown-duration stream, confirm the -10 s/+10 s buttons
   are disabled and a seekbar Left/Right press does not seek. The seekbar may
   stay visible/focusable, but no timeline change or crash should occur.
6. Confirm every transport button is icon-only and legible at 1080p and, if
   available, 4K viewing distance. If TalkBack is available, confirm each button
   and the seekbar expose a useful content description; the play/pause
   description should change with state.
7. Confirm no mpv OSC or Lua overlay appears; the transport remains the app's
   own UI.

Expected: Down is context-sensitive (timeline -> play/pause row, transport
button -> hide), Up returns to the timeline, focus is never trapped, the
-10 s/+10 s buttons are disabled and a seekbar key seek is a no-op when
unsupported, and icons plus labels remain usable on a large TV. Unexecuted.

Result: `__________`

### T18 - Lifecycle focus restore and async error handling

1. Open Settings (or Statistics, the context menu, or the transport), then send
   the app to the background and bring it back. Confirm the panel is still
   present, focus is on the topmost visible layer, and Statistics resumes
   updating only if it was open.
2. While playback is running, background the app and confirm audio pauses.
   Return while the player is the visible screen and confirm playback resumes;
   return to the URL screen and confirm audio does not start in the background.
3. Trigger a stream failure while the player screen is hidden (for example leave
   the player before a failing load completes). Confirm the failure appears as a
   URL error or a short Toast on the current screen, does not steal focus, and is
   shown as the player error only when the player is visible again.
4. Force a Settings preference write to fail (for example a read-only preference
   store on a debuggable build). Confirm the toggle flips back to its previous
   value and a save-failure Toast appears.

Expected: panels, focus and tickers restore to the visible layer; no hidden
screen is manipulated; failures are reported without losing focus; a failed
write does not leave a false toggle. Unexecuted.

Result: `__________`

### T19 - Channel grouping and visibility

Precondition: a local fixture playlist with `group-title` and `#EXTGRP` entries,
reordered entries, and duplicate URLs. Group metadata is display-only; playback
must remain mpv's.

1. Open a grouped fixture. Confirm sections follow `group-title`/`#EXTGRP`,
   entries without metadata appear as `Ungrouped`, and no `tvg-*` attribute
   affects the result.
2. Resolve relative entries and confirm exact URL matching still maps them to
   the same mpv channel index. Confirm a duplicate URL is matched by occurrence
   order, not by position across different URLs.
3. Reorder the fixture entries and reload. Confirm each channel keeps its mpv
   playlist position and that grouping moves only the display section, never
   `playlist-pos`.
4. Open an HLS playlist (or make the metadata fetch fail/time out). Confirm
   every mpv entry remains visible as `Ungrouped` and playback, retry and track
   selection are unaffected.
5. Hide one group in Settings, reopen the browser, and confirm only that
   section disappears while mpv's playlist is unchanged. Toggle
   `Ungrouped` separately.
6. Force-stop and relaunch. Confirm hidden groups and the ungrouped toggle
   persist from `mpv_droid_groups` (`hidden_groups`, `ungrouped_visible`), and
   that the file contains plain group labels but no URLs or playlist contents.
7. Hide every group. Confirm the browser shows the all-hidden state and
   Settings remains reachable to show a group again.

Expected: metadata-only grouping, exact/duplicate matching, stable playlist
indices, `Ungrouped` fallback, and persistent show/hide with hide-all recovery.
Unexecuted; the current build is installed but this behavior is not runtime tested.

Result: `__________`

### T20 - Channel browser overlay and uninterrupted playback

1. With a stream playing, open the channel browser. Confirm the browser is a
   right-side overlay and video plus audio continue, rather than pausing or
   reloading the stream.
2. Move through groups and channels. Confirm focus stays visible and the
   currently playing entry is identifiable.
3. Press Back once. Confirm the browser closes and the same stream is still
   playing at the same position, with no new load and no audio restart.
4. Select a different channel. Confirm only that selection changes mpv's
   `playlist-pos`; the video resumes normally.
5. Repeat with a failure/empty stream to confirm the browser does not cover the
   error/retry state incorrectly and Back still peels one layer.
6. Close the browser, then press Back from the player. Confirm the Exit/Cancel
   confirmation appears and the browser does not reopen, so repeated Back cannot
   cycle between player and browser.

Expected: the browser overlays playback, Back returns to the running stream,
opening or closing it never interrupts audio, and player Back never reopens the
browser. Unexecuted.

Result: `__________`

### T21 - Compact playback stats

Precondition: a stream with a known resolution and bitrate data, plus a stream
missing one or more of those properties.

1. Show the transport and confirm the compact area displays resolution, video
   bitrate, audio bitrate and cache read.
2. Confirm bitrates use mpv bit/s units (`bit/s`, `kbit/s`, `Mbit/s`) and cache
   read uses byte-rate units (`B/s`, `KiB/s`, `MiB/s`); the two must not be
   mixed.
3. Confirm missing, zero or not-yet-available values show the unavailable
   marker rather than a fabricated zero.
4. Confirm the cache read value is described as an mpv demuxer estimate and is
   not presented as a network-throughput benchmark.
5. Confirm the stats update while the transport is visible and stop/refresh
   correctly across pause, resume and channel change.

Expected: four correct fields with correct units, honest unavailable markers,
no benchmark claim. Unexecuted; built but not runtime tested.

Result: `__________`

### T22 - Picture settings and reset lifecycle

1. For each aspect preset (`Auto`, `16:9`, `4:3`, `21:9`, `1:1`), apply it and
   confirm the picture changes as expected; `Auto` restores mpv detection.
2. For each scaling preset (`Fit`, `Fill (crop)`, `Stretch`, `Original pixels`),
   confirm the visible result and that `Fill` crops while `Fit` preserves the
   aspect.
3. For each zoom preset (100%, 125%, 150%, 200%), confirm the picture scales and
   that no arbitrary zoom can be entered.
4. Force-stop and relaunch. Confirm the three picture choices persisted in
   `mpv_droid_picture` and are restored.
5. Change the saved URL, menu visibility and group visibility, then use Reset
   picture. Confirm only the picture choices return to Auto/Fit/100% while the
   URL, menu and group preferences are preserved.
6. Background/foreground the app during playback and confirm picture settings
   do not reset or reapply visibly on resume.

Expected: every documented preset works, persistence is independent, and reset
touches only picture keys. Unexecuted; built but not runtime tested.

Result: `__________`

### T23 - Component versions

1. Open the URL screen versions section. Confirm the app package version row
   and the pinned bundled inventory (libmpv 1.1.0, mpv 0.42.0, FFmpeg 9.0.2 and
   the rest) match [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).
2. Play a stream and confirm the runtime `mpv-version` and `ffmpeg-version`
   replace only their own rows when safe.
3. If a runtime value is empty, unsafe, URL-like or path-like, confirm the row
   keeps the pinned bundled value and no source URL or credential appears.
4. Confirm other component rows are never invented or fetched from the network.

Expected: app, runtime mpv/FFmpeg and pinned bundled versions are clearly
distinguished, with a bundled fallback. Unexecuted; built but not runtime tested.

Result: `__________`

### T24 - Double-Down channel recall

Precondition: a playlist with at least three working channels and generated
media, so two distinct channels can load successfully.

1. Let channel A load, then select channel B and let it load. In bare playback
   (no transport, menu, panel, browser, loading or error layer), press Down
   twice as two complete taps inside the platform double-tap timeout. Confirm
   channel A loads and the loading overlay appears.
2. Repeat the double Down and confirm channel B loads. Confirm A/B keep
   toggling on later double Downs.
3. Press Down once in bare playback. Confirm nothing visible happens and no
   channel change occurs; the second tap must be a separate complete tap.
4. Show the transport with Up. Press Down once to hide it. Immediately press
   Down once again. Confirm the hide did not count as the first tap and no
   channel change occurs.
5. Hold Down past the long-press threshold, then release; repeat. Confirm no
   channel change and no recall. Press another remote key between the two Down
   taps and confirm the pair is abandoned.
6. Select a broken channel so it fails. Press Retry so the source reloads and a
   good channel loads, then double Down. Confirm the app shows
   `No previous channel` and never switches to the broken entry; a failed
   attempt must never be remembered as the previous channel. (The source reload
   itself resets the pair, as documented.)
7. Reselect the already-loaded current channel from the browser, which does not
   reload it, then double Down; confirm the previous channel is still offered
   rather than the history collapsing to one entry.
8. Hide the group containing the previous channel, return to bare playback, and
   double Down. Confirm recall still works by canonical playlist position.
9. Change the source URL, let one channel load, then double Down. Confirm the
   app shows `No previous channel` and does not select a stale index or URL.
10. Background and foreground the app between two Down taps and confirm the
    pair is abandoned rather than firing on resume.

Expected: only bare playback intercepts Down; single Down keeps its existing
immediate behavior; two complete non-repeated taps inside the platform timeout
swap the two most recent successfully loaded distinct canonical entries; failed
attempts and same-channel retries do not corrupt the pair; source changes and
playlist mapping changes reset it; hidden groups and browser reordering do not
matter; no playlist contents or URLs are persisted or shown. Unexecuted; built
but not runtime tested.

Result: `__________`

### T25 - Experimental in-app second stream

Precondition: a playlist with at least two working entries, ideally stream A at
1080p and stream B at 720p (or two known working channels). Load channel A in
the main player.

1. Open the playback menu and select **Second stream**. Confirm the submenu
   offers **Show previous channel** only when the recall pair has a valid other
   entry, plus **Choose channel** and **Close second stream**.
2. Choose channel. Confirm the grouped browser opens with the
   `Choose second stream` header and main playback continues. Press Back; confirm
   the chooser closes, the player returns and the main channel, index, recall
   history and any open inset are unchanged.
3. Choose channel B and confirm the inset appears top-left, 16:9, about 30% of
   screen width with height capped at 45% of screen height. Confirm it takes no
   focus ring and that D-pad focus and the transport remain on the main stream.
   Open the transport, menu, browser, diagnostics and Settings over it; confirm
   they stay usable and the inset never takes focus or covers them.
4. Confirm the inset is silent and the main stream's audio continues as the only
   audio. Press Down once and double Down in bare playback; confirm recall still
   changes only the main channel.
5. Use **Show previous channel** and confirm the other valid recent entry loads
   in the inset while the main channel stays put. Confirm loading it did not add
   the secondary entry to the main recall history: double Down still toggles the
   main channel and its previous main channel only. Reselect the current main
   channel from the browser and confirm the secondary chooser does not alter the
   main recall pair.
6. Close the second stream. Confirm the inset hides and B stops. Reopen it and
   confirm the secondary player is reused rather than visibly recreated, and the
   main stream keeps playing throughout.
7. Change the main source URL. Confirm the inset closes and does not reappear;
   close and relaunch the app and confirm no secondary selection was persisted.
8. With both streams playing, press Home and resume. Confirm the main stream
   resumes if it was playing and the inset resumes only if it was playing before
   the stop. Repeat with the inset paused first and confirm it stays paused.
9. Exit with the inset open. Confirm the main player pauses/stops first, the
   secondary is released after it, and no crash, lingering audio or frozen
   surface remains. Reopen and confirm a clean state.
10. Force a secondary failure (unsupported codec or unreachable secondary entry)
    and confirm only the inset shows `Second stream unavailable. Main stream
    continues.` The main stream must keep playing and remain retryable. Confirm
    no provider URL, token, path or mpv error text appears in the UI or logcat.
11. Note time to first frame, approximate memory and native-handle behavior over
    repeated open/close cycles, and any decoder fallback messages. Do not claim
    two concurrent 4K streams, transcoding/downscaling, or system PiP/background
    window support.

Expected: the inset is a non-focusable top-left overlay with no audio; the main
stream, its audio, focus, controls and double-Down recall are unaffected;
choosing, cancelling, closing, source changes, Home/resume and exit keep the two
players isolated; a secondary failure never leaks a URL or stops the main
stream; no secondary choice is persisted. Unexecuted; the latest build passed
173 pure JVM unit tests per variant, lint and a full assemble, but runtime/device
verification remains pending.

Result: `__________`

### T26 - `v2` side-by-side coexistence and preference isolation

Precondition: the stable `dev.kdmn.mpvdroid` app is installed with a saved test
URL (a fake token only), and the experimental `v2` APK is installed (the
recorded install/launch used the earlier 150-test artifact; the current 173-test
`v2` artifact is not installed).

1. Confirm both packages are present and distinct:
   ```bash
   adb shell pm list packages | grep 'dev.kdmn.mpvdroid'
   ```
   Expect both `package:dev.kdmn.mpvdroid` and
   `package:dev.kdmn.mpvdroid.v2`.
2. Launch the stable app and the v2 app separately:
   ```bash
   adb shell am start -n dev.kdmn.mpvdroid/.MainActivity
   adb shell am start -n dev.kdmn.mpvdroid.v2/dev.kdmn.mpvdroid.MainActivity
   ```
   Confirm the launcher labels are `mpv-droid` and `mpv-droid-v2` respectively,
   and that both show the same app UI.
3. Confirm v2 starts with its own empty URL field: it must not inherit or copy
   the stable app's saved URL or credentials. Enter a different fake-token URL
   in v2, force-stop both apps, then relaunch each and confirm each package kept
   only its own URL.
4. Confirm the stable package's identity did not change when v2 was installed:
   ```bash
   adb shell dumpsys package dev.kdmn.mpvdroid | grep -E 'firstInstallTime|lastUpdateTime|versionName'
   adb shell dumpsys package dev.kdmn.mpvdroid.v2 | grep -E 'firstInstallTime|lastUpdateTime|versionName'
   ```
   Expect stable version `0.1.0` with an unchanged `firstInstallTime` and v2
   version `0.1.0-v2`. Do not clear app data or uninstall either package just to
   test this.
5. Optional, on a debuggable build only: inspect each package's own preferences
   with `run-as` and confirm the files are separate. Do not copy real
   credentials into either app and do not attach preference dumps containing a
   real token.
6. Confirm updating or reinstalling one package leaves the other package and its
   data intact. This is an isolation check, not a playback or UI test.

Expected: both packages install and coexist, each has its own label, version,
preferences and saved URL, and the stable package is unchanged. The recorded
install/launch confirmed the two packages coexist and the stable package's
first-install time was unchanged; the preference-isolation steps above remain
unexecuted. No feature, playback or two-stream behavior is covered by this
check.

Result: `__________`

### T27 - Configurable double-Down stream swap

Precondition: a playlist with at least two working entries (A and B); use only
fake/test URLs, never real credentials.

1. Open **Settings > Playback behavior** and confirm **Double Down swaps main
   and second stream** is on by default. Load A as main, open B in the inset, and
   wait for both to play in bare playback. Double Down and confirm the main
   starts B, the inset loads A, the full channel list/browser is unchanged, the
   main remains the only audio and the inset is muted.
2. Double Down repeatedly. Confirm A and B exchange roles only after each pair
   is fully loaded, and the old main is not leaked into the main recall pair.
3. Turn the option off. Double Down with the inset open and confirm the previous
   last-two main-channel recall runs instead of a swap; no inset reload occurs.
   Turn it back on.
4. Close the inset and double Down in bare playback; confirm normal last-two
   recall still runs.
5. Open the inset and double Down while it is still loading. Confirm a brief
   "not ready to swap" message appears, the main channel does not change and the
   gesture does not fall back to recall. Repeat after forcing an inset failure;
   confirm no swap and no fallback.
6. After a completed or in-flight swap, change the source URL. Confirm the inset
   closes and a later double Down cannot use a stale identity. Repeat by manually
   choosing a main channel from the browser and by starting a manual secondary
   channel; confirm the pending swap is abandoned and no late callback revives
   it.
7. Force-stop and relaunch. Confirm no swap identity was persisted; only the
   behavior boolean survives, per package.

Expected: option on with a fully loaded inset swaps roles main-first; option off
keeps last-two recall even with an inset; no inset keeps recall; loading/failed
inset shows not-ready with no recall fallback; source changes and manual choices
cancel the transaction; only the boolean is persisted. Unexecuted; the pure
`StreamSwap` tests do not prove native event identity or device behavior.

Result: `__________`

## Tooling checks and reported build results

Fixture checks were run by the documentation worker. App results are reported
by the app worker and an independent builder rerun, not by this checklist.
None of these are runtime/device tests.

The latest build is the configurable double-Down stream-swap build (173 tests
per variant). The 150-test second-stream rows below are the previous build,
retained as history. Neither the latest stable artifact nor its latest `v2`
artifact was installed. The earlier 150-test `v2` build was installed fresh,
launched and previously reported working on a newer Chromecast; it predates this
feature and is not a runtime test of this code.

| Check | Result |
|---|---|
| App build, unit tests and lint (latest configurable double-Down stream-swap build) | Passed: `./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon`, `BUILD SUCCESSFUL` in 51s |
| App unit tests (latest, both variants) | Passed: 173 tests, 0 failed, 0 skipped, 18 suites per variant; pure JVM, not native/device tests |
| App lint (latest, both variants) | Passed: 0 issues (0 errors, 0 warnings) |
| App assemble (latest, both variants) | Passed: full stable and `v2` assemble produced the single-ABI artifacts below |
| Latest stable `armeabi-v7a` APK | 26,001,241 bytes; SHA-256 `c49c024d6af166eaeb69e122a6265a3a8773fd04b400ec327c9ce53482315094`; debug build; not installed; packaging checks not rerun |
| Latest `v2` `armeabi-v7a` APK | 26,003,417 bytes; SHA-256 `fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2`; package `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, debug signer; not installed |
| Previous 150-test stable and `v2` builds (historical) | Stable `armeabi-v7a` 25,918,293 bytes, SHA-256 `d33f682c6dd7bb2d4b1e0375e882a6dbde8fa5d5e79c5a97764681b86e89e6df`; `v2` 25,920,469 bytes, SHA-256 `1b5212a871397967dc96c24b862b8e860d73e654d55a583f00f3686674871508`; 150 tests per variant, lint 0 issues; `v2` installed fresh and launched, no feature test |
| `v2` banner script | `bash -n scripts/make_v2_banner.sh` passed; `bash scripts/make_v2_banner.sh --check` passed (matches committed PNG, no write); ShellCheck not run |
| `python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py` | Passed |
| `python3 scripts/test_fixture_server.py` | Passed: 11 tests (health, LF/CRLF playlists, empty/malformed/offline/404, media + HTTP Range, traversal rejection, stall delay, HEAD, index) |
| `bash -n scripts/generate_test_media.sh` | Passed |
| ShellCheck on the shell script | Not run: `shellcheck` is not installed |
| ffmpeg media generation | Not run: `ffmpeg` is not installed in this environment |
| Installed APK identity | The previous 115-test stable build's on-device base APK SHA-256 matched that build's `armeabi-v7a` artifact; the current 173-test stable and `v2` builds were not installed. The earlier 150-test `v2` artifact was installed fresh, and both `dev.kdmn.mpvdroid` and `dev.kdmn.mpvdroid.v2` were present; stable `firstInstallTime` was unchanged |
| Earlier builds | Historical: 136-test double-Down, 115-test four-fix, 110-test grouped/picture/version/stats, 61-test menu/diagnostics/seekbar and 42-test TV-controls builds remain recorded separately |
| APK packaging | Not rerun for the latest 173-test artifacts. The previous 150-test stable `armeabi-v7a` artifact passed `zipalign -c -P16 4` and `apksigner verify` (V2 debug signer); prior split build also passed three per-ABI splits with 10 `.so` each |
| Device identification | Chromecast `sabrina`, Android 14/API 34, `armeabi-v7a,armeabi` only, serial `192.168.64.47:45047` |
| Physical device / emulator | Partial: the previous 115-test stable `armeabi-v7a` APK was installed with `adb install -r` (`firstInstallTime` unchanged, data preserved) and launched to foreground; the earlier 150-test `v2` variant was then installed fresh and launched, and both packages coexisted. No playback/settings/seekbar/track/grouping/picture/version/exit/remote/two-stream test and no logs, screenshots or preference reads. The current 173-test stable and `v2` artifacts were not installed. Emulator not run: KVM inaccessible |

## Reporting failures

Include:

- device model, Android version, `ro.product.cpu.abilist`;
- APK/version and ABI;
- fixture URL/endpoint used (redact real tokens);
- whether generated media was available (`/health`);
- exact observed UI/player behavior and relevant log lines with secrets
  redacted;
- whether the failure reproduces after force-stop and relaunch.

Do not publish or commit logs containing tokens.