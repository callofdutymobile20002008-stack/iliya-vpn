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
        // sing-box libbox Android bindings target API 24+.
        minSdk = 24
        targetSdk = 35
        versionCode = 9
        versionName = "2.3.1"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("SIGNING_KEYSTORE_PATH")
            storeFile = if (keystorePath.isNullOrBlank()) null else file(keystorePath)
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    // Package only the 64-bit ARM native engine used by modern Android phones.
    // This avoids bundling unused x86 and 32-bit native libraries.
    defaultConfig {
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")

    // sing-box native engine bindings. The VPN service/platform bridge is the next integration stage.
    implementation("com.github.singbox-android:libbox:1.14.7")
}
