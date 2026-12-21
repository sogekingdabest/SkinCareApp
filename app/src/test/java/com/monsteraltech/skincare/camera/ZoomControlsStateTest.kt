package com.monsteraltech.skincare.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomControlsStateTest {
    private fun info(current: Float, min: Float = 1f, max: Float = 5f) = DigitalZoomController.ZoomInfo(
        currentLevel = current,
        minLevel = min,
        maxLevel = max,
        isStabilizationActive = false,
        isOptimalForSmallMoles = false,
    )

    private fun state(info: DigitalZoomController.ZoomInfo) = ZoomControlsState.from(info, sliderFrom = 0f, sliderTo = 100f)

    @Test fun `a camera without zoom puts the slider at its start and disables every control`() {
        val state = state(info(current = 1f, min = 1f, max = 1f))

        assertEquals(0f, state.sliderValue, 0f)
        assertFalse(state.zoomAvailable)
        assertFalse(state.canZoomIn)
        assertFalse(state.canZoomOut)
    }

    @Test fun `a maximum below the minimum or a NaN range also disables the controls`() {
        listOf(info(current = 1f, max = 0.5f), info(current = 1f, max = Float.NaN)).forEach { info ->
            val state = state(info)
            assertEquals(0f, state.sliderValue, 0f)
            assertFalse(state.zoomAvailable)
        }
    }

    @Test fun `the slider follows the current level within the camera range`() {
        assertEquals(0f, state(info(current = 1f)).sliderValue, 1e-4f)
        assertEquals(50f, state(info(current = 3f)).sliderValue, 1e-4f)
        assertEquals(100f, state(info(current = 5f)).sliderValue, 1e-4f)
    }

    @Test fun `a level outside the range stays on the slider`() {
        assertEquals(100f, state(info(current = 5.0001f)).sliderValue, 0f)
        assertEquals(0f, state(info(current = 0.99f)).sliderValue, 0f)
        assertEquals(0f, state(info(current = Float.NaN)).sliderValue, 0f)
    }

    @Test fun `zoom in and out are enabled only away from the limits`() {
        val atMinimum = state(info(current = 1f))
        assertTrue(atMinimum.zoomAvailable)
        assertTrue(atMinimum.canZoomIn)
        assertFalse(atMinimum.canZoomOut)

        val atMaximum = state(info(current = 5f))
        assertFalse(atMaximum.canZoomIn)
        assertTrue(atMaximum.canZoomOut)
    }

    @Test fun `the slider value is mapped onto its own bounds`() {
        val state = ZoomControlsState.from(info(current = 2f, min = 1f, max = 3f), sliderFrom = 10f, sliderTo = 20f)
        assertEquals(15f, state.sliderValue, 1e-4f)
    }
}
