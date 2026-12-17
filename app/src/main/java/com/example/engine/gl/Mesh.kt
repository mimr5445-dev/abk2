package com.example.engine.gl

import android.opengl.GLES20
import com.example.engine.math.Math3D
import com.example.engine.math.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved geometry mesh holding position (3), normal (3), and vertex color (3) = 9 floats / vertex.
 */
class Mesh(
    vertices: FloatArray,
    triIndices: ShortArray,
    wireIndices: ShortArray
) {
    private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(vertices)
            position(0)
        }
    private val triBuffer: ShortBuffer = ByteBuffer.allocateDirect(triIndices.size * 2)
        .order(ByteOrder.nativeOrder()).asShortBuffer().apply {
            put(triIndices)
            position(0)
        }
    private val wireBuffer: ShortBuffer = ByteBuffer.allocateDirect(wireIndices.size * 2)
        .order(ByteOrder.nativeOrder()).asShortBuffer().apply {
            put(wireIndices)
            position(0)
        }

    val triangleCount: Int = triIndices.size / 3
    private val triIndexCount: Int = triIndices.size
    private val wireIndexCount: Int = wireIndices.size

    fun drawLit() {
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)

        vertexBuffer.position(3)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)

        vertexBuffer.position(6)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glVertexAttribPointer(2, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, triIndexCount, GLES20.GL_UNSIGNED_SHORT, triBuffer)
    }

    fun drawWireframe() {
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)
        GLES20.glDisableVertexAttribArray(1)
        GLES20.glDisableVertexAttribArray(2)
        GLES20.glDrawElements(GLES20.GL_LINES, wireIndexCount, GLES20.GL_UNSIGNED_SHORT, wireBuffer)
    }

    companion object {
        private const val STRIDE_BYTES = 9 * 4
    }
}

object MeshBuilder {

    private fun buildWireIndices(tris: List<Int>): ShortArray {
        val seen = HashSet<Long>(tris.size * 2)
        val out = ArrayList<Short>(tris.size * 2)
        fun addEdge(a: Int, b: Int) {
            val lo = minOf(a, b).toLong()
            val hi = maxOf(a, b).toLong()
            val key = (lo shl 16) or hi
            if (seen.add(key)) {
                out.add(a.toShort())
                out.add(b.toShort())
            }
        }
        var i = 0
        while (i + 2 < tris.size) {
            addEdge(tris[i], tris[i + 1])
            addEdge(tris[i + 1], tris[i + 2])
            addEdge(tris[i + 2], tris[i])
            i += 3
        }
        return out.toShortArray()
    }

    fun createBox(sx: Float = 1f, sy: Float = 1f, sz: Float = 1f, r: Float = 1f, g: Float = 1f, b: Float = 1f): Mesh {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val verts = ArrayList<Float>(24 * 9)
        val tris = ArrayList<Int>(36)

        fun face(n: Vec3, p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, shade: Float = 1f) {
            val base = verts.size / 9
            listOf(p0, p1, p2, p3).forEach { p ->
                verts.addAll(listOf(p.x, p.y, p.z, n.x, n.y, n.z, r * shade, g * shade, b * shade))
            }
            tris.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
        }

        face(Vec3(0f, 0f, 1f), Vec3(-hx, -hy, hz), Vec3(hx, -hy, hz), Vec3(hx, hy, hz), Vec3(-hx, hy, hz), 1.0f)
        face(Vec3(0f, 0f, -1f), Vec3(hx, -hy, -hz), Vec3(-hx, -hy, -hz), Vec3(-hx, hy, -hz), Vec3(hx, hy, -hz), 0.92f)
        face(Vec3(0f, 1f, 0f), Vec3(-hx, hy, hz), Vec3(hx, hy, hz), Vec3(hx, hy, -hz), Vec3(-hx, hy, -hz), 1.06f)
        face(Vec3(0f, -1f, 0f), Vec3(-hx, -hy, -hz), Vec3(hx, -hy, -hz), Vec3(hx, -hy, hz), Vec3(-hx, -hy, hz), 0.72f)
        face(Vec3(1f, 0f, 0f), Vec3(hx, -hy, hz), Vec3(hx, -hy, -hz), Vec3(hx, hy, -hz), Vec3(hx, hy, hz), 0.96f)
        face(Vec3(-1f, 0f, 0f), Vec3(-hx, -hy, -hz), Vec3(-hx, -hy, hz), Vec3(-hx, hy, hz), Vec3(-hx, hy, -hz), 0.88f)

        return Mesh(verts.toFloatArray(), tris.map { it.toShort() }.toShortArray(), buildWireIndices(tris))
    }

