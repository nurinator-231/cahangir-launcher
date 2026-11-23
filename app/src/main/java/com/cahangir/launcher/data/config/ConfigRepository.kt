package com.cahangir.launcher.data.config

import android.content.Context
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.cahangir.launcher.core.config.ConfigCodec
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LegacyImport
import com.cahangir.launcher.data.prefs.LauncherPreferences
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

private object LauncherConfigSerializer : Serializer<LauncherConfig> {
    override val defaultValue = LauncherConfig()

    override suspend fun readFrom(input: InputStream): LauncherConfig = try {
        ConfigCodec.decode(input.readBytes().decodeToString())
    } catch (e: IllegalArgumentException) { // SerializationException is a subclass
        throw CorruptionException("Unreadable launcher config", e)
    }

    override suspend fun writeTo(t: LauncherConfig, output: OutputStream) {
        output.write(ConfigCodec.encode(t).encodeToByteArray())
    }
}

/**
 * Persists [LauncherConfig] as one JSON document (`files/datastore/launcher_config.json`).
 * Writes are atomic (DataStore). An unreadable file is replaced by defaults instead of crashing.
 */
class ConfigRepository(context: Context, legacy: LauncherPreferences) {

    private val legacyMigration = object : DataMigration<LauncherConfig> {
        override suspend fun shouldMigrate(currentData: LauncherConfig) = !currentData.legacyImported
        override suspend fun migrate(currentData: LauncherConfig): LauncherConfig =
            legacy.readLegacyLayout()?.let { LegacyImport.apply(currentData, it) }
                ?: currentData.copy(legacyImported = true)
        override suspend fun cleanUp() = legacy.clearLegacyLayout()
    }

    private val store: DataStore<LauncherConfig> = DataStoreFactory.create(
        serializer = LauncherConfigSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { e ->
            Log.w("ConfigRepository", "Launcher config was corrupted; restoring defaults", e)
            LauncherConfig(legacyImported = true)
        },
        migrations = listOf(legacyMigration),
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { context.applicationContext.dataStoreFile("launcher_config.json") },
    )

    val config: Flow<LauncherConfig> = store.data

    suspend fun update(transform: (LauncherConfig) -> LauncherConfig) {
        store.updateData { transform(it).sanitized() }
    }

    suspend fun replace(config: LauncherConfig) {
        store.updateData { config.sanitized() }
    }
}
