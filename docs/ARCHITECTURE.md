# Architecture

> Status: current source design. The latest incremental build (configurable
> menu, native diagnostics, focusable seekbar) reported `BUILD SUCCESSFUL` with
> 61 tests, 0 failed and clean lint; see [VERIFICATION.md](VERIFICATION.md).
> Those features are implemented and compiled but have **not** been run on a
> device. Earlier, a 42-test feature APK was installed and launched to the
> foreground on a 32-bit-only Chromecast, with no remote, overlay, track or
> playback behavior exercised. No build is evidence that any runtime control
> works.

## Shape

A single-screen Android TV app:

- Kotlin, plain Android SDK. No Compose, no web view, no service stack.
- One `Activity` owns the UI and libmpv lifecycle.
- A `SurfaceView` provides the video surface to libmpv.
- A `ListView` presents playlist/channel entries once mpv reports them.
- Shared preferences hold the single saved source URL. There is no database and
  no second credential store.

This is intentionally a thin wrapper. It does not implement a player UI beyond
what is needed for TV remote operation, error display and retry.

## Playback dependency

The only playback dependency is the third-party Maven AAR:

```
dev.jdtech.mpv:libmpv:1.1.0
```

Published/fetched from Maven Central. The AAR bundles:

- mpv 0.42.0
- FFmpeg 9.0.2 and the other native libraries listed in
  [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)

The app does **not** build mpv, FFmpeg, or any native code. There is no NDK
build, no native source patch, and no locally maintained mpv fork. Playback
behavior is whatever the published AAR provides.

