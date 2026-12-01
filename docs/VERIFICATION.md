# Verification record

Date: 2026-12-01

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

This universal artifact is **historical and obsolete** for the current build.
The copy in the repository root, `mpv-droid-debug.apk`, is deliberately
preserved with the same SHA-256 and must not be shipped as the current APK.
Gradle removed the stale `app/build/outputs/apk/debug/app-debug.apk` when the
split build ran; the split outputs below are the current artifacts.

### Current per-ABI split build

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

Convenience root copies were created without overwriting anything:
`mpv-droid-armeabi-v7a-debug.apk` and `mpv-droid-arm64-v8a-debug.apk`. They are
byte-identical to the corresponding `app/build` files above. `x86_64` has no
root copy.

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

### Device identification (no install or launch)

A read-only query identified the paired device:

| Item | Observed |
|---|---|
| Device | Chromecast `sabrina`, Android 14 / API 34 |
| `ro.product.cpu.abi` | `armeabi-v7a` |
| `ro.product.cpu.abilist` | `armeabi-v7a,armeabi` (**32-bit only**) |
| Data partition | ~4 GiB total, ~3 GiB used, ~0.9 GiB free (76% used) |

Therefore the only installable artifact for this device is
`app-armeabi-v7a-debug.apk` (24.60 MiB). The app was **not installed and not
launched**, and no runtime behavior has been tested. A mismatched APK can be
rejected by Android with `INSTALL_FAILED_NO_MATCHING_ABIS`; do not assume a
fallback. Installing remains a separate, explicitly requested step.

## Fixture and documentation checks

| Check | Result |
|---|---|
| `python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py` | Passed |
| `python3 scripts/test_fixture_server.py` | Passed: 11 tests |
| `bash -n scripts/generate_test_media.sh` | Passed |
| ShellCheck on `scripts/generate_test_media.sh` | Not run: `shellcheck` is not installed |
| ffmpeg media generation | Not run: `ffmpeg` is not installed |
| Android install/launch | Not run: device identified only; separate installer step |
| Emulator | Not run: KVM is not accessible to this user |

Without generated media, the server still runs, but `/media/...` playback
fixtures return 404. Media-dependent playback is **Blocked**, not Failed.

## Runtime status

No Android runtime check has been performed. The following are **unverified**:

- URL persistence across force-stop/process death, including a URL with a token;
- native playlist/channel loading from M3U/HLS, including relative references;
- TV remote focus, D-pad navigation, Back handling and retry;
- HTTPS playback and platform-CA coverage, including the fail-closed path;
- actual device backup exclusion, logcat redaction, and playback behavior.

The manual checks in [TESTING.md](TESTING.md) remain unexecuted. A successful
build or lint result does not verify any of the runtime items above.