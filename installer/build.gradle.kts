import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/*
 * «مُثبِّت حَصين»: a small app that carries Haseen's release APK inside it and installs it through the
 * PackageInstaller session API, the way app stores do. Android 13+ restricts Accessibility only for apps
 * installed from a file (package source LOCAL_FILE / DOWNLOADED_FILE), so a Haseen installed this way can
 * have its guard switched on normally, on any phone, without a computer or a third-party app.
 */
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

fun secret(name: String): String? = providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull
val releaseStoreFile = secret("HASEEN_STORE_FILE")

android {
    namespace = "com.haseen.setup"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.haseen.setup"
        minSdk = 28
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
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
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
    androidResources {
        // The embedded APK is already compressed; storing it as-is lets it stream straight into the session.
        noCompress += "apk"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
}

/** Copies Haseen's signed release APK into the installer's assets as haseen.apk. */
abstract class EmbedHaseenApk : DefaultTask() {
    @get:InputFile
    abstract val apk: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun embed() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        apk.get().asFile.copyTo(File(out, "haseen.apk"), overwrite = true)
    }
}

val embedHaseenApk = tasks.register<EmbedHaseenApk>("embedHaseenApk") {
    dependsOn(":app:assembleRelease")
    // Without the signing key (CI) the app's release APK is written as app-release-unsigned.apk.
    val name = if (releaseStoreFile != null) "app-release.apk" else "app-release-unsigned.apk"
    apk.set(project(":app").layout.buildDirectory.file("outputs/apk/release/$name"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(embedHaseenApk, EmbedHaseenApk::outputDir)
    }
}
