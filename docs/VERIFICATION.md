# Verification record

Date: 2026-12-06 (latest build; earlier records retained)

This page separates reported build results from actual runtime checks. It is a
snapshot of what has been run, not a general guarantee.

## Environment

| Item | Value |
|---|---|
| Host | Linux, user-local Android toolchain |
| JDK | 21 (21.0.13.1+2 in the local toolchain report) |
| Gradle | 9.9.3 wrapper |
| Android Gradle Plugin | 9.5.3 |
| SDK platform | `android-37` (r02) |
| Build tools | 37.0.0 |
| Platform tools | 37.0.3 |
| App config | `compileSdk 37`, `targetSdk 37`, `minSdk 26` |

## App build and test results

### Initial universal build (historical)

Before ABI splitting, the debug build packaged all four ABIs in one APK:

- Command: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`
  (including an independent `--rerun-tasks` pass).
- Result: `BUILD SUCCESSFUL`; 24 unit tests passed, 0 failed; lint 0 errors,
  0 warnings.
- APK: **115,939,719 bytes (110.6 MiB)**, SHA-256
  `d7ac4755c2c3f463962578864e49a38f03072957fddc78b199fa08dc88d5df8e`.
- Packaging: all four ABIs, 10 `.so` files per ABI;
  `zipalign -c -P16` passed.

This universal artifact is **historical and obsolete** for the split build.
The copy in the repository root, `mpv-droid-debug.apk`, is deliberately
preserved with the same SHA-256 and must not be shipped as a current APK.
Gradle removed the stale `app/build/outputs/apk/debug/app-debug.apk` when the
split build ran. The initial split outputs below are historical; the latest
incremental build is recorded separately below.

### Initial per-ABI split build (historical)

Command (from the repository root, with the user-local toolchain sourced):

```bash
source "$HOME/.local/opt/android-toolchain/env.sh"
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

