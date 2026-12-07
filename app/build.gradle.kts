plugins {
    id("com.android.application")
}

// Build number = GitHub Actions run number, so the Update button can tell
// which build is newer. Local builds count as build 1.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.nuclean.doteyes"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nuclean.doteyes"
        minSdk = 34 // Nothing's Glyph SDK needs Android 14+
        targetSdk = 35
        versionCode = buildNumber
        versionName = "build $buildNumber"
    }

    // Same key for every build, so updates install over the old version.
    // (A hobby key kept in the repo — fine for a personal sideloaded app.)
    signingConfigs {
        create("shared") {
            storeFile = file("doteyes.keystore")
            storePassword = "doteyes"
            keyAlias = "doteyes"
            keyPassword = "doteyes"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Nothing's Glyph Matrix SDK (.aar) goes in app/libs/ — any file name works.
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))

    // Keeps the Kotlin libraries that CameraX/ML Kit pull in on one version
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:2.0.21"))

    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.annotation:annotation-experimental:1.4.1")

    // Front camera
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")

    // On-device face tracking (smile, eyes open, head angles) — works offline
    implementation("com.google.mlkit:face-detection:16.1.7")
}
