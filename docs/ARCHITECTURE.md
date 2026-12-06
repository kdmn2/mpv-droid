# Architecture

> Status: implemented and built; latest artifacts not installed; runtime
> unverified. The latest configurable double-Down stream-swap build reported
> `BUILD SUCCESSFUL` in 51s with 173 tests per variant, 0 failed, 0 skipped and
> lint 0 issues; see [VERIFICATION.md](VERIFICATION.md). The latest stable and
> `v2` `armeabi-v7a` artifacts were **not** installed. The previous 115-test
> four-fix stable build remains the last installed stable artifact: it was
> installed with `adb install -r` (data preserved) and launched to the foreground
> on the identified Chromecast, with the installed base APK hash matching the
> built artifact. The earlier 150-test `v2` artifact was installed fresh and
> launched, and was user-reported working on a newer Chromecast, but it predates
> the swap feature and does not verify this code. None of the behavior described
> here is a runtime claim.

## Shape

A single-screen Android TV app:

- Kotlin, plain Android SDK. No Compose, no web view, no service stack.
- One `Activity` owns the UI and libmpv lifecycle. It normally drives one main
  `MpvController`; the experimental second stream lazily adds one secondary
  instance that is released after the main one.
- A `SurfaceView` provides the video surface to libmpv. The experimental
  second stream adds a small non-focusable inset `SurfaceView` above the main
  video but below the input/control layer.
- A right-side channel browser overlay presents grouped playlist/channel
  entries once mpv reports them; the video keeps playing underneath. The same
  browser is reused in a secondary-selection mode.
- Shared preferences hold the single saved source URL. Separate private files
  hold menu visibility, group visibility, and three picture enum ids. There is
  no database and no second credential store.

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

Playback stays mpv-canonical: the app still calls `loadfile ... replace` with the
same URL, and mpv/FFmpeg still own protocol support, relative URL resolution,
HLS/demuxing and playlist loading. A separate read-only HTTP GET may fetch the
same playlist once to recover display-only group metadata; it never supplies a
playback URL and never replaces mpv's playlist, parser or protocol handling.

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
- **Double Down (bare playback only):** switch back to the other of the two
  most recent successfully loaded canonical channels. Only two complete,
  non-repeated taps inside `ViewConfiguration.getDoubleTapTimeout()` count;
  single Down keeps its immediate behavior, hiding the transport does not start
  a pair, and the history is memory-only, source-scoped and never persisted.
- **Back:** close one layer at a time. A track category returns to the menu
  root; the root menu, a side panel, or the channel browser closes next; then
  the transport hides. With nothing open during loaded playback, Back shows an
  explicit Exit/Cancel confirmation: Cancel returns to the running stream and
  Exit pauses playback before finishing. Back from the browser returns to the
  stream it overlays without pausing, reloading or replacing it. The URL screen
  applies only when no stream is loaded. Player Back never opens the browser, so
  the old player <-> browser loop cannot occur; the browser stays reachable from
  the transport and the playback menu.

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
existing player exit/URL Back path applies only after all overlays are closed.
A loaded player Back asks Exit/Cancel rather than opening the browser. This
behavior is implemented in source but has not been verified at runtime.

### Configurable playback-menu visibility (implemented; not runtime verified)

The app uses a user-selectable subset of playback-menu entries. This is included
in the current 173-test build; it is implemented and compiled, but not runtime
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
  player exit confirmation (loaded stream) or URL screen (no stream). Back from
  the browser returns to the player. A player Back never enters the browser, so
  the previous player -> list -> player cycle is not expressible.

### Native stream information and statistics (implemented; not runtime verified)

`core/PlaybackDiagnostics.kt` is a pure JVM reader over an interface
(`DiagnosticPropertySource`) that `MpvController` implements with the prebuilt
`MPVLib` getters. `MpvController.readDiagnostics()` reads on demand only; it
starts no observation and holds no subscription. The UI calls it while the
Stream information or Statistics window is visible.

Opening either panel first closes the playback menu and hides the transport/OSC.
`showDiagnostics` drops the menu's full-screen scrim, so it cannot darken the
panel or the video, and removes the transport so it cannot cover the panel. The
browser and diagnostics use the same translucent `overlay_panel_background`
right-side surface.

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
  current 173-test build.

### Transport polish (implemented; not runtime verified)

