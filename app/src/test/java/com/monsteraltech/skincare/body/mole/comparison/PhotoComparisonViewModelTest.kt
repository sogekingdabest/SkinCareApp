package com.monsteraltech.skincare.body.mole.comparison

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.analysis.comparison.LocalObservationImageDecoder
import com.monsteraltech.skincare.analysis.comparison.ObservationComparisonPreparer
import com.monsteraltech.skincare.analysis.comparison.PreparedObservationComparison
import com.monsteraltech.skincare.body.mole.comparison.PhotoComparisonViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.data.identity.ActiveProfile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoComparisonViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val profile = mockk<ActiveProfile> { every { ownerId } returns "yo" }
    private val images = mockk<LocalObservationImageDecoder>()
    private val preparer = mockk<ObservationComparisonPreparer>()
    private val repository = mockk<MoleReadRepository>()
    private val mole = MoleListEntry("m", "Lunar", "", "Torso", "", "", "", 0, 0, 0)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { images.decode(any()) } answers { mockk<Bitmap> { every { width } returns 800; every { height } returns 600 } }
        coEvery { preparer.prepare(any(), any()) } answers { measured(secondArg<MoleObservation>().id, 0.0, 0.0) }
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun measured(baselineId: String, shape: Double, color: Double) = PreparedObservationComparison.Ready(
        mockk<ObservationComparability.Comparable> { every { baselineObservationId } returns baselineId }, mockk(),
        LesionChangeMeasurements("v2", shape, color), LesionAlignment(0.5, 0.5, 0.5, 0.5, 1.0, 0.0, 0.1))

    private fun abstained(baselineId: String, reason: ObservationComparability.Reason) =
        PreparedObservationComparison.Abstained(ObservationComparability.NotComparable(reason, baselineId, detail = null))

    /** Más nueva cuanto mayor el número. */
    private fun photo(number: Int, risk: String = "LOW", metadata: Map<String, Any> = emptyMap(), evolution: Float? = null) = AnalysisData(
        id = "p$number", moleId = "m", imageUrl = "p$number.jpg", riskLevel = risk, abcdeScores = ABCDEScores(evolutionScore = evolution),
        createdAt = Instant.parse("2026-12-01T10:00:00Z").plusSeconds(86_400L * number), analysisMetadata = metadata)

    private fun comparedWith(id: String, shape: Double, color: Double) = mapOf(
        ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_MEASURED, ABCDEScores.EVOLUTION_BASELINE_KEY to id,
        ABCDEScores.EVOLUTION_SHAPE_CHANGE_KEY to shape, ABCDEScores.EVOLUTION_COLOR_CHANGE_KEY to color)

    @Test fun `volver a la pantalla no la vacia ni mide otra vez`() = runTest(dispatcher) {
        val model = opened(photo(2), photo(1))
        screen!!.cancel()
        advanceTimeBy(10_000)
        val states = mutableListOf<UiState>()
        backgroundScope.launch(dispatcher) { model.uiState.collect(states::add) }
        assertTrue(states.all { it is UiState.Ready && it.result != null })
        coVerify(exactly = 1) { preparer.prepare(any(), any()) }
        coVerify(exactly = 2) { repository.observeHistory("yo", "m", any()) }
    }

    private var screen: Job? = null

    private fun TestScope.opened(vararg photos: AnalysisData, photoId: String? = null): PhotoComparisonViewModel {
        every { repository.observeHistory("yo", "m", any()) } returns
            MutableStateFlow(AnalysisHistoryPage(mole, photos.toList(), photos.size))
        val model = PhotoComparisonViewModel(repository, profile, images, preparer,
            SavedStateHandle(mapOf("MOLE_ID" to "m", "ANALYSIS_ID" to photoId)), dispatcher)
        screen = backgroundScope.launch(dispatcher) { model.uiState.collect {} }
        model.start()
        return model
    }

    private val PhotoComparisonViewModel.ready get() = uiState.value as UiState.Ready
    private val PhotoComparisonViewModel.pair get() = ready.let { it.before.id to it.after.id }

    @Test fun `empieza por la ultima foto y la que se uso para compararla`() = runTest(dispatcher) {
        val last = photo(3, metadata = comparedWith("p1", 0.0, 0.0), evolution = 0f)
        assertEquals("p1" to "p3", opened(last, photo(2), photo(1)).pair)
        assertEquals("p2" to "p3", opened(photo(3), photo(2), photo(1)).pair)
    }

    @Test fun `la primera foto se compara con la siguiente`() = runTest(dispatcher) {
        assertEquals("p1" to "p2", opened(photo(3), photo(2), photo(1), photoId = "p1").pair)
    }

    @Test fun `la de antes siempre es mas antigua que la de despues`() = runTest(dispatcher) {
        val model = opened(photo(4), photo(3), photo(2), photo(1), photoId = "p3")
        assertEquals(listOf("p2", "p1"), model.ready.beforeOptions.map { it.id })
        assertEquals(listOf("p4", "p3"), model.ready.afterOptions.map { it.id })
        model.chooseBefore("p4")
        assertEquals("p2" to "p3", model.pair)
        model.chooseAfter("p4")
        model.chooseBefore("p1")
        assertEquals("p1" to "p4", model.pair)
        coVerify { preparer.prepare(any(), match { it.id == "p1" }) }
    }

    @Test fun `una pareja ya comparada ensena lo que se guardo y no otra medida`() = runTest(dispatcher) {
        coEvery { preparer.prepare(any(), any()) } returns measured("p1", 0.0, 0.0)
        val result = opened(photo(2, metadata = comparedWith("p1", 0.9, 0.9), evolution = 3f), photo(1)).ready.result!!
        assertTrue(result.fromSaved)
        assertEquals("Cambio claro de forma y color", result.change.title)
        assertEquals(NextStep.CONSULT_SOON, result.advice?.step)
        assertNotNull(result.overlay)
    }

    @Test fun `si al guardarla no se pudo comparar se intenta ahora`() = runTest(dispatcher) {
        val abstained = mapOf(ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
            ABCDEScores.EVOLUTION_REASON_KEY to "REGISTRATION_UNRELIABLE", ABCDEScores.EVOLUTION_BASELINE_KEY to "p1")
        val result = opened(photo(2, metadata = abstained), photo(1)).ready.result!!
        assertFalse(result.fromSaved)
        assertEquals("Sin cambios apreciables", result.change.title)
        assertNull(result.advice)
    }

    @Test fun `que dos fotos se parezcan no rebaja la recomendacion de consultar`() = runTest(dispatcher) {
        val result = opened(photo(2, risk = "HIGH"), photo(1)).ready.result!!
        assertEquals("Sin cambios apreciables", result.change.title)
        assertEquals(NextStep.CONSULT_SOON, result.advice?.step)
    }

    @Test fun `si no se pueden alinear dice por que y no las superpone`() = runTest(dispatcher) {
        coEvery { preparer.prepare(any(), any()) } returns abstained("p1", ObservationComparability.Reason.BASELINE_IMAGE_BLURRY)
        val result = opened(photo(2), photo(1)).ready.result!!
        assertNull(result.overlay)
        assertEquals("la foto anterior está desenfocada", result.overlayProblem)
        assertEquals("No se ha podido comparar", result.change.title)
    }

    @Test fun `una foto que no se puede leer no rompe la pantalla`() = runTest(dispatcher) {
        coEvery { images.decode("p2.jpg") } throws IOException("rota")
        val result = opened(photo(2), photo(1)).ready.result!!
        assertNull(result.overlay)
        assertEquals("No se ha podido comparar", result.change.title)
    }

    @Test fun `con una sola foto no hay nada que comparar`() = runTest(dispatcher) {
        assertTrue(opened(photo(1)).uiState.value is UiState.OnePhoto)
    }

    @Test fun `sin perfil no se leen fotos`() = runTest(dispatcher) {
        every { profile.ownerId } returns null
        assertEquals(UiState.Failed(authentication = true, missing = false), opened(photo(2), photo(1)).uiState.value)
    }
}