Result: `BUILD SUCCESSFUL` in **30s**. Because Gradle reported the unit-test and
lint tasks `UP-TO-DATE` in that invocation, both were then forced to execute:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug --rerun-tasks --no-daemon
```

Result: `BUILD SUCCESSFUL` in **33s**, 34 tasks executed.

- Unit tests: **24 passed, 0 failed, 0 skipped**
  (`CaPem 5`, `ChannelLabels 12`, `UrlValidator 7`).
- Lint: **0 errors, 0 warnings**.

The debug variant now produces three split APKs and no universal APK. Sizes
below are exact bytes from the build, with MiB rounded to two decimals.
Hashes are shown uppercase in this table for consistency.

| ABI | Artifact | Bytes | MiB | SHA-256 |
|---|---|---:|---:|---|
| `armeabi-v7a` | `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk` | 25,799,854 | 24.60 | `BE692620CFB7D11E62BC775B81AFD95FBBEEA6677FA5AD55CCD4EFF4D364BB08` |
| `arm64-v8a` | `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` | 28,363,686 | 27.05 | `6F20DC9CAFD029CCE4009C9CF1E779D3FE94FCC440E4C6055FEBDE6FF9BC911B` |
| `x86_64` | `app/build/outputs/apk/debug/app-x86_64-debug.apk` | 33,345,816 | 31.80 | `155EAB2F742E3AEE66C781F181E5E934B770F3234F7B91F605EB3A4C75C447DB` |

For the initial split build, convenience root copies were created without
overwriting anything: `mpv-droid-armeabi-v7a-debug.apk` and
`mpv-droid-arm64-v8a-debug.apk`. They were byte-identical to the corresponding
initial `app/build` files above at that time. `x86_64` has no root copy. These
root files are not the latest build artifacts.

Per-artifact checks:

- `zipinfo`/`unzip -l`: exactly one `lib/<abi>/` directory per APK and **10
  `.so` files**, matching the table's ABI.
- Native libraries are **Stored** (uncompressed) in the APK, and the packaged
  manifest has `android:extractNativeLibs="false"`. This avoids a second
  extracted copy under app data, but it is not a measured installed-footprint
  guarantee: ART compilation and app data add usage on top of the APK size.
- `zipalign -c -P 16 -v 4`: `Verification successful`, exit 0, on all three.
- `apksigner verify --verbose`: `Verification successful` on all three, one
  signer, APK Signature Scheme v2. These are debug-signed artifacts, not a
  release or distribution signature.
- Packaged manifest still has `allowBackup="false"` and
  `extractNativeLibs="false"`.

### TV playback controls feature build (earlier, 2026-12-01 19:41 UTC)

This record covers the earlier 42-test player-overlay/track-menu feature. It
remains a separate record from the later builds below and does not replace the
historical universal or initial split-build records above.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Result: `BUILD SUCCESSFUL`, built at **19:41:06 UTC**.

- Unit tests: **42 passed, 0 failed**
  (`CaPem 5`, `ChannelLabels 12`, `PlaybackControls 11`,
  `TrackListReader 7`, `UrlValidator 7`).
- Lint: **0 errors, 0 warnings**.

Split artifacts for that build, exact bytes and SHA-256:

| ABI | Artifact | Bytes | MiB | SHA-256 |
|---|---|---:|---:|---|
| `armeabi-v7a` | `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk` | 25,834,818 | 24.64 | `C334E0024C3C0BFA7C7BF1AA61E554BDEB548E4C2A03ADEAB30252CE34BD2E8F` |
| `arm64-v8a` | `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` | 28,398,650 | 27.08 | `855D3F8CC147AFB36D8C35C1A4DC7A2970E2D70B7E1FDB808973F51F53FCEA62` |
| `x86_64` | `app/build/outputs/apk/debug/app-x86_64-debug.apk` | 33,380,780 | 31.83 | `3360BE1FAF6C9BADFAEE0765482B35DB823E430FC82948A6A4E5984C1BC6C58F` |

The `armeabi-v7a` identity is the artifact reported with the feature build; the
other two rows were measured from the same 19:41 UTC outputs with
`sha256sum`. Packaging re-checks such as `zipalign`/`apksigner` were not rerun
for this feature build, so the earlier packaging results are not claimed again
here. The convenience APKs in the repository root are from the earlier split
build, do not match these hashes, and were not overwritten.

### Configurable double-Down stream swap build (latest, 2026-12-06)

Adds the **Settings > Playback behavior** option "Double Down swaps main and
second stream" (default on), `BehaviorSettingsStore`, and the pure
`StreamSwapCoordinator`/`StreamIdentity` two-step transaction, plus app-owned
load generations in `MpvController`. It reuses the existing second-stream inset
as the swap target; no new player or saved source is added.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 \
  :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

Result: `BUILD SUCCESSFUL` in **51s**.

- Unit tests: **173 passed, 0 failed, 0 skipped, 18 suites** for **each**
  variant (stable and `v2`); pure JVM, not native, instrumented or device tests.
  The tree adds 18 `StreamSwap` transaction tests and 5
  `BehaviorSettingsStore` tests to the previous 150.
- Lint: **0 issues** for both variants.
- Stable artifact: `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk`,
  **26,001,241 bytes**, SHA-256
  `c49c024d6af166eaeb69e122a6265a3a8773fd04b400ec327c9ce53482315094`,
  debug build, package `dev.kdmn.mpvdroid`, version `0.1.0`. Not installed.
- `v2` artifact: `app/build/outputs/apk/v2/app-armeabi-v7a-v2.apk`,
  **26,003,417 bytes**, SHA-256
  `fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2`,
  package `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, debug signer. Not
  installed.
- Swap behavior is source-level: with the option on and a fully loaded inset,
  the main selects the inset's canonical index first, and only a matching main
  `FILE_LOADED` hands the old main URL to the inset. A loading or failed inset
  shows a brief "not ready to swap" message with no recall fallback; option off
  keeps last-two recall even with an inset open; no inset keeps recall.
  Identities are memory-only and reset on source change, close or manual channel
  choice.

**Neither latest artifact was installed or launched.** The earlier 150-test `v2`
artifact was installed fresh and user-reported working on a newer Chromecast
(`192.168.64.12`), but it predates this feature and does not verify this code.
The runtime caveat remains: the JNI surface exposes no native
command-correlation token, so the app-owned load generation drops only callbacks
the app queued; it cannot prove native event identity. No swap, second-stream,
focus, audio, z-order or playback behavior was observed.

### Previous experimental second-stream build (previous, 2026-12-06)

