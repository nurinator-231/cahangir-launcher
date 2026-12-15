package com.cahangir.launcher.wake

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlinx.serialization.json.Json

/**
 * Where voice wake keeps its things, all inside this app's private storage (removed with the app):
 * - wake/profile.json: the MFCC templates and the voiceprint ([WakeProfile]). Never any recording.
 * - wake/speaker.onnx: the speaker-check model, downloaded once during setup and checked by SHA-256.
 * - SharedPreferences "cahangir_wake": whether listening is on, and where it listens ([WakeMode]).
 */
class WakeStore(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "wake")
    private val prefs = app.getSharedPreferences("cahangir_wake", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val speakerModel: File get() = File(dir, "speaker.onnx")
    private val profileFile get() = File(dir, "profile.json")

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false) && profileFile.isFile
        set(value) { prefs.edit().putBoolean(KEY_ENABLED, value).apply() }

    /** Where listening runs, chosen on the setup page; see [WakeMode]. */
    var mode: WakeMode
        get() = WakeMode.entries.firstOrNull { it.name == prefs.getString(KEY_MODE, null) } ?: WakeMode.BACKGROUND
        set(value) { prefs.edit().putString(KEY_MODE, value.name).apply() }

    fun profile(): WakeProfile? = runCatching { json.decodeFromString(WakeProfile.serializer(), profileFile.readText()) }.getOrNull()

    fun save(profile: WakeProfile) {
        dir.mkdirs()
        val tmp = File(dir, "profile.json.tmp")
        tmp.writeText(json.encodeToString(WakeProfile.serializer(), profile))
        tmp.renameTo(profileFile)
    }

    /** Forgets the voice: templates, voiceprint and the on/off switch. The downloaded model stays unless [model]. */
    fun delete(model: Boolean = false) {
        enabled = false
        profileFile.delete()
        if (model) speakerModel.delete()
    }

    fun speakerModelReady(): Boolean = speakerModel.isFile && speakerModel.length() == SPEAKER_MODEL_BYTES

    /**
     * Downloads the speaker-check model (CAM++ from 3D-Speaker, released by the sherpa-onnx project on GitHub,
     * Apache-2.0). Blocking: call off the main thread. Throws if the download fails or the checksum differs.
     */
    fun downloadSpeakerModel(onProgress: (Float) -> Unit) {
        if (speakerModelReady() && sha256(speakerModel) == SPEAKER_MODEL_SHA256) return
        dir.mkdirs()
        val part = File(dir, "speaker.onnx.part")
        val connection = URI(SPEAKER_MODEL_URL).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            connection.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress((done.toFloat() / SPEAKER_MODEL_BYTES).coerceAtMost(1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        val sum = sha256(part)
        if (sum != SPEAKER_MODEL_SHA256) {
            part.delete()
            error("checksum mismatch")
        }
        part.renameTo(speakerModel)
    }

    companion object {
        private const val KEY_MODE = "mode"
        private const val KEY_ENABLED = "enabled"
        const val SPEAKER_MODEL_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx"
        const val SPEAKER_MODEL_SHA256 = "98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5"
        const val SPEAKER_MODEL_BYTES = 29_596_979L
        const val VAD_ASSET = "wake/silero_vad.onnx"

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Where "Hey Cahangir" listens.
 *
 * - [BACKGROUND] (default, the user's choice on 2026-12-15: "Samsung-da da dinləsin"): on any screen, also over
 *   another home app, through [WakeService], a foreground service that Android requires to show a notification. It
 *   pauses while the screen is off to save the battery. Android only lets it start while Cahangir is in front, so after
 *   a restart of the phone Cahangir has to be opened once.
 * - [HOME_SCREEN]: only while the launcher's home screen is in front. Listening happens inside the
 *   launcher itself, so Android shows no notification (only its green microphone dot) and nothing runs once you open
 *   another app, open a launcher page or the screen turns off. See [HomeWake].
 */
enum class WakeMode { HOME_SCREEN, BACKGROUND }
