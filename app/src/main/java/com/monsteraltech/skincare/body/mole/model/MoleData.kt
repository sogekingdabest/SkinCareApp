package com.monsteraltech.skincare.body.mole.model
import java.time.Instant
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
data class MoleData(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val bodyPart: String = "",
    val bodyPartColorCode: String = "",
    val imageUrl: String = "",
    val aiResult: String = "",
    val userId: String = "",
    val createdAt: Instant = Instant.ofEpochMilli(System.currentTimeMillis()),
    val updatedAt: Instant = Instant.ofEpochMilli(System.currentTimeMillis()),
    val analysisCount: Int = 0,
    val lastAnalysisDate: Instant? = null,
    val firstAnalysisDate: Instant? = null,
    val aiProbability: Double? = null,
    val aiConfidence: Double? = null,
    val riskLevel: String = "",
    val combinedScore: Double? = null,
    val abcdeAsymmetry: Double? = null,
    val abcdeBorder: Double? = null,
    val abcdeColor: Double? = null,
    val abcdeDiameter: Double? = null,
    val abcdeTotalScore: Double? = null,
    val recommendation: String = "",
    val urgency: String = "",
    val analysisMetadata: Map<String, Any> = emptyMap(),
    val currentAnalysisId: String? = null,
    val bodyRegionId: BodyRegionId? = null,
    val bodySide: BodySide = BodySide.UNSPECIFIED,
    /** Null si el lunar está sin situar. */
    val bodyPoint: BodyPoint? = null
)
