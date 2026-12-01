plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.videodownloader"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.videodownloader"
        minSdk = 24
        targetSdk = 37
        versionCode = 3
        versionName = "1.2"

        // yt-dlp (Python) and ffmpeg ship as native libraries; keep only the common CPU types
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the release APK can be installed directly
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    packaging {
        // youtubedl-android runs Python/ffmpeg from the extracted native library folder
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += "**/libc++_shared.so"
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    // VLC engine for the built-in player (plays almost any video/audio format)
    implementation(libs.libvlc)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
