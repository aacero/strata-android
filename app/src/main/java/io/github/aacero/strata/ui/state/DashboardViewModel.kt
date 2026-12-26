package io.github.aacero.strata.ui.state

import android.app.Application
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.aacero.strata.alerts.AlertNotifier
import io.github.aacero.strata.alerts.AlertScheduler
import io.github.aacero.strata.data.config.ServerRepository
import io.github.aacero.strata.data.config.TomlServerExporter
import io.github.aacero.strata.data.config.TomlServerImporter
import io.github.aacero.strata.data.config.WidgetSummary
import io.github.aacero.strata.widget.StrataFleetWidget
import io.github.aacero.strata.data.demo.DEMO_SERVERS
import io.github.aacero.strata.data.demo.DemoFleetPoller
import io.github.aacero.strata.data.model.RequestItem
import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.network.ConnectionTestResult
import io.github.aacero.strata.data.network.FleetDataSource
import io.github.aacero.strata.data.network.FleetPoller
import io.github.aacero.strata.data.network.MAX_HISTORY_POINTS
import io.github.aacero.strata.data.network.ServerPoller
import io.github.aacero.strata.data.model.doubleVal
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ActiveSheet {
    data class RequestDetail(val item: RequestItem) : ActiveSheet
    data class ExpandedChart(
        val title: String,
        val data: List<Float>,
        val unit: String,
        val minColor: Color,
        val maxColor: Color,
        val accentColor: Color,
    ) : ActiveSheet
    data object Events : ActiveSheet
    data object Help : ActiveSheet
    data object PollSettings : ActiveSheet
}

data class DashboardUiState(
    val configuredServers: List<ServerConfig> = emptyList(),
    val activeServers: List<ServerConfig> = emptyList(),
    val snapshots: List<StrataSnapshot> = emptyList(),
    val fleetHistTokS: List<Float> = emptyList(),
    val demoMode: Boolean = true,
    val paused: Boolean = false,
    val pollIntervalSec: Float = 1.0f,
    val showTailPanel: Boolean = true,
    val isRefreshing: Boolean = false,
    val showSettingsScreen: Boolean = false,
    val activeSheet: ActiveSheet? = null,
    val selectedPage: Int = 0, // 0 = Fleet (when 2+ servers) or Node 0 (when 1 server)
    val alertsEnabled: Boolean = false,
    val thermalThresholdC: Int = 82,
    val alertIntervalMin: Int = 15,
    val toastMessage: String? = null,
    val loaded: Boolean = false,
) {
    val isMulti: Boolean get() = activeServers.size > 1
    val currentSnapshot: StrataSnapshot?
        get() {
            if (snapshots.isEmpty()) return null
            val idx = if (isMulti) (selectedPage - 1).coerceIn(0, snapshots.lastIndex) else 0
            return snapshots.getOrNull(idx)
        }
}

