package io.github.aacero.strata.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.CompletedRequest
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.model.JobRecord
import io.github.aacero.strata.data.model.RequestItem
import io.github.aacero.strata.data.model.SlotInfo
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.doubleVal
import io.github.aacero.strata.data.model.intVal
import io.github.aacero.strata.data.model.strVal
import io.github.aacero.strata.ui.components.KeyValueRow
import io.github.aacero.strata.ui.components.SectionCard
import io.github.aacero.strata.ui.components.SparklineRow
import io.github.aacero.strata.ui.components.StatusBadge
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import java.util.Locale

@Composable
fun FleetOverviewScreen(
    snapshots: List<StrataSnapshot>,
    fleetHistTokS: List<Float>,
    onSelectNode: (Int) -> Unit,
    onExpandChart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FleetThroughputCard(snapshots, Modifier.weight(1f).fillMaxHeight())
                    FleetHardwareCard(snapshots, Modifier.weight(1f).fillMaxHeight())
                    FleetCacheCard(snapshots, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                FleetThroughputCard(snapshots)
                FleetHardwareCard(snapshots)
                FleetCacheCard(snapshots)
            }

            SectionCard(title = "Fleet Decode Trend (tap to expand)") {
                SparklineRow(
                    title = "Total",
                    data = fleetHistTokS,
                    unit = "tok/s",
                    minColor = StrataColors.BlueDark,
                    maxColor = StrataColors.Green,
                    accentColor = StrataColors.Green,
                    height = 30.dp,
                    onClick = onExpandChart,
                )
            }

            SectionCard(title = "Inference Servers (tap to inspect)") {
                if (isExpanded) {
                    FleetTable(snapshots, onSelectNode)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshots.forEachIndexed { idx, snap ->
                            FleetServerCard(idx, snap, onClick = { onSelectNode(idx) })
                        }
                    }
                }
            }

            FleetActivityCard(snapshots)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FleetThroughputCard(snapshots: List<StrataSnapshot>, modifier: Modifier = Modifier) {
    val online = snapshots.filter { it.connected }
    val busy = online.filter { it.isBusy }
    val totTok = online.sumOf { it.live.doubleVal("tok_s") ?: 0.0 }
    val totMean = online.sumOf { it.live.doubleVal("tok_s_mean") ?: 0.0 }
    val totPrefill = online.sumOf { it.live.doubleVal("prefill_tok_s_mean") ?: 0.0 }
    val totQueued = online.sumOf { it.live.intVal("queued") ?: 0 }
    val totActive = online.sumOf { s ->
        val admitted = s.activeRequests.count { it.state == "admitted" }
        if (admitted > 0) admitted else if (s.isBusy) 1 else 0
    }

    SectionCard(title = "Fleet Throughput", modifier = modifier) {
        KeyValueRow(
            label = "Decode",
            value = String.format(Locale.US, "%.1f tok/s (mean %.1f)", totTok, totMean),
            valueColor = StrataColors.Green,
            boldValue = true,
            labelWidth = 60.dp,
        )
        KeyValueRow(
            label = "Prefill",
            value = "${Formatters.fmtCompactInt(totPrefill)} tok/s",
            valueColor = StrataColors.Cyan,
            labelWidth = 60.dp,
        )
        KeyValueRow(
            label = "Nodes",
            value = "${online.size}/${snapshots.size} online · ${busy.size} busy",
            valueColor = if (busy.isNotEmpty()) StrataColors.Amber else StrataColors.TextPrimary,
            labelWidth = 60.dp,
        )
        KeyValueRow(
            label = "Work",
            value = "$totActive active · $totQueued queued",
            valueColor = if (totQueued > 0) StrataColors.Amber else StrataColors.TextSecondary,
            labelWidth = 60.dp,
        )
    }
}

