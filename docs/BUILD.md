# Building and test setup (Linux)

> Status: an independent builder rerun of this tree reported `BUILD SUCCESSFUL`
> for debug assembly, unit tests and lint. See
> [VERIFICATION.md](VERIFICATION.md) for the command, APK identity and caveats.
> This document remains setup guidance; a rebuild in a different environment
> can still differ.

## Configured versions

| Component | Configured value | Source checked |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | Android Gradle plugin 9.5 release notes (2026-12-01): API 37 max, Gradle 9.6.0 minimum/default, JDK 17 minimum/default |
| Gradle | 9.9.3 | `services.gradle.org/versions/all` lists 9.9.3 as current; wrapper SHA-256 `4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b` |
| JDK | 21 | Used by the local toolchain; above AGP 9.5's documented minimum/default of 17. Build compatibility is not yet reported |
| `minSdk` | 26 | libmpv 1.1.0 release notes |
| `compileSdk` / `targetSdk` | **37** | Current `app/build.gradle.kts`; supported by AGP 9.5 |
| `buildToolsVersion` | 37.0.0 | Pinned in the current build file |
| `dev.jdtech.mpv:libmpv` | 1.1.0 | Maven Central POM (published 2026-11-15); bundled mpv 0.42.0 |

AGP 9.5 documents build-tools 36.0.0 as its default, but the current app build
pins `buildToolsVersion = "37.0.0"`, matching the local toolchain. Install
build-tools 37.0.0 (or update both the pin and the installed package together
after license review). Do not assume Gradle will silently substitute another
version.

## Disk and platform assumptions

- Linux x86_64 host for building.
- Several GB free: the user-local JDK + Android SDK is roughly 1.5 GB before
  Gradle distributions, dependency caches and build outputs. A 3 GB free
  `/tmp` is not enough for a durable install; use a persistent user directory
  or verify free space first with `df -h`.
- No root, no `sudo`, no system package installation.
- Network access is needed once for the JDK, SDK packages, Gradle distribution
  and Maven dependencies. Later builds can use existing caches.

## Reproducible user-local toolchain

The exact install method is up to the build operator. Keep everything under a
single user-owned directory, for example:

```bash
TOOLCHAIN_ROOT="$HOME/.local/opt/android-toolchain"
export JAVA_HOME="$TOOLCHAIN_ROOT/jdk"
export ANDROID_HOME="$TOOLCHAIN_ROOT/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$HOME/.gradle"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
```

`GRADLE_USER_HOME` may also live under `$TOOLCHAIN_ROOT` if you want the whole
setup self-contained. Adjust the paths to wherever the JDK and SDK actually
are; do not hardcode this example into project files.

### 1. JDK 21

Install a user-local JDK 21 (for example a vendor OpenJDK/Temurin 21 archive)
and verify the vendor's published checksum. Confirm it is the selected JDK:

```bash
"$JAVA_HOME/bin/java" -version
```

### 2. Android command-line tools and SDK

Install the Android command-line tools into:

```
$ANDROID_HOME/cmdline-tools/latest/
```

Use the official Android developer download. Then install only what is needed,
with an explicit SDK root:

```bash
sdkmanager --sdk_root="$ANDROID_HOME" \
  "platform-tools" \
  "platforms;android-37"
```

Add `"build-tools;37.0.0"` to match the pinned build configuration. Optional
emulator packages are not required for a command-line build.

### 3. Accept licenses deliberately

SDK licenses are a user decision. Review each prompt interactively:

```bash
sdkmanager --sdk_root="$ANDROID_HOME" --licenses
```

Do **not** pipe `yes` into this command, set an environment variable that
auto-accepts licenses, or copy a pre-accepted license file from another
machine. If license approval is unavailable in your environment, stop and ask
the owner; the build cannot be made reproducible by silently accepting terms.

### 4. Gradle wrapper

The repository includes the Gradle wrapper. The wrapper properties pin Gradle
9.9.3 and a SHA-256 checksum. Verify the wrapper reports the expected version:

```bash
./gradlew --version
```

The wrapper downloads into `GRADLE_USER_HOME`; that is expected. Do not replace
it with a system Gradle of a different version.

## Build commands

Run from the repository root once the toolchain is ready. The recorded pass is
in [VERIFICATION.md](VERIFICATION.md); reproduce with:

```bash
./gradlew --version
./gradlew :app:assembleDebug --no-daemon --stacktrace
ls -l app/build/outputs/apk/debug/*.apk
```

The debug variant emits a per-ABI split, not `app-debug.apk`:

| File | Target |
|---|---|
| `app-armeabi-v7a-debug.apk` | 32-bit-only ARM devices |
| `app-arm64-v8a-debug.apk` | 64-bit ARM userspaces; no 32-bit library fallback |
| `app-x86_64-debug.apk` | x86_64 emulator only |

`x86` is intentionally not packaged. There is no universal APK; a device
receives only the ABI it declares. Choosing incorrectly is not harmless:
Android can reject the install with `INSTALL_FAILED_NO_MATCHING_ABIS`.

Common checks after a successful debug build:

```bash
./gradlew :app:lintDebug --no-daemon
./gradlew :app:testDebugUnitTest --no-daemon
```

Do not treat a command in this document as executed. Record the actual result,
including failures, in the build log or task report. These host tasks build and
test JVM code; they do not run the Android app. For host, emulator and
adb-device test paths, including the fact that the JVM unit tests do not load
Android `libmpv`, see [TESTING.md](TESTING.md#linux-test-paths-and-host-checks).

### Experimental `v2` variant

The `v2` build type compiles the same sources into a separate debuggable package
so it can be installed beside the stable app. The stable debug tasks above are
unchanged; the v2 task names are `:app:testV2UnitTest`, `:app:lintV2` and
`:app:assembleV2`. Build and check it with:

```bash
./gradlew :app:testV2UnitTest :app:lintV2 :app:assembleV2 --no-daemon --rerun-tasks
ls -l app/build/outputs/apk/v2/*.apk
```

It emits one APK per ABI under `app/build/outputs/apk/v2/`:
`app-armeabi-v7a-v2.apk`, `app-arm64-v8a-v2.apk` and `app-x86_64-v2.apk`. There
is no universal APK. The application id is `dev.kdmn.mpvdroid.v2`, the label is
`mpv-droid-v2`, the version name is `0.1.0-v2`, and it is signed with the debug
key. This is a debug prototype, not a production release. Because it is a
different package, it has separate private preferences and does not inherit the
stable app's saved URL or credentials.

Install the split that matches the device's `abilist` and launch the fully
qualified component (the class name stays `dev.kdmn.mpvdroid.MainActivity`):

```bash
adb install -r app/build/outputs/apk/v2/app-armeabi-v7a-v2.apk
adb shell am start -n dev.kdmn.mpvdroid.v2/dev.kdmn.mpvdroid.MainActivity
```

Both packages can remain installed; uninstalling or updating one does not touch
the other's data. The v2 launcher banner is generated from the stable banner by
`scripts/make_v2_banner.sh`; it needs `rsvg-convert` and supports a read-only
`--check` mode:

```bash
bash -n scripts/make_v2_banner.sh
bash scripts/make_v2_banner.sh --check
```

The recorded v2 build/test/install result is in
[VERIFICATION.md](VERIFICATION.md#v2-side-by-side-variant-2026-12-06).

### Check the packaged ABIs

After a successful debug build, each split must contain exactly one `lib/`
ABI directory and 10 `.so` files:

```bash
for f in app/build/outputs/apk/debug/*.apk; do
  echo "== $f"
  unzip -l "$f" | grep 'lib/'
done
```

Expected: `app-armeabi-v7a-debug.apk` contains only `lib/armeabi-v7a/`,
`app-arm64-v8a-debug.apk` only `lib/arm64-v8a/`, and
`app-x86_64-debug.apk` only `lib/x86_64/`. The native libraries are stored
uncompressed (`extractNativeLibs=false`), which avoids a second extracted copy
in app data. A per-ABI APK is still not a measured installed-footprint claim:
ART compilation and app data add usage on top of the APK size.

### Check backup and logging settings

The built artifact should show backup disabled and no source URLs in logs.
Manifest-level check (path to `aapt2` depends on installed build-tools):

```bash
"$ANDROID_HOME/build-tools/37.0.0/aapt2" dump xmltree \
  --file AndroidManifest.xml app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk |
  grep -i allowBackup
```

The source manifest already declares `android:allowBackup="false"`,
`android:fullBackupContent="@xml/backup_rules"` and
`android:dataExtractionRules="@xml/data_extraction_rules"`; both rule files
exclude all domains. The decoded APK was reported to retain those references
and exclusion resources. This is not a runtime backup test. Logging and HTTPS checks are in
[TESTING.md](TESTING.md).

## Device and emulator notes

### Physical device is the primary target

```bash
adb devices -l
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.product.cpu.abilist
adb shell getprop ro.build.version.sdk
```

Do not assume a Chromecast or TV is arm64. A 64-bit CPU may run a 32-bit
Android userspace. Choose the APK from the queried `abilist`, not from the
device model or host CPU:

- `armeabi-v7a,armeabi` → `app-armeabi-v7a-debug.apk`
- `arm64-v8a,armeabi-v7a,...` → `app-arm64-v8a-debug.apk`
- `x86_64,...` → `app-x86_64-debug.apk` (emulator only)

The identified device is a Chromecast `sabrina` on Android 14 (API 34) that
reports **`armeabi-v7a,armeabi` only** (32-bit userspace). Its correct artifact
is therefore `app-armeabi-v7a-debug.apk`. The feature APK has been installed
and launched to the foreground on it; no control test has been run there.
Installing a mismatched split can fail with
`INSTALL_FAILED_NO_MATCHING_ABIS`; it is not a graceful fallback.

### Emulator is optional and blocked in this environment

An Android TV x86_64 system image is supported by the AAR's native libraries,
but:

- no emulator run has been attempted in this environment;
- `sdkmanager --list` on 2026-12-01 listed
  `system-images/android-36/android-tv/x86_64` (AVD package ID
  `system-images;android-36;android-tv;x86_64`) but no API 37 Android TV x86_64
  image, and listed the `emulator` package; neither the emulator nor an image
  was installed by the documentation worker;
- `/dev/kvm` is `root:kvm` with mode `660`, and the current user is not in the
  `kvm` group, so hardware acceleration is unavailable;
- fixing that requires an administrator to change group membership or device
  permissions. Do not use `sudo` for this without explicit approval. Software
  emulation is slow and is not a substitute for device validation.

Image discovery, KVM checks, AVD creation/launch, `adb reverse`/`10.0.2.2`
fallback and the ABI check are in
[TESTING.md](TESTING.md#android-tv-emulator-on-linux). Do not guess an API 37
TV image. If a physical device is unavailable, report the KVM blocker rather
than claiming emulator coverage.

## Optional local environment report

This is **not a project requirement** and must not be hardcoded in build files.
At the time this document was written, a tool worker reported:

- user-local root: `$HOME/.local/opt/android-toolchain` (on this machine,
  `/home/kidman/.local/opt/android-toolchain`);
- environment helper: `<root>/env.sh`;
- JDK 21.0.13.1+2;
- Gradle 9.9.3 wrapper checksum verified;
- AGP 9.5.3 available;
- SDK platform `android-37` (r02), build-tools 37.0.0, platform-tools 37.0.3.

That environment report is not a build result. The recorded app build pass is
in [VERIFICATION.md](VERIFICATION.md); device and runtime checks remain
unexecuted.

## Troubleshooting

| Symptom | Check |
|---|---|
| `JAVA_HOME`/version mismatch | `"$JAVA_HOME/bin/java" -version`, then `./gradlew --version` |
| SDK package missing | `sdkmanager --sdk_root="$ANDROID_HOME" --list_installed` |
| License error | Re-run `sdkmanager --licenses` interactively; do not auto-accept |
| Build-tools mismatch | Install the documented default or pin the installed version explicitly |
| Out of disk | `df -h`, prune old caches/build outputs deliberately |
| Emulator cannot start | Check `/dev/kvm` permissions and `id`; see blocker above |
| Native library load failure | Query device ABI and inspect packaged `lib/` directories |

Do not publish, commit, or deploy anything until the owner explicitly approves
it.