The second-pass transport replaces the read-only progress bar with a focusable
`SeekBar` and adds a Settings button plus local vector icons for play/pause,
-10 s, +10 s, Tracks, Channels and Settings. The six icon buttons are fixed
52 dp squares rather than weight-stretched cells; the shared style keeps a
48 dp minimum focus target and 12 dp padding. The visual direction is inspired
by mpv-osc-modern, but no mpv-osc-modern Lua, font, image or other asset is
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
- Accessibility: transport buttons are fixed 52 dp icon-only vector buttons
  with `minWidth`/`minHeight` cleared so the system does not stretch them. Each
  sets a text `contentDescription`, including a play/pause description that
  changes with state, and the seekbar exposes a position/seek description. A
  remote or TalkBack user therefore does not depend on the glyph. This is
  implemented but has not been verified on a TV or with TalkBack.

### Compact stats, picture settings and component versions (built; runtime unverified)

These are app-side models and stores wired into the activity in the current
173-test build. They have not been exercised on a device.

- **Compact stats.** A two-line transport readout shows resolution, video
  bitrate, audio bitrate and mpv cache read rate from exactly `width`, `height`,
  `video-bitrate`, `audio-bitrate` and `cache-speed`. Missing, non-finite, zero
  or out-of-range values render as an unavailable marker, never zero or a guess.
  Bitrates use mpv bit/s units (`bit/s`, `kbit/s`, `Mbit/s`); cache read uses
  `B/s`/`KiB/s`/`MiB/s` and is the demuxer cache estimate, **not** a measured
  network-throughput benchmark.
- **Picture settings.** `PictureAspect` is `Auto` (`video-aspect-override=no`),
  `16:9`, `4:3`, `21:9` or `1:1`. `PictureScale` is `Fit` (aspect on, panscan
  0), `Fill (crop)` (aspect on, `panscan=1`), `Stretch` (`keepaspect=no`) or
  `Original pixels` (`video-unscaled=yes`). `PictureZoom` is 100/125/150/200%
  written as mpv's log2 `video-zoom`; no arbitrary or out-of-range zoom is
  offered. `PictureSettings.properties()` emits only those five documented
  scalar properties. `PictureSettingsStore` keeps three stable ids in the
  private `mpv_droid_picture` file with `commit()`; unknown values fall back
  independently to Auto/Fit/100%. Saved choices load at startup and are applied
  when the player starts and again after each `FILELOADED` event. Reset picture
  removes only those keys, so the saved URL, menu visibility and group
  preferences are preserved.
- **Component versions.** The URL screen has a bounded static inventory that
  mirrors [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) for the bundled
  libmpv 1.1.0 AAR. It is not read from the device or network. Only the app
  package `versionName` and the documented runtime `mpv-version`/`ffmpeg-version`
  scalar strings may replace their rows; unsafe, URL-like, path-like, control or
  overlong values are rejected, and every other row keeps the pinned bundled
  value instead of being invented. The list is a bounded scroll area: the app
  version row comes first, followed by the component rows.

### Lifecycle, focus and error handling

- `onStop` keeps the Settings, channel browser, diagnostics, context-menu and
  transport panels in place, but stops their timers, cancels any pending
  center-press timing, and pauses playback so audio does not continue
  off-screen. `onResume` restores focus to the topmost visible layer and
  restarts only the tickers that layer needs.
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

This logic is implemented in the latest build but has not been verified at
runtime.

### Channel grouping (supplemental metadata only)

Bundled mpv 0.42 keeps only the `EXTINF` title and exposes no group name through
its `playlist*` properties. Grouping is therefore recovered as **display
metadata only**; it is not a playback parser and does not replace mpv:

- Playback is unchanged. The app still calls mpv `loadfile ... replace` with the
  original URL; mpv/FFmpeg still own protocol support, relative URL resolution,
  HLS/demuxing and playlist loading. The metadata reader never supplies a
  playback URL, rewrites the playlist or changes `playlist-pos`.
- `PlaylistGroupLoader` performs one bounded HTTP(S) GET of the same source URL
  on a dedicated background executor and reads only M3U entry metadata:
  `group-title` attributes and `#EXTGRP`. `tvg-*` attributes are not used. An
  HLS playlist (any `#EXT-X` line) is ignored, because its URLs are segments,
  not channels.
