package com.monsteraltech.skincare.body.mole.domain.model

import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide

/** Lightweight list metadata; dates and image references are independent of SDK/UI types. */
data class MoleListEntry(
    val id: String,
    val title: String,
    val description: String,
    val bodyPart: String,
    val bodyPartColorCode: String,
    val imageReference: String,
    val analysisResult: String,
    val analysisCount: Int,
    val createdAtEpochMillis: Long,
    val lastAnalysisAtEpochMillis: Long?,
    val bodyRegionId: BodyRegionId = BodyRegionId.UNKNOWN,
    val bodySide: BodySide = BodySide.UNSPECIFIED,
    val bodyPointX: Double? = null,
    val bodyPointY: Double? = null
) {
    /** Null si el lunar está sin situar. */
    val bodyPoint: BodyPoint? get() = BodyPoint.of(bodySide, bodyPointX, bodyPointY)
}

data class MoleListQuery(val text: String = "", val bodyRegionId: BodyRegionId? = null, val selector: Boolean = false)

/** @property consultations consejos de ir al dermatólogo aún sin atender, por lunar. */
data class MoleListPage(
    val items: List<MoleListEntry>, val matchingCount: Int, val totalCount: Int,
    val consultations: Map<String, Consultation> = emptyMap()
) {
    val hasMore get() = items.size < matchingCount
}
