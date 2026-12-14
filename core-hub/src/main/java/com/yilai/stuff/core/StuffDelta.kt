package com.yilai.stuff.core

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.InflaterInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayInputStream

/**
 * Applies a "STDF1" patch produced by ota-server/stuff_delta.py. The patch copies unchanged
 * streaks straight out of the installed APK and carries the changed bytes as a deflate blob,
 * so a 68 MB APK update usually costs well under 10 MB.
 */
object StuffDelta {

    private val MAGIC = byteArrayOf(0x53, 0x54, 0x44, 0x46, 0x31)

    fun apply(oldApk: File, patchFile: File, outFile: File) {
        val patch = patchFile.readBytes()
        require(patch.size > 17 && patch.copyOfRange(0, 5).contentEquals(MAGIC)) { "Not a delta patch" }
        val header = ByteBuffer.wrap(patch, 5, 12).order(ByteOrder.LITTLE_ENDIAN)
        val newSize = header.long
        val opCount = header.int
        require(newSize in 1..(400L * 1024 * 1024)) { "Bad patch size" }
        require(opCount in 1..20_000_000) { "Bad op count" }

        var pos = 17
        val types = ByteArray(opCount)
        val dsts = LongArray(opCount)
        val srcs = LongArray(opCount)
        val lens = LongArray(opCount)
        val table = ByteBuffer.wrap(patch, 17, opCount * 25).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until opCount) {
            types[i] = table.get()
            dsts[i] = table.long
            srcs[i] = table.long
            lens[i] = table.long
            pos += 25
        }

        val literals = InflaterInputStream(ByteArrayInputStream(patch, pos, patch.size - pos))
        RandomAccessFile(oldApk, "r").use { old ->
            RandomAccessFile(outFile, "rw").use { out ->
                out.setLength(newSize)
                val buffer = ByteArray(256 * 1024)
                for (i in 0 until opCount) {
                    val length = lens[i].toInt()
                    out.seek(dsts[i])
                    if (types[i].toInt() == 0) {
                        old.seek(srcs[i])
                        var left = length
                        while (left > 0) {
                            val read = old.read(buffer, 0, minOf(left, buffer.size))
                            if (read <= 0) error("Patch asked for bytes past the old APK")
                            out.write(buffer, 0, read)
                            left -= read
                        }
                    } else {
                        var left = length
                        while (left > 0) {
                            val read = literals.read(buffer, 0, minOf(left, buffer.size))
                            if (read <= 0) error("Patch literals ran out")
                            out.write(buffer, 0, read)
                            left -= read
                        }
                    }
                }
            }
        }
    }
}
