# Testing and manual checklist

> **Build verification passed; manual/runtime checks remain unexecuted.** An
> independent builder rerun reported a successful debug build, 24 passing unit
> tests and clean lint; see [VERIFICATION.md](VERIFICATION.md). No
> physical-device or emulator run has been performed. Leave the manual result
> fields blank until a check is actually executed. Do not record fixture-server
> results as Android tests.

The user-facing behaviors that must be checked are:

1. URL persistence across process death/restart, including a URL with a token.
2. Native playlist/channel handling for M3U and HLS, with relative references.
3. TV remote focus, D-pad navigation, Back, and retry.
4. Representative playback and error/retry against local fixtures.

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

### Make localhost reachable from the Android device

```bash
adb reverse --list
adb reverse tcp:8765 tcp:8765
```

Use `http://127.0.0.1:8765/...` in the app. The generated HLS playlist uses
relative segment names, so the same origin/port serves the segments. If you
serve on a different host/port, generate and use the matching URLs; do not
assume the fixture server's defaults.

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

## Prerequisites for the app checks

Use the values from the current checkout; confirm them against the APK recorded
in [VERIFICATION.md](VERIFICATION.md):

```bash
# Values from the checkout at the time of writing; confirm if the build changes.
PKG='dev.kdmn.mpvdroid'
APK='app/build/outputs/apk/debug/app-debug.apk'

adb devices -l
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abilist
adb shell getprop ro.build.version.sdk
adb install -r "$APK"
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1
```

Do not assume the device is `arm64-v8a`. If the device reports only
`armeabi-v7a`, verify that the 32-bit native libraries are installed. The build
should package both ARM ABIs; see [BUILD.md](BUILD.md) and
[ARCHITECTURE.md](ARCHITECTURE.md).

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
   adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1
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

Expected: mpv performs playlist loading, relative URL resolution, EXTINF and
HLS handling. The app must not parse M3U itself. A channel count/list mismatch
is a real failure, not something to paper over with a parser.

Result: `__________`

### T3 - Direct HLS

Steps:

1. Open `http://127.0.0.1:8765/media/index.m3u8` directly.
2. Confirm one stream plays and basic controls still work.
3. Optionally seek and confirm playback continues.

Expected: mpv/FFmpeg detects and plays the stream. The app should not decide
that something is HLS merely from a `.m3u8` filename, and this test is one
direct stream per mpv load. If media generation was skipped, mark this
`Blocked`, not `Pass`.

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
4. Press Back during playback; confirm the expected return behavior.
5. Press Back from the list screen; confirm the expected screen/exit behavior.
6. Trigger an error (see T6), focus the retry control, press center, and confirm
   retry is actually invoked.

Expected: D-pad navigation works, Back is handled without crashing, retry is
focusable and actionable. The source registers an API 33+ `OnBackInvokedCallback`
(targetSdk 37) with a legacy `onBackPressed` fallback, but this has not been
runtime tested. Verify the actual Back path on the device; a keyboard or
emulator D-pad is not a substitute for the final TV remote check.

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

```bash
adb shell getprop ro.product.cpu.abilist
adb shell dumpsys package "$PKG" | grep -i primaryCpuAbi
unzip -l "$APK" | grep 'lib/'
```

Expected: the APK contains both ARM ABIs, and the installed package's primary
ABI is in the device's supported list. The current build configuration also
lists x86 and x86_64, which is allowed; the ARM libraries are the requirement.
A 64-bit-capable Chromecast that runs a 32-bit OS must still get an installable
32-bit library.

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

An x86_64 emulator image is potentially usable because the AAR packages x86_64
libraries. It has **not** been tested here. Hardware acceleration is currently
blocked because `/dev/kvm` is not readable/writable by the current user (the
user is not in the `kvm` group). Do not use `sudo` to fix this without explicit
approval. If the emulator cannot start, record `Blocked: KVM permissions`.

Result: `__________`

## Tooling checks and reported build results

Fixture checks were run by the documentation worker. App results are reported
by the app worker and an independent builder rerun, not by this checklist.
None of these are runtime/device tests.

| Check | Result |
|---|---|
| `python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py` | Passed |
| `python3 scripts/test_fixture_server.py` | Passed: 11 tests (health, LF/CRLF playlists, empty/malformed/offline/404, media + HTTP Range, traversal rejection, stall delay, HEAD, index) |
| `bash -n scripts/generate_test_media.sh` | Passed |
| ShellCheck on the shell script | Not run: `shellcheck` is not installed |
| ffmpeg media generation | Not run: `ffmpeg` is not installed in this environment |
| App build | Passed: independent rerun, `BUILD SUCCESSFUL`; see [VERIFICATION.md](VERIFICATION.md) |
| App unit tests | Passed: 24 tests, 0 failed on the independent rerun |
| App lint | Passed: 0 errors, 0 warnings on the independent rerun |
| APK packaging | Passed: all four ABIs, 10 `.so` per ABI, `zipalign -c -P16` |
| Physical device / emulator | Not run: no adb device; KVM inaccessible |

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