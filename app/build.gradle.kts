plugins {
    id("com.android.application")
}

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
        versionCode = 1
        versionName = "0.1.0"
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