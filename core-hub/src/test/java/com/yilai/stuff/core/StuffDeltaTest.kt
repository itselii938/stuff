package com.yilai.stuff.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StuffDeltaTest {

    @Test
    fun apply_rejectsTruncatedPatchTableAndOutOfBoundsOp() {
        val oldApk = File.createTempFile("delta_old", ".apk")
        val patch = File.createTempFile("delta_patch", ".bin")
        val out = File.createTempFile("delta_out", ".apk")
        try {
            oldApk.writeBytes(byteArrayOf(1, 2, 3, 4))
            // Header claims 2 ops (50 bytes needed), but file stops right after header.
            val truncated = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(byteArrayOf(0x53, 0x54, 0x44, 0x46, 0x31))
                putLong(4L)
                putInt(2)
                put(0)
            }.array()
            patch.writeBytes(truncated)
            val truncatedFailed = runCatching { StuffDelta.apply(oldApk, patch, out) }.isFailure
            assertTrue("Expected truncated patch table to throw", truncatedFailed)

            // Header has 1 op whose dst+len exceeds newSize.
            val oob = ByteBuffer.allocate(17 + 25).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(byteArrayOf(0x53, 0x54, 0x44, 0x46, 0x31))
                putLong(4L)
                putInt(1)
                put(0)
                putLong(2L)
                putLong(0L)
                putLong(4L)
            }.array()
            patch.writeBytes(oob)
            val oobFailed = runCatching { StuffDelta.apply(oldApk, patch, out) }.isFailure
            assertTrue("Expected out-of-bounds op to throw", oobFailed)
        } finally {
            oldApk.delete()
            patch.delete()
            out.delete()
        }
    }
}
