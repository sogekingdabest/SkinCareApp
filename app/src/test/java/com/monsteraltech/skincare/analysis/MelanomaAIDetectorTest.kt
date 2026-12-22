package com.monsteraltech.skincare.analysis

import android.content.Context
import android.content.res.AssetManager
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.FileNotFoundException

class MelanomaAIDetectorTest {

    private lateinit var detector: MelanomaAIDetector

    @Before
    fun setUp() {
        // Modelo ausente explícitamente: no se intenta inicializar el runtime
        // nativo de Android en estos tests JVM de combinación de resultados.
        val context = mockk<Context>()
        val assets = mockk<AssetManager>()
        every { context.assets } returns assets
        every { assets.open(any()) } throws FileNotFoundException("Test descriptor unavailable")
        every { assets.openFd(any()) } throws FileNotFoundException("Test model unavailable")
        detector = MelanomaAIDetector(context)
    }

    private fun abcdeResult(
        totalScore: Float = 0f,
        asymmetry: Float = 0f,
        border: Float = 0f,
        color: Float = 1f,
        evolution: EvolutionAssessment = EvolutionAssessment.NotRequested,
        hasBlueWhite: Boolean = false,
        hasRedBlue: Boolean = false,
        borderIrregularity: Float = 0f
    ) = ABCDEAnalyzerOpenCV.ABCDEResult(
        asymmetryScore = asymmetry,
        borderScore = border,
        colorScore = color,
        totalScore = totalScore,
        riskLevel = ABCDEAnalyzerOpenCV.RiskLevel.LOW,
        details = ABCDEAnalyzerOpenCV.ABCDEDetails(
            asymmetryDetails = ABCDEAnalyzerOpenCV.AsymmetryDetails(0f, 0f, "test"),
            borderDetails = ABCDEAnalyzerOpenCV.BorderDetails(borderIrregularity, 0, "test"),
            colorDetails = ABCDEAnalyzerOpenCV.ColorDetails(
                emptyList(), 1, hasBlueWhite, hasRedBlue, "test"
            ),
            diameterDetails = ABCDEAnalyzerOpenCV.DiameterDetails.Uncalibrated(180f, 25_000)
        ),
        evolution = evolution
    )

    private fun measured(shape: Double, colour: Double) = EvolutionAssessment.Measured(
        baselineObservationId = "obs-0",
        changes = LesionChangeMeasurements("test-change-v1", shapeChange = shape, colorChange = colour)
    )

    @Test
    fun `runInference lanza AIModelError cuando el modelo no esta disponible`() {
        // Antes este caso devolvía silenciosamente probabilidad 0.1 y riesgo MUY BAJO:
        // un fallo técnico se presentaba como resultado tranquilizador.
        assertThrows(AnalysisError.AIModelError::class.java) {
            detector.runInference(mockk(relaxed = true))
        }
    }

    @Test
    fun `probabilidad baja y ABCDE benigno dan riesgo muy bajo`() {
        val result = detector.combineResults(
            probability = 0.1f,
            riskLevel = MelanomaAIDetector.RiskLevel.VERY_LOW,
            confidence = 0.9f,
            abcdeResult = abcdeResult(totalScore = 1f)
        )
        assertEquals(MelanomaAIDetector.RiskLevel.VERY_LOW, result.combinedRiskLevel)
        assertEquals(MelanomaAIDetector.UrgencyLevel.ROUTINE, result.urgencyLevel)
    }

    @Test
    fun `probabilidad alta y ABCDE maligno dan riesgo alto o muy alto`() {
        val result = detector.combineResults(
            probability = 0.9f,
            riskLevel = MelanomaAIDetector.RiskLevel.VERY_HIGH,
            confidence = 0.95f,
            abcdeResult = abcdeResult(totalScore = 10f, border = 6f)
        )
        assertTrue(
            "Esperaba HIGH o VERY_HIGH, fue ${result.combinedRiskLevel}",
            result.combinedRiskLevel == MelanomaAIDetector.RiskLevel.HIGH ||
                    result.combinedRiskLevel == MelanomaAIDetector.RiskLevel.VERY_HIGH
        )
    }

