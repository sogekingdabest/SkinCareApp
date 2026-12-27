package com.monsteraltech.skincare.analysis

import android.content.Context
import android.graphics.Bitmap
import com.monsteraltech.skincare.camera.CapturedPhotoDecoder
import androidx.lifecycle.ViewModelStore
import com.monsteraltech.skincare.data.identity.ActiveProfile
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.comparison.ObservationComparisonPreparer
import com.monsteraltech.skincare.analysis.comparison.PreparedObservationComparison
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.LesionRegistrationMetrics
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.body.mole.domain.usecase.GetBaselineObservationUseCase
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisResultViewModelTest {

    private var savedReceipt: MoleRepository.CurrentAnalysis? = null
    private lateinit var context: Context
    private lateinit var moleRepository: MoleRepository
    private lateinit var activeProfile: ActiveProfile
    private lateinit var getBaselineObservation:
        GetBaselineObservationUseCase
    private lateinit var comparisonPreparer:
        ObservationComparisonPreparer
    private lateinit var viewModel: AnalysisResultViewModel
    private lateinit var decoder: CapturedPhotoDecoder
    private lateinit var runner: ImageAnalysisRunner

    @Before
    fun setUp() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        context = mockk(relaxed = true)
        moleRepository = mockk()
        activeProfile = mockk()
        getBaselineObservation = mockk()
        comparisonPreparer = mockk()
        runner = mockk(relaxed = true)
        decoder = mockk()
        coEvery { decoder.decode(any(), any()) } returns null
        every { activeProfile.ownerId } returns "user-1"
        every { activeProfile.requireOwnerId() } returns "user-1"
        savedReceipt = null
        coEvery { moleRepository.findSavedCapture(any()) } coAnswers { savedReceipt }
        coEvery { moleRepository.getMoleById(any(), any()) } coAnswers { Result.success(MoleData(id = arg(1))) }
        coEvery { moleRepository.getPendingConsultation(any(), any()) } returns Result.success(null)
        viewModel = newViewModel()
    }

    private fun newViewModel() = AnalysisResultViewModel(
        context,
        SaveAnalyzedCapture(context, moleRepository, AnalysisRecordFactory(AnalysisReportFormatter())),
        activeProfile,
        getBaselineObservation,
        comparisonPreparer,
        UnconfinedTestDispatcher(),
        runner,
        decoder
    )

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun abcdeResult(totalScore: Float = 4f) = ABCDEAnalyzerOpenCV.ABCDEResult(
        asymmetryScore = 1f,
        borderScore = 2f,
        colorScore = 1f,
        totalScore = totalScore,
        riskLevel = ABCDEAnalyzerOpenCV.RiskLevel.LOW,
        details = ABCDEAnalyzerOpenCV.ABCDEDetails(
            asymmetryDetails = ABCDEAnalyzerOpenCV.AsymmetryDetails(0f, 0f, "test"),
            borderDetails = ABCDEAnalyzerOpenCV.BorderDetails(0f, 0, "test"),
            colorDetails = ABCDEAnalyzerOpenCV.ColorDetails(emptyList(), 1, false, false, "test"),
            diameterDetails = ABCDEAnalyzerOpenCV.DiameterDetails.Uncalibrated(0f, 0)
        )
    )

    private fun combinedResult() = MelanomaAIDetector.CombinedAnalysisResult(
        aiProbability = 0.3f,
        aiRiskLevel = MelanomaAIDetector.RiskLevel.LOW,
        aiConfidence = 0.8f,
        abcdeResult = abcdeResult(),
        combinedScore = 0.35f,
        combinedRiskLevel = MelanomaAIDetector.RiskLevel.LOW,
        recommendation = "vigilar",
        shouldMonitor = true,
        urgencyLevel = MelanomaAIDetector.UrgencyLevel.MONITOR,
        explanations = listOf("explicación")
    )

    /** Fija photoFile con una decodificación ausente y siembra un resultado completo. */
    private fun seedReadyState() {
        viewModel.startAnalysis("foto-inexistente.jpg", isFrontCamera = false)
        viewModel.handleAnalysisCompleted(AnalysisOutcome.Complete(combinedResult()))
    }

    @Test
    fun `el consejo que el lunar tiene pendiente ya se conoce cuando llega el resultado`() = runTest {
        val pending = Consultation("foto", java.time.Instant.EPOCH, Advice(NextStep.CONSULT_SOON), seenAt = null, listOf("foto"))
        coEvery { moleRepository.getPendingConsultation("user-1", "lunar") } returns Result.success(pending)
        coEvery { getBaselineObservation(any()) } returns Result.success(null)

        viewModel.startAnalysis("foto-inexistente.jpg", isFrontCamera = false, targetMoleId = "lunar")

        assertEquals(pending, viewModel.pendingConsultation)
    }

    @Test
    fun `un lunar nuevo no busca consejos pendientes`() = runTest {
        seedReadyState()

        assertNull(viewModel.pendingConsultation)
        coVerify(exactly = 0) { moleRepository.getPendingConsultation(any(), any()) }
    }

    @Test
    fun `guardar sin usuario emite validacion de login`() = runTest {
        every { activeProfile.ownerId } returns null
        seedReadyState()

        viewModel.saveAsNewMole("Título", "", "Torso", "#FFFFC90E", null)

        assertEquals(
            AnalysisResultViewModel.Event.ValidationFailed(R.string.save_validation_login),
            viewModel.events.first()
        )
        coVerify(exactly = 0) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `guardar sin titulo emite validacion de titulo`() = runTest {
        seedReadyState()

        viewModel.saveAsNewMole("", "", "Torso", "#FFFFC90E", null)

        assertEquals(
            AnalysisResultViewModel.Event.ValidationFailed(R.string.save_validation_title),
            viewModel.events.first()
        )
    }

    @Test
    fun `guardar sin parte del cuerpo emite su validacion`() = runTest {
        seedReadyState()

        viewModel.saveAsNewMole("Título", "", "", null, null)

        assertEquals(
            AnalysisResultViewModel.Event.ValidationFailed(R.string.save_validation_body_part),
            viewModel.events.first()
        )
    }

    @Test
    fun `guardar sin analisis listo emite fallo`() = runTest {
        // Sin seedReadyState: el estado no es Ready.
        viewModel.saveAsNewMole("Título", "", "Torso", "#FFFFC90E", null)

        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.analysis_complete_required), viewModel.events.first())
    }

    @Test
    fun `un parcial conserva el componente real y bloquea ambos tipos de guardado`() = runTest {
        seedReadyState()
        val partial = AnalysisOutcome.Partial(
            AnalysisSignal.Unavailable(AnalysisSignal.Reason.ERROR, "IA no disponible"),
            AnalysisSignal.Available(abcdeResult())
        )
        viewModel.handleAnalysisCompleted(partial)
        assertEquals(AnalysisResultViewModel.AnalysisState.Partial(partial), viewModel.analysisState.value)

        viewModel.saveAsNewMole("Título", "", "Torso", null, null)
        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.analysis_complete_required), viewModel.events.first())
        viewModel.saveToExistingMole("m-1", "", "", "Torso", null, null)
        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.analysis_complete_required), viewModel.events.first())
        coVerify(exactly = 0) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { moleRepository.saveAnalysisToMole(any(), any(), any(), any()) }
    }

    @Test
    fun `un fallo total sustituye el resultado y no permite guardar`() = runTest {
        seedReadyState()
        viewModel.handleAnalysisCompleted(AnalysisOutcome.Failed(AnalysisError.Timeout))
        assertTrue(viewModel.analysisState.value is AnalysisResultViewModel.AnalysisState.Failed)
        viewModel.saveAsNewMole("Título", "", "Torso", null, null)
        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.analysis_complete_required), viewModel.events.first())
        coVerify(exactly = 0) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `el resultado del runner inyectado llega a Ready una sola vez`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        val outcome = AnalysisOutcome.Complete(combinedResult())
        coEvery { runner.processImage(any(), any(), any(), any()) } returns outcome
        viewModel.startAnalysis("foto.jpg", false)
        viewModel.startAnalysis("foto.jpg", false)
        assertEquals(AnalysisResultViewModel.AnalysisState.Ready(outcome.result), viewModel.analysisState.value)
        coVerify(exactly = 1) { runner.processImage(bitmap, EvolutionAssessment.NotRequested, any(), any()) }
        coVerify(exactly = 1) { decoder.decode("foto.jpg", false) }
    }

    @Test
    fun `una foto entregada despues de cancelar se libera sin ejecutar los motores`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", true) } coAnswers {
            viewModel.cancelAnalysis()
            bitmap
        }
        viewModel.startAnalysis("foto.jpg", true)
        assertEquals(AnalysisResultViewModel.AnalysisState.Cancelled, viewModel.analysisState.value)
        assertEquals(null, viewModel.capturedBitmap.value)
        verify(exactly = 1) { bitmap.recycle() }
        coVerify(exactly = 0) { runner.processImage(any(), any(), any(), any()) }
    }

    @Test
    fun `la foto se conserva para la UI y se libera al destruir el ViewModel`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        coEvery { runner.processImage(any(), any(), any(), any()) } returns AnalysisOutcome.Complete(combinedResult())
        viewModel.startAnalysis("foto.jpg", false)
        assertEquals(bitmap, viewModel.capturedBitmap.value)
        verify(exactly = 0) { bitmap.recycle() }
        ViewModelStore().apply { put("analysis", viewModel); clear() }
        assertEquals(null, viewModel.capturedBitmap.value)
        verify(exactly = 1) { bitmap.recycle() }
        verify(exactly = 1) { runner.close() }
    }

    @Test
    fun `cancelar detiene el trabajo y descarta progreso y resultados tardios`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        var stopped = false
        lateinit var progress: (AnalysisProgress) -> Unit
        coEvery { runner.processImage(any(), any(), any(), any()) } coAnswers {
            progress = arg(3)
            try { awaitCancellation() } finally { stopped = true }
        }
        viewModel.startAnalysis("foto.jpg", false)
        assertTrue(viewModel.isProcessing)
        viewModel.cancelAnalysis()
        assertTrue(stopped)
        assertEquals(AnalysisResultViewModel.Event.AnalysisCancelled, viewModel.events.first())
        progress(AnalysisProgress(ProcessingStage.FINALIZING, 100, "finalizado"))
        viewModel.handleAnalysisCompleted(AnalysisOutcome.Complete(combinedResult()))
        assertEquals(AnalysisResultViewModel.AnalysisState.Cancelled, viewModel.analysisState.value)
        viewModel.saveAsNewMole("Título", "", "Torso", null, null)
        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.analysis_complete_required), viewModel.events.first())
    }

    @Test
    fun `cancelar durante la carga de observacion tambien cancela el trabajo`() = runTest {
        var stopped = false
        coEvery { getBaselineObservation("m-1") } coAnswers {
            try { awaitCancellation() } finally { stopped = true }
        }
        viewModel.startAnalysis("foto.jpg", false, "m-1")
        viewModel.cancelAnalysis()
        assertTrue(stopped)
        assertEquals(AnalysisResultViewModel.AnalysisState.Cancelled, viewModel.analysisState.value)
        coVerify(exactly = 0) { runner.processImage(any(), any(), any(), any()) }
    }

    @Test
    fun `un motor que transforma cancelacion en error no cambia el estado cancelado`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        coEvery { runner.processImage(any(), any(), any(), any()) } coAnswers {
            try { awaitCancellation() } catch (_: CancellationException) { throw IllegalStateException("late failure") }
        }
        viewModel.startAnalysis("foto.jpg", false)
        viewModel.cancelAnalysis()
        assertEquals(AnalysisResultViewModel.AnalysisState.Cancelled, viewModel.analysisState.value)
    }

    @Test
    fun `al destruir el ViewModel se cancela antes de cerrar el motor`() = runTest {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        var stopped = false
        coEvery { runner.processImage(any(), any(), any(), any()) } coAnswers {
            try { awaitCancellation() } finally { stopped = true }
        }
        every { runner.close() } answers { assertTrue(stopped) }
        val store = ViewModelStore()
        store.put("analysis", viewModel)
        viewModel.startAnalysis("foto.jpg", false)
        store.clear()
        verify(exactly = 1) { runner.close() }
    }

    @Test
    fun `guardado correcto permanece observable sin consumidor de eventos`() = runTest {
        seedReadyState()
        coEvery {
            moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            val record = arg<com.monsteraltech.skincare.body.mole.model.AnalysisData>(6)
            val mole = MoleData(id = record.moleId)
            savedReceipt = MoleRepository.CurrentAnalysis(mole, record)
            Result.success(mole)
        }

        viewModel.saveAsNewMole("Título", "desc", "Torso", "#FFFFC90E", null)

        assertEquals(savedReceipt!!.mole.id, viewModel.savedCapture.value!!.moleId)
        assertEquals(false, viewModel.isSaving.value)
    }

    @Test
    fun `el guardado incluye los valores ABCDE del usuario en los metadatos`() = runTest {
        seedReadyState()
        coEvery {
            moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            val record = arg<com.monsteraltech.skincare.body.mole.model.AnalysisData>(6)
            val mole = MoleData(id = record.moleId)
            savedReceipt = MoleRepository.CurrentAnalysis(mole, record)
            Result.success(mole)
        }

        viewModel.saveAsNewMole(
            "Título", "", "Torso", "#FFFFC90E",
            userInput = UserAbcdeInput(asymmetry = 1.5f, border = 3f)
        )
        assertTrue(viewModel.savedCapture.value != null)

        coVerify {
            moleRepository.saveMoleWithAnalysis(
                any(), any(), any(), any(), any(), any(),
                match { analysisData ->
                    analysisData.analysisMetadata["userAsymmetry"] == 1.5f &&
                            analysisData.analysisMetadata.containsKey("userTotal") &&
                            analysisData.analysisMetadata["analysisStatus"] == "COMPLETE" &&
                            analysisData.analysisMetadata["aiAvailable"] == true &&
                            analysisData.analysisMetadata["abcdeAvailable"] == true &&
                            analysisData.riskLevel == "LOW"
                }
            )
        }
    }

    @Test
    fun `asociar a un lunar existente expone el destino confirmado por Room`() = runTest {
        seedReadyState()
        coEvery {
            moleRepository.saveAnalysisToMole(any(), any(), any(), any())
        } coAnswers {
            val record = arg<com.monsteraltech.skincare.body.mole.model.AnalysisData>(2)
            savedReceipt = MoleRepository.CurrentAnalysis(MoleData(id = record.moleId), record)
            Result.success(Unit)
        }

        viewModel.saveToExistingMole(
            mole = MoleData(id = "m-1", title = "Lunar hombro"),
            title = "", description = "", bodyPart = "", bodyPartColorCode = null, userInput = null
        )

        assertEquals("m-1", viewModel.savedCapture.value!!.moleId)
        assertEquals(false, viewModel.savedCapture.value!!.adviceToShow)
    }

    @Test
    fun `al asociar a un lunar con una consulta de otra foto pendiente se avisa despues de guardar`() = runTest {
        val id = "6e465812-dd0a-47da-b4cb-bb945cc40119"
        savedReceipt = MoleRepository.CurrentAnalysis(MoleData(id = "m-1"),
            com.monsteraltech.skincare.body.mole.model.AnalysisData(id = id, moleId = "m-1"))
        fun adviceToShow(pending: Result<Consultation?>, knownFromTheStart: Boolean = false): Boolean {
            coEvery { moleRepository.getPendingConsultation("user-1", "m-1") } returns pending
            val model = newViewModel()
            model.startAnalysis("missing.jpg", false, targetMoleId = "m-1".takeIf { knownFromTheStart }, captureId = id)
            return model.savedCapture.value!!.adviceToShow
        }
        fun from(photo: String) = Result.success(
            Consultation(photo, java.time.Instant.EPOCH, Advice(NextStep.CONSULT_SOON), seenAt = null, listOf(photo)))

        assertEquals(true, adviceToShow(from("otra foto")))
        // Lo que pide esta misma foto ya lo dijo el resultado, y lo de un lunar ya elegido, también.
        assertEquals(false, adviceToShow(from(id)))
        assertEquals(false, adviceToShow(from("otra foto"), knownFromTheStart = true))
        // La foto ya está guardada: no poder leerlo no es un fallo al guardar.
        assertEquals(false, adviceToShow(Result.failure(IllegalStateException("sin leer"))))
    }

    @Test
    fun `un fallo del repositorio emite SaveFailed con el detalle`() = runTest {
        seedReadyState()
        coEvery {
            moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any())
        } returns Result.failure(IllegalStateException("sin conexión"))

        viewModel.saveAsNewMole("Título", "", "Torso", "#FFFFC90E", null)

        assertEquals(
            AnalysisResultViewModel.Event.SaveFailed("sin conexión"),
            viewModel.events.first()
        )
        assertEquals(false, viewModel.isSaving.value)
    }

    @Test
    fun `startAnalysis es idempotente frente a recreaciones`() = runTest {
        viewModel.startAnalysis("foto.jpg", false)
        val firstState = viewModel.analysisState.value
        viewModel.startAnalysis("foto.jpg", false)

        // El segundo intento no relanza nada: el estado no cambia.
        assertEquals(firstState, viewModel.analysisState.value)
    }

    @Test
    fun `si la imagen no se puede decodificar el estado es Failed`() = runTest {
        viewModel.startAnalysis("no-existe.jpg", false)

        assertTrue(viewModel.analysisState.value is AnalysisResultViewModel.AnalysisState.Failed)
    }

    @Test
    fun `un lunar nuevo no intenta cargar observacion base`() =
        runTest {
            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = null
            )

            assertEquals(
                AnalysisResultViewModel.BaselineObservationState.NewMole,
                viewModel.baselineObservationState.value
            )
            coVerify(exactly = 0) {
                getBaselineObservation(any())
            }
        }

    @Test
    fun `un lunar existente expone la observacion base correcta`() =
        runTest {
            val expected =
                MoleObservation(
                    id = "obs-1",
                    moleId = "m-1",
                    imageReference = "imagenes/m-1.jpg",
                    capturedAtEpochMillis = 1234L
                )
            coEvery {
                getBaselineObservation("m-1")
            } returns Result.success(expected)

            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = "m-1"
            )

            assertEquals(
                AnalysisResultViewModel.BaselineObservationState.Available(
                    expected
                ),
                viewModel.baselineObservationState.value
            )
            coVerify(exactly = 1) {
                getBaselineObservation("m-1")
            }
        }

    private val baselineObservation = MoleObservation(
        id = "obs-1",
        moleId = "m-1",
        imageReference = "imagenes/m-1.jpg",
        capturedAtEpochMillis = 1234L
    )

    private val comparableAssessment = ObservationImageMetrics(
        width = 1024,
        height = 768,
        brightness = 120f,
        isOptimalLighting = true,
        isOverexposed = false,
        isUnderexposed = false,
        sharpness = 100.0,
        isBlurry = false
    ).let { metrics ->
        ObservationComparability.Comparable(
            baselineObservationId = baselineObservation.id,
            baselineMetrics = metrics,
            currentMetrics = metrics
        )
    }

    private val alignment = LesionAlignment(
        baselineCenterX = 0.5, baselineCenterY = 0.5, currentCenterX = 0.52, currentCenterY = 0.48,
        scale = 1.03, clockwiseDegrees = 2.0, currentAreaFraction = 0.13
    )

    private val registrationMetrics = LesionRegistrationMetrics(
        algorithmVersion = "test-v1",
        baselineAreaFraction = 0.12,
        currentAreaFraction = 0.13,
        originalCentroidDistance = 0.04,
        appliedScale = 1.03,
        appliedRotationDegrees = 2.0,
        alignedMaskIou = 0.82
    )

    private val registeredChanges = LesionChangeMeasurements(
        algorithmVersion = "test-change-v1",
        shapeChange = 0.18,
        colorChange = 0.12
    )

    private fun registrationUnreliable() = PreparedObservationComparison.Abstained(
        ObservationComparability.NotComparable(
            reason = ObservationComparability.Reason.REGISTRATION_UNRELIABLE,
            baselineObservationId = baselineObservation.id,
            detail = "iou=0.2"
        )
    )

    @Test
    fun `una pareja comparable queda preparada con sus cambios medidos`() =
        runTest {
            val currentBitmap = mockk<Bitmap>()
            coEvery {
                getBaselineObservation("m-1")
            } returns Result.success(baselineObservation)
            coEvery {
                comparisonPreparer.prepare(currentBitmap, baselineObservation)
            } returns PreparedObservationComparison.Ready(
                assessment = comparableAssessment,
                registrationMetrics = registrationMetrics,
                changes = registeredChanges,
                alignment = alignment
            )

            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = "m-1"
            )
            viewModel.prepareComparison(currentBitmap, "m-1")

            assertEquals(
                AnalysisResultViewModel.ComparisonPreparationState.Ready(
                    assessment = comparableAssessment,
                    registrationMetrics = registrationMetrics,
                    changes = registeredChanges
                ),
                viewModel.comparisonPreparationState.value
            )
            coVerify(exactly = 1) {
                comparisonPreparer.prepare(currentBitmap, baselineObservation)
            }
        }

    @Test
    fun `sin imagen base la comparacion se abstiene y no invoca el preparador`() =
        runTest {
            val currentBitmap = mockk<Bitmap>()
            coEvery {
                getBaselineObservation("m-1")
            } returns Result.success(null)

            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = "m-1"
            )
            viewModel.prepareComparison(currentBitmap, "m-1")

            val state = viewModel.comparisonPreparationState.value
            assertTrue(
                state is
                    AnalysisResultViewModel.ComparisonPreparationState.Abstained
            )
            assertEquals(
                ObservationComparability.Reason.NO_BASELINE,
                (
                    state as
                        AnalysisResultViewModel.ComparisonPreparationState.Abstained
                    ).assessment.reason
            )
            coVerify(exactly = 0) {
                comparisonPreparer.prepare(any(), any())
            }
        }

    @Test
    fun `un registro no fiable nunca expone la pareja como preparada`() =
        runTest {
            val currentBitmap = mockk<Bitmap>()
            coEvery {
                getBaselineObservation("m-1")
            } returns Result.success(baselineObservation)
            coEvery {
                comparisonPreparer.prepare(currentBitmap, baselineObservation)
            } returns registrationUnreliable()

            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = "m-1"
            )
            viewModel.prepareComparison(currentBitmap, "m-1")

            assertEquals(
                AnalysisResultViewModel.ComparisonPreparationState.Abstained(
                    registrationUnreliable().assessment
                ),
                viewModel.comparisonPreparationState.value
            )
        }

    @Test
    fun `un fallo inesperado del preparador se abstiene con la observacion base`() =
        runTest {
            val currentBitmap = mockk<Bitmap>()
            coEvery {
                getBaselineObservation("m-1")
            } returns Result.success(baselineObservation)
            coEvery {
                comparisonPreparer.prepare(currentBitmap, baselineObservation)
            } throws IllegalStateException("decodificación")

            viewModel.startAnalysis(
                "no-existe.jpg",
                false,
                targetMoleId = "m-1"
            )
            viewModel.prepareComparison(currentBitmap, "m-1")

            val state = viewModel.comparisonPreparationState.value
                as AnalysisResultViewModel.ComparisonPreparationState.Abstained
            assertEquals(
                ObservationComparability.Reason.BASELINE_IMAGE_UNREADABLE,
                state.assessment.reason
            )
            assertEquals(baselineObservation.id, state.assessment.baselineObservationId)
        }

    /**
     * Analiza una captura de un lunar existente y devuelve el criterio E que
     * recibe el análisis de imagen. A–D deben completarse en todos los casos.
     */
    private fun evolutionSentToAnalysis(): EvolutionAssessment {
        val bitmap = mockk<Bitmap>(relaxed = true)
        coEvery { decoder.decode("foto.jpg", false) } returns bitmap
        coEvery { getBaselineObservation("m-1") } returns Result.success(baselineObservation)
        val evolution = slot<EvolutionAssessment>()
        val outcome = AnalysisOutcome.Complete(combinedResult())
        coEvery { runner.processImage(bitmap, capture(evolution), any(), any()) } returns outcome

        viewModel.startAnalysis("foto.jpg", false, targetMoleId = "m-1")

        assertEquals(AnalysisResultViewModel.AnalysisState.Ready(outcome.result), viewModel.analysisState.value)
        return evolution.captured
    }

    @Test
    fun `una pareja comparable llega al analisis con la evolucion medida sobre el registro`() {
        coEvery { comparisonPreparer.prepare(any(), baselineObservation) } returns
            PreparedObservationComparison.Ready(comparableAssessment, registrationMetrics, registeredChanges, alignment)

        val evolution = evolutionSentToAnalysis()

        assertEquals(EvolutionAssessment.Measured(baselineObservation.id, registeredChanges), evolution)
        // 0,18 de forma y 0,12 de color quedan dentro del margen de ruido: E = 0 medida, no nula.
        assertEquals(0f, evolution.score)
    }

    @Test
    fun `una pareja no comparable llega al analisis como abstencion tipada sin puntuacion`() {
        val notComparable = ObservationComparability.NotComparable(
            reason = ObservationComparability.Reason.CURRENT_IMAGE_BLURRY,
            baselineObservationId = baselineObservation.id
        )
        coEvery { comparisonPreparer.prepare(any(), baselineObservation) } returns
            PreparedObservationComparison.Abstained(notComparable)

        val evolution = evolutionSentToAnalysis()

        assertEquals(EvolutionAssessment.Abstained(notComparable), evolution)
        assertNull(evolution.score)
    }

    @Test
    fun `un registro fallido llega al analisis como abstencion tipada sin puntuacion`() {
        coEvery { comparisonPreparer.prepare(any(), baselineObservation) } returns registrationUnreliable()

        val evolution = evolutionSentToAnalysis()

        assertEquals(EvolutionAssessment.Abstained(registrationUnreliable().assessment), evolution)
        assertNull(evolution.score)
    }

    @Test
    fun `un fallo del preparador no impide analizar A-D y se abstiene en E`() {
        coEvery { comparisonPreparer.prepare(any(), baselineObservation) } throws IllegalStateException("decodificación")

        val evolution = evolutionSentToAnalysis() as EvolutionAssessment.Abstained

        assertEquals(ObservationComparability.Reason.BASELINE_IMAGE_UNREADABLE, evolution.assessment.reason)
        assertNull(evolution.score)
    }
    @Test fun `un proceso nuevo recupera el recibo aunque ya no exista la imagen`() = runTest {
        val id = "6e465812-dd0a-47da-b4cb-bb945cc40119"
        savedReceipt = MoleRepository.CurrentAnalysis(MoleData(id = "already-saved"),
            com.monsteraltech.skincare.body.mole.model.AnalysisData(id = id, moleId = "already-saved"))
        viewModel.startAnalysis("missing.jpg", false, captureId = id)
        assertEquals("already-saved", viewModel.savedCapture.value!!.moleId)
        coVerify(exactly = 0) { decoder.decode(any(), any()) }
        coVerify(exactly = 0) { runner.processImage(any(), any(), any(), any()) }
        coVerify(exactly = 0) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun `cambiar el perfil invalida el guardado de la captura cargada`() = runTest {
        seedReadyState()
        every { activeProfile.ownerId } returns "another"
        viewModel.saveAsNewMole("Fixture", "", "Torso", null, null)
        assertEquals(AnalysisResultViewModel.Event.ValidationFailed(R.string.save_validation_login), viewModel.events.first())
        coVerify(exactly = 0) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun `un doble click y un reintento despues del exito no duplican el guardado`() = runTest {
        seedReadyState()
        val response = kotlinx.coroutines.CompletableDeferred<Result<MoleData>>()
        coEvery { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            val record = arg<com.monsteraltech.skincare.body.mole.model.AnalysisData>(6)
            val result = response.await()
            savedReceipt = MoleRepository.CurrentAnalysis(result.getOrThrow(), record)
            result
        }
        repeat(2) { viewModel.saveAsNewMole("Fixture", "", "Torso", null, null) }
        coVerify(exactly = 1) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
        response.complete(Result.success(MoleData(id = "saved")))
        viewModel.saveAsNewMole("Fixture", "", "Torso", null, null)
        coVerify(exactly = 1) { moleRepository.saveMoleWithAnalysis(any(), any(), any(), any(), any(), any(), any()) }
        assertEquals("saved", viewModel.savedCapture.value!!.moleId)
    }

    @Test fun `un recibo confirmado precede a una cancelacion antigua al restaurar`() = runTest {
        val id = "8933e667-b2e0-4e4d-9d3c-59b229af7b25"
        savedReceipt = MoleRepository.CurrentAnalysis(MoleData(id = "committed"),
            com.monsteraltech.skincare.body.mole.model.AnalysisData(id = id, moleId = "committed"))
        val restored = AnalysisResultViewModel(context,
            SaveAnalyzedCapture(context, moleRepository, AnalysisRecordFactory(AnalysisReportFormatter())),
            activeProfile, getBaselineObservation, comparisonPreparer, UnconfinedTestDispatcher(), runner, decoder,
            androidx.lifecycle.SavedStateHandle(mapOf("analysisCancelled" to true)))
        restored.startAnalysis("missing.jpg", false, captureId = id)
        assertEquals("committed", restored.savedCapture.value!!.moleId)
        coVerify(exactly = 0) { decoder.decode(any(), any()) }
    }

}
