package io.github.aacero.strata.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aacero.strata.data.model.ActiveRequest
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.CompletedRequest
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.model.JobRecord
import io.github.aacero.strata.data.model.RequestItem
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.boolVal
import io.github.aacero.strata.data.model.doubleVal
import io.github.aacero.strata.data.model.intVal
import io.github.aacero.strata.data.model.longVal
import io.github.aacero.strata.data.model.strVal
import io.github.aacero.strata.ui.components.KeyValueRow
import io.github.aacero.strata.ui.components.ProgressBarRow
import io.github.aacero.strata.ui.components.SectionCard
import io.github.aacero.strata.ui.components.SparklineRow
import io.github.aacero.strata.ui.components.StatusBadge
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import java.util.Locale
import kotlin.math.min

@Composable
fun NodeDetailScreen(
    snap: StrataSnapshot,
    showTailPanel: Boolean,
    onRequestClick: (RequestItem) -> Unit,
    onChartClick: (title: String, data: List<Float>, unit: String, minColor: androidx.compose.ui.graphics.Color, maxColor: androidx.compose.ui.graphics.Color, accentColor: androidx.compose.ui.graphics.Color) -> Unit,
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
            EngineMetaStrip(snap)

            if (isExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiveInferenceCard(snap, Modifier.weight(1f).fillMaxHeight())
                    if (showTailPanel) {
                        EngineDetailTailCard(snap, Modifier.weight(1f).fillMaxHeight())
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SparklinesCard(snap, onChartClick = onChartClick, Modifier.weight(1f).fillMaxHeight())
                    HardwareCard(snap, Modifier.weight(1f).fillMaxHeight())
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpeculationCard(snap, Modifier.weight(1f).fillMaxHeight())
                    ConvCacheCard(snap, Modifier.weight(1f).fillMaxHeight())
                    ExpertTotalsCard(snap, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                LiveInferenceCard(snap)
                if (showTailPanel) EngineDetailTailCard(snap)
                SparklinesCard(snap, onChartClick = onChartClick)
                HardwareCard(snap)
                SpeculationCard(snap)
                ConvCacheCard(snap)
                ExpertTotalsCard(snap)
            }

            RequestsCard(snap, isExpanded = isExpanded, onRequestClick = onRequestClick)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun EngineMetaStrip(snap: StrataSnapshot) {
    val eng = snap.engine
    val ver = eng.strVal("version") ?: snap.v1Status.strVal("engine") ?: "—"
    val ctx = eng.intVal("max_context") ?: eng.intVal("context")
    val kv = eng.strVal("kv")
    val draft = eng.strVal("drafting")
    val totalSlots = eng.intVal("total_slots")
    val uptime = snap.v1Status.doubleVal("uptime_s")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusBadge(
            label = snap.backend.displayLabel,
            containerColor = StrataColors.Blue,
        )
        Text(
            text = snap.modelName,
            color = StrataColors.TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            maxLines = 1,
        )
        if (ver != "—") {
            val formattedVer = if (ver.startsWith("v") || ver.startsWith("b") || ver.startsWith("vLLM") || ver.startsWith("SGLang")) ver else "v$ver"
            Text(formattedVer, style = MonoMetric.copy(color = StrataColors.Blue, fontSize = 11.sp))
        }
        ctx?.let { Text("· ${Formatters.fmtCtx(it)} ctx", style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 11.sp)) }
        totalSlots?.let { Text("· $it slots", style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 11.sp)) }
        if (!kv.isNullOrBlank() && kv != "—") {
            Text("· KV $kv", style = MonoMetric.copy(color = StrataColors.TextSecondary, fontSize = 11.sp))
        }
        if (!draft.isNullOrBlank() && draft != "none") {
            val spec = eng.intVal("spec")
            Text("· $draft${spec?.let { " (spec=$it)" } ?: ""}", style = MonoMetric.copy(color = StrataColors.Purple, fontSize = 11.sp))
        }
        uptime?.let { Text("· up ${Formatters.fmtDuration(it)}", style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 11.sp)) }
        if (snap.connected) {
            Text("· ${snap.pollLatencyMs.toInt()}ms", style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 11.sp))
        }
    }
}

