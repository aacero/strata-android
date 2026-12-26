package io.github.aacero.strata.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import io.github.aacero.strata.data.model.APP_ACRONYM
import io.github.aacero.strata.data.model.ActiveRequest
import io.github.aacero.strata.data.model.ActivityEvent
import io.github.aacero.strata.data.model.CompletedRequest
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.model.JobRecord
import io.github.aacero.strata.data.model.POLL_INTERVALS_SEC
import io.github.aacero.strata.data.model.RequestItem
import io.github.aacero.strata.ui.components.KeyValueRow
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailSheet(item: RequestItem, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StrataColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (item) {
                is JobRecord -> {
                    Text("Job Detail  ${item.id}", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    val reuseStr = when {
                        item.reusePct != null && item.reusedTokens != null ->
                            String.format(Locale.US, "%s (%.1f%%)", Formatters.fmtInt(item.reusedTokens), item.reusePct)
                        item.reusedTokens != null -> Formatters.fmtInt(item.reusedTokens)
                        else -> "—"
                    }
                    val clientStr = when {
                        !item.clientHost.isNullOrBlank() && !item.clientIp.isNullOrBlank() && item.clientIp != item.clientHost ->
                            "${item.clientHost} (${item.clientIp})"
                        !item.clientHost.isNullOrBlank() -> item.clientHost
                        !item.clientIp.isNullOrBlank() -> item.clientIp
                        else -> "—"
                    }
                    KeyValueRow("State", item.state.uppercase(), boldValue = true, labelWidth = 148.dp)
                    KeyValueRow("Client Machine", clientStr, valueColor = StrataColors.Purple, labelWidth = 148.dp)
                    KeyValueRow("Client User", item.clientUser ?: "—", labelWidth = 148.dp)
                    KeyValueRow("User-Agent", item.userAgent ?: "—", labelWidth = 148.dp)
                    KeyValueRow("Endpoint", if (item.path.isNotBlank()) "${item.method} ${item.path}" else "—", labelWidth = 148.dp)
                    KeyValueRow("Model", item.model ?: "—", labelWidth = 148.dp)
                    KeyValueRow("HTTP Status", item.statusCode?.toString() ?: "—", labelWidth = 148.dp)
                    KeyValueRow("Streaming", if (item.stream) "yes" else "no", labelWidth = 148.dp)
                    KeyValueRow("Started At", Formatters.fmtClock(item.startedAt), labelWidth = 148.dp)
                    KeyValueRow("Finished At", Formatters.fmtClock(item.finishedAt), labelWidth = 148.dp)
                    KeyValueRow("Duration", Formatters.fmtDuration(item.durationS), labelWidth = 148.dp)
                    KeyValueRow(
                        "TTFT (1st byte)",
                        item.firstByteS?.let { String.format(Locale.US, "%.3fs", it) } ?: "—",
                        labelWidth = 148.dp,
                    )
                    KeyValueRow("Finish Reason", item.finishReason ?: "—", labelWidth = 148.dp)
                    KeyValueRow("Prompt Tokens", Formatters.fmtInt(item.promptTokens), labelWidth = 148.dp)
                    KeyValueRow("Prompt Reused (KV)", reuseStr, valueColor = StrataColors.Cyan, labelWidth = 148.dp)
                    KeyValueRow("Output Tokens", Formatters.fmtInt(item.outputTokens), labelWidth = 148.dp)
                    KeyValueRow(
                        "Decode Speed",
                        item.decodeTokS?.let { String.format(Locale.US, "%.1f tok/s", it) } ?: "—",
                        labelWidth = 148.dp,
                    )
                    KeyValueRow(
                        "Bytes In / Out",
                        "${Formatters.fmtBytesShort(item.bytesIn)}  /  ${Formatters.fmtBytesShort(item.bytesOut)}",
                        labelWidth = 148.dp,
                    )
                    item.error?.let {
                        KeyValueRow("Error", it, valueColor = StrataColors.Red, labelWidth = 148.dp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Query Preview", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (!item.promptPreview.isNullOrBlank()) {
                        Text(item.promptPreview, color = StrataColors.TextPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                    } else {
                        Text(
                            "(not captured — start proxy with --capture-prompts)",
                            color = StrataColors.TextSubtle,
                            fontSize = 11.5.sp,
                            fontStyle = FontStyle.Italic,
                        )
                    }
                }
                is ActiveRequest -> {
                    Text("Active Request  ${item.id}", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    KeyValueRow("State", item.state.uppercase(), boldValue = true, labelWidth = 148.dp)
                    KeyValueRow("Queued At", Formatters.fmtClock(item.queuedAt), labelWidth = 148.dp)
                    KeyValueRow("Admitted At", Formatters.fmtClock(item.admittedAt), labelWidth = 148.dp)
                    KeyValueRow("Prompt Tokens", Formatters.fmtInt(item.promptTokens), labelWidth = 148.dp)
                    KeyValueRow("Prompt Read", Formatters.fmtInt(item.promptRead), labelWidth = 148.dp)
                    KeyValueRow("Generated", Formatters.fmtInt(item.generated), labelWidth = 148.dp)
                    KeyValueRow(
                        "First Engine Token",
                        item.firstEngineTokenS?.let { String.format(Locale.US, "%.3fs", it) } ?: "—",
                        labelWidth = 148.dp,
                    )
                }
                is CompletedRequest -> {
                    Text("Completed Request  ${item.id}", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    val reuseStr = item.reusePct?.let {
                        String.format(Locale.US, "%s (%.1f%%)", Formatters.fmtInt(item.reused), it)
                    } ?: Formatters.fmtInt(item.reused)
                    val draftStr = item.draftAcceptPct?.let {
                        String.format(Locale.US, "%s / %s (%.1f%%)", Formatters.fmtInt(item.draftsAccepted), Formatters.fmtInt(item.draftsOffered), it)
                    } ?: "—"
                    val hitStr = item.hitRate?.let {
                        String.format(Locale.US, "%.1f%%", if (it <= 1.0) it * 100.0 else it)
                    } ?: "100% resident (N/A)"
                    val pcieStr = item.pcieShare?.let {
                        String.format(Locale.US, "%.1f%%", if (it <= 1.0) it * 100.0 else it)
                    } ?: "—"

                    KeyValueRow("Finished At", Formatters.fmtClock(item.time), labelWidth = 148.dp)
                    KeyValueRow("Finish Reason", item.finish.ifBlank { "—" }, labelWidth = 148.dp)
                    KeyValueRow("Duration", Formatters.fmtDuration(item.durationS), labelWidth = 148.dp)
                    KeyValueRow("Prompt Tokens", Formatters.fmtInt(item.promptTokens), labelWidth = 148.dp)
                    KeyValueRow("Prompt Reused (KV)", reuseStr, valueColor = StrataColors.Cyan, labelWidth = 148.dp)
                    KeyValueRow("Prompt Read", Formatters.fmtInt(item.promptRead), labelWidth = 148.dp)
                    KeyValueRow("Output Tokens", Formatters.fmtInt(item.outputTokens), labelWidth = 148.dp)
                    KeyValueRow("TTFT", item.firstEngineTokenS?.let { String.format(Locale.US, "%.3fs", it) } ?: "—", labelWidth = 148.dp)
                    KeyValueRow(
                        "Prefill Time / Speed",
                        item.promptMs?.let { String.format(Locale.US, "%.1f ms (%.0f tok/s)", it, item.prefillTokS ?: 0.0) } ?: "—",
                        labelWidth = 148.dp,
                    )
                    KeyValueRow(
                        "Decode Time / Speed",
                        item.decodeMs?.let { String.format(Locale.US, "%.1f ms (%.1f tok/s)", it, item.decodeTokS ?: 0.0) } ?: "—",
                        labelWidth = 148.dp,
                    )
                    KeyValueRow("Speculative Drafts", draftStr, valueColor = StrataColors.Purple, labelWidth = 148.dp)
                    KeyValueRow("Expert Cache Hit", hitStr, valueColor = StrataColors.Green, labelWidth = 148.dp)
                    KeyValueRow("PCIe Share", pcieStr, labelWidth = 148.dp)
                    KeyValueRow(
                        "Expert Blobs",
                        "RAM ${item.ramBlobs ?: 0} · File ${item.fileBlobs ?: 0} (${String.format(Locale.US, "%.1f", item.fileMb ?: 0.0)} MB)",
                        labelWidth = 148.dp,
                    )
                    KeyValueRow(
                        "Reasoning Recov.",
                        String.format(Locale.US, "%d (repeat %.1f%%)", item.reasoningRecoveries, item.reasoningRepeatCoverage * 100.0),
                        labelWidth = 148.dp,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsSheet(events: List<ActivityEvent>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StrataColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text("Telemetry Activity Events (newest first)", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(4.dp))
            if (events.isEmpty()) {
                Text("No telemetry events recorded yet.", color = StrataColors.TextMuted, fontSize = 12.sp)
            } else {
                events.take(40).forEach { ev ->
                    val evColor = when (ev.event) {
                        "queued" -> StrataColors.Amber
                        "admitted" -> StrataColors.Blue
                        "first_token" -> StrataColors.Purple
                        "finished" -> StrataColors.Green
                        "cancelled" -> StrataColors.Red
                        else -> StrataColors.TextPrimary
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#${ev.seq}", style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 10.5.sp), modifier = Modifier.width(38.dp))
                        Text(Formatters.fmtClock(ev.at), style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 10.5.sp), modifier = Modifier.width(62.dp))
                        Text(ev.requestId.take(10), style = MonoMetric.copy(color = StrataColors.Cyan, fontSize = 10.5.sp), modifier = Modifier.width(78.dp))
                        Text(ev.event, style = MonoMetric.copy(color = evColor, fontWeight = FontWeight.Bold, fontSize = 10.5.sp))
                        ev.outcome?.let { Text(" ($it)", style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 10.5.sp)) }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = StrataColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("STRATA-ANDROID", color = StrataColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(APP_ACRONYM, color = StrataColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text("Supported Backends (auto-detected)", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "• Strata: /metrics, /status, /v1/status, /v1/telemetry\n" +
                    "• llama.cpp: /props, /slots, /v1/models, optional /metrics\n" +
                    "• vLLM / SGLang: /metrics (Prometheus), /v1/models\n" +
                    "• Ollama: /api/ps, /api/version, /api/tags\n" +
                    "• Optional gpu-agent: /gpu, /health (port 8089)\n" +
                    "• Optional strata-job-proxy: /_strata/jobs (per-job client & query telemetry)",
                color = StrataColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text("Security", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "HTTPS-only via system CAs (Tailscale MagicDNS certs from `tailscale serve`). Optional Bearer tokens are encrypted in Android Keystore.",
                color = StrataColors.TextSecondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpandedChartSheet(
    title: String,
    data: List<Float>,
    unit: String,
    minColor: Color,
    maxColor: Color,
    accentColor: Color,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StrataColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = StrataColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${data.size} samples", style = MonoMetric.copy(color = StrataColors.TextMuted, fontSize = 11.sp))
            }

            if (data.isEmpty()) {
                Text("No samples recorded yet.", color = StrataColors.TextMuted, fontSize = 12.5.sp)
            } else {
                val cur = data.last()
                val avg = data.average()
                val peak = data.max()
                val low = data.min()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartStatTile("CUR", String.format(Locale.US, "%.1f %s", cur, unit), accentColor, Modifier.weight(1f))
                    ChartStatTile("AVG", String.format(Locale.US, "%.1f", avg), StrataColors.TextPrimary, Modifier.weight(1f))
                    ChartStatTile("PEAK", String.format(Locale.US, "%.1f", peak), maxColor, Modifier.weight(1f))
                    ChartStatTile("MIN", String.format(Locale.US, "%.1f", low), StrataColors.TextSecondary, Modifier.weight(1f))
                }

                val span = max(0.001f, peak - low)
                val paddedMin = (low - span * 0.1f).coerceAtLeast(0f)
                val paddedMax = max(peak + span * 0.1f, paddedMin + 1f)
                val range = paddedMax - paddedMin

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StrataColors.Background)
                        .padding(10.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                        // Subtle horizontal gridlines
                        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                            val y = size.height * frac
                            drawLine(
                                color = StrataColors.Border.copy(alpha = 0.55f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        if (data.size == 1) {
                            val norm = ((data[0] - paddedMin) / range).coerceIn(0f, 1f)
                            val y = size.height - norm * size.height
                            drawLine(maxColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.5.dp.toPx())
                        } else {
                            val stepX = size.width / (data.size - 1)
                            val linePath = Path()
                            val fillPath = Path()
                            data.forEachIndexed { i, v ->
                                val x = i * stepX
                                val norm = ((v - paddedMin) / range).coerceIn(0f, 1f)
                                val y = size.height - norm * (size.height - 4.dp.toPx()) - 2.dp.toPx()
                                if (i == 0) {
                                    linePath.moveTo(x, y)
                                    fillPath.moveTo(x, size.height)
                                    fillPath.lineTo(x, y)
                                } else {
                                    linePath.lineTo(x, y)
                                    fillPath.lineTo(x, y)
                                }
                                if (i == data.lastIndex) {
                                    fillPath.lineTo(x, size.height)
                                    fillPath.close()
                                }
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(maxColor.copy(alpha = 0.34f), minColor.copy(alpha = 0.04f)),
                                ),
                            )
                            drawPath(
                                path = linePath,
                                brush = Brush.horizontalGradient(colors = listOf(minColor, maxColor)),
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    Text(
                        String.format(Locale.US, "%.1f %s", paddedMax, unit),
                        style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 9.5.sp),
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                    Text(
                        String.format(Locale.US, "%.1f %s", paddedMin, unit),
                        style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 9.5.sp),
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ChartStatTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(StrataColors.Background)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(label, color = StrataColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        Text(value, style = MonoMetric.copy(color = valueColor, fontWeight = FontWeight.Bold, fontSize = 11.5.sp), maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PollSettingsSheet(
    intervalSec: Float,
    paused: Boolean,
    showTail: Boolean,
    onIntervalChange: (Float) -> Unit,
    onTogglePause: () -> Unit,
    onToggleTail: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = StrataColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Polling & Display", color = StrataColors.Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                POLL_INTERVALS_SEC.forEach { sec ->
                    val label = if (sec < 1f) "${sec}s" else "${sec.toInt()}s"
                    FilterChip(
                        selected = intervalSec == sec,
                        onClick = { onIntervalChange(sec) },
                        label = { Text(label, style = MonoMetric.copy(fontSize = 11.sp)) },
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Pause live polling", color = StrataColors.TextPrimary, fontSize = 13.sp)
                Switch(checked = paused, onCheckedChange = { onTogglePause() })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Show Live Tail / Slots card", color = StrataColors.TextPrimary, fontSize = 13.sp)
                Switch(checked = showTail, onCheckedChange = { onToggleTail() })
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
