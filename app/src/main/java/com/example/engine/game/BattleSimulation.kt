package com.example.engine.game

import com.example.engine.math.Math3D
import com.example.engine.math.Vec3
import com.example.engine.vfx.ParticleSystem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class BattleSimulation {
    var mission: MissionId = MissionId.RIVER_CROSSING
        private set
    val units = mutableListOf<BattleUnit>()
    val projectiles = mutableListOf<Projectile>()
    val markers = mutableListOf<MoveOrderMarker>()

    val selectedIds = mutableSetOf<Int>()
    var phase: BattlePhase = BattlePhase.ACTIVE
        private set
    var paused: Boolean = false
    var speedMultiplier: Float = 1f
    var elapsedSec: Float = 0f
        private set
    var barrageCooldown: Float = 0f
        private set
    var barrageTargeting: Boolean = false

    private var onVictoryCallback: ((MissionId, Float) -> Unit)? = null

    fun setOnVictoryListener(listener: (MissionId, Float) -> Unit) {
        onVictoryCallback = listener
    }

    fun startMission(id: MissionId, particles: ParticleSystem) {
        mission = id
        units.clear()
        projectiles.clear()
        markers.clear()
        selectedIds.clear()
        particles.clear()
        phase = BattlePhase.ACTIVE
        paused = false
        speedMultiplier = 1f
        elapsedSec = 0f
        barrageCooldown = 0f
        barrageTargeting = false

        var nextId = 1
        fun spawn(callsign: String, faction: UnitFaction, type: UnitArchetype, x: Float, z: Float, yaw: Float) {
            val u = BattleUnit(
                id = nextId++,
                callsign = callsign,
                faction = faction,
                archetype = type,
                x = x,
                z = z,
                y = id.unitSupportHeight(x, z),
                bodyYawDeg = yaw,
                turretYawDeg = yaw,
                cooldown = 0.45f + Random.nextFloat() * 0.55f
            )
            units.add(u)
            if (faction == UnitFaction.ALLY) selectedIds.add(u.id)
        }

        when (id) {
            MissionId.RIVER_CROSSING -> {
                spawn("ألفا-1", UnitFaction.ALLY, UnitArchetype.HEAVY_TANK, -4.6f, 7.1f, 180f)
                spawn("ألفا-2", UnitFaction.ALLY, UnitArchetype.HEAVY_TANK, 4.5f, 7.2f, 180f)
                spawn("استطلاع-3", UnitFaction.ALLY, UnitArchetype.RECON_APC, -1.6f, 8.2f, 180f)
                spawn("رعد-4", UnitFaction.ALLY, UnitArchetype.ARTILLERY, 2.0f, 9.0f, 180f)

                spawn("خصم-1", UnitFaction.ENEMY, UnitArchetype.HEAVY_TANK, -4.4f, -6.2f, 0f)
                spawn("خصم-2", UnitFaction.ENEMY, UnitArchetype.RECON_APC, 4.3f, -5.8f, 0f)
                spawn("خصم-3", UnitFaction.ENEMY, UnitArchetype.ARTILLERY, 0.2f, -8.5f, 0f)
                spawn("خصم-4", UnitFaction.ENEMY, UnitArchetype.RECON_APC, -1.2f, -4.8f, 0f)
            }
            MissionId.NAVAL_BLOCKADE -> {
                spawn("عاصفة-1", UnitFaction.ALLY, UnitArchetype.DESTROYER, -4.2f, 7.8f, 180f)
                spawn("رماح-2", UnitFaction.ALLY, UnitArchetype.DESTROYER, 4.1f, 8.0f, 180f)
                spawn("سهم-3", UnitFaction.ALLY, UnitArchetype.GUNBOAT, 0.0f, 6.8f, 180f)
                spawn("صقر-4", UnitFaction.ALLY, UnitArchetype.GUNBOAT, -6.8f, 6.2f, 165f)

                spawn("حصار-1", UnitFaction.ENEMY, UnitArchetype.DESTROYER, -3.5f, -6.4f, 0f)
                spawn("حصار-2", UnitFaction.ENEMY, UnitArchetype.DESTROYER, 3.8f, -6.6f, 0f)
                spawn("دورية-3", UnitFaction.ENEMY, UnitArchetype.GUNBOAT, 0.3f, -5.1f, 0f)
                spawn("دورية-4", UnitFaction.ENEMY, UnitArchetype.GUNBOAT, 6.6f, -4.4f, -15f)
            }
            MissionId.DESERT_STORM -> {
                spawn("صحراء-1", UnitFaction.ALLY, UnitArchetype.HEAVY_TANK, -5.5f, 7.6f, 180f)
                spawn("صحراء-2", UnitFaction.ALLY, UnitArchetype.HEAVY_TANK, -0.4f, 8.1f, 180f)
                spawn("صحراء-3", UnitFaction.ALLY, UnitArchetype.HEAVY_TANK, 5.2f, 7.5f, 180f)
                spawn("برق-4", UnitFaction.ALLY, UnitArchetype.RECON_APC, 2.7f, 6.8f, 180f)
                spawn("مدفع-5", UnitFaction.ALLY, UnitArchetype.ARTILLERY, -3.0f, 9.5f, 180f)

                spawn("درع-1", UnitFaction.ENEMY, UnitArchetype.HEAVY_TANK, -4.6f, -6.4f, 0f)
                spawn("درع-2", UnitFaction.ENEMY, UnitArchetype.HEAVY_TANK, 0.1f, -5.4f, 0f)
                spawn("درع-3", UnitFaction.ENEMY, UnitArchetype.HEAVY_TANK, 4.9f, -6.5f, 0f)
                spawn("كشاف-4", UnitFaction.ENEMY, UnitArchetype.RECON_APC, -6.8f, -3.9f, 10f)
                spawn("بطارية-5", UnitFaction.ENEMY, UnitArchetype.ARTILLERY, 2.2f, -9.1f, 0f)
            }
        }
    }

    fun selectAllAllies() {
        selectedIds.clear()
        units.filter { it.faction == UnitFaction.ALLY && it.isAlive }.forEach { selectedIds.add(it.id) }
    }

    fun selectSingleAlly(unitId: Int) {
        val unit = units.firstOrNull { it.id == unitId && it.faction == UnitFaction.ALLY && it.isAlive } ?: return
        selectedIds.clear()
        selectedIds.add(unit.id)
    }

    fun handleGroundTap(worldPoint: Vec3, particles: ParticleSystem) {
        if (phase != BattlePhase.ACTIVE) return
        val wx = Math3D.clamp(worldPoint.x, -10.8f, 10.8f)
        val wz = Math3D.clamp(worldPoint.z, -10.8f, 10.8f)

        if (barrageTargeting && barrageCooldown <= 0f) {
            triggerBarrage(wx, wz, particles)
            return
        }

        // Check if tapping directly near a living allied unit to select it
        val pickedAlly = units
            .filter { it.faction == UnitFaction.ALLY && it.isAlive }
            .minByOrNull { hypot(it.x - wx, it.z - wz) }
        if (pickedAlly != null && hypot(pickedAlly.x - wx, pickedAlly.z - wz) < 1.55f) {
            selectSingleAlly(pickedAlly.id)
            markers.add(MoveOrderMarker(pickedAlly.x, pickedAlly.y + 0.14f, pickedAlly.z, maxAge = 0.7f))
            return
        }

        // Otherwise issue a tactical formation move order to selected allies
        val activeSelected = units.filter { it.faction == UnitFaction.ALLY && it.isAlive && it.id in selectedIds }
        if (activeSelected.isEmpty()) return

        val count = activeSelected.size
        activeSelected.forEachIndexed { idx, unit ->
            val offsetX = if (count == 1) 0f else (idx - (count - 1) * 0.5f) * 2.0f
            val offsetZ = if (idx % 2 == 0) 0f else 1.2f
            unit.targetX = Math3D.clamp(wx + offsetX, -10.6f, 10.6f)
            unit.targetZ = Math3D.clamp(wz + offsetZ, -10.6f, 10.6f)
            unit.hasOrder = true
        }
        markers.add(MoveOrderMarker(wx, mission.unitSupportHeight(wx, wz) + 0.15f, wz))
    }

    private fun triggerBarrage(wx: Float, wz: Float, particles: ParticleSystem) {
        barrageTargeting = false
        barrageCooldown = BARRAGE_COOLDOWN_SEC
        val wy = mission.unitSupportHeight(wx, wz)
        markers.add(MoveOrderMarker(wx, wy + 0.18f, wz, maxAge = 1.9f, isBarrage = true))

        repeat(4) { i ->
            val ox = if (i == 0) 0f else (Random.nextFloat() - 0.5f) * 3.0f
            val oz = if (i == 0) 0f else (Random.nextFloat() - 0.5f) * 3.0f
            particles.spawnExplosion(wx + ox, wy + 0.25f, wz + oz, scale = 1.35f)
        }
        for (unit in units) {
            if (!unit.isAlive || unit.faction != UnitFaction.ENEMY) continue
            val d = hypot(unit.x - wx, unit.z - wz)
            if (d < 4.2f) {
                val dmg = 92f * (1f - d / 4.8f)
                unit.hp -= dmg
                if (!unit.isAlive) {
                    particles.spawnExplosion(unit.x, unit.y + 0.35f, unit.z, scale = 1.5f)
                }
            }
        }
        evaluateOutcome()
    }

    fun update(rawDt: Float, particles: ParticleSystem) {
        if (paused || phase != BattlePhase.ACTIVE) return
        val dt = (rawDt * speedMultiplier).coerceAtMost(0.08f)
        elapsedSec += dt
        if (barrageCooldown > 0f) {
            barrageCooldown = (barrageCooldown - dt).coerceAtLeast(0f)
        }

        // Update visual markers
        val markerIt = markers.iterator()
        while (markerIt.hasNext()) {
            val m = markerIt.next()
            m.age += dt
            if (m.age >= m.maxAge) markerIt.remove()
        }

        // Update units
        for (unit in units) {
            if (!unit.isAlive) continue
            val nearestEnemy = units
                .filter { it.isAlive && it.faction != unit.faction }
                .minByOrNull { hypot(it.x - unit.x, it.z - unit.z) }

            // Simple autonomous enemy maneuver AI: advance cautiously into weapon envelope
            if (unit.faction == UnitFaction.ENEMY && nearestEnemy != null) {
                val distToEnemy = hypot(nearestEnemy.x - unit.x, nearestEnemy.z - unit.z)
                if (distToEnemy > unit.archetype.range * 0.92f) {
                    unit.targetX = nearestEnemy.x
                    unit.targetZ = nearestEnemy.z
                    unit.hasOrder = true
                } else {
                    unit.hasOrder = false
                }
            }

            if (unit.hasOrder) {
                var navX = unit.targetX
                var navZ = unit.targetZ
                // Guide ground vehicles over the two bridges when crossing the river
                if (mission == MissionId.RIVER_CROSSING && ((unit.z > 2.4f && unit.targetZ < -1.8f) || (unit.z < -2.4f && unit.targetZ > 1.8f))) {
                    val bridgeX = if (abs(unit.x + 4.3f) <= abs(unit.x - 4.3f)) -4.3f else 4.3f
                    if (abs(unit.x - bridgeX) > 1.0f) {
                        navX = bridgeX
                        navZ = if (unit.z > 0f) 2.5f else -2.5f
                    }
                }
                val dx = navX - unit.x
                val dz = navZ - unit.z
                val dist = hypot(dx, dz)
                if (dist > 0.32f) {
                    val desiredYaw = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()
                    val deltaYaw = Math3D.normalizeAngleDeg(desiredYaw - unit.bodyYawDeg)
                    unit.bodyYawDeg += deltaYaw.coerceIn(-140f * dt, 140f * dt)

                    val step = minOf(unit.archetype.speed * dt, dist)
                    val candX = Math3D.clamp(unit.x + (dx / dist) * step, -10.8f, 10.8f)
                    val candZ = Math3D.clamp(unit.z + (dz / dist) * step, -10.8f, 10.8f)

                    if (isPassable(candX, candZ)) {
                        unit.x = candX
                        unit.z = candZ
                        unit.wheelSpin += step * 210f
                        unit.trailTimer += dt
                        if (unit.trailTimer > 0.16f) {
                            unit.trailTimer = 0f
                            val rad = Math.toRadians(unit.bodyYawDeg.toDouble()).toFloat()
                            val bx = unit.x - sin(rad) * 0.72f
                            val bz = unit.z - cos(rad) * 0.72f
                            if (unit.archetype.isShip) {
                                particles.spawnWaterWake(bx, 0.08f, bz)
                            } else {
                                particles.spawnDust(bx, unit.y, bz, if (mission == MissionId.DESERT_STORM) 1.0f else 0.55f)
                            }
                        }
                    }
                } else {
                    unit.hasOrder = false
                }
            }

            // Gentle separation so friendly/enemy units never stack on identical spot
            for (other in units) {
                if (other === unit || !other.isAlive) continue
                val sx = unit.x - other.x
                val sz = unit.z - other.z
                val sd = hypot(sx, sz)
                val minSep = 1.48f
                if (sd > 0.01f && sd < minSep) {
                    val push = (minSep - sd) * 1.4f * dt
                    val nx = Math3D.clamp(unit.x + (sx / sd) * push, -10.8f, 10.8f)
                    val nz = Math3D.clamp(unit.z + (sz / sd) * push, -10.8f, 10.8f)
                    if (isPassable(nx, nz)) {
                        unit.x = nx
                        unit.z = nz
                    }
                }
            }

            unit.y = mission.unitSupportHeight(unit.x, unit.z)

            // Turret tracking & firing
            if (unit.cooldown > 0f) unit.cooldown -= dt
            if (nearestEnemy != null) {
                val edx = nearestEnemy.x - unit.x
                val edz = nearestEnemy.z - unit.z
                val edist = hypot(edx, edz)
                val aimYaw = Math.toDegrees(atan2(edx.toDouble(), edz.toDouble())).toFloat()
                val diff = Math3D.normalizeAngleDeg(aimYaw - unit.turretYawDeg)
                unit.turretYawDeg += diff.coerceIn(-210f * dt, 210f * dt)

                if (edist <= unit.archetype.range && unit.cooldown <= 0f && abs(diff) < 18f) {
                    unit.cooldown = unit.archetype.reloadSec
                    val projSpeed = 12.8f
                    val travelTime = (edist / projSpeed).coerceAtLeast(0.12f)
                    val rad = Math.toRadians(unit.turretYawDeg.toDouble()).toFloat()
                    val muzzleX = unit.x + sin(rad) * 0.9f
                    val muzzleZ = unit.z + cos(rad) * 0.9f
                    val muzzleY = unit.y + 0.62f
                    val targetY = nearestEnemy.y + 0.36f
                    val vy = (targetY - muzzleY + 0.5f * 4.2f * travelTime * travelTime) / travelTime
                    projectiles.add(
                        Projectile(
                            x = muzzleX, y = muzzleY, z = muzzleZ,
                            vx = (edx / edist) * projSpeed,
                            vy = vy,
                            vz = (edz / edist) * projSpeed,
                            faction = unit.faction,
                            damage = unit.archetype.damage
                        )
                    )
                    // Muzzle flash sparks
                    repeat(6) {
                        val spread = (Random.nextFloat() - 0.5f) * 1.4f
                        particles.emit(
                            muzzleX, muzzleY, muzzleZ,
                            sin(rad) * 3.8f + spread, 0.5f + Random.nextFloat(), cos(rad) * 3.8f + spread,
                            -2f, 0.22f,
                            1f, 0.94f, 0.55f, 1f, 0.42f, 0.06f, 0.95f,
                            0.38f, 0.1f
                        )
                    }
                }
            }
        }

        // Update ballistic projectiles
        val projIt = projectiles.iterator()
        while (projIt.hasNext()) {
            val p = projIt.next()
            p.life -= dt
            p.x += p.vx * dt
            val prevY = p.y
            val newVy = p.vy - 4.2f * dt
            p.y += (p.vy + newVy) * 0.5f * dt
            p.vy = newVy
            p.z += p.vz * dt
            if (p.life <= 0f || (p.y < mission.unitSupportHeight(p.x, p.z) && prevY >= p.y)) {
                particles.spawnExplosion(p.x, p.y, p.z, scale = 0.52f)
                projIt.remove()
                continue
            }
            val hit = units.firstOrNull { u ->
                u.isAlive && u.faction != p.faction && hypot(u.x - p.x, u.z - p.z) < 0.95f * u.archetype.scale
            }
            if (hit != null) {
                hit.hp -= p.damage
                if (!hit.isAlive) {
                    selectedIds.remove(hit.id)
                    particles.spawnExplosion(hit.x, hit.y + 0.35f, hit.z, scale = 1.45f)
                } else {
                    particles.spawnExplosion(p.x, p.y, p.z, scale = 0.62f)
                }
                projIt.remove()
            }
        }

        // Gentle ambient desert dust gusts in Desert Storm
        if (mission == MissionId.DESERT_STORM && Random.nextFloat() < dt * 10f) {
            particles.spawnDust(
                (Random.nextFloat() - 0.5f) * 20f,
                0.4f,
                (Random.nextFloat() - 0.5f) * 20f,
                intensity = 0.35f
            )
        }

        evaluateOutcome()
    }

    private fun isPassable(x: Float, z: Float): Boolean = when (mission) {
        MissionId.RIVER_CROSSING -> {
            if (abs(z) < 1.95f) abs(x + 4.3f) < 1.38f || abs(x - 4.3f) < 1.38f else true
        }
        MissionId.NAVAL_BLOCKADE -> mission.terrainHeight(x, z) < 0.08f
        MissionId.DESERT_STORM -> true
    }

    private fun evaluateOutcome() {
        if (phase != BattlePhase.ACTIVE) return
        val alliesLeft = units.count { it.faction == UnitFaction.ALLY && it.isAlive }
        val enemiesLeft = units.count { it.faction == UnitFaction.ENEMY && it.isAlive }
        when {
            enemiesLeft == 0 -> {
                phase = BattlePhase.VICTORY
                onVictoryCallback?.invoke(mission, elapsedSec)
            }
            alliesLeft == 0 -> {
                phase = BattlePhase.DEFEAT
            }
        }
    }

    fun buildSnapshot(viewProj: FloatArray): BattleSnapshot {
        val allies = units.filter { it.faction == UnitFaction.ALLY }
        val enemies = units.filter { it.faction == UnitFaction.ENEMY }
        val livingAllies = allies.filter { it.isAlive }
        val overlays = ArrayList<ScreenUnitOverlay>(units.size)
        for (u in units) {
            if (!u.isAlive) continue
            val proj = Math3D.projectToNormalized(Vec3(u.x, u.y + 1.35f, u.z), viewProj) ?: continue
            overlays.add(
                ScreenUnitOverlay(
                    id = u.id,
                    callsign = u.callsign,
                    faction = u.faction,
                    hpFraction = u.hpFraction,
                    selected = u.faction == UnitFaction.ALLY && u.id in selectedIds,
                    normX = proj.first,
                    normY = proj.second
                )
            )
        }
        val roster = allies.map {
            BattleUnitHudItem(
                id = it.id,
                callsign = it.callsign,
                roleAr = it.archetype.shortNameAr,
                hpFraction = it.hpFraction,
                alive = it.isAlive,
                selected = it.id in selectedIds && it.isAlive
            )
        }
        return BattleSnapshot(
            mission = mission,
            phase = phase,
            paused = paused,
            speedMultiplier = speedMultiplier,
            elapsedSec = elapsedSec,
            alliesAlive = livingAllies.size,
            alliesTotal = allies.size,
            enemiesAlive = enemies.count { it.isAlive },
            enemiesTotal = enemies.size,
            barrageCooldownSec = barrageCooldown,
            barrageTargeting = barrageTargeting,
            allSelected = livingAllies.isNotEmpty() && livingAllies.all { it.id in selectedIds },
            allyRoster = roster,
            screenOverlays = overlays
        )
    }

    private fun hypot(a: Float, b: Float): Float = sqrt(a * a + b * b)

    companion object {
        const val BARRAGE_COOLDOWN_SEC = 10f
    }
}
