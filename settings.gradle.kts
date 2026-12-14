pluginManagement {
    repositories {
        google()
        // Google-hosted mirror of Maven Central to reduce 429 rate-limit failures.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        // Official JitPack distribution for the sing-box Android libbox AAR.
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "IliyaVPN"
include(":app")
