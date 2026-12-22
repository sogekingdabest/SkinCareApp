package com.monsteraltech.skincare.camera

import androidx.lifecycle.SavedStateHandle
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.usecase.GetBaselineObservationUseCase
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.camera.FollowUpViewModel.FollowUp
import com.monsteraltech.skincare.camera.FollowUpViewModel.Photo
import com.monsteraltech.skincare.data.identity.ActiveProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FollowUpViewModelTest {
    private val moles = mockk<MoleRepository>()
    private val baseline = mockk<GetBaselineObservationUseCase>()
    private val profile = mockk<ActiveProfile> { every { ownerId } returns "fixture" }
    private val mole = MoleData(id = "m", title = "Codo")

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun close() { Dispatchers.resetMain() }

    @Test fun `a follow-up brings its mole and the last photo`() {
        coEvery { moles.getMoleById("fixture", "m") } returns Result.success(mole)
        coEvery { baseline("m") } returns Result.success(MoleObservation("a", "m", "photo", 5L))
        assertEquals(FollowUp(mole, Photo("photo", 5L)), model("m").followUp.value)
    }

    @Test fun `without a readable previous photo the mole is still named`() {
        coEvery { moles.getMoleById("fixture", "m") } returns Result.success(mole)
        coEvery { baseline("m") } returns Result.failure(IOException("fixture"))
        assertEquals(FollowUp(mole, null), model("m").followUp.value)
    }

    // Los simulados no admiten llamadas sin preparar: leer algo aquí haría fallar el test.
    @Test fun `a new mole or a missing profile reads nothing`() {
        assertNull(model(null).followUp.value)
        assertNull(model(" ").followUp.value)
        every { profile.ownerId } returns null
        assertNull(model("m").followUp.value)
    }

    @Test fun `a mole that cannot be read does not stop the capture`() {
        coEvery { moles.getMoleById("fixture", "m") } returns Result.failure(NoSuchElementException("fixture"))
        assertNull(model("m").followUp.value)
    }

    @Test fun `hiding the previous photo survives recreation`() {
        val saved = SavedStateHandle()
        val model = FollowUpViewModel(moles, baseline, profile, saved)
        assertTrue(model.showsPrevious.value)
        model.togglePrevious()
        assertFalse(FollowUpViewModel(moles, baseline, profile, saved).showsPrevious.value)
        model.togglePrevious()
        assertTrue(model.showsPrevious.value)
    }

    private fun model(moleId: String?) = FollowUpViewModel(moles, baseline, profile,
        SavedStateHandle(mapOf(MoleCaptureContract.EXTRA_MOLE_ID to moleId)))
}