@Composable
private fun FleetHardwareCard(snapshots: List<StrataSnapshot>, modifier: Modifier = Modifier) {
    val online = snapshots.filter { it.connected }
    SectionCard(title = "Fleet Hardware & Power", modifier = modifier) {
        if (online.isEmpty()) {
            Text("No online servers.", color = StrataColors.Red, fontSize = 12.sp)
            return@SectionCard
        }
        val utils = mutableListOf<Double>()
        val temps = mutableListOf<Double>()
        val powers = mutableListOf<Double>()
        var gttUsed = 0L
        var gttTotal = 0L
        var vramUsed = 0.0
        var vramTotal = 0.0
        var ramUsed = 0.0
        var ramTotal = 0.0

        for (s in online) {
            val g = s.sysfsGpu
            val hw = s.hardware
            (g?.gpuBusyPct ?: hw.doubleVal("gpu_util"))?.let { utils.add(it) }
            (g?.tempC ?: hw.doubleVal("gpu_temp"))?.let { temps.add(it) }
            (g?.powerW ?: hw.doubleVal("gpu_power"))?.let { powers.add(it) }
            if (g?.gttUsedBytes != null && (g.gttTotalBytes ?: 0L) > 0L) {
                gttUsed += g.gttUsedBytes
                gttTotal += g.gttTotalBytes!!
            } else {
                val vu = hw.doubleVal("gpu_mem_used")
                val vt = hw.doubleVal("gpu_mem_total")
                if (vu != null && vt != null && vt > 2.0 * 1024 * 1024 * 1024) {
                    vramUsed += vu
                    vramTotal += vt
                }
            }
            val ru = hw.doubleVal("ram_used")
            val rt = hw.doubleVal("ram_total")
            if (ru != null && rt != null && rt > 0.0) {
                ramUsed += ru
                ramTotal += rt
            }
        }

        val pwrStr = if (powers.isNotEmpty()) {
            String.format(Locale.US, "%.1f W tot (max %.0f W)", powers.sum(), powers.max())
        } else "—"
        KeyValueRow("Power", pwrStr, valueColor = StrataColors.Amber, boldValue = powers.isNotEmpty(), labelWidth = 60.dp)

        val avgU = if (utils.isNotEmpty()) String.format(Locale.US, "avg %.0f%%", utils.average()) else "—"
        val peakT = if (temps.isNotEmpty()) String.format(Locale.US, " · pk %.1f°C", temps.max()) else ""
        KeyValueRow("GPU", avgU + peakT, valueColor = StrataColors.tempColor(temps.maxOrNull()), labelWidth = 60.dp)

        val gpuMemLabel: String
        val gpuMemStr: String
        when {
            gttTotal > 0L && vramTotal > 0.0 -> {
                gpuMemLabel = "GPU Mem"
                val cu = gttUsed + vramUsed
                val ct = gttTotal + vramTotal
                gpuMemStr = "${Formatters.fmtBytesGib(cu)} / ${Formatters.fmtBytesGib(ct)} (${(cu / ct * 100).toInt()}%)"
            }
            gttTotal > 0L -> {
                gpuMemLabel = "GTT"
                gpuMemStr = "${Formatters.fmtBytesGib(gttUsed)} / ${Formatters.fmtBytesGib(gttTotal)} (${(gttUsed.toDouble() / gttTotal * 100).toInt()}%)"
            }
            vramTotal > 0.0 -> {
                gpuMemLabel = "VRAM"
                gpuMemStr = "${Formatters.fmtBytesGib(vramUsed)} / ${Formatters.fmtBytesGib(vramTotal)} (${(vramUsed / vramTotal * 100).toInt()}%)"
            }
            else -> {
                gpuMemLabel = "GTT"
                gpuMemStr = if (online.any { it.gpuSource == "gpu-agent" }) "— (shared w/ Sys RAM)" else "— (add gpu-agent)"
            }
        }
        KeyValueRow(gpuMemLabel, gpuMemStr, labelWidth = 60.dp)

        val ramStr = if (ramTotal > 0.0) {
            "${Formatters.fmtBytesGib(ramUsed)} / ${Formatters.fmtBytesGib(ramTotal)} (${(ramUsed / ramTotal * 100).toInt()}%)"
        } else "—"
        KeyValueRow("Sys RAM", ramStr, labelWidth = 60.dp)
    }
}

