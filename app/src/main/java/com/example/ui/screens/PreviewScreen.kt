package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.model.CameraMode
import com.example.engine.model.LodLevel
import com.example.engine.model.PreviewSceneType
import com.example.ui.EngineUiState
import com.example.ui.components.TelemetryHudPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@Composable
fun PreviewScreenOverlay(
    state: EngineUiState,
    onSelectScene: (PreviewSceneType) -> Unit,
    onToggleTelemetry: () -> Unit,
    onSetInspectorOpen: (Boolean) -> Unit,
    onResetCamera: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onWireframeChange: (Boolean) -> Unit,
    onAutoOrbitChange: (Boolean) -> Unit,
    onLodChange: (LodLevel) -> Unit,
    onSunAngleChange: (Float) -> Unit,
    onMetallicChange: (Float) -> Unit,
    onRoughnessChange: (Float) -> Unit,
    onCameraModeChange: (CameraMode) -> Unit,
    onParticleBudgetChange: (Int) -> Unit,
    onTriggerExplosion: () -> Unit,
    onCaptureScreenshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = state.inspectorOpen) {
        onSetInspectorOpen(false)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle top atmospheric scrim for readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Top floating telemetry pill & inspector button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            TelemetryHudPill(
                stats = state.renderStats,
                gpuBadge = state.gpu.gpuFamilyBadge,
                historyMs = state.frameTimeHistoryMs,
                expanded = state.settings.showTelemetryOverlay,
                onToggle = onToggleTelemetry
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudCircleButton(
                    icon = Icons.Filled.CameraAlt,
                    contentDesc = stringResource(R.string.hud_capture_screenshot),
                    tag = "capture_screenshot_button",
                    onClick = onCaptureScreenshot
                )
                HudCircleButton(
                    icon = Icons.Filled.Refresh,
                    contentDesc = stringResource(R.string.hud_reset_camera),
                    tag = "reset_camera_button",
                    onClick = onResetCamera
                )
                HudCircleButton(
                    icon = Icons.Filled.Tune,
                    contentDesc = stringResource(R.string.hud_open_inspector),
                    tag = "open_inspector_button",
                    highlighted = state.inspectorOpen,
                    onClick = { onSetInspectorOpen(!state.inspectorOpen) }
                )
            }
        }

        // Floating vertical zoom stepper on end edge
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HudCircleButton(
                icon = Icons.Filled.Add,
                contentDesc = stringResource(R.string.hud_zoom_in),
                tag = "zoom_in_button",
                onClick = onZoomIn
            )
            HudCircleButton(
                icon = Icons.Filled.Remove,
                contentDesc = stringResource(R.string.hud_zoom_out),
                tag = "zoom_out_button",
                onClick = onZoomOut
            )
        }

        // Benchmark in-progress overlay pill
        if (state.benchmarkProgress.isRunning) {
            val sceneName = state.benchmarkProgress.currentScene?.let { stringResource(it.titleRes) }.orEmpty()
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 74.dp, start = 20.dp, end = 20.dp)
                    .widthIn(max = 360.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "${stringResource(R.string.diag_benchmark_running)}: $sceneName",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { state.benchmarkProgress.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }

        // Bottom caption, scene-quick action, and horizontal 5-scene bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                        )
                    )
                )
                .padding(top = 22.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(state.settings.scene.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(state.settings.scene.descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // High-value direct action chip contextual to active scene
                when (state.settings.scene) {
                    PreviewSceneType.VFX -> {
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = onTriggerExplosion,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("trigger_explosion_button")
                        ) {
                            Icon(Icons.Filled.Whatshot, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.hud_trigger_explosion), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    PreviewSceneType.VEHICLES -> {
                        Spacer(modifier = Modifier.width(10.dp))
                        val isFollow = state.settings.cameraMode == CameraMode.FOLLOW_VEHICLE
                        Button(
                            onClick = {
                                onCameraModeChange(if (isFollow) CameraMode.ORBIT else CameraMode.FOLLOW_VEHICLE)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isFollow) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isFollow) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("toggle_vehicle_camera_button")
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(if (isFollow) R.string.hud_camera_follow else R.string.hud_camera_orbit),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    PreviewSceneType.TERRAIN, PreviewSceneType.PLANET -> {
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = { onWireframeChange(!state.settings.wireframe) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.settings.wireframe) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (state.settings.wireframe) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("quick_wireframe_button")
                        ) {
                            Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "LOD ${state.settings.lodLevel.index + 1}", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    PreviewSceneType.MATERIALS -> Unit
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PreviewSceneType.entries, key = { it.id }) { scene ->
                    val selected = scene == state.settings.scene
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectScene(scene) },
                        label = {
                            Text(
                                text = stringResource(scene.titleRes),
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = scene.icon(),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outline,
                            selectedBorderColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("scene_chip_${scene.id}")
                    )
                }
            }
        }

        // Slide-up engine inspector sheet
        AnimatedVisibility(
            visible = state.inspectorOpen,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.hud_scene_controls),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { onSetInspectorOpen(false) },
                        modifier = Modifier.testTag("close_inspector_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.hud_close_inspector))
                    }
                }

                ToggleRow(
                    label = stringResource(R.string.hud_wireframe),
                    checked = state.settings.wireframe,
                    tag = "wireframe_switch",
                    onCheckedChange = onWireframeChange
                )
                ToggleRow(
                    label = stringResource(R.string.hud_auto_orbit),
                    checked = state.settings.autoOrbit,
                    tag = "auto_orbit_switch",
                    onCheckedChange = onAutoOrbitChange
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.hud_lod_level),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LodLevel.entries.forEach { lod ->
                        val active = state.settings.lodLevel == lod
                        FilterChip(
                            selected = active,
                            onClick = { onLodChange(lod) },
                            label = { Text(stringResource(lod.labelRes)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lod_chip_${lod.index}")
                        )
                    }
                }

                LabeledSlider(
                    label = stringResource(R.string.hud_sun_angle),
                    valueLabel = "${state.settings.sunAngleDeg.toInt()}°",
                    value = state.settings.sunAngleDeg,
                    range = 0f..360f,
                    tag = "sun_angle_slider",
                    onValueChange = onSunAngleChange
                )

                if (state.settings.scene == PreviewSceneType.MATERIALS) {
                    LabeledSlider(
                        label = stringResource(R.string.hud_metallic),
                        valueLabel = "%.2f".format(Locale.US, state.settings.materialMetallic),
                        value = state.settings.materialMetallic,
                        range = 0f..1f,
                        tag = "metallic_slider",
                        onValueChange = onMetallicChange
                    )
                    LabeledSlider(
                        label = stringResource(R.string.hud_roughness),
                        valueLabel = "%.2f".format(Locale.US, state.settings.materialRoughness),
                        value = state.settings.materialRoughness,
                        range = 0.08f..1f,
                        tag = "roughness_slider",
                        onValueChange = onRoughnessChange
                    )
                }

                if (state.settings.scene == PreviewSceneType.VFX) {
                    LabeledSlider(
                        label = stringResource(R.string.hud_particle_budget),
                        valueLabel = "${state.settings.particleBudget}",
                        value = state.settings.particleBudget.toFloat(),
                        range = 150f..850f,
                        tag = "particle_budget_slider",
                        onValueChange = { onParticleBudgetChange(it.toInt()) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HudCircleButton(
    icon: ImageVector,
    contentDesc: String,
    tag: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (highlighted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
            )
            .border(
                1.dp,
                if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                CircleShape
            )
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = valueLabel, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

private fun PreviewSceneType.icon(): ImageVector = when (this) {
    PreviewSceneType.PLANET -> Icons.Filled.Public
    PreviewSceneType.TERRAIN -> Icons.Filled.Landscape
    PreviewSceneType.MATERIALS -> Icons.Filled.Texture
    PreviewSceneType.VEHICLES -> Icons.Filled.DirectionsCar
    PreviewSceneType.VFX -> Icons.Filled.LocalFireDepartment
}
