package com.monsteraltech.skincare.body.mole.data.repository

import android.content.Context
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import androidx.room.withTransaction
import com.monsteraltech.skincare.body.mole.data.local.AdviceSource
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.MoleEntity
import com.monsteraltech.skincare.body.mole.data.local.SkinCareDatabase
import com.monsteraltech.skincare.body.mole.domain.model.*
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.presentation.BodyRegions
import com.monsteraltech.skincare.data.image.PrivateImageStore
import com.monsteraltech.skincare.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*

@Singleton
class LocalMoleReadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: SkinCareDatabase,
    private val images: PrivateImageStore,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) : MoleReadRepository {
    private val dao = database.moleDao()
    private val mapper = LocalMoleMapper()
    override fun observeMoles(ownerId: String, query: MoleListQuery, limit: Int): Flow<MoleListPage> = flow {
        require(ownerId.isNotBlank() && limit > 0)
        val consultations = dao.observeAdviceSources(ownerId).map { pendingConsultations(it) }.distinctUntilChanged()
        emitAll(combine(dao.observeMoleList(ownerId, query.bodyRegionId?.value), consultations) { entries, pending ->
            // Search all lightweight metadata before limiting visible rows, preserving Unicode/date matching.
            val matched = entries.filter { MoleListSearch.matches(it, query, ::zoneName) }
            val visible = matched.take(limit)
            visible.forEach { currentCoroutineContext().ensureActive(); images.migrateLegacy(it.imageReference) }
            MoleListPage(visible, matched.size, entries.size, pending)
        }.distinctUntilChanged())
    }.flowOn(dispatcher)

    override fun observeHistory(ownerId: String, moleId: String, limit: Int): Flow<AnalysisHistoryPage> = flow {
        require(ownerId.isNotBlank() && moleId.isNotBlank() && limit > 0)
        emitAll(dao.observeHistoryChanges(ownerId, moleId).map {
            // Read header and rows atomically; equal counts still trigger metadata refreshes.
            val (mole, rows) = database.withTransaction {
                val mole = dao.getMole(ownerId, moleId) ?: throw NoSuchElementException("No se encontró el lunar")
                mole to dao.getAnalysisHistory(ownerId, moleId)
            }
            images.migrateLegacy(mole.imagePath)
            // Un consejo pendiente puede venir de una foto que aún no se ha cargado en la lista.
            val analyses = rows.map(mapper::toModel)
            val visible = analyses.take(limit)
            visible.forEach { currentCoroutineContext().ensureActive(); images.migrateLegacy(it.imageUrl) }
            AnalysisHistoryPage(mole.toListEntry(), visible, rows.size, Consultation.of(analyses))
        }.distinctUntilChanged())
    }.flowOn(dispatcher)

    private fun zoneName(mole: MoleListEntry) = BodyRegions.label(context, mole.bodyRegionId, mole.bodySide, mole.bodyPart)

    private fun pendingConsultations(photos: List<AdviceSource>): Map<String, Consultation> =
        photos.groupBy({ it.moleId }, mapper::toModel)
            .mapNotNull { (moleId, analyses) -> Consultation.of(analyses)?.takeIf { it.isPending }?.let { moleId to it } }
            .toMap()

    private fun MoleEntity.toListEntry() = MoleListEntry(id, title, description, bodyPart, bodyPartColorCode,
        imagePath, analysisResult, analysisCount, createdAtEpochMillis, lastAnalysisAtEpochMillis,
        BodyRegionId.fromValue(bodyRegionId) ?: BodyRegionId.UNKNOWN,
        BodySide.fromValue(bodySide) ?: BodySide.UNSPECIFIED, bodyPointX, bodyPointY)
}
