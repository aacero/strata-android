package io.github.aacero.strata.data.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.doubleVal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.strataDataStore: DataStore<Preferences> by preferencesDataStore(name = "strata_prefs")

@Serializable
data class WidgetNodeEntry(
    val name: String,
    val backend: String,
    val connected: Boolean,
    val busy: Boolean,
    val tokS: Double = 0.0,
    val tempC: Double? = null,
)

@Serializable
data class WidgetSummary(
    val onlineCount: Int = 0,
    val totalCount: Int = 0,
    val busyCount: Int = 0,
    val totalTokS: Double = 0.0,
    val peakTempC: Double? = null,
    val totalPowerW: Double? = null,
    val demoMode: Boolean = false,
    val updatedAtSec: Double = 0.0,
    val nodes: List<WidgetNodeEntry> = emptyList(),
) {
    companion object {
        fun fromSnapshots(snapshots: List<StrataSnapshot>, demoMode: Boolean): WidgetSummary {
            val online = snapshots.filter { it.connected }
            val temps = online.mapNotNull { it.sysfsGpu?.tempC ?: it.hardware.doubleVal("gpu_temp") }
            val powers = online.mapNotNull { it.sysfsGpu?.powerW ?: it.hardware.doubleVal("gpu_power") }
            return WidgetSummary(
                onlineCount = online.size,
                totalCount = snapshots.size,
                busyCount = online.count { it.isBusy },
                totalTokS = online.sumOf { it.live.doubleVal("tok_s") ?: 0.0 },
                peakTempC = temps.maxOrNull(),
                totalPowerW = if (powers.isNotEmpty()) powers.sum() else null,
                demoMode = demoMode,
                updatedAtSec = System.currentTimeMillis() / 1000.0,
                nodes = snapshots.take(6).map { s ->
                    WidgetNodeEntry(
                        name = s.serverName,
                        backend = s.backend.displayLabel,
                        connected = s.connected,
                        busy = s.connected && s.isBusy,
                        tokS = s.live.doubleVal("tok_s") ?: 0.0,
                        tempC = s.sysfsGpu?.tempC ?: s.hardware.doubleVal("gpu_temp"),
                    )
                },
            )
        }
    }
}

data class StoredSettings(
    val servers: List<ServerConfig> = emptyList(),
    val pollIntervalSec: Float = 1.0f,
    val demoMode: Boolean = true,
    val showTailPanel: Boolean = true,
    val alertsEnabled: Boolean = false,
    val thermalThresholdC: Int = 82,
    val alertIntervalMin: Int = 15,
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
    private val keyAlertsEnabled = booleanPreferencesKey("alerts_enabled")
    private val keyThermalThreshold = intPreferencesKey("thermal_threshold_c")
    private val keyAlertIntervalMin = intPreferencesKey("alert_interval_min")
    private val keyWidgetSummary = stringPreferencesKey("widget_summary_json")

    private fun apiKeyPref(serverId: String) = stringPreferencesKey("tok_api_$serverId")
    private fun agentKeyPref(serverId: String) = stringPreferencesKey("tok_agent_$serverId")
    private fun jobsKeyPref(serverId: String) = stringPreferencesKey("tok_jobs_$serverId")
    private fun offlineStatePref(serverId: String) = booleanPreferencesKey("alert_offline_$serverId")
    private fun thermalStatePref(serverId: String) = booleanPreferencesKey("alert_thermal_$serverId")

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
            alertsEnabled = prefs[keyAlertsEnabled] ?: false,
            thermalThresholdC = prefs[keyThermalThreshold] ?: 82,
            alertIntervalMin = prefs[keyAlertIntervalMin] ?: 15,
        )
    }

    suspend fun getSettings(): StoredSettings = settingsFlow.first()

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
        newJobsToken: String? = null,
        clearJobsToken: Boolean = false,
    ) {
        context.strataDataStore.edit { prefs ->
            val current = prefs[keyServers]?.let {
                runCatching { json.decodeFromString<List<ServerConfig>>(it) }.getOrNull()
            }.orEmpty().toMutableList()

            val apiPref = apiKeyPref(config.id)
            val agentPref = agentKeyPref(config.id)
            val jobsPref = jobsKeyPref(config.id)

            when {
                clearApiKey -> prefs.remove(apiPref)
                !newApiKey.isNullOrBlank() -> prefs[apiPref] = tokenStore.encrypt(newApiKey.trim())
            }
            when {
                clearGpuAgentToken -> prefs.remove(agentPref)
                !newGpuAgentToken.isNullOrBlank() -> prefs[agentPref] = tokenStore.encrypt(newGpuAgentToken.trim())
            }
            when {
                clearJobsToken -> prefs.remove(jobsPref)
                !newJobsToken.isNullOrBlank() -> prefs[jobsPref] = tokenStore.encrypt(newJobsToken.trim())
            }

            val updated = config.copy(
                url = config.url.trim().trimEnd('/'),
                gpuAgentUrl = config.gpuAgentUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() },
                jobsUrl = config.jobsUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() },
                hasApiKey = !prefs[apiPref].isNullOrBlank(),
                hasGpuAgentToken = !prefs[agentPref].isNullOrBlank(),
                hasJobsToken = !prefs[jobsPref].isNullOrBlank(),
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
            prefs.remove(jobsKeyPref(serverId))
            prefs.remove(offlineStatePref(serverId))
            prefs.remove(thermalStatePref(serverId))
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

    suspend fun getJobsToken(serverId: String): String? {
        val prefs = context.strataDataStore.data.first()
        return tokenStore.decrypt(prefs[jobsKeyPref(serverId)])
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

    suspend fun setAlertsEnabled(enabled: Boolean) {
        context.strataDataStore.edit { it[keyAlertsEnabled] = enabled }
    }

    suspend fun setThermalThresholdC(tempC: Int) {
        context.strataDataStore.edit { it[keyThermalThreshold] = tempC.coerceIn(60, 105) }
    }

    suspend fun setAlertIntervalMin(minutes: Int) {
        context.strataDataStore.edit { it[keyAlertIntervalMin] = minutes.coerceIn(15, 180) }
    }

    suspend fun getAlertFlags(serverId: String): Pair<Boolean, Boolean> {
        val prefs = context.strataDataStore.data.first()
        return (prefs[offlineStatePref(serverId)] ?: false) to (prefs[thermalStatePref(serverId)] ?: false)
    }

    suspend fun setAlertFlags(serverId: String, offline: Boolean, thermal: Boolean) {
        context.strataDataStore.edit { prefs ->
            prefs[offlineStatePref(serverId)] = offline
            prefs[thermalStatePref(serverId)] = thermal
        }
    }

    suspend fun saveWidgetSummary(summary: WidgetSummary) {
        context.strataDataStore.edit { prefs ->
            prefs[keyWidgetSummary] = json.encodeToString(summary)
        }
    }

    suspend fun loadWidgetSummary(): WidgetSummary {
        val prefs = context.strataDataStore.data.first()
        val raw = prefs[keyWidgetSummary] ?: return WidgetSummary()
        return runCatching { json.decodeFromString<WidgetSummary>(raw) }.getOrDefault(WidgetSummary())
    }
}
