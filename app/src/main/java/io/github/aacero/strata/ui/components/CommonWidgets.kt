package io.github.aacero.strata.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aacero.strata.ui.theme.MonoMetric
import io.github.aacero.strata.ui.theme.StrataColors
import java.util.Locale
import kotlin.math.max

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StrataColors.Surface)
            .border(1.dp, StrataColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = StrataColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun StatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color = StrataColors.Background,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    valueColor: Color = StrataColors.TextPrimary,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 76.dp,
    boldValue: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = StrataColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.width(labelWidth),
            maxLines = 1,
        )
        Text(
            text = value,
            style = MonoMetric.copy(
                color = valueColor,
                fontWeight = if (boldValue) FontWeight.Bold else FontWeight.Normal,
                fontSize = 11.5.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ProgressBarRow(
    label: String,
    pct: Double,
    rightText: String,
    barColor: Color,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 64.dp,
) {
    val fraction = (pct / 100.0).coerceIn(0.0, 1.0).toFloat()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = StrataColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.width(labelWidth),
            maxLines = 1,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            drawRoundRect(
                color = StrataColors.SurfaceVariant,
                size = size,
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = barColor,
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = rightText,
            style = MonoMetric.copy(fontSize = 11.sp, color = StrataColors.TextPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SparklineRow(
    title: String,
    data: List<Float>,
    unit: String,
    minColor: Color,
    maxColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
) {
    val clickMod = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Column(modifier = clickMod.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = StrataColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.width(54.dp),
                )
                if (data.isNotEmpty()) {
                    Text(
                        text = String.format(Locale.US, "%.1f %s", data.last(), unit),
                        style = MonoMetric.copy(
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                        ),
                    )
                } else {
                    Text("—", style = MonoMetric.copy(color = StrataColors.TextSubtle))
                }
            }
            if (data.isNotEmpty()) {
                val avg = data.average()
                val peak = data.max()
                Text(
                    text = String.format(Locale.US, "avg %.1f · pk %.1f", avg, peak),
                    style = MonoMetric.copy(color = StrataColors.TextSubtle, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(4.dp))
                .background(StrataColors.Background),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                if (data.isEmpty()) return@Canvas
                val minVal = data.minOrNull() ?: 0f
                val maxVal = data.maxOrNull() ?: 0f
                val span = max(0.001f, maxVal - minVal)
                val paddedMin = (minVal - span * 0.1f).coerceAtLeast(0f)
                val paddedMax = max(maxVal + span * 0.1f, paddedMin + 1f)
                val range = paddedMax - paddedMin

                val stepX = if (data.size > 1) size.width / (data.size - 1) else size.width
                val linePath = Path()
                val fillPath = Path()
                data.forEachIndexed { i, v ->
                    val x = i * stepX
                    val norm = ((v - paddedMin) / range).coerceIn(0f, 1f)
                    val y = size.height - norm * (size.height - 2.dp.toPx()) - 1.dp.toPx()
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
                if (data.size == 1) {
                    val norm = ((data[0] - paddedMin) / range).coerceIn(0f, 1f)
                    val y = size.height - norm * (size.height - 2.dp.toPx()) - 1.dp.toPx()
                    drawLine(maxColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.8.dp.toPx())
                } else {
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(maxColor.copy(alpha = 0.28f), minColor.copy(alpha = 0.04f)),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        brush = Brush.horizontalGradient(colors = listOf(minColor, maxColor)),
                        style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}