@Composable
private fun LiveInferenceCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    SectionCard(title = "Live Inference", modifier = modifier) {
        if (!snap.connected) {
            Text("Waiting for inference server…", color = StrataColors.Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            snap.error?.let { Text(it, color = StrataColors.TextMuted, fontSize = 11.sp) }
            return@SectionCard
        }
        val live = snap.live
        val st = snap.status
        val state = (live.strVal("state") ?: if (st.boolVal("busy")) "generating" else "idle").lowercase()
        val phase = (live.strVal("phase") ?: st.strVal("phase") ?: "").lowercase()
        val queued = live.intVal("queued") ?: st.intVal("queued") ?: 0

        val busy = snap.isBusy
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                !busy && state == "ready" -> StatusBadge("● READY", StrataColors.SurfaceVariant, StrataColors.Cyan)
                !busy -> StatusBadge("○ IDLE", StrataColors.SurfaceVariant, StrataColors.TextMuted)
                phase == "thinking" -> StatusBadge("⚡ THINKING", StrataColors.Amber)
                phase == "prefill" || phase == "reading" -> StatusBadge("⟳ PREFILLING", StrataColors.Blue)
                else -> {
                    val label = if (phase.isNotEmpty() && phase != state) {
                        "${state.uppercase()} · ${phase.uppercase()}"
                    } else {
                        state.uppercase()
                    }
                    StatusBadge("⚡ $label", StrataColors.Green)
                }
            }
            Text(
                if (queued > 0) "+$queued queued" else "0 queued",
                style = MonoMetric.copy(
                    color = if (queued > 0) StrataColors.Amber else StrataColors.TextMuted,
                    fontWeight = if (queued > 0) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 11.sp,
                ),
            )
        }
        Spacer(Modifier.height(6.dp))

        val tokS = live.doubleVal("tok_s")
        val tokSMean = live.doubleVal("tok_s_mean") ?: st.doubleVal("tokens_per_s_mean")
        val prefillS = live.doubleVal("prefill_tok_s_mean")
        val promptTok = live.intVal("prompt_tokens") ?: st.intVal("prompt_tokens")
        val reused = live.intVal("reused")
        val generated = live.intVal("generated") ?: st.intVal("generated")
        val maxTok = live.intVal("max_tokens") ?: st.intVal("max_tokens")
        val thinkBudget = st.intVal("thinking_budget")
        val elapsed = live.doubleVal("elapsed_s") ?: st.doubleVal("elapsed_s")

        KeyValueRow(
            label = "Decode",
            value = buildString {
                if (tokS != null && (busy || tokS > 0.0)) append(String.format(Locale.US, "%.1f tok/s", tokS))
                else append("— tok/s")
                tokSMean?.let { append(String.format(Locale.US, " (mean %.1f)", it)) }
            },
            valueColor = if ((tokS ?: 0.0) > 0.1) StrataColors.Green else StrataColors.TextMuted,
            boldValue = true,
            labelWidth = 64.dp,
        )
        KeyValueRow(
            label = "Prefill",
            value = if (prefillS != null && prefillS > 0.0) "${Formatters.fmtInt(prefillS)} tok/s" else "—",
            valueColor = StrataColors.Cyan,
            labelWidth = 64.dp,
        )
        KeyValueRow(
            label = "Prompt",
            value = if (promptTok != null) {
                val reusePart = if (reused != null && promptTok > 0 && reused <= promptTok) {
                    " (${Formatters.fmtInt(reused)} · ${(reused.toDouble() / promptTok * 100).toInt()}%)"
                } else ""
                "${Formatters.fmtInt(promptTok)}$reusePart"
            } else "—",
            labelWidth = 64.dp,
        )
        KeyValueRow(
            label = "Elapsed",
            value = Formatters.fmtDuration(elapsed),
            labelWidth = 64.dp,
        )
        if (generated != null) {
            Spacer(Modifier.height(4.dp))
            when {
                phase == "thinking" && thinkBudget != null && thinkBudget > 0 ->
                    ProgressBarRow(
                        label = "Think",
                        pct = min(100.0, generated.toDouble() / thinkBudget * 100.0),
                        rightText = "${Formatters.fmtInt(generated)}/${Formatters.fmtInt(thinkBudget)}",
                        barColor = StrataColors.Amber,
                    )
                maxTok != null && maxTok > 0 ->
                    ProgressBarRow(
                        label = "Output",
                        pct = min(100.0, generated.toDouble() / maxTok * 100.0),
                        rightText = "${Formatters.fmtInt(generated)}/${Formatters.fmtInt(maxTok)}",
                        barColor = StrataColors.Green,
                    )
                else ->
                    KeyValueRow("Output", Formatters.fmtInt(generated), labelWidth = 64.dp)
            }
        }
        val admitted = snap.activeRequests.firstOrNull { it.state == "admitted" }
        val waitingCount = snap.activeRequests.count { it.state != "admitted" }
        if (admitted != null || waitingCount > 0) {
            Spacer(Modifier.height(4.dp))
            val qStr = buildString {
                if (admitted != null) {
                    append("▶ ${admitted.id.take(8)}")
                    admitted.firstEngineTokenS?.let { append(String.format(Locale.US, " (TTFT %.2fs)", it)) }
                }
                if (waitingCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("$waitingCount waiting")
                }
            }
            KeyValueRow("Queue", qStr, valueColor = StrataColors.Green, labelWidth = 64.dp)
        }
    }
}

