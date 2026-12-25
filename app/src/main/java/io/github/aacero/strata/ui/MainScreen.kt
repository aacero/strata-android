package io.github.aacero.strata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.aacero.strata.data.model.doubleVal
import io.github.aacero.strata.ui.components.StatusBadge
import io.github.aacero.strata.ui.screens.FleetOverviewScreen
import io.github.aacero.strata.ui.screens.NodeDetailScreen
import io.github.aacero.strata.ui.screens.ServerSettingsScreen
import io.github.aacero.strata.ui.sheets.EventsSheet
import io.github.aacero.strata.ui.sheets.ExpandedChartSheet
import io.github.aacero.strata.ui.sheets.HelpSheet
import io.github.aacero.strata.ui.sheets.PollSettingsSheet
import io.github.aacero.strata.ui.sheets.RequestDetailSheet
import io.github.aacero.strata.ui.state.ActiveSheet
import io.github.aacero.strata.ui.state.DashboardUiState
import io.github.aacero.strata.ui.state.DashboardViewModel
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: DashboardViewModel) {
    val state by viewModel.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Lifecycle-aware polling: automatically pauses when app is backgrounded or screen off.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.runPollingLoop()
        }
    }

    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    if (state.showSettingsScreen) {
        ServerSettingsScreen(
            state = state,
            viewModel = viewModel,
            onBack = { viewModel.closeSettings() },
        )
        return
    }

    val pageCount = if (state.isMulti) state.activeServers.size + 1 else 1
    val pagerState = rememberPagerState(initialPage = state.selectedPage, pageCount = { pageCount })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        viewModel.selectPage(pagerState.currentPage)
    }

    // Back from a Node detail page returns to Fleet Overview instead of exiting the app.
    BackHandler(enabled = state.isMulti && pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(0) }
    }

    Scaffold(
        containerColor = StrataColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StrataColors.Surface)
                    .statusBarsPadding(),
            ) {
                TopStatusBar(
                    state = state,
                    onTogglePause = { viewModel.togglePause() },
                    onRefresh = { viewModel.refreshNow() },
                    onEvents = { viewModel.openSheet(ActiveSheet.Events) },
                    onSettings = { viewModel.openSettings() },
                    onHelp = { viewModel.openSheet(ActiveSheet.Help) },
                    onIntervalTap = { viewModel.openSheet(ActiveSheet.PollSettings) },
                )
                if (state.isMulti) {
                    HorizontalDivider(color = StrataColors.Border)
                    ServerTabStrip(
                        state = state,
                        selectedPage = pagerState.currentPage,
                        onSelectPage = { page ->
                            scope.launch { pagerState.animateScrollToPage(page) }
                        },
                    )
                }
                HorizontalDivider(color = StrataColors.Border)
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!state.demoMode && state.configuredServers.isEmpty()) {
                EmptyState(
                    onAddServer = { viewModel.openSettings() },
                    onExploreDemo = { viewModel.setDemoMode(true) },
                )
            } else if (state.snapshots.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Connecting to servers…", color = StrataColors.TextMuted, fontSize = 13.sp)
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = { viewModel.refreshNow() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        if (state.isMulti && page == 0) {
                            FleetOverviewScreen(
                                snapshots = state.snapshots,
                                fleetHistTokS = state.fleetHistTokS,
                                onSelectNode = { idx ->
                                    scope.launch { pagerState.animateScrollToPage(idx + 1) }
                                },
                                onExpandChart = {
                                    viewModel.openSheet(
                                        ActiveSheet.ExpandedChart(
                                            title = "Fleet · Total Decode Throughput",
                                            data = state.fleetHistTokS,
                                            unit = "tok/s",
                                            minColor = StrataColors.BlueDark,
                                            maxColor = StrataColors.Green,
                                            accentColor = StrataColors.Green,
                                        )
                                    )
                                },
                            )
                        } else {
                            val nodeIdx = if (state.isMulti) page - 1 else 0
                            val snap = state.snapshots.getOrNull(nodeIdx)
                            if (snap != null) {
                                NodeDetailScreen(
                                    snap = snap,
                                    showTailPanel = state.showTailPanel,
                                    onRequestClick = { viewModel.openSheet(ActiveSheet.RequestDetail(it)) },
                                    onChartClick = { title, data, unit, minC, maxC, accentC ->
                                        viewModel.openSheet(ActiveSheet.ExpandedChart(title, data, unit, minC, maxC, accentC))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    when (val sheet = state.activeSheet) {
        is ActiveSheet.RequestDetail -> RequestDetailSheet(sheet.item, onDismiss = { viewModel.dismissSheet() })
        is ActiveSheet.ExpandedChart -> ExpandedChartSheet(
            title = sheet.title,
            data = sheet.data,
            unit = sheet.unit,
            minColor = sheet.minColor,
            maxColor = sheet.maxColor,
            accentColor = sheet.accentColor,
            onDismiss = { viewModel.dismissSheet() },
        )
        ActiveSheet.Events -> EventsSheet(state.currentSnapshot?.events.orEmpty(), onDismiss = { viewModel.dismissSheet() })
        ActiveSheet.Help -> HelpSheet(onDismiss = { viewModel.dismissSheet() })
        ActiveSheet.PollSettings -> PollSettingsSheet(
            intervalSec = state.pollIntervalSec,
            paused = state.paused,
            showTail = state.showTailPanel,
            onIntervalChange = { viewModel.setPollInterval(it) },
            onTogglePause = { viewModel.togglePause() },
            onToggleTail = { viewModel.toggleTailPanel() },
            onDismiss = { viewModel.dismissSheet() },
        )
        null -> Unit
    }
}

@Composable
private fun TopStatusBar(
    state: DashboardUiState,
    onTogglePause: () -> Unit,
    onRefresh: () -> Unit,
    onEvents: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onIntervalTap: () -> Unit,
) {
    val onlineCount = state.snapshots.count { it.connected }
    val totalCount = state.activeServers.size

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "◆ STRATA",
            color = StrataColors.Cyan,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        when {
            state.paused -> StatusBadge("⏸ PAUSED", StrataColors.Amber)
            state.demoMode -> StatusBadge("● DEMO $onlineCount/$totalCount", StrataColors.Purple)
            totalCount == 0 -> StatusBadge("SETUP", StrataColors.SurfaceVariant, StrataColors.TextMuted)
            onlineCount == totalCount && totalCount > 0 -> StatusBadge("● $onlineCount/$totalCount LIVE", StrataColors.Green)
            onlineCount > 0 -> StatusBadge("▲ $onlineCount/$totalCount", StrataColors.Amber)
            else -> StatusBadge("✕ OFFLINE", StrataColors.Red, androidx.compose.ui.graphics.Color.White)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(StrataColors.SurfaceVariant)
                .clickable(onClick = onIntervalTap)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (state.pollIntervalSec < 1f) "${state.pollIntervalSec}s" else "${state.pollIntervalSec.toInt()}s",
                style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 10.sp),
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onTogglePause, modifier = Modifier.size(34.dp)) {
            Icon(
                if (state.paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = if (state.paused) "Resume" else "Pause",
                tint = StrataColors.TextSecondary,
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = StrataColors.TextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onEvents, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.History, contentDescription = "Events", tint = StrataColors.TextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onHelp, modifier = Modifier.size(34.dp)) {
            Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Help", tint = StrataColors.TextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSettings, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = StrataColors.TextSecondary, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun ServerTabStrip(
    state: DashboardUiState,
    selectedPage: Int,
    onSelectPage: (Int) -> Unit,
) {
    val onlineN = state.snapshots.count { it.connected }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StrataColors.Background)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabPill(
            text = "0 Fleet ($onlineN/${state.activeServers.size})",
            selected = selectedPage == 0,
            selectedColor = StrataColors.Cyan,
            onClick = { onSelectPage(0) },
        )
        state.activeServers.forEachIndexed { idx, srv ->
            val snap = state.snapshots.getOrNull(idx)
            val label = when {
                snap == null -> "${idx + 1} · ${srv.name}"
                !snap.connected -> "${idx + 1} ✕ ${srv.name} OFF"
                snap.isBusy || (snap.live.doubleVal("tok_s") ?: 0.0) > 0.5 -> {
                    val t = snap.live.doubleVal("tok_s") ?: 0.0
                    String.format(Locale.US, "%d ⚡ %s %.0ft/s", idx + 1, srv.name, t)
                }
                else -> "${idx + 1} ● ${srv.name} idle"
            }
            TabPill(
                text = label,
                selected = selectedPage == idx + 1,
                selectedColor = StrataColors.Blue,
                isError = snap != null && !snap.connected,
                onClick = { onSelectPage(idx + 1) },
            )
        }
    }
}

@Composable
private fun TabPill(
    text: String,
    selected: Boolean,
    selectedColor: androidx.compose.ui.graphics.Color,
    isError: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (selected) selectedColor else StrataColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MonoMetric.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected -> StrataColors.Background
                    isError -> StrataColors.Red
                    else -> StrataColors.TextSecondary
                },
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyState(
    onAddServer: () -> Unit,
    onExploreDemo: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("◆ STRATA", color = StrataColors.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("No inference servers configured yet.", color = StrataColors.TextPrimary, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "Add your Tailnet HTTPS endpoint (via `tailscale serve`), import servers.toml, or explore the 4-node demo fleet.",
            color = StrataColors.TextMuted,
            fontSize = 12.5.sp,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAddServer,
                colors = ButtonDefaults.buttonColors(containerColor = StrataColors.Cyan, contentColor = StrataColors.Background),
            ) {
                Text("Add Server", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = onExploreDemo) {
                Text("Demo Fleet")
            }
        }
    }
}
