import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Build output stays out of the project folder. -Pglassenger.build=/some/where keeps the builds of two copies of the project apart.
layout.buildDirectory = File(providers.gradleProperty("glassenger.build").orNull ?: "${System.getProperty("user.home")}/Library/Caches/glassenger-build/app")

// The release key lies outside the repository. Only an app signed with it can be updated.
val releaseKey = Properties().apply {
    val file = providers.gradleProperty("releaseProps").orNull?.let(::File)
        ?: File(System.getProperty("user.home"), ".android/glassenger-release.properties")
    if (file.exists()) file.inputStream().use(::load)
}

android {
    namespace = "io.github.ducanhdz208.glassenger"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "io.github.ducanhdz208.glassenger"
        minSdk = 33 // Liquid Glass bends light with AGSL shaders, which need Android 13.
        targetSdk = 36
        versionCode = 65
        versionName = "2.1.0"
        // -PtryVersion=9.9.9 makes a newer one, for trying out an update.
        providers.gradleProperty("tryVersion").orNull?.let { versionName = it; versionCode = 9999 }
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "UPDATE_SERVER", "\"https://api.github.com\"")
    }

    signingConfigs {
        if (releaseKey.isNotEmpty()) create("release") {
            storeFile = File(releaseKey.getProperty("storeFile"))
            storePassword = releaseKey.getProperty("storePassword")
            keyAlias = releaseKey.getProperty("keyAlias")
            keyPassword = releaseKey.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without the key the APK stays unsigned. A key that everybody has must never stand in for it.
            signingConfig = signingConfigs.findByName("release")
        }
        // The release with made-up chats, for pictures and for measuring speed without an account.
        create("demo") {
            initWith(getByName("release"))
            applicationIdSuffix = ".demo"
            // It listens to the computer for trying things out, so it doesn't get the key that people's phones trust.
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            // A stand-in for GitHub on the computer, for trying out an update.
            buildConfigField("String", "UPDATE_SERVER", "\"http://127.0.0.1:8765\"")
        }
    }

    sourceSets.getByName("demo") { kotlin.directories.add("src/debug/kotlin") }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The engine is large; compressed, an update is a third of the download.
    packaging.jniLibs.useLegacyPackaging = true
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
    implementation(files("libs/engine.aar")) // made by engine/build.sh
    implementation(libs.androidx.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.backdrop)
    implementation(libs.kyant.shapes)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.coil.gif)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.video)
    implementation(libs.camera.view)
    implementation(libs.camera.extensions)
    implementation(libs.profileinstaller)
    implementation(libs.webkit)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)

    testImplementation("org.json:json:20250517")
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