@Composable
private fun FleetCacheCard(snapshots: List<StrataSnapshot>, modifier: Modifier = Modifier) {
    val online = snapshots.filter { it.connected }
    val reqs = online.sumOf { it.totals.intVal("requests") ?: 0 }
    val inTok = online.sumOf { it.totals.intVal("prompt_tokens") ?: 0 }
    val outTok = online.sumOf { it.totals.intVal("output_tokens") ?: 0 }
    val off = online.sumOf { it.totals.intVal("drafts_offered") ?: 0 }
    val acc = online.sumOf { it.totals.intVal("drafts_accepted") ?: 0 }
    val ccP = online.sumOf { it.conversationCache.intVal("prompt_tokens") ?: 0 }
    val ccR = online.sumOf { it.conversationCache.intVal("reused_tokens") ?: 0 }

    SectionCard(title = "Fleet Totals & Efficiency", modifier = modifier) {
        KeyValueRow("Session", "${Formatters.fmtInt(reqs)} reqs", boldValue = true, labelWidth = 62.dp)
        KeyValueRow(
            "Tokens",
            "${Formatters.fmtCompactInt(inTok)} in · ${Formatters.fmtCompactInt(outTok)} out",
            labelWidth = 62.dp,
        )
        KeyValueRow(
            "Drafts",
            if (off > 0) String.format(Locale.US, "%.1f%% (%s/%s)", acc.toDouble() / off * 100.0, Formatters.fmtCompactInt(acc), Formatters.fmtCompactInt(off)) else "—",
            valueColor = StrataColors.Purple,
            labelWidth = 62.dp,
        )
        KeyValueRow(
            "KVReuse",
            if (ccP > 0) String.format(Locale.US, "%.1f%% tokens", ccR.toDouble() / ccP * 100.0) else "—",
            valueColor = StrataColors.Green,
            labelWidth = 62.dp,
        )
    }
}

@Composable
private fun FleetTable(snapshots: List<StrataSnapshot>, onSelectNode: (Int) -> Unit) {
    val headerStyle = MonoMetric.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StrataColors.TextMuted)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StrataColors.SurfaceVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("#", style = headerStyle, modifier = Modifier.width(20.dp))
        Text("Server", style = headerStyle, modifier = Modifier.weight(1.3f))
        Text("Engine", style = headerStyle, modifier = Modifier.weight(0.85f))
        Text("Status", style = headerStyle, modifier = Modifier.weight(0.95f))
        Text("Model", style = headerStyle, modifier = Modifier.weight(1.6f))
        Text("tok/s", style = headerStyle, modifier = Modifier.width(46.dp))
        Text("GPU", style = headerStyle, modifier = Modifier.width(40.dp))
        Text("Temp", style = headerStyle, modifier = Modifier.width(42.dp))
        Text("Pwr", style = headerStyle, modifier = Modifier.width(42.dp))
        Text("Mem", style = headerStyle, modifier = Modifier.width(56.dp))
        Text("Draft", style = headerStyle, modifier = Modifier.width(40.dp))
        Text("Reuse", style = headerStyle, modifier = Modifier.width(42.dp))
    }
    Spacer(Modifier.height(2.dp))
    snapshots.forEachIndexed { idx, snap ->
        if (idx > 0) HorizontalDivider(color = StrataColors.Border.copy(alpha = 0.5f))
        FleetTableRow(idx, snap, onClick = { onSelectNode(idx) })
    }
}

