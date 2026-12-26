import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// One fixed signing key for debug builds, so a new APK installs as an UPDATE over the one on the phone.
// CI sets CAHANGIR_DEBUG_KEYSTORE to the keystore it restores from the DEBUG_KEYSTORE_BASE64 secret (and fails
// without it). Locally, without the variable, Gradle keeps using ~/.android/debug.keystore as before.
val fixedDebugKeystore: String? = providers.environmentVariable("CAHANGIR_DEBUG_KEYSTORE").orNull?.takeIf { it.isNotBlank() }

// "Hey Cahangir" voice wake (wake/): sherpa-onnx (k2-fsa, Apache-2.0) runs the Silero voice-activity model and the
// speaker-check model on the phone. It is not on Maven Central, so the exact release files are fetched once into
// .deps/ (gitignored) and checked against these SHA-256 sums; a changed or broken download fails the build.
// The speaker model (about 30 MB) is NOT bundled: the phone downloads and checks it during voice setup.
val depsDir = rootProject.layout.projectDirectory.dir(".deps").asFile
fun pinnedDownload(url: String, sha256: String, target: File): File {
    fun sha(f: File) = MessageDigest.getInstance("SHA-256").let { md ->
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }
    if (target.isFile && sha(target) == sha256) return target
    target.parentFile.mkdirs()
    val part = File(target.path + ".part")
    var connection = URI(url).toURL().openConnection() as HttpURLConnection
    var redirects = 0
    while (connection.responseCode in 300..399 && redirects++ < 5) {
        val next = connection.getHeaderField("Location")
        connection.disconnect()
        connection = URI(url).resolve(next).toURL().openConnection() as HttpURLConnection
    }
    check(connection.responseCode == 200) { "Download failed (${connection.responseCode}): $url" }
    connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
    val got = sha(part)
    check(got == sha256) { "Checksum mismatch for $url: expected $sha256, got $got" }
    part.renameTo(target)
    return target
}
val sherpaAar = pinnedDownload(
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar",
    "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc",
    File(depsDir, "sherpa-onnx-2.0.4.aar"),
)
val wakeAssets = File(depsDir, "wake-assets")
pinnedDownload(
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6",
    File(wakeAssets, "wake/silero_vad.onnx"),
)

android {
    namespace = "com.cahangir.launcher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cahangir.launcher"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        // The number of the CI build, so a report copied from the phone names the exact APK it came from.
        versionName = "0.1.0" + (providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.let { "-$it" } ?: "")
        // The phone is a Galaxy S25 (arm64). Keeping only arm64 native code keeps the voice engine at ~37 MB instead
        // of ~150 MB for all four CPU types.
        // The emulator in CI (device.yml) is x86_64: -Pcahangir.abi=x86_64 builds for that one instead, never for the phone.
        ndk { abiFilters += listOf(providers.gradleProperty("cahangir.abi").orNull ?: "arm64-v8a") }
    }

    sourceSets {
        getByName("main") { assets.srcDir(wakeAssets) }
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
        // The everyday phone build: as fast as release (not debuggable, R8-optimised, ART compiles it ahead of time
        // from the baseline profile in src/main/baseline-prof.txt), but signed with the same fixed debug key, so it
        // installs as an UPDATE over the debug APK on the phone and keeps all launcher data. Names are not
        // obfuscated (proguard-fast.pro), so crash logs stay readable. Debug builds stay for development only: a
        // debuggable Compose app runs several times slower and makes every tap feel late.
        create("fast") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            matchingFallbacks += listOf("release")
            proguardFiles("proguard-fast.pro")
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
            // The whole reason of a failure in the build log, not only its line.
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            // Renders draw text and glass as the phone's GPU path does.
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            // Live-backend integration test (CahangirAI scripts/integration-test.sh passes these).
            it.systemProperty("cahangir.testServer", (project.findProperty("cahangir.testServer") ?: "").toString())
            it.systemProperty("cahangir.testAdmin", (project.findProperty("cahangir.testAdmin") ?: "").toString())
            it.systemProperty("cahangir.testOwner", (project.findProperty("cahangir.testOwner") ?: "").toString())
        }
    }
}

// The Compose compiler's R8 mapping step downloads an extra artifact (compose-group-mapping) for every release-type
// build; Maven Central often answers CI with HTTP 429 for it, which failed the fast build. It only adds Compose group
// names to the R8 mapping file, and the fast build is not obfuscated anyway.
composeCompiler {
    includeComposeMappingFile.set(false)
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
    implementation(files(sherpaAar))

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