    fun createCylinder(radius: Float = 0.5f, height: Float = 1f, segments: Int = 14): Mesh {
        val verts = ArrayList<Float>()
        val tris = ArrayList<Int>()
        val hh = height * 0.5f

        for (i in 0 until segments) {
            val a0 = (2.0 * PI * i / segments).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
            val c0 = cos(a0)
            val s0 = sin(a0)
            val c1 = cos(a1)
            val s1 = sin(a1)
            val base = verts.size / 9
            verts.addAll(listOf(c0 * radius, -hh, s0 * radius, c0, 0f, s0, 0.95f, 0.95f, 0.95f))
            verts.addAll(listOf(c1 * radius, -hh, s1 * radius, c1, 0f, s1, 0.95f, 0.95f, 0.95f))
            verts.addAll(listOf(c1 * radius, hh, s1 * radius, c1, 0f, s1, 1f, 1f, 1f))
            verts.addAll(listOf(c0 * radius, hh, s0 * radius, c0, 0f, s0, 1f, 1f, 1f))
            tris.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
        }
        // Caps
        for (sign in listOf(-1f, 1f)) {
            val centerIdx = verts.size / 9
            verts.addAll(listOf(0f, sign * hh, 0f, 0f, sign, 0f, 0.85f, 0.85f, 0.85f))
            for (i in 0 until segments) {
                val a = (2.0 * PI * i / segments).toFloat()
                verts.addAll(listOf(cos(a) * radius, sign * hh, sin(a) * radius, 0f, sign, 0f, 0.92f, 0.92f, 0.92f))
            }
            for (i in 0 until segments) {
                val next = (i + 1) % segments
                if (sign > 0f) {
                    tris.addAll(listOf(centerIdx, centerIdx + 1 + next, centerIdx + 1 + i))
                } else {
                    tris.addAll(listOf(centerIdx, centerIdx + 1 + i, centerIdx + 1 + next))
                }
            }
        }
        return Mesh(verts.toFloatArray(), tris.map { it.toShort() }.toShortArray(), buildWireIndices(tris))
    }

    fun createRing(innerR: Float, outerR: Float, segments: Int = 32): Mesh {
        val verts = ArrayList<Float>(segments * 2 * 9)
        val tris = ArrayList<Int>(segments * 6)
        for (i in 0 until segments) {
            val a = (2.0 * PI * i / segments).toFloat()
            val c = cos(a)
            val s = sin(a)
            verts.addAll(listOf(c * innerR, 0f, s * innerR, 0f, 1f, 0f, 1f, 1f, 1f))
            verts.addAll(listOf(c * outerR, 0f, s * outerR, 0f, 1f, 0f, 1f, 1f, 1f))
        }
        for (i in 0 until segments) {
            val n = (i + 1) % segments
            val i0 = i * 2
            val i1 = i * 2 + 1
            val n0 = n * 2
            val n1 = n * 2 + 1
            tris.addAll(listOf(i0, n0, n1, i0, n1, i1))
        }
        return Mesh(verts.toFloatArray(), tris.map { it.toShort() }.toShortArray(), buildWireIndices(tris))
    }

