plugins {
    id("com.android.application")
}

android {
    namespace = "com.nuclean.doteyes"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nuclean.doteyes"
        minSdk = 34 // Nothing's Glyph SDK needs Android 14+
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