The AAR supports `minSdk` 26 and was published for `compileSdk` 37. It contains
native libraries for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64` (checked in
the published 1.1.0 archive).

## Source model and persistence

The app stores one source URL string.

- It is saved (trimmed) in the app's private shared preferences using
  `SharedPreferences.commit()`, so the write completes before playback starts.
- The URL may include query tokens or credentials. Those tokens are **not
  encrypted at rest** by the app; Android private storage is the only
  protection assumed.
- The source manifest declares `android:allowBackup="false"`,
  `android:fullBackupContent="@xml/backup_rules"` and
  `android:dataExtractionRules="@xml/data_extraction_rules"`. Both XML rule
  sets exclude root, file, database, shared-preference and external domains
  from backup/transfer. The decoded APK was reported to contain those
  references and exclusion resources; the manifest settings alone are not a
  runtime backup test.
- The source sets mpv log messages off (`requestLogMessages("no")` and
  `msg-level=all=no`). A built-app logcat check is still required; libmpv
  1.1.0 can otherwise echo source URLs to logcat.

No claim is made that private preferences are a secure credential vault. A
user who needs strong secret protection should not store long-lived provider
tokens in this app.

## HTTPS and certificate trust

The app does not disable TLS verification. At mpv startup it:

1. obtains the platform default `TrustManagerFactory`;
2. collects the accepted X.509 issuers from its `X509TrustManager`;
3. writes them as a PEM bundle to the app-private file
   `files/mpv-system-ca.pem`;
4. sets mpv `tls-verify=yes` and, when the export succeeds,
   `tls-ca-file=<that file>`.

If the export fails, the code leaves `tls-verify=yes` in place and simply does
not set `tls-ca-file`. That is intended to fail closed rather than trust all
certificates, but it means HTTPS sources may fail until the export works. There
is no vendored CA bundle and no trust-all `TrustManager`.

This is source behavior only. It is **not verified** that libmpv/FFmpeg honors
the option for every source, that all required public or private CAs are
exported, that user-installed CAs are included, or that HTTPS playback works on
a device. The system-CA bundle is refreshed on the next app process start.

## Load and playlist flow

1. The user enters or selects a URL and confirms play.
2. The app saves the validated URL string (subject to the persistence rules
   above).
3. The app initializes libmpv, attaches the `SurfaceView` surface, and calls
   mpv's native `loadfile` command with `replace`.
4. mpv/FFmpeg decides how to open the URL. This includes direct HLS. The app
   does not decide based on a `.m3u8` suffix whether something is HLS; it does
   not claim that filenames are a reliable classification. One direct stream is
   opened per mpv load; mpv's own HLS/demuxer behavior handles the stream.
5. If mpv loaded a playlist, the app reads mpv's native playlist state
   (`playlist`, `playlist-pos`, `playlist-count`, or the equivalent public
   libmpv properties available in 1.1.0) and presents those entries as
   channels. Selection asks mpv to change playlist position.
6. End-of-file and error events drive the error/retry state. Retry reissues the
   load rather than reparsing anything in Kotlin.

### Playback control details

- `keep-open=always` is set. The app never auto-advances the playlist: EOF
  pauses on the last frame, and failures stop playback so the user explicitly
  retries or selects another channel. This avoids silent skipping or a
  retry/skip loop through a broken playlist.
- A 30-second load watchdog arms on each load/selection. If no file-loaded
  event arrives, it reports a loading failure through the same error/retry UI.
- Playlist labels are cached in `MpvController` and rebuilt only when
  `playlist-count` changes or a load invalidates the cache. The first build
  reads `playlist/<index>/title` and `playlist/<index>/filename` for every
  entry over JNI on the main thread. A very large playlist can therefore stall
  first display; this is a known source-level limitation, not a measured
  device result.

### Native player overlay and track menus

The player UI is implemented in the app, not in mpv. mpv and the published AAR
remain unmodified, and no mpv-osc-modern code, asset, font or Lua script is
imported. The overlay is only visually inspired by mpv-osc-modern. The existing
mpv options that keep configuration and scripts out of playback stay in force:
`config=no`, `load-scripts=no` and `osc=no`.

Key handling while the player screen is shown is implemented in
`MainActivity.dispatchKeyEvent` with a `CenterPressTracker`:

- **Short OK (release):** toggle pause/play. Firing on release means a long
  press does not also toggle pause. When the transport is visible, short OK
  activates the focused transport button instead.
- **Long OK:** open the native Playback menu with Audio, Subtitles, Video and
  Channels entries. It does not pause playback, and the long-press timer is
  guarded so it cannot repeat into repeated menu opens or pause toggles.
- **Up:** show the bottom transport: play/pause, time display, -10 s / +10 s,
  Tracks and Channels.
- **Down:** hide the transport when it is visible. Down is not consumed while
  the menu is open, because that menu needs vertical D-pad navigation.
- **Back:** close one layer at a time. A track category returns to the menu
  root; the root menu closes next; then the transport hides; only then does the
  existing player -> channel list (or URL) -> URL -> exit flow apply.

The menu is stream-scoped. Audio, Subtitle and Video categories list Off, Auto
and the tracks mpv actually reports, mark the current value, and show a
`No tracks reported by this stream` row when a category is empty. The choice is
read from mpv when the menu opens and is not persisted across a channel change,
a new load or process restart. Switching a stream or reloading closes any open
player controls.

Timeline seeking is conditional. If mpv reports the stream as unseekable or
gives no known duration, the -10 s/+10 s controls are disabled and seekbar key
seeks are no-ops; the seekbar stays visible and focusable. Unknown duration is
not treated as proof that the stream is live, and the app does not assume every
such stream is a live broadcast. The transport has no timed auto-hide; it is
dismissed with Down from a focused transport button or with Back. Down from the
focused timeline is the exception: it moves focus to the play/pause row.

Focus and Back are part of the same implementation: the track menu and transport
keep focus visible and reachable, Back closes one layer at a time, and the
existing list/URL Back path applies only after all overlays are closed. This
behavior is implemented in source but has not been verified at runtime.

### Configurable playback-menu visibility (implemented; not runtime verified)

The app uses a user-selectable subset of playback-menu entries. This is included
in the final 61-test build; it is implemented and compiled, but not runtime
verified.

- `core/ContextMenuFeatures.kt` defines `ContextMenuFeature` with the stable
  persisted ids `audio`, `subtitles`, `video`, `channels`,
  `stream_information` and `statistics`. Enum order is the menu display order.
  Ids must never be renamed: a rename would make a previously hidden entry
  visible again on upgrade. Unknown persisted ids are ignored, so a downgrade or
  corrupt value cannot crash the menu.
- `MenuSettingsStore` writes one boolean per feature to a dedicated
  `mpv_droid_menu` preference file, using `commit()` so the toggle survives an
  immediate process kill. A missing value means visible, which keeps older
  installs and first runs sensible. The saved stream URL lives in a different
  preference file and is never read or copied here.
- Settings itself is not a `ContextMenuFeature`; it is always present and is
  appended last in the menu. Hiding every selectable entry therefore still
  leaves a Settings row, so the user can restore them. The entry points are the
  URL screen (before any stream), a row in the playback menu, and a Settings
  button on the transport. `SettingsReturn` records which of those opened the
  panel so Back can restore the same layer.
- Back order across the new layers is Settings, then Diagnostics, then the
  existing context-menu category/root and transport handling, and only then the
  player -> channel list (or URL) -> URL -> exit flow.

### Native stream information and statistics (implemented; not runtime verified)

`core/PlaybackDiagnostics.kt` is a pure JVM reader over an interface
(`DiagnosticPropertySource`) that `MpvController` implements with the prebuilt
`MPVLib` getters. `MpvController.readDiagnostics()` reads on demand only; it
starts no observation and holds no subscription. The UI calls it while the
Stream information or Statistics window is visible.

Privacy and safety invariants are part of the implementation:

- Only a fixed whitelist of scalar property names is requested: current video
  and audio codec paths, `width`, `height`, `video-params/pixelformat`,
  `container-fps`, `estimated-vf-fps`, `hwdec-current`,
  `audio-params/samplerate`, `audio-params/channel-count`, `avsync`,
  `total-avsync-change`, decoder/frame drop and mistimed-frame counters,
  `demuxer-cache-duration`, `cache-speed`, and video/audio bitrates.
- No source URL, path, filename, media title, arbitrary metadata, tag, log or
  header is requested, so none can be displayed. Text is rejected outright,
  not partially echoed, if it is longer than 40 characters or contains
  characters outside a small codec/driver token set.
- Numeric values must be finite and within fixed bounds; counters must be exact
  non-negative integers. Invalid, missing or out-of-range values are omitted
  rather than shown as zero or guessed.
- The windows are scalar only. CPU/GPU utilisation, temperature and similar
  system statistics are not exposed by the published libmpv AAR, so there are
  no such rows instead of fabricated data. Missing properties are omitted, not
  shown as zero.
- Stream information is a one-shot snapshot. Statistics uses a periodic ticker,
  skips property reads while playback is paused but stays armed to resume, and
  its callback is removed when the window closes or the activity is destroyed.
  `onStop` stops both the transport and diagnostics tickers and cancels a
  pending long-press; `onResume` restarts only the tickers whose layer is
  actually visible. Panels themselves are kept across a lifecycle stop. This
  cancellation/restore logic is implemented; it still needs runtime
  verification.
- `PlaybackDiagnosticsTest` (13 tests) exercises the whitelist, omission of
  missing/invalid values and rejection of unsafe text, and is part of the
  61-test build.

### Transport polish (implemented; not runtime verified)

The second-pass transport replaces the read-only progress bar with a focusable
`SeekBar` and adds a Settings button plus local vector icons for play/pause,
-10 s, +10 s, Tracks, Channels and Settings. The visual direction is inspired by
mpv-osc-modern, but no mpv-osc-modern Lua, font, image or other asset is
imported; the icons are app vector drawables and add no dependency.

- Seekbar: progress is a fraction of the known duration over a 0-1000 range.
  The touch path converts the target back to seconds and calls
  `seekRelative(delta)` on release. When the seekbar is focused, the activity
  intercepts D-pad Left/Right and seeks a fixed 10 seconds rather than the
  SeekBar's larger default key step. The -10 s/+10 s buttons are disabled when
  mpv reports the stream unseekable or gives no positive known duration. The
  seekbar itself stays visible and focusable but its seeks are no-ops in that
  state, so the timeline is not hidden.
- Focus: the seekbar is focusable, has its own focused-state background, and
  points `nextFocusDown` at play/pause. Every transport button points
  `nextFocusUp` at the seekbar. Down from the focused timeline therefore moves
  to the play/pause button row, while Down from a focused transport button
  hides the transport; Up returns to the timeline. This is the documented
  exception to "Down hides the transport". Horizontal focus between the first
  and last buttons wraps, so D-pad focus is not trapped at an edge. Short OK
  still activates only the focused transport button.
- Labels: each icon button also carries a text label and a content description
  for the seek position/actions, so large-screen legibility and remote-only
  operation do not depend on the icon alone. All of this is implemented but has
  not been verified on a TV or with TalkBack.

### Lifecycle, focus and error handling

- `onStop` keeps the Settings, diagnostics, context-menu and transport panels in
  place, but stops their timers, cancels any pending center-press timing, and
  pauses playback so audio does not continue off-screen. `onResume` restores
  focus to the topmost visible layer and restarts only the tickers that layer
  needs.
- Focus priority is explicit: player loading/error, then Settings, diagnostics,
  context menu, transport, and finally the underlying URL/list/player screen.
  Hidden views are never focused.
- A terminal mpv event that arrives while the player is not the visible screen is
  recorded as pending instead of being shown on the hidden player or stealing
  focus. On the URL screen it appears as the URL error message; on other screens
  a short Toast announces it; the full error/ended state is applied only when
  the player screen becomes visible again.
- If a Settings toggle cannot be written, the row reverts to its previous value
  and a short Toast reports the failed save, rather than leaving the UI showing a
  preference that was not stored.

This logic is compiled into the final build but has not been verified at
runtime.

### Playlist grouping limitation

Channel groups are not supported, and this is a deliberate result of checking
the bundled mpv rather than an overlooked feature:

- mpv 0.42's `demux_playlist.c` reads only the `EXTINF` title for each entry.
  It discards `group-title`/`tvg-*` attributes and `#EXTGRP`, and mpv exposes no
  group name through its `playlist*` properties.