    fun createIcosphere(radius: Float, subdivisions: Int, planetBiomes: Boolean = false): Mesh {
        val t = (1f + sqrt(5f)) / 2f
        val positions = ArrayList<Vec3>()
        fun addNorm(x: Float, y: Float, z: Float): Int {
            positions.add(Vec3(x, y, z).normalized())
            return positions.size - 1
        }
        addNorm(-1f, t, 0f); addNorm(1f, t, 0f); addNorm(-1f, -t, 0f); addNorm(1f, -t, 0f)
        addNorm(0f, -1f, t); addNorm(0f, 1f, t); addNorm(0f, -1f, -t); addNorm(0f, 1f, -t)
        addNorm(t, 0f, -1f); addNorm(t, 0f, 1f); addNorm(-t, 0f, -1f); addNorm(-t, 0f, 1f)

        var faces = listOf(
            0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11,
            1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
            3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9,
            4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1
        )

        val clampedSubdiv = subdivisions.coerceIn(0, 4)
        for (step in 0 until clampedSubdiv) {
            val midCache = HashMap<Long, Int>()
            fun midpoint(a: Int, b: Int): Int {
                val lo = minOf(a, b).toLong()
                val hi = maxOf(a, b).toLong()
                val key = (lo shl 20) or hi
                return midCache.getOrPut(key) {
                    val pa = positions[a]
                    val pb = positions[b]
                    addNorm((pa.x + pb.x) * 0.5f, (pa.y + pb.y) * 0.5f, (pa.z + pb.z) * 0.5f)
                }
            }
            val next = ArrayList<Int>(faces.size * 4)
            var i = 0
            while (i + 2 < faces.size) {
                val v0 = faces[i]
                val v1 = faces[i + 1]
                val v2 = faces[i + 2]
                val a = midpoint(v0, v1)
                val b = midpoint(v1, v2)
                val c = midpoint(v2, v0)
                next.addAll(listOf(v0, a, c, v1, b, a, v2, c, b, a, b, c))
                i += 3
            }
            faces = next
        }

        val displaced = Array(positions.size) { idx ->
            val n = positions[idx]
            if (!planetBiomes) {
                n * radius
            } else {
                val h = Math3D.planetElevation(n.x, n.y, n.z)
                val elev = if (h > 0f) h * 0.28f else 0f
                n * (radius + elev)
            }
        }

        val normals = Array(positions.size) { Vec3(0f, 0f, 0f) }
        if (planetBiomes) {
            var i = 0
            while (i + 2 < faces.size) {
                val i0 = faces[i]; val i1 = faces[i + 1]; val i2 = faces[i + 2]
                val fn = (displaced[i1] - displaced[i0]).cross(displaced[i2] - displaced[i0])
                normals[i0] = normals[i0] + fn
                normals[i1] = normals[i1] + fn
                normals[i2] = normals[i2] + fn
                i += 3
            }
        }

        val verts = FloatArray(positions.size * 9)
        for (i in positions.indices) {
            val dir = positions[i]
            val p = displaced[i]
            val n = if (planetBiomes) normals[i].normalized() else dir
            val color = if (!planetBiomes) {
                Vec3(1f, 1f, 1f)
            } else {
                val h = Math3D.planetElevation(dir.x, dir.y, dir.z)
                val lat = kotlin.math.abs(dir.y)
                when {
                    lat > 0.81f && h > -0.18f -> Vec3(0.86f, 0.92f, 0.97f) // Ice caps
                    h < -0.22f -> Vec3(0.05f, 0.19f, 0.39f) // Deep ocean
                    h < 0.0f -> Vec3(0.08f, 0.36f, 0.58f)   // Coastal water
                    h < 0.07f -> Vec3(0.76f, 0.69f, 0.48f)  // Shorelines / sand
                    h < 0.28f -> Vec3(0.18f, 0.46f, 0.26f)  // Plains / forests
                    h < 0.46f -> Vec3(0.46f, 0.42f, 0.34f)  // Highlands / desert ridges
                    else -> Vec3(0.84f, 0.87f, 0.90f)       // Alpine peaks
                }
            }
            val off = i * 9
            verts[off] = p.x; verts[off + 1] = p.y; verts[off + 2] = p.z
            verts[off + 3] = n.x; verts[off + 4] = n.y; verts[off + 5] = n.z
            verts[off + 6] = color.x; verts[off + 7] = color.y; verts[off + 8] = color.z
        }

        return Mesh(verts, faces.map { it.toShort() }.toShortArray(), buildWireIndices(faces))
    }

    fun createHeightfield(
        worldSize: Float,
        steps: Int,
        heightFn: (Float, Float) -> Float,
        colorFn: (x: Float, y: Float, z: Float, slope: Float) -> Vec3
    ): Mesh {
        val s = steps.coerceIn(6, 72)
        val countPerRow = s + 1
        val positions = Array(countPerRow * countPerRow) { Vec3() }
        val half = worldSize * 0.5f
        val cell = worldSize / s

        for (iz in 0..s) {
            val z = -half + iz * cell
            for (ix in 0..s) {
                val x = -half + ix * cell
                positions[iz * countPerRow + ix] = Vec3(x, heightFn(x, z), z)
            }
        }

        val tris = ArrayList<Int>(s * s * 6)
        for (iz in 0 until s) {
            for (ix in 0 until s) {
                val i0 = iz * countPerRow + ix
                val i1 = i0 + 1
                val i2 = i0 + countPerRow
                val i3 = i2 + 1
                tris.addAll(listOf(i0, i2, i1, i1, i2, i3))
            }
        }

        val verts = FloatArray(positions.size * 9)
        for (iz in 0..s) {
            for (ix in 0..s) {
                val idx = iz * countPerRow + ix
                val p = positions[idx]
                val hL = heightFn(p.x - cell, p.z)
                val hR = heightFn(p.x + cell, p.z)
                val hD = heightFn(p.x, p.z - cell)
                val hU = heightFn(p.x, p.z + cell)
                val n = Vec3(hL - hR, 2f * cell, hD - hU).normalized()
                val slope = 1f - n.y
                val c = colorFn(p.x, p.y, p.z, slope)
                val off = idx * 9
                verts[off] = p.x; verts[off + 1] = p.y; verts[off + 2] = p.z
                verts[off + 3] = n.x; verts[off + 4] = n.y; verts[off + 5] = n.z
                verts[off + 6] = c.x; verts[off + 7] = c.y; verts[off + 8] = c.z
            }
        }

        return Mesh(verts, tris.map { it.toShort() }.toShortArray(), buildWireIndices(tris))
    }
}
