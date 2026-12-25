package io.github.aacero.strata.data.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.aacero.strata.data.model.ServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.strataDataStore: DataStore<Preferences> by preferencesDataStore(name = "strata_prefs")

data class StoredSettings(
    val servers: List<ServerConfig> = emptyList(),
    val pollIntervalSec: Float = 1.0f,
    val demoMode: Boolean = true,
    val showTailPanel: Boolean = true,
)

class ServerRepository(
    private val context: Context,
    private val tokenStore: TokenStore = TokenStore(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val keyServers = stringPreferencesKey("servers_json")
    private val keyInterval = floatPreferencesKey("poll_interval_sec")
    private val keyDemo = booleanPreferencesKey("demo_mode")
    private val keyShowTail = booleanPreferencesKey("show_tail_panel")

    private fun apiKeyPref(serverId: String) = stringPreferencesKey("tok_api_$serverId")
    private fun agentKeyPref(serverId: String) = stringPreferencesKey("tok_agent_$serverId")

    val settingsFlow: Flow<StoredSettings> = context.strataDataStore.data.map { prefs ->
        val serversJson = prefs[keyServers]
        val servers = if (serversJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<ServerConfig>>(serversJson) }.getOrDefault(emptyList())
        }
        val demoDefault = servers.isEmpty()
        StoredSettings(
            servers = servers,
            pollIntervalSec = prefs[keyInterval] ?: 1.0f,
            demoMode = prefs[keyDemo] ?: demoDefault,
            showTailPanel = prefs[keyShowTail] ?: true,
        )
    }

    suspend fun saveServers(servers: List<ServerConfig>) {
        context.strataDataStore.edit { prefs ->
            prefs[keyServers] = json.encodeToString(servers)
        }
    }

    suspend fun upsertServer(
        config: ServerConfig,
        newApiKey: String? = null,
        clearApiKey: Boolean = false,
        newGpuAgentToken: String? = null,
        clearGpuAgentToken: Boolean = false,
    ) {
        context.strataDataStore.edit { prefs ->
            val current = prefs[keyServers]?.let {
                runCatching { json.decodeFromString<List<ServerConfig>>(it) }.getOrNull()
            }.orEmpty().toMutableList()

            val apiPref = apiKeyPref(config.id)
            val agentPref = agentKeyPref(config.id)

            when {
                clearApiKey -> prefs.remove(apiPref)
                !newApiKey.isNullOrBlank() -> prefs[apiPref] = tokenStore.encrypt(newApiKey.trim())
            }
            when {
                clearGpuAgentToken -> prefs.remove(agentPref)
                !newGpuAgentToken.isNullOrBlank() -> prefs[agentPref] = tokenStore.encrypt(newGpuAgentToken.trim())
            }

            val updated = config.copy(
                url = config.url.trim().trimEnd('/'),
                gpuAgentUrl = config.gpuAgentUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() },
                hasApiKey = !prefs[apiPref].isNullOrBlank(),
                hasGpuAgentToken = !prefs[agentPref].isNullOrBlank(),
            )
            val idx = current.indexOfFirst { it.id == updated.id }
            if (idx >= 0) current[idx] = updated else current.add(updated)
            prefs[keyServers] = json.encodeToString(current)
            if (current.isNotEmpty() && prefs[keyDemo] == null) {
                prefs[keyDemo] = false
            }
        }
    }

    suspend fun deleteServer(serverId: String) {
        context.strataDataStore.edit { prefs ->
            val current = prefs[keyServers]?.let {
                runCatching { json.decodeFromString<List<ServerConfig>>(it) }.getOrNull()
            }.orEmpty().filterNot { it.id == serverId }
            prefs[keyServers] = json.encodeToString(current)
            prefs.remove(apiKeyPref(serverId))
            prefs.remove(agentKeyPref(serverId))
        }
    }

    suspend fun moveServer(serverId: String, delta: Int) {
        context.strataDataStore.edit { prefs ->
            val list = prefs[keyServers]?.let {
                runCatching { json.decodeFromString<List<ServerConfig>>(it) }.getOrNull()
            }.orEmpty().toMutableList()
            val idx = list.indexOfFirst { it.id == serverId }
            val dst = idx + delta
            if (idx >= 0 && dst in list.indices) {
                val item = list.removeAt(idx)
                list.add(dst, item)
                prefs[keyServers] = json.encodeToString(list)
            }
        }
    }

    suspend fun getApiKey(serverId: String): String? {
        val prefs = context.strataDataStore.data.first()
        return tokenStore.decrypt(prefs[apiKeyPref(serverId)])
    }

    suspend fun getGpuAgentToken(serverId: String): String? {
        val prefs = context.strataDataStore.data.first()
        return tokenStore.decrypt(prefs[agentKeyPref(serverId)])
    }

    suspend fun setPollInterval(seconds: Float) {
        context.strataDataStore.edit { it[keyInterval] = seconds.coerceIn(0.5f, 30.0f) }
    }

    suspend fun setDemoMode(enabled: Boolean) {
        context.strataDataStore.edit { it[keyDemo] = enabled }
    }

    suspend fun setShowTailPanel(show: Boolean) {
        context.strataDataStore.edit { it[keyShowTail] = show }
    }
}
