# mpv-droid

A deliberately small Android TV wrapper around
[libmpv](https://github.com/jarnedemeulemeester/libmpv-android). The app takes
one source URL, plays it with libmpv, and leaves playlist/HLS handling to mpv
and FFmpeg.

A small mpv script for watching stream-bridge games on a Linux desktop is in
[linux/](linux/README.md).

> **Status: implemented and built; latest `v2` artifact not installed; runtime
> unverified.** The latest combined stable + `v2` run passed
> `./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon`
> with **173 unit tests** (0 failed, 0 skipped, 18 suites) for each variant and
> lint 0 issues in 51s. The new `v2` `armeabi-v7a` artifact is 26,003,417 bytes
> with SHA-256
> `fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2` and has
> **not** been installed. The earlier 150-test `v2` build (25,920,469 bytes) was
> installed fresh and launched; it predates the swap feature and does not verify
> this code. The previous 115-test four-fix stable build remains the last
> installed stable artifact: it was installed with `adb install -r` (data
> preserved) and launched on the 32-bit-only Chromecast (`sabrina`, Android
> 14/API 34, `armeabi-v7a`, serial `192.168.64.47:45047`), and its installed base
> APK hash matched that build.
> **No UI, control, playback or settings behavior was tested**, and no logs,
> screenshots or preference files were read. The double-Down recall/swap,
> experimental second-stream inset, Back exit confirmation, overlay cleanup and
> 52 dp transport buttons have not been exercised at runtime. All playback,
> menu, settings, seekbar, track, grouping, overlay, picture, version,
> second-stream and remote behavior remains unverified. Older builds are retained
> as historical records in [docs/VERIFICATION.md](docs/VERIFICATION.md); the
> manual checks in [docs/TESTING.md](docs/TESTING.md) are still unexecuted.

## Scope

- Native Kotlin `Activity` using a `SurfaceView` for video and a right-side
  channel browser overlay, plus shared preferences for the saved URL.
- One saved URL field. No account system, database, EPG, recording, or full
  playback playlist parser.
- libmpv from the third-party Maven AAR `dev.jdtech.mpv:libmpv:1.1.0`, which
  bundles mpv 0.42.0 and FFmpeg. No NDK build and no mpv source modifications.
- Direct HLS is handled by mpv/FFmpeg. A URL is not classified by its filename;
  one direct stream is opened per mpv load. Playlist/channel state is read from
  mpv's `playlist`-related properties after mpv has loaded the URL.
- An experimental, in-app **second stream** can show one additional playlist
  entry in a small top-left inset while the main channel keeps playing. It is a
  Phase 1 prototype: configurable main/inset swap, no persistence, and not
  runtime verified.
  See [Experimental second stream](#experimental-second-stream-built-runtime-unverified).
- Playback remains mpv-canonical. The app still calls mpv `loadfile ... replace`
  with the same URL, and mpv/FFmpeg still own protocol support, relative URL
  resolution, HLS/demuxing and playlist loading. A separate, read-only HTTP GET
  may fetch the same playlist once to recover display grouping; it never
  supplies playback URLs and never replaces mpv's playlist or protocol handling.
- Channel groups come from M3U `group-title` and `#EXTGRP` metadata through that
  supplemental reader, because bundled mpv 0.42 exposes no group name. Matching
  is exact against mpv's canonical playlist filenames; unmatched entries fall
  back to `Ungrouped`. If metadata is unavailable or only partially fetched,
  playback is unchanged and grouping degrades to `Ungrouped`.

## Playback behavior in source

- mpv uses `keep-open=always`. The app never auto-advances a playlist; EOF
  pauses on the last frame and errors stop playback so the user can retry or
  pick another channel.
- A 30-second load watchdog reports a load failure if no file-loaded event
  arrives, reusing the normal error/retry UI.
- Playlist labels are cached and rebuilt only when the entry count changes. The
  first build queries each entry's title and filename over JNI on the main
  thread, so a very large playlist can stall the UI on first display. Raw
  playlist filenames are read in memory for exact metadata matching only and are
  never rendered or logged. This is a known source-level limitation, not a
  measured device result.
- Group metadata is fetched once per source generation on a dedicated
  background thread and never blocks playback. A late result updates the
  browser; a stale result after a source change is ignored. Failure, timeout,
  size/redirect limits, a non-HTTP(S) URL or an HLS playlist all leave the mpv
  entries visible as `Ungrouped`.
- HTTPS verification stays enabled. If exporting the platform CA bundle fails,
  mpv gets `tls-verify=yes` without `tls-ca-file`, so the app fails closed.
- The supplement uses only the platform `HttpsURLConnection` TLS verification:
  no custom trust manager or hostname verifier, no request/response body logging,
  no response cache and no app-supplied auth/cookie headers. See
  [Security and privacy summary](#security-and-privacy-summary).
- The saved URL is written with `SharedPreferences.commit()` so the write
  completes before playback starts.
- API 33+ Back uses `OnBackInvokedCallback`; older APIs use `onBackPressed`.
  Both call the same handler. Back peels one layer at a time: Settings,
  diagnostics, the playback menu and the transport first. With nothing open, a
  loaded stream asks for Exit/Cancel confirmation; Cancel returns to playback
  and Exit pauses then closes. Back from the channel browser still returns to
  the stream it overlays. The URL screen is entered only when no stream is
  loaded, or when the user explicitly changes the URL. Back never opens the
  browser from the player, so it cannot cycle player <-> browser.

## TV playback controls (implemented and built; runtime unverified)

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
  Tracks, Channels and Settings. These OSC buttons are **icon-only**; each has a
  text `contentDescription` so a remote or TalkBack user is not dependent on the
  glyph. The play/pause description changes with state.
- Down is context-sensitive, not a single global hide. From the focused
  timeline it moves focus to the play/pause button row; from a focused
  transport button it hides the transport. Up from any transport button returns
  to the timeline. This button-row exception is part of the remote contract.
- In **bare playback** (no transport, menu, panel, browser, loading or error
  layer) a double tap of Down switches back to the other channel of the two
  most recent successfully loaded channels. Only two complete, non-repeated
  taps inside the platform double-tap timeout count; the first tap has no
  visible action, a single Down is never delayed, and hiding the transport does
  not start a pair. The pair is memory-only, resets when the source is
  reloaded, ignores hidden groups and browser reordering, and never persists
  playlist contents or URLs.
- With the inset open, the same double Down instead swaps the main and inset
  streams when **Settings > Playback behavior > Double Down swaps main and
  second stream** is on (the default). Turn it off to keep the last-two channel
  recall; see
  [Experimental second stream](#experimental-second-stream-built-runtime-unverified).
- Down must not be consumed inside the menu: vertical D-pad movement there
  navigates the list.
- Back moves one layer at a time: a track category returns to the menu root,
  then closes the menu, then hides the transport or a side panel. With nothing
  open during loaded playback, Back opens an explicit Exit/Cancel confirmation
  instead of the channel browser; Cancel returns to the stream and Exit pauses
  playback before closing. The browser is still available from the transport
  and the playback menu, and Back from the browser returns to that stream
  without pausing, reloading or replacing it. The URL screen is used only when
  no stream is loaded (for example after a failure). Because player Back no
  longer opens the browser, it cannot cycle player <-> browser.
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

These describe the built implementation, not evidence that any control works on
a device. The focused runtime checks remain in
[docs/TESTING.md](docs/TESTING.md).

## Grouped channel browser (implemented and built; runtime unverified)

Grouping is **display metadata only**. Playback stays with mpv: the app still
loads the original URL with `loadfile`/`replace`, and mpv/FFmpeg still decide
protocol support, relative URLs, HLS and playlist semantics.

- A supplemental reader performs one bounded HTTP(S) GET of the same source URL
  and reads only M3U entry metadata: `group-title` attributes and `#EXTGRP`.
  `tvg-*` attributes are not used. An HLS playlist (any `#EXT-X` line) is
  ignored, because its URLs are segments, not channels.
- Matching uses mpv's canonical `playlist/N/filename` text and the playlist
  entry's URL exactly, including the protocol, query and credentials. Duplicate
  URLs are matched by occurrence order, not by position across different URLs;
  the reader never rewrites or replaces a playback URL.
- If the fetch fails, is blocked, exceeds the size/redirect limits, or the
  playlist has no usable metadata, every entry is shown as `Ungrouped`. A late
  result updates the browser; a stale result after the source changes is
  ignored. Playback never waits for this metadata.
- The browser is a right-side panel over the still-running video, not a
  full-screen replacement. Group headers are non-selectable; channel rows keep
  their canonical mpv playlist index, so display grouping can never move
  `playlist-pos`. Hidden groups disappear from the browser but remain in mpv's
  playlist.
- **Group visibility** is stored separately in `mpv_droid_groups`: a
  `hidden_groups` string set plus an `ungrouped_visible` boolean. The approved
  implementation stores plain, sanitized group labels (not hashes); it stores
  no playlist contents, URLs or channel list. A real group named `Ungrouped`
  cannot collide with the synthetic ungrouped section. Writes use `commit()`.
  Settings lists every observed group plus the ungrouped toggle, and hiding a
  group only removes it from the browser.

## Experimental second stream (built; runtime unverified)

This is a Phase 1 in-app prototype compiled into the current build, not a
runtime-verified feature. It shows a second in-app video inset; it is **not**
Android system picture-in-picture, a background player, or a floating window,
and the actual Chromecast target has no system PiP feature to fall back on.

- The playback menu gains a **Second stream** entry (stable id `second_stream`,
  so it can be hidden with the other menu items). Its submenu offers **Show
  previous channel** only when the recall pair still has a valid other channel,
  **Choose channel** to reuse the grouped browser in secondary-selection mode,
  and **Close second stream**.
- The inset is top-left, 16:9, nominally 30% of screen width, with height capped
  at 45% of screen height. It is non-focusable and sits above the main video
  surface but below the input layer and all controls, so remote focus, the
  transport and menus stay on the main stream. A bare-playback double Down can
  swap the two streams (see below).
- The inset has its own `MpvController` with `PlayerRole.SECONDARY`: `ao=null`,
  `aid=no`, `audio-set-media-role=no`, `hwdec=mediacodec` and
  `hwdec-software-fallback=no`. The main player's option set is unchanged. The
  bundled mpv 0.42 source confirms `hwdec-software-fallback=no` prevents both
  the initial and post-failure software fallback, so an unsupported secondary
  codec fails instead of silently using CPU decoding. This is a source-level
  property; it has not been exercised on a device.
- Only the canonical playlist entry URL is handed to the secondary player, in
  memory. It is never rendered, logged or persisted, and source-specific
  options/headers are not separately forwarded. A new main source closes the
  inset; Close stops and hides the secondary picture but keeps its native
  instance for reuse. On exit the main player is released before the secondary
  one because the AAR shares process-global native state.
- Both players pause off-screen. On resume the secondary resumes only if it was
  playing before the stop. Secondary failures show a generic inset message and
  never change the main channel, index, recall history or UI callbacks.
- **Double Down swap.** Settings > **Playback behavior** adds **Double Down
  swaps main and second stream** (default on; one boolean in
  `mpv_droid_behavior`, written with `commit()`). With it on and a fully loaded
  inset, a bare-playback double Down swaps roles: the main player selects the
  inset's canonical index first, and only after the main `FILE_LOADED` arrives
  does the inset load the old main URL. The full playlist is retained, the main
  keeps the only audio and the inset stays muted. An inset that is open but
  loading, failed or otherwise not ready shows a brief "not ready to swap"
  message and does **not** fall back to channel recall; with no inset open the
  normal last-two recall runs. With the option off, last-two recall runs even
  while the inset is open. Identities are memory-only and reset on source
  change, close or a manual channel choice; no playlist or URL is persisted.
- **Not promised:** two simultaneous 4K streams (provider limits, bandwidth and
  32-bit device memory all constrain this), transcoding or downscaling of the
  secondary source (choose a lower-resolution entry instead), and any measured
  two-decoder, codec, thermal or memory behavior. There is no runtime evidence
  yet for visual quality, z-order or focus on a device.

## Configurable menu, diagnostics and transport (built; runtime unverified)

This section covers the configurable-menu/diagnostics/seekbar pass included in
the current build. Its behavior is compiled but not runtime verified.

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
- **Native Stream information / Statistics.** These are app-side side panels,
  not an mpv OSD or Lua script. They occupy a translucent right-side panel over
  the running video instead of covering it with a full-screen scrim. Opening
  one first closes the playback menu and hides the transport/OSC, so the menu's
  full-screen scrim and the transport cannot darken or cover the panel. The
  browser and diagnostics share the same translucent side-panel background.
  They read a
  fixed whitelist of scalar mpv properties: codecs, resolution, pixel format,
  frame rates, `hwdec-current`, sample rate/channel count, and live counters
  such as A/V sync, frame drops, cache duration/speed and bitrates. Stream
  information is a one-shot snapshot; Statistics refreshes on a ticker while
  its panel is open. Values are omitted when missing, invalid or out of range
  instead of being guessed. They deliberately do **not** show source URLs,
  paths, filenames, raw metadata, tags or logs. CPU/GPU utilisation, temperature
  and similar system statistics are **unavailable**: the published libmpv AAR
  does not expose them, so there are no such rows.
- **Compact live stats.** The transport has a compact two-line stats area for
  resolution, video bitrate, audio bitrate and cache read rate. It reads only
  `width`, `height`, `video-bitrate`, `audio-bitrate` and `cache-speed`, and
  shows an unavailable marker instead of zero or a guess. Bitrates use mpv's
  bit/s values (`bit/s`, `kbit/s`, `Mbit/s`), while cache read uses
  `B/s`/`KiB/s`/`MiB/s`. Cache read is the mpv demuxer cache estimate, **not**
  a measured network-throughput benchmark. The transport row is populated from
  the live mpv values while visible.
- **Transport polish.** Transport buttons are fixed 52 dp square icon-only
  vector buttons with accessible content descriptions, rather than
  weight-stretched cells; the shared style keeps a 48 dp minimum focus target
  and 12 dp padding. The progress indicator becomes a focusable `SeekBar`. A
  focused seekbar treats D-pad Left/Right as fixed
  -10 s/+10 s seeks; touch seeking maps the drag position to the duration. Down
  from the focused timeline moves focus to the play/pause button row; Down from
  a focused transport button hides the transport, and Up from any button returns
  to the timeline. Focus is not trapped at either end of the button row.
  The visual direction is inspired by mpv-osc-modern, but no mpv-osc-modern
  code, Lua script, font or image is imported. mpv itself is unchanged and
  still runs with `config=no`, `load-scripts=no` and `osc=no`; the new icons are
  local app vector drawables and add no new dependency.
- **Lifecycle and focus.** Panels survive a lifecycle stop with their timers
  paused, and resume restores focus to the topmost visible layer and restarts
  only the visible tickers. An mpv failure that arrives while the player is
  hidden is kept pending and shown on the current screen instead of the hidden
  player. A Settings write that fails reverts the toggle and shows a Toast.

The latest build ran **173 unit tests, 0 failed** (18 suites) for each variant,
adding 18 pure `StreamSwap` transaction tests and 5 behavior-store tests to the
earlier second-stream geometry/target/profile, double-Down timing/recall, Back
routing, grouping parser/matcher/layout, browser rows, compact stats, component
versions, picture settings, menu/diagnostics/seekbar and transport suites. These
are host JVM tests; they do not prove native event identity or device behavior.
The prior 150-test, 136-test, 115-test, 110-test and historical 61-test builds
remain recorded separately in [docs/VERIFICATION.md](docs/VERIFICATION.md).
Manual runtime checks for all of the above remain unexecuted; see
[docs/TESTING.md](docs/TESTING.md).

## Picture settings and component versions (implemented and built; runtime unverified)

Both areas are wired into the activity and are included in the current 173-test
build. They have not been exercised on a device.

- **Aspect.** `Auto` writes mpv `video-aspect-override=no`, preserving mpv's
  normal detection. The fixed choices are `16:9`, `4:3`, `21:9` and `1:1`. The
  deprecated mpv `-1` value is deliberately not offered.
- **Scaling.** `Fit` keeps aspect and disables panscan; `Fill (crop)` keeps
  aspect and uses `panscan=1` to crop the overflow; `Stretch` disables
  `keepaspect`; `Original pixels` sets `video-unscaled=yes`. `video-unscaled`
  itself disables panscan, so Original sets panscan to 0.
- **Zoom.** Presets are 100%, 125%, 150% and 200%, converted to mpv's
  `video-zoom` log2 value. No arbitrary or out-of-range zoom is written.
- `PictureSettings.properties()` emits only those five documented scalar
  properties. The store keeps three stable enum ids in the dedicated
  `mpv_droid_picture` file and uses `commit()`. Unknown or malformed persisted
  values fall back independently to the mpv defaults (Auto, Fit, 100%).
- **Reset picture** removes only this store's aspect/scale/zoom keys, so it
  restores the picture defaults without touching the saved URL, menu visibility
  or group preferences.
- Saved picture choices load at startup and are applied when the player starts
  and again after each `FILELOADED` event, because mpv's picture properties are
  per loaded file.
- **Component versions.** The URL screen has a bounded versions section. Its
  static inventory mirrors [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
  for the bundled `libmpv` 1.1.0 AAR; it is not read from the device or network.
  Only the app's own `versionName` and the documented runtime `mpv-version` and
  `ffmpeg-version` properties may replace their rows. Other component versions
  keep the bundled static value instead of being invented. Unsafe, URL-like or
  path-like runtime strings are rejected. The versions section is a bounded
  scroll list, with the app version row first, followed by the component rows.

## Android configuration

| Item | Value | Notes |
|---|---|---|
| `minSdk` | 26 | Matches libmpv 1.1.0's published minimum |
| `compileSdk` / `targetSdk` | **37** | Both are 37 in `app/build.gradle.kts` |
| `buildToolsVersion` | 37.0.0 | Pinned in the current build file |
| Android Gradle Plugin | 9.5.3 | Release notes checked 2026-12-01 |
| Gradle | 9.9.4 | Current release, wrapper checksum pinned |
| JDK | 21 | Above AGP 9.5's documented minimum/default of 17; build passed |
| libmpv | `dev.jdtech.mpv:libmpv:1.1.0` | AAR; bundled mpv 0.42.0 |
| APK ABI splits | `arm64-v8a`, `armeabi-v7a`, `x86_64` | One APK per ABI, no universal APK |

These are the current build-file values and the configuration that produced the
recorded debug build. See [docs/BUILD.md](docs/BUILD.md) and
[docs/VERIFICATION.md](docs/VERIFICATION.md).

## Experimental `v2` side-by-side build (latest built; not installed)

The `v2` build type compiles the same sources as a separate, debuggable app that
can be installed next to the stable one:

- application id `dev.kdmn.mpvdroid.v2`, label `mpv-droid-v2`, version name
  `0.1.0-v2`; the stable `dev.kdmn.mpvdroid` package, label and ABI splits are
  unchanged. The version code is intentionally the same as stable because
  Android compares it only within one package name.
- A separate package means separate app-private data: `v2` starts with empty
  preferences, does not copy the stable saved URL or any credentials, and needs
  the URL entered again. It is a debug prototype, not a production release.
- Its launcher banner is generated from the stable banner by
  `scripts/make_v2_banner.sh`; the committed PNG is checked with
  `bash scripts/make_v2_banner.sh --check` (requires `rsvg-convert`).
- Build, test, install and launch (see
  [docs/BUILD.md](docs/BUILD.md#experimental-v2-variant)):

```bash
source env
./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 \
  :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
adb install -r app/build/outputs/apk/v2/app-armeabi-v7a-v2.apk  # not run for the latest artifact
adb shell am start -n dev.kdmn.mpvdroid.v2/dev.kdmn.mpvdroid.MainActivity
```

The latest combined run passed **173 unit tests per variant** (0 failed, 0
skipped, 18 suites), lint 0 issues for both variants, and `BUILD SUCCESSFUL` in
**51s**. It produced `app/build/outputs/apk/v2/app-armeabi-v7a-v2.apk`,
**26,003,417 bytes**, SHA-256
`fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2`, package
`dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, debug signer. **This artifact was not
installed.** The earlier 150-test `v2` artifact (25,920,469 bytes, SHA-256
`1b5212a871397967dc96c24b862b8e860d73e654d55a583f00f3686674871508`) was
installed fresh and launched; it predates the swap feature and does not verify
this code. The repository-root `mpv-droid-v2-armeabi-v7a.apk` is the stale
earlier copy: use the build output above and do not overwrite the root copy. See
[docs/VERIFICATION.md](docs/VERIFICATION.md#configurable-double-down-stream-swap-build-latest-2026-12-06).

## Security and privacy summary

- The source URL can contain access tokens. It is stored in private app shared
  preferences; the preferences are **not encrypted**. The group preference file
  stores only hidden group labels and the ungrouped-visibility flag, not
  playlist contents or URLs. Picture settings store only three enum ids. The
  behavior preference file `mpv_droid_behavior` stores one boolean (the
  double-Down swap toggle); it stores no playlist, URL or stream identity.
- The supplemental grouping GET is a second request to the same provider host.
  It may count against a provider's rate limit, concurrency or connection
  quota, and the provider can see the device IP plus the Java `HttpURLConnection`
  default User-Agent, which can differ from mpv/FFmpeg's User-Agent. Some
  providers block or throttle non-player clients; the result is then
  `Ungrouped`, not a playback failure. The app does not retry in a loop.
- The grouping fetch sends no app-supplied authorization, token or cookie
  header, uses no response cache, keeps the bounded body in memory only and
  logs no URL, redirect target, response body or exception text. Redirects are
  followed only to `http(s)` and capped at five. TLS uses the platform
  `HttpsURLConnection` verification with no custom trust manager or hostname
  verifier; this is source behavior, not a runtime TLS claim.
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
`app-armeabi-v7a-debug.apk`. The previous 115-test stable artifact was installed
with `adb install -r` (data preserved; `firstInstallTime` unchanged) and launched
to the foreground there; the installed base APK hash matched that build, and no
remote or player-control test was run. The current 173-test stable and `v2`
artifacts have not been installed. The earlier 150-test `v2` build was installed
and launched alongside stable, and was previously reported working on a newer
Chromecast (`192.168.64.12:34471`), but it predates the swap feature and does not
verify this code (see
[Experimental `v2` side-by-side build](#experimental-v2-side-by-side-build-latest-built-not-installed)).
The prior 110-test and earlier 61-test deployments are historical. Installing the
wrong APK is not gracefully handled by Android: it can fail with
`INSTALL_FAILED_NO_MATCHING_ABIS`.

Convenience copies in the repository root use unambiguous names:
`mpv-droid-armeabi-v7a-debug.apk` and `mpv-droid-arm64-v8a-debug.apk`. They are
from an earlier split build, not from the latest build, and were not
overwritten. The root `mpv-droid-v2-armeabi-v7a.apk` is the stale earlier `v2`
artifact; it was not overwritten either. Use the files under
`app/build/outputs/apk/` only after matching their identity to the recorded
latest build. The older `mpv-droid-debug.apk` in the root is the **historical
universal** all-four-ABI build (110.6 MiB); it is obsolete and must not be
shipped as a current artifact.

Choose one path:

| Path | What it exercises | Limits |
|---|---|---|
| Host-only checks | compilation, JVM unit tests, lint, APK packaging, Python fixtures | no Android runtime, UI, or `libmpv` playback |
| Android TV emulator on Linux | APK install/launch and UI on an x86_64 Android TV image | no real TV/Chromecast codecs, HDR, tuner, or remote |
| `adb`-connected TV/box | the actual behavior of that device | only that device class |

Host checks use the user-local toolchain in [docs/BUILD.md](docs/BUILD.md)
(JDK 21, `compileSdk`/`targetSdk` 37, build-tools 37.0.0, Gradle 9.9.4 wrapper):

```bash
# If this machine's helper exists; otherwise export JAVA_HOME and ANDROID_HOME
# as described in docs/BUILD.md.
source "$HOME/.local/opt/android-toolchain/env.sh"

"$JAVA_HOME/bin/java" -version          # expect JDK 21
./gradlew --version                     # expect the 9.9.4 wrapper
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
`PlaybackDiagnostics`), and the latest build adds pure tests for the grouping
parser/matcher/layout, browser rows, compact stats, component-version safety,
picture settings/store, Back routing, 18 `StreamSwap` transaction cases and 5
behavior-store cases. They do **not** load the Android `libmpv` library,
exercise the UI, or prove long-press, focus, grouping, diagnostics, picture,
swap or track behavior on a device. The latest build ran 173 tests per variant
(0 failed); the prior 150-test, 136-test, 115-test, 110-test and historical
61-test results are recorded separately. The fixture tests and server do not
require ffmpeg.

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