Adds the Phase 1 in-app second-stream inset: `SecondStreamCoordinator`,
`PlayerProfile`/`PlayerRole`, `SecondStreamGeometry`/`SecondStreamTargets`, a
`SECOND_STREAM` menu level and browser mode, layout/strings, and JVM tests. The
review pass also fixed the inset surface z-order: it now calls only
`setZOrderMediaOverlay(true)`; the later `setZOrderOnTop(false)` call was
removed because it reset the sublayer to the main surface's default.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon --rerun-tasks
```

Result: `BUILD SUCCESSFUL`.

- Unit tests: **150 passed, 0 failed, 0 skipped, 18 suites** (pure JVM; not
  native, instrumented or device tests).
- Lint: **0 issues** (0 errors, 0 warnings).
- Artifact: `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk`,
  **25,918,293 bytes**, SHA-256
  `d33f682c6dd7bb2d4b1e0375e882a6dbde8fa5d5e79c5a97764681b86e89e6df`.
  It is a single-ABI `armeabi-v7a` debug APK with 10 `.so` files;
  `zipalign -c -P16 4` passed and `apksigner verify --print-certs` reported the
  V2 Android debug signer.

The bundled mpv 0.42 source confirms that `hwdec-software-fallback=no`
suppresses both the initial and post-failure software fallback, so an
unsupported secondary codec fails rather than falling back to CPU decoding.
This is a source-level property of the bundled library, not a device result.

**This stable build was not installed or launched.** The base double-Down build
(`25463dd`) was published but not installed, and the prototype including
double-Down was not installed either. No UI, control, playback, second-stream,
z-order, focus or memory behavior was tested, and no logs, screenshots or
preference files were read.

### `v2` side-by-side variant (2026-12-06)

This is the previous `v2` record, retained as history.

Adds an experimental `v2` build type that compiles the same sources into a
separate debuggable package so it can be installed beside the stable app. It
does not change the stable package, label, ABI splits or the 150-test stable
artifact above.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 --no-daemon --rerun-tasks
```

Result: `BUILD SUCCESSFUL` in **1m 2s**.

- Unit tests: **150 passed, 0 failed, 0 skipped, 18 suites** (pure JVM; the v2
  variant reuses the same tests as stable).
- Lint: **0 issues** (0 errors, 0 warnings).
- Artifact: `app/build/outputs/apk/v2/app-armeabi-v7a-v2.apk`,
  **25,920,469 bytes**, SHA-256
  `1b5212a871397967dc96c24b862b8e860d73e654d55a583f00f3686674871508`.