    @Test
    fun `el velo azul-blanquecino amplifica la puntuacion combinada`() {
        val base = detector.combineResults(
            probability = 0.4f,
            riskLevel = MelanomaAIDetector.RiskLevel.MEDIUM,
            confidence = 0.7f,
            abcdeResult = abcdeResult(totalScore = 4f)
        )
        val withVeil = detector.combineResults(
            probability = 0.4f,
            riskLevel = MelanomaAIDetector.RiskLevel.MEDIUM,
            confidence = 0.7f,
            abcdeResult = abcdeResult(totalScore = 4f, hasBlueWhite = true)
        )
        assertTrue(withVeil.combinedScore > base.combinedScore)
    }

    @Test
    fun `varios factores criticos elevan la urgencia a URGENT`() {
        val result = detector.combineResults(
            probability = 0.5f,
            riskLevel = MelanomaAIDetector.RiskLevel.MEDIUM,
            confidence = 0.7f,
            abcdeResult = abcdeResult(
                totalScore = 6f,
                border = 6f,
                hasBlueWhite = true,
                hasRedBlue = true
            )
        )
        assertEquals(MelanomaAIDetector.UrgencyLevel.URGENT, result.urgencyLevel)
    }

    @Test
    fun `una evolucion maxima solo multiplica la combinada una vez`() {
        val strongChange = measured(shape = 0.6, colour = 0.7)
        val withoutComparison = detector.combineResults(
            0.4f, MelanomaAIDetector.RiskLevel.MEDIUM, 0.7f, abcdeResult(totalScore = 4f)
        )
        val result = detector.combineResults(
            0.4f, MelanomaAIDetector.RiskLevel.MEDIUM, 0.7f, abcdeResult(totalScore = 4f, evolution = strongChange)
        )

        assertEquals(3f, result.abcdeResult.evolutionScore)
        // 0,6·IA + 0,4·total/11,9, y después ×1,3 por E = 3; ningún otro ajuste.
        val expected = (0.4f * 0.6f + 4f / AbcdeScoring.COMBINED_NORMALIZATION * 0.4f) * 1.3f
        assertEquals(expected, result.combinedScore, 1e-6f)
        assertEquals(withoutComparison.combinedScore * 1.3f, result.combinedScore, 1e-6f)
    }

    @Test
    fun `la evolucion no cuenta como factor critico de urgencia`() {
        val twoFactors = abcdeResult(totalScore = 1f, hasBlueWhite = true, hasRedBlue = true)
        val withoutComparison = detector.combineResults(0.1f, MelanomaAIDetector.RiskLevel.VERY_LOW, 0.9f, twoFactors)
        val result = detector.combineResults(
            0.1f, MelanomaAIDetector.RiskLevel.VERY_LOW, 0.9f,
            twoFactors.copy(evolution = measured(shape = 0.4, colour = 0.4))
        )

        assertEquals(2f, result.abcdeResult.evolutionScore)
        // Con E como tercer factor crítico la urgencia pasaría a URGENT.
        assertEquals(withoutComparison.urgencyLevel, result.urgencyLevel)
        assertEquals(withoutComparison.combinedScore, result.combinedScore, 0f)
    }

    @Test
    fun `la puntuacion combinada esta acotada a 1`() {
        val result = detector.combineResults(
            probability = 1.0f,
            riskLevel = MelanomaAIDetector.RiskLevel.VERY_HIGH,
            confidence = 0.95f,
            abcdeResult = abcdeResult(
                totalScore = 12f,
                hasBlueWhite = true,
                evolution = measured(shape = 0.6, colour = 0.7),
                borderIrregularity = 0.5f
            )
        )
        assertTrue(result.combinedScore <= 1f)
        assertEquals(MelanomaAIDetector.RiskLevel.VERY_HIGH, result.combinedRiskLevel)
        assertEquals(MelanomaAIDetector.UrgencyLevel.URGENT, result.urgencyLevel)
    }

