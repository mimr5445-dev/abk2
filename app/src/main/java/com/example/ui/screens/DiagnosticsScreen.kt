package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.engine.model.SubsystemId
import com.example.engine.model.ThermalLevel
import com.example.engine.model.VerificationMark
import com.example.ui.EngineUiState
import com.example.ui.PerfProfile
import com.example.ui.components.PerformanceChart
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TelemetryEmerald
import com.example.ui.theme.ThermalCrimson
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    state: EngineUiState,
    onRunBenchmark: () -> Unit,
    onShareReport: () -> Unit,
    onCycleSubsystem: (SubsystemId) -> Unit,
    onSetPerfProfile: (PerfProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val sys = state.systemTelemetry
    val gpu = state.gpu

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = stringResource(R.string.diag_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.diag_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary Benchmark & Share actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRunBenchmark,
                        enabled = !state.benchmarkProgress.isRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("run_benchmark_button")
                    ) {
                        Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.diag_benchmark_run), style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onShareReport,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("share_report_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.diag_benchmark_share), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.diag_benchmark_share))
                    }
                }
            }

            // GPU & Device Hardware Identity Card
            item {
                DiagCard(title = stringResource(R.string.diag_gpu_card_title), icon = Icons.Filled.DeveloperBoard) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = gpu.renderer,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = gpu.gpuFamilyBadge,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = RadarCyan
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    HardwareLine("المصنّع / الواجهة", "${gpu.vendor} • ${gpu.glVersion}")
                    HardwareLine("الجهاز", gpu.deviceModel)
                    HardwareLine("النظام والمعالج", "${gpu.androidVersion} • ${gpu.cpuCores} أنوية (${gpu.primaryAbi})")
                }
            }

            // Live Frame Rate & Stability Sparkline Card
            item {
                DiagCard(title = stringResource(R.string.diag_live_metrics), icon = Icons.Filled.Speed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val fpsColor = when {
                            state.renderStats.fps >= 48f -> TelemetryEmerald
                            state.renderStats.fps >= 28f -> SignalAmber
                            else -> ThermalCrimson
                        }
                        KpiTile(
                            label = stringResource(R.string.diag_fps),
                            value = "%.1f".format(Locale.US, state.renderStats.fps),
                            accent = fpsColor,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = stringResource(R.string.diag_frame_time),
                            value = "${"%.1f".format(Locale.US, state.renderStats.frameTimeMs)} ms",
                            accent = RadarCyan,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = stringResource(R.string.hud_triangles_label),
                            value = "${state.renderStats.triangleCount}",
                            accent = SignalAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    PerformanceChart(samplesMs = state.frameTimeHistoryMs)
                }
            }

            // Performance profiles: presets over particles / LOD / motion
            item {
                DiagCard(title = stringResource(R.string.diag_profiles_title), icon = Icons.Filled.Tune) {
                    Text(
                        text = stringResource(R.string.diag_profiles_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileChip(
                            label = stringResource(R.string.diag_profile_saver),
                            selected = state.perfProfile == PerfProfile.SAVER,
                            onClick = { onSetPerfProfile(PerfProfile.SAVER) },
                            modifier = Modifier.weight(1f)
                        )
                        ProfileChip(
                            label = stringResource(R.string.diag_profile_balanced),
                            selected = state.perfProfile == PerfProfile.BALANCED,
                            onClick = { onSetPerfProfile(PerfProfile.BALANCED) },
                            modifier = Modifier.weight(1f)
                        )
                        ProfileChip(
                            label = stringResource(R.string.diag_profile_turbo),
                            selected = state.perfProfile == PerfProfile.TURBO,
                            onClick = { onSetPerfProfile(PerfProfile.TURBO) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Session statistics & app identity
            item {
                DiagCard(title = stringResource(R.string.diag_session_title), icon = Icons.Filled.Info) {
                    val durationMs = System.currentTimeMillis() - state.sessionStartMs
                    val avgFps = if (durationMs > 0) state.sessionFrames * 1000f / durationMs else 0f
                    HardwareLine(
                        stringResource(R.string.diag_session_duration),
                        "%02d:%02d".format(Locale.US, durationMs / 60000, (durationMs / 1000) % 60)
                    )
                    HardwareLine(stringResource(R.string.diag_session_frames), "%,d".format(Locale.US, state.sessionFrames))
                    HardwareLine(stringResource(R.string.diag_session_avg_fps), "%.1f".format(Locale.US, avgFps))
                    HardwareLine(
                        stringResource(R.string.diag_session_app),
                        "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                    )
                }
            }

            // Memory & Thermal side-by-side gauges
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DiagCard(
                        title = stringResource(R.string.diag_memory_title),
                        icon = Icons.Filled.Memory,
                        modifier = Modifier.weight(1f)
                    ) {
                        val appTotal = sys.appHeapUsedMb + sys.nativeHeapMb
                        Text(
                            text = "${"%.0f".format(Locale.US, appTotal)} MB",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = RadarCyan
                        )
                        Text(
                            text = "JVM ${"%.0f".format(Locale.US, sys.appHeapUsedMb)} • Native ${"%.0f".format(Locale.US, sys.nativeHeapMb)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (sys.deviceRamTotalMb > 1f) {
                            Spacer(modifier = Modifier.height(10.dp))
                            val ratio = (sys.deviceRamUsedMb / sys.deviceRamTotalMb).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp)),
                                color = if (sys.lowMemory) ThermalCrimson else RadarCyan,
                                trackColor = MaterialTheme.colorScheme.background
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "RAM: ${"%.1f".format(Locale.US, sys.deviceRamUsedMb / 1024f)} / ${"%.1f".format(Locale.US, sys.deviceRamTotalMb / 1024f)} GB",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    DiagCard(
                        title = stringResource(R.string.diag_thermal_title),
                        icon = Icons.Filled.Thermostat,
                        modifier = Modifier.weight(1f)
                    ) {
                        val thermalColor = when (sys.thermalLevel) {
                            ThermalLevel.NOMINAL -> TelemetryEmerald
                            ThermalLevel.LIGHT -> RadarCyan
                            ThermalLevel.MODERATE -> SignalAmber
                            ThermalLevel.SEVERE, ThermalLevel.CRITICAL -> ThermalCrimson
                            ThermalLevel.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = sys.batteryTempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "—",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = thermalColor
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "الحالة: ${sys.thermalLevel.labelAr}",
                            style = MaterialTheme.typography.bodySmall,
                            color = thermalColor,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (sys.batteryPercent >= 0) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Filled.BatteryStd, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "${sys.batteryPercent}%",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Saved last benchmark report
            state.lastReport?.let { rep ->
                item {
                    DiagCard(title = "${stringResource(R.string.diag_last_report)} (${rep.timestampLabel})", icon = Icons.Filled.CheckCircle) {
                        Text(
                            text = "متوسط ${"%.1f".format(Locale.US, rep.avgFps)} FPS  •  أدنى ${"%.1f".format(Locale.US, rep.minFps)} FPS  •  أقصى إطار ${"%.1f".format(Locale.US, rep.peakFrameMs)} ms",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            color = TelemetryEmerald,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = rep.sceneResultsSummary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "LOD: ${rep.lodLabel} • RAM: ${"%.0f".format(Locale.US, rep.appRamMb)} MB • الحرارة: ${rep.thermalLabel}${rep.batteryTempC?.let { " (${"%.1f".format(Locale.US, it)}°C)" } ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 8-subsystem verification header
            item {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = stringResource(R.string.diag_subsystems_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.diag_subsystems_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(SubsystemId.entries, key = { it.key }) { sub ->
                val mark = state.subsystemMarks[sub] ?: VerificationMark.PENDING
                val (icon, tint, labelRes) = when (mark) {
                    VerificationMark.PENDING -> Triple(Icons.Filled.RadioButtonUnchecked, MaterialTheme.colorScheme.onSurfaceVariant, R.string.diag_status_pending)
                    VerificationMark.PASS -> Triple(Icons.Filled.CheckCircle, TelemetryEmerald, R.string.diag_status_pass)
                    VerificationMark.ISSUE -> Triple(Icons.Filled.ErrorOutline, ThermalCrimson, R.string.diag_status_issue)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .clickable { onCycleSubsystem(sub) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("subsystem_row_${sub.key}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = sub.engName,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = sub.summaryAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = sub.runtimeStatusAr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(text = stringResource(labelRes), style = MaterialTheme.typography.labelMedium, color = tint)
                        Icon(icon, contentDescription = stringResource(labelRes), tint = tint, modifier = Modifier.size(22.dp))
                    }
                }
            }

            // Honest architecture transparency card
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                        .border(1.dp, SignalAmber.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = SignalAmber, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.diag_arch_note_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = SignalAmber
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.diag_arch_note_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun HardwareLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = JetBrainsMonoFontFamily
        )
    }
}

@Composable
private fun ProfileChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.background
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = accent
        )
    }
}