- Identity: package `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, label
  `mpv-droid-v2`, activity `dev.kdmn.mpvdroid.MainActivity`; launch component
  `dev.kdmn.mpvdroid.v2/dev.kdmn.mpvdroid.MainActivity`. The build is debuggable
  and debug-signed, not a production release. The namespace stays
  `dev.kdmn.mpvdroid`; the version code is intentionally the same as stable.
- The other v2 splits (`app-arm64-v8a-v2.apk` 28,484,301 bytes and
  `app-x86_64-v2.apk` 33,466,431 bytes) were produced but not installed or
  hashed further.

The `armeabi-v7a` v2 APK was installed **fresh** and launched to the foreground
(PID 9837) on the same Chromecast (`sabrina`, Android 14/API 34,
`armeabi-v7a`). Both packages were then present: stable `dev.kdmn.mpvdroid`
(version `0.1.0`, `firstInstallTime` 2026-12-01 20:06:54, `lastUpdateTime`
22:32:39, unchanged before and after) and `dev.kdmn.mpvdroid.v2` (version
`0.1.0-v2`, first install/update 2026-12-06 14:23:10). A convenience root copy,
`mpv-droid-v2-armeabi-v7a.apk`, was created without overwriting anything and its
hash matched the built artifact; it is ignored by `.gitignore` like other APKs.
No UI, control, playback, two-stream, focus or preference behavior was tested,
no preference files were read, and no logs or screenshots were collected. This
is an install/foreground-launch and package-coexistence result only.

The v2 launcher banner is generated by `scripts/make_v2_banner.sh`.
`bash -n scripts/make_v2_banner.sh` passed and
`bash scripts/make_v2_banner.sh --check` reported that the committed PNG
matches the rendered banner without writing to it. ShellCheck was not run
because it is not installed.

### Double-Down channel-recall build (historical, 2026-12-06)

Adds double-Down recall of the two most recent successfully loaded canonical
channels in bare playback, with pure timing and recall helpers plus JVM tests.
mpv, libmpv and their configuration are unchanged.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

Result: `BUILD SUCCESSFUL`.

- Unit tests: **136 passed, 0 failed, 0 skipped**.
- Lint: **0 issues** (0 errors, 0 warnings).
- Artifact: `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk`,
  **25,917,253 bytes**, SHA-256
  `bedab55a58ac3ea4617c626498d2f198a3f5ed5e834cf2f8d09251459288ed60`.

The same command was then rerun with `--rerun-tasks` (52 of 52 tasks executed)
to force fresh unit tests, lint and packaging. It again reported
`BUILD SUCCESSFUL`, 136 tests/0 failed/0 skipped, lint 0 issues, and produced the
identical `armeabi-v7a` artifact above. The APK was inspected to contain the
`recall_no_previous` string and the new `ChannelRecall`/`DoubleTapDownTracker`
classes, so it is the feature build.

The split build also produced `arm64-v8a` and `x86_64` artifacts; only the
`armeabi-v7a` identity was hashed. Packaging checks were run on that artifact:
`zipalign -c -P16 4` passed and `apksigner verify --print-certs` reported the
debug certificate as a V2 signer.

**This build was not installed or launched.** The previous 115-test four-fix
build remains the last installed artifact. No UI, control, playback or settings
behavior was tested for this build, and no logs, screenshots or preference files
were read.

### Four-fix build (previous, 2026-12-01)

This record covers the four-fix build: Back exit confirmation, overlay cleanup
before diagnostics, shared translucent side panels and fixed 52 dp transport
buttons. It is superseded by the double-Down build above and supersedes the
110-test grouped/picture/version/stats build below, which is retained as
history.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

Result: `BUILD SUCCESSFUL`.

- Unit tests: **115 passed, 0 failed, 0 skipped**.
- Lint: **0 issues** (0 errors, 0 warnings).
- Artifact: `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk`,
  **25,971,728 bytes**, SHA-256
  `a2bd0b2d92b05d8d86d1cbd1d34374c8c5f67e37869e80d826d3f0e4c0c60dcc`.

An independent verification forced fresh execution of the unit-test and lint
tasks; it reported **115 tests passed, 0 failed, 0 skipped** and **lint 0
issues**.

Only the `armeabi-v7a` identity was reported for this build. Packaging
re-checks (`zipalign`/`apksigner`) were not run for this build, so prior
packaging results are not claimed again.

**Deployment of this latest build succeeded.** `adb install -r` of the
25,971,728-byte `armeabi-v7a` artifact completed on the Chromecast (`sabrina`,
Android 14/API 34, `armeabi-v7a`, serial `192.168.64.47:45047`).
`firstInstallTime` stayed unchanged, so app data was preserved, and the
installed base APK SHA-256 matched the built artifact. The app was launched to
the foreground. No UI, visual, menu, control, playback or settings behavior was
tested, and no logs, screenshots or preference files were read. This is an
install/foreground-launch and artifact-identity result only, not a feature test.

### Prior grouped/picture/version/stats build (historical, 2026-12-01)

This record covers the completed implementation of the grouped channel browser,
right-side overlays, compact stats, picture settings, component-version list and
icon-only transport controls. It is superseded by the later builds above and is
retained as history.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Result: `BUILD SUCCESSFUL`.

- Unit tests: **110 passed, 0 failed**.
- Lint: **0 errors, 0 warnings**.
- Artifact: `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk`,
  **25,900,513 bytes**, SHA-256
  `b856232835743d0947a7af5c262323c3810c15190b57512e7ce0c9aa67b5dcb3`.

An independent verification reran the same tasks with fresh execution:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon --rerun-tasks --console=plain
```

Result: `BUILD SUCCESSFUL` in **42s**, **52 tasks executed**, **110 tests, 0
failed, 0 skipped**, lint **0 issues**. The repackaged APK above differs from the
interim 25,998,204-byte `e4799ee...` artifact only because ZIP entry order and
alignment changed: all **52 decompressed entries were verified identical**, so
there is no source drift. The `b8562328...` identity is authoritative for that
historical build; the `e4799ee...` identity is retained only as a superseded
interim artifact.

