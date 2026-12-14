plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// One fixed signing key for debug builds, so a new APK installs as an UPDATE over the one on the phone.
// CI sets CAHANGIR_DEBUG_KEYSTORE to the keystore it restores from the DEBUG_KEYSTORE_BASE64 secret (and fails
// without it). Locally, without the variable, Gradle keeps using ~/.android/debug.keystore as before.
val fixedDebugKeystore: String? = providers.environmentVariable("CAHANGIR_DEBUG_KEYSTORE").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.cahangir.launcher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cahangir.launcher"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        getByName("debug") {
            if (fixedDebugKeystore != null) {
                storeFile = file(fixedDebugKeystore)
                storePassword = providers.environmentVariable("CAHANGIR_DEBUG_STORE_PASSWORD").orNull ?: "android"
                keyAlias = providers.environmentVariable("CAHANGIR_DEBUG_KEY_ALIAS").orNull ?: "androiddebugkey"
                keyPassword = providers.environmentVariable("CAHANGIR_DEBUG_KEY_PASSWORD").orNull ?: "android"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Live-backend integration test (CahangirAI scripts/integration-test.sh passes these).
            it.systemProperty("cahangir.testServer", (project.findProperty("cahangir.testServer") ?: "").toString())
            it.systemProperty("cahangir.testAdmin", (project.findProperty("cahangir.testAdmin") ?: "").toString())
            it.systemProperty("cahangir.testOwner", (project.findProperty("cahangir.testOwner") ?: "").toString())
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.rhino)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.play.services.code.scanner)
    implementation(libs.zxing.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
