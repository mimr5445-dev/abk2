package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TelemetryCollector
import com.example.data.VerificationStore
import com.example.engine.game.BattleSnapshot
import com.example.engine.game.MissionId
import com.example.engine.gl.EngineRenderer
import com.example.engine.model.BenchmarkProgress
import com.example.engine.model.BenchmarkReport
import com.example.engine.model.CameraMode
import com.example.engine.model.EngineSettings
import com.example.engine.model.GpuCapabilities
import com.example.engine.model.LodLevel
import com.example.engine.model.PreviewSceneType
import com.example.engine.model.RenderStats
import com.example.engine.model.SubsystemId
import com.example.engine.model.SystemTelemetry
import com.example.engine.model.VerificationMark
import com.example.update.ReleaseUpdate
import com.example.update.UpdateManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppTab(val route: String) {
    EARTH("earth"),
    PREVIEW("preview"),
    FRONTLINE("frontline"),
    DIAGNOSTICS("diagnostics"),
    UPDATES("updates")
}

/** Performance presets applied over engine settings (particles / LOD / motion). */
enum class PerfProfile { SAVER, BALANCED, TURBO }

data class EngineUiState(
    val activeTab: AppTab = AppTab.EARTH,
    val settings: EngineSettings = EngineSettings(),
    val inspectorOpen: Boolean = false,
    val gpu: GpuCapabilities = GpuCapabilities(),
    val renderStats: RenderStats = RenderStats(),
    val frameTimeHistoryMs: List<Float> = emptyList(),
    val systemTelemetry: SystemTelemetry = SystemTelemetry(),
    val activeMission: MissionId? = null,
    val completedMissions: Set<MissionId> = emptySet(),
    val qaUnlockAll: Boolean = false,
    val battleSnapshot: BattleSnapshot = BattleSnapshot(),
    val subsystemMarks: Map<SubsystemId, VerificationMark> = emptyMap(),
    val benchmarkProgress: BenchmarkProgress = BenchmarkProgress(),
    val lastReport: BenchmarkReport? = null,
    val availableUpdate: ReleaseUpdate? = null,
    val updateCheckRunning: Boolean = false,
    val perfProfile: PerfProfile = PerfProfile.BALANCED,
    val sessionStartMs: Long = System.currentTimeMillis(),
    val sessionFrames: Long = 0L
)

class EngineViewModel(application: Application) : AndroidViewModel(application) {
    private val telemetryCollector = TelemetryCollector(application)
    private val store = VerificationStore(application)
    private val updateManager = UpdateManager(application)
    private var benchmarkJob: Job? = null

    private val _uiState = MutableStateFlow(
        EngineUiState(
            completedMissions = store.loadCompletedMissions(),
            qaUnlockAll = store.loadQaUnlockAll(),
            subsystemMarks = store.loadSubsystemMarks(),
            lastReport = store.loadLastReport(),
            systemTelemetry = telemetryCollector.sampleSystem()
        )
    )
    val uiState: StateFlow<EngineUiState> = _uiState.asStateFlow()

    val renderer: EngineRenderer = EngineRenderer(
        onGpuReady = { name, vendor, version ->
            val info = telemetryCollector.buildHardwareInfo(name, vendor, version)
            _uiState.update { it.copy(gpu = info) }
        },
        onStatsSample = { stats ->
            _uiState.update { state ->
                val history = (state.frameTimeHistoryMs + stats.frameTimeMs).takeLast(180)
                state.copy(
                    renderStats = stats,
                    frameTimeHistoryMs = history,
                    sessionFrames = state.sessionFrames + 1
                )
            }
        },
        onBattleSnapshot = { snapshot ->
            _uiState.update { it.copy(battleSnapshot = snapshot) }
        },
        onMissionVictory = { mission, _ ->
            store.markMissionCompleted(mission)
            _uiState.update { it.copy(completedMissions = it.completedMissions + mission) }
        }
    )

    init {
        viewModelScope.launch {
            while (true) {
                val sample = telemetryCollector.sampleSystem()
                _uiState.update { it.copy(systemTelemetry = sample) }
                delay(1200L)
            }
        }
        // فحص التحديثات تلقائيًا عند فتح التطبيق: التحديث يُثبَّت فوق التطبيق
        // بنفس التوقيع، ويُنزَّل التحديث فقط (رقعة دلتا) متى أمكن.
        checkForUpdates()
    }

    fun checkForUpdates() {
        if (_uiState.value.updateCheckRunning) return
        _uiState.update { it.copy(updateCheckRunning = true) }
        viewModelScope.launch {
            val result = runCatching { updateManager.checkForUpdate() }
            _uiState.update { state ->
                state.copy(
                    availableUpdate = result.getOrNull() ?: state.availableUpdate,
                    updateCheckRunning = false
                )
            }
        }
    }

