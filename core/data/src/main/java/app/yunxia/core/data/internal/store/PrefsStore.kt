package app.yunxia.core.data.internal.store

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.IOException

/** Shared JSON configuration: tolerant of fields/enum constants added or removed between versions. */
internal val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

/** The one Preferences DataStore of the app (settings, account metadata, favorites). */
internal class PrefsStore(context: Context) {
    private val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        migrations = listOf(DiscardUnownedUploadPath),
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { context.preferencesDataStoreFile("yunxia") },
    )

    /** Snapshot read once, synchronously, when the graph is created. */
    val initial: Preferences = runBlocking(Dispatchers.IO) { read() }

    suspend fun read(): Preferences = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .first()

    suspend fun edit(block: (MutablePreferences) -> Unit) {
        dataStore.edit { block(it) }
    }

    companion object {
        val SETTINGS = stringPreferencesKey("settings")
        val ACCOUNTS = stringPreferencesKey("accounts")
        fun historyKey(accountId: String) = stringPreferencesKey("history_$accountId")
        fun favoritesKey(accountId: String) = stringPreferencesKey("favorites_$accountId")
    }
}

/** Older releases persisted a single unscoped path. It is unsafe to assign it to any account. */
internal object DiscardUnownedUploadPath : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[PrefsStore.SETTINGS]?.contains("\"lastUploadLocation\"") == true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val raw = currentData[PrefsStore.SETTINGS] ?: return currentData
        val settings = runCatching { AppJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return currentData
        return currentData.toMutablePreferences().apply {
            this[PrefsStore.SETTINGS] = JsonObject(settings - "lastUploadLocation").toString()
        }
    }

    override suspend fun cleanUp() = Unit
}
