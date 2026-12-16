package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * The whole home setup as one JSON file the user keeps (Settings → General → Backup): the launcher config, the
 * Focus list of distracting apps, and which user profiles the apps belonged to. Pure (no Android), unit-tested.
 *
 * Restoring on another phone (or after a reinstall): app keys carry a user-profile serial number that differs
 * between devices, so the backup's main profile is mapped to this device's main profile, and a single other
 * profile (a work profile) to this device's other profile. Native widgets in the backup can't come back (their ids
 * belong to the system on the old install), so they are left out and counted; this phone's own widgets are kept.
 */
object LayoutBackup {
    const val FORMAT = "cahangir-launcher-layout"
    const val VERSION = 1

    /** What a restore gives back. [droppedWidgets] = native widgets that need adding again. */
    data class Restored(val config: LauncherConfig, val distracting: Set<String>, val droppedWidgets: Int)

    class InvalidBackup(message: String) : IllegalArgumentException(message)

    fun export(config: LauncherConfig, distracting: Set<String>, mainSerial: Long, otherSerials: List<Long>, createdAt: Long): String {
        val doc = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("createdAt", createdAt)
            put("mainSerial", mainSerial)
            put("otherSerials", JsonArray(otherSerials.distinct().filter { it != mainSerial }.map { JsonPrimitive(it) }))
            put("distracting", JsonArray(distracting.sorted().map { JsonPrimitive(it) }))
            put("config", ConfigCodec.json.encodeToJsonElement(LauncherConfig.serializer(), config))
        }
        return ConfigCodec.json.encodeToString(JsonElement.serializer(), doc)
    }

    /** @throws InvalidBackup when the text is not a Cahangir layout backup (or is from a newer, unknown format). */
    fun restore(text: String, mainSerial: Long, otherSerials: List<Long>, keepWidgets: List<HomeWidget> = emptyList()): Restored {
        val doc = try {
            ConfigCodec.json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw InvalidBackup("not JSON")
        }
        if ((doc["format"] as? JsonPrimitive)?.contentOrNull != FORMAT) throw InvalidBackup("not a layout backup")
        val version = (doc["version"] as? JsonPrimitive)?.longOrNull ?: throw InvalidBackup("no version")
        if (version > VERSION) throw InvalidBackup("newer backup format")
        val rawConfig = doc["config"] as? JsonObject ?: throw InvalidBackup("no config")

        val serials = serialMap(
            fromMain = (doc["mainSerial"] as? JsonPrimitive)?.longOrNull,
            fromOthers = (doc["otherSerials"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.longOrNull }.orEmpty(),
            toMain = mainSerial,
            toOthers = otherSerials.filter { it != mainSerial },
        )
        val remapped = remap(rawConfig, serials) as JsonObject
        val config = try {
            ConfigCodec.decode(ConfigCodec.json.encodeToString(JsonElement.serializer(), remapped))
        } catch (e: Exception) {
            throw InvalidBackup("unreadable config")
        }
        // This phone's own widgets stay (placed again in free space); the backup's can't be bound here.
        val kept = keepWidgets.map { it.id }.toSet()
        val dropped = config.home.widgets.count { it.id !in kept }
        val distracting = (doc["distracting"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { p -> p.isNotBlank() && p.length <= MAX_PACKAGE } }
            ?.take(MAX_DISTRACTING)?.toSet().orEmpty()
        val home = config.home.copy(widgets = keepWidgets.map { it.copy(col = -1, row = -1) }).sanitized()
        return Restored(config.copy(home = home), distracting, dropped)
    }

    /**
     * Backup profile serial → this device's: main to main, and the one other profile to the one other profile
     * (more than one on either side can't be matched safely, so those stay as they were and their apps won't show).
     */
    fun serialMap(fromMain: Long?, fromOthers: List<Long>, toMain: Long, toOthers: List<Long>): Map<Long, Long> = buildMap {
        if (fromMain != null && fromMain != toMain) put(fromMain, toMain)
        val others = fromOthers.distinct().filter { it != fromMain }
        if (others.size == 1 && toOthers.distinct().size == 1 && others[0] != toOthers[0]) put(others[0], toOthers[0])
    }

    /**
     * Rewrites the profile serial of every app key in [element]: AppKey objects (`packageName`, `className`,
     * `userSerial`) and encoded keys in strings (`package/class#serial`, also with an `app:`-style prefix).
     */
    fun remap(element: JsonElement, serials: Map<Long, Long>): JsonElement {
        if (serials.isEmpty()) return element
        return when (element) {
            is JsonObject -> {
                val serial = (element["userSerial"] as? JsonPrimitive)?.longOrNull
                if (serial != null && element.containsKey("packageName") && element.containsKey("className")) {
                    val to = serials[serial]
                    JsonObject(element.mapValues { (k, v) -> if (k == "userSerial" && to != null) JsonPrimitive(to) else remap(v, serials) })
                } else JsonObject(element.mapValues { (_, v) -> remap(v, serials) })
            }
            is JsonArray -> JsonArray(element.map { remap(it, serials) })
            is JsonPrimitive -> if (element.isString) JsonPrimitive(remapString(element.content, serials)) else element
        }
    }

    /** `[prefix]package/class#serial` with a mapped serial; any other text unchanged. */
    fun remapString(text: String, serials: Map<Long, Long>): String {
        val hash = text.lastIndexOf('#')
        if (hash < 0 || text.indexOf('/') !in 1 until hash) return text
        // Only real app keys: the part after the prefix must decode as one.
        val colon = text.indexOf(':').takeIf { it in 0 until text.indexOf('/') } ?: -1
        val prefix = text.substring(0, colon + 1)
        val key = AppKey.decode(text.substring(colon + 1)) ?: return text
        val to = serials[key.userSerial] ?: return text
        return prefix + key.copy(userSerial = to).encode()
    }

    private const val MAX_DISTRACTING = 500
    private const val MAX_PACKAGE = 255
}
