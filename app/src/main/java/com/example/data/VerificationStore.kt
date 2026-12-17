package com.example.data

import android.content.Context
import com.example.engine.game.MissionId
import com.example.engine.model.BenchmarkReport
import com.example.engine.model.SubsystemId
import com.example.engine.model.VerificationMark

class VerificationStore(context: Context) {
    private val prefs = context.getSharedPreferences("engine_preview_prefs", Context.MODE_PRIVATE)

    fun loadCompletedMissions(): Set<MissionId> {
        val raw = prefs.getStringSet(KEY_COMPLETED, emptySet()).orEmpty()
        return MissionId.entries.filter { it.code in raw }.toSet()
    }

    fun markMissionCompleted(mission: MissionId) {
        val current = loadCompletedMissions().map { it.code }.toMutableSet()
        current.add(mission.code)
        prefs.edit().putStringSet(KEY_COMPLETED, current).apply()
    }

    fun loadQaUnlockAll(): Boolean = prefs.getBoolean(KEY_QA_UNLOCK, false)

    fun saveQaUnlockAll(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QA_UNLOCK, enabled).apply()
    }

    fun loadSubsystemMarks(): Map<SubsystemId, VerificationMark> {
        return SubsystemId.entries.associateWith { id ->
            VerificationMark.fromCode(prefs.getInt(KEY_SUB_PREFIX + id.key, VerificationMark.PENDING.code))
        }
    }

    fun saveSubsystemMark(id: SubsystemId, mark: VerificationMark) {
        prefs.edit().putInt(KEY_SUB_PREFIX + id.key, mark.code).apply()
    }

    fun saveLastReport(report: BenchmarkReport) {
        prefs.edit()
            .putBoolean(KEY_HAS_REPORT, true)
            .putString(KEY_REP_TIME, report.timestampLabel)
            .putString(KEY_REP_GPU, report.gpuRenderer)
            .putString(KEY_REP_DEV, report.deviceModel)
            .putFloat(KEY_REP_AVG_FPS, report.avgFps)
            .putFloat(KEY_REP_MIN_FPS, report.minFps)
            .putFloat(KEY_REP_PEAK_MS, report.peakFrameMs)
            .putFloat(KEY_REP_RAM, report.appRamMb)
            .putFloat(KEY_REP_TEMP, report.batteryTempC ?: -1f)
            .putString(KEY_REP_THERMAL, report.thermalLabel)
            .putString(KEY_REP_LOD, report.lodLabel)
            .putString(KEY_REP_SUMMARY, report.sceneResultsSummary)
            .apply()
    }

    fun loadLastReport(): BenchmarkReport? {
        if (!prefs.getBoolean(KEY_HAS_REPORT, false)) return null
        val tempRaw = prefs.getFloat(KEY_REP_TEMP, -1f)
        return BenchmarkReport(
            timestampLabel = prefs.getString(KEY_REP_TIME, "—").orEmpty(),
            gpuRenderer = prefs.getString(KEY_REP_GPU, "—").orEmpty(),
            deviceModel = prefs.getString(KEY_REP_DEV, "—").orEmpty(),
            avgFps = prefs.getFloat(KEY_REP_AVG_FPS, 0f),
            minFps = prefs.getFloat(KEY_REP_MIN_FPS, 0f),
            peakFrameMs = prefs.getFloat(KEY_REP_PEAK_MS, 0f),
            appRamMb = prefs.getFloat(KEY_REP_RAM, 0f),
            batteryTempC = if (tempRaw > 0f) tempRaw else null,
            thermalLabel = prefs.getString(KEY_REP_THERMAL, "—").orEmpty(),
            lodLabel = prefs.getString(KEY_REP_LOD, "—").orEmpty(),
            sceneResultsSummary = prefs.getString(KEY_REP_SUMMARY, "—").orEmpty()
        )
    }

    companion object {
        private const val KEY_COMPLETED = "completed_missions"
        private const val KEY_QA_UNLOCK = "qa_unlock_all"
        private const val KEY_SUB_PREFIX = "subsystem_mark_"
        private const val KEY_HAS_REPORT = "has_report"
        private const val KEY_REP_TIME = "rep_time"
        private const val KEY_REP_GPU = "rep_gpu"
        private const val KEY_REP_DEV = "rep_dev"
        private const val KEY_REP_AVG_FPS = "rep_avg_fps"
        private const val KEY_REP_MIN_FPS = "rep_min_fps"
        private const val KEY_REP_PEAK_MS = "rep_peak_ms"
        private const val KEY_REP_RAM = "rep_ram"
        private const val KEY_REP_TEMP = "rep_temp"
        private const val KEY_REP_THERMAL = "rep_thermal"
        private const val KEY_REP_LOD = "rep_lod"
        private const val KEY_REP_SUMMARY = "rep_summary"
    }
}
