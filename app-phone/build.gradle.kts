import java.util.Properties

plugins {
    id("brumi.android.application")
    id("brumi.android.compose")
    id("brumi.hilt")
    id("brumi.screenshot")
    id("brumi.serialization")
}

// Release signing for sideloading. Values come from local.properties or environment variables, never from git.
val localProps =
    Properties().apply {
        rootProject
            .file("local.properties")
            .takeIf { it.exists() }
            ?.inputStream()
            ?.use { load(it) }
    }

fun secret(name: String): String? = System.getenv(name) ?: localProps.getProperty(name)

android {
    namespace = "app.brumi"

    defaultConfig {
        applicationId = "app.brumi"
        // CI sets these: the commit count as version code (always rising), the tag as version name.
        versionCode = System.getenv("BRUMI_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("BRUMI_VERSION_NAME") ?: "0.1.0"
        // Map, search and routing servers. Defaults are public services until our own servers run (phase 2).
        buildConfigField(
            "String",
            "TILES_URL",
            "\"${secret("BRUMI_TILES_URL") ?: "https://tiles.openfreemap.org/planet"}\"",
        )
        buildConfigField(
            "String",
            "GLYPHS_URL",
            "\"${secret("BRUMI_GLYPHS_URL") ?: "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"}\"",
        )
        buildConfigField("String", "PHOTON_URL", "\"${secret("BRUMI_PHOTON_URL") ?: "https://photon.komoot.io"}\"")
        buildConfigField(
            "String",
            "VALHALLA_URL",
            "\"${secret("BRUMI_VALHALLA_URL") ?: "https://valhalla1.openstreetmap.de"}\"",
        )
    }

    signingConfigs {
        val storePath = secret("BRUMI_KEYSTORE_PATH")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = secret("BRUMI_KEYSTORE_PASSWORD")
                keyAlias = secret("BRUMI_KEY_ALIAS")
                keyPassword = secret("BRUMI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // The Brumi server (reports, traffic). In the emulator 10.0.2.2 is the computer running `server/`.
            buildConfigField("String", "BRUMI_URL", "\"${secret("BRUMI_SERVER_URL") ?: "http://10.0.2.2:8080"}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            // Phones and car head units run ARM; the x86 builds of MapLibre (some 27 MB) are only for emulators,
            // which use the debug build.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // Empty until our own server runs: reports and live traffic are then switched off.
            buildConfigField("String", "BRUMI_URL", "\"${secret("BRUMI_SERVER_URL") ?: ""}\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // The APK is downloaded from GitHub: the native libraries (MapLibre) go in compressed, which makes the download
    // some 8 MB smaller. Android unpacks them once when installing.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation(project(":app-car"))
    implementation(project(":core-model"))
    implementation(project(":core-theme"))
    implementation(project(":core-map"))
    implementation(project(":core-navigation"))
    implementation(project(":core-data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.androidx.test.core)
}
