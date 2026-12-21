package com.monsteraltech.skincare.body.mole.model
import com.monsteraltech.skincare.analysis.ABCDEAnalyzerOpenCV
import java.io.Serializable
/**
 * Puntuaciones guardadas de una observación.
 *
 * [diameterScore] es null cuando el diámetro no se midió en milímetros (sin
 * referencia física de escala). Room guarda la columna como NOT NULL, así que
 * el estado se conserva en los metadatos con [DIAMETER_MEASUREMENT_KEY].
 * El valor por defecto 0 mantiene la lectura de registros antiguos.
 */
data class ABCDEScores(
    val asymmetryScore: Float = 0f,
    val borderScore: Float = 0f,
    val colorScore: Float = 0f,
    val diameterScore: Float? = 0f,
    val evolutionScore: Float? = null,
    val totalScore: Float = 0f
) : Serializable {
    constructor() : this(0f, 0f, 0f, 0f, null, 0f)
    fun toMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "asymmetryScore" to asymmetryScore,
            "borderScore" to borderScore,
            "colorScore" to colorScore,
            "totalScore" to totalScore
        )
        diameterScore?.let { map["diameterScore"] = it }
        evolutionScore?.let { map["evolutionScore"] = it }
        return map
    }
    companion object {
        const val DIAMETER_MEASUREMENT_KEY = "diameterMeasurement"
        const val DIAMETER_UNCALIBRATED = "UNCALIBRATED"

        // Criterio E en metadatos: la puntuación va en su columna; el estado y el motivo, aquí.
        const val EVOLUTION_STATUS_KEY = "evolutionStatus"
        const val EVOLUTION_REASON_KEY = "evolutionReason"
        const val EVOLUTION_BASELINE_KEY = "evolutionBaselineObservationId"
        const val EVOLUTION_ALGORITHM_KEY = "evolutionAlgorithmVersion"
        const val EVOLUTION_SHAPE_CHANGE_KEY = "evolutionShapeChange"
        const val EVOLUTION_COLOR_CHANGE_KEY = "evolutionColorChange"
        const val EVOLUTION_MEASURED = "MEASURED"
        const val EVOLUTION_ABSTAINED = "ABSTAINED"

        fun fromMap(data: Map<String, Any>): ABCDEScores {
            return ABCDEScores(
                asymmetryScore = (data["asymmetryScore"] as? Number)?.toFloat() ?: 0f,
                borderScore = (data["borderScore"] as? Number)?.toFloat() ?: 0f,
                colorScore = (data["colorScore"] as? Number)?.toFloat() ?: 0f,
                diameterScore = (data["diameterScore"] as? Number)?.toFloat() ?: 0f,
                evolutionScore = (data["evolutionScore"] as? Number)?.toFloat(),
                totalScore = (data["totalScore"] as? Number)?.toFloat() ?: 0f
            )
        }
        fun fromABCDEResult(result: ABCDEAnalyzerOpenCV.ABCDEResult): ABCDEScores {
            return ABCDEScores(
                asymmetryScore = result.asymmetryScore,
                borderScore = result.borderScore,
                colorScore = result.colorScore,
                diameterScore = result.diameterScore,
                evolutionScore = result.evolutionScore,
                totalScore = result.totalScore
            )
        }
    }
}