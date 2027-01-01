plugins {
    alias(libs.plugins.android.application)
}

// The same fixed key as the launcher's (see app/build.gradle.kts), so a new APK installs over the old one.
val fixedDebugKeystore: String? = providers.environmentVariable("CAHANGIR_DEBUG_KEYSTORE").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.cahangir.asistan"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cahangir.asistan"
        // 33: the opening is drawn with RuntimeShader (AGSL).
        minSdk = 33
        targetSdk = 37
        versionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 1
        versionName = "0.2." + (providers.environmentVariable("GITHUB_RUN_NUMBER").orNull ?: "0")
    }

    defaultConfig {
        // The user's phone is arm64. The emulator's own build (-Pwalk) carries the emulator's processor instead and is never handed out.
        ndk { abiFilters += if (providers.gradleProperty("walk").isPresent) "x86_64" else "arm64-v8a" }
    }

    signingConfigs {
        getByName("debug") {
            if (fixedDebugKeystore != null) {
                storeFile = file(fixedDebugKeystore)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Telegram's own library, built from its source by .github/workflows/tdlib.yml; the build takes it from the branches lib/tdlib-<abi>.
    sourceSets["main"].jniLibs.srcDir("tdlib")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests.all {
        it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
}

// One library on purpose, for the model; it is not touched until the model is used. Everything else is plain Android, so that the app opens at once.
dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.0")
    testImplementation(libs.junit)
}