- The app therefore renders a flat channel list from mpv's playlist entries.
  It does not add a group column, group navigation or group filtering.
- No custom M3U/M3U8 parser was added to recover grouping. Adding one would
  duplicate mpv's playlist semantics, which this project explicitly avoids.

To display groups, a future change would need an external metadata source or a
parser with its own tests; neither exists in this tree.

### No production playlist parser

There is deliberately no custom M3U/M3U8 parser in production code:

- mpv performs playlist loading, relative URL resolution, EXTINF handling and
  HLS demuxing.
- The app may display metadata that mpv reports, but it must not parse playlist
  files itself.
- The local fixture server and its tests are test infrastructure only. Their
  small synthetic playlists must not be copied into the app as a parser.

This keeps behavior consistent with mpv and avoids a second, divergent
implementation of playlist semantics.

## ABI and packaging

The build emits one APK per ABI from the AAR's native libraries:

- `arm64-v8a`
- `armeabi-v7a`
- `x86_64` (emulator use)

`x86` is not packaged. There is no universal APK. The independently built
split APKs each contained 10 `.so` files for exactly one ABI. Splitting does
not prove that every device should receive every ABI; installation still
depends on the device's supported ABI list.

Do not assume a physical Chromecast or other Android TV device is arm64 just
because its CPU supports 64-bit. A 64-bit-capable SoC can run a 32-bit Android
userspace. Query the device before choosing an APK/ABI:

