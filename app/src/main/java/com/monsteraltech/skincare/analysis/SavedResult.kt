package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.SavedEvolution

/**
 * Una foto ya guardada, contada igual que en la pantalla de resultado. No mide nada de nuevo: lee lo
 * que se guardó con ella. Las recomendaciones antiguas hablaban de «riesgo», así que se redactan
 * otra vez a partir de los mismos datos; el texto original sigue en la base de datos y en las copias.
 *
 * @property advice null si la foto no guarda ningún resultado del que partir.
 */
data class SavedResult(val change: ChangeSummary, val advice: Advice?) {
    companion object {
        fun of(analysis: AnalysisData, isFirstPhoto: Boolean): SavedResult {
            val saved = SavedEvolution.of(analysis)
            val evolution = evolution(analysis)
            val change = when {
                saved == SavedEvolution.NotRequested && isFirstPhoto ->
                    ChangeSummary("Primera foto", "No hay otra anterior con la que compararla.")
                saved == SavedEvolution.NotRequested ->
                    ChangeSummary("Sin comparar", "Se guardó sin compararla con la anterior. Puedes hacerlo ahora.")
                evolution != null -> ChangeSummary.of(evolution)
                saved is SavedEvolution.Measured ->
                    ChangeSummary("Comparada con un método anterior", "Ese resultado ya no se usa. Puedes volver a compararla ahora.")
                else -> ChangeSummary("No se ha podido comparar", "No consta el motivo. Eso no quiere decir que el lunar siga igual.")
            }
            return SavedResult(change, advice(analysis, evolution))
        }

        /** El cambio que se guardó con la foto; null si no se puede reconstruir. */
        fun evolution(analysis: AnalysisData): EvolutionAssessment? {
            val baselineId = baselineId(analysis)
            return when (val saved = SavedEvolution.of(analysis)) {
                SavedEvolution.NotRequested -> EvolutionAssessment.NotRequested
                is SavedEvolution.NotComparable -> saved.reason?.let {
                    EvolutionAssessment.Abstained(ObservationComparability.NotComparable(it, baselineId, detail = null))
                }
                is SavedEvolution.Measured -> changes(analysis.analysisMetadata)?.let {
                    EvolutionAssessment.Measured(baselineId.orEmpty(), it)
                }
            }
        }

        /** Foto con la que se comparó al guardarla. */
        fun baselineId(analysis: AnalysisData): String? =
            (analysis.analysisMetadata[ABCDEScores.EVOLUTION_BASELINE_KEY] as? String)?.takeIf(String::isNotBlank)

        private fun changes(metadata: Map<String, Any>): LesionChangeMeasurements? {
            val shape = (metadata[ABCDEScores.EVOLUTION_SHAPE_CHANGE_KEY] as? Number)?.toDouble()?.takeIf { it in 0.0..1.0 }
            val color = (metadata[ABCDEScores.EVOLUTION_COLOR_CHANGE_KEY] as? Number)?.toDouble()?.takeIf { it in 0.0..1.0 }
            if (shape == null || color == null) return null
            return LesionChangeMeasurements(metadata[ABCDEScores.EVOLUTION_ALGORITHM_KEY] as? String ?: "", shape, color)
        }

        private fun advice(analysis: AnalysisData, evolution: EvolutionAssessment?): Advice? {
            val level = level(analysis.riskLevel)
            val urgency = (analysis.analysisMetadata["urgencyLevel"] as? String)
                ?.let { name -> MelanomaAIDetector.UrgencyLevel.entries.firstOrNull { it.name == name } }
            if (level == null && urgency == null) return null
            return Advice.of(evolution ?: EvolutionAssessment.NotRequested, level, urgency)
        }

        /** Los registros más antiguos guardaron el nivel en español. */
        private fun level(saved: String): MelanomaAIDetector.RiskLevel? = when (saved.uppercase().replace(' ', '_')) {
            "VERY_LOW", "MUY_BAJO" -> MelanomaAIDetector.RiskLevel.VERY_LOW
            "LOW", "BAJO" -> MelanomaAIDetector.RiskLevel.LOW
            "MEDIUM", "MEDIO", "MODERADO" -> MelanomaAIDetector.RiskLevel.MEDIUM
            "HIGH", "ALTO" -> MelanomaAIDetector.RiskLevel.HIGH
            "VERY_HIGH", "MUY_ALTO" -> MelanomaAIDetector.RiskLevel.VERY_HIGH
            else -> null
        }
    }
}
