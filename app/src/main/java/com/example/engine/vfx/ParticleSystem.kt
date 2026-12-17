package com.example.engine.vfx

import android.opengl.GLES20
import com.example.engine.gl.ParticleShaderProgram
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-allocation-per-frame particle pool supporting fire, smoke, dust, sparks, and explosion bursts.
 */
class ParticleSystem(private val capacity: Int = 900) {
    private val active = BooleanArray(capacity)
    private val px = FloatArray(capacity)
    private val py = FloatArray(capacity)
    private val pz = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    private val vz = FloatArray(capacity)
    private val gravity = FloatArray(capacity)
    private val age = FloatArray(capacity)
    private val maxAge = FloatArray(capacity)
    private val r0 = FloatArray(capacity); private val g0 = FloatArray(capacity); private val b0 = FloatArray(capacity)
    private val r1 = FloatArray(capacity); private val g1 = FloatArray(capacity); private val b1 = FloatArray(capacity)
    private val baseAlpha = FloatArray(capacity)
    private val size0 = FloatArray(capacity)
    private val size1 = FloatArray(capacity)

    private var cursor = 0
    private val interleaved = FloatArray(capacity * FLOATS_PER_PARTICLE)
    private val buffer: FloatBuffer = ByteBuffer.allocateDirect(capacity * FLOATS_PER_PARTICLE * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    var activeCount: Int = 0
        private set

    fun clear() {
        active.fill(false)
        activeCount = 0
    }

    fun emit(
        x: Float, y: Float, z: Float,
        velX: Float, velY: Float, velZ: Float,
        grav: Float,
        life: Float,
        sr: Float, sg: Float, sb: Float,
        er: Float, eg: Float, eb: Float,
        alpha: Float,
        startSize: Float,
        endSize: Float
    ) {
        val i = cursor
        cursor = (cursor + 1) % capacity
        active[i] = true
        px[i] = x; py[i] = y; pz[i] = z
        vx[i] = velX; vy[i] = velY; vz[i] = velZ
        gravity[i] = grav
        age[i] = 0f
        maxAge[i] = life.coerceAtLeast(0.08f)
        r0[i] = sr; g0[i] = sg; b0[i] = sb
        r1[i] = er; g1[i] = eg; b1[i] = eb
        baseAlpha[i] = alpha
        size0[i] = startSize
        size1[i] = endSize
    }

    fun spawnExplosion(x: Float, y: Float, z: Float, scale: Float = 1f) {
        val fireCount = (34 * scale).toInt().coerceAtMost(90)
        val sparkCount = (28 * scale).toInt().coerceAtMost(80)
        val smokeCount = (18 * scale).toInt().coerceAtMost(45)

        for (i in 0 until fireCount) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val el = Random.nextFloat() * 1.15f
            val spd = (1.1f + Random.nextFloat() * 3.1f) * scale
            emit(
                x, y + 0.25f, z,
                cos(a) * cos(el) * spd, sin(el) * spd * 1.25f, sin(a) * cos(el) * spd,
                -0.8f,
                0.35f + Random.nextFloat() * 0.45f,
                1.0f, 0.92f, 0.48f,
                0.96f, 0.24f, 0.04f,
                0.92f,
                0.65f * scale, 1.55f * scale
            )
        }
        for (i in 0 until sparkCount) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val el = 0.25f + Random.nextFloat() * 1.2f
            val spd = (3.4f + Random.nextFloat() * 4.8f) * scale
            emit(
                x, y + 0.3f, z,
                cos(a) * cos(el) * spd, sin(el) * spd, sin(a) * cos(el) * spd,
                -8.5f,
                0.45f + Random.nextFloat() * 0.65f,
                1.0f, 0.96f, 0.72f,
                1.0f, 0.46f, 0.08f,
                0.98f,
                0.26f * scale, 0.08f * scale
            )
        }
        for (i in 0 until smokeCount) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val spd = (0.4f + Random.nextFloat() * 1.5f) * scale
            emit(
                x + cos(a) * 0.3f, y + 0.45f, z + sin(a) * 0.3f,
                cos(a) * spd, (0.9f + Random.nextFloat() * 1.4f) * scale, sin(a) * spd,
                0.4f,
                1.1f + Random.nextFloat() * 0.95f,
                0.38f, 0.34f, 0.31f,
                0.14f, 0.16f, 0.20f,
                0.56f,
                0.95f * scale, 2.5f * scale
            )
        }
    }

    fun spawnDust(x: Float, y: Float, z: Float, intensity: Float = 1f) {
        emit(
            x + (Random.nextFloat() - 0.5f) * 0.5f,
            y + 0.14f,
            z + (Random.nextFloat() - 0.5f) * 0.5f,
            (Random.nextFloat() - 0.5f) * 0.75f,
            0.38f + Random.nextFloat() * 0.65f,
            (Random.nextFloat() - 0.5f) * 0.75f,
            0.15f,
            0.7f + Random.nextFloat() * 0.6f,
            0.76f, 0.64f, 0.46f,
            0.46f, 0.40f, 0.32f,
            0.38f * intensity,
            0.42f, 1.35f
        )
    }

    fun spawnWaterWake(x: Float, y: Float, z: Float) {
        emit(
            x + (Random.nextFloat() - 0.5f) * 0.35f,
            y + 0.08f,
            z + (Random.nextFloat() - 0.5f) * 0.35f,
            (Random.nextFloat() - 0.5f) * 0.45f,
            0.12f,
            (Random.nextFloat() - 0.5f) * 0.45f,
            0f,
            0.95f + Random.nextFloat() * 0.45f,
            0.74f, 0.95f, 1.0f,
            0.18f, 0.58f, 0.78f,
            0.45f,
            0.38f, 1.18f
        )
    }

    fun spawnCampfireStage(dt: Float, budget: Int) {
        val factor = (budget / 420f).coerceIn(0.35f, 2.0f)
        val fireToSpawn = (dt * 120f * factor).toInt().coerceAtLeast(1)
        repeat(fireToSpawn) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val rad = Random.nextFloat() * 0.95f
            emit(
                cos(a) * rad, 0.15f, sin(a) * rad,
                (Random.nextFloat() - 0.5f) * 0.65f,
                1.8f + Random.nextFloat() * 2.2f,
                (Random.nextFloat() - 0.5f) * 0.65f,
                0.7f,
                0.55f + Random.nextFloat() * 0.55f,
                1.0f, 0.90f, 0.40f,
                0.96f, 0.22f, 0.03f,
                0.82f,
                0.72f, 0.18f
            )
        }
        val smokeToSpawn = (dt * 38f * factor).toInt().coerceAtLeast(1)
        repeat(smokeToSpawn) {
            emit(
                (Random.nextFloat() - 0.5f) * 1.1f, 1.3f, (Random.nextFloat() - 0.5f) * 1.1f,
                0.45f + (Random.nextFloat() - 0.5f) * 0.6f,
                1.4f + Random.nextFloat() * 1.1f,
                (Random.nextFloat() - 0.5f) * 0.55f,
                0.2f,
                1.7f + Random.nextFloat() * 1.1f,
                0.42f, 0.40f, 0.44f,
                0.15f, 0.18f, 0.24f,
                0.36f,
                1.0f, 2.9f
            )
        }
        val sparkToSpawn = (dt * 42f * factor).toInt().coerceAtLeast(1)
        repeat(sparkToSpawn) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val spd = 1.6f + Random.nextFloat() * 2.8f
            emit(
                cos(a) * 0.45f, 0.35f, sin(a) * 0.45f,
                cos(a) * spd, 3.0f + Random.nextFloat() * 3.4f, sin(a) * spd,
                -4.6f,
                0.8f + Random.nextFloat() * 0.8f,
                1.0f, 0.96f, 0.68f,
                0.98f, 0.50f, 0.08f,
                0.95f,
                0.22f, 0.07f
            )
        }
        val dustToSpawn = (dt * 34f * factor).toInt().coerceAtLeast(1)
        repeat(dustToSpawn) {
            val a = Random.nextFloat() * (2f * PI.toFloat())
            val rad = 1.6f + Random.nextFloat() * 3.4f
            emit(
                cos(a) * rad, 0.2f, sin(a) * rad,
                -sin(a) * 1.1f, 0.35f + Random.nextFloat() * 0.5f, cos(a) * 1.1f,
                0.08f,
                1.4f + Random.nextFloat() * 0.9f,
                0.68f, 0.56f, 0.38f,
                0.28f, 0.26f, 0.24f,
                0.28f,
                0.58f, 1.45f
            )
        }
    }

    fun update(dt: Float) {
        var write = 0
        var count = 0
        for (i in 0 until capacity) {
            if (!active[i]) continue
            age[i] += dt
            if (age[i] >= maxAge[i]) {
                active[i] = false
                continue
            }
            vy[i] += gravity[i] * dt
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
            if (py[i] < 0.05f && vy[i] < 0f) {
                py[i] = 0.05f
                vy[i] *= -0.35f
            }

            val t = age[i] / maxAge[i]
            val fade = if (t < 0.15f) t / 0.15f else (1f - t) / 0.85f
            interleaved[write] = px[i]
            interleaved[write + 1] = py[i]
            interleaved[write + 2] = pz[i]
            interleaved[write + 3] = r0[i] + (r1[i] - r0[i]) * t
            interleaved[write + 4] = g0[i] + (g1[i] - g0[i]) * t
            interleaved[write + 5] = b0[i] + (b1[i] - b0[i]) * t
            interleaved[write + 6] = (baseAlpha[i] * fade).coerceIn(0f, 1f)
            interleaved[write + 7] = size0[i] + (size1[i] - size0[i]) * t
            write += FLOATS_PER_PARTICLE
            count++
        }
        activeCount = count
        if (count > 0) {
            buffer.clear()
            buffer.put(interleaved, 0, write)
            buffer.position(0)
        }
    }

    fun draw(shader: ParticleShaderProgram, viewProj: FloatArray, viewportHeight: Int) {
        if (activeCount <= 0) return
        GLES20.glUseProgram(shader.programId)
        GLES20.glUniformMatrix4fv(shader.uViewProj, 1, false, viewProj, 0)
        GLES20.glUniform1f(shader.uPointScale, viewportHeight * 0.42f)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)

        buffer.position(0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        buffer.position(7)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glVertexAttribPointer(2, 1, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, activeCount)

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    companion object {
        private const val FLOATS_PER_PARTICLE = 8
        private const val STRIDE_BYTES = FLOATS_PER_PARTICLE * 4
    }
}