```bash
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abilist
adb shell getprop ro.build.version.sdk
```

The identified Chromecast (`sabrina`, Android 14/API 34) reports only
`armeabi-v7a,armeabi`, so `app-armeabi-v7a-debug.apk` is its installable
artifact. The feature APK was installed and launched to the foreground there;
no remote, overlay, track or playback control was exercised. A mismatched APK
may be rejected by Android with `INSTALL_FAILED_NO_MATCHING_ABIS`; do not
assume a fallback.

Re-check a split with `unzip -l ... | grep 'lib/'` if you rebuild from a
different tree; see [VERIFICATION.md](VERIFICATION.md).

## TV and remote expectations

The app is designed for a D-pad, not touch:

- Focus is visible on the URL field, list, play/retry controls, transport and
  track menus.
- On the list screen, up/down moves through channels and center selects. In the
  player, Up/Down show and hide the transport overlay, short OK toggles pause,
  and long OK opens the track menu as described above.
- Back closes the topmost overlay or menu first, then follows the existing
  path: player -> channel list when channels exist (otherwise URL), list ->
  URL, URL -> exit.
- An error state exposes a focusable retry action, and a stream with no
  selectable tracks shows a clear state rather than a broken menu.

The source registers an `OnBackInvokedCallback` on API 33+ (targetSdk 37) and
keeps `onBackPressed` for older APIs; both call the same handler. This
registration path has **not** been runtime tested. Remote focus, overlay and
menu navigation, long-press timing, Back layering, track switching and retry
focus must be exercised with `adb shell input keyevent ...` and with the actual
remote/Chromecast after the app is built. See [TESTING.md](TESTING.md).

## Failure modes

libmpv and the network can fail in ways the wrapper cannot prevent:

- invalid or malformed playlists
- HTTP 404/5xx responses
- connection refused or offline endpoints
- stalled responses and network timeouts
- unsupported codecs or HLS variants
- HTTPS certificate verification failure, including when the platform CA export
  cannot be written
- device ABI mismatch (native library will not load)

The wrapper should surface a concise error and a retry path without crashing or
logging the source URL. Whether a specific error produces a usable message
depends on the AAR's callbacks and remains to be verified.