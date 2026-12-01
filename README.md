# mpv-droid

A deliberately small Android TV wrapper around
[libmpv](https://github.com/jarnedemeulemeester/libmpv-android). The app takes
one source URL, plays it with libmpv, and leaves playlist/HLS handling to mpv
and FFmpeg.

> **Status: latest build passed and installed; features still runtime unverified.**
> The final playback-menu/diagnostics/seekbar build of debug assembly, unit tests
> and lint reported `BUILD SUCCESSFUL` (61 tests passed, 0 failed, lint clean) on
> 2026-12-01; see [docs/VERIFICATION.md](docs/VERIFICATION.md). The debug build
> emits one APK per ABI instead of a universal APK. The final `armeabi-v7a`
> artifact is 25,859,053 bytes with SHA-256
> `430350FB1FBC23C343C9A7F18110414D56E343C11EC99E05B8481FDFED82F07C`.
> That artifact was installed with `adb install -r` and launched to the
> foreground on the 32-bit-only Chromecast (`sabrina`, Android 14/API 34,
> `armeabi-v7a`), with data preserved. **No playback, menu, settings, seekbar,
> track or remote behavior was tested**, and no logs, screenshots or preference
> files were read. There is no recorded emulator run, so nothing here is a
> runtime or distribution claim for any feature. See
> [docs/TESTING.md](docs/TESTING.md) for the checks still to run.

## Scope

- Native Kotlin `Activity` using a `SurfaceView` for video and a `ListView` for
  channels reported by mpv, plus shared preferences for the saved URL.
- One saved URL field. No account system, database, EPG, recording, or custom
  playlist parser.
- libmpv from the third-party Maven AAR `dev.jdtech.mpv:libmpv:1.1.0`, which
  bundles mpv 0.42.0 and FFmpeg. No NDK build and no mpv source modifications.
- Direct HLS is handled by mpv/FFmpeg. A URL is not classified by its filename;
  one direct stream is opened per mpv load. Playlist/channel state is read from
  mpv's `playlist`-related properties after mpv has loaded the URL.
- Channel grouping is **not supported**. The channel list is flat. This was
  checked against the bundled mpv 0.42: its playlist loader
  (`demux_playlist.c`) keeps only the `EXTINF` title and discards
  `group-title`/`tvg-*` attributes and `#EXTGRP`, and the `playlist*`
  properties expose no group name. No custom M3U/M3U8 parser was added to
  recover grouping.

## Playback behavior in source

- mpv uses `keep-open=always`. The app never auto-advances a playlist; EOF
  pauses on the last frame and errors stop playback so the user can retry or
  pick another channel.
- A 30-second load watchdog reports a load failure if no file-loaded event
  arrives, reusing the normal error/retry UI.
- Playlist labels are cached and rebuilt only when the entry count changes. The
  first build queries each entry's title and filename over JNI on the main
  thread, so a very large playlist can stall the UI on first display. This is a
  known source-level limitation, not a measured device result.
- HTTPS verification stays enabled. If exporting the platform CA bundle fails,
  mpv gets `tls-verify=yes` without `tls-ca-file`, so the app fails closed.
- The saved URL is written with `SharedPreferences.commit()` so the write
  completes before playback starts.
- API 33+ Back uses `OnBackInvokedCallback`; older APIs use `onBackPressed`.
  Both call the same handler.

## TV playback controls (implemented; not runtime tested)

The player controls are app-side UI only: the published libmpv AAR, mpv itself
and mpv's configuration stay unchanged. The app continues to set `config=no`,
`load-scripts=no` and `osc=no`, so no mpv Lua script or OSC asset is loaded. The
overlay's visual design is inspired by mpv-osc-modern, but no mpv-osc-modern
code, font, image or Lua file is imported.

- In normal playback a short OK press toggles pause/play on key release, so a
  long press does not also toggle pause. When the transport is visible, short OK
  activates the focused transport button instead.
- A long OK press opens the native Playback menu with Audio, Subtitles, Video,
  Channels, Stream information and Statistics entries (filtered by the
  visibility settings), plus Settings. It does not pause playback and does not
  repeat.
- Up shows the bottom transport: play/pause, time display, -10 s / +10 s,
  Tracks, Channels and Settings.
- Down is context-sensitive, not a single global hide. From the focused
  timeline it moves focus to the play/pause button row; from a focused
  transport button it hides the transport. Up from any transport button returns
  to the timeline. This button-row exception is part of the remote contract.
- Down must not be consumed inside the menu: vertical D-pad movement there
  navigates the list.
- Back moves one layer at a time: a track category returns to the menu root,
  then closes the menu, then hides the transport. With nothing open it keeps the
  existing flow: player -> channel list when channels exist (otherwise URL),
  list -> URL, URL -> exit.
- Track categories list Off, Auto and the tracks mpv actually reports, mark the
  current value, and show `No tracks reported by this stream` when a category is
  empty. The choice is per stream and is not persisted.
- Timeline seeking is disabled when mpv reports an unseekable stream or no
  known duration: the -10 s/+10 s buttons are disabled and seekbar key seeks are
  no-ops. The seekbar stays visible and focusable. Unknown duration does not by
  itself mean the stream is live, so the UI does not label such streams as live
  broadcasts.
- The transport has no timed auto-hide; it is dismissed with Down from a
  focused transport button or with Back.

These are source behavior descriptions, not evidence that any control works on
a device. The focused runtime checks remain in
[docs/TESTING.md](docs/TESTING.md).

## Configurable menu, diagnostics and transport (implemented; not runtime tested)

This section covers the second UI pass included in the final 61-test build. It
is implemented in source and compiled and the APK was installed and launched,
but no menu or control interaction has been exercised on a device or remote, so
none of the feature behavior here is a runtime claim.

- **Configurable playback menu.** Audio, Subtitles, Video, Channels, Stream
  information and Statistics can each be hidden from the playback menu. Each
  choice is one boolean in the app-private preference file `mpv_droid_menu`
  under a `visible_<stable-id>` key; a missing value means visible, and writes
  use `commit()` so a toggle survives an immediate process kill. Stable ids are
  `audio`, `subtitles`, `video`, `channels`, `stream_information` and
  `statistics`; renaming one would make a hidden entry visible again on upgrade.
  The Settings entry is always shown, so hiding every item still leaves a way
  to restore them.
- **Settings is always reachable.** It opens from the URL screen before any
  stream is loaded, from the playback menu, and from a Settings button on the
  transport overlay. Back closes Settings and returns to where it was opened.
- **Native Stream information / Statistics.** These are app-side windows, not
  an mpv OSD or Lua script. They read a fixed whitelist of scalar mpv
  properties: codecs, resolution, pixel format, frame rates, `hwdec-current`,
  sample rate/channel count, and live counters such as A/V sync, frame drops,
  cache duration/speed and bitrates. Stream information is a one-shot snapshot;
  Statistics refreshes on a ticker while its window is open. Values are omitted
  when missing, invalid or out of range instead of being guessed. They
  deliberately do **not** show source URLs, paths, filenames, raw metadata,
  tags or logs. CPU/GPU
  utilisation, temperature and similar system statistics are **unavailable**:
  the published libmpv AAR does not expose them, so there are no such rows.
- **Transport polish.** Transport buttons gain vector icons plus text labels,
  and the progress indicator becomes a focusable `SeekBar`. A focused seekbar
  treats D-pad Left/Right as fixed -10 s/+10 s seeks; touch seeking maps the
  drag position to the duration. Down from the focused timeline moves focus to
  the play/pause button row; Down from a focused transport button hides the
  transport, and Up from any button returns to the timeline. Focus is not
  trapped at either end of the button row.
  The visual direction is inspired by mpv-osc-modern, but no mpv-osc-modern
  code, Lua script, font or image is imported. mpv itself is unchanged and
  still runs with `config=no`, `load-scripts=no` and `osc=no`; the new icons are
  local app vector drawables and add no new dependency.
- **Lifecycle and focus.** Panels survive a lifecycle stop with their timers
  paused, and resume restores focus to the topmost visible layer and restarts
  only the visible tickers. An mpv failure that arrives while the player is
  hidden is kept pending and shown on the current screen instead of the hidden
  player. A Settings write that fails reverts the toggle and shows a Toast.

The final build's 61 JVM unit tests include 13 for the diagnostics reader and
6 for the settings enum/stable ids, in addition to the earlier 42. Manual
runtime checks for all of the above remain unexecuted; see
[docs/TESTING.md](docs/TESTING.md).

## Android configuration

| Item | Value | Notes |
|---|---|---|
| `minSdk` | 26 | Matches libmpv 1.1.0's published minimum |
| `compileSdk` / `targetSdk` | **37** | Both are 37 in `app/build.gradle.kts` |
| `buildToolsVersion` | 37.0.0 | Pinned in the current build file |
| Android Gradle Plugin | 9.5.3 | Release notes checked 2026-12-01 |
| Gradle | 9.9.3 | Current release, wrapper checksum pinned |
| JDK | 21 | Above AGP 9.5's documented minimum/default of 17; build passed |
| libmpv | `dev.jdtech.mpv:libmpv:1.1.0` | AAR; bundled mpv 0.42.0 |
| APK ABI splits | `arm64-v8a`, `armeabi-v7a`, `x86_64` | One APK per ABI, no universal APK |

These are the current build-file values and the configuration that produced the
recorded debug build. See [docs/BUILD.md](docs/BUILD.md) and
[docs/VERIFICATION.md](docs/VERIFICATION.md).

## Security and privacy summary

- The source URL can contain access tokens. It is stored in private app shared
  preferences; the preferences are **not encrypted**.
- The source manifest declares `allowBackup="false"`, with
  `fullBackupContent="@xml/backup_rules"` and
  `dataExtractionRules="@xml/data_extraction_rules"`. Both rule files exclude
  all backup and transfer domains. The decoded APK was reported to retain these
  references and exclusions; runtime backup behavior is still untested.
- The source configures HTTPS trust by exporting the platform `TrustManager`
  accepted CAs to an app-private PEM and setting mpv
  `tls-verify=yes`/`tls-ca-file`. There is no trust-all fallback. HTTPS
  behavior and CA coverage are **not runtime verified**.
- The source disables mpv log messages (`requestLogMessages("no")` and
  `msg-level=all=no`); a built-app logcat check is still required.
- Do not use real credentials against the local fixtures. The fixtures contain
  no real provider URL or secret.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the expected data and
playback flow.

## Local fixtures

The fixture server is local-only and Python-standard-library-only. The Python
tests and the server do **not** require ffmpeg; ffmpeg is only used to generate
optional HLS/MP4 playback media. Without generated media, the empty, malformed,
offline, 404 and stalled fixtures still work; media-dependent playback is
blocked, not failed. Fixtures are test data, not production code.

```bash
# 1. Sanity-check the fixture tooling.
python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py
python3 scripts/test_fixture_server.py

# 2. Optional, only if ffmpeg is installed: generate HLS + MP4 media.
#    The server starts without this; media-dependent playback then reports 404.
if command -v ffmpeg >/dev/null 2>&1; then
  scripts/generate_test_media.sh --out /tmp/mpv-droid-fixtures/media
else
  echo "ffmpeg not installed; media-dependent playback remains blocked"
fi

# 3. Serve fixtures on localhost (works with or without step 2).
python3 scripts/fixture_server.py --media-dir /tmp/mpv-droid-fixtures/media

# 4. On a connected Android device, make the host port reachable:
adb reverse tcp:8765 tcp:8765
```

Then use `http://127.0.0.1:8765/playlists/relative.m3u` (playlist) or
`http://127.0.0.1:8765/media/index.m3u8` (direct HLS) in the app. Full manual
checks, including URL persistence, remote-control behavior, error/retry, and
empty playlists, are in [docs/TESTING.md](docs/TESTING.md).

## Testing on a Linux host

Each per-ABI APK is an Android package: the host's desktop `mpv` cannot execute
it, and `assembleDebug` does not produce a Linux executable.

The debug build emits **one APK per ABI** (there is no universal
`app-debug.apk`): `app-arm64-v8a-debug.apk`, `app-armeabi-v7a-debug.apk` and
`app-x86_64-debug.apk` under `app/build/outputs/apk/debug/`. Select by the
device's supported ABI list, not the host CPU:

```bash
adb shell getprop ro.product.cpu.abilist
# armeabi-v7a,armeabi                  -> app-armeabi-v7a-debug.apk
# arm64-v8a,armeabi-v7a,...             -> app-arm64-v8a-debug.apk
# x86_64,...                            -> app-x86_64-debug.apk
```

The identified Chromecast (`sabrina`, Android 14/API 34) reports only
`armeabi-v7a,armeabi`, so its installable artifact is
`app-armeabi-v7a-debug.apk`. The earlier 42-test version of that artifact was
installed and launched to the foreground there; the latest build has not been
installed. No remote or player-control test has been run. Installing the wrong
APK is not gracefully handled by Android: it can fail with
`INSTALL_FAILED_NO_MATCHING_ABIS`.

Convenience copies in the repository root use unambiguous names:
`mpv-droid-armeabi-v7a-debug.apk` and `mpv-droid-arm64-v8a-debug.apk`. They are
from an earlier split build, not the latest incremental build, and were not
overwritten. Use the files under `app/build/outputs/apk/debug/` for the latest
build. The older `mpv-droid-debug.apk` in the root is the
**historical universal** all-four-ABI build (110.6 MiB); it is obsolete and must
not be shipped as a current artifact.

Choose one path:

| Path | What it exercises | Limits |
|---|---|---|
| Host-only checks | compilation, JVM unit tests, lint, APK packaging, Python fixtures | no Android runtime, UI, or `libmpv` playback |
| Android TV emulator on Linux | APK install/launch and UI on an x86_64 Android TV image | no real TV/Chromecast codecs, HDR, tuner, or remote |
| `adb`-connected TV/box | the actual behavior of that device | only that device class |

Host checks use the user-local toolchain in [docs/BUILD.md](docs/BUILD.md)
(JDK 21, `compileSdk`/`targetSdk` 37, build-tools 37.0.0, Gradle 9.9.3 wrapper):

```bash
# If this machine's helper exists; otherwise export JAVA_HOME and ANDROID_HOME
# as described in docs/BUILD.md.
source "$HOME/.local/opt/android-toolchain/env.sh"

"$JAVA_HOME/bin/java" -version          # expect JDK 21
./gradlew --version                     # expect the 9.9.3 wrapper
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon

python3 scripts/test_fixture_server.py  # 11 fixture tests
bash -n scripts/generate_test_media.sh

if command -v shellcheck >/dev/null 2>&1; then
  shellcheck scripts/generate_test_media.sh
else
  echo "ShellCheck not installed; bash -n is the available check"
fi
```

The JVM unit tests cover the pure helpers (`CaPem`, `ChannelLabels`,
`UrlValidator`, the `PlaybackControls` models for center-press timing, track
lists and time formatting, plus `ContextMenuFeatures` and
`PlaybackDiagnostics`); they do **not** load the Android `libmpv` library,
exercise the UI, or prove long-press, focus, diagnostics or track behavior on a
device. The latest build ran 61 tests (0 failed). The fixture tests and server
do not require ffmpeg.

The emulator path requires KVM and an actually listed Android TV x86_64 system
image; do not assume an API 37 TV image exists. This environment has no emulator
or device attached and its KVM is not usable by the current user, so the
emulator/`adb` steps in
[docs/TESTING.md](docs/TESTING.md#linux-test-paths-and-host-checks) are
instructions, not executed results. An emulator run would not establish
Chromecast/TV hardware codec, HDR, or performance compatibility.

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) - components, playback flow,
  storage, ABI and TV behavior expectations.
- [docs/BUILD.md](docs/BUILD.md) - reproducible user-local Linux toolchain and
  build commands, license acceptance, KVM note.
- [docs/VERIFICATION.md](docs/VERIFICATION.md) - recorded build/unit/lint
  results, APK identity, fixture checks, and the runtime items still unverified.
- [docs/TESTING.md](docs/TESTING.md) - manual test checklist and fixture
  endpoint reference. All manual checks remain unexecuted.
- [docs/LICENSING.md](docs/LICENSING.md) - GPL distribution risks and practical
  obligations.
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) - dependency sources,
  versions and licenses; not a compliance guarantee.

## License and repository status

The app source license has not been selected in this checkout. The project
repository is private (<https://github.com/kdmn2/mpv-droid>) and this tree is
pushed to its `main` branch. That is acceptable for private use, but it does not
authorize public redistribution or support a GPL-compliance claim.

The libmpv AAR is effectively **GPL-3.0-or-later** when distributed, because of
its bundled FFmpeg/GPL components. Do not distribute binaries or claim
compliance until the app license, complete corresponding source and notices are
settled. This is a practical warning, not legal advice. See
[docs/LICENSING.md](docs/LICENSING.md).