@Composable
private fun FleetTableRow(idx: Int, snap: StrataSnapshot, onClick: () -> Unit) {
    val cellStyle = MonoMetric.copy(fontSize = 10.5.sp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${idx + 1}", style = cellStyle.copy(color = StrataColors.TextSubtle), modifier = Modifier.width(20.dp))
        Text(
            snap.serverName,
            style = cellStyle.copy(color = StrataColors.Blue, fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.3f),
        )
        Text(
            snap.backend.displayLabel,
            style = cellStyle.copy(color = StrataColors.TextMuted),
            maxLines = 1,
            modifier = Modifier.weight(0.85f),
        )
        if (!snap.connected) {
            Text(
                "✕ OFF",
                style = cellStyle.copy(color = StrataColors.Red, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(0.95f),
            )
            Text(
                snap.error ?: "unreachable",
                style = cellStyle.copy(color = StrataColors.Red),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1.6f),
            )
            Spacer(Modifier.width(308.dp))
        } else {
            val busy = snap.isBusy
            Text(
                if (busy) "⚡ BUSY" else "● READY",
                style = cellStyle.copy(
                    color = if (busy) StrataColors.Green else StrataColors.Cyan,
                    fontWeight = if (busy) FontWeight.Bold else FontWeight.Normal,
                ),
                modifier = Modifier.weight(0.95f),
            )
            Text(
                snap.modelName,
                style = cellStyle.copy(color = StrataColors.TextPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1.6f),
            )
            val tokS = snap.live.doubleVal("tok_s") ?: 0.0
            Text(
                if (tokS > 0.1) String.format(Locale.US, "%.1f", tokS) else "—",
                style = cellStyle.copy(
                    color = if (tokS > 0.1) StrataColors.Green else StrataColors.TextSubtle,
                    fontWeight = if (tokS > 0.1) FontWeight.Bold else FontWeight.Normal,
                ),
                modifier = Modifier.width(46.dp),
            )
            val g = snap.sysfsGpu
            val hw = snap.hardware
            val util = g?.gpuBusyPct ?: hw.doubleVal("gpu_util")
            val temp = g?.tempC ?: hw.doubleVal("gpu_temp")
            val pwr = g?.powerW ?: hw.doubleVal("gpu_power")
            Text(util?.let { "${it.toInt()}%" } ?: "—", style = cellStyle, modifier = Modifier.width(40.dp))
            Text(temp?.let { "${it.toInt()}°C" } ?: "—", style = cellStyle.copy(color = StrataColors.tempColor(temp)), modifier = Modifier.width(42.dp))
            Text(pwr?.let { "${it.toInt()}W" } ?: "—", style = cellStyle, modifier = Modifier.width(42.dp))
            Text(formatGpuMemShort(snap), style = cellStyle, modifier = Modifier.width(56.dp))
            val off = snap.totals.intVal("drafts_offered") ?: 0
            val acc = snap.totals.intVal("drafts_accepted") ?: 0
            Text(if (off > 0) "${(acc.toDouble() / off * 100).toInt()}%" else "—", style = cellStyle.copy(color = StrataColors.Purple), modifier = Modifier.width(40.dp))
            val ccP = snap.conversationCache.intVal("prompt_tokens") ?: 0
            val ccR = snap.conversationCache.intVal("reused_tokens") ?: 0
            Text(if (ccP > 0) "${(ccR.toDouble() / ccP * 100).toInt()}%" else "—", style = cellStyle.copy(color = StrataColors.Green), modifier = Modifier.width(42.dp))
        }
    }
}