    fun dismissUpdatePrompt() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun selectTab(tab: AppTab) {
        if (benchmarkJob?.isActive == true && tab != AppTab.PREVIEW) {
            benchmarkJob?.cancel()
            _uiState.update { it.copy(benchmarkProgress = BenchmarkProgress()) }
        }
        _uiState.update { it.copy(activeTab = tab) }
        val inMission = tab == AppTab.FRONTLINE && _uiState.value.activeMission != null
        renderer.setBattleMode(enabled = inMission, mission = _uiState.value.activeMission)
    }

    fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
        _uiState.update { state ->
            val next = transform(state.settings)
            renderer.updateSettings(next)
            state.copy(settings = next)
        }
    }

    fun selectPreviewScene(scene: PreviewSceneType) = updateSettings { it.copy(scene = scene) }
    fun setWireframe(enabled: Boolean) = updateSettings { it.copy(wireframe = enabled) }
    fun setAutoOrbit(enabled: Boolean) = updateSettings { it.copy(autoOrbit = enabled) }
    fun setLodLevel(lod: LodLevel) = updateSettings { it.copy(lodLevel = lod) }
    fun setSunAngle(deg: Float) = updateSettings { it.copy(sunAngleDeg = deg) }
    fun setMetallic(value: Float) = updateSettings { it.copy(materialMetallic = value) }
    fun setRoughness(value: Float) = updateSettings { it.copy(materialRoughness = value) }
    fun setCameraMode(mode: CameraMode) = updateSettings { it.copy(cameraMode = mode) }
    fun setParticleBudget(budget: Int) = updateSettings { it.copy(particleBudget = budget) }
    fun toggleTelemetryOverlay() = updateSettings { it.copy(showTelemetryOverlay = !it.showTelemetryOverlay) }

    /** Applies a professional performance preset over the engine settings. */
    fun setPerformanceProfile(profile: PerfProfile) {
        _uiState.update { it.copy(perfProfile = profile) }
        updateSettings { settings ->
            when (profile) {
                PerfProfile.SAVER -> settings.copy(
                    particleBudget = 150,
                    lodLevel = LodLevel.LOW,
                    autoOrbit = false
                )
                PerfProfile.BALANCED -> settings.copy(
                    particleBudget = 420,
                    lodLevel = LodLevel.MEDIUM,
                    autoOrbit = true
                )
                PerfProfile.TURBO -> settings.copy(
                    particleBudget = 900,
                    lodLevel = LodLevel.HIGH,
                    autoOrbit = true
                )
            }
        }
    }
    fun setInspectorOpen(open: Boolean) = _uiState.update { it.copy(inspectorOpen = open) }

    fun resetCamera() = renderer.resetCamera()
    fun zoomIn() = renderer.onZoom(1.22f)
    fun zoomOut() = renderer.onZoom(0.82f)
    fun triggerVfxExplosion() = renderer.triggerExplosion()

    // Frontline Command controls
    fun setQaUnlockAll(enabled: Boolean) {
        store.saveQaUnlockAll(enabled)
        _uiState.update { it.copy(qaUnlockAll = enabled) }
    }

    fun isMissionUnlocked(mission: MissionId): Boolean {
        val state = _uiState.value
        if (state.qaUnlockAll || mission.orderIndex == 0) return true
        val prev = MissionId.entries.firstOrNull { it.orderIndex == mission.orderIndex - 1 } ?: return true
        return prev in state.completedMissions
    }

    fun launchMission(mission: MissionId) {
        _uiState.update { it.copy(activeTab = AppTab.FRONTLINE, activeMission = mission) }
        renderer.setBattleMode(enabled = true, mission = mission, restart = true)
    }

    fun restartMission() {
        val mission = _uiState.value.activeMission ?: return
        renderer.setBattleMode(enabled = true, mission = mission, restart = true)
    }

    fun exitMission() {
        _uiState.update { it.copy(activeMission = null) }
        renderer.setBattleMode(enabled = false)
    }

    fun selectAllAllies() = renderer.selectAllAllies()
    fun selectSingleAlly(id: Int) = renderer.selectSingleAlly(id)
    fun toggleBattlePause() = renderer.togglePause()
    fun toggleBattleSpeed() = renderer.toggleSpeed()
    fun toggleBarrageTargeting() = renderer.toggleBarrageTargeting()

    // Diagnostics & Benchmark suite
    fun cycleSubsystemMark(id: SubsystemId) {
        val current = _uiState.value.subsystemMarks[id] ?: VerificationMark.PENDING
        val next = current.next()
        store.saveSubsystemMark(id, next)
        _uiState.update { it.copy(subsystemMarks = it.subsystemMarks + (id to next)) }
    }

    fun runQuickBenchmark() {
        if (benchmarkJob?.isActive == true) return
        val scenes = PreviewSceneType.entries
        val originalScene = _uiState.value.settings.scene
        val lod = _uiState.value.settings.lodLevel

        benchmarkJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTab = AppTab.PREVIEW,
                    activeMission = null,
                    inspectorOpen = false,
                    benchmarkProgress = BenchmarkProgress(true, scenes.first(), 0f)
                )
            }
            renderer.setBattleMode(false)

            val allFps = mutableListOf<Float>()
            val allMs = mutableListOf<Float>()
            val perScene = mutableListOf<String>()

            scenes.forEachIndexed { idx, scene ->
                selectPreviewScene(scene)
                if (scene == PreviewSceneType.VFX) {
                    delay(350L)
                    renderer.triggerExplosion()
                }
                val sceneFps = mutableListOf<Float>()
                val steps = 6
                for (s in 0 until steps) {
                    delay(300L)
                    val cur = _uiState.value.renderStats
                    if (cur.fps > 0.5f) {
                        sceneFps.add(cur.fps)
                        allFps.add(cur.fps)
                        allMs.add(cur.frameTimeMs)
                    }
                    val fraction = (idx * steps + s + 1).toFloat() / (scenes.size * steps).toFloat()
                    _uiState.update {
                        it.copy(benchmarkProgress = BenchmarkProgress(true, scene, fraction))
                    }
                }
                val avgScene = if (sceneFps.isNotEmpty()) sceneFps.average().toFloat() else 0f
                perScene.add("${scene.id}: ${"%.0f".format(Locale.US, avgScene)}fps")
            }

            selectPreviewScene(originalScene)
            val sys = telemetryCollector.sampleSystem()
            val gpu = _uiState.value.gpu
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val report = BenchmarkReport(
                timestampLabel = stamp,
                gpuRenderer = gpu.renderer,
                deviceModel = gpu.deviceModel,
                avgFps = if (allFps.isNotEmpty()) allFps.average().toFloat() else 0f,
                minFps = allFps.minOrNull() ?: 0f,
                peakFrameMs = allMs.maxOrNull() ?: 0f,
                appRamMb = sys.appHeapUsedMb + sys.nativeHeapMb,
                batteryTempC = sys.batteryTempC,
                thermalLabel = sys.thermalLevel.labelAr,
                lodLabel = lod.name,
                sceneResultsSummary = perScene.joinToString(" | ")
            )
            store.saveLastReport(report)
            _uiState.update {
                it.copy(
                    activeTab = AppTab.DIAGNOSTICS,
                    lastReport = report,
                    benchmarkProgress = BenchmarkProgress()
                )
            }
        }
    }

    fun formatShareableReport(): String {
        val state = _uiState.value
        val r = state.lastReport
        val g = state.gpu
        val sys = state.systemTelemetry
        return buildString {
            appendLine("=== EnginePreview Device Verification Report ===")
            appendLine("Device: ${g.deviceModel} (${g.androidVersion}, ${g.primaryAbi}, ${g.cpuCores} cores)")
            appendLine("GPU: ${g.renderer} | ${g.vendor}")
            appendLine("Graphics API: ${g.glVersion}")
            if (r != null) {
                appendLine("Benchmark (${r.timestampLabel}, LOD=${r.lodLabel}):")
                appendLine("  Avg FPS: ${"%.1f".format(Locale.US, r.avgFps)} | Min FPS: ${"%.1f".format(Locale.US, r.minFps)} | Peak Frame: ${"%.1f".format(Locale.US, r.peakFrameMs)} ms")
                appendLine("  Scenes: ${r.sceneResultsSummary}")
                appendLine("  App RAM: ${"%.1f".format(Locale.US, r.appRamMb)} MB | Thermal: ${r.thermalLabel}${r.batteryTempC?.let { " (${"%.1f".format(Locale.US, it)}°C)" } ?: ""}")
            } else {
                appendLine("Live FPS: ${"%.1f".format(Locale.US, state.renderStats.fps)} (${"%.1f".format(Locale.US, state.renderStats.frameTimeMs)} ms)")
                appendLine("RAM: ${"%.1f".format(Locale.US, sys.appHeapUsedMb + sys.nativeHeapMb)} MB | Thermal: ${sys.thermalLevel.labelAr}")
            }
            appendLine("Subsystems:")
            SubsystemId.entries.forEach { id ->
                val mark = state.subsystemMarks[id] ?: VerificationMark.PENDING
                appendLine("  - ${id.engName}: ${mark.name}")
            }
        }
    }
}
