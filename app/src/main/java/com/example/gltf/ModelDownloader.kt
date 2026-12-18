package com.example.gltf

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads 3D models from the internet (one GLB file), with a persistent
 * cache in filesDir/models. Validates the GLB magic before use; any failure
 * on one mirror falls through to the next.
 */
object ModelDownloader {

    /** Public URLs of the earth model (kept in the repository under assets/models). */
    private val MIRRORS = listOf(
        "https://raw.githubusercontent.com/mimr5445-dev/abk2/arena/c079747c-abk2/assets/models/earth.glb",
        "https://github.com/mimr5445-dev/abk2/raw/arena/c079747c-abk2/assets/models/earth.glb"
    )

    fun fetch(context: Context, fileName: String): File {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val out = File(dir, fileName)
        if (out.exists() && out.length() > 4096) return out

        var lastError: Exception? = null
        for (url in MIRRORS) {
            try {
                val tmp = File(dir, "$fileName.part")
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 20000
                conn.readTimeout = 60000
                conn.instanceFollowRedirects = true
                try {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                } finally {
                    conn.disconnect()
                }
                if (tmp.length() < 4096) {
                    tmp.delete()
                    throw IOException("downloaded file too small")
                }
                val magic = ByteArray(4)
                RandomAccessFile(tmp, "r").use { it.readFully(magic) }
                if (!magic.contentEquals(byteArrayOf(0x67, 0x6C, 0x54, 0x46))) { // 'glTF'
                    tmp.delete()
                    throw IOException("not a GLB file")
                }
                out.delete()
                if (!tmp.renameTo(out)) tmp.copyTo(out, overwrite = true)
                tmp.delete()
                return out
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("model download failed")
    }
}
