package com.monsteraltech.skincare.body.mole.model

import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability

/**
 * Criterio E de una observación guardada, tal como debe presentarse.
 *
 * Una E = 0 medida ("sin cambios por encima del ruido") es un resultado y se
 * muestra como cualquier otra puntuación. Una abstención no tiene puntuación:
 * solo queda en los metadatos, y se recupera de ellos.
 */
sealed interface SavedEvolution {
    data class Measured(val score: Float) : SavedEvolution

    /** La pareja no era comparable; [reason] es null si el motivo guardado no se reconoce. */
    data class NotComparable(val reason: ObservationComparability.Reason?) : SavedEvolution

    /** Primera observación del lunar o registro anterior a la evolución. */
    object NotRequested : SavedEvolution

    companion object {
        fun of(analysis: AnalysisData): SavedEvolution = of(analysis.abcdeScores, analysis.analysisMetadata)

        fun of(scores: ABCDEScores, metadata: Map<String, Any>): SavedEvolution {
            scores.evolutionScore?.let { return Measured(it) }
            if (metadata[ABCDEScores.EVOLUTION_STATUS_KEY] != ABCDEScores.EVOLUTION_ABSTAINED) return NotRequested
            val reason = metadata[ABCDEScores.EVOLUTION_REASON_KEY] as? String
            return NotComparable(ObservationComparability.Reason.entries.firstOrNull { it.name == reason })
        }
    }
}
