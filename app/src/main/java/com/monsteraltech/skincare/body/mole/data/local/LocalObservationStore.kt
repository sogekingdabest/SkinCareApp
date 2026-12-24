package com.monsteraltech.skincare.body.mole.data.local

import androidx.room.withTransaction
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.data.LegacyBodyRegionMapping
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import javax.inject.Inject

/** Writes an observation and its current summary in one Room transaction. */
class LocalObservationStore @Inject constructor(private val database: SkinCareDatabase) {
    private val dao = database.moleDao()
    private val mapper = LocalMoleMapper()

    suspend fun create(mole: MoleEntity, analysis: AnalysisEntity) = database.withTransaction {
        require(analysis.id.isNotBlank() && analysis.moleId == mole.id && analysis.userId == mole.userId)
        dao.insertMole(withSummary(mole, analysis, 1))
        dao.insertAnalysis(analysis)
    }

    suspend fun append(userId: String, moleId: String, analysis: AnalysisEntity) = database.withTransaction {
        require(analysis.id.isNotBlank() && analysis.moleId == moleId && analysis.userId == userId)
        val current = dao.getMole(userId, moleId) ?: throw NoSuchElementException("Lunar no encontrado")
        val model = mapper.toModel(analysis)
        val metadata = model.analysisMetadata + mapOf("bodyRegionId" to current.bodyRegionId,
            "bodyPart" to current.bodyPart, "bodyPartColorCode" to current.bodyPartColorCode)
        val saved = analysis.copy(imagePath = analysis.imagePath.ifBlank { current.imagePath },
            analysisMetadataJson = mapper.toEntity(model.copy(analysisMetadata = metadata), userId).analysisMetadataJson)
        dao.insertAnalysis(saved)
        dao.upsertMole(withSummary(current, saved, dao.countAnalyses(userId, moleId)))
    }

    private fun withSummary(current: MoleEntity, saved: AnalysisEntity, count: Int): MoleEntity {
        val scores = mapper.summaryScores(saved)
        return current.copy(
            currentAnalysisId = saved.id,
            description = saved.description,
            imagePath = saved.imagePath,
            analysisResult = saved.analysisResult,
            updatedAtEpochMillis = System.currentTimeMillis(),
            analysisCount = count,
            firstAnalysisAtEpochMillis = current.firstAnalysisAtEpochMillis ?: saved.createdAtEpochMillis,
            lastAnalysisAtEpochMillis = saved.createdAtEpochMillis,
            aiProbability = saved.aiProbability.toDouble(), aiConfidence = saved.aiConfidence.toDouble(),
            riskLevel = saved.riskLevel, combinedScore = saved.combinedScore.toDouble(),
            abcdeAsymmetry = saved.asymmetryScore.toDouble(), abcdeBorder = saved.borderScore.toDouble(),
            abcdeColor = saved.colorScore.toDouble(), abcdeDiameter = scores.diameterScore?.toDouble(),
            abcdeTotalScore = scores.totalScore.toDouble(), recommendation = saved.recommendation,
            analysisMetadataJson = saved.analysisMetadataJson
        )
    }

    suspend fun current(userId: String, moleId: String, analysisId: String? = null): Snapshot = database.withTransaction {
        val mole = dao.getMole(userId, moleId) ?: throw NoSuchElementException("Lunar no encontrado")
        val analysis = (analysisId ?: mole.currentAnalysisId)?.let {
            dao.getAnalysis(userId, moleId, it) ?: throw NoSuchElementException("Observación no encontrada")
        }
        Snapshot(mole, analysis)
    }

    suspend fun annotate(userId: String, moleId: String, analysisId: String, metadata: Map<String, Any>) =
        database.withTransaction { editMetadata(userId, moleId, analysisId) { it + metadata } }

    /**
     * Marca que un dermatólogo ya ha visto lo que se aconsejó en esas fotos o, con [seenAtEpochMillis]
     * null, quita la marca. O se cambian todas o ninguna: una sola pendiente mantendría el aviso.
     */
    suspend fun markSeenByDermatologist(userId: String, moleId: String, analysisIds: List<String>, seenAtEpochMillis: Long?) =
        database.withTransaction {
            for (id in analysisIds) editMetadata(userId, moleId, id) {
                if (seenAtEpochMillis == null) it - Consultation.SEEN_AT_KEY else it + (Consultation.SEEN_AT_KEY to seenAtEpochMillis)
            }
        }

    /** Dentro de una transacción. El resumen del lunar lleva los metadatos de su última foto. */
    private suspend fun editMetadata(userId: String, moleId: String, analysisId: String, edit: (Map<String, Any>) -> Map<String, Any>) {
        val mole = dao.getMole(userId, moleId) ?: throw NoSuchElementException("Lunar no encontrado")
        val analysis = dao.getAnalysis(userId, moleId, analysisId)
            ?: throw NoSuchElementException("Observación no encontrada")
        val model = mapper.toModel(analysis)
        val json = mapper.toEntity(model.copy(analysisMetadata = edit(model.analysisMetadata)), userId).analysisMetadataJson
        dao.updateAnalysisMetadata(userId, moleId, analysisId, json)
        if (mole.currentAnalysisId == analysisId) {
            dao.upsertMole(mole.copy(analysisMetadataJson = json, updatedAtEpochMillis = System.currentTimeMillis()))
        }
    }

    /**
     * Sitúa el lunar, o lo deja sin situar si [point] es null. No es una observación nueva: no toca
     * el historial ni la fecha de cambio. [region] solo cuenta para los lunares antiguos sin zona: la
     * reciben del punto donde se marcan, cambia si se mueven a otra y la pierden al quitarlos del mapa.
     */
    suspend fun place(userId: String, moleId: String, point: BodyPoint?, region: BodyRegionId) = database.withTransaction {
        val mole = dao.getMole(userId, moleId) ?: throw NoSuchElementException("Lunar no encontrado")
        val own = LegacyBodyRegionMapping.ownRegion(BodyRegionId.fromValue(mole.bodyRegionId) ?: BodyRegionId.UNKNOWN,
            placed = mole.bodyPointX != null, color = mole.bodyPartColorCode, label = mole.bodyPart)
        dao.upsertMole(mole.copy(
            bodyRegionId = (if (own == BodyRegionId.UNKNOWN && point != null) region else own).value,
            bodySide = (point?.side ?: BodySide.UNSPECIFIED).value,
            bodyPointX = point?.x,
            bodyPointY = point?.y
        ))
    }

    data class Snapshot(val mole: MoleEntity, val analysis: AnalysisEntity?)
}