Only the `armeabi-v7a` identity was reported for this build. Packaging
re-checks (`zipalign`/`apksigner`) were not run for this build, so prior
packaging results are not claimed again.

**Deployment of that 110-test build succeeded (historical).** `adb install -r` of
the 25,900,513-byte `armeabi-v7a` artifact completed on the same Chromecast
(`sabrina`, Android 14/API 34, `armeabi-v7a`). `firstInstallTime` stayed
unchanged at 20:06:54, `lastUpdateTime` advanced to 21:59:36, and the app was
launched to the foreground with PID 24892. No UI, control, playback or settings
behavior was tested, and no logs, screenshots, preference files or URLs were
read. This is an install/foreground-launch result only, not a feature test. The
earlier 61-test deployment remains historical and does not apply here.

### Prior menu/diagnostics/seekbar build (historical, 2026-12-01)

This record covers the 61-test configurable playback-menu visibility, native
Stream information/Statistics windows and focusable-seekbar transport, including
the focus, lifecycle and error-handling fixes. It is separate from, and does not
replace, the earlier 42-test feature build above, and it is superseded by the
later builds above.

Command (from the repository root, with the user-local toolchain sourced):

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

Result: `BUILD SUCCESSFUL`.

- Unit tests: **61 passed, 0 failed**
  (`PlaybackDiagnostics 13`, `ContextMenuFeatures 6`, `CaPem 5`,
  `ChannelLabels 12`, `PlaybackControls 11`, `TrackListReader 7`,
  `UrlValidator 7`).
- Lint: **no issues** (0 errors, 0 warnings).

Artifact identity reported for this historical 61-test build:

| ABI | Artifact | Bytes | SHA-256 |
|---|---|---:|---|
| `armeabi-v7a` | `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk` | 25,859,053 | `430350FB1FBC23C343C9A7F18110414D56E343C11EC99E05B8481FDFED82F07C` |

Only the `armeabi-v7a` identity was reported for this build; the `arm64-v8a`
and `x86_64` artifacts were not measured here. Packaging re-checks
(`zipalign`/`apksigner`) were not run for this build, so prior packaging results
are not claimed again.

Deployment of this historical 61-test build was independently completed after
that build: `adb install -r` of the reported `armeabi-v7a` artifact succeeded
with data preserved (no clear/uninstall; `firstInstallTime` unchanged), and the
app was launched to the foreground on the identified Chromecast (`sabrina`,
Android 14/API 34, `armeabi-v7a`). No playback, settings, seekbar or track
runtime action was tested, and no UI logs, screenshots or preference files were
read. This is an install/foreground-launch result only, not a feature test, and
it does not cover the 110-test or later builds.

#### Superseded interim build (historical)

An interim build of this feature line was reported with `armeabi-v7a`
25,903,301 bytes and SHA-256
`A377476B04B1D7B69B032C84170EF00A2898ED4BE4512137FB1AA53C9D791B64`.
The 61-test build above (25,859,053 bytes,
`430350FB1FBC23C343C9A7F18110414D56E343C11EC99E05B8481FDFED82F07C`)
superseded it. The interim identity is retained only as history and must not be
used as the current artifact.

### Device identification and deployment (earlier 42-test build; no control test)

A read-only query identified the paired device:

| Item | Observed |
|---|---|
| Device | Chromecast `sabrina`, Android 14 / API 34 |
| `ro.product.cpu.abi` | `armeabi-v7a` |
| `ro.product.cpu.abilist` | `armeabi-v7a,armeabi` (**32-bit only**) |
| Data partition | ~4 GiB total, ~3 GiB used, ~0.9 GiB free (76% used) |

Therefore the installable artifact for this device in the earlier 42-test build
was `app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk` (25,834,818 bytes,
24.64 MiB). The deployment step reported installing **that** APK with
`adb install -r` and launching the app to the foreground on this device; the
existing saved preferences were preserved by the reinstall. No remote key,
transport overlay, track menu or playback behavior was exercised, so those
remain unverified. This describes the earlier 42-test build only; the final
build's install and foreground launch are recorded in its own section above.
A mismatched APK can be rejected by Android with
`INSTALL_FAILED_NO_MATCHING_ABIS`; do not assume a fallback. Installing is still
not evidence that any runtime control works.

## Fixture and documentation checks

