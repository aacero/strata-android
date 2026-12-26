package io.github.aacero.strata.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.github.aacero.strata.alerts.AlertNotifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.model.POLL_INTERVALS_SEC
import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.network.ConnectionTestResult
import io.github.aacero.strata.ui.components.SectionCard
import io.github.aacero.strata.ui.components.StatusBadge
import io.github.aacero.strata.ui.state.DashboardUiState
import io.github.aacero.strata.ui.state.DashboardViewModel
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServerSettingsScreen(
    state: DashboardUiState,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
) {
    var editingServer by remember { mutableStateOf<ServerConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showTomlDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportText by remember { mutableStateOf("") }
    var tomlText by remember { mutableStateOf("") }
    var tomlError by remember { mutableStateOf<String?>(null) }
    var tomlWarnings by remember { mutableStateOf<List<String>>(emptyList()) }

    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setAlertsEnabled(true)
    }
    val saveTomlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(exportText)
                }
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            }.onSuccess { text ->
                tomlText = text
                tomlError = null
                showTomlDialog = true
            }
        }
    }

    BackHandler(enabled = !showAddDialog && editingServer == null && !showTomlDialog && !showExportDialog) {
        onBack()
    }

    Scaffold(
        containerColor = StrataColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StrataColors.Surface,
                    titleContentColor = StrataColors.TextPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = StrataColors.TextPrimary)
                    }
                },
                title = { Text("Settings & Servers", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionCard(title = "Mode & Polling") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Demo Fleet Mode", color = StrataColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Preview simulated 4-node fleet with no servers needed", color = StrataColors.TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = state.demoMode,
                        onCheckedChange = { viewModel.setDemoMode(it) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Poll Interval", color = StrataColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    POLL_INTERVALS_SEC.forEach { sec ->
                        val label = if (sec < 1f) "${sec}s" else "${sec.toInt()}s"
                        FilterChip(
                            selected = state.pollIntervalSec == sec,
                            onClick = { viewModel.setPollInterval(sec) },
                            label = { Text(label, style = MonoMetric.copy(fontSize = 11.sp)) },
                        )
                    }
                }
            }

            SectionCard(title = "Offline & Thermal Alerts") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Alerts", color = StrataColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Notify on node offline/recovery or GPU overheating (also refreshes widget)", color = StrataColors.TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = state.alertsEnabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AlertNotifier.hasPermission(context)) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setAlertsEnabled(enable)
                            }
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("GPU Thermal Threshold", color = StrataColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(75, 80, 82, 85, 90).forEach { tempC ->
                        FilterChip(
                            selected = state.thermalThresholdC == tempC,
                            onClick = { viewModel.setThermalThresholdC(tempC) },
                            label = { Text("${tempC}°C", style = MonoMetric.copy(fontSize = 11.sp)) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Check Interval", color = StrataColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 60).forEach { mins ->
                        FilterChip(
                            selected = state.alertIntervalMin == mins,
                            onClick = { viewModel.setAlertIntervalMin(mins) },
                            label = { Text("${mins}m", style = MonoMetric.copy(fontSize = 11.sp)) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AlertNotifier.hasPermission(context)) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.sendTestAlert()
                        }
                    }) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Test", fontSize = 11.sp)
                    }
                }
            }

            SectionCard(
                title = "Configured Servers (${state.configuredServers.size})",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.configuredServers.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                exportText = viewModel.exportToml()
                                showExportDialog = true
                            }) {
                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export", fontSize = 11.sp)
                            }
                        }
                        OutlinedButton(onClick = { showTomlDialog = true }) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import", fontSize = 11.sp)
                        }
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = StrataColors.Cyan, contentColor = StrataColors.Background),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
            ) {
                if (state.configuredServers.isEmpty()) {
                    Text(
                        "No real servers yet. Add an https:// Tailnet endpoint (via `tailscale serve`) or import your servers.toml.",
                        color = StrataColors.TextMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.configuredServers.forEachIndexed { idx, srv ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StrataColors.Background)
                                    .border(1.dp, StrataColors.Border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(srv.name, color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        StatusBadge(srv.backend.displayLabel, StrataColors.SurfaceVariant, StrataColors.TextSecondary)
                                        if (srv.hasApiKey) StatusBadge("KEY", StrataColors.Purple)
                                        if (srv.hasJobsToken) StatusBadge("JOBS", StrataColors.Cyan)
                                    }
                                    Text(srv.url, style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 10.5.sp))
                                    srv.gpuAgentUrl?.let {
                                        Text("gpu-agent: $it", style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 10.sp))
                                    }
                                    srv.jobsUrl?.let {
                                        Text("jobs-proxy: $it", style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 10.sp))
                                    }
                                }
                                if (idx > 0) {
                                    IconButton(onClick = { viewModel.moveServer(srv.id, -1) }) {
                                        Icon(Icons.Default.ArrowUpward, "Move up", tint = StrataColors.TextMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (idx < state.configuredServers.lastIndex) {
                                    IconButton(onClick = { viewModel.moveServer(srv.id, 1) }) {
                                        Icon(Icons.Default.ArrowDownward, "Move down", tint = StrataColors.TextMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { editingServer = srv }) {
                                    Icon(Icons.Default.Edit, "Edit", tint = StrataColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.deleteServer(srv.id) }) {
                                    Icon(Icons.Default.Delete, "Delete", tint = StrataColors.Red, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (tomlWarnings.isNotEmpty()) {
                SectionCard(title = "Import Warnings") {
                    tomlWarnings.forEach { w ->
                        Text("• $w", color = StrataColors.Amber, fontSize = 11.sp)
                    }
                }
            }

            SectionCard(title = "HTTPS-Only Tailnet Setup") {
                Text(
                    "strata-android enforces HTTPS (no cleartext HTTP). Run on each monitored host:",
                    color = StrataColors.TextSecondary,
                    fontSize = 11.5.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "tailscale serve --bg --https=443 http://127.0.0.1:8081\ntailscale serve --bg --https=8443 http://127.0.0.1:8089",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = StrataColors.Cyan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StrataColors.Background)
                        .padding(8.dp),
                )
            }
        }
    }

    if (showAddDialog || editingServer != null) {
        ServerEditDialog(
            initial = editingServer,
            viewModel = viewModel,
            onDismiss = {
                showAddDialog = false
                editingServer = null
            },
            onSave = { cfg, newKey, clearKey, newAgentTok, clearAgentTok, newJobsTok, clearJobsTok ->
                viewModel.upsertServer(cfg, newKey, clearKey, newAgentTok, clearAgentTok, newJobsTok, clearJobsTok)
                showAddDialog = false
                editingServer = null
            },
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = StrataColors.Surface,
            title = { Text("Export servers.toml", color = StrataColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Bearer tokens are intentionally omitted (encrypted in Android Keystore).",
                        color = StrataColors.TextMuted,
                        fontSize = 11.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("servers.toml", exportText))
                        }) {
                            Text("Copy")
                        }
                        OutlinedButton(onClick = { saveTomlLauncher.launch("servers.toml") }) {
                            Text("Save File")
                        }
                    }
                    OutlinedTextField(
                        value = exportText,
                        onValueChange = {},
                        readOnly = true,
                        textStyle = MonoMetric.copy(fontSize = 10.5.sp),
                        minLines = 8,
                        maxLines = 14,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showExportDialog = false }) { Text("Done") }
            },
        )
    }

    if (showTomlDialog) {
        AlertDialog(
            onDismissRequest = { showTomlDialog = false },
            containerColor = StrataColors.Surface,
            title = { Text("Import servers.toml", color = StrataColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                        Text("Pick TOML file")
                    }
                    OutlinedTextField(
                        value = tomlText,
                        onValueChange = { tomlText = it; tomlError = null },
                        label = { Text("Paste servers.toml content") },
                        textStyle = MonoMetric.copy(fontSize = 11.sp),
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    tomlError?.let { Text(it, color = StrataColors.Red, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.importToml(tomlText)
                        .onSuccess { warnings ->
                            tomlWarnings = warnings
                            tomlText = ""
                            tomlError = null
                            showTomlDialog = false
                        }
                        .onFailure { tomlError = it.message ?: "Failed to parse TOML" }
                }) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTomlDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerEditDialog(
    initial: ServerConfig?,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit,
    onSave: (ServerConfig, String?, Boolean, String?, Boolean, String?, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url ?: "https://") }
    var gpuAgentUrl by remember { mutableStateOf(initial?.gpuAgentUrl.orEmpty()) }
    var jobsUrl by remember { mutableStateOf(initial?.jobsUrl.orEmpty()) }
    var backend by remember { mutableStateOf(initial?.backend ?: BackendType.AUTO) }
    var backendExpanded by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf("") }
    var clearApiKey by remember { mutableStateOf(false) }
    var agentToken by remember { mutableStateOf("") }
    var clearAgentToken by remember { mutableStateOf(false) }
    var jobsToken by remember { mutableStateOf("") }
    var clearJobsToken by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }

    fun validateAndBuild(): ServerConfig? {
        Formatters.validateHttpsUrl(url, "Server URL")?.let {
            errorMsg = it
            return null
        }
        val trimmedAgent = gpuAgentUrl.trim().takeIf { it.isNotEmpty() }
        if (trimmedAgent != null) {
            Formatters.validateHttpsUrl(trimmedAgent, "gpu-agent URL")?.let {
                errorMsg = it
                return null
            }
        }
        val trimmedJobs = jobsUrl.trim().takeIf { it.isNotEmpty() }
        if (trimmedJobs != null) {
            Formatters.validateHttpsUrl(trimmedJobs, "jobs-proxy URL")?.let {
                errorMsg = it
                return null
            }
        }
        errorMsg = null
        val cleanUrl = url.trim().trimEnd('/')
        return ServerConfig(
            id = initial?.id ?: java.util.UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { Formatters.inferServerName(cleanUrl) },
            url = cleanUrl,
            backend = backend,
            gpuAgentUrl = trimmedAgent?.trimEnd('/'),
            jobsUrl = trimmedJobs?.trimEnd('/'),
            hasApiKey = initial?.hasApiKey ?: false,
            hasGpuAgentToken = initial?.hasGpuAgentToken ?: false,
            hasJobsToken = initial?.hasJobsToken ?: false,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StrataColors.Surface,
        title = { Text(if (initial == null) "Add Server" else "Edit ${initial.name}", color = StrataColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; errorMsg = null },
                    label = { Text("Inference URL (https://…)") },
                    placeholder = { Text("https://strix-01.tailnet.ts.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(
                    expanded = backendExpanded,
                    onExpandedChange = { backendExpanded = it },
                ) {
                    OutlinedTextField(
                        value = backend.displayLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Backend") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = backendExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true),
                    )
                    ExposedDropdownMenu(
                        expanded = backendExpanded,
                        onDismissRequest = { backendExpanded = false },
                    ) {
                        BackendType.entries.forEach { b ->
                            DropdownMenuItem(
                                text = { Text(b.displayLabel) },
                                onClick = { backend = b; backendExpanded = false },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = gpuAgentUrl,
                    onValueChange = { gpuAgentUrl = it; errorMsg = null },
                    label = { Text("gpu-agent URL (optional https://…)") },
                    placeholder = { Text("https://strix-01.tailnet.ts.net:8443") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = jobsUrl,
                    onValueChange = { jobsUrl = it; errorMsg = null },
                    label = { Text("jobs-proxy URL (optional https://…)") },
                    placeholder = { Text("https://strix-01.tailnet.ts.net:8444") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; if (it.isNotEmpty()) clearApiKey = false },
                    label = {
                        Text(if (initial?.hasApiKey == true && !clearApiKey) "Bearer Token (leave blank to keep)" else "Bearer Token (optional)")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = agentToken,
                    onValueChange = { agentToken = it; if (it.isNotEmpty()) clearAgentToken = false },
                    label = {
                        Text(if (initial?.hasGpuAgentToken == true && !clearAgentToken) "gpu-agent Token (blank to keep)" else "gpu-agent Token (optional)")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = jobsToken,
                    onValueChange = { jobsToken = it; if (it.isNotEmpty()) clearJobsToken = false },
                    label = {
                        Text(if (initial?.hasJobsToken == true && !clearJobsToken) "jobs-proxy Token (blank to keep)" else "jobs-proxy Token (optional)")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                errorMsg?.let { Text(it, color = StrataColors.Red, fontSize = 11.sp) }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !testing,
                        onClick = {
                            val cfg = validateAndBuild() ?: return@OutlinedButton
                            testing = true
                            testResult = null
                            scope.launch {
                                testResult = viewModel.testConnection(
                                    cfg,
                                    apiKey.takeIf { it.isNotBlank() },
                                    agentToken.takeIf { it.isNotBlank() },
                                    jobsToken.takeIf { it.isNotBlank() },
                                )
                                testing = false
                            }
                        },
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Test Connection", fontSize = 11.5.sp)
                    }
                }
                testResult?.let { res ->
                    val msg = if (res.ok) {
                        buildString {
                            append("✓ ${res.detectedBackend?.displayLabel} · ${res.modelName} (${String.format(Locale.US, "%.0fms", res.latencyMs)})")
                            res.gpuAgentStatus?.let { append("\n$it") }
                            res.jobsProxyStatus?.let { append("\n$it") }
                        }
                    } else {
                        buildString {
                            append("✕ ${res.error}")
                            res.gpuAgentStatus?.let { append("\n$it") }
                            res.jobsProxyStatus?.let { append("\n$it") }
                        }
                    }
                    Text(msg, color = if (res.ok) StrataColors.Green else StrataColors.Red, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cfg = validateAndBuild() ?: return@Button
                onSave(
                    cfg,
                    apiKey.takeIf { it.isNotBlank() },
                    clearApiKey,
                    agentToken.takeIf { it.isNotBlank() },
                    clearAgentToken,
                    jobsToken.takeIf { it.isNotBlank() },
                    clearJobsToken,
                )
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
