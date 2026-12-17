package com.example.engine.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.engine.game.BattleSimulation
import com.example.engine.game.BattleSnapshot
import com.example.engine.game.BattleUnit
import com.example.engine.game.MissionId
import com.example.engine.game.UnitFaction
import com.example.engine.math.Math3D
import com.example.engine.math.Vec3
import com.example.engine.model.CameraMode
import com.example.engine.model.EngineSettings
import com.example.engine.model.LodLevel
import com.example.engine.model.PreviewSceneType
import com.example.engine.model.RenderStats
import com.example.engine.vfx.ParticleSystem
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class EngineRenderer(
    private val onGpuReady: (renderer: String, vendor: String, version: String) -> Unit,
    private val onStatsSample: (RenderStats) -> Unit,
    private val onBattleSnapshot: (BattleSnapshot) -> Unit,
    private val onMissionVictory: (MissionId, Float) -> Unit
) : GLSurfaceView.Renderer {

    private val lock = Any()
    private val particles = ParticleSystem(900)
    private val battle = BattleSimulation().apply {
        setOnVictoryListener { mission, sec -> onMissionVictory(mission, sec) }
    }

    private var settings = EngineSettings()
    private var battleMode = false
    private var activeMission = MissionId.RIVER_CROSSING

    // Orbit camera state
    private var camYawDeg = 34f
    private var camPitchDeg = 27f
    private var camDistance = 8.4f
    private var battleYawDeg = 0f
    private var battlePitchDeg = 47f
    private var battleDistance = 21.5f
    private var battleTargetX = 0f
    private var battleTargetZ = 1.0f

    // Reusable matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var viewportW = 1
    private var viewportH = 1
    private var simTime = 0f
    private var lastFrameNs = 0L
    private var vehicleDustTimer = 0f

    // Frame timing telemetry accumulators
    private var statsAccumNs = 0L
    private var statsFrames = 0
    private var frameTriangles = 0
    private var frameDrawCalls = 0
    private var battleEmitAccum = 0f
    private var smoothedFrameMs = 16.6f

    // Shaders & procedural GPU meshes (created on GL thread)
    private var pbrShader: PbrShaderProgram? = null
    private var flatShader: FlatColorShaderProgram? = null
    private var particleShader: ParticleShaderProgram? = null

    private var boxMesh: Mesh? = null
    private var cylinderMesh: Mesh? = null
    private var smoothSphereMesh: Mesh? = null
    private var cloudSphereMesh: Mesh? = null
    private var ringMesh: Mesh? = null
    private var vfxPadMesh: Mesh? = null
    private var provingGroundMesh: Mesh? = null
    private var waterPlaneMesh: Mesh? = null

    private var planetMeshes = HashMap<LodLevel, Mesh>()
    private var terrainMeshes = HashMap<LodLevel, Mesh>()
    private var missionTerrainMeshes = HashMap<MissionId, Mesh>()

    // Public thread-safe commands from UI thread
    fun updateSettings(newSettings: EngineSettings) = synchronized(lock) {
        val sceneChanged = newSettings.scene != settings.scene
        settings = newSettings
        if (sceneChanged && !battleMode) {
            particles.clear()
            resetPreviewCameraLocked(newSettings.scene)
        }
    }

    fun setBattleMode(enabled: Boolean, mission: MissionId? = null, restart: Boolean = false) = synchronized(lock) {
        val entering = enabled && (!battleMode || restart || (mission != null && mission != activeMission))
        battleMode = enabled
        if (mission != null) activeMission = mission
        if (entering) {
            battle.startMission(activeMission, particles)
            battleYawDeg = 0f
            battlePitchDeg = 46f
            battleDistance = 21.5f
            battleTargetX = 0f
            battleTargetZ = 0.8f
        } else if (!enabled) {
            particles.clear()
        }
    }

    fun onDrag(dx: Float, dy: Float) = synchronized(lock) {
        if (battleMode) {
            battleYawDeg = Math3D.normalizeAngleDeg(battleYawDeg - dx * 0.22f)
            battlePitchDeg = Math3D.clamp(battlePitchDeg + dy * 0.18f, 26f, 70f)
        } else {
            camYawDeg = Math3D.normalizeAngleDeg(camYawDeg - dx * 0.30f)
            camPitchDeg = Math3D.clamp(camPitchDeg + dy * 0.24f, 6f, 80f)
        }
    }

    fun onZoom(scaleFactor: Float) = synchronized(lock) {
        if (scaleFactor <= 0.01f) return
        if (battleMode) {
            battleDistance = Math3D.clamp(battleDistance / scaleFactor, 11f, 34f)
        } else {
            camDistance = Math3D.clamp(camDistance / scaleFactor, 3.8f, 28f)
        }
    }

    fun onTap(x: Float, y: Float) = synchronized(lock) {
        val hit = Math3D.raycastHorizontalPlane(x, y, viewportW, viewportH, viewProjMatrix, 0.25f) ?: return
        if (battleMode) {
            battle.handleGroundTap(hit, particles)
            onBattleSnapshot(battle.buildSnapshot(viewProjMatrix))
        } else if (settings.scene == PreviewSceneType.VFX) {
            particles.spawnExplosion(
                Math3D.clamp(hit.x, -6f, 6f),
                0.35f,
                Math3D.clamp(hit.z, -6f, 6f),
                scale = 1.4f
            )
        }
    }

    fun triggerExplosion() = synchronized(lock) {
        particles.spawnExplosion(0f, 0.65f, 0f, scale = 1.65f)
    }

    fun resetCamera() = synchronized(lock) {
        if (battleMode) {
            battleYawDeg = 0f
            battlePitchDeg = 46f
            battleDistance = 21.5f
            battleTargetX = 0f
            battleTargetZ = 0.8f
        } else {
            resetPreviewCameraLocked(settings.scene)
        }
    }

    fun selectAllAllies() = synchronized(lock) { battle.selectAllAllies() }
    fun selectSingleAlly(id: Int) = synchronized(lock) { battle.selectSingleAlly(id) }
    fun togglePause() = synchronized(lock) { battle.paused = !battle.paused }
    fun toggleSpeed() = synchronized(lock) { battle.speedMultiplier = if (battle.speedMultiplier > 1.2f) 1f else 2f }
    fun toggleBarrageTargeting() = synchronized(lock) {
        if (battle.barrageCooldown <= 0f) {
            battle.barrageTargeting = !battle.barrageTargeting
        }
    }

    private fun resetPreviewCameraLocked(scene: PreviewSceneType) {
        when (scene) {
            PreviewSceneType.PLANET -> { camYawDeg = 28f; camPitchDeg = 20f; camDistance = 7.4f }
            PreviewSceneType.TERRAIN -> { camYawDeg = 38f; camPitchDeg = 32f; camDistance = 16.5f }
            PreviewSceneType.MATERIALS -> { camYawDeg = 0f; camPitchDeg = 18f; camDistance = 10.6f }
            PreviewSceneType.VEHICLES -> { camYawDeg = 32f; camPitchDeg = 25f; camDistance = 12.2f }
            PreviewSceneType.VFX -> { camYawDeg = 24f; camPitchDeg = 22f; camDistance = 9.4f }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        val rendererName = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown GPU"
        val vendorName = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown Vendor"
        val glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: "OpenGL ES 2.0"
        onGpuReady(rendererName, vendorName, glVersion)

        pbrShader = PbrShaderProgram()
        flatShader = FlatColorShaderProgram()
        particleShader = ParticleShaderProgram()

        boxMesh = MeshBuilder.createBox(1f, 1f, 1f)
        cylinderMesh = MeshBuilder.createCylinder(0.5f, 1f, 14)
        smoothSphereMesh = MeshBuilder.createIcosphere(0.76f, 3, planetBiomes = false)
        cloudSphereMesh = MeshBuilder.createIcosphere(2.34f, 3, planetBiomes = false)
        ringMesh = MeshBuilder.createRing(0.76f, 0.96f, 32)
        vfxPadMesh = MeshBuilder.createCylinder(4.6f, 0.28f, 28)
        waterPlaneMesh = MeshBuilder.createHeightfield(
            worldSize = 24f,
            steps = 20,
            heightFn = { _, _ -> 0f },
            colorFn = { x, _, z, _ ->
                val wave = 0.04f * sin(x * 0.6f + z * 0.4f)
                Vec3(0.06f + wave, 0.34f + wave, 0.56f + wave)
            }
        )
        provingGroundMesh = MeshBuilder.createHeightfield(
            worldSize = 26f,
            steps = 36,
            heightFn = { x, z -> Math3D.provingGroundHeight(x, z) },
            colorFn = { x, y, z, slope ->
                val r = kotlin.math.sqrt(x * x + z * z)
                val onTrack = kotlin.math.abs(r - 5.8f) < 1.55f
                when {
                    onTrack -> Vec3(0.32f, 0.29f, 0.25f)
                    slope > 0.14f -> Vec3(0.45f, 0.41f, 0.35f)
                    else -> Vec3(0.56f + y * 0.08f, 0.49f + y * 0.06f, 0.37f)
                }
            }
        )

        planetMeshes.clear()
        terrainMeshes.clear()
        missionTerrainMeshes.clear()

        // Prebuild default medium LOD immediately for snappy startup
        getPlanetMesh(LodLevel.MEDIUM)
        getTerrainMesh(LodLevel.MEDIUM)
        lastFrameNs = System.nanoTime()
    }

    private fun getPlanetMesh(lod: LodLevel): Mesh = planetMeshes.getOrPut(lod) {
        MeshBuilder.createIcosphere(2.15f, lod.planetSubdiv, planetBiomes = true)
    }

    private fun getTerrainMesh(lod: LodLevel): Mesh = terrainMeshes.getOrPut(lod) {
        MeshBuilder.createHeightfield(
            worldSize = 22f,
            steps = lod.terrainSteps,
            heightFn = { x, z -> Math3D.previewTerrainHeight(x, z) },
            colorFn = { _, y, _, slope ->
                when {
                    y < -0.55f -> Vec3(0.24f, 0.26f, 0.23f)
                    y < -0.10f -> Vec3(0.68f, 0.61f, 0.44f)
                    slope > 0.34f -> Vec3(0.44f, 0.45f, 0.47f)
                    y < 1.35f -> Vec3(0.21f, 0.45f, 0.26f)
                    y < 2.35f -> Vec3(0.48f, 0.42f, 0.33f)
                    else -> Vec3(0.86f, 0.89f, 0.93f)
                }
            }
        )
    }

    private fun getMissionTerrainMesh(mission: MissionId): Mesh = missionTerrainMeshes.getOrPut(mission) {
        MeshBuilder.createHeightfield(
            worldSize = 24f,
            steps = 40,
            heightFn = { x, z -> mission.terrainHeight(x, z) },
            colorFn = { x, y, z, slope ->
                when (mission) {
                    MissionId.RIVER_CROSSING -> when {
                        y < -0.22f -> Vec3(0.16f, 0.24f, 0.26f)
                        y < 0.08f -> Vec3(0.58f, 0.53f, 0.39f)
                        kotlin.math.abs(z) < 3.4f && (kotlin.math.abs(x + 4.3f) < 1.25f || kotlin.math.abs(x - 4.3f) < 1.25f) ->
                            Vec3(0.48f, 0.51f, 0.54f)
                        slope > 0.28f -> Vec3(0.39f, 0.38f, 0.34f)
                        else -> Vec3(0.24f, 0.39f, 0.23f)
                    }
                    MissionId.NAVAL_BLOCKADE -> when {
                        y < 0.05f -> Vec3(0.05f, 0.16f, 0.28f)
                        y < 0.26f -> Vec3(0.68f, 0.62f, 0.46f)
                        slope > 0.32f -> Vec3(0.36f, 0.39f, 0.42f)
                        else -> Vec3(0.22f, 0.41f, 0.28f)
                    }
                    MissionId.DESERT_STORM -> when {
                        slope > 0.24f -> Vec3(0.62f, 0.48f, 0.31f)
                        y > 0.95f -> Vec3(0.72f, 0.59f, 0.39f)
                        else -> Vec3(0.79f, 0.66f, 0.44f)
                    }
                }
            }
        )
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportW, viewportH)
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 46f, aspect, 0.3f, 120f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val rawDtNs = if (lastFrameNs == 0L) 16_666_667L else (now - lastFrameNs).coerceIn(1_000_000L, 100_000_000L)
        lastFrameNs = now
        val dt = rawDtNs / 1_000_000_000f
        simTime += dt

        frameTriangles = 0
        frameDrawCalls = 0

        val curSettings: EngineSettings
        val inBattle: Boolean
        val curMission: MissionId
        synchronized(lock) {
            curSettings = settings
            inBattle = battleMode
            curMission = activeMission
            if (!inBattle && curSettings.autoOrbit && curSettings.cameraMode == CameraMode.ORBIT) {
                camYawDeg = Math3D.normalizeAngleDeg(camYawDeg + dt * 11f)
            }
        }

        val bg = when {
            inBattle && curMission == MissionId.DESERT_STORM -> floatArrayOf(0.11f, 0.09f, 0.07f)
            inBattle && curMission == MissionId.NAVAL_BLOCKADE -> floatArrayOf(0.04f, 0.09f, 0.14f)
            inBattle -> floatArrayOf(0.06f, 0.10f, 0.12f)
            curSettings.scene == PreviewSceneType.PLANET -> floatArrayOf(0.03f, 0.05f, 0.08f)
            else -> floatArrayOf(0.05f, 0.08f, 0.11f)
        }
        GLES20.glClearColor(bg[0], bg[1], bg[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val sunRad = Math.toRadians(curSettings.sunAngleDeg.toDouble()).toFloat()
        val lightDir = Vec3(cos(sunRad) * 0.82f, 0.62f + sin(sunRad * 0.5f) * 0.25f, sin(sunRad) * 0.82f).normalized()

        synchronized(lock) {
            if (inBattle) {
                renderBattleScene(dt, curMission, lightDir, bg)
            } else {
                renderPreviewScene(dt, curSettings, lightDir, bg)
            }
        }

        // Report real smoothed FPS and frame time ~4 times/sec
        val instantMs = rawDtNs / 1_000_000f
        smoothedFrameMs = smoothedFrameMs * 0.82f + instantMs * 0.18f
        statsAccumNs += rawDtNs
        statsFrames++
        if (statsAccumNs >= 250_000_000L) {
            val fps = (statsFrames * 1_000_000_000f) / statsAccumNs.toFloat()
            onStatsSample(
                RenderStats(
                    fps = fps,
                    frameTimeMs = smoothedFrameMs,
                    triangleCount = frameTriangles,
                    drawCalls = frameDrawCalls,
                    activeParticles = particles.activeCount
                )
            )
            statsAccumNs = 0L
            statsFrames = 0
        }
    }

    private fun setupOrbitCamera(target: Vec3, yawDeg: Float, pitchDeg: Float, dist: Float): Vec3 {
        val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitch = Math.toRadians(pitchDeg.toDouble()).toFloat()
        val cx = target.x + sin(yaw) * cos(pitch) * dist
        val cy = target.y + sin(pitch) * dist
        val cz = target.z + cos(yaw) * cos(pitch) * dist
        Matrix.setLookAtM(viewMatrix, 0, cx, cy, cz, target.x, target.y, target.z, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
        return Vec3(cx, cy, cz)
    }

    private fun bindPbrFrame(camPos: Vec3, lightDir: Vec3, fogColor: FloatArray, fogDensity: Float) {
        val s = pbrShader ?: return
        GLES20.glUseProgram(s.programId)
        GLES20.glUniform3f(s.uCameraPos, camPos.x, camPos.y, camPos.z)
        GLES20.glUniform3f(s.uLightDir, lightDir.x, lightDir.y, lightDir.z)
        GLES20.glUniform3f(s.uFogColor, fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(s.uFogDensity, fogDensity)
    }

    private fun drawMesh(
        mesh: Mesh,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
        metallic: Float = 0.15f,
        roughness: Float = 0.65f,
        emissive: Float = 0f,
        fresnelColor: Vec3 = Vec3(0f, 0f, 0f),
        fresnelStrength: Float = 0f,
        wireframeOverlay: Boolean = false
    ) {
        val s = pbrShader ?: return
        Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, modelMatrix, 0)
        GLES20.glUseProgram(s.programId)
        GLES20.glUniformMatrix4fv(s.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(s.uModel, 1, false, modelMatrix, 0)
        GLES20.glUniform4f(s.uTint, r, g, b, a)
        GLES20.glUniform1f(s.uMetallic, metallic)
        GLES20.glUniform1f(s.uRoughness, roughness)
        GLES20.glUniform1f(s.uEmissive, emissive)
        GLES20.glUniform3f(s.uFresnelColor, fresnelColor.x, fresnelColor.y, fresnelColor.z)
        GLES20.glUniform1f(s.uFresnelStrength, fresnelStrength)
        mesh.drawLit()
        frameTriangles += mesh.triangleCount
        frameDrawCalls++

        if (wireframeOverlay) {
            val fs = flatShader ?: return
            GLES20.glUseProgram(fs.programId)
            GLES20.glUniformMatrix4fv(fs.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(fs.uColor, 0.06f, 0.85f, 0.96f, 0.72f)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            mesh.drawWireframe()
            GLES20.glDisable(GLES20.GL_BLEND)
            frameDrawCalls++
        }
    }

    private fun renderPreviewScene(dt: Float, s: EngineSettings, lightDir: Vec3, bg: FloatArray) {
        when (s.scene) {
            PreviewSceneType.PLANET -> {
                val camPos = setupOrbitCamera(Vec3(0f, 0f, 0f), camYawDeg, camPitchDeg, camDistance)
                bindPbrFrame(camPos, lightDir, bg, 0.012f)

                val planet = getPlanetMesh(s.lodLevel)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                Matrix.rotateM(modelMatrix, 0, simTime * 9.5f, 0f, 1f, 0f)
                drawMesh(
                    planet,
                    metallic = 0.08f,
                    roughness = 0.56f,
                    fresnelColor = Vec3(0.18f, 0.72f, 1.0f),
                    fresnelStrength = 0.88f,
                    wireframeOverlay = s.wireframe
                )

                // Translucent atmospheric cloud shell
                cloudSphereMesh?.let { clouds ->
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                    GLES20.glDepthMask(false)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.rotateM(modelMatrix, 0, -simTime * 5.2f, 0f, 1f, 0f)
                    drawMesh(
                        clouds,
                        r = 0.65f, g = 0.88f, b = 1.0f, a = 0.14f,
                        metallic = 0f, roughness = 0.9f,
                        fresnelColor = Vec3(0.22f, 0.82f, 1.0f),
                        fresnelStrength = 1.45f
                    )
                    GLES20.glDepthMask(true)
                    GLES20.glDisable(GLES20.GL_BLEND)
                }

                // Orbital ring & satellite probe
                ringMesh?.let { ring ->
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.rotateM(modelMatrix, 0, 22f, 1f, 0f, 0.4f)
                    Matrix.scaleM(modelMatrix, 0, 3.6f, 1f, 3.6f)
                    GLES20.glDisable(GLES20.GL_CULL_FACE)
                    drawMesh(ring, r = 0.96f, g = 0.66f, b = 0.14f, a = 0.75f, emissive = 0.55f)
                    GLES20.glEnable(GLES20.GL_CULL_FACE)
                }
                boxMesh?.let { box ->
                    val orbitAngle = simTime * 0.9f
                    val sx = cos(orbitAngle) * 3.1f
                    val sz = sin(orbitAngle) * 3.1f
                    val sy = sin(orbitAngle) * 0.95f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, sx, sy, sz)
                    Matrix.rotateM(modelMatrix, 0, -Math.toDegrees(orbitAngle.toDouble()).toFloat(), 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.24f, 0.18f, 0.24f)
                    drawMesh(box, r = 0.96f, g = 0.72f, b = 0.18f, metallic = 0.85f, roughness = 0.22f, emissive = 0.3f)
                    // Solar wings
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, sx, sy, sz)
                    Matrix.rotateM(modelMatrix, 0, -Math.toDegrees(orbitAngle.toDouble()).toFloat(), 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.88f, 0.03f, 0.22f)
                    drawMesh(box, r = 0.10f, g = 0.72f, b = 0.90f, metallic = 0.7f, roughness = 0.2f, emissive = 0.22f)
                }
            }

            PreviewSceneType.TERRAIN -> {
                val camPos = setupOrbitCamera(Vec3(0f, 0.2f, 0f), camYawDeg, camPitchDeg, camDistance)
                bindPbrFrame(camPos, lightDir, bg, 0.022f)
                val terrain = getTerrainMesh(s.lodLevel)
                Matrix.setIdentityM(modelMatrix, 0)
                drawMesh(terrain, metallic = 0.05f, roughness = 0.82f, wireframeOverlay = s.wireframe)

                waterPlaneMesh?.let { water ->
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, 0f, -0.32f + sin(simTime * 1.8f) * 0.04f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.91f, 1f, 0.91f)
                    drawMesh(
                        water,
                        r = 0.16f, g = 0.62f, b = 0.86f, a = 0.76f,
                        metallic = 0.35f, roughness = 0.16f,
                        fresnelColor = Vec3(0.45f, 0.88f, 1f), fresnelStrength = 0.65f
                    )
                    GLES20.glDisable(GLES20.GL_BLEND)
                }
            }

            PreviewSceneType.MATERIALS -> {
                val camPos = setupOrbitCamera(Vec3(0f, 0.2f, 0f), camYawDeg, camPitchDeg, camDistance)
                bindPbrFrame(camPos, lightDir, bg, 0.02f)
                val sphere = smoothSphereMesh ?: return
                val box = boxMesh ?: return
                // Subtle pedestal
                vfxPadMesh?.let { pad ->
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, 0f, -1.65f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 1.35f, 0.9f, 0.95f)
                    drawMesh(pad, r = 0.16f, g = 0.21f, b = 0.27f, metallic = 0.35f, roughness = 0.62f)
                }
                // Hero interactive PBR sphere driven by user metallic/roughness sliders
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, 1.35f, 0f)
                Matrix.scaleM(modelMatrix, 0, 1.35f, 1.35f, 1.35f)
                drawMesh(
                    sphere,
                    r = 0.96f, g = 0.70f, b = 0.18f,
                    metallic = s.materialMetallic,
                    roughness = s.materialRoughness,
                    wireframeOverlay = s.wireframe
                )
                // Row of 5 calibration spheres across roughness spectrum
                for (i in 0..4) {
                    val x = (i - 2) * 1.95f
                    val rough = 0.12f + i * 0.21f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, x, -0.55f, 0.95f)
                    drawMesh(sphere, r = 0.18f, g = 0.78f, b = 0.92f, metallic = 0.88f, roughness = rough, wireframeOverlay = s.wireframe)

                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, x, -0.55f, -1.2f)
                    Matrix.rotateM(modelMatrix, 0, simTime * 22f + i * 25f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 1.05f, 1.05f, 1.05f)
                    drawMesh(box, r = 0.88f, g = 0.32f, b = 0.24f, metallic = i * 0.24f, roughness = 0.32f, wireframeOverlay = s.wireframe)
                }
            }

            PreviewSceneType.VEHICLES -> {
                val trackRadius = 5.8f
                val tAngle = simTime * 0.42f
                val tx = cos(tAngle) * trackRadius
                val tz = sin(tAngle) * trackRadius
                val ty = Math3D.provingGroundHeight(tx, tz)
                val tYaw = Math.toDegrees(kotlin.math.atan2((-sin(tAngle)).toDouble(), cos(tAngle).toDouble())).toFloat()

                val apcAngle = tAngle + PI.toFloat() * 0.82f
                val ax = cos(apcAngle) * (trackRadius - 0.55f)
                val az = sin(apcAngle) * (trackRadius - 0.55f)
                val ay = Math3D.provingGroundHeight(ax, az)
                val aYaw = Math.toDegrees(kotlin.math.atan2((-sin(apcAngle)).toDouble(), cos(apcAngle).toDouble())).toFloat()

                val camPos = if (s.cameraMode == CameraMode.FOLLOW_VEHICLE) {
                    val backRad = Math.toRadians(tYaw.toDouble()).toFloat()
                    val cx = tx - sin(backRad) * 5.6f
                    val cz = tz - cos(backRad) * 5.6f
                    val cy = ty + 2.85f
                    Matrix.setLookAtM(viewMatrix, 0, cx, cy, cz, tx, ty + 0.65f, tz, 0f, 1f, 0f)
                    Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
                    Vec3(cx, cy, cz)
                } else {
                    setupOrbitCamera(Vec3(0f, 0.3f, 0f), camYawDeg, camPitchDeg, camDistance)
                }

                bindPbrFrame(camPos, lightDir, bg, 0.02f)
                provingGroundMesh?.let { ground ->
                    Matrix.setIdentityM(modelMatrix, 0)
                    drawMesh(ground, metallic = 0.04f, roughness = 0.88f, wireframeOverlay = s.wireframe)
                }

                // Heavy tracked tank
                drawGroundVehicle(
                    x = tx, y = ty, z = tz,
                    bodyYawDeg = tYaw,
                    turretYawDeg = tYaw + sin(simTime * 1.1f) * 38f,
                    wheelSpinDeg = simTime * 240f,
                    scale = 1.25f,
                    isWheeled = false,
                    bodyColor = Vec3(0.24f, 0.44f, 0.34f),
                    accentColor = Vec3(0.96f, 0.66f, 0.14f),
                    wireframe = s.wireframe
                )

                // 6-wheeled armored scout APC
                drawGroundVehicle(
                    x = ax, y = ay, z = az,
                    bodyYawDeg = aYaw,
                    turretYawDeg = aYaw - sin(simTime * 1.4f) * 44f,
                    wheelSpinDeg = simTime * 320f,
                    scale = 1.05f,
                    isWheeled = true,
                    bodyColor = Vec3(0.22f, 0.42f, 0.54f),
                    accentColor = Vec3(0.06f, 0.82f, 0.94f),
                    wireframe = s.wireframe
                )

                vehicleDustTimer += dt
                if (vehicleDustTimer > 0.07f) {
                    vehicleDustTimer = 0f
                    val r1 = Math.toRadians(tYaw.toDouble()).toFloat()
                    particles.spawnDust(tx - sin(r1) * 1.15f, ty, tz - cos(r1) * 1.15f, 0.85f)
                    val r2 = Math.toRadians(aYaw.toDouble()).toFloat()
                    particles.spawnDust(ax - sin(r2) * 0.95f, ay, az - cos(r2) * 0.95f, 0.7f)
                }
                particles.update(dt)
                particleShader?.let { ps ->
                    particles.draw(ps, viewProjMatrix, viewportH)
                    frameDrawCalls++
                }
            }

            PreviewSceneType.VFX -> {
                val camPos = setupOrbitCamera(Vec3(0f, 1.5f, 0f), camYawDeg, camPitchDeg, camDistance)
                bindPbrFrame(camPos, lightDir, bg, 0.025f)
                vfxPadMesh?.let { pad ->
                    Matrix.setIdentityM(modelMatrix, 0)
                    drawMesh(pad, r = 0.16f, g = 0.20f, b = 0.26f, metallic = 0.42f, roughness = 0.58f, wireframeOverlay = s.wireframe)
                }
                ringMesh?.let { ring ->
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, 0f, 0.17f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 1.35f, 1f, 1.35f)
                    GLES20.glDisable(GLES20.GL_CULL_FACE)
                    drawMesh(ring, r = 0.98f, g = 0.55f, b = 0.12f, emissive = 0.9f)
                    GLES20.glEnable(GLES20.GL_CULL_FACE)
                }
                particles.spawnCampfireStage(dt, s.particleBudget)
                particles.update(dt)
                particleShader?.let { ps ->
                    particles.draw(ps, viewProjMatrix, viewportH)
                    frameDrawCalls++
                }
            }
        }
    }

    private fun renderBattleScene(dt: Float, mission: MissionId, lightDir: Vec3, bg: FloatArray) {
        battle.update(dt, particles)
        particles.update(dt)

        val camPos = setupOrbitCamera(
            Vec3(battleTargetX, 0.2f, battleTargetZ),
            battleYawDeg,
            battlePitchDeg,
            battleDistance
        )
        bindPbrFrame(camPos, lightDir, bg, 0.014f)

        val terrain = getMissionTerrainMesh(mission)
        Matrix.setIdentityM(modelMatrix, 0)
        drawMesh(terrain, metallic = 0.04f, roughness = 0.86f)

        // Mission water surfaces & bridges
        if (mission == MissionId.RIVER_CROSSING || mission == MissionId.NAVAL_BLOCKADE) {
            waterPlaneMesh?.let { water ->
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                Matrix.setIdentityM(modelMatrix, 0)
                val waterY = if (mission == MissionId.NAVAL_BLOCKADE) 0.0f else -0.16f
                Matrix.translateM(modelMatrix, 0, 0f, waterY + sin(simTime * 2.1f) * 0.025f, 0f)
                drawMesh(
                    water,
                    r = if (mission == MissionId.NAVAL_BLOCKADE) 0.08f else 0.14f,
                    g = if (mission == MissionId.NAVAL_BLOCKADE) 0.44f else 0.58f,
                    b = if (mission == MissionId.NAVAL_BLOCKADE) 0.68f else 0.82f,
                    a = 0.82f,
                    metallic = 0.32f,
                    roughness = 0.18f,
                    fresnelColor = Vec3(0.4f, 0.85f, 1f),
                    fresnelStrength = 0.55f
                )
                GLES20.glDisable(GLES20.GL_BLEND)
            }
        }
        if (mission == MissionId.RIVER_CROSSING) {
            boxMesh?.let { box ->
                for (bx in listOf(-4.3f, 4.3f)) {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, bx, 0.28f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 2.3f, 0.22f, 5.8f)
                    drawMesh(box, r = 0.50f, g = 0.54f, b = 0.58f, metallic = 0.25f, roughness = 0.72f)
                    // Bridge side guardrails
                    for (side in listOf(-1.05f, 1.05f)) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, bx + side, 0.48f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 0.12f, 0.22f, 5.8f)
                        drawMesh(box, r = 0.88f, g = 0.64f, b = 0.18f, metallic = 0.6f, roughness = 0.35f)
                    }
                }
            }
        }

        // Draw units & selection rings
        for (u in battle.units) {
            if (!u.isAlive) continue
            drawBattleUnit(u)
        }

        // Draw order & barrage rings
        ringMesh?.let { ring ->
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (m in battle.markers) {
                val t = m.age / m.maxAge
                val scale = if (m.isBarrage) 1.2f + t * 3.4f else 0.55f + t * 1.15f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, m.x, m.y, m.z)
                Matrix.scaleM(modelMatrix, 0, scale, 1f, scale)
                if (m.isBarrage) {
                    drawMesh(ring, r = 0.96f, g = 0.24f, b = 0.18f, a = 1f - t, emissive = 1.0f)
                } else {
                    drawMesh(ring, r = 0.98f, g = 0.72f, b = 0.15f, a = 1f - t, emissive = 0.95f)
                }
            }
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
        }

        // Draw bright glowing tracer shells
        smoothSphereMesh?.let { sphere ->
            for (p in battle.projectiles) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
                Matrix.scaleM(modelMatrix, 0, 0.18f, 0.18f, 0.18f)
                if (p.faction == UnitFaction.ALLY) {
                    drawMesh(sphere, r = 0.35f, g = 0.95f, b = 1f, emissive = 1.6f)
                } else {
                    drawMesh(sphere, r = 1f, g = 0.42f, b = 0.22f, emissive = 1.6f)
                }
            }
        }

        // Particles on top
        particleShader?.let { ps ->
            particles.draw(ps, viewProjMatrix, viewportH)
            frameDrawCalls++
        }

        battleEmitAccum += dt
        if (battleEmitAccum >= 0.05f) {
            battleEmitAccum = 0f
            onBattleSnapshot(battle.buildSnapshot(viewProjMatrix))
        }
    }

    private fun drawBattleUnit(u: BattleUnit) {
        val isAlly = u.faction == UnitFaction.ALLY
        val selected = isAlly && u.id in battle.selectedIds
        val bodyColor = if (isAlly) Vec3(0.16f, 0.56f, 0.68f) else Vec3(0.68f, 0.22f, 0.20f)
        val accentColor = if (isAlly) Vec3(0.96f, 0.72f, 0.18f) else Vec3(0.98f, 0.36f, 0.26f)

        if (u.archetype.isShip) {
            drawNavalUnit(u.x, u.y, u.z, u.bodyYawDeg, u.turretYawDeg, u.archetype.scale, bodyColor, accentColor)
        } else {
            drawGroundVehicle(
                u.x, u.y, u.z, u.bodyYawDeg, u.turretYawDeg, u.wheelSpin,
                u.archetype.scale * 0.76f, u.archetype.isWheeled, bodyColor, accentColor, false
            )
        }

        ringMesh?.let { ring ->
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, u.x, u.y + 0.07f, u.z)
            val rad = u.archetype.scale * if (selected) 1.05f else 0.78f
            Matrix.scaleM(modelMatrix, 0, rad, 1f, rad)
            when {
                selected -> drawMesh(ring, r = 0.98f, g = 0.74f, b = 0.14f, emissive = 1.1f)
                isAlly -> drawMesh(ring, r = 0.08f, g = 0.78f, b = 0.90f, a = 0.65f, emissive = 0.45f)
                else -> drawMesh(ring, r = 0.92f, g = 0.24f, b = 0.22f, a = 0.65f, emissive = 0.45f)
            }
            GLES20.glEnable(GLES20.GL_CULL_FACE)
        }
    }

    private fun drawGroundVehicle(
        x: Float, y: Float, z: Float,
        bodyYawDeg: Float, turretYawDeg: Float, wheelSpinDeg: Float,
        scale: Float, isWheeled: Boolean,
        bodyColor: Vec3, accentColor: Vec3, wireframe: Boolean
    ) {
        val box = boxMesh ?: return
        val cyl = cylinderMesh ?: return

        // Hull
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.36f * scale, z)
        Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 1.18f * scale, 0.42f * scale, 1.88f * scale)
        drawMesh(box, bodyColor.x, bodyColor.y, bodyColor.z, metallic = 0.45f, roughness = 0.42f, wireframeOverlay = wireframe)

        // Tracks or 6 rotating wheels
        if (isWheeled) {
            for (side in listOf(-0.62f, 0.62f)) {
                for (zOff in listOf(-0.62f, 0f, 0.62f)) {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, x, y + 0.22f * scale, z)
                    Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
                    Matrix.translateM(modelMatrix, 0, side * scale, 0f, zOff * scale)
                    Matrix.rotateM(modelMatrix, 0, wheelSpinDeg, 1f, 0f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
                    Matrix.scaleM(modelMatrix, 0, 0.42f * scale, 0.20f * scale, 0.42f * scale)
                    drawMesh(cyl, 0.14f, 0.16f, 0.19f, metallic = 0.15f, roughness = 0.85f)
                }
            }
        } else {
            for (side in listOf(-0.60f, 0.60f)) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, x, y + 0.22f * scale, z)
                Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, side * scale, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.28f * scale, 0.36f * scale, 1.98f * scale)
                drawMesh(box, 0.15f, 0.17f, 0.20f, metallic = 0.35f, roughness = 0.76f)
            }
        }

        // Turret head
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.68f * scale, z)
        Matrix.rotateM(modelMatrix, 0, turretYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.76f * scale, 0.30f * scale, 0.92f * scale)
        drawMesh(box, accentColor.x, accentColor.y, accentColor.z, metallic = 0.62f, roughness = 0.34f, wireframeOverlay = wireframe)

        // Cannon barrel
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.70f * scale, z)
        Matrix.rotateM(modelMatrix, 0, turretYawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.88f * scale)
        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.14f * scale, 1.15f * scale, 0.14f * scale)
        drawMesh(cyl, 0.22f, 0.26f, 0.30f, metallic = 0.8f, roughness = 0.26f)
    }

    private fun drawNavalUnit(
        x: Float, y: Float, z: Float,
        bodyYawDeg: Float, turretYawDeg: Float, scale: Float,
        bodyColor: Vec3, accentColor: Vec3
    ) {
        val box = boxMesh ?: return
        val cyl = cylinderMesh ?: return

        // Deck hull
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.18f * scale, z)
        Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.72f * scale, 0.30f * scale, 2.05f * scale)
        drawMesh(box, bodyColor.x, bodyColor.y, bodyColor.z, metallic = 0.55f, roughness = 0.36f)

        // Superstructure bridge
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.48f * scale, z)
        Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, -0.18f * scale)
        Matrix.scaleM(modelMatrix, 0, 0.48f * scale, 0.42f * scale, 0.74f * scale)
        drawMesh(box, 0.78f, 0.84f, 0.90f, metallic = 0.38f, roughness = 0.46f)

        // Forward naval turret
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.42f * scale, z)
        Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.52f * scale)
        Matrix.rotateM(modelMatrix, 0, turretYawDeg - bodyYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.36f * scale, 0.22f * scale, 0.42f * scale)
        drawMesh(box, accentColor.x, accentColor.y, accentColor.z, metallic = 0.65f, roughness = 0.30f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y + 0.44f * scale, z)
        Matrix.rotateM(modelMatrix, 0, bodyYawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.52f * scale)
        Matrix.rotateM(modelMatrix, 0, turretYawDeg - bodyYawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.48f * scale)
        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.10f * scale, 0.78f * scale, 0.10f * scale)
        drawMesh(cyl, 0.24f, 0.28f, 0.34f, metallic = 0.82f, roughness = 0.24f)
    }
}
