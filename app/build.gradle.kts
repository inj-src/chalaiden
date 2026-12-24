plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.chalaiden.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.chalaiden.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.3.4"
        // ML Kit's bundled OCR ships a ~11MB native engine per ABI. Phones are ARM; the x86 copies only serve
        // emulators and cost ~22MB, so they are left out. (An x86 emulator can't install this build.)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Releases are signed with Chalaiden's own key. CI restores it from the "release" environment's
    // secrets (see .github/workflows/release.yml); a local release build without it is signed with the
    // debug key instead, so it still installs over a debug build for testing.
    signingConfigs {
        val store = System.getenv("SIGNING_KEYSTORE")?.takeIf { it.isNotBlank() }
        if (store != null) create("release") {
            storeFile = file(store)
            storeType = "PKCS12"
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "chalaiden"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }

    // Two builds of the same app. github: the one on GitHub Releases, with every way to answer bKash (root and
    // Shizuku too), its own update check and Share Chalaiden as an APK. play: for Google Play, which updates it
    // and doesn't allow root or shell helpers driving another app, so those ways, the update check and the
    // APK share are left out (see docs/play-store.md).
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "PLAY", "false")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "PLAY", "true")
        }
    }

    buildTypes {
        // Debug builds are signed with the debug key, so they get their own package and install beside the
        // release instead of over it (Android won't update an app with a different key). The class names
        // stay com.chalaiden.app.*, so adb component names need the full form, e.g.
        // com.chalaiden.app.debug/com.chalaiden.app.MainActivity.
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.savedstate:savedstate-ktx:1.3.0")

    // One Tap: the PIN is kept encrypted with a key that only a fingerprint unlocks. BiometricPrompt needs
    // a FragmentActivity; the explicit fragment keeps it in step with activity-compose.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.6")

    val camerax = "1.4.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Bundled model: works offline from first launch, no Play Services download.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Shizuku: the same shell-level helper as root, for phones without root (started over Wireless Debugging).
    val shizuku = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizuku")
    implementation("dev.rikka.shizuku:provider:$shizuku")

    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in unit tests; the real one, for History's file format.
    testImplementation("org.json:json:20240303")
    // On-device OCR checks against real card photos (ML Kit only runs on Android).
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