class DashboardViewModel(
    application: Application,
    private val repository: ServerRepository,
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    private var dataSource: FleetDataSource? = null
    private var dataSourceKey: String? = null
    private val pollMutex = Mutex()
    private val fleetTokHistory = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private var lastWidgetPushMs = 0L

    init {
        viewModelScope.launch {
            repository.settingsFlow.collect { stored ->
                val effectiveDemo = stored.demoMode
                val activeList = if (effectiveDemo) DEMO_SERVERS else stored.servers
                val key = buildSourceKey(effectiveDemo, stored.servers)

                if (key != dataSourceKey) {
                    dataSourceKey = key
                    dataSource = if (effectiveDemo) {
                        DemoFleetPoller(DEMO_SERVERS)
                    } else if (stored.servers.isNotEmpty()) {
                        val tokens = stored.servers.associate { cfg ->
                            cfg.id to (repository.getApiKey(cfg.id) to repository.getGpuAgentToken(cfg.id))
                        }
                        val jobsTokens = stored.servers.associate { cfg ->
                            cfg.id to repository.getJobsToken(cfg.id)
                        }
                        FleetPoller(stored.servers, tokens, jobsTokens)
                    } else {
                        null
                    }
                    fleetTokHistory.clear()
                    _state.update { it.copy(snapshots = emptyList(), fleetHistTokS = emptyList(), selectedPage = 0) }
                }

                AlertScheduler.sync(
                    context = getApplication(),
                    enabled = stored.alertsEnabled && !effectiveDemo && stored.servers.isNotEmpty(),
                    intervalMinutes = stored.alertIntervalMin,
                )

                _state.update { current ->
                    val maxPage = if (activeList.size > 1) activeList.size else 0
                    current.copy(
                        configuredServers = stored.servers,
                        activeServers = activeList,
                        demoMode = effectiveDemo,
                        pollIntervalSec = stored.pollIntervalSec,
                        showTailPanel = stored.showTailPanel,
                        alertsEnabled = stored.alertsEnabled,
                        thermalThresholdC = stored.thermalThresholdC,
                        alertIntervalMin = stored.alertIntervalMin,
                        selectedPage = current.selectedPage.coerceIn(0, maxPage),
                        loaded = true,
                    )
                }

                // Trigger immediate poll whenever config/mode changes
                pollOnce()
            }
        }
    }

    private fun buildSourceKey(demo: Boolean, servers: List<ServerConfig>): String =
        if (demo) "demo" else servers.joinToString("|") {
            "${it.id}:${it.url}:${it.backend.key}:${it.gpuAgentUrl}:${it.jobsUrl}:${it.hasApiKey}:${it.hasGpuAgentToken}:${it.hasJobsToken}"
        }

    /**
     * Suspends polling while UI lifecycle is not STARTED (zero background battery drain).
     */
    suspend fun runPollingLoop() {
        while (true) {
            val st = _state.value
            if (st.loaded && !st.paused && !st.showSettingsScreen && dataSource != null) {
                pollOnce()
            }
            val delayMs = (_state.value.pollIntervalSec * 1000L).toLong().coerceIn(500L, 30_000L)
            delay(delayMs)
        }
    }

    fun refreshNow() {
        viewModelScope.launch { pollOnce(userInitiated = true) }
    }

    private suspend fun pollOnce(userInitiated: Boolean = false) {
        val src = dataSource ?: return
        if (!pollMutex.tryLock()) return
        try {
            if (userInitiated) _state.update { it.copy(isRefreshing = true) }
            val result = src.pollAll()
            val aggTok = result.filter { it.connected }.sumOf { it.live.doubleVal("tok_s") ?: 0.0 }.toFloat()
            if (fleetTokHistory.size >= MAX_HISTORY_POINTS) fleetTokHistory.removeFirst()
            fleetTokHistory.addLast(aggTok)
            _state.update { it.copy(snapshots = result, fleetHistTokS = fleetTokHistory.toList(), isRefreshing = false) }
            val nowMs = System.currentTimeMillis()
            if (userInitiated || nowMs - lastWidgetPushMs >= 10_000L) {
                lastWidgetPushMs = nowMs
                val summary = WidgetSummary.fromSnapshots(result, _state.value.demoMode)
                repository.saveWidgetSummary(summary)
                runCatching { StrataFleetWidget().updateAll(getApplication()) }
            }
        } finally {
            pollMutex.unlock()
        }
    }

    fun togglePause() {
        _state.update { it.copy(paused = !it.paused) }
    }

    fun setPollInterval(seconds: Float) {
        viewModelScope.launch { repository.setPollInterval(seconds) }
    }

    fun setDemoMode(enabled: Boolean) {
        viewModelScope.launch { repository.setDemoMode(enabled) }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setAlertsEnabled(enabled) }
    }

    fun setThermalThresholdC(tempC: Int) {
        viewModelScope.launch { repository.setThermalThresholdC(tempC) }
    }

    fun setAlertIntervalMin(minutes: Int) {
        viewModelScope.launch { repository.setAlertIntervalMin(minutes) }
    }

    fun sendTestAlert() {
        val ctx = getApplication<Application>()
        AlertNotifier.ensureChannel(ctx)
        AlertNotifier.notify(
            ctx,
            id = 9999,
            title = "STRATA test alert",
            body = "Offline and thermal notifications are active (threshold ${_state.value.thermalThresholdC}°C).",
        )
        _state.update { it.copy(toastMessage = "Sent test notification") }
    }

    fun exportToml(): String =
        TomlServerExporter.export(_state.value.configuredServers, _state.value.pollIntervalSec)

    fun toggleTailPanel() {
        val next = !_state.value.showTailPanel
        viewModelScope.launch { repository.setShowTailPanel(next) }
    }

    fun selectPage(page: Int) {
        _state.update { st ->
            val maxPage = if (st.isMulti) st.activeServers.size else 0
            st.copy(selectedPage = page.coerceIn(0, maxPage))
        }
    }

    fun openSettings() {
        _state.update { it.copy(showSettingsScreen = true) }
    }

    fun closeSettings() {
        _state.update { it.copy(showSettingsScreen = false) }
    }

    fun openSheet(sheet: ActiveSheet) {
        _state.update { it.copy(activeSheet = sheet) }
    }

    fun dismissSheet() {
        _state.update { it.copy(activeSheet = null) }
    }

    fun clearToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    fun upsertServer(
        config: ServerConfig,
        newApiKey: String?,
        clearApiKey: Boolean,
        newGpuAgentToken: String?,
        clearGpuAgentToken: Boolean,
        newJobsToken: String? = null,
        clearJobsToken: Boolean = false,
    ) {
        viewModelScope.launch {
            repository.upsertServer(
                config = config,
                newApiKey = newApiKey,
                clearApiKey = clearApiKey,
                newGpuAgentToken = newGpuAgentToken,
                clearGpuAgentToken = clearGpuAgentToken,
                newJobsToken = newJobsToken,
                clearJobsToken = clearJobsToken,
            )
            // Force token reload even when server ID/URL didn't change
            dataSourceKey = null
            _state.update { it.copy(toastMessage = "Saved ${config.name}") }
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            repository.deleteServer(serverId)
            dataSourceKey = null
        }
    }

    fun moveServer(serverId: String, delta: Int) {
        viewModelScope.launch {
            repository.moveServer(serverId, delta)
        }
    }

    suspend fun testConnection(
        config: ServerConfig,
        typedApiKey: String?,
        typedAgentToken: String?,
        typedJobsToken: String? = null,
    ): ConnectionTestResult {
        val apiKey = typedApiKey?.takeIf { it.isNotBlank() } ?: repository.getApiKey(config.id)
        val agentToken = typedAgentToken?.takeIf { it.isNotBlank() } ?: repository.getGpuAgentToken(config.id)
        val jobsToken = typedJobsToken?.takeIf { it.isNotBlank() } ?: repository.getJobsToken(config.id)
        val poller = ServerPoller(
            config = config,
            apiKey = apiKey,
            gpuAgentToken = agentToken,
            jobsToken = jobsToken,
        )
        return poller.testConnection()
    }

    fun importToml(rawToml: String): Result<List<String>> {
        return runCatching {
            val parsed = TomlServerImporter.parse(rawToml)
            viewModelScope.launch {
                val existing = _state.value.configuredServers
                repository.saveServers(existing + parsed.servers)
                parsed.intervalSec?.let { repository.setPollInterval(it) }
                repository.setDemoMode(false)
                _state.update { it.copy(toastMessage = "Imported ${parsed.servers.size} server(s)") }
            }
            parsed.warnings
        }
    }

    class Factory(
        private val application: Application,
        private val repository: ServerRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(application, repository) as T
        }
    }
}
