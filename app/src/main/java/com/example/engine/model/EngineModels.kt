package com.example.engine.model

import androidx.annotation.StringRes
import com.example.R

enum class PreviewSceneType(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int
) {
    PLANET("planet", R.string.scene_planet_name, R.string.scene_planet_desc),
    TERRAIN("terrain", R.string.scene_terrain_name, R.string.scene_terrain_desc),
    MATERIALS("materials", R.string.scene_materials_name, R.string.scene_materials_desc),
    VEHICLES("vehicles", R.string.scene_vehicle_name, R.string.scene_vehicle_desc),
    VFX("vfx", R.string.scene_vfx_name, R.string.scene_vfx_desc)
}

enum class LodLevel(val index: Int, @StringRes val labelRes: Int, val terrainSteps: Int, val planetSubdiv: Int) {
    LOW(0, R.string.hud_lod_low, 18, 2),
    MEDIUM(1, R.string.hud_lod_med, 34, 3),
    HIGH(2, R.string.hud_lod_high, 54, 4)
}

enum class CameraMode {
    ORBIT,
    FOLLOW_VEHICLE
}

data class EngineSettings(
    val scene: PreviewSceneType = PreviewSceneType.PLANET,
    val wireframe: Boolean = false,
    val autoOrbit: Boolean = true,
    val lodLevel: LodLevel = LodLevel.MEDIUM,
    val sunAngleDeg: Float = 38f,
    val materialMetallic: Float = 0.72f,
    val materialRoughness: Float = 0.28f,
    val cameraMode: CameraMode = CameraMode.ORBIT,
    val particleBudget: Int = 420,
    val showTelemetryOverlay: Boolean = true
)

data class GpuCapabilities(
    val renderer: String = "جارٍ القراءة...",
    val vendor: String = "—",
    val glVersion: String = "—",
    val gpuFamilyBadge: String = "GLES",
    val deviceModel: String = "—",
    val androidVersion: String = "—",
    val cpuCores: Int = 0,
    val primaryAbi: String = "—",
    val initialized: Boolean = false
)

data class RenderStats(
    val fps: Float = 0f,
    val frameTimeMs: Float = 0f,
    val triangleCount: Int = 0,
    val drawCalls: Int = 0,
    val activeParticles: Int = 0
)

enum class ThermalLevel(val labelAr: String) {
    NOMINAL("طبيعي"),
    LIGHT("خفيف"),
    MODERATE("متوسط"),
    SEVERE("مرتفع"),
    CRITICAL("حرج"),
    UNKNOWN("غير متاح")
}

data class SystemTelemetry(
    val appHeapUsedMb: Float = 0f,
    val appHeapMaxMb: Float = 0f,
    val nativeHeapMb: Float = 0f,
    val deviceRamUsedMb: Float = 0f,
    val deviceRamTotalMb: Float = 0f,
    val lowMemory: Boolean = false,
    val thermalLevel: ThermalLevel = ThermalLevel.UNKNOWN,
    val batteryTempC: Float? = null,
    val batteryPercent: Int = -1
)

enum class VerificationMark(val code: Int) {
    PENDING(0),
    PASS(1),
    ISSUE(2);

    fun next(): VerificationMark = when (this) {
        PENDING -> PASS
        PASS -> ISSUE
        ISSUE -> PENDING
    }

    companion object {
        fun fromCode(code: Int): VerificationMark = entries.firstOrNull { it.code == code } ?: PENDING
    }
}

enum class SubsystemId(
    val key: String,
    val engName: String,
    val summaryAr: String,
    val runtimeStatusAr: String
) {
    CORE("core", "Engine Core", "النواة وإدارة الوقت والذاكرة وحلقة التحديث", "نشط — حلقة GL فورية"),
    SCENE("scene", "Scene System", "إدارة المشاهد والكائنات والتحويلات", "نشط — 5 مشاهد + 3 معارك"),
    GEOMETRY("geometry", "Geometry System", "الشبكات الإجرائية ومستويات LOD", "نشط — إيكوسفير وتضاريس"),
    MATERIALS("materials", "Materials & Lighting", "إضاءة PBR بالمعدنية والخشونة وFresnel", "نشط — مظللات GLES"),
    CAMERA("camera", "Camera System", "كاميرا مدارية، تتبع، وإسقاط أشعة اللمس", "نشط — Orbit/Follow/Ray"),
    TERRAIN("terrain", "Planet & Terrain", "الكرة الأرضية والخرائط الارتفاعية والمياه", "نشط — fBM إجرائي"),
    VEHICLE("vehicle", "Vehicle System", "مركبات مجنزرة ومدولبة وحركة على التضاريس", "حركي مبسّط — نشط"),
    VFX("vfx", "VFX System", "النار والدخان والغبار والشرر والانفجارات", "نشط — مسبح جسيمات")
}

data class BenchmarkReport(
    val timestampLabel: String,
    val gpuRenderer: String,
    val deviceModel: String,
    val avgFps: Float,
    val minFps: Float,
    val peakFrameMs: Float,
    val appRamMb: Float,
    val batteryTempC: Float?,
    val thermalLabel: String,
    val lodLabel: String,
    val sceneResultsSummary: String
)

data class BenchmarkProgress(
    val isRunning: Boolean = false,
    val currentScene: PreviewSceneType? = null,
    val progressFraction: Float = 0f
)