@Composable
private fun EngineDetailTailCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    if (!snap.connected) {
        SectionCard(title = if (snap.hasCap("tail")) "Live Output Tail" else "Active Slots", modifier = modifier) {
            Text("Disconnected.", color = StrataColors.TextMuted, fontSize = 11.5.sp)
        }
        return
    }
    if (snap.slots.isNotEmpty() && !snap.hasCap("tail")) {
        val busyN = snap.slots.count { it.isProcessing }
        SectionCard(title = "Active & Idle Slots ($busyN/${snap.slots.size} busy)", modifier = modifier) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                snap.slots.take(8).forEach { slot ->
                    if (slot.isProcessing) {
                        val used = slot.promptTokens + slot.decoded
                        val pct = if (slot.nCtx > 0) min(100.0, used.toDouble() / slot.nCtx * 100.0) else 0.0
                        ProgressBarRow(
                            label = "Slot ${slot.id}",
                            pct = pct,
                            rightText = "in ${Formatters.fmtCompactInt(slot.promptTokens)}→${Formatters.fmtCompactInt(slot.decoded)} (${pct.toInt()}%)",
                            barColor = StrataColors.Green,
                            labelWidth = 48.dp,
                        )
                    } else {
                        KeyValueRow(
                            label = "Slot ${slot.id}",
                            value = "○ IDLE (${Formatters.fmtCtx(slot.nCtx)} ctx)",
                            valueColor = StrataColors.TextSubtle,
                            labelWidth = 48.dp,
                        )
                    }
                }
            }
        }
        return
    }
    when (snap.backend) {
        BackendType.VLLM -> {
            val kvPct = snap.conversationCache.doubleVal("kv_cache_pct")
            val running = snap.engine.intVal("active_slots") ?: 0
            val queued = snap.live.intVal("queued") ?: 0
            SectionCard(title = "vLLM / SGLang Engine Status", modifier = modifier) {
                KeyValueRow("Active", "$running running · $queued waiting", valueColor = if (running > 0) StrataColors.Green else StrataColors.TextMuted)
                if (kvPct != null) {
                    Spacer(Modifier.height(6.dp))
                    ProgressBarRow(
                        label = "KV Pool",
                        pct = kvPct,
                        rightText = String.format(Locale.US, "%.1f%%", kvPct),
                        barColor = StrataColors.pctColor(kvPct, 75.0, 90.0),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Live text tail is only available on Strata backends.", color = StrataColors.TextSubtle, fontSize = 11.sp, fontStyle = FontStyle.Italic)
            }
        }
        BackendType.OLLAMA -> {
            val sizeTot = snap.engine.longVal("size_bytes") ?: 0L
            val sizeVram = snap.engine.longVal("size_vram_bytes") ?: 0L
            SectionCard(title = "Ollama Loaded Residency", modifier = modifier) {
                if (sizeTot > 0L) {
                    val pct = sizeVram.toDouble() / sizeTot * 100.0
                    KeyValueRow("Footprint", Formatters.fmtBytesGib(sizeTot), boldValue = true)
                    Spacer(Modifier.height(6.dp))
                    ProgressBarRow("VRAM", pct, "${Formatters.fmtBytesGib(sizeVram)} (${pct.toInt()}%)", StrataColors.Cyan)
                } else {
                    Text("No model currently resident in memory.", color = StrataColors.TextSubtle, fontSize = 11.5.sp, fontStyle = FontStyle.Italic)
                }
            }
        }
        else -> {
            val phase = (snap.status.strVal("phase") ?: snap.live.strVal("phase") ?: "").lowercase()
            val tail = snap.status.strVal("tail")?.trim('\n').orEmpty()
            val title = when {
                phase == "thinking" -> "Live Tail · Thinking"
                snap.isBusy -> "Live Tail · Answering"
                else -> "Live Output Tail (Idle)"
            }
            SectionCard(title = title, modifier = modifier) {
                if (tail.isEmpty()) {
                    Text(
                        if (snap.isBusy) "Prefilling prompt / waiting for first token…" else "No active generation. Tail will appear here when busy.",
                        color = StrataColors.TextSubtle,
                        fontSize = 11.sp,
                        fontStyle = FontStyle.Italic,
                    )
                } else {
                    val clipped = if (tail.length > 650) "…" + tail.takeLast(650) else tail
                    Text(
                        text = clipped,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontStyle = if (phase == "thinking") FontStyle.Italic else FontStyle.Normal,
                        color = if (phase == "thinking") StrataColors.Amber else StrataColors.TextPrimary,
                        maxLines = 10,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SparklinesCard(
    snap: StrataSnapshot,
    onChartClick: (String, List<Float>, String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(title = "Live Trends (tap chart to expand)", modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            SparklineRow(
                "Decode", snap.histTokS, "tok/s", StrataColors.BlueDark, StrataColors.Green, StrataColors.Green,
                onClick = { onChartClick("${snap.serverName} · Decode Throughput", snap.histTokS, "tok/s", StrataColors.BlueDark, StrataColors.Green, StrataColors.Green) },
            )
            SparklineRow(
                "GPU", snap.histGpuUtil, "%", StrataColors.Blue, StrataColors.Purple, StrataColors.Purple,
                onClick = { onChartClick("${snap.serverName} · GPU Utilization", snap.histGpuUtil, "%", StrataColors.Blue, StrataColors.Purple, StrataColors.Purple) },
            )
            SparklineRow(
                "Power", snap.histGpuPower, "W", StrataColors.Amber, StrataColors.Red, StrataColors.Amber,
                onClick = { onChartClick("${snap.serverName} · GPU Power", snap.histGpuPower, "W", StrataColors.Amber, StrataColors.Red, StrataColors.Amber) },
            )
            SparklineRow(
                "Temp", snap.histGpuTemp, "°C", StrataColors.Green, StrataColors.Red, StrataColors.Red,
                onClick = { onChartClick("${snap.serverName} · GPU Temperature", snap.histGpuTemp, "°C", StrataColors.Green, StrataColors.Red, StrataColors.Red) },
            )
            if (snap.histGttGib.size >= 2) {
                SparklineRow(
                    "GTT", snap.histGttGib, "GiB", StrataColors.Cyan, StrataColors.Amber, StrataColors.Cyan,
                    onClick = { onChartClick("${snap.serverName} · Unified GTT Pool", snap.histGttGib, "GiB", StrataColors.Cyan, StrataColors.Amber, StrataColors.Cyan) },
                )
            } else {
                SparklineRow(
                    "RAM", snap.histRamGib, "GiB", StrataColors.Cyan, StrataColors.Amber, StrataColors.Cyan,
                    onClick = { onChartClick("${snap.serverName} · System RAM", snap.histRamGib, "GiB", StrataColors.Cyan, StrataColors.Amber, StrataColors.Cyan) },
                )
            }
        }
    }
}

@Composable
private fun HardwareCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    val hw = snap.hardware
    val hws = snap.hardwareStatic
    val g = snap.sysfsGpu
    val srcLabel = Formatters.gpuSourceLabel(snap.gpuSource)

    SectionCard(title = "Hardware & Unified Memory ($srcLabel)", modifier = modifier) {
        val rawGpuName = hws.strVal("gpu_name") ?: "GPU"
        val cpuName = hws.strVal("cpu_name") ?: ""
        val gpuName = if (rawGpuName == "AMD Radeon" && "Radeon " in cpuName) {
            "AMD " + cpuName.substringAfter("Radeon ").trim()
        } else rawGpuName

        val pcieGen = hw.intVal("gpu_pcie_gen")
        val pcieW = hw.intVal("gpu_pcie_width")
        Text(
            text = buildString {
                append(gpuName)
                g?.sclkMhz?.let { append("  ${it.toInt()} MHz") }
                if (pcieGen != null && pcieW != null) append("  ·  PCIe Gen$pcieGen x$pcieW")
            },
            color = StrataColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))

        val util = g?.gpuBusyPct ?: hw.doubleVal("gpu_util")
        val temp = g?.tempC ?: hw.doubleVal("gpu_temp")
        val pwr = g?.powerW ?: hw.doubleVal("gpu_power")
        val pwrLim = hw.doubleVal("gpu_power_limit")
        if (util != null) {
            ProgressBarRow(
                label = "GPU",
                pct = util,
                rightText = buildString {
                    append("${util.toInt()}%")
                    temp?.let { append(String.format(Locale.US, " · %.1f°C", it)) }
                    pwr?.let { append(String.format(Locale.US, " · %.0f", it)); append(pwrLim?.let { lim -> "/${lim.toInt()}W" } ?: "W") }
                },
                barColor = StrataColors.Purple,
            )
            Spacer(Modifier.height(6.dp))
        }

        val vramU = g?.vramUsedBytes?.toDouble() ?: hw.doubleVal("gpu_mem_used")
        val vramT = g?.vramTotalBytes?.toDouble() ?: hw.doubleVal("gpu_mem_total")
        val isDiscrete = g?.gttTotalBytes == null && vramU != null && vramT != null && vramT > 2.0 * 1024 * 1024 * 1024

        when {
            g?.gttUsedBytes != null && (g.gttTotalBytes ?: 0L) > 0L -> {
                val pct = g.gttUsedBytes.toDouble() / g.gttTotalBytes!! * 100.0
                ProgressBarRow(
                    label = "GTT",
                    pct = pct,
                    rightText = "${Formatters.fmtBytesGib(g.gttUsedBytes)}/${Formatters.fmtBytesGib(g.gttTotalBytes)} (${pct.toInt()}%)",
                    barColor = StrataColors.pctColor(pct, 75.0, 90.0),
                )
            }
            isDiscrete -> {
                val pct = vramU / vramT * 100.0
                ProgressBarRow(
                    label = "VRAM",
                    pct = pct,
                    rightText = "${Formatters.fmtBytesGib(vramU)}/${Formatters.fmtBytesGib(vramT)} (${pct.toInt()}%)",
                    barColor = StrataColors.pctColor(pct, 80.0, 93.0),
                )
            }
            else -> {
                val vfree = snap.engine.doubleVal("vram_free_mib")
                val fallbackMsg = if (snap.gpuSource == "gpu-agent") {
                    "— (shared w/ Sys RAM)"
                } else {
                    "— (add gpu-agent)"
                }
                KeyValueRow(
                    "GPU Mem",
                    if (vfree != null) "Engine free ${Formatters.fmtMibAuto(vfree)}" else fallbackMsg,
                    valueColor = if (vfree != null) StrataColors.Cyan else StrataColors.TextSubtle,
                )
            }
        }
        Spacer(Modifier.height(5.dp))

        val ramU = hw.doubleVal("ram_used")
        val ramT = hw.doubleVal("ram_total")
        if (ramU != null && ramT != null && ramT > 0.0) {
            val pct = ramU / ramT * 100.0
            ProgressBarRow(
                label = "Sys RAM",
                pct = pct,
                rightText = "${Formatters.fmtBytesGib(ramU)}/${Formatters.fmtBytesGib(ramT)} (${pct.toInt()}%)",
                barColor = StrataColors.pctColor(pct, 82.0, 93.0),
            )
            Spacer(Modifier.height(5.dp))
        }

        val cpuPct = hw.doubleVal("cpu")
        val cores = hws.intVal("cores")
        val threads = hws.intVal("threads")
        if (cpuPct != null) {
            ProgressBarRow(
                label = "CPU",
                pct = cpuPct,
                rightText = String.format(Locale.US, "%.1f%%", cpuPct) + (if (cores != null && threads != null) " · ${cores}C/${threads}T" else ""),
                barColor = StrataColors.pctColor(cpuPct, 70.0, 90.0),
            )
        }
        val dr = hw.doubleVal("disk_read_mb")
        val dw = hw.doubleVal("disk_write_mb")
        if (dr != null || dw != null) {
            Spacer(Modifier.height(4.dp))
            KeyValueRow("Disk I/O", String.format(Locale.US, "R: %.1f · W: %.1f MB/s", dr ?: 0.0, dw ?: 0.0), valueColor = StrataColors.TextMuted)
        }
    }
}

@Composable
private fun SpeculationCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    val eng = snap.engine
    val tot = snap.totals
    val off = tot.intVal("drafts_offered") ?: 0
    val acc = tot.intVal("drafts_accepted") ?: 0

    if (snap.backend != BackendType.STRATA && !snap.hasCap("speculation") && off == 0) {
        SectionCard(title = "Engine & Capabilities", modifier = modifier) {
            KeyValueRow("Backend", snap.backend.displayLabel, valueColor = StrataColors.Blue, boldValue = true)
            when (snap.backend) {
                BackendType.LLAMACPP -> {
                    val metricsOn = eng.boolVal("metrics_enabled")
                    KeyValueRow(
                        "Metrics",
                        if (metricsOn) "Prometheus active" else "disabled (--metrics)",
                        valueColor = if (metricsOn) StrataColors.Green else StrataColors.Amber,
                    )
                }
                BackendType.VLLM -> KeyValueRow("Metrics", "Prometheus active", valueColor = StrataColors.Green)
                BackendType.OLLAMA -> KeyValueRow("Loaded", "${eng.intVal("loaded_models") ?: 0} model(s)")
                else -> Unit
            }
        }
        return
    }

    SectionCard(title = "Speculative Decoding", modifier = modifier) {
        val drafter = eng.strVal("drafting") ?: "none"
        val spec = eng.intVal("spec")
        KeyValueRow("Engine", drafter + (spec?.let { " (spec=$it)" } ?: ""), valueColor = StrataColors.Purple, boldValue = true)
        Spacer(Modifier.height(4.dp))
        if (off > 0) {
            val pct = acc.toDouble() / off * 100.0
            ProgressBarRow("Accept", pct, String.format(Locale.US, "%.1f%%", pct), StrataColors.Purple, labelWidth = 52.dp)
            KeyValueRow("Totals", "${Formatters.fmtCompactInt(acc)} / ${Formatters.fmtCompactInt(off)}", labelWidth = 52.dp)
        } else {
            Text("No draft samples yet.", color = StrataColors.TextSubtle, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ConvCacheCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    val cc = snap.conversationCache
    when (snap.backend) {
        BackendType.LLAMACPP -> {
            val slots = cc.intVal("slots") ?: snap.slots.size
            val active = cc.intVal("parked") ?: 0
            val pTok = cc.intVal("prompt_tokens") ?: 0
            val rTok = cc.intVal("reused_tokens") ?: 0
            SectionCard(title = "Prompt Cache & Slots", modifier = modifier) {
                ProgressBarRow("Slots", if (slots > 0) active.toDouble() / slots * 100.0 else 0.0, "$active/$slots", StrataColors.Cyan, labelWidth = 52.dp)
                KeyValueRow("Reuse", if (pTok > 0) String.format(Locale.US, "%.1f%% tokens", rTok.toDouble() / pTok * 100.0) else "—", valueColor = StrataColors.Green, labelWidth = 52.dp)
            }
        }
        BackendType.VLLM -> {
            val kvPct = cc.doubleVal("kv_cache_pct")
            val pTok = cc.intVal("prompt_tokens") ?: 0
            val rTok = cc.intVal("reused_tokens") ?: 0
            SectionCard(title = "KV Cache & Prefix Reuse", modifier = modifier) {
                if (kvPct != null) {
                    ProgressBarRow("KV Used", kvPct, String.format(Locale.US, "%.1f%%", kvPct), StrataColors.pctColor(kvPct, 75.0, 90.0), labelWidth = 56.dp)
                }
                KeyValueRow("Prefix", if (pTok > 0) String.format(Locale.US, "%.1f%% hit", rTok.toDouble() / pTok * 100.0) else "—", valueColor = StrataColors.Green, labelWidth = 56.dp)
            }
        }
        BackendType.OLLAMA -> {
            val tot = snap.engine.longVal("size_bytes") ?: 0L
            val vram = snap.engine.longVal("size_vram_bytes") ?: 0L
            SectionCard(title = "Model Residency", modifier = modifier) {
                KeyValueRow("Total", Formatters.fmtBytesGib(tot), labelWidth = 52.dp)
                if (tot > 0L) {
                    val pct = vram.toDouble() / tot * 100.0
                    ProgressBarRow("VRAM", pct, "${pct.toInt()}%", StrataColors.Cyan, labelWidth = 52.dp)
                }
            }
        }
        else -> {
            val slots = cc.intVal("slots") ?: 0
            val parked = cc.intVal("parked") ?: 0
            val budgetMib = cc.doubleVal("budget_mib") ?: 0.0
            val usedMib = (cc.doubleVal("bytes") ?: 0.0) / (1024.0 * 1024.0)
            val pTok = cc.intVal("prompt_tokens") ?: 0
            val rTok = cc.intVal("reused_tokens") ?: 0
            SectionCard(title = "Conversation KV Cache", modifier = modifier) {
                ProgressBarRow("Slots", if (slots > 0) parked.toDouble() / slots * 100.0 else 0.0, "$parked/$slots", StrataColors.Cyan, labelWidth = 54.dp)
                Spacer(Modifier.height(3.dp))
                ProgressBarRow("Mem", if (budgetMib > 0.0) usedMib / budgetMib * 100.0 else 0.0, "${Formatters.fmtMibAuto(usedMib)}", StrataColors.pctColor(if (budgetMib > 0.0) usedMib / budgetMib * 100.0 else 0.0, 80.0, 95.0), labelWidth = 54.dp)
                KeyValueRow("Reuse", if (pTok > 0) String.format(Locale.US, "%.1f%% tokens", rTok.toDouble() / pTok * 100.0) else "—", valueColor = StrataColors.Green, labelWidth = 54.dp)
            }
        }
    }
}

@Composable
private fun ExpertTotalsCard(snap: StrataSnapshot, modifier: Modifier = Modifier) {
    val eng = snap.engine
    val tot = snap.totals
    val reqs = tot.intVal("requests") ?: 0
    val pTok = tot.intVal("prompt_tokens") ?: 0
    val oTok = tot.intVal("output_tokens") ?: 0
    val decMs = tot.doubleVal("decode_ms") ?: 0.0
    val avgDec = if (decMs > 0.0) oTok / (decMs / 1000.0) else (snap.live.doubleVal("tok_s_mean") ?: 0.0)

    val title = if (snap.backend == BackendType.STRATA) "Expert Cache & Totals" else "Session Totals & Rates"
    SectionCard(title = title, modifier = modifier) {
        if (snap.backend == BackendType.STRATA) {
            val slots = eng.intVal("expert_slots")
            val mib = eng.doubleVal("expert_cache_mib")
            KeyValueRow(
                "Experts",
                if (slots != null && slots > 0) "${Formatters.fmtInt(slots)}${mib?.let { " (${Formatters.fmtMibAuto(it)})" } ?: ""}" else "—",
                labelWidth = 58.dp,
            )
            val hits = snap.completedRequests.take(10).mapNotNull { it.hitRate }
            KeyValueRow(
                "HitRate",
                if (hits.isNotEmpty()) {
                    val avg = hits.average()
                    String.format(Locale.US, "%.1f%%", if (avg <= 1.0) avg * 100.0 else avg)
                } else "100% resident",
                valueColor = StrataColors.Green,
                labelWidth = 58.dp,
            )
        }
        KeyValueRow("Session", "${Formatters.fmtInt(reqs)} reqs", boldValue = true, labelWidth = 58.dp)
        KeyValueRow("Tokens", "${Formatters.fmtCompactInt(pTok)} in · ${Formatters.fmtCompactInt(oTok)} out", labelWidth = 58.dp)
        KeyValueRow("AvgDec", if (avgDec > 0.0) String.format(Locale.US, "%.1f tok/s", avgDec) else "—", valueColor = StrataColors.Cyan, labelWidth = 58.dp)
    }
}

@Composable
private fun RequestsCard(
    snap: StrataSnapshot,
    isExpanded: Boolean,
    onRequestClick: (RequestItem) -> Unit,
) {
    val useJobs = snap.jobs.isNotEmpty() && (
        snap.backend != BackendType.STRATA ||
            (snap.activeRequests.isEmpty() && snap.completedRequests.isEmpty())
        )
    if (useJobs) {
        val activeJobs = snap.jobs.filter { it.state == "running" }
        val doneJobs = snap.jobs.filter { it.state != "running" }
        val visibleJobs = snap.jobs.take(100)
        SectionCard(title = "Requests (proxy) — ${activeJobs.size} active · ${doneJobs.size} recent (tap for detail)") {
            if (isExpanded) {
                val h = MonoMetric.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StrataColors.TextMuted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StrataColors.SurfaceVariant, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("ID", style = h, modifier = Modifier.width(72.dp))
                    Text("Age", style = h, modifier = Modifier.width(38.dp))
                    Text("State", style = h, modifier = Modifier.width(62.dp))
                    Text("Client", style = h, modifier = Modifier.weight(1.2f))
                    Text("Prompt", style = h, modifier = Modifier.width(56.dp))
                    Text("Reuse", style = h, modifier = Modifier.width(44.dp))
                    Text("Out", style = h, modifier = Modifier.width(46.dp))
                    Text("TTFT", style = h, modifier = Modifier.width(46.dp))
                    Text("Dec", style = h, modifier = Modifier.width(44.dp))
                    Text("Dur", style = h, modifier = Modifier.width(48.dp))
                }
            }
            visibleJobs.forEachIndexed { idx, job ->
                if (idx > 0) HorizontalDivider(color = StrataColors.Border.copy(alpha = 0.45f))
                JobRow(job, snap.sampledAt, isExpanded, onClick = { onRequestClick(job) })
            }
        }
        return
    }

    val active = snap.activeRequests
    val completed = snap.completedRequests.take(50)
    SectionCard(title = "Requests — ${active.size} active · ${completed.size} recent (tap for detail)") {
        if (active.isEmpty() && completed.isEmpty()) {
            Text("No requests recorded yet.", color = StrataColors.TextSubtle, fontSize = 11.5.sp, fontStyle = FontStyle.Italic)
            return@SectionCard
        }

        if (isExpanded) {
            val h = MonoMetric.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StrataColors.TextMuted)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StrataColors.SurfaceVariant, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text("ID", style = h, modifier = Modifier.weight(1.2f))
                Text("Age", style = h, modifier = Modifier.width(42.dp))
                Text("State", style = h, modifier = Modifier.width(74.dp))
                Text("Prompt", style = h, modifier = Modifier.width(62.dp))
                Text("Reuse", style = h, modifier = Modifier.width(46.dp))
                Text("Out", style = h, modifier = Modifier.width(52.dp))
                Text("TTFT", style = h, modifier = Modifier.width(48.dp))
                Text("Dec", style = h, modifier = Modifier.width(46.dp))
                Text("Draft", style = h, modifier = Modifier.width(42.dp))
                Text("Dur", style = h, modifier = Modifier.width(52.dp))
            }
        }

        active.forEach { req ->
            RequestRow(req, snap.sampledAt, isExpanded, onClick = { onRequestClick(req) })
            HorizontalDivider(color = StrataColors.Border.copy(alpha = 0.45f))
        }
        completed.forEachIndexed { idx, req ->
            if (idx > 0) HorizontalDivider(color = StrataColors.Border.copy(alpha = 0.45f))
            CompletedRow(req, snap.sampledAt, isExpanded, onClick = { onRequestClick(req) })
        }
    }
}

@Composable
private fun RequestRow(req: ActiveRequest, now: Double, isExpanded: Boolean, onClick: () -> Unit) {
    val admitted = req.state == "admitted"
    val color = if (admitted) StrataColors.Green else StrataColors.Amber
    val stateLabel = if (admitted) "▶ RUN" else "◌ QUEUE"
    val s = MonoMetric.copy(fontSize = 10.5.sp)

    if (isExpanded) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(req.id.take(10), style = s.copy(color = StrataColors.Blue, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1.2f))
            Text(Formatters.fmtAge(if (admitted) req.admittedAt else req.queuedAt, now), style = s, modifier = Modifier.width(42.dp))
            Text(stateLabel, style = s.copy(color = color, fontWeight = FontWeight.Bold), modifier = Modifier.width(74.dp))
            Text(req.promptTokens?.let { Formatters.fmtCompactInt(it) } ?: "—", style = s, modifier = Modifier.width(62.dp))
            Text("—", style = s, modifier = Modifier.width(46.dp))
            Text(req.generated?.let { Formatters.fmtCompactInt(it) } ?: "…", style = s, modifier = Modifier.width(52.dp))
            Text(req.firstEngineTokenS?.let { String.format(Locale.US, "%.2fs", it) } ?: "—", style = s, modifier = Modifier.width(48.dp))
            Text("—", style = s, modifier = Modifier.width(46.dp))
            Text("—", style = s, modifier = Modifier.width(42.dp))
            Text(req.queuedAt?.let { Formatters.fmtDuration(now - it) } ?: "—", style = s, modifier = Modifier.width(52.dp))
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(req.id.take(12), style = s.copy(color = StrataColors.Blue, fontWeight = FontWeight.Bold))
                Text(stateLabel, style = s.copy(color = color, fontWeight = FontWeight.Bold))
            }
            Text(
                "in ${req.promptTokens?.let { Formatters.fmtCompactInt(it) } ?: "—"} · out ${req.generated?.let { Formatters.fmtCompactInt(it) } ?: "…"} · ${req.queuedAt?.let { Formatters.fmtDuration(now - it) } ?: "—"}",
                style = s.copy(color = StrataColors.TextMuted, fontSize = 10.sp),
            )
        }
    }
}

@Composable
private fun CompletedRow(req: CompletedRequest, now: Double, isExpanded: Boolean, onClick: () -> Unit) {
    val finish = req.finish.ifBlank { "done" }
    val finishColor = when (finish) {
        "stop" -> StrataColors.Green
        "tool_calls" -> StrataColors.Purple
        "length" -> StrataColors.Amber
        "cancelled", "error" -> StrataColors.Red
        else -> StrataColors.TextSecondary
    }
    val s = MonoMetric.copy(fontSize = 10.5.sp)

    if (isExpanded) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(req.id.take(10), style = s, modifier = Modifier.weight(1.2f))
            Text(Formatters.fmtAge(req.time, now), style = s.copy(color = StrataColors.TextMuted), modifier = Modifier.width(42.dp))
            Text(finish, style = s.copy(color = finishColor), modifier = Modifier.width(74.dp))
            Text(Formatters.fmtCompactInt(req.promptTokens), style = s, modifier = Modifier.width(62.dp))
            Text(req.reusePct?.let { "${it.toInt()}%" } ?: "—", style = s.copy(color = StrataColors.Cyan), modifier = Modifier.width(46.dp))
            Text(Formatters.fmtCompactInt(req.outputTokens), style = s, modifier = Modifier.width(52.dp))
            Text(req.firstEngineTokenS?.let { String.format(Locale.US, "%.2fs", it) } ?: "—", style = s, modifier = Modifier.width(48.dp))
            Text(req.decodeTokS?.let { String.format(Locale.US, "%.1f", it) } ?: "—", style = s.copy(color = StrataColors.Cyan, fontWeight = FontWeight.Bold), modifier = Modifier.width(46.dp))
            Text(req.draftAcceptPct?.let { "${it.toInt()}%" } ?: "—", style = s.copy(color = StrataColors.Purple), modifier = Modifier.width(42.dp))
            Text(Formatters.fmtDuration(req.durationS), style = s, modifier = Modifier.width(52.dp))
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${req.id.take(12)} · ${Formatters.fmtAge(req.time, now)}", style = s.copy(color = StrataColors.TextPrimary))
                Text(finish, style = s.copy(color = finishColor, fontWeight = FontWeight.Medium))
            }
            Text(
                "in ${Formatters.fmtCompactInt(req.promptTokens)}${req.reusePct?.let { " (${it.toInt()}%)" } ?: ""} → out ${Formatters.fmtCompactInt(req.outputTokens)} · ${req.decodeTokS?.let { String.format(Locale.US, "%.1f t/s", it) } ?: "—"} · ${Formatters.fmtDuration(req.durationS)}",
                style = s.copy(color = StrataColors.TextMuted, fontSize = 10.sp),
            )
        }
    }
}

