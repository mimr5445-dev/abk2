package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import com.example.engine.model.GpuCapabilities
import com.example.engine.model.SystemTelemetry
import com.example.engine.model.ThermalLevel
import java.util.Locale

class TelemetryCollector(private val context: Context) {

    fun buildHardwareInfo(renderer: String, vendor: String, version: String): GpuCapabilities {
        val upper = renderer.uppercase(Locale.ROOT)
        val family = when {
            "ADRENO" in upper -> "Adreno"
            "IMMORTALIS" in upper -> "Immortalis"
            "MALI" in upper -> "Mali"
            "XCLIPSE" in upper -> "Xclipse"
            "POWERVR" in upper -> "PowerVR"
            "SWIFTSHADER" in upper || "SUBZERO" in upper -> "SwiftShader"
            "ANGLE" in upper -> "ANGLE"
            "NVIDIA" in upper || "TEGRA" in upper -> "Tegra"
            else -> "OpenGL ES"
        }
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase(Locale.ROOT) }
        val model = Build.MODEL.orEmpty()
        val displayModel = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
        return GpuCapabilities(
            renderer = renderer,
            vendor = vendor,
            glVersion = version,
            gpuFamilyBadge = family,
            deviceModel = displayModel.trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            initialized = true
        )
    }

    fun sampleSystem(): SystemTelemetry {
        val rt = Runtime.getRuntime()
        val appUsedMb = (rt.totalMemory() - rt.freeMemory()) / BYTES_PER_MB
        val appMaxMb = rt.maxMemory() / BYTES_PER_MB
        val nativeMb = Debug.getNativeHeapAllocatedSize() / BYTES_PER_MB

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        var totalMb = 0f
        var usedMb = 0f
        var lowMem = false
        if (am != null) {
            am.getMemoryInfo(memInfo)
            totalMb = memInfo.totalMem / BYTES_PER_MB
            val availMb = memInfo.availMem / BYTES_PER_MB
            usedMb = (totalMb - availMb).coerceAtLeast(0f)
            lowMem = memInfo.lowMemory
        }

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NOMINAL
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.CRITICAL
                else -> ThermalLevel.UNKNOWN
            }
        } else {
            ThermalLevel.UNKNOWN
        }

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (rawTemp != Int.MIN_VALUE && rawTemp > 0) rawTemp / 10f else null
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        return SystemTelemetry(
            appHeapUsedMb = appUsedMb,
            appHeapMaxMb = appMaxMb,
            nativeHeapMb = nativeMb,
            deviceRamUsedMb = usedMb,
            deviceRamTotalMb = totalMb,
            lowMemory = lowMem,
            thermalLevel = thermal,
            batteryTempC = tempC,
            batteryPercent = pct
        )
    }

    companion object {
        private const val BYTES_PER_MB = 1024f * 1024f
    }
}
