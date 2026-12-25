package com.monsteraltech.skincare.body.mole.data.local

import java.time.Instant
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.data.LegacyBodyRegionMapping
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.monsteraltech.skincare.analysis.AbcdeScoring
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import java.util.Date

internal class LocalMoleMapper(
    private val gson: Gson = Gson()
) {
    private val metadataType = object : TypeToken<Map<String, Any>>() {}.type

    fun toEntity(mole: MoleData): MoleEntity = MoleEntity(
        id = mole.id,
        userId = mole.userId,
        title = mole.title,
        description = mole.description,
        bodyPart = mole.bodyPart,
        bodyPartColorCode = mole.bodyPartColorCode,
        imagePath = mole.imageUrl,
        analysisResult = mole.aiResult,
        createdAtEpochMillis = mole.createdAt.toEpochMilli(),
        updatedAtEpochMillis = mole.updatedAt.toEpochMilli(),
        analysisCount = mole.analysisCount,
        lastAnalysisAtEpochMillis = mole.lastAnalysisDate?.toEpochMilli(),
        firstAnalysisAtEpochMillis = mole.firstAnalysisDate?.toEpochMilli(),
        aiProbability = mole.aiProbability,
        aiConfidence = mole.aiConfidence,
        riskLevel = mole.riskLevel,
        combinedScore = mole.combinedScore,
        abcdeAsymmetry = mole.abcdeAsymmetry,
        abcdeBorder = mole.abcdeBorder,
        abcdeColor = mole.abcdeColor,
        abcdeDiameter = mole.abcdeDiameter,
        abcdeTotalScore = mole.abcdeTotalScore,
        recommendation = mole.recommendation,
        urgency = mole.urgency,
        analysisMetadataJson = gson.toJson(mole.analysisMetadata),
        currentAnalysisId = mole.currentAnalysisId,
        bodyRegionId = LegacyBodyRegionMapping.resolve(mole.bodyRegionId, mole.bodyPartColorCode, mole.bodyPart).value,
        bodySide = (mole.bodyPoint?.side ?: mole.bodySide).value,
        bodyPointX = mole.bodyPoint?.x,
        bodyPointY = mole.bodyPoint?.y
    )

    fun toModel(entity: MoleEntity): MoleData = toModel(entity, BodySide.fromValue(entity.bodySide) ?: BodySide.UNSPECIFIED)

    private fun toModel(entity: MoleEntity, side: BodySide): MoleData = MoleData(
        id = entity.id,
        userId = entity.userId,
        title = entity.title,
        description = entity.description,
        bodyPart = entity.bodyPart,
        bodyPartColorCode = entity.bodyPartColorCode,
        imageUrl = entity.imagePath,
        aiResult = entity.analysisResult,
        createdAt = timestamp(entity.createdAtEpochMillis),
        updatedAt = timestamp(entity.updatedAtEpochMillis),
        analysisCount = entity.analysisCount,
        lastAnalysisDate = entity.lastAnalysisAtEpochMillis?.let(::timestamp),
        firstAnalysisDate = entity.firstAnalysisAtEpochMillis?.let(::timestamp),
        aiProbability = entity.aiProbability,
        aiConfidence = entity.aiConfidence,
        riskLevel = entity.riskLevel,
        combinedScore = entity.combinedScore,
        abcdeAsymmetry = entity.abcdeAsymmetry,
        abcdeBorder = entity.abcdeBorder,
        abcdeColor = entity.abcdeColor,
        abcdeDiameter = entity.abcdeDiameter,
        abcdeTotalScore = entity.abcdeTotalScore,
        recommendation = entity.recommendation,
        urgency = entity.urgency,
        analysisMetadata = metadataFromJson(entity.analysisMetadataJson),
        currentAnalysisId = entity.currentAnalysisId,
        bodyRegionId = BodyRegionId.fromValue(entity.bodyRegionId) ?: BodyRegionId.UNKNOWN,
        bodySide = side,
        bodyPoint = BodyPoint.of(side, entity.bodyPointX, entity.bodyPointY)
    )

    fun toEntity(analysis: AnalysisData, userId: String): AnalysisEntity = AnalysisEntity(
        id = analysis.id,
        moleId = analysis.moleId,
        userId = userId,
        description = analysis.description,
        analysisResult = analysis.analysisResult,
        aiProbability = analysis.aiProbability,
        aiConfidence = analysis.aiConfidence,
        asymmetryScore = analysis.abcdeScores.asymmetryScore,
        borderScore = analysis.abcdeScores.borderScore,
        colorScore = analysis.abcdeScores.colorScore,
        // Columna NOT NULL: un diámetro no medido se guarda como 0 marcado en los metadatos.
        diameterScore = analysis.abcdeScores.diameterScore ?: 0f,
        evolutionScore = analysis.abcdeScores.evolutionScore,
        totalScore = analysis.abcdeScores.totalScore,
        combinedScore = analysis.combinedScore,
        riskLevel = analysis.riskLevel,
        recommendation = analysis.recommendation,
        imagePath = analysis.imageUrl,
        createdAtEpochMillis = analysis.createdAt.toEpochMilli(),
        analysisMetadataJson = gson.toJson(
            // Un D no medido sin marca propia (p. ej. la de registro anterior) se marca como no calibrado.
            if (analysis.abcdeScores.diameterScore == null &&
                ABCDEScores.DIAMETER_MEASUREMENT_KEY !in analysis.analysisMetadata
            ) {
                analysis.analysisMetadata +
                    (ABCDEScores.DIAMETER_MEASUREMENT_KEY to ABCDEScores.DIAMETER_UNCALIBRATED)
            } else {
                analysis.analysisMetadata
            }
        )
    )

    fun toModel(entity: AnalysisEntity): AnalysisData = toModel(entity, metadataFromJson(entity.analysisMetadataJson))

    /** Solo vale para leer su consejo: el resto de la foto queda vacío. */
    fun toModel(source: AdviceSource): AnalysisData = AnalysisData(
        id = source.id,
        moleId = source.moleId,
        abcdeScores = ABCDEScores(evolutionScore = source.evolutionScore),
        riskLevel = source.riskLevel,
        createdAt = timestamp(source.createdAtEpochMillis),
        analysisMetadata = metadataFromJson(source.analysisMetadataJson)
    )

    /**
     * Puntuaciones para el resumen del lunar, leídas como en el historial: D es
     * null salvo que sea una medida real, nunca el 0 que ocupa la columna.
     */
    fun summaryScores(entity: AnalysisEntity): ABCDEScores = toModel(entity).abcdeScores

    /**
     * Las columnas guardadas no se modifican (los backups exportan entidades):
     * - marca UNCALIBRATED: D no medido, total ya renormalizado;
     * - sin marca, o con la de registro anterior: D calculado con el DPI de la
     *   pantalla. Se lee como no medido, se añade la marca y el total se
     *   recalcula con la fórmula actual si el guardado sigue la antigua, para
     *   que el historial no cambie solo por el cambio de fórmula. La puntuación
     *   combinada, el riesgo y el informe guardados no se recalculan.
     */
    private fun toModel(entity: AnalysisEntity, stored: Map<String, Any>): AnalysisData {
        val marker = stored[ABCDEScores.DIAMETER_MEASUREMENT_KEY]
        val legacy = marker == null || marker == ABCDEScores.DIAMETER_LEGACY_SCREEN_SCALE
        val measured = !legacy && marker != ABCDEScores.DIAMETER_UNCALIBRATED
        return AnalysisData(
            id = entity.id,
            moleId = entity.moleId,
            description = entity.description,
            analysisResult = entity.analysisResult,
            aiProbability = entity.aiProbability,
            aiConfidence = entity.aiConfidence,
            abcdeScores = ABCDEScores(
                asymmetryScore = entity.asymmetryScore,
                borderScore = entity.borderScore,
                colorScore = entity.colorScore,
                diameterScore = entity.diameterScore.takeIf { measured },
                evolutionScore = entity.evolutionScore,
                totalScore = if (legacy) legacyTotal(entity) else entity.totalScore
            ),
            combinedScore = entity.combinedScore,
            riskLevel = entity.riskLevel,
            recommendation = entity.recommendation,
            imageUrl = entity.imagePath,
            createdAt = timestamp(entity.createdAtEpochMillis),
            analysisMetadata = if (legacy) {
                stored + (ABCDEScores.DIAMETER_MEASUREMENT_KEY to ABCDEScores.DIAMETER_LEGACY_SCREEN_SCALE)
            } else {
                stored
            }
        )
    }

    /**
     * Total A–C renormalizado si el total guardado es el de la fórmula antigua
     * (A–D con el D de pantalla, ×(1 + 0,2E) si hubiera E); si no se reconoce
     * esa fórmula, se conserva el guardado.
     */
    private fun legacyTotal(entity: AnalysisEntity): Float {
        val oldBase = AbcdeScoring.totalScore(
            entity.asymmetryScore, entity.borderScore, entity.colorScore, entity.diameterScore
        )
        val oldTotal = entity.evolutionScore?.let { oldBase * (1f + LEGACY_EVOLUTION_FACTOR * it) } ?: oldBase
        if (kotlin.math.abs(oldTotal - entity.totalScore) > LEGACY_TOTAL_TOLERANCE) return entity.totalScore
        return AbcdeScoring.totalScore(entity.asymmetryScore, entity.borderScore, entity.colorScore, diameter = null)
    }

    private fun timestamp(epochMillis: Long): Instant = Instant.ofEpochMilli(epochMillis)

    private companion object {
        const val LEGACY_EVOLUTION_FACTOR = 0.2f
        const val LEGACY_TOTAL_TOLERANCE = 0.01f
    }

    private fun metadataFromJson(json: String): Map<String, Any> =
        runCatching { gson.fromJson<Map<String, Any>>(json, metadataType) }
            .getOrNull()
            .orEmpty()
}
