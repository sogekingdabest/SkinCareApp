package com.monsteraltech.skincare.body.placement

import androidx.lifecycle.SavedStateHandle
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleListPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BodyPlacementViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val moles = mockk<MoleReadRepository>()
    private val repository = mockk<MoleRepository>()
    private val profile = mockk<ActiveProfile>()
    private val point = BodyPoint(BodySide.BACK, 0.4, 0.3)

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { profile.requireOwnerId() } returns "owner"
        coEvery { repository.placeMole(any(), any(), any()) } returns Result.success(Unit)
    }

    @After fun close() { Dispatchers.resetMain() }

    @Test fun `a new mole starts unmarked on the side the photo was asked from and nothing is saved by looking`() = runTest(dispatcher) {
        given(entry("m"), entry("other", point = BodyPoint(BodySide.FRONT, 0.5, 0.5)))
        val model = model("BODY_SIDE" to "back"); runCurrent()
        val state = model.uiState.value
        assertEquals(BodySide.BACK, state.side)
        assertNull(state.draft)
        assertFalse(state.mole!!.placed)
        assertEquals(listOf(BodyPoint(BodySide.FRONT, 0.5, 0.5)), state.mole.others)
        model.save(); runCurrent()
        coVerify(exactly = 0) { repository.placeMole(any(), any(), any()) }
        assertFalse(model.uiState.value.done)
    }

    @Test fun `marking and saving stores the exact point once`() = runTest(dispatcher) {
        given(entry("m"))
        val pending = CompletableDeferred<Result<Unit>>()
        coEvery { repository.placeMole(any(), any(), any()) } coAnswers { pending.await() }
        val model = model(); runCurrent()
        model.mark(point, BodyRegionId.TORSO)
        model.save(); model.save(); runCurrent()
        assertTrue(model.uiState.value.saving)
        // Mientras se guarda, un toque tardío no puede cambiar lo que se ve respecto a lo guardado.
        model.mark(BodyPoint(BodySide.FRONT, 0.1, 0.1), BodyRegionId.TORSO)
        pending.complete(Result.success(Unit)); runCurrent()
        coVerify(exactly = 1) { repository.placeMole("m", point, BodyRegionId.TORSO) }
        assertTrue(model.uiState.value.done)
        assertEquals(point, model.uiState.value.draft)
    }

    @Test fun `an old mole without a zone is saved with the zone of the marked point`() = runTest(dispatcher) {
        given(entry("m", region = BodyRegionId.UNKNOWN))
        val model = model(); runCurrent()
        model.mark(point, BodyRegionId.LEFT_ARM); model.save(); runCurrent()
        coVerify(exactly = 1) { repository.placeMole("m", point, BodyRegionId.LEFT_ARM) }
    }

    @Test fun `a placed mole opens on its side and can be taken off the map`() = runTest(dispatcher) {
        given(entry("m", point = point))
        val model = model("BODY_SIDE" to "front"); runCurrent()
        assertEquals(BodySide.BACK, model.uiState.value.side)
        assertEquals(point, model.uiState.value.draft)
        assertTrue(model.uiState.value.mole!!.placed)
        model.remove(); runCurrent()
        coVerify(exactly = 1) { repository.placeMole("m", null, BodyRegionId.TORSO) }
        assertTrue(model.uiState.value.done)
        assertNull(model.uiState.value.draft)
    }

    @Test fun `a zone that only comes from the point can be corrected and a chosen one cannot`() = runTest(dispatcher) {
        given(entry("m", region = BodyRegionId.LEFT_ARM, point = point, bodyPart = "Etiqueta antigua"))
        val mistaken = model(); runCurrent()
        assertEquals(BodyRegionId.UNKNOWN, mistaken.uiState.value.mole!!.region)
        assertEquals(BodyRegionId.LEFT_ARM, mistaken.uiState.value.region)
        mistaken.mark(point, BodyRegionId.TORSO); mistaken.save(); runCurrent()
        coVerify(exactly = 1) { repository.placeMole("m", point, BodyRegionId.TORSO) }

        given(entry("m", region = BodyRegionId.LEFT_ARM, point = point, bodyPart = "Brazo izquierdo"))
        val chosen = model(); runCurrent()
        assertEquals(BodyRegionId.LEFT_ARM, chosen.uiState.value.mole!!.region)
    }

    @Test fun `it stays busy until it closes so leaving cannot cancel the save`() = runTest(dispatcher) {
        given(entry("m"))
        val pending = CompletableDeferred<Result<Unit>>()
        coEvery { repository.placeMole(any(), any(), any()) } coAnswers { pending.await() }
        val model = model(); runCurrent()
        assertFalse(model.uiState.value.busy)
        model.mark(point, BodyRegionId.TORSO); model.save(); runCurrent()
        assertTrue(model.uiState.value.busy)
        pending.complete(Result.success(Unit)); runCurrent()
        assertTrue(model.uiState.value.busy)
    }

    @Test fun `a failed save keeps the mark and can be tried again`() = runTest(dispatcher) {
        given(entry("m"))
        coEvery { repository.placeMole(any(), any(), any()) } returnsMany
            listOf(Result.failure(IOException("fixture")), Result.success(Unit))
        val model = model(); runCurrent()
        model.mark(point, BodyRegionId.TORSO); model.save(); runCurrent()
        assertTrue(model.uiState.value.saveFailed)
        assertFalse(model.uiState.value.done)
        assertEquals(point, model.uiState.value.draft)
        model.save(); runCurrent()
        assertFalse(model.uiState.value.saveFailed)
        assertTrue(model.uiState.value.done)
    }

    @Test fun `the mark survives the process and the side being looked at too`() = runTest(dispatcher) {
        given(entry("m", region = BodyRegionId.UNKNOWN, point = null))
        val saved = SavedStateHandle(mapOf("MOLE_ID" to "m"))
        model(saved).also { runCurrent() }.run { mark(point, BodyRegionId.RIGHT_ARM); showSide(BodySide.FRONT) }
        val restored = model(saved); runCurrent()
        assertEquals(point, restored.uiState.value.draft)
        assertEquals(BodyRegionId.RIGHT_ARM, restored.uiState.value.region)
        assertEquals(BodySide.FRONT, restored.uiState.value.side)
    }

    @Test fun `a missing mole or profile is reported instead of offering an empty body`() = runTest(dispatcher) {
        given(entry("another"))
        val missing = model(); runCurrent()
        assertTrue(missing.uiState.value.failed)
        every { profile.requireOwnerId() } throws SecurityException("fixture")
        val signedOut = model(); runCurrent()
        assertTrue(signedOut.uiState.value.failed)
    }

    private fun given(vararg entries: MoleListEntry) {
        every { moles.observeMoles("owner", any(), any()) } returns
            flowOf(MoleListPage(entries.toList(), entries.size, entries.size))
    }

    private fun model(vararg extras: Pair<String, Any?>) = model(SavedStateHandle(mapOf("MOLE_ID" to "m", *extras)))
    private fun model(saved: SavedStateHandle) = BodyPlacementViewModel(moles, repository, profile, saved)

    private fun entry(id: String, region: BodyRegionId = BodyRegionId.TORSO, point: BodyPoint? = null, bodyPart: String = "Torso") =
        MoleListEntry(id, id, "", bodyPart, "", "", "", 1, 0, 0, region, point?.side ?: BodySide.UNSPECIFIED, point?.x, point?.y)
}
