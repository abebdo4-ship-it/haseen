plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing reads the key from outside the repository: ~/.gradle/gradle.properties or environment
// variables (HASEEN_STORE_FILE, HASEEN_STORE_PASSWORD, HASEEN_KEY_ALIAS, HASEEN_KEY_PASSWORD). Without them the
// release APK is left unsigned. Updates must be signed with the same key, or Android refuses them.
fun secret(name: String): String? = providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull
val releaseStoreFile = secret("HASEEN_STORE_FILE")

android {
    namespace = "com.haseen.guard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.haseen.guard"
        minSdk = 28
        targetSdk = 35
        versionCode = 9
        versionName = "1.0.8"

        ndk {
            // Phones plus 64-bit emulators; drops rarely used 32-bit x86 to keep the APK smaller.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = secret("HASEEN_STORE_PASSWORD")
                keyAlias = secret("HASEEN_KEY_ALIAS") ?: "haseen"
                keyPassword = secret("HASEEN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Dev builds install next to the protected copy (as "حَصين تجريبي"), so testing never touches
            // the permanent one. Build with -Phaseen.mainId to update the protected copy itself.
            if (!providers.gradleProperty("haseen.mainId").isPresent) applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // BuildConfig.DEBUG keeps dev-only tools (the detection archive) out of release builds.
        buildConfig = true
    }
    androidResources {
        noCompress += "tflite"
    }
    // Leave out AGP's encrypted dependency report: only Google can read it, and F-Droid's scanner rejects it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.litert)
    implementation(project(":adb"))
    // TLS 1.3 with exported keying material for ADB pairing, without reaching into hidden platform APIs.
    implementation(libs.conscrypt.android)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
