package com.example.ui

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.EngineViewport
import com.example.ui.components.ScreenshotCapturer
import com.example.ui.earth.EarthScreen
import com.example.ui.screens.BattleHudOverlay
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.MissionSelectScreen
import com.example.ui.screens.PreviewScreenOverlay
import com.example.ui.screens.UpdatesScreen

@Composable
fun EnginePreviewApp(
    viewModel: EngineViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val inBattle = state.activeTab == AppTab.FRONTLINE && state.activeMission != null
    val showViewport = state.activeTab == AppTab.PREVIEW || inBattle
    val showChromeNav = !inBattle

    // تنبيه التحديث التلقائي: يظهر مرة عند توفر إصدار جديد فوق النسخة الحالية
    state.availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdatePrompt,
            title = { Text(stringResource(R.string.updates_dialog_title)) },
            text = {
                Text(stringResource(R.string.updates_dialog_body, update.versionName))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissUpdatePrompt()
                    viewModel.selectTab(AppTab.UPDATES)
                }) {
                    Text(stringResource(R.string.updates_dialog_go))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissUpdatePrompt) {
                    Text(stringResource(R.string.updates_dialog_later))
                }
            }
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 680.dp

            val contentSlot: @Composable (Modifier) -> Unit = { contentModifier ->
                Box(modifier = contentModifier.fillMaxSize()) {
                    // Single persistent OpenGL ES viewport keeps EGL context warm across tabs
                    EngineViewport(
                        renderer = viewModel.renderer,
                        activeRendering = showViewport || !state.gpu.initialized,
                        interactive = showViewport,
                        modifier = Modifier.fillMaxSize()
                    )

                    when (state.activeTab) {
                        AppTab.EARTH -> EarthScreen()

                        AppTab.PREVIEW -> PreviewScreenOverlay(
                            state = state,
                            onSelectScene = viewModel::selectPreviewScene,
                            onToggleTelemetry = viewModel::toggleTelemetryOverlay,
                            onSetInspectorOpen = viewModel::setInspectorOpen,
                            onResetCamera = viewModel::resetCamera,
                            onZoomIn = viewModel::zoomIn,
                            onZoomOut = viewModel::zoomOut,
                            onWireframeChange = viewModel::setWireframe,
                            onAutoOrbitChange = viewModel::setAutoOrbit,
                            onLodChange = viewModel::setLodLevel,
                            onSunAngleChange = viewModel::setSunAngle,
                            onMetallicChange = viewModel::setMetallic,
                            onRoughnessChange = viewModel::setRoughness,
                            onCameraModeChange = viewModel::setCameraMode,
                            onParticleBudgetChange = viewModel::setParticleBudget,
                            onTriggerExplosion = viewModel::triggerVfxExplosion,
                            onCaptureScreenshot = {
                                (context as? Activity)?.let { ScreenshotCapturer.captureAndShare(it) }
                            }
                        )

                        AppTab.FRONTLINE -> if (inBattle) {
                            BattleHudOverlay(
                                state = state,
                                onExit = viewModel::exitMission,
                                onRestart = viewModel::restartMission,
                                onNextMission = viewModel::launchMission,
                                onTogglePause = viewModel::toggleBattlePause,
                                onToggleSpeed = viewModel::toggleBattleSpeed,
                                onSelectAll = viewModel::selectAllAllies,
                                onSelectUnit = viewModel::selectSingleAlly,
                                onToggleBarrage = viewModel::toggleBarrageTargeting
                            )
                        } else {
                            MissionSelectScreen(
                                state = state,
                                isMissionUnlocked = viewModel::isMissionUnlocked,
                                onToggleQaUnlock = viewModel::setQaUnlockAll,
                                onLaunchMission = viewModel::launchMission
                            )
                        }

                        AppTab.DIAGNOSTICS -> DiagnosticsScreen(
                            state = state,
                            onRunBenchmark = viewModel::runQuickBenchmark,
                            onShareReport = {
                                val text = viewModel.formatShareableReport()
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "EnginePreview Device Report")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(intent, null))
                            },
                            onCycleSubsystem = viewModel::cycleSubsystemMark,
                            onSetPerfProfile = viewModel::setPerformanceProfile
                        )

                        AppTab.UPDATES -> UpdatesScreen()
                    }
                }
            }

            if (useRail) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showChromeNav) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = tab == state.activeTab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tab.icon(selected),
                                            contentDescription = stringResource(tab.labelRes())
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes())) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.route}")
                                )
                            }
                        }
                    }
                    contentSlot(Modifier.weight(1f))
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (showChromeNav) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = tab == state.activeTab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = tab.icon(selected),
                                                contentDescription = stringResource(tab.labelRes())
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes()), style = MaterialTheme.typography.labelMedium) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    contentSlot(Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private fun AppTab.labelRes(): Int = when (this) {
    AppTab.EARTH -> R.string.nav_earth
    AppTab.PREVIEW -> R.string.nav_preview
    AppTab.FRONTLINE -> R.string.nav_frontline
    AppTab.DIAGNOSTICS -> R.string.nav_diagnostics
    AppTab.UPDATES -> R.string.nav_updates
}

private fun AppTab.icon(selected: Boolean): ImageVector = when (this) {
    AppTab.EARTH -> if (selected) Icons.Filled.Public else Icons.Outlined.Public
    AppTab.PREVIEW -> if (selected) Icons.Filled.ViewInAr else Icons.Outlined.ViewInAr
    AppTab.FRONTLINE -> if (selected) Icons.Filled.MilitaryTech else Icons.Outlined.MilitaryTech
    AppTab.DIAGNOSTICS -> if (selected) Icons.Filled.Analytics else Icons.Outlined.Analytics
    AppTab.UPDATES -> if (selected) Icons.Filled.SystemUpdate else Icons.Outlined.SystemUpdate
}
