// ADB client used by Haseen to set up fortress mode from the phone itself, over Android 11+ Wireless debugging,
// without a computer. Vendored from LibADB Android (GPL-3.0-or-later OR Apache-2.0,
// https://github.com/MuntashirAkon/libadb-android, v3.1.1) and the pure-Java SPAKE2 of spake2-java
// (LGPL-3.0, https://github.com/MuntashirAkon/spake2-java), instead of their JitPack builds.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.muntashirakon.adb"
    compileSdk = 35

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // Third-party code kept as published.
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    api(libs.bouncycastle)
    testImplementation(libs.junit)
}