| Check | Result |
|---|---|
| `python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py` | Passed |
| `python3 scripts/test_fixture_server.py` | Passed: 11 tests |
| `bash -n scripts/generate_test_media.sh` | Passed |
| ShellCheck on `scripts/generate_test_media.sh` | Not run: `shellcheck` is not installed |
| ffmpeg media generation | Not run: `ffmpeg` is not installed |
| Earlier TV playback controls feature build | Passed: `BUILD SUCCESSFUL`, 42 tests, 0 failed, lint 0; historical |
| Prior menu/diagnostics/seekbar build | Passed: `BUILD SUCCESSFUL`, 61 tests, 0 failed, lint no issues; `armeabi-v7a` 25,859,053 bytes; historical |
| Latest stable configurable double-Down stream-swap build | Passed: `BUILD SUCCESSFUL` in 51s; 173 tests per variant, 0 failed, 0 skipped (18 suites), lint 0 issues for both variants; stable `armeabi-v7a` 26,001,241 bytes, SHA-256 `c49c024d6af166eaeb69e122a6265a3a8773fd04b400ec327c9ce53482315094`; not installed; see above |
| Latest `v2` configurable double-Down stream-swap build | Passed: same combined `BUILD SUCCESSFUL` in 51s; 173 tests, 0 failed, 0 skipped (18 suites), lint 0 issues; `armeabi-v7a` 26,003,417 bytes, SHA-256 `fcb940d883abf435166da2c1a986f212fff29f3e9c89dca8408a2e15a5d88cb2`; package `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`, debug signer; not installed; see above |
| Previous stable experimental second-stream build (historical) | Passed: `BUILD SUCCESSFUL`, 150 tests, 0 failed, 0 skipped (18 suites), lint 0 issues; `armeabi-v7a` 25,918,293 bytes, SHA-256 `d33f682c6dd7bb2d4b1e0375e882a6dbde8fa5d5e79c5a97764681b86e89e6df`; `zipalign`/V2 debug signer passed; not installed |
| Previous `v2` side-by-side variant build (historical) | Passed: `BUILD SUCCESSFUL` in 1m 2s; 150 tests, 0 failed, 0 skipped (18 suites), lint 0 issues; `armeabi-v7a` 25,920,469 bytes, SHA-256 `1b5212a871397967dc96c24b862b8e860d73e654d55a583f00f3686674871508`; package `dev.kdmn.mpvdroid.v2`, version `0.1.0-v2`; installed fresh and launched; historical |
| `v2` banner script | `bash -n scripts/make_v2_banner.sh` passed; `--check` passed (committed PNG matches, no write); ShellCheck not run (not installed) |
| Double-Down channel-recall build (historical) | Passed: `BUILD SUCCESSFUL`, 136 tests, 0 failed, 0 skipped, lint 0 issues; `armeabi-v7a` 25,917,253 bytes; independent `--rerun-tasks` rerun matched; not installed; see above |
| Four-fix build (previous) | Passed: `BUILD SUCCESSFUL`, 115 tests, 0 failed, 0 skipped, lint 0 issues; `armeabi-v7a` 25,971,728 bytes; see above |
| Four-fix independent unit/lint verification | Passed: forced fresh execution, 115 tests/0 failed/0 skipped, lint 0 issues |
| Last installed stable build (four-fix) install/foreground launch | Passed: `adb install -r` of the 25,971,728-byte `armeabi-v7a` APK with `firstInstallTime` unchanged (data preserved); installed base APK SHA-256 matched that build; foreground launch confirmed. No feature/control exercise. The current 173-test stable and `v2` artifacts were not installed. |
| `v2` install/foreground launch and coexistence | Passed: fresh `adb install` of the 25,920,469-byte `armeabi-v7a` v2 APK, then foreground launch (PID 9837). Both `dev.kdmn.mpvdroid` (version `0.1.0`, first install 2026-12-01 20:06:54, last update 22:32:39, unchanged) and `dev.kdmn.mpvdroid.v2` (version `0.1.0-v2`, first install/update 2026-12-06 14:23:10) were present. No feature, playback or preference test. |
| Prior grouped/picture/version/stats build | Passed: `BUILD SUCCESSFUL`, 110 tests, 0 failed, 0 skipped, lint 0 issues; `armeabi-v7a` 25,900,513 bytes; historical |
| Prior 110-test independent `--rerun-tasks` verification | Passed: `BUILD SUCCESSFUL` 42s, 52 tasks executed, 110 tests/0 failed/0 skipped, lint 0; all 52 decompressed APK entries identical to the interim artifact; historical |
| Prior 110-test build install/foreground launch | Passed: `adb install -r` of the 25,900,513-byte `armeabi-v7a` APK with `firstInstallTime` unchanged (20:06:54) and `lastUpdateTime` 21:59:36; foreground launch PID 24892; historical. No feature/control exercise. |
| Prior 61-test build install/foreground launch | Passed: `adb install -r` of its `armeabi-v7a` APK with data preserved, then foreground launch on the Chromecast; historical. No feature/control exercise. |
| Earlier Android install/foreground launch | Passed for the earlier 42-test build: `adb install -r` of its `armeabi-v7a` APK and foreground launch, reported by the deployment step; saved preferences preserved. No remote/control exercise. |
| Emulator | Not run: KVM is not accessible to this user |