@Composable
private fun JobRow(job: JobRecord, now: Double, isExpanded: Boolean, onClick: () -> Unit) {
    val running = job.state == "running"
    val stateLabel = when (job.state) {
        "running" -> "▶ RUN"
        "done" -> job.finishReason ?: "done"
        "cancelled" -> "cancel"
        else -> job.statusCode?.toString() ?: "error"
    }
    val stateColor = when (job.state) {
        "running", "done" -> StrataColors.Green
        "cancelled" -> StrataColors.Amber
        else -> StrataColors.Red
    }
    val ageRef = job.finishedAt ?: job.startedAt
    val durVal = job.durationS ?: if (job.startedAt > 0.0 && now > 0.0) (now - job.startedAt).coerceAtLeast(0.0) else null
    val s = MonoMetric.copy(fontSize = 10.5.sp)

    if (isExpanded) {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    job.id.take(10),
                    style = s.copy(color = if (running) StrataColors.Blue else StrataColors.TextPrimary, fontWeight = if (running) FontWeight.Bold else FontWeight.Normal),
                    modifier = Modifier.width(72.dp),
                    maxLines = 1,
                )
                Text(Formatters.fmtAge(ageRef, now), style = s.copy(color = StrataColors.TextMuted), modifier = Modifier.width(38.dp))
                Text(stateLabel.take(8), style = s.copy(color = stateColor, fontWeight = if (running) FontWeight.Bold else FontWeight.Normal), modifier = Modifier.width(62.dp), maxLines = 1)
                Text(
                    job.clientLabel,
                    style = s.copy(color = if (job.clientLabel != "—") StrataColors.Purple else StrataColors.TextSubtle),
                    modifier = Modifier.weight(1.2f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(job.promptTokens?.let { Formatters.fmtCompactInt(it) } ?: "—", style = s, modifier = Modifier.width(56.dp))
                Text(job.reusePct?.let { "${it.toInt()}%" } ?: "—", style = s.copy(color = StrataColors.Cyan), modifier = Modifier.width(44.dp))
                Text(job.outputTokens?.let { Formatters.fmtCompactInt(it) } ?: if (running) "…" else "—", style = s, modifier = Modifier.width(46.dp))
                Text(job.firstByteS?.let { String.format(Locale.US, "%.2fs", it) } ?: "—", style = s, modifier = Modifier.width(46.dp))
                Text(job.decodeTokS?.let { String.format(Locale.US, "%.1f", it) } ?: "—", style = s.copy(color = StrataColors.Cyan, fontWeight = FontWeight.Bold), modifier = Modifier.width(44.dp))
                Text(Formatters.fmtDuration(durVal), style = s, modifier = Modifier.width(48.dp))
            }
            if (!job.promptPreview.isNullOrBlank()) {
                Text(
                    "\"${job.promptPreview}\"",
                    style = s.copy(color = StrataColors.TextMuted, fontSize = 9.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildString {
                        append(job.id.take(10))
                        if (job.clientLabel != "—") { append(" · @"); append(job.clientLabel) }
                        append(" · "); append(Formatters.fmtAge(ageRef, now))
                    },
                    style = s.copy(color = if (job.clientLabel != "—") StrataColors.Purple else StrataColors.TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(stateLabel.take(8), style = s.copy(color = stateColor, fontWeight = FontWeight.Medium))
            }
            Text(
                buildString {
                    append("in "); append(job.promptTokens?.let { Formatters.fmtCompactInt(it) } ?: "—")
                    job.reusePct?.let { append(" (${it.toInt()}%)") }
                    append(" → out "); append(job.outputTokens?.let { Formatters.fmtCompactInt(it) } ?: if (running) "…" else "—")
                    append(" · "); append(job.decodeTokS?.let { String.format(Locale.US, "%.1f t/s", it) } ?: "—")
                    append(" · "); append(Formatters.fmtDuration(durVal))
                },
                style = s.copy(color = StrataColors.TextMuted, fontSize = 10.sp),
            )
            if (!job.promptPreview.isNullOrBlank()) {
                Text(
                    "\"${job.promptPreview}\"",
                    style = s.copy(color = StrataColors.TextSubtle, fontSize = 9.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