- Matching is exact against mpv's canonical `playlist/N/filename` text and the
  entry URL, including protocol, query and credentials. Duplicate URLs are
  matched by occurrence order, not across different URLs. Unmatched entries are
  shown as `Ungrouped`.
- Limits are a 5 MiB body and five redirects, HTTP(S) only. TLS is the platform
  `HttpsURLConnection` verification with no custom trust manager, hostname
  verifier, response cache or app-supplied auth/cookie header. URLs, redirect
  targets, bodies and exception text are never logged, and no playlist contents
  are cached or saved.
- The GET is a second request to the same provider host. It may count against a
  provider rate limit, and the provider sees the device IP plus the Java
  `HttpURLConnection` default User-Agent, which can differ from mpv/FFmpeg's.
  Some providers block or throttle non-player clients; the result is then
  `Ungrouped`, not a playback failure. There is no retry loop.
- Failure, timeout, a non-HTTP(S) URL, an over-limit response, missing metadata
  or an HLS source all leave the mpv entries visible as `Ungrouped`. A late
  result updates the browser; a stale result after a source change is ignored.
  Playback never waits for this metadata.
- `GroupSettingsStore` keeps `hidden_groups` and `ungrouped_visible` in the
  dedicated private `mpv_droid_groups` preferences using `commit()`. It stores
  plain, sanitized group labels (not hashes) only; it stores no URLs, playlist
  contents or channel list. Storing human-readable group names in the private
  preference file was explicitly approved by the user. Hidden groups stay in
  mpv's playlist and only affect the browser; Settings is always reachable for
  hide-all recovery.

The local fixture server and its tests remain test infrastructure only; its
synthetic playlists are not a production parser. mpv still performs playback
playlist loading, so there is no second playback implementation to diverge from
mpv.

### Experimental in-app second stream (built; runtime unverified)

Phase 1 adds one optional second picture inside the same activity. It is an
in-app inset only: there is no second saved source, no persistence, and no
Android system PiP or background/floating window. A configurable double Down can
explicitly swap the two streams through a two-step transaction.

- **Ownership and isolation.** `SecondStreamCoordinator` owns a separate
  `MpvController`, its own `MpvController.Listener`, surface callback, status
  `TextView` and active/playing flags. Secondary errors and playlist changes
  therefore cannot reach the main channel, `currentIndex`, recall history or
  main UI callbacks. The secondary instance is created lazily on first use and
  reused until activity destruction.
- **Role profile.** `MpvController` takes a `PlayerRole` (default `MAIN`).
  `PlayerProfile` maps roles to fixed option values; `MAIN` keeps the original
  values byte-for-byte, while `SECONDARY` sets `ao=null`, `aid=no`,
  `audio-set-media-role=no`, `hwdec=mediacodec` and
  `hwdec-software-fallback=no`. Null fields are not written at all. The bundled
  mpv 0.42 source confirms `hwdec-software-fallback=no` suppresses both the
  initial and post-failure software fallback, so an unsupported secondary codec
  fails rather than falling back to CPU. This is source-level, not device-tested.
- **Placement.** `SecondStreamGeometry` is a pure 16:9 frame calculation: 30%
  of width, height capped at 45% of screen height, top-left with a 12 dp
  margin. The inset `SurfaceView` uses `setZOrderMediaOverlay(true)` (and must
  not call `setZOrderOnTop`, which resets the layer to the main surface's
  default), is non-focusable, and stays below the input layer so remote focus
  and controls remain on the main stream.
- **Targets and menu.** `SecondStreamTargets` validates the other recall entry
  or a browser-selected canonical index against the current playlist.
  `MainActivity` adds a `SECOND_STREAM` menu level: Show previous channel (only
  when valid), Choose channel, Close. Choosing reuses the grouped browser with
  a "Choose second stream" header; Back cancels that mode without changing the
  main state. Only the canonical playlist URL is passed to the secondary
  controller, in memory; it is never rendered, logged or persisted, and
  source-specific options/headers are not separately forwarded.
- **Lifecycle.** A new main source closes the inset before replacing the main
  playlist and cancels any pending swap. `pauseForLifecycle`/`resumeAfterLifecycle`
  remember whether the inset was playing and restore only that state. `close()`
  stops playback, detaches the surface and hides the container but keeps the
  native instance; `release()` destroys it after the main controller because the
  AAR shares process-global native state. A secondary start failure keeps its
  handle for that later cleanup instead of creating a retry loop.
