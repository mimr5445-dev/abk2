package com.example.gltf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal glTF 2.0 binary (GLB) loader — self-contained, no external deps.
 * Supports: scenes/nodes (TRS), mesh primitives (POSITION/NORMAL/TEXCOORD_0 +
 * indices), PBR materials (baseColorFactor / baseColorTexture, doubleSided,
 * alphaMode BLEND), embedded images. Enough for models produced by
 * tools/build_earth_glb.py and standard Khronos-style GLB files.
 */
class GltfPrimitive(
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: ShortArray,
    val baseColor: FloatArray,
    val texture: Bitmap?,
    val doubleSided: Boolean,
    val alphaBlend: Boolean
)

class GltfNode(
    val name: String,
    val meshIndex: Int,
    val translation: FloatArray,
    val rotation: FloatArray, // quaternion x,y,z,w
    val scale: FloatArray
)

class GltfModel(
    val nodes: List<GltfNode>,
    val meshes: List<List<GltfPrimitive>>
)

object GltfLoader {

    fun load(file: File): GltfModel {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        require(magic == 0x46546C67) { "not a GLB file" }
        val version = buf.int
        require(version == 2) { "unsupported glTF version $version" }
        buf.int // total length (validated loosely)

        var json: JSONObject? = null
        var bin: ByteBuffer? = null
        while (buf.remaining() >= 8) {
            val chunkLen = buf.int
            val chunkType = buf.int
            val start = buf.position()
            if (chunkType == 0x4E4F534A) { // 'JSON'
                val slice = bytes.copyOfRange(start, start + chunkLen)
                json = JSONObject(String(slice, Charsets.UTF_8))
            } else if (chunkType == 0x004E4942) { // 'BIN\0'
                bin = buf.slice().order(ByteOrder.LITTLE_ENDIAN)
                bin.limit(chunkLen)
            }
            buf.position(start + chunkLen)
        }
        val g = json ?: throw IllegalStateException("GLB has no JSON chunk")
        val binBuf = bin ?: throw IllegalStateException("GLB has no BIN chunk")

        // ---- images (decoded once, shared by materials) ----
        val bitmaps = mutableListOf<Bitmap?>()
        g.optJSONArray("images")?.let { images ->
            for (i in 0 until images.length()) {
                val img = images.getJSONObject(i)
                val bv = g.getJSONArray("bufferViews").getJSONObject(img.getInt("bufferView"))
                val off = bv.optInt("byteOffset", 0)
                val len = bv.getInt("byteLength")
                val arr = ByteArray(len)
                binBuf.position(off)
                binBuf.get(arr)
                // decode at most 2048px wide: full 4K ARGB bitmaps exhaust
                // memory on constrained devices/emulators
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(arr, 0, arr.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 2048) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                bitmaps.add(BitmapFactory.decodeByteArray(arr, 0, arr.size, opts))
            }
        }

        // ---- materials ----
        data class Mat(val color: FloatArray, val texIndex: Int, val doubleSided: Boolean, val alphaBlend: Boolean)
        val materials = mutableListOf<Mat>()
        g.optJSONArray("materials")?.let { mats ->
            for (i in 0 until mats.length()) {
                val m = mats.getJSONObject(i)
                val pbr = m.optJSONObject("pbrMetallicRoughness")
                val color = floatArrayOf(1f, 1f, 1f, 1f)
                var texIndex = -1
                pbr?.optJSONArray("baseColorFactor")?.let { f ->
                    for (j in 0 until 4) color[j] = f.optDouble(j, 1.0).toFloat()
                }
                pbr?.optJSONObject("baseColorTexture")?.let { t ->
                    val tex = g.getJSONArray("textures").getJSONObject(t.getInt("index"))
                    texIndex = tex.getInt("source")
                }
                materials.add(
                    Mat(color, texIndex, m.optBoolean("doubleSided", false),
                        m.optString("alphaMode", "OPAQUE") == "BLEND")
                )
            }
        }

        // ---- meshes ----
        fun readFloats(accIndex: Int, ncomp: Int): FloatArray {
            val acc = g.getJSONArray("accessors").getJSONObject(accIndex)
            val count = acc.getInt("count")
            val bv = g.getJSONArray("bufferViews").getJSONObject(acc.getInt("bufferView"))
            val base = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = FloatArray(count * ncomp)
            val fb = binBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            fb.position(base)
            for (i in out.indices) out[i] = fb.float
            return out
        }

        fun readIndices(accIndex: Int): ShortArray {
            val acc = g.getJSONArray("accessors").getJSONObject(accIndex)
            val count = acc.getInt("count")
            val comp = acc.getInt("componentType")
            val bv = g.getJSONArray("bufferViews").getJSONObject(acc.getInt("bufferView"))
            val base = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = ShortArray(count)
            val sb = binBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            sb.position(base)
            when (comp) {
                5123 -> for (i in 0 until count) out[i] = sb.short
                5125 -> for (i in 0 until count) out[i] = (sb.int and 0xFFFF).toShort()
                5121 -> for (i in 0 until count) out[i] = (sb.get().toInt() and 0xFF).toShort()
                else -> throw IllegalStateException("unsupported index type $comp")
            }
            return out
        }

        val meshes = mutableListOf<List<GltfPrimitive>>()
        g.getJSONArray("meshes").let { meshArr ->
            for (i in 0 until meshArr.length()) {
                val prims = mutableListOf<GltfPrimitive>()
                val primArr = meshArr.getJSONObject(i).getJSONArray("primitives")
                for (p in 0 until primArr.length()) {
                    val prim = primArr.getJSONObject(p)
                    val attrs = prim.getJSONObject("attributes")
                    val positions = readFloats(attrs.getInt("POSITION"), 3)
                    val normals = if (attrs.has("NORMAL")) readFloats(attrs.getInt("NORMAL"), 3)
                        else FloatArray(positions.size)
                    val uvs = if (attrs.has("TEXCOORD_0")) readFloats(attrs.getInt("TEXCOORD_0"), 2)
                        else FloatArray(positions.size / 3 * 2)
                    val indices = readIndices(prim.getInt("indices"))
                    val mat = if (prim.has("material")) materials[prim.getInt("material")]
                        else Mat(floatArrayOf(1f, 1f, 1f, 1f), -1, false, false)
                    val tex = if (mat.texIndex in bitmaps.indices) bitmaps[mat.texIndex] else null
                    prims.add(GltfPrimitive(positions, normals, uvs, indices, mat.color, tex, mat.doubleSided, mat.alphaBlend))
                }
                meshes.add(prims)
            }
        }

        // ---- nodes (flat TRS) ----
        val nodes = mutableListOf<GltfNode>()
        g.optJSONArray("nodes")?.let { nodeArr ->
            for (i in 0 until nodeArr.length()) {
                val n = nodeArr.getJSONObject(i)
                val t = floatArrayOf(0f, 0f, 0f)
                n.optJSONArray("translation")?.let { for (j in 0 until 3) t[j] = it.optDouble(j).toFloat() }
                val r = floatArrayOf(0f, 0f, 0f, 1f)
                n.optJSONArray("rotation")?.let { for (j in 0 until 4) r[j] = it.optDouble(j).toFloat() }
                val s = floatArrayOf(1f, 1f, 1f)
                n.optJSONArray("scale")?.let { for (j in 0 until 3) s[j] = it.optDouble(j).toFloat() }
                nodes.add(GltfNode(n.optString("name", "node$i"), n.optInt("mesh", -1), t, r, s))
            }
        }

        return GltfModel(nodes, meshes)
    }
}
