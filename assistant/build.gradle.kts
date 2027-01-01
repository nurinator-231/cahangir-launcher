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
        versionName = "0.1." + (providers.environmentVariable("GITHUB_RUN_NUMBER").orNull ?: "0")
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

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests.all {
        it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
}

// No libraries on purpose: the app must open at once, stay small and hold little memory.
dependencies {
    testImplementation(libs.junit)
}
