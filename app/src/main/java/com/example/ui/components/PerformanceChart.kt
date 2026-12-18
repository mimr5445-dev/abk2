package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TelemetryEmerald
import com.example.ui.theme.ThermalCrimson
import java.util.Locale
import kotlin.math.max

/**
 * Professional real-time frame-time chart: gradient area fill, 60/30 FPS
 * guide lines, live end marker, and a statistics row (avg / p95 / min / max).
 */
@Composable
fun PerformanceChart(
    samplesMs: List<Float>,
    modifier: Modifier = Modifier
) {
    val stats = remember(samplesMs) { computeChartStats(samplesMs) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
        ) {
            if (samplesMs.size >= 2) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    val maxMs = max(40f, (samplesMs.maxOrNull() ?: 40f) * 1.15f)
                    fun yFor(ms: Float): Float = h - (ms / maxMs).coerceIn(0f, 1f) * h

                    // guide lines: 60 FPS (16.6ms) and 30 FPS (33.3ms)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                    drawLine(
                        color = TelemetryEmerald.copy(alpha = 0.45f),
                        start = Offset(0f, yFor(16.6f)),
                        end = Offset(w, yFor(16.6f)),
                        strokeWidth = 1.5f,
                        pathEffect = dash
                    )
                    drawLine(
                        color = SignalAmber.copy(alpha = 0.45f),
                        start = Offset(0f, yFor(33.3f)),
                        end = Offset(w, yFor(33.3f)),
                        strokeWidth = 1.5f,
                        pathEffect = dash
                    )

                    val stepX = w / (samplesMs.size - 1)
                    val linePath = Path()
                    samplesMs.forEachIndexed { index, ms ->
                        val x = index * stepX
                        val y = yFor(ms)
                        if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                    }
                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                RadarCyan.copy(alpha = 0.34f),
                                RadarCyan.copy(alpha = 0.02f)
                            ),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = RadarCyan,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // live marker at the newest sample
                    val lastX = (samplesMs.size - 1) * stepX
                    val lastY = yFor(samplesMs.last())
                    drawCircle(color = RadarCyan.copy(alpha = 0.22f), radius = 11f, center = Offset(lastX, lastY))
                    drawCircle(color = SignalAmber, radius = 5f, center = Offset(lastX, lastY))
                }
            } else {
                Text(
                    text = stringResource(R.string.diag_chart_waiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        if (stats != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChartStat(stringResource(R.string.diag_stat_avg), "%.1f ms".format(Locale.US, stats.avgMs), RadarCyan, Modifier.weight(1f))
                ChartStat(stringResource(R.string.diag_stat_p95), "%.1f ms".format(Locale.US, stats.p95Ms), TelemetryEmerald, Modifier.weight(1f))
                ChartStat(stringResource(R.string.diag_stat_min), "%.1f ms".format(Locale.US, stats.minMs), SignalAmber, Modifier.weight(1f))
                ChartStat(stringResource(R.string.diag_stat_max), "%.1f ms".format(Locale.US, stats.maxMs), ThermalCrimson, Modifier.weight(1f))
            }
        }

        Text(
            text = stringResource(R.string.diag_chart_legend),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private data class ChartStats(val avgMs: Float, val p95Ms: Float, val minMs: Float, val maxMs: Float)

private fun computeChartStats(samples: List<Float>): ChartStats? {
    if (samples.isEmpty()) return null
    val sorted = samples.sorted()
    return ChartStats(
        avgMs = samples.average().toFloat(),
        p95Ms = sorted[((sorted.size - 1) * 0.95f).toInt()],
        minMs = sorted.first(),
        maxMs = sorted.last()
    )
}

@Composable
private fun ChartStat(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = accent
        )
    }
}