Without generated media, the server still runs, but `/media/...` playback
fixtures return 404. Media-dependent playback is **Blocked**, not Failed.

## Runtime status

No Android player control has been exercised for any build. The latest 173-test
stable and `v2` builds were **not** installed, nor was the previous 150-test
stable second-stream build or the 136-test double-Down build. The previous
115-test four-fix stable build was installed and launched to the foreground, as
were the prior 110-test and historical 61-test and 42-test APKs. The earlier
150-test `v2` variant was installed fresh and launched, and both packages
coexisted, but that is not a feature test. No remote key,
overlay, track, grouping, picture, version, diagnostics, exit-confirmation,
double-Down recall, second-stream, v2-coexistence UI or playback check was run,
and no logs, screenshots or preference files were read. The following are
**unverified** for the latest stable build and the v2 variant:

- the experimental second-stream inset: menu/submenu, previous/choose/close,
  browser selection mode, top-left 16:9 geometry, z-order and focus isolation,
  silent secondary audio, secondary failure isolation, close/reuse, Home/resume,
  release ordering and native-handle or memory behavior;
- that an unsupported secondary codec fails instead of using CPU decoding on a
  device, and that two simultaneous streams (let alone two 4K streams) work
  within provider, bandwidth and 32-bit memory limits;
- URL persistence across force-stop/process death, including a URL with a token;
- native playlist/channel loading from M3U/HLS, including relative references;
- TV remote focus, D-pad navigation, Back handling and retry;
- double-Down channel recall in bare playback, including timing, long holds,
  failed loads, same-channel retries, hidden groups and source resets;
- player Back Exit/Cancel confirmation, Cancel/Exit behavior, and browser Back
  returning to the stream without a player <-> browser loop;
- the transport overlay, long-press menu, track selection and Back layering;
- fixed 52 dp icon-button sizing, focus wrapping and the 48 dp minimum target;
- the right-side channel browser, uninterrupted playback behind it, and Back
  returning to the stream;
- supplemental group mapping, duplicate/reorder handling, `Ungrouped` fallback
  and group show/hide persistence;
- seekability handling for unseekable or unknown-duration streams;
- configurable menu visibility persistence and hide-all recovery;
- Settings entry points and Back layering, including group restore;
- Stream information/Statistics values, missing-value omission, menu/transport
  cleanup before the panel, absence of a lingering full-screen scrim, and ticker
  cancellation;
- compact stats values, units and unavailable markers;
- picture aspect/scale/zoom apply, persistence and picture-only reset;
- component version rows, runtime mpv/FFmpeg substitution and bundled fallback;
- seekbar touch/D-pad seeking and focus, including the timeline-to-buttons Down
  behavior versus the button-hides-transport case;
- any playback, menu, settings, seekbar, grouping, overlay, picture or version
  behavior of the latest build beyond the build/lint result;
- that the v2 app's own label, banner and empty preference store behave as
  described beyond the recorded install/launch and package listing, and that
  the two packages' saved URLs and credentials stay isolated in practice;
- HTTPS playback and platform-CA coverage, including the fail-closed path;
- actual device backup exclusion, logcat redaction, and playback behavior.

The manual checks in [TESTING.md](TESTING.md) remain unexecuted. A successful
build or lint result does not verify any of the runtime items above. The
install/foreground launches, including the latest ones, do not verify them
either.