@Composable
private fun FleetServerCard(idx: Int, snap: StrataSnapshot, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StrataColors.Background)
            .border(1.dp, StrataColors.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(
                    "${idx + 1}. ",
                    style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 11.sp),
                )
                Text(
                    snap.serverName,
                    color = StrataColors.Blue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                StatusBadge(
                    label = snap.backend.displayLabel,
                    containerColor = StrataColors.SurfaceVariant,
                    contentColor = StrataColors.TextSecondary,
                )
            }
            Spacer(Modifier.width(6.dp))
            if (!snap.connected) {
                StatusBadge("✕ OFFLINE", StrataColors.Red, androidx.compose.ui.graphics.Color.White)
            } else if (snap.isBusy) {
                val tokS = snap.live.doubleVal("tok_s") ?: 0.0
                StatusBadge(
                    label = if (tokS > 0.1) String.format(Locale.US, "⚡ %.1f t/s", tokS) else "⚡ BUSY",
                    containerColor = StrataColors.Green,
                )
            } else {
                StatusBadge("● READY", StrataColors.Cyan)
            }
        }
        if (!snap.connected) {
            Text(
                snap.error ?: "unreachable",
                color = StrataColors.Red,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                snap.modelName,
                color = StrataColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val g = snap.sysfsGpu
            val hw = snap.hardware
            val util = g?.gpuBusyPct ?: hw.doubleVal("gpu_util")
            val temp = g?.tempC ?: hw.doubleVal("gpu_temp")
            val pwr = g?.powerW ?: hw.doubleVal("gpu_power")
            val q = snap.live.intVal("queued") ?: 0
            val off = snap.totals.intVal("drafts_offered") ?: 0
            val acc = snap.totals.intVal("drafts_accepted") ?: 0
            val ccP = snap.conversationCache.intVal("prompt_tokens") ?: 0
            val ccR = snap.conversationCache.intVal("reused_tokens") ?: 0
            Text(
                text = buildString {
                    append("GPU "); append(util?.let { "${it.toInt()}%" } ?: "—")
                    append(" · "); append(temp?.let { "${it.toInt()}°C" } ?: "—")
                    append(" · "); append(pwr?.let { "${it.toInt()}W" } ?: "—")
                    append(" · Mem "); append(formatGpuMemShort(snap))
                    if (q > 0) { append(" · Q "); append(q) }
                },
                style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 10.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append("Draft "); append(if (off > 0) "${(acc.toDouble() / off * 100).toInt()}%" else "—")
                    append(" · Reuse "); append(if (ccP > 0) "${(ccR.toDouble() / ccP * 100).toInt()}%" else "—")
                    append(" · Reqs "); append(Formatters.fmtInt(snap.totals.intVal("requests") ?: 0))
                    append(" · "); append(Formatters.gpuSourceShort(snap.gpuSource))
                },
                style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 10.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FleetActivityCard(snapshots: List<StrataSnapshot>) {
    val activeJobs = mutableListOf<Pair<StrataSnapshot, JobRecord>>()
    val activeEntries = mutableListOf<StrataSnapshot>()
    val recentAll = mutableListOf<Triple<Double, StrataSnapshot, RequestItem>>()

    for (s in snapshots) {
        if (!s.connected) continue
        val runningJobs = s.jobs.filter { it.state == "running" }
        if (runningJobs.isNotEmpty()) {
            runningJobs.take(4).forEach { activeJobs.add(s to it) }
        } else if (s.isBusy) {
            activeEntries.add(s)
        }

        val doneJobs = s.jobs.filter { it.state != "running" }
        if (doneJobs.isNotEmpty() && s.backend != BackendType.STRATA) {
            doneJobs.take(50).forEach { j ->
                recentAll.add(Triple(j.finishedAt ?: j.startedAt, s, j))
            }
        } else {
            s.completedRequests.take(50).forEach { r ->
                recentAll.add(Triple(r.time, s, r))
            }
        }
    }
    recentAll.sortByDescending { it.first }
    val visibleRecent = recentAll.take(50)
    val hasActive = activeJobs.isNotEmpty() || activeEntries.isNotEmpty()

    SectionCard(title = "Fleet Live Activity") {
        if (!hasActive && visibleRecent.isEmpty()) {
            Text(
                "All fleet nodes idle. Live tails, active jobs, and completed requests will appear here.",
                color = StrataColors.TextSubtle,
                fontSize = 11.5.sp,
                fontStyle = FontStyle.Italic,
            )
            return@SectionCard
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            activeJobs.forEach { (s, job) ->
                val elapsed = job.durationS ?: if (job.startedAt > 0.0 && s.sampledAt > 0.0) {
                    (s.sampledAt - job.startedAt).coerceAtLeast(0.0)
                } else null
                val timing = if (job.startedAt > 0.0) {
                    "${Formatters.fmtClock(job.startedAt)}–running  ${Formatters.fmtDuration(elapsed)}"
                } else "running"
                val clientTag = if (job.clientLabel != "—") "@${job.clientLabel} · " else ""
                val desc = when {
                    !job.promptPreview.isNullOrBlank() -> "\"${job.promptPreview}\""
                    !job.model.isNullOrBlank() -> job.model
                    else -> job.path
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        "[${s.serverName}]",
                        style = MonoMetric.copy(color = StrataColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                        modifier = Modifier.width(108.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "$timing  ·  ${clientTag}RUN",
                            style = MonoMetric.copy(
                                color = if (clientTag.isNotEmpty()) StrataColors.Purple else StrataColors.Green,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            desc,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = StrataColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            activeEntries.forEach { s ->
                val phase = (s.status.strVal("phase") ?: s.live.strVal("phase") ?: "gen").uppercase()
                val tail = s.status.strVal("tail")?.replace("\n", " ")?.trim().orEmpty()
                val (startTs, elapsed) = activeTiming(s)
                val runningSlots: List<SlotInfo> = s.slots.filter { it.isProcessing }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        "[${s.serverName}]",
                        style = MonoMetric.copy(color = StrataColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                        modifier = Modifier.width(108.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        val timing = if (startTs != null) "${Formatters.fmtClock(startTs)}–running  ${Formatters.fmtDuration(elapsed)}" else "running"
                        val headerLabel = if (tail.isEmpty() && runningSlots.isNotEmpty()) {
                            "${runningSlots.size}/${s.slots.size} slots"
                        } else phase
                        Text(
                            "$timing  ·  $headerLabel",
                            style = MonoMetric.copy(
                                color = if (phase == "THINKING") StrataColors.Amber else StrataColors.Green,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        val desc = when {
                            tail.isNotEmpty() -> if (tail.length > 140) "…" + tail.takeLast(139) else tail
                            runningSlots.isNotEmpty() -> runningSlots.take(3).joinToString(", ") { sl ->
                                val base = "s${sl.id}: ${Formatters.fmtInt(sl.promptTokens)}→${Formatters.fmtInt(sl.decoded)}"
                                if (runningSlots.size > 1) {
                                    val slDur = slotDuration(s, sl)
                                    if (slDur != null) "$base (${Formatters.fmtDuration(slDur)})" else base
                                } else base
                            } + if (runningSlots.size > 3) " +${runningSlots.size - 3}" else ""
                            else -> {
                                val tokS = s.live.doubleVal("tok_s") ?: 0.0
                                if (tokS > 0.1) String.format(Locale.US, "%.1f tok/s", tokS) else "in progress…"
                            }
                        }
                        Text(
                            desc,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontStyle = if (phase == "THINKING") FontStyle.Italic else FontStyle.Normal,
                            color = if (phase == "THINKING") StrataColors.TextSecondary else StrataColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (hasActive && visibleRecent.isNotEmpty()) {
                HorizontalDivider(color = StrataColors.Border.copy(alpha = 0.6f))
            }

            visibleRecent.forEach { (_, s, item) ->
                if (item is JobRecord) {
                    val statusLabel = item.finishReason ?: item.statusCode?.toString() ?: item.state
                    val statusColor = if (item.state == "done") StrataColors.Green else StrataColors.Red
                    val clientS = if (item.clientLabel != "—") "@${item.clientLabel}" else "—"
                    val tokParts = buildList {
                        if (item.promptTokens != null || item.outputTokens != null) {
                            val pS = item.promptTokens?.let { Formatters.fmtCompactInt(it) } ?: "—"
                            val oS = item.outputTokens?.let { Formatters.fmtCompactInt(it) } ?: "—"
                            add("in $pS→out $oS")
                        }
                        item.decodeTokS?.let { if (it > 0.0) add(String.format(Locale.US, "%.1f t/s", it)) }
                    }
                    val summary = tokParts.joinToString(" · ")
                    val window = "${Formatters.fmtClock(item.startedAt)}–${Formatters.fmtClock(item.finishedAt)}  ${Formatters.fmtDuration(item.durationS)}"
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            "[${s.serverName}]",
                            style = MonoMetric.copy(color = StrataColors.Blue, fontSize = 10.5.sp),
                            modifier = Modifier.width(108.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                buildString {
                                    append(window)
                                    append("  "); append(clientS)
                                    append("  "); append(statusLabel.take(6))
                                    if (summary.isNotEmpty()) { append("  "); append(summary) }
                                },
                                style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 10.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!item.promptPreview.isNullOrBlank()) {
                                Text(
                                    "\"${item.promptPreview}\"",
                                    style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 9.5.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp, top = 4.dp)
                                .width(6.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(statusColor),
                        )
                    }
                } else if (item is CompletedRequest) {
                    val dec = item.decodeTokS?.let { String.format(Locale.US, "%.1f t/s", it) } ?: "—"
                    val draft = item.draftAcceptPct?.let { String.format(Locale.US, " · draft %.0f%%", it) } ?: ""
                    val finishColor = if (item.finish == "stop") StrataColors.Green else StrataColors.Amber
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "[${s.serverName}]",
                            style = MonoMetric.copy(color = StrataColors.Blue, fontSize = 10.5.sp),
                            modifier = Modifier.width(108.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${Formatters.fmtClock(item.startedAt)}–${Formatters.fmtClock(item.time)}  ${Formatters.fmtDuration(item.durationS)}  ${item.finish.ifBlank { "done" }}  in ${Formatters.fmtCompactInt(item.promptTokens)}→out ${Formatters.fmtCompactInt(item.outputTokens)} · $dec$draft",
                            style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 10.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .width(6.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(finishColor),
                        )
                    }
                }
            }
        }
    }
}

private fun activeTiming(snap: StrataSnapshot): Pair<Double?, Double?> {
    var elapsedS = (snap.live.doubleVal("elapsed_s") ?: snap.status.doubleVal("elapsed_s"))?.coerceAtLeast(0.0)
    val admitted = snap.activeRequests.filter { it.state == "admitted" }
    val candidates = admitted.ifEmpty { snap.activeRequests }
    val startTs = candidates.mapNotNull { r ->
        val ts = if ((r.admittedAt ?: 0.0) > 0.0) r.admittedAt else r.queuedAt
        ts?.takeIf { it > 0.0 }
    }.minOrNull()

    return when {
        startTs != null -> {
            val effElapsed = if ((elapsedS == null || candidates.size > 1) && snap.sampledAt > 0.0) {
                (snap.sampledAt - startTs).coerceAtLeast(0.0)
            } else elapsedS
            startTs to effElapsed
        }
        elapsedS != null && snap.sampledAt > 0.0 -> (snap.sampledAt - elapsedS).coerceAtLeast(0.0) to elapsedS
        else -> null to elapsedS
    }
}

private fun slotDuration(snap: StrataSnapshot, slot: SlotInfo): Double? {
    val exactId = if (slot.idTask != null) "s${slot.id}:${slot.idTask}" else "slot-${slot.id}"
    val prefix = "s${slot.id}:"
    val req = snap.activeRequests.firstOrNull { it.id == exactId }
        ?: snap.activeRequests.firstOrNull { it.id.startsWith(prefix) || it.id == "slot-${slot.id}" }
        ?: return null
    val startTs = if ((req.admittedAt ?: 0.0) > 0.0) req.admittedAt else req.queuedAt
    return if (startTs != null && startTs > 0.0 && snap.sampledAt > 0.0) {
        (snap.sampledAt - startTs).coerceAtLeast(0.0)
    } else null
}

private fun formatGpuMemShort(snap: StrataSnapshot): String {
    val g = snap.sysfsGpu
    val hw = snap.hardware
    val gib = 1024.0 * 1024.0 * 1024.0
    if (g?.gttUsedBytes != null && (g.gttTotalBytes ?: 0L) > 0L) {
        return "${(g.gttUsedBytes / gib).toInt()}/${(g.gttTotalBytes!! / gib).toInt()}G"
    }
    val vu = hw.doubleVal("gpu_mem_used")
    val vt = hw.doubleVal("gpu_mem_total")
    if (vu != null && vt != null && vt > 2.0 * gib) {
        return String.format(Locale.US, "%.0f/%.0fG", vu / gib, vt / gib)
    }
    val vfree = snap.engine.doubleVal("vram_free_mib")
    return if (vfree != null) "free ${Formatters.fmtMibAuto(vfree)}" else "—"
}
