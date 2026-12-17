package com.example.engine.math

import android.opengl.Matrix
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
}

object Math3D {
    fun clamp(v: Float, minV: Float, maxV: Float): Float = v.coerceIn(minV, maxV)
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun hash2(ix: Int, iz: Int): Float {
        var n = ix * 374761393 + iz * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0x7fffffff) / 2147483647.0f
    }

    fun valueNoise2D(x: Float, z: Float): Float {
        val ix = floor(x).toInt()
        val iz = floor(z).toInt()
        val fx = x - ix
        val fz = z - iz
        val ux = fx * fx * (3f - 2f * fx)
        val uz = fz * fz * (3f - 2f * fz)
        val a = hash2(ix, iz)
        val b = hash2(ix + 1, iz)
        val c = hash2(ix, iz + 1)
        val d = hash2(ix + 1, iz + 1)
        return lerp(lerp(a, b, ux), lerp(c, d, ux), uz)
    }

    fun fbm2D(x: Float, z: Float, octaves: Int = 4): Float {
        var value = 0f
        var amp = 0.5f
        var freq = 1f
        for (i in 0 until octaves) {
            value += amp * (valueNoise2D(x * freq, z * freq) * 2f - 1f)
            freq *= 2.04f
            amp *= 0.5f
        }
        return value
    }

    fun planetElevation(nx: Float, ny: Float, nz: Float): Float {
        val n1 = fbm2D(nx * 2.1f + nz * 0.7f, ny * 2.1f - nz * 1.4f, 4)
        val n2 = fbm2D(nz * 3.8f - nx * 1.3f, ny * 3.4f + nx * 1.9f, 3) * 0.38f
        val polar = smoothstep(0.76f, 0.96f, kotlin.math.abs(ny)) * 0.22f
        return n1 + n2 + polar - 0.04f
    }

    fun previewTerrainHeight(x: Float, z: Float): Float {
        val r = sqrt(x * x + z * z)
        val ridge = fbm2D(x * 0.14f + 3.2f, z * 0.14f - 1.7f, 4) * 3.1f
        val riverChannel = kotlin.math.exp(-((z - sin(x * 0.24f) * 2.6f) * (z - sin(x * 0.24f) * 2.6f)) / 5.5f)
        val edgeLift = smoothstep(6.5f, 13.5f, r) * 1.6f
        return ridge + edgeLift - riverChannel * 2.5f + 0.35f
    }

    fun provingGroundHeight(x: Float, z: Float): Float {
        return sin(x * 0.22f) * cos(z * 0.22f) * 0.42f +
            fbm2D(x * 0.12f + 7f, z * 0.12f, 2) * 0.32f
    }

    /**
     * Unprojects screen pixel coordinates (origin top-left) onto horizontal plane y = planeY.
     */
    fun raycastHorizontalPlane(
        touchX: Float,
        touchY: Float,
        viewportW: Int,
        viewportH: Int,
        viewProjMatrix: FloatArray,
        planeY: Float = 0f
    ): Vec3? {
        if (viewportW <= 0 || viewportH <= 0) return null
        val invVP = FloatArray(16)
        if (!Matrix.invertM(invVP, 0, viewProjMatrix, 0)) return null

        val ndcX = (2f * touchX / viewportW) - 1f
        val ndcY = 1f - (2f * touchY / viewportH)

        val nearIn = floatArrayOf(ndcX, ndcY, -1f, 1f)
        val farIn = floatArrayOf(ndcX, ndcY, 1f, 1f)
        val nearOut = FloatArray(4)
        val farOut = FloatArray(4)

        Matrix.multiplyMV(nearOut, 0, invVP, 0, nearIn, 0)
        Matrix.multiplyMV(farOut, 0, invVP, 0, farIn, 0)
        if (kotlin.math.abs(nearOut[3]) < 1e-5f || kotlin.math.abs(farOut[3]) < 1e-5f) return null

        val origin = Vec3(nearOut[0] / nearOut[3], nearOut[1] / nearOut[3], nearOut[2] / nearOut[3])
        val target = Vec3(farOut[0] / farOut[3], farOut[1] / farOut[3], farOut[2] / farOut[3])
        val dir = target - origin
        if (kotlin.math.abs(dir.y) < 1e-5f) return null
        val t = (planeY - origin.y) / dir.y
        if (t < 0f) return null
        return origin + dir * t
    }

    /**
     * Projects a 3D world position to normalized [0..1] screen coords (top-left origin), or null if behind camera.
     */
    fun projectToNormalized(
        world: Vec3,
        viewProjMatrix: FloatArray
    ): Pair<Float, Float>? {
        val inp = floatArrayOf(world.x, world.y, world.z, 1f)
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, viewProjMatrix, 0, inp, 0)
        if (out[3] <= 0.05f) return null
        val nx = (out[0] / out[3]) * 0.5f + 0.5f
        val ny = 0.5f - (out[1] / out[3]) * 0.5f
        if (nx < -0.1f || nx > 1.1f || ny < -0.1f || ny > 1.1f) return null
        return nx to ny
    }

    fun normalizeAngleDeg(angle: Float): Float {
        var a = angle % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }
}
