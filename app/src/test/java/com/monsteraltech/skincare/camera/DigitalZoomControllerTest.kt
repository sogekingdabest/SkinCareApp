package com.monsteraltech.skincare.camera

import androidx.camera.core.Camera
import androidx.camera.core.ZoomState
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los colectores usan un dispatcher sin despacho, como `lifecycleScope` (Main.immediate): se
 * ejecutan dentro de la propia asignación del StateFlow.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DigitalZoomControllerTest {
    private val controller = DigitalZoomController(mockk())
    private val zoomObserver = slot<Observer<ZoomState>>()
    private val zoomStates = mockk<LiveData<ZoomState>> {
        every { observe(any(), capture(zoomObserver)) } just Runs
    }
    private val camera = mockk<Camera> {
        every { cameraControl } returns mockk()
        every { cameraInfo } returns mockk { every { zoomState } returns zoomStates }
    }

    private fun bindCamera(level: Float, max: Float) {
        controller.initialize(camera)
        report(level, max)
    }

    private fun report(level: Float, max: Float) = zoomObserver.captured.onChanged(mockk {
        every { zoomRatio } returns level
        every { maxZoomRatio } returns max
    })

    private fun controls(info: DigitalZoomController.ZoomInfo) =
        ZoomControlsState.from(info, sliderFrom = 0f, sliderTo = 100f)

    @Test fun `binding a camera without zoom disables the controls although the level does not change`() = runTest {
        val shown = mutableListOf<ZoomControlsState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            controller.zoomInfo.collect { shown += controls(it) }
        }
        assertTrue("before binding, the default range is 1-5x", shown.last().zoomAvailable)

        bindCamera(level = 1f, max = 1f)

        assertFalse(shown.last().zoomAvailable)
        assertFalse(shown.last().canZoomIn)
        assertFalse(shown.last().canZoomOut)
        assertEquals(0f, shown.last().sliderValue, 0f)
    }

    @Test fun `the slider scale follows a camera with less zoom than the default`() = runTest {
        val shown = mutableListOf<DigitalZoomController.ZoomInfo>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            controller.zoomInfo.collect { shown += it }
        }

        bindCamera(level = 1f, max = 3f)
        assertEquals(3f, shown.last().maxLevel, 0f)

        report(level = 2f, max = 3f)
        assertEquals(50f, controls(shown.last()).sliderValue, 1e-4f)
    }

    @Test fun `a new level is never published with the maximum of the previous camera`() = runTest {
        val seen = mutableListOf<Pair<Float, Float>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            controller.currentZoomLevel.collect { seen += it to controller.maxZoomRatio.value }
        }

        bindCamera(level = 2f, max = 2f)

        assertEquals(listOf(1f to 5f, 2f to 2f), seen)
    }

    @Test fun `a change of maximum alone does not repeat the level that drives the exposure`() = runTest {
        val levels = mutableListOf<Float>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            controller.currentZoomLevel.collect { levels += it }
        }

        bindCamera(level = 1f, max = 1f)
        report(level = 1f, max = 3f)

        assertEquals(listOf(1f), levels)
    }
}
