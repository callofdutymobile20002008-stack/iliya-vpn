plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.iliya.vpn"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.iliya.vpn"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.2"
    }

    // Redmi Note 14 4G uses 64-bit ARM; package only its native ABI to avoid bundling unused x86/32-bit libraries.\n    defaultConfig {\n        ndk {\n            abiFilters += listOf("arm64-v8a")\n        }\n    }\n\n    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Official WireGuard tunnel library
    implementation("com.wireguard.android:tunnel:1.0.20260102")

    // Official AndroidLibXrayLite AAR is downloaded and checksum-verified in CI.
    implementation(files("libs/libv2ray.aar"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
}
