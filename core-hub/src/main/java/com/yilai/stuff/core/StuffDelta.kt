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

        val tableEnd = 17L + opCount.toLong() * 25L
        require(tableEnd <= patch.size.toLong()) { "Truncated patch table" }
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
            require(dsts[i] >= 0L && lens[i] >= 0L && dsts[i] + lens[i] <= newSize) { "Patch op out of bounds" }
            if (types[i].toInt() == 0) {
                require(srcs[i] >= 0L) { "Patch source offset negative" }
            }
            pos += 25
        }

        val oldSize = oldApk.length()
        InflaterInputStream(ByteArrayInputStream(patch, pos, patch.size - pos)).use { literals ->
            RandomAccessFile(oldApk, "r").use { old ->
                RandomAccessFile(outFile, "rw").use { out ->
                    out.setLength(newSize)
                    val buffer = ByteArray(256 * 1024)
                    for (i in 0 until opCount) {
                        val lengthLong = lens[i]
                        require(lengthLong <= Int.MAX_VALUE.toLong()) { "Patch op too large" }
                        val length = lengthLong.toInt()
                        out.seek(dsts[i])
                        if (types[i].toInt() == 0) {
                            require(srcs[i] + lengthLong <= oldSize) { "Patch asked for bytes past the old APK" }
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
}
