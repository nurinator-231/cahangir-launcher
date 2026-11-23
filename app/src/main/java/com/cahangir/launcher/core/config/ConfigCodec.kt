package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.LegacyDockCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** JSON encoding of [LauncherConfig]. Lenient on input so old, new and partially broken documents load. */
object ConfigCodec {
    val json = Json {
        ignoreUnknownKeys = true // newer fields from a newer app version
        coerceInputValues = true // unknown enum values / wrong nulls fall back to defaults
        encodeDefaults = true
        explicitNulls = false
    }

    /** @throws kotlinx.serialization.SerializationException or IllegalArgumentException when unreadable. */
    fun decode(text: String): LauncherConfig {
        val migrated = ConfigMigrations.migrate(json.parseToJsonElement(text).jsonObject)
        return json.decodeFromJsonElement(LauncherConfig.serializer(), migrated).sanitized()
    }

    fun encode(config: LauncherConfig): String = json.encodeToString(LauncherConfig.serializer(), config)
}

/** Step-wise JSON migrations: `steps[n]` upgrades a version-n document to version n+1. */
object ConfigMigrations {
    private val steps: Map<Int, (JsonObject) -> JsonObject> = emptyMap()
    // Example for the future:  2 to { doc -> JsonObject(doc + ("newField" to JsonPrimitive(...))) }

    fun migrate(document: JsonObject): JsonObject {
        var version = document["schemaVersion"]?.jsonPrimitive?.intOrNull ?: CURRENT_SCHEMA_VERSION
        var doc = document
        while (version < CURRENT_SCHEMA_VERSION) {
            doc = steps[version]?.invoke(doc) ?: doc
            version++
        }
        // A document from a *newer* version is read as-is (unknown keys are ignored).
        return JsonObject(doc + ("schemaVersion" to JsonPrimitive(maxOf(version, CURRENT_SCHEMA_VERSION))))
    }
}

/** 0.1.0 (schema 1) stored flat Preferences keys. This converts them into the structured config. */
object LegacyImport {
    data class Snapshot(
        val modules: String?,
        val dock: String?,
        val dockSize: Int?,
        val dockInitialized: Boolean?,
    )

    fun apply(base: LauncherConfig, legacy: Snapshot): LauncherConfig {
        val modules = legacy.modules
            ?.split(',')
            ?.mapNotNull { token ->
                val parts = token.split(':')
                val type = parts.getOrNull(0)?.let(ModuleType::fromKey) ?: return@mapNotNull null
                ModuleInstance(id = type.key, type = type.key, visible = parts.getOrNull(1) == "1")
            }
            ?.takeIf { it.isNotEmpty() }
        val home = modules?.let { parsed ->
            val missing = HomeLayout.defaultModules().filter { d -> parsed.none { it.type == d.type } }
            base.home.copy(modules = parsed + missing)
        } ?: base.home
        val dockApps: List<AppKey> = LegacyDockCodec.decode(legacy.dock)
        val dock = base.dock.copy(
            apps = dockApps.ifEmpty { base.dock.apps },
            maxApps = legacy.dockSize ?: base.dock.maxApps,
            initialized = legacy.dockInitialized ?: base.dock.initialized,
        )
        return base.copy(home = home, dock = dock, legacyImported = true).sanitized()
    }
}
