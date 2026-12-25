package com.monsteraltech.skincare.body.mole.data.local

/** Columnas de [AnalysisEntity] de las que sale el consejo de una foto guardada. */
data class AdviceSource(
    val id: String,
    val moleId: String,
    val riskLevel: String,
    val evolutionScore: Float?,
    val createdAtEpochMillis: Long,
    val analysisMetadataJson: String
)
