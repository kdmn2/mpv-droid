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

### Initial app worker report

Command:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Reported outcome:

- `BUILD SUCCESSFUL`.
- Unit tests: **24 passed, 0 failed** — `CaPem 5`, `ChannelLabels 12`,
  `UrlValidator 7`.
- Lint: **0 errors, 0 warnings**.

### Independent builder rerun (final)

Command:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug \
  --no-daemon --rerun-tasks
```

Result:

- `BUILD SUCCESSFUL` in **33s**.
- Unit tests: **24 passed, 0 failed**.
- Lint: **0 errors, 0 warnings**.
- APK: **115,939,719 bytes (110.6 MiB)**, SHA-256
  `d7ac4755c2c3f463962578864e49a38f03072957fddc78b199fa08dc88d5df8e`.
- Packaging: all four ABIs present, 10 `.so` files per ABI;
  `zipalign -c -P16` passed.
- Decoded APK: `backup_rules` / `data_extraction_rules` references and their
  exclusion resources are present (all listed domains excluded).

The app worker's initial report and the independent rerun agree. No source
changes were made for the verification. The documentation worker did not run
Gradle and reports these results as received.

## Fixture and documentation checks

| Check | Result |
|---|---|
| `python3 -m py_compile scripts/fixture_server.py scripts/test_fixture_server.py` | Passed |
| `python3 scripts/test_fixture_server.py` | Passed: 11 tests |
| `bash -n scripts/generate_test_media.sh` | Passed |
| ShellCheck on `scripts/generate_test_media.sh` | Not run: `shellcheck` is not installed |
| ffmpeg media generation | Not run: `ffmpeg` is not installed |
| Android device | Not run: no device attached (`adb devices` empty) |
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