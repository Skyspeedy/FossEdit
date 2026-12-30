# FossEdit notices

Copyright (C) 2026 FossEdit contributors. Project-authored code and the original geometric icon are licensed **GPL-3.0-or-later**. This program is free software: you may redistribute and/or modify it under version 3 of the GNU General Public License, or (at your option) a later version. It is provided **without any warranty**, including merchantability or fitness for a particular purpose. See `LICENSE`.

Public source location: https://github.com/Skyspeedy/FossEdit (created after the owner's post-audit approval; check `PROGRESS.md` for actual build status). Each CI artifact's `SOURCE.txt` identifies its exact source commit. No production name/trademark clearance or F-Droid inclusion is claimed.

## Direct runtime components

- AndroidX Activity, Lifecycle, Compose and support libraries: Copyright the Android Open Source Project / respective AndroidX authors; Apache License 2.0. Source: https://android.googlesource.com/platform/frameworks/support/
- AndroidX Media3 (ExoPlayer, UI, Transformer, Effect and dependencies): Copyright the Android Open Source Project / ExoPlayer contributors; Apache License 2.0. Source: https://github.com/androidx/media
- Guava (Media3 encoder list interface): Copyright Google LLC and contributors; Apache License 2.0. Source: https://github.com/google/guava
- Kotlin standard library: Copyright JetBrains s.r.o. and Kotlin Programming Language contributors; Apache License 2.0. Source: https://github.com/JetBrains/kotlin
- kotlinx.coroutines: Copyright JetBrains s.r.o. and Kotlin Programming Language contributors; Apache License 2.0. Source: https://github.com/Kotlin/kotlinx.coroutines

The Apache 2.0 license is provided in `licenses/APACHE-2.0.txt` and copied to the APK as `assets/APACHE-2.0.txt`. Upstream packaged LICENSE/NOTICE resources are merged, not intentionally stripped. Upstream components retain their own copyrights/licenses; this notice does not relicense them.

## Build/test only

OpenJDK (GPL with Classpath Exception), Gradle (Apache 2.0), the Android build tools/plugin (upstream component licenses) and the pinned GitHub Actions build tools run on the host, not as app services. JUnit 4.13.2 (EPL-1.0) and its test dependencies are not packaged as app runtime code. Review the complete resolved dependency/license inventory again before the early public release; this direct-component list is not a claim that F-Droid has approved the build.

No music, stock videos, fonts, model weights, meme sounds or personal media are bundled. Android/system fonts and codecs are platform facilities. The app license does not automatically apply to the user's input or exported video content.
