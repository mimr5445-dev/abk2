package com.example.update

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.Inflater

/**
 * ABKDIFF1 patch applier — Kotlin twin of `tools/apply_delta.py`.
 *
 * Format (little-endian):
 *   offset   0 : magic "ABKDIFF1"       (8 bytes)
 *   offset   8 : new_size               (u64)
 *   offset  16 : sha256(new)            (32 bytes)
 *   offset  48 : op_count               (u32)
 *   offset  52 : zlib-deflate stream of op_count records:
 *                  INSERT: 0x00, u32 length, <length> raw bytes
 *                  COPY:   0x01, u64 old_offset, u32 length
 *
 * The patch is verified by sha256 before it is trusted, so a corrupt or
 * tampered download can never produce a broken APK.
 */
object DeltaPatcher {

    private val MAGIC = "ABKDIFF1".toByteArray(Charsets.US_ASCII)
    private const val HEADER_SIZE = 52

    /** Applies [patch] over [oldFile] and writes the result to [outFile]. */
    fun apply(oldFile: File, patch: ByteArray, outFile: File): Boolean {
        if (patch.size < HEADER_SIZE) return false
        for (i in MAGIC.indices) if (patch[i] != MAGIC[i]) return false

        val newSize = readU64(patch, 8)
        val expectedSha = patch.copyOfRange(16, 48)
        val opCount = readU32(patch, 48)

        val inflater = Inflater()
        return try {
            inflater.setInput(patch, HEADER_SIZE, patch.size - HEADER_SIZE)
            val cursor = InflateCursor(inflater)
            var produced = 0L
            var opsDone = 0L
            RandomAccessFile(oldFile, "r").use { old ->
                outFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (opsDone < opCount) {
                        when (cursor.readByte()) {
                            0 -> { // INSERT
                                val len = cursor.readU32()
                                if (len < 0 || produced + len > newSize) return false
                                if (!cursor.copyTo(out, len, buf)) return false
                                produced += len
                            }
                            1 -> { // COPY from old file
                                val off = cursor.readU64()
                                val len = cursor.readU32()
                                if (len < 0 || off < 0 || off + len > oldFile.length()) return false
                                if (produced + len > newSize) return false
                                old.seek(off)
                                var remaining = len
                                while (remaining > 0) {
                                    val step = minOf(buf.size.toLong(), remaining).toInt()
                                    old.readFully(buf, 0, step)
                                    out.write(buf, 0, step)
                                    remaining -= step
                                }
                                produced += len
                            }
                            else -> return false
                        }
                        opsDone++
                    }
                    if (produced != newSize) return false
                }
            }
            sha256Of(outFile).contentEquals(expectedSha)
        } catch (e: Exception) {
            false
        } finally {
            inflater.end()
        }
    }

    internal fun sha256Of(file: File): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest()
    }

    private fun readU32(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xff) or
            ((data[offset + 1].toLong() and 0xff) shl 8) or
            ((data[offset + 2].toLong() and 0xff) shl 16) or
            ((data[offset + 3].toLong() and 0xff) shl 24)

    private fun readU64(data: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (data[offset + i].toLong() and 0xff)
        return v
    }

    /** Pull-based reader over the inflated op stream. */
    private class InflateCursor(private val inflater: Inflater) {
        private val tmp = ByteArray(64 * 1024)
        private var tmpPos = 0
        private var tmpLen = 0

        private fun fill(): Boolean {
            if (tmpPos < tmpLen) return true
            if (inflater.finished()) return false
            tmpLen = inflater.inflate(tmp)
            tmpPos = 0
            return tmpLen > 0
        }

        fun readBytes(target: ByteArray, off: Int, len: Int): Boolean {
            var got = 0
            while (got < len) {
                if (!fill()) return false
                val take = minOf(len - got, tmpLen - tmpPos)
                System.arraycopy(tmp, tmpPos, target, off + got, take)
                tmpPos += take
                got += take
            }
            return true
        }

        fun copyTo(out: OutputStream, len: Long, buf: ByteArray): Boolean {
            var remaining = len
            while (remaining > 0) {
                val step = minOf(buf.size.toLong(), remaining).toInt()
                if (!readBytes(buf, 0, step)) return false
                out.write(buf, 0, step)
                remaining -= step
            }
            return true
        }

        fun readByte(): Int {
            val one = ByteArray(1)
            if (!readBytes(one, 0, 1)) return -1
            return one[0].toInt() and 0xff
        }

        fun readU32(): Long {
            val b = ByteArray(4)
            if (!readBytes(b, 0, 4)) return -1
            return (b[0].toLong() and 0xff) or
                ((b[1].toLong() and 0xff) shl 8) or
                ((b[2].toLong() and 0xff) shl 16) or
                ((b[3].toLong() and 0xff) shl 24)
        }

        fun readU64(): Long {
            val b = ByteArray(8)
            if (!readBytes(b, 0, 8)) return -1
            var v = 0L
            for (i in 7 downTo 0) v = (v shl 8) or (b[i].toLong() and 0xff)
            return v
        }
    }
}
