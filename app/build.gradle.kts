plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.faceoff"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.faceoff"
        minSdk = 28            // MediaPipe tasks-vision 1.5 needs 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            // R8 strips WorkDatabase's constructor (WorkManager comes in with the AI libraries) and the app then
            // crashes at launch. Size doesn't matter for a sideloaded demo, so release runs the same code as debug.
            isMinifyEnabled = false
            // Demo builds are sideloaded, so they use the debug key. Replace it before any store release.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    androidResources { noCompress += listOf("task", "litertlm") }
    packaging {
        resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties", "META-INF/{AL2.0,LGPL2.1}")
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-service:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    implementation("androidx.camera:camera-core:1.5.3")
    implementation("androidx.camera:camera-camera2:1.5.3")
    implementation("androidx.camera:camera-lifecycle:1.5.3")

    implementation("com.google.mediapipe:tasks-vision:1.5.0")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.0")

    implementation("io.ktor:ktor-server-cio:3.6.3")
    implementation("io.ktor:ktor-server-websockets:3.6.3")
    implementation("com.google.zxing:core:3.6.0")

    testImplementation("junit:junit:4.13.2")
}
