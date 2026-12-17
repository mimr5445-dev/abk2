package com.example.engine.game

import androidx.annotation.StringRes
import com.example.R
import com.example.engine.math.Math3D
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

enum class MissionId(
    val orderIndex: Int,
    val code: String,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    @StringRes val envRes: Int,
    val isNaval: Boolean
) {
    RIVER_CROSSING(
        0,
        "OP-01",
        R.string.mission_river_title,
        R.string.mission_river_desc,
        R.string.mission_river_env,
        false
    ),
    NAVAL_BLOCKADE(
        1,
        "OP-02",
        R.string.mission_naval_title,
        R.string.mission_naval_desc,
        R.string.mission_naval_env,
        true
    ),
    DESERT_STORM(
        2,
        "OP-03",
        R.string.mission_desert_title,
        R.string.mission_desert_desc,
        R.string.mission_desert_env,
        false
    );

    fun terrainHeight(x: Float, z: Float): Float = when (this) {
        RIVER_CROSSING -> {
            val riverMask = exp(-(z * z) / 5.4f)
            val bridge1 = exp(-((x + 4.3f) * (x + 4.3f)) / 1.45f)
            val bridge2 = exp(-((x - 4.3f) * (x - 4.3f)) / 1.45f)
            val hill = Math3D.fbm2D(x * 0.14f + 2f, z * 0.14f, 3) * 0.65f
            val base = 0.35f + hill * (1f - riverMask) - riverMask * 1.15f
            val bridgeLift = maxOf(bridge1, bridge2)
            if (bridgeLift > 0.42f && abs(z) < 3.6f) maxOf(base, 0.36f) else base
        }
        NAVAL_BLOCKADE -> {
            fun island(cx: Float, cz: Float, rad: Float, h: Float): Float {
                val dx = x - cx
                val dz = z - cz
                val d2 = dx * dx + dz * dz
                return exp(-d2 / (rad * rad)) * h
            }
            val i1 = island(-8.6f, -1.8f, 2.5f, 2.3f)
            val i2 = island(8.8f, 2.1f, 2.7f, 2.5f)
            val i3 = island(-0.4f, -0.2f, 1.9f, 1.45f)
            val detail = Math3D.fbm2D(x * 0.28f, z * 0.28f, 2) * 0.28f
            -0.55f + i1 + i2 + i3 + detail * if (i1 + i2 + i3 > 0.3f) 1f else 0.2f
        }
        DESERT_STORM -> {
            val dune = sin(x * 0.26f + cos(z * 0.2f) * 1.1f) * 0.58f + cos(z * 0.24f) * 0.32f
            val r = sqrt(x * x + z * z)
            val plateau = exp(-(r * r) / 11.5f) * 0.85f
            0.2f + dune + plateau
        }
    }

    fun unitSupportHeight(x: Float, z: Float): Float {
        if (isNaval) return 0.06f
        val h = terrainHeight(x, z)
        return if (this == RIVER_CROSSING && abs(z) < 3.2f && (abs(x + 4.3f) < 1.35f || abs(x - 4.3f) < 1.35f)) {
            0.40f
        } else {
            maxOf(h, -0.05f)
        }
    }

    fun next(): MissionId? = entries.firstOrNull { it.orderIndex == orderIndex + 1 }
}

enum class UnitFaction { ALLY, ENEMY }

enum class UnitArchetype(
    val shortNameAr: String,
    val maxHp: Float,
    val speed: Float,
    val range: Float,
    val damage: Float,
    val reloadSec: Float,
    val scale: Float,
    val isShip: Boolean,
    val isWheeled: Boolean
) {
    HEAVY_TANK("دبابة", 160f, 2.55f, 7.6f, 28f, 1.55f, 1.08f, false, false),
    RECON_APC("مدرعة", 110f, 3.85f, 6.4f, 15f, 0.82f, 0.90f, false, true),
    ARTILLERY("مدفعية", 95f, 1.85f, 10.6f, 38f, 2.45f, 1.02f, false, false),
    DESTROYER("مدمرة", 190f, 2.65f, 8.8f, 32f, 1.5f, 1.25f, true, false),
    GUNBOAT("زورق", 115f, 4.15f, 6.8f, 17f, 0.78f, 0.88f, true, false)
}

class BattleUnit(
    val id: Int,
    val callsign: String,
    val faction: UnitFaction,
    val archetype: UnitArchetype,
    var x: Float,
    var z: Float,
    var y: Float = 0.2f,
    var bodyYawDeg: Float = 0f,
    var turretYawDeg: Float = 0f,
    var hp: Float = archetype.maxHp,
    var targetX: Float = x,
    var targetZ: Float = z,
    var hasOrder: Boolean = false,
    var cooldown: Float = 0.4f,
    var wheelSpin: Float = 0f,
    var trailTimer: Float = 0f
) {
    val isAlive: Boolean get() = hp > 0f
    val hpFraction: Float get() = (hp / archetype.maxHp).coerceIn(0f, 1f)
}

class Projectile(
    var x: Float,
    var y: Float,
    var z: Float,
    val vx: Float,
    var vy: Float,
    val vz: Float,
    val faction: UnitFaction,
    val damage: Float,
    var life: Float = 2.4f
)

data class MoveOrderMarker(
    val x: Float,
    val y: Float,
    val z: Float,
    var age: Float = 0f,
    val maxAge: Float = 1.6f,
    val isBarrage: Boolean = false
)

enum class BattlePhase {
    ACTIVE,
    VICTORY,
    DEFEAT
}

data class ScreenUnitOverlay(
    val id: Int,
    val callsign: String,
    val faction: UnitFaction,
    val hpFraction: Float,
    val selected: Boolean,
    val normX: Float,
    val normY: Float
)

data class BattleUnitHudItem(
    val id: Int,
    val callsign: String,
    val roleAr: String,
    val hpFraction: Float,
    val alive: Boolean,
    val selected: Boolean
)

data class BattleSnapshot(
    val mission: MissionId = MissionId.RIVER_CROSSING,
    val phase: BattlePhase = BattlePhase.ACTIVE,
    val paused: Boolean = false,
    val speedMultiplier: Float = 1f,
    val elapsedSec: Float = 0f,
    val alliesAlive: Int = 0,
    val alliesTotal: Int = 0,
    val enemiesAlive: Int = 0,
    val enemiesTotal: Int = 0,
    val barrageCooldownSec: Float = 0f,
    val barrageTargeting: Boolean = false,
    val allSelected: Boolean = true,
    val allyRoster: List<BattleUnitHudItem> = emptyList(),
    val screenOverlays: List<ScreenUnitOverlay> = emptyList()
)
