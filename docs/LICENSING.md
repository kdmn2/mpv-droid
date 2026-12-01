# Licensing risks and obligations

> This is a practical engineering summary, **not legal advice and not a
> compliance guarantee**. The repository has not been reviewed by counsel.
> Do not distribute an APK until the license and source-availability work
> below is actually complete.

**Current status:** the repository is private and no source has been pushed.
No app `LICENSE` has been selected. That is acceptable for private use only; it
does not authorize redistribution and is not a compliance claim.

## The short version

The app uses `dev.jdtech.mpv:libmpv:1.1.0`. The published AAR declares
**GPL-3.0-or-later**, and upstream describes the AAR's native binaries as
effectively GPL-3.0-or-later because they link GPL FFmpeg components. This is
not a permissive dependency that can be ignored because "we only use Maven".

Treat a distributed APK as a combined work that must satisfy
GPL-3.0-or-later, including corresponding source and notices. Private use avoids
that distribution step, but the app source license has not been selected, so
**the repository is not currently in a publicly distributable state** and no
GPL-compliance claim should be made.

## Verified/upstream facts

| Item | License / status | Source |
|---|---|---|
| libmpv AAR `dev.jdtech.mpv:libmpv:1.1.0` | POM: GNU GPL v3.0 or later | [Maven POM](https://repo1.maven.org/maven2/dev/jdtech/mpv/libmpv/1.1.0/libmpv-1.1.0.pom) |
| libmpv-android source repository | MIT for the repository source, but the bundled binaries are described upstream as GPL-3.0-or-later | [Upstream README](https://github.com/jarnedemeulemeester/libmpv-android), [v1.1.0 release](https://github.com/jarnedemeulemeester/libmpv-android/releases/tag/v1.1.0) |
| mpv 0.42.0 inside the AAR | GPL-2.0-or-later (upstream build notes) | [mpv](https://github.com/mpv-player/mpv) |
| FFmpeg 9.0.2 inside the AAR | GPL-3.0-or-later according to the AAR release notes | [FFmpeg legal](https://ffmpeg.org/legal.html) |

The upstream release notes state:

- the AAR bundles mpv 0.42.0 and FFmpeg 9.0.2;
- `libmpv.so` and FFmpeg are shared libraries, while several other libraries
  are statically linked into them;
- the effective license of the binaries in the AAR is GPL-3.0-or-later;
- apps distributing the AAR must comply with that license.

The repository source being MIT does **not** make the compiled AAR permissive.
The app depends on the compiled AAR and its native libraries.

## What distribution generally requires

If you convey the APK to others (including a public or internal release),
practically plan for:

1. **A compatible license for the app.** The simplest safe choice is to license
   the app's own source under GPL-3.0-or-later and include the full license
   text. Another GPL-3.0-or-later-compatible license may be possible, but do
   not improvise one. The repository currently has no app `LICENSE` file.
2. **Complete corresponding source.** Provide the source for the exact binary
   you distribute: app code, build files, wrapper configuration, any patches,
   and the scripts needed to build it. If you rely on a written offer for
   source, follow the GPL's requirements for that offer. "Source" is not just a
   link to an unrelated branch.
3. **Upstream source and notices.** Provide the corresponding source for the
   GPL/LGPL components as required, and preserve copyright and license notices.
   This includes the libmpv/mpv/FFmpeg versions actually bundled.
4. **License texts.** Include the applicable full license texts. This
   repository intentionally does not paste the GPL text because an authoritative
   copy should be taken from the upstream source at distribution time:
   [GPL-3.0](https://www.gnu.org/licenses/gpl-3.0.txt),
   [GPL-2.0](https://www.gnu.org/licenses/old-licenses/gpl-2.0.html).
5. **No extra restrictions.** Do not add terms that forbid the recipient from
   exercising GPL rights, and do not add DRM/anti-circumvention restrictions
   that conflict with the license.
6. **Installation information where applicable.** GPLv3 has rules for
   "User Products" and installation information. A TV/streaming device can
   raise questions here. Do not assume the APK-only case is automatically
   exempt; get advice if distributing on locked hardware.
7. **Notices for permissive components.** MIT/ISC/BSD/Zlib/Apache/curl-style
   components still require their notices and, for Apache-2.0, any NOTICE file
   supplied upstream. Do not delete them during packaging.
8. **Source for the native dependency build.** Since this app does not modify
   mpv, its own source is simpler, but the AAR's GPL/LGPL components still need
   corresponding source and notices. Confirm what the AAR publisher provides
   and what you must mirror or offer.

## Common misconceptions

- "It is only a Maven dependency, so we do not distribute it." The APK contains
  the native libraries; users receive them.
- "Dynamic linking avoids the GPL." Do not rely on that claim. The upstream
  project itself says the AAR binaries are effectively GPL-3.0-or-later.
- "The libmpv repository is MIT, so the AAR is MIT." The MIT license covers the
  repository source; the compiled binaries include GPL components.
- "We did not modify mpv, so there is nothing to publish." Unmodified upstream
  code still carries source/notice obligations, and your app plus build files
  still form the combined work you convey.
- "An internal-only build is automatically exempt." Distribution within a
  company or to testers may still be conveyance. Analyze the actual
  distribution, not the label.

## Static LGPL components

The AAR release notes say libplacebo and fribidi (LGPL-2.1-or-later) and other
libraries are statically linked into the shared libraries. LGPL static-linking
scenarios can require relinkable objects or source, but because the AAR's
effective license is GPL-3.0-or-later, the components are generally being
combined under GPL-compatible terms. Do not treat that as a substitute for
notices and source. Confirm the exact upstream build configuration if this
matters for your distribution.

## What to do next

Before any release:

- [ ] Choose and add the app license (likely GPL-3.0-or-later).
- [ ] Add the full GPL-3.0 text and any other required license texts.
- [ ] Complete [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) with the
      exact dependency set of the release build.
- [ ] Archive the exact source and build scripts used for the APK.
- [ ] Provide a source download/offer that satisfies the GPL.
- [ ] Verify no additional restrictions, DRM, or distribution terms conflict.
- [ ] Re-check notices when updating libmpv, AGP, or any dependency.
- [ ] Obtain legal review appropriate to the distribution.

Until those items are done, do not publish the APK or claim it is
GPL-compliant. The absence of a `LICENSE` file is a real blocker, not a
formality.