# Third-party notices

> **Not a compliance guarantee.** This file records known third-party
> components and their upstream licenses. It is not legal advice, it is not an
> exhaustive bill of materials for every future build, and it does not by
> itself satisfy any license. Verify the exact dependency set of the binary you
> distribute and obtain legal review where appropriate.

This repository is private and no source has been pushed. The app source has no
declared license, which is acceptable for private use only; it does not permit
redistribution or support a compliance claim. See
[docs/LICENSING.md](docs/LICENSING.md) before distributing anything.

## Primary dependency

### libmpv for Android

- Maven coordinate: `dev.jdtech.mpv:libmpv:1.1.0`
- Artifact: AAR (published 2026-11-15)
- Upstream: <https://github.com/jarnedemeulemeester/libmpv-android>
- Release notes: <https://github.com/jarnedemeulemeester/libmpv-android/releases/tag/v1.1.0>
- POM license declaration: **GNU General Public License v3.0 or later**
  (<https://repo1.maven.org/maven2/dev/jdtech/mpv/libmpv/1.1.0/libmpv-1.1.0.pom>)
- Repository source license: MIT (upstream `LICENSE`)
- Effective license of the published native binaries: **GPL-3.0-or-later**
  according to the upstream release notes, because the AAR links GPL FFmpeg
  components
- Bundled mpv: 0.42.0
- Bundled ABI native libraries: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`
  (observed in the published 1.1.0 AAR)
- Patches: upstream states "None" in the 1.1.0 release notes; this app does not
  patch mpv or the AAR

The app does not build or modify these native libraries. It links/loads the
published AAR.

## Bundled native components (from the upstream 1.1.0 release notes)

The upstream project lists the following versions and licenses for libraries
bundled in `libmpv.so` / the AAR. Keep this table aligned with the exact AAR
release when updating.

| Component | Version | License | Upstream/source |
|---|---|---|---|
| mpv | 0.42.0 | GPL-2.0-or-later | <https://github.com/mpv-player/mpv> |
| FFmpeg | 9.0.2 | GPL-3.0-or-later (per AAR release notes) | <https://ffmpeg.org/> / <https://ffmpeg.org/legal.html> |
| libplacebo | 7.387.0 | LGPL-2.1-or-later | <https://github.com/haasn/libplacebo> |
| libass | 0.17.5 | ISC | <https://github.com/libass/libass> |
| lua | 5.2.4 | MIT | <https://www.lua.org/license.html> |
| curl | 8.23.0 | curl license (MIT-like) | <https://curl.se/docs/copyright.html> |
| mbedtls | 3.6.7 | Apache-2.0 | <https://github.com/Mbed-TLS/mbedtls> |
| freetype | 2.15.0 | FreeType License (FTL) or GPL-2.0-or-later | <https://freetype.org/license.html> |
| fontconfig | 2.18.3 | fontconfig license (permissive) | <https://gitlab.freedesktop.org/fontconfig/fontconfig> |
| fribidi | 1.0.18 | LGPL-2.1-or-later | <https://github.com/fribidi/fribidi> |
| harfbuzz | 15.1.0 | Old MIT | <https://github.com/harfbuzz/harfbuzz> |
| libunibreak | 8.0 | Zlib | <https://github.com/adah1972/libunibreak> |
| dav1d | 1.5.4 | BSD-2-Clause | <https://code.videolan.org/videolan/dav1d> |
| libxml2 | 2.15.4 | MIT | <https://gitlab.gnome.org/GNOME/libxml2> |

Upstream notes that `libmpv.so` and the FFmpeg libraries are shared libraries,
while the remaining libraries are statically linked into them. Do not assume
that static linking removes notice or source obligations.

## Kotlin and build-time dependencies

- The AAR POM declares a transitive dependency on `org.jetbrains.kotlin:kotlin-stdlib:2.2.10`
  (Apache-2.0). The app's Kotlin plugin may resolve a different version.
- Android Gradle Plugin, Gradle, the Android SDK, and the JDK are build tools;
  they are not normally redistributed in the APK. This does not remove any
  notices required by libraries that do end up in the APK.
- The final app may resolve additional AndroidX/Kotlin libraries. **Those are
  not enumerated here.** Generate and review the release dependency report
  before publishing; this file must be updated with the exact set.

## License texts and links

Authoritative texts are maintained upstream. This repository does not copy the
GPL/LGPL texts; use the canonical sources when preparing a distribution:

- GPL-3.0: <https://www.gnu.org/licenses/gpl-3.0.txt>
- GPL-2.0: <https://www.gnu.org/licenses/old-licenses/gpl-2.0.html>
- LGPL-2.1: <https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html>
- Apache-2.0: <https://www.apache.org/licenses/LICENSE-2.0>
- MIT: <https://opensource.org/license/mit>
- ISC: <https://www.isc.org/licenses/>
- BSD-2-Clause: <https://opensource.org/license/bsd-2-clause>
- Zlib: <https://opensource.org/license/zlib>
- FreeType FTL: <https://freetype.org/license.html>
- curl license: <https://curl.se/docs/copyright.html>

If an upstream archive includes a `LICENSE`, `COPYING`, or `NOTICE` file,
preserve it with the distribution. Do not substitute this summary for the
actual license text.

## Redistribution obligations (practical summary)

- **GPL-3.0-or-later (the effective AAR/native bundle and the combined app):**
  provide the complete corresponding source for the conveyed binary, license
  text, copyright notices, and the scripts needed to build it; do not impose
  additional restrictions. GPLv3 installation-information rules may apply to
  locked TV/streaming hardware, so do not assume an APK-only distribution is
  automatically exempt.
- **GPL-2.0-or-later (mpv):** provide source and notices; the "or later" option
  permits GPLv3-compatible combination. Do not strip copyright notices.
- **LGPL-2.1-or-later (libplacebo, fribidi):** preserve notices and provide the
  applicable source. The AAR statically links some LGPL components; if you rely
  on LGPL relinking rights, confirm the upstream build details and provide what
  the license requires. The overall GPL-3.0-or-later treatment does not erase
  notice/source duties.
- **Apache-2.0 (mbedtls, Kotlin stdlib):** include the license, preserve any
  upstream `NOTICE`, and comply with patent/notice terms.
- **MIT / ISC / BSD-2-Clause / Zlib / curl / FTL:** preserve the copyright and
  permission notices and disclaimers supplied by the upstream project.

## Source availability

At minimum, a distributor should archive and make available:

- this app's source at the exact release revision, including build files;
- the Gradle wrapper and build instructions;
- the exact `dev.jdtech.mpv:libmpv:1.1.0` artifact/source provenance and any
  patch information (none are expected from this app);
- corresponding source for mpv 0.42.0 and FFmpeg 9.0.2 as required by their
  licenses, plus the other bundled components;
- all license and notice files.

The AAR's effective GPL-3.0-or-later status means a bare "source is on GitHub"
link is not necessarily sufficient if the published source does not correspond
to the distributed binary. Keep the release tag/build inputs identifiable.

## No warranty

The components are provided under their own licenses, without warranty from
their authors or from this repository. This notice does not alter those
licenses.