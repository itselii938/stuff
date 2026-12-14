package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The island used to be positioned with `6.dp + offsetY`, and Compose throws
 * `IllegalArgumentException: Padding must be non-negative` as soon as that goes below zero.
 * These tests pin the property that broke it: whatever arrives from prefs or a slider, the
 * geometry handed to the layout must be finite and non-negative.
 */
class StuffIslandGeometryTest {

    @Test
    fun offsetBelowFloorClampsToFlushAndNeverFloatsNegative() {
        val geometry = StuffIslandGeometry.resolve(offsetY = -24f, widthScale = 1f, heightDp = 34f)
        assertEquals(-6f, geometry.offsetY, 0f)
        assertEquals(0f, geometry.topDp, 0f)
    }

    @Test
    fun defaultGeometryIsUntouched() {
        val geometry = StuffIslandGeometry.resolve(offsetY = 0f, widthScale = 1f, heightDp = 34f)
        assertEquals(6f, geometry.topDp, 0f)
        assertEquals(86f, geometry.pillWidthDp(), 0.01f)
        assertEquals(260f, geometry.cardWidthDp(), 0.01f)
    }

    @Test
    fun nanOffsetFallsBackToDefaultInsteadOfZeroingTheLayout() {
        // coerceIn alone lets NaN through, which is how a bad value used to survive the guard.
        val geometry = StuffIslandGeometry.resolve(offsetY = Float.NaN, widthScale = 1f, heightDp = 34f)
        assertEquals(0f, geometry.offsetY, 0f)
        assertEquals(6f, geometry.topDp, 0f)
    }

    @Test
    fun infinitiesAndAbsurdValuesAreClamped() {
        val geometry = StuffIslandGeometry.resolve(
            offsetY = 900f,
            widthScale = Float.POSITIVE_INFINITY,
            heightDp = Float.NEGATIVE_INFINITY
        )
        assertEquals(80f, geometry.offsetY, 0f)
        assertEquals(1f, geometry.widthScale, 0f)
        assertEquals(34f, geometry.heightDp, 0f)
    }

    @Test
    fun topPaddingIsNonNegativeAcrossTheWholeSliderRange() {
        var value = -60f
        while (value <= 120f) {
            val top = StuffIslandGeometry.resolve(offsetY = value, widthScale = 1f, heightDp = 34f).topDp
            assertTrue("negative top padding at offset $value", top >= 0f && top.isFinite())
            value += 0.5f
        }
    }
}