    @Test
    fun `una evolucion medida activa el seguimiento aunque no haya cambios`() {
        val result = detector.combineResults(
            probability = 0.05f,
            riskLevel = MelanomaAIDetector.RiskLevel.VERY_LOW,
            confidence = 0.9f,
            abcdeResult = abcdeResult(totalScore = 1f, evolution = measured(shape = 0.2, colour = 0.1))
        )
        // Sin cambios por encima del ruido: E = 0 medida, que también se sigue y se explica.
        assertEquals(0f, result.abcdeResult.evolutionScore)
        assertTrue(result.shouldMonitor)
        val evolutionLine = result.explanations.single { it.contains("Evolución") }
        assertTrue(evolutionLine, evolutionLine.contains("Tamaño no comparado"))
    }

    @Test
    fun `la recomendacion guardada es la misma que se muestra`() {
        val result = detector.combineResults(
            0.1f, MelanomaAIDetector.RiskLevel.VERY_LOW, 0.9f,
            abcdeResult(totalScore = 1f, evolution = measured(shape = 0.6, colour = 0.7))
        )
        // Un cambio claro pide cita aunque la puntuación de esta foto sea la más baja.
        assertEquals(MelanomaAIDetector.RiskLevel.VERY_LOW, result.combinedRiskLevel)
        assertEquals(
            Advice.of(result.abcdeResult.evolution, result.combinedRiskLevel, result.urgencyLevel).text,
            result.recommendation
        )
        assertTrue(result.recommendation, result.recommendation.startsWith("Pide cita con un dermatólogo."))
    }

    @Test
    fun `una evolucion no comparable se explica sin puntuar ni alterar el resultado`() {
        val abstained = EvolutionAssessment.Abstained(
            ObservationComparability.NotComparable(
                reason = ObservationComparability.Reason.REGISTRATION_UNRELIABLE,
                baselineObservationId = "obs-0"
            )
        )
        val withoutComparison = detector.combineResults(
            0.4f, MelanomaAIDetector.RiskLevel.MEDIUM, 0.7f, abcdeResult(totalScore = 4f)
        )
        val result = detector.combineResults(
            0.4f, MelanomaAIDetector.RiskLevel.MEDIUM, 0.7f, abcdeResult(totalScore = 4f, evolution = abstained)
        )

        assertEquals(null, result.abcdeResult.evolutionScore)
        assertEquals(withoutComparison.combinedScore, result.combinedScore, 0f)
        assertEquals(withoutComparison.urgencyLevel, result.urgencyLevel)
        val evolutionLine = result.explanations.single { it.contains("Evolución") }
        assertTrue(evolutionLine, evolutionLine.contains("no calculada"))
        assertTrue(evolutionLine, evolutionLine.contains("alinear"))
        assertTrue(withoutComparison.explanations.none { it.contains("Evolución") })
    }

    @Test
    fun `un diametro sin calibrar no muestra milimetros ni activa ajustes por tamano`() {
        val result = detector.combineResults(
            probability = 0.4f,
            riskLevel = MelanomaAIDetector.RiskLevel.MEDIUM,
            confidence = 0.7f,
            abcdeResult = abcdeResult(totalScore = 4f)
        )
        assertEquals(null, result.abcdeResult.diameterScore)
        val diameterLine = result.explanations.single { it.contains("Diámetro") }
        assertTrue(diameterLine, diameterLine.contains("No medido"))
        assertTrue(result.explanations.none { it.contains("mm") })
        // Sin multiplicadores (blanco-azulado, D, E, borde): solo pesos 0,6/0,4 y el divisor común.
        val expected = 0.4f * 0.6f + 4f / AbcdeScoring.COMBINED_NORMALIZATION * 0.4f
        assertEquals(expected, result.combinedScore, 1e-6f)
        assertEquals(MelanomaAIDetector.UrgencyLevel.ROUTINE, result.urgencyLevel)
    }
}
