package io.github.aacero.strata.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.aacero.strata.MainActivity
import io.github.aacero.strata.data.config.ServerRepository
import io.github.aacero.strata.data.config.WidgetSummary
import io.github.aacero.strata.data.demo.DEMO_SERVERS
import io.github.aacero.strata.data.demo.DemoFleetPoller
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.network.FleetPoller
import java.util.Locale

private val BgDark = ColorProvider(Color(0xFF0D1117), Color(0xFF0D1117))
private val SurfaceDark = ColorProvider(Color(0xFF161B22), Color(0xFF161B22))
private val TextPrimary = ColorProvider(Color(0xFFE6EDF3), Color(0xFFE6EDF3))
private val TextSecondary = ColorProvider(Color(0xFFC9D1D9), Color(0xFFC9D1D9))
private val TextMuted = ColorProvider(Color(0xFF8B949E), Color(0xFF8B949E))
private val Cyan = ColorProvider(Color(0xFF39C5CF), Color(0xFF39C5CF))
private val Green = ColorProvider(Color(0xFF3FB950), Color(0xFF3FB950))
private val Amber = ColorProvider(Color(0xFFD29922), Color(0xFFD29922))
private val Red = ColorProvider(Color(0xFFF85149), Color(0xFFF85149))
private val Purple = ColorProvider(Color(0xFFA371F7), Color(0xFFA371F7))
private val BadgeTextDark = ColorProvider(Color(0xFF0D1117), Color(0xFF0D1117))
private val BadgeTextLight = ColorProvider(Color.White, Color.White)

class StrataFleetWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = ServerRepository(context)
        val summary = repo.loadWidgetSummary()
        provideContent {
            FleetWidgetContent(summary)
        }
    }
}

@Composable
private fun FleetWidgetContent(summary: WidgetSummary) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(BgDark)
            .cornerRadius(16.dp)
            .padding(12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        // Header
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "◆ STRATA",
                style = TextStyle(color = Cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp),
            )
            Spacer(GlanceModifier.width(8.dp))
            val badgeBg = when {
                summary.totalCount == 0 -> SurfaceDark
                summary.demoMode -> Purple
                summary.onlineCount == summary.totalCount -> Green
                summary.onlineCount > 0 -> Amber
                else -> Red
            }
            val badgeFg = if (summary.totalCount > 0 && summary.onlineCount == 0 && !summary.demoMode) {
                BadgeTextLight
            } else if (summary.totalCount == 0) {
                TextMuted
            } else {
                BadgeTextDark
            }
            val badgeLabel = when {
                summary.totalCount == 0 -> "NO DATA"
                summary.demoMode -> "DEMO ${summary.onlineCount}/${summary.totalCount}"
                summary.onlineCount == summary.totalCount -> "${summary.onlineCount}/${summary.totalCount} LIVE"
                summary.onlineCount > 0 -> "${summary.onlineCount}/${summary.totalCount} UP"
                else -> "OFFLINE"
            }
            Box(
                modifier = GlanceModifier
                    .background(badgeBg)
                    .cornerRadius(4.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badgeLabel,
                    style = TextStyle(
                        color = badgeFg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .background(SurfaceDark)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>()),
            ) {
                Text(
                    text = "↻",
                    style = TextStyle(color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                )
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        // KPI Row
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .cornerRadius(8.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text("DECODE", style = TextStyle(color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                Text(
                    String.format(Locale.US, "%.1f t/s", summary.totalTokS),
                    style = TextStyle(color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                )
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text("TEMP", style = TextStyle(color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                val tempColor = when {
                    summary.peakTempC == null -> TextMuted
                    summary.peakTempC >= 85.0 -> Red
                    summary.peakTempC >= 72.0 -> Amber
                    else -> Green
                }
                Text(
                    summary.peakTempC?.let { String.format(Locale.US, "%.0f°C", it) } ?: "—",
                    style = TextStyle(color = tempColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                )
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text("POWER", style = TextStyle(color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                Text(
                    summary.totalPowerW?.let { String.format(Locale.US, "%.0fW", it) } ?: "—",
                    style = TextStyle(color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        // Top node rows
        if (summary.nodes.isEmpty()) {
            Text(
                text = "Tap to open STRATA and poll your fleet.",
                style = TextStyle(color = TextMuted, fontSize = 11.sp),
            )
        } else {
            summary.nodes.take(4).forEach { node ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dotColor = when {
                        !node.connected -> Red
                        node.busy -> Green
                        else -> Cyan
                    }
                    Text(
                        text = if (node.connected) "●" else "✕",
                        style = TextStyle(color = dotColor, fontSize = 10.sp),
                    )
                    Spacer(GlanceModifier.width(5.dp))
                    Text(
                        text = node.name,
                        style = TextStyle(color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    val right = when {
                        !node.connected -> "OFF"
                        node.tokS > 0.1 -> String.format(Locale.US, "%.1f t/s", node.tokS)
                        node.busy -> "busy"
                        else -> "idle"
                    }
                    Text(
                        text = right,
                        style = TextStyle(
                            color = if (!node.connected) Red else if (node.tokS > 0.1) Green else TextMuted,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            }
        }

        Spacer(GlanceModifier.defaultWeight())
        val updated = if (summary.updatedAtSec > 0.0) "Updated ${Formatters.fmtClock(summary.updatedAtSec)}" else "Not yet polled"
        Text(
            text = updated,
            style = TextStyle(color = TextMuted, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace),
        )
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val repo = ServerRepository(context)
        val settings = repo.getSettings()
        val snapshots = runCatching {
            if (settings.demoMode) {
                DemoFleetPoller(DEMO_SERVERS).pollAll()
            } else if (settings.servers.isNotEmpty()) {
                val tokens = settings.servers.associate { cfg ->
                    cfg.id to (repo.getApiKey(cfg.id) to repo.getGpuAgentToken(cfg.id))
                }
                FleetPoller(settings.servers, tokens).pollAll()
            } else {
                emptyList()
            }
        }.getOrNull() ?: return

        if (snapshots.isNotEmpty()) {
            repo.saveWidgetSummary(WidgetSummary.fromSnapshots(snapshots, settings.demoMode))
        }
        StrataFleetWidget().updateAll(context)
    }
}

class StrataFleetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StrataFleetWidget()
}