- **Swap transaction.** `StreamSwapCoordinator` is a pure two-step model.
  `StreamIdentity` records the canonical index, main-playlist id and canonical
  URL in memory only; it is never rendered, logged or persisted. `begin()`
  accepts two distinct, current entries only when the option is enabled and the
  inset is fully loaded, and returns the inset's canonical index. The activity
  selects that index; only a matching main `FILE_LOADED` releases the old main
  URL to the inset. A failed or stale main leaves the old inset untouched; a
  failed or stale inset leaves the new main playing and is not retried.
  `MpvController` adds an app-owned load generation that drops queued
  `FILE_LOADED`/`END_FILE` callbacks from an older request. The native JNI
  surface exposes **no command-correlation token**, so this filters only
  callbacks the app itself queued; it cannot prove a native event belongs to a
  specific request. Runtime event identity is untested.
- **Option.** `BehaviorSettingsStore` persists one boolean in `mpv_droid_behavior`
  with `commit()`, default true, separately from the menu and group stores. With
  it off, last-two recall runs even while the inset is open; with no inset open,
  recall runs either way. A loading or failed inset consumes the gesture with a
  brief "not ready" message and no recall fallback.
- **Unverified limits.** The prototype and its double-Down swap transaction
  have not been runtime tested for two decoders, visual quality, codec support,
  z-order, focus, event ordering or performance. Two
  concurrent 4K streams are not promised (provider limits, bandwidth, 32-bit
  memory), and the app performs no transcoding or downscaling; choose a
  lower-resolution source entry. The actual Chromecast has no system PiP.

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
- In the channel browser, up/down moves through group sections and channels and
  center selects; the video continues underneath. In the player, Up/Down show
  and hide the transport overlay, short OK toggles pause, and long OK opens the
  track menu as described above.
- Back closes the topmost overlay, side panel or menu first. With nothing open
  during loaded playback, Back shows the Exit/Cancel confirmation; Cancel
  returns to the stream and Exit pauses then closes. Back from the browser
  returns to that stream; the browser is opened from the transport or playback
  menu, not by player Back. The URL screen applies only when no stream is
  loaded; Back there exits.
- An error state exposes a focusable retry action, and a stream with no
  selectable tracks shows a clear state rather than a broken menu.

The source registers an `OnBackInvokedCallback` on API 33+ (targetSdk 37) and
keeps `onBackPressed` for older APIs; both call the same handler. This
registration path has **not** been runtime tested. Remote focus, overlay and
menu navigation, long-press timing, Back layering, track switching and retry
focus must be exercised with `adb shell input keyevent ...` and with the actual
remote/Chromecast after the app is built. See [TESTING.md](TESTING.md).

### Known source limitations

- First playlist display reads `playlist/<index>/title` and
  `playlist/<index>/filename` over JNI on the main thread for every entry, so a
  very large channel list can jank or stall first display.
- The supplemental group GET is attempted for any validated HTTP(S) source even
  when mpv ultimately treats it as a direct/non-playlist stream. It is bounded
  (5 MiB, five redirects) and never blocks playback.
- The browser is available after a stream has loaded, from the transport and the
  playback menu. Player Back no longer opens it; a loaded player Back asks for
  Exit/Cancel instead. If the player has no loaded stream after a failure, Back
  opens the URL screen rather than the browser.
- The experimental second stream is an in-app inset only. It does not provide
  Android system PiP, a background or floating window, transcoding, downscaling
  or persistence, and two simultaneous 4K streams are
  not promised. Its two-decoder, codec, thermal, memory and visual behavior has
  not been runtime tested.

## Failure modes

libmpv and the network can fail in ways the wrapper cannot prevent:

- invalid or malformed playlists
- HTTP 404/5xx responses
- connection refused or offline endpoints
- stalled responses and network timeouts
- unsupported codecs or HLS variants
- HTTPS certificate verification failure, including when the platform CA export
  cannot be written
- group-metadata fetch failure, which degrades the browser to `Ungrouped` but
  does not affect playback
- device ABI mismatch (native library will not load)

The wrapper should surface a concise error and a retry path without crashing or
logging the source URL. Whether a specific error produces a usable message
depends on the AAR's callbacks and remains to be verified.