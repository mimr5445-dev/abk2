package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.game.BattlePhase
import com.example.engine.game.MissionId
import com.example.engine.game.UnitFaction
import com.example.ui.EngineUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TelemetryEmerald
import com.example.ui.theme.ThermalCrimson
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun MissionSelectScreen(
    state: EngineUiState,
    isMissionUnlocked: (MissionId) -> Boolean,
    onToggleQaUnlock: (Boolean) -> Unit,
    onLaunchMission: (MissionId) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.frontline_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.frontline_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.frontline_qa_unlock),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = state.qaUnlockAll,
                            onCheckedChange = onToggleQaUnlock,
                            modifier = Modifier.testTag("qa_unlock_missions_switch")
                        )
                    }
                }
            }

            items(MissionId.entries, key = { it.code }) { mission ->
                val unlocked = isMissionUnlocked(mission)
                val completed = mission in state.completedMissions
                MissionCard(
                    mission = mission,
                    unlocked = unlocked,
                    completed = completed,
                    onLaunch = { onLaunchMission(mission) }
                )
            }
        }
    }
}

@Composable
private fun MissionCard(
    mission: MissionId,
    unlocked: Boolean,
    completed: Boolean,
    onLaunch: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (completed) TelemetryEmerald.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(20.dp)
            )
            .testTag("mission_card_${mission.code}")
    ) {
        // Stylized tactical theater map banner drawn with Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            MissionRadarBanner(mission = mission, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${mission.code} • ${stringResource(mission.envRes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                if (completed) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TelemetryEmerald, modifier = Modifier.size(14.dp))
                        Text(
                            text = stringResource(R.string.frontline_completed),
                            style = MaterialTheme.typography.labelMedium,
                            color = TelemetryEmerald
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(mission.titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(mission.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onLaunch,
                enabled = unlocked,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("launch_mission_${mission.code}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = if (unlocked) Icons.Filled.PlayArrow else Icons.Filled.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(if (unlocked) R.string.frontline_launch else R.string.frontline_locked),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun MissionRadarBanner(mission: MissionId, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bg = when (mission) {
            MissionId.RIVER_CROSSING -> Color(0xFF14241C)
            MissionId.NAVAL_BLOCKADE -> Color(0xFF0A2233)
            MissionId.DESERT_STORM -> Color(0xFF2B2012)
        }
        drawRect(bg)

        // Grid overlay
        val gridColor = Color.White.copy(alpha = 0.06f)
        for (i in 1..7) {
            val x = w * i / 8f
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), 1f)
        }
        for (j in 1..3) {
            val y = h * j / 4f
            drawLine(gridColor, Offset(0f, y), Offset(w, y), 1f)
        }

        // Theater silhouette
        when (mission) {
            MissionId.RIVER_CROSSING -> {
                drawRect(Color(0xFF125E8A).copy(alpha = 0.72f), Offset(0f, h * 0.36f), Size(w, h * 0.28f))
                drawRect(SignalAmber.copy(alpha = 0.8f), Offset(w * 0.28f, h * 0.30f), Size(w * 0.08f, h * 0.40f))
                drawRect(SignalAmber.copy(alpha = 0.8f), Offset(w * 0.64f, h * 0.30f), Size(w * 0.08f, h * 0.40f))
            }
            MissionId.NAVAL_BLOCKADE -> {
                drawCircle(Color(0xFF214232), radius = h * 0.32f, center = Offset(w * 0.16f, h * 0.42f))
                drawCircle(Color(0xFF214232), radius = h * 0.35f, center = Offset(w * 0.84f, h * 0.56f))
                drawCircle(Color(0xFF294D3B), radius = h * 0.22f, center = Offset(w * 0.50f, h * 0.48f))
            }
            MissionId.DESERT_STORM -> {
                drawCircle(Color(0xFF5A4224).copy(alpha = 0.65f), radius = h * 0.58f, center = Offset(w * 0.50f, h * 0.55f))
                drawCircle(Color(0xFF7A5B31).copy(alpha = 0.55f), radius = h * 0.30f, center = Offset(w * 0.50f, h * 0.52f))
            }
        }

        // Force blips
        listOf(0.24f, 0.42f, 0.58f, 0.76f).forEach { rx ->
            drawCircle(ThermalCrimson, 6.dp.toPx(), Offset(w * rx, h * 0.24f))
            drawCircle(RadarCyan, 6.dp.toPx(), Offset(w * rx, h * 0.78f))
        }
    }
}

