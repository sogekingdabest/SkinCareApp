package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.data.LegacyBodyRegionMapping
import java.util.Date
import java.util.UUID
import javax.inject.Inject

/** Creates a portable observation record from a complete analysis and annotations. */
class AnalysisRecordFactory @Inject constructor(private val reports: AnalysisReportFormatter) {
    fun create(
        complete: AnalysisOutcome.Complete,
        moleId: String,
        annotations: AnalysisAnnotations,
        createdAt: Date = Date(),
        observationId: String = UUID.randomUUID().toString()
    ): AnalysisData {
        val result = complete.result
        val (title, description, bodyPart, bodyPartColorCode, userInput) = annotations
        val abcdeScores = ABCDEScores(
            asymmetryScore = result.abcdeResult.asymmetryScore,
            borderScore = result.abcdeResult.borderScore,
            colorScore = result.abcdeResult.colorScore,
            diameterScore = result.abcdeResult.diameterScore,
            evolutionScore = result.abcdeResult.evolutionScore,
            totalScore = result.abcdeResult.totalScore
        )
        val metadata = evolutionMetadata(result.abcdeResult.evolution) + mapOf(
            ABCDEScores.DIAMETER_MEASUREMENT_KEY to diameterMeasurement(result.abcdeResult.details.diameterDetails),
            "analysisStatus" to "COMPLETE",
            "aiAvailable" to true,
            "abcdeAvailable" to true,
            "title" to title,
            "description" to description,
            "bodyPart" to bodyPart,
            "bodyRegionId" to LegacyBodyRegionMapping.resolve(annotations.bodyRegionId, bodyPartColorCode, bodyPart).value,
            "bodyPartColorCode" to (bodyPartColorCode ?: ""),
            "urgencyLevel" to result.urgencyLevel.name,
            "explanations" to result.explanations
        ) + (userInput?.toMetadataMap() ?: emptyMap()) +
            (result.modelIdentity?.observationMetadata() ?: emptyMap()) +
            (annotations.recordedContext?.recordMetadata() ?: emptyMap())

        return AnalysisData(
            moleId = moleId,
            description = description,
            analysisResult = reports.format(result, userInput, createdAt),
            aiProbability = result.aiProbability,
            aiConfidence = result.aiConfidence,
            abcdeScores = abcdeScores,
            combinedScore = result.combinedScore,
            riskLevel = result.combinedRiskLevel.name,
            recommendation = result.recommendation,
            createdAt = createdAt.toInstant(),
            id = observationId,
            analysisMetadata = metadata
        )
    }

    /**
     * Resultado del criterio E sin entidad nueva ni migración: la puntuación va
     * en su columna y el estado, el motivo y la medida van en los metadatos.
     */
    private fun evolutionMetadata(evolution: EvolutionAssessment): Map<String, Any> = when (evolution) {
        EvolutionAssessment.NotRequested -> emptyMap()
        is EvolutionAssessment.Measured -> mapOf(
            EVOLUTION_STATUS_KEY to EVOLUTION_MEASURED,
            EVOLUTION_BASELINE_KEY to evolution.baselineObservationId,
            EVOLUTION_ALGORITHM_KEY to evolution.changes.algorithmVersion,
            EVOLUTION_SHAPE_CHANGE_KEY to evolution.changes.shapeChange,
            EVOLUTION_COLOR_CHANGE_KEY to evolution.changes.colorChange
        )
        is EvolutionAssessment.Abstained -> mapOf(
            EVOLUTION_STATUS_KEY to EVOLUTION_ABSTAINED,
            EVOLUTION_REASON_KEY to evolution.assessment.reason.name
        ) + (evolution.assessment.baselineObservationId?.let { mapOf(EVOLUTION_BASELINE_KEY to it) } ?: emptyMap())
    }

    private fun diameterMeasurement(details: ABCDEAnalyzerOpenCV.DiameterDetails): String = when (details) {
        is ABCDEAnalyzerOpenCV.DiameterDetails.Uncalibrated -> ABCDEScores.DIAMETER_UNCALIBRATED
    }

    companion object {
        const val EVOLUTION_STATUS_KEY = "evolutionStatus"
        const val EVOLUTION_REASON_KEY = "evolutionReason"
        const val EVOLUTION_BASELINE_KEY = "evolutionBaselineObservationId"
        const val EVOLUTION_ALGORITHM_KEY = "evolutionAlgorithmVersion"
        const val EVOLUTION_SHAPE_CHANGE_KEY = "evolutionShapeChange"
        const val EVOLUTION_COLOR_CHANGE_KEY = "evolutionColorChange"
        const val EVOLUTION_MEASURED = "MEASURED"
        const val EVOLUTION_ABSTAINED = "ABSTAINED"
    }
}
