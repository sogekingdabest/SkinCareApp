package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class AnalysisRecordFactoryTest {
    private val measuredEvolution = EvolutionAssessment.Measured(
        baselineObservationId = "observation-0",
        changes = LesionChangeMeasurements("test-change-v1", shapeChange = 0.4, colorChange = 0.35)
    )

    private fun abcdeResult(
        totalScore: Float = 4f,
        evolution: EvolutionAssessment = EvolutionAssessment.NotRequested
    ) = ABCDEAnalyzerOpenCV.ABCDEResult(
        asymmetryScore = 1f,
        borderScore = 2f,
        colorScore = 1f,
        evolution = evolution,
        totalScore = totalScore,
        riskLevel = ABCDEAnalyzerOpenCV.RiskLevel.LOW,
        details = ABCDEAnalyzerOpenCV.ABCDEDetails(
            asymmetryDetails = ABCDEAnalyzerOpenCV.AsymmetryDetails(0f, 0f, "test"),
            borderDetails = ABCDEAnalyzerOpenCV.BorderDetails(0f, 0, "test"),
            colorDetails = ABCDEAnalyzerOpenCV.ColorDetails(emptyList(), 1, false, false, "test"),
            diameterDetails = ABCDEAnalyzerOpenCV.DiameterDetails.Uncalibrated(0f, 0)
        )
    )

    private fun combinedResult(
        evolution: EvolutionAssessment = EvolutionAssessment.NotRequested
    ) = MelanomaAIDetector.CombinedAnalysisResult(
        aiProbability = 0.3f,
        aiRiskLevel = MelanomaAIDetector.RiskLevel.LOW,
        aiConfidence = 0.8f,
        abcdeResult = abcdeResult(evolution = evolution),
        combinedScore = 0.35f,
        combinedRiskLevel = MelanomaAIDetector.RiskLevel.LOW,
        recommendation = "vigilar",
        shouldMonitor = true,
        urgencyLevel = MelanomaAIDetector.UrgencyLevel.MONITOR,
        explanations = listOf("explicación")
    )

    private val annotations = AnalysisAnnotations("Título", "Detalle", "Torso", null, null)
    private val records = AnalysisRecordFactory(AnalysisReportFormatter())

    @Test fun `capture context is an annotation and never changes the computed model score`() {
        val context = com.monsteraltech.skincare.analysis.model.LesionMetadata(45,
            com.monsteraltech.skincare.analysis.model.AnalysisSex.FEMALE,
            com.monsteraltech.skincare.analysis.model.AnatomicalSite.PALMS_SOLES)
        val record = records.create(AnalysisOutcome.Complete(combinedResult()), "m", annotations.copy(recordedContext = context))
        assertEquals(0.3f, record.aiProbability)
        assertEquals(45, record.analysisMetadata["recordedAgeYears"])
        assertEquals("annotation", record.analysisMetadata["recordedContextRole"])
    }

    @Test fun `model provenance is saved only when present in the inference result`() {
        val model = com.monsteraltech.skincare.analysis.model.ModelIdentity(
            "test-model", "version-2", "a".repeat(64), "rgb-v2", "known")
        val record = records.create(AnalysisOutcome.Complete(combinedResult().copy(modelIdentity = model)), "m-1", annotations)
        model.observationMetadata().forEach { (key, value) -> assertEquals(value, record.analysisMetadata[key]) }
        val historical = records.create(AnalysisOutcome.Complete(combinedResult()), "m-1", annotations)
        assertFalse(historical.analysisMetadata.containsKey("aiModelVersion"))
    }

    @Test fun `the persisted record retains all computed scores and complete status`() {
        val result = combinedResult()
        val date = Date(1234567890000L)
        val record = records.create(AnalysisOutcome.Complete(result), "mole-1", annotations, date, "observation-1")
        assertEquals("mole-1", record.moleId)
        assertEquals("observation-1", record.id)
        assertEquals(date.time, record.createdAt.toEpochMilli())
        assertEquals(result.aiProbability, record.aiProbability)
        assertEquals(result.aiConfidence, record.aiConfidence)
        assertEquals(result.combinedScore, record.combinedScore)
        assertEquals(result.abcdeResult.totalScore, record.abcdeScores.totalScore)
        assertNull(record.abcdeScores.evolutionScore)
        assertFalse(record.analysisMetadata.containsKey(ABCDEScores.EVOLUTION_STATUS_KEY))
        assertEquals(result.combinedRiskLevel.name, record.riskLevel)
        assertEquals(result.recommendation, record.recommendation)
        assertEquals("COMPLETE", record.analysisMetadata["analysisStatus"])
        assertEquals(true, record.analysisMetadata["aiAvailable"])
        assertEquals(true, record.analysisMetadata["abcdeAvailable"])
        assertEquals("", record.analysisMetadata["bodyPartColorCode"])
        assertEquals(result.explanations, record.analysisMetadata["explanations"])
        assertTrue(record.analysisResult.contains(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(date)))
    }

    @Test fun `an uncalibrated diameter is saved without a score and without millimetres`() {
        val record = records.create(AnalysisOutcome.Complete(combinedResult()), "mole-1", annotations)
        assertNull(record.abcdeScores.diameterScore)
        assertEquals(ABCDEScores.DIAMETER_UNCALIBRATED, record.analysisMetadata[ABCDEScores.DIAMETER_MEASUREMENT_KEY])
        assertTrue(record.analysisResult.contains("- Diámetro: no medido (sin referencia física de escala)"))
        assertFalse(Regex("\\d\\s*mm").containsMatchIn(record.analysisResult))
    }

    @Test fun `a measured evolution is saved with its score and the registered pair`() {
        val record = records.create(AnalysisOutcome.Complete(combinedResult(measuredEvolution)), "mole-1", annotations)
        assertEquals(2f, record.abcdeScores.evolutionScore)
        val metadata = record.analysisMetadata
        assertEquals(ABCDEScores.EVOLUTION_MEASURED, metadata[ABCDEScores.EVOLUTION_STATUS_KEY])
        assertEquals("observation-0", metadata[ABCDEScores.EVOLUTION_BASELINE_KEY])
        assertEquals("test-change-v1", metadata[ABCDEScores.EVOLUTION_ALGORITHM_KEY])
        assertEquals(0.4, metadata[ABCDEScores.EVOLUTION_SHAPE_CHANGE_KEY])
        assertEquals(0.35, metadata[ABCDEScores.EVOLUTION_COLOR_CHANGE_KEY])
        assertFalse(metadata.containsKey(ABCDEScores.EVOLUTION_REASON_KEY))
        assertTrue(record.analysisResult.contains("- Evolución: 2.0/3"))
    }

    @Test fun `an abstained evolution is saved with its reason and no score`() {
        val abstained = EvolutionAssessment.Abstained(
            ObservationComparability.NotComparable(
                reason = ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED,
                baselineObservationId = "observation-0"
            )
        )
        val record = records.create(AnalysisOutcome.Complete(combinedResult(abstained)), "mole-1", annotations)
        assertNull(record.abcdeScores.evolutionScore)
        val metadata = record.analysisMetadata
        assertEquals(ABCDEScores.EVOLUTION_ABSTAINED, metadata[ABCDEScores.EVOLUTION_STATUS_KEY])
        assertEquals("CHANGE_MEASUREMENT_FAILED", metadata[ABCDEScores.EVOLUTION_REASON_KEY])
        assertEquals("observation-0", metadata[ABCDEScores.EVOLUTION_BASELINE_KEY])
        assertFalse(metadata.containsKey(ABCDEScores.EVOLUTION_ALGORITHM_KEY))
        assertTrue(record.analysisResult.contains("- Evolución: no calculada (no se pudo medir el cambio entre las dos fotos)"))
        assertFalse(record.analysisResult.contains("/3"))
    }

    @Test fun `user annotations survive in metadata and report without overwriting AI scores`() {
        val input = UserAbcdeInput(asymmetry = 1.5f, border = 3f)
        val record = records.create(AnalysisOutcome.Complete(combinedResult()), "m-1",
            annotations.copy(bodyPartColorCode = "#123456", userInput = input))
        input.toMetadataMap().forEach { (key, value) -> assertEquals(value, record.analysisMetadata[key]) }
        assertEquals(1f, record.abcdeScores.asymmetryScore)
        assertTrue(record.analysisResult.contains("ANÁLISIS ABCDE (USUARIO):"))
        assertTrue(record.analysisResult.contains("COMPARACIÓN:"))
        assertEquals("#123456", record.analysisMetadata["bodyPartColorCode"])
    }

    @Test fun `report preserves optional evolution and locale formatting`() {
        val formatter = AnalysisReportFormatter()
        val result = combinedResult()
        val report = formatter.format(result, null, Date(0), Locale.US)
        assertFalse(report.contains("- Evolución:"))
        assertFalse(report.contains("ANÁLISIS ABCDE (USUARIO)"))
        assertTrue(report.contains("Puntuación experimental IA: 30.0/100"))
        assertFalse(report.contains("Confianza:"))
        assertFalse(report.contains("Probabilidad:"))
        assertTrue(report.endsWith("vigilar\n"))
        val withEvolution = result.copy(abcdeResult = result.abcdeResult.copy(evolution = measuredEvolution))
        val spanish = formatter.format(withEvolution, UserAbcdeInput(asymmetry = 1.5f), Date(0), Locale.forLanguageTag("es-ES"))
        assertTrue(spanish.contains("- Evolución: 2.0/3"))
        assertTrue(spanish.contains("- Asimetría: 1,5/2"))
    }

    @Test fun `the report compares the user total on the app's scale when D is not measured`() {
        val user = UserAbcdeInput(asymmetry = 1f, border = 2f, color = 1f, diameter = 3f)
        val report = AnalysisReportFormatter().format(combinedResult(), user, Date(0), Locale.US)
        // (1,3 + 0,2 + 0,5) × 8,9/6,4 = 2,78: sin el D del usuario, como el total de la app.
        assertTrue(report, report.contains("- Score Total ABCDE (Usuario): 2.8"))
    }

    @Test fun `separate captures receive distinct identities`() {
        val first = records.create(AnalysisOutcome.Complete(combinedResult()), "m-1", annotations)
        val second = records.create(AnalysisOutcome.Complete(combinedResult()), "m-1", annotations)
        assertNotEquals(first.id, second.id)
        assertEquals(first.moleId, second.moleId)
    }
    @Test fun `the fullest annotated record passes the save validation`() {
        val model = com.monsteraltech.skincare.analysis.model.ModelIdentity(
            "test-model", "version-2", "a".repeat(64), "rgb-v2", "known")
        val context = com.monsteraltech.skincare.analysis.model.LesionMetadata(45,
            com.monsteraltech.skincare.analysis.model.AnalysisSex.FEMALE,
            com.monsteraltech.skincare.analysis.model.AnatomicalSite.PALMS_SOLES)
        val record = records.create(AnalysisOutcome.Complete(combinedResult(measuredEvolution).copy(modelIdentity = model)), "m-1",
            annotations.copy(bodyPartColorCode = "#123456",
                bodyRegionId = com.monsteraltech.skincare.body.domain.BodyRegionId.TORSO,
                userInput = UserAbcdeInput(1f, 2f, 3f, 4f, 1f), recordedContext = context))
        assertTrue(record.analysisMetadata.containsKey(ABCDEScores.DIAMETER_MEASUREMENT_KEY))
        assertTrue(record.analysisMetadata.containsKey(ABCDEScores.EVOLUTION_COLOR_CHANGE_KEY))
        val validation = com.monsteraltech.skincare.body.mole.validation.AnalysisDataValidator.validateAnalysisData(record)
        assertTrue(validation.getErrorMessage(), validation.isValid)
        // LocalObservationStore.append añade la ubicación después de validar.
        val stored = record.analysisMetadata.keys + setOf("bodyRegionId", "bodyPart", "bodyPartColorCode")
        assertTrue("${stored.size} claves", stored.size <=
            com.monsteraltech.skincare.body.mole.validation.AnalysisDataValidator.MAX_METADATA_ENTRIES)
    }

    @Test fun `stored anatomical identity survives label and palette changes`() {
        val record = records.create(AnalysisOutcome.Complete(combinedResult()), "m-1",
            annotations.copy(bodyPart = "Localized label", bodyPartColorCode = "#123456",
                bodyRegionId = com.monsteraltech.skincare.body.domain.BodyRegionId.TORSO))
        assertEquals("torso", record.analysisMetadata["bodyRegionId"])
        assertEquals("Localized label", record.analysisMetadata["bodyPart"])
    }
}