@Composable
fun BattleHudOverlay(
    state: EngineUiState,
    onExit: () -> Unit,
    onRestart: () -> Unit,
    onNextMission: (MissionId) -> Unit,
    onTogglePause: () -> Unit,
    onToggleSpeed: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectUnit: (Int) -> Unit,
    onToggleBarrage: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onExit() }
    val snap = state.battleSnapshot

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        // World-projected compact health bars
        snap.screenOverlays.forEach { unit ->
            val px = (unit.normX * widthPx).roundToInt()
            val py = (unit.normY * heightPx).roundToInt()
            val barColor = if (unit.faction == UnitFaction.ALLY) {
                if (unit.selected) SignalAmber else RadarCyan
            } else {
                ThermalCrimson
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset { IntOffset(px - 42, py - 24) }
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(unit.hpFraction)
                            .background(barColor)
                    )
                }
            }
        }

        // Top battle command strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .padding(end = 10.dp)
                ) {
                    IconButton(onClick = onExit, modifier = Modifier.testTag("battle_exit_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.frontline_exit))
                    }
                    Column {
                        Text(
                            text = stringResource(snap.mission.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${"%.0f".format(Locale.US, state.renderStats.fps)} FPS • ${formatClock(snap.elapsedSec)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Force counter pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "${snap.alliesAlive}/${snap.alliesTotal}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = RadarCyan
                    )
                    Text(text = "VS", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${snap.enemiesAlive}/${snap.enemiesTotal}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = ThermalCrimson
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick battle playback controls + contextual order hint
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (snap.barrageTargeting) ThermalCrimson.copy(alpha = 0.88f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.74f)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(if (snap.barrageTargeting) R.string.frontline_barrage_hint else R.string.frontline_order_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallBattleIconBtn(
                        tag = "battle_pause_button",
                        onClick = onTogglePause
                    ) {
                        Icon(
                            if (snap.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = stringResource(if (snap.paused) R.string.frontline_resume else R.string.frontline_pause),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    SmallBattleIconBtn(
                        tag = "battle_speed_button",
                        highlighted = snap.speedMultiplier > 1.2f,
                        onClick = onToggleSpeed
                    ) {
                        Text(
                            text = if (snap.speedMultiplier > 1.2f) "2x" else "1x",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    SmallBattleIconBtn(tag = "battle_restart_button", onClick = onRestart) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.frontline_restart), modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // Bottom tactical roster + artillery barrage bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                    )
                )
                .navigationBarsPadding()
                .padding(top = 16.dp, bottom = 12.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    RosterChip(
                        title = stringResource(R.string.frontline_all_units),
                        subtitle = "${snap.alliesAlive}",
                        hpFraction = 1f,
                        selected = snap.allSelected,
                        enabled = snap.alliesAlive > 0,
                        tag = "roster_all_button",
                        onClick = onSelectAll
                    )
                }
                items(snap.allyRoster, key = { it.id }) { unit ->
                    RosterChip(
                        title = unit.callsign,
                        subtitle = unit.roleAr,
                        hpFraction = unit.hpFraction,
                        selected = unit.selected,
                        enabled = unit.alive,
                        tag = "roster_unit_${unit.id}",
                        onClick = { onSelectUnit(unit.id) }
                    )
                }
            }

            val ready = snap.barrageCooldownSec <= 0.05f
            Button(
                onClick = onToggleBarrage,
                enabled = ready,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (snap.barrageTargeting) ThermalCrimson else MaterialTheme.colorScheme.primary,
                    contentColor = if (snap.barrageTargeting) Color.White else MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("barrage_button")
            ) {
                Icon(Icons.Filled.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (ready) stringResource(R.string.frontline_barrage) else "${ceil(snap.barrageCooldownSec).toInt()}s",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // Victory / Defeat modal overlay
        if (snap.phase != BattlePhase.ACTIVE) {
            val won = snap.phase == BattlePhase.VICTORY
            val nextMission = snap.mission.next()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.66f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.5.dp, if (won) TelemetryEmerald else ThermalCrimson, RoundedCornerShape(24.dp))
                        .padding(24.dp)
                ) {
                    Icon(
                        imageVector = if (won) Icons.Filled.EmojiEvents else Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (won) TelemetryEmerald else ThermalCrimson,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(if (won) R.string.frontline_victory_title else R.string.frontline_defeat_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${stringResource(snap.mission.titleRes)} • ${formatClock(snap.elapsedSec)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    if (won && nextMission != null) {
                        Button(
                            onClick = { onNextMission(nextMission) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("battle_next_mission_button")
                        ) {
                            Icon(Icons.Filled.FastForward, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.frontline_next_mission))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Button(
                        onClick = onRestart,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (won && nextMission != null) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                            contentColor = if (won && nextMission != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("battle_modal_restart_button")
                    ) {
                        Text(stringResource(R.string.frontline_restart))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onExit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("battle_modal_exit_button")
                    ) {
                        Text(stringResource(R.string.frontline_exit))
                    }
                }
            }
        }
    }
}

@Composable
private fun RosterChip(
    title: String,
    subtitle: String,
    hpFraction: Float,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> MaterialTheme.colorScheme.surface.copy(alpha = 0.42f)
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                }
            )
            .border(
                1.dp,
                when {
                    !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    selected -> SignalAmber
                    else -> MaterialTheme.colorScheme.outline
                },
                RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) SignalAmber else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f)
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (enabled && hpFraction < 0.99f) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black.copy(alpha = 0.5f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(hpFraction)
                        .background(if (hpFraction > 0.4f) TelemetryEmerald else ThermalCrimson)
                )
            }
        }
    }
}

@Composable
private fun SmallBattleIconBtn(
    tag: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                if (highlighted) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
            )
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        content()
    }
}

private fun formatClock(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return "%02d:%02d".format(Locale.US, total / 60, total % 60)
}
