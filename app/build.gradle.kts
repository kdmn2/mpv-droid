import com.android.build.api.variant.HostTestBuilder

plugins {
    id("com.android.application")
}

// Every commit gets a higher build number, which is what the in-app updater compares.
val buildNumber = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
    .standardOutput.asText.get().trim().toInt()

android {
    namespace = "dev.kdmn.mpvdroid"
    compileSdk = 37
    // AGP 9.5 defaults to build-tools 36.0.0; pin the installed 37.0.0 instead
    // of pulling a second build-tools install. Verified against SDK 37.0.
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.kdmn.mpvdroid"
        minSdk = 26
        targetSdk = 37
        versionCode = buildNumber
        versionName = "0.2.$buildNumber"
    }

    // "v2" is an experimental, side-by-side variant of the same sources. It
    // installs as a separate package (dev.kdmn.mpvdroid.v2), has its own app
    // label/banner and private preferences, and can be installed next to the
    // stable dev.kdmn.mpvdroid app on one device. It is debuggable and not a
    // production/release build; the stable package, label and ABI splits are
    // unchanged. The versionCode is intentionally the same as stable because
    // Android compares versionCode only within one package name.
    buildTypes {
        create("v2") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".v2"
            versionNameSuffix = "-v2"
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            // Fall back to debug for any dependency/build-type-specific setup.
            matchingFallbacks += listOf("debug")
        }
    }

    // The prebuilt AAR ships all four ABIs. Do not use ndk.abiFilters here:
    // with AGP, filters plus splits conflict and a filter-only build produces
    // one universal APK with every native library (~110 MiB). Instead, emit one
    // APK per supported ABI. x86 is omitted because it is not a practical
    // target for the current TV/phone builds; x86_64 remains for emulators.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("dev.jdtech.mpv:libmpv:1.1.0")
    testImplementation("junit:junit:4.13.2")
}

// AGP 9 only creates host-test components for variants that opt in. The debug
// variant keeps its implicit unit-test component; enable one for the extra "v2"
// build type so `:app:testV2UnitTest` exists alongside `:app:lintV2` and
// `:app:assembleV2`.
androidComponents {
    beforeVariants(selector().withBuildType("v2")) { variantBuilder ->
        variantBuilder.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}