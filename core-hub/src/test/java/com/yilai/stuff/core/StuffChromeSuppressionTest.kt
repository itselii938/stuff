package com.yilai.stuff.core

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StuffChromeSuppressionTest {

    @Before
    fun setUp() {
        StuffChromeSuppression.resetForTest()
    }

    @After
    fun tearDown() {
        StuffChromeSuppression.resetForTest()
    }

    @Test
    fun `chrome is visible when nothing holds it`() {
        assertFalse(StuffChromeSuppression.suppressed.value)
    }

    @Test
    fun `one holder hides the chrome`() {
        StuffChromeSuppression.show()
        assertTrue(StuffChromeSuppression.suppressed.value)
    }

    @Test
    fun `a nested holder keeps it hidden when the first one lets go`() {
        StuffChromeSuppression.show()
        StuffChromeSuppression.show()
        StuffChromeSuppression.hide()
        assertTrue("one holder is still up", StuffChromeSuppression.suppressed.value)
        StuffChromeSuppression.hide()
        assertFalse(StuffChromeSuppression.suppressed.value)
    }

    @Test
    fun `an extra hide does not leave the chrome off for good`() {
        StuffChromeSuppression.hide()
        assertFalse(StuffChromeSuppression.suppressed.value)
        StuffChromeSuppression.show()
        assertTrue(StuffChromeSuppression.suppressed.value)
        StuffChromeSuppression.hide()
        assertFalse(StuffChromeSuppression.suppressed.value)
    }

    @Test
    fun `the last of four holders is the one that brings it back`() {
        repeat(4) { StuffChromeSuppression.show() }
        repeat(3) { StuffChromeSuppression.hide() }
        assertTrue(StuffChromeSuppression.suppressed.value)
        StuffChromeSuppression.hide()
        assertFalse(StuffChromeSuppression.suppressed.value)
    }

    @Test
    fun `reset clears every holder`() {
        repeat(3) { StuffChromeSuppression.show() }
        StuffChromeSuppression.resetForTest()
        assertFalse(StuffChromeSuppression.suppressed.value)
    }
}