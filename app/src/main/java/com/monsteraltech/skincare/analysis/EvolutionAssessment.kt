package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability

/**
 * Criterio E de una captura: qué se sabe del cambio respecto a la observación
 * anterior del mismo lunar.
 *
 * Se resuelve antes del análisis de imagen (preparación y registro de la
 * pareja) y el analizador ABCDE solo lo puntúa. Una pareja no comparable o un
 * registro fallido es [Abstained]: nunca se convierte en una puntuación por
 * defecto ni detiene el análisis de A–D.
 */
sealed interface EvolutionAssessment {
    /** Puntuación E (0–3), solo si los cambios se han medido. */
    val score: Float?

    /** Lunar nuevo o evolución desactivada: no hay nada que comparar. */
    object NotRequested : EvolutionAssessment {
        override val score: Float? get() = null
    }

    /** Cambios medidos sobre la pareja registrada. El tamaño no se compara. */
    data class Measured(
        val baselineObservationId: String,
        val changes: LesionChangeMeasurements
    ) : EvolutionAssessment {
        override val score: Float get() = AbcdeScoring.evolutionScore(changes)

        val description: String
            get() = buildString {
                when {
                    changes.shapeChange < NEGLIGIBLE_CHANGE && changes.colorChange < NEGLIGIBLE_CHANGE ->
                        append("Sin cambios apreciables de forma ni color. ")
                    else -> {
                        if (changes.shapeChange > SHAPE_CHANGE_NOTICEABLE) append("Cambio de forma apreciable. ")
                        if (changes.colorChange > COLOR_CHANGE_NOTICEABLE) append("Cambio de color apreciable. ")
                        if (changes.shapeChange <= SHAPE_CHANGE_NOTICEABLE &&
                            changes.colorChange <= COLOR_CHANGE_NOTICEABLE
                        ) append("Cambios leves de forma o color. ")
                    }
                }
                append("Tamaño no comparado (sin referencia de escala).")
            }
    }

    /** Había una observación anterior, pero la pareja no permite medir cambios. */
    data class Abstained(
        val assessment: ObservationComparability.NotComparable
    ) : EvolutionAssessment {
        override val score: Float? get() = null

        val description: String get() = "no calculada (${reasonText(assessment.reason)})"
    }

    companion object {
        private const val NEGLIGIBLE_CHANGE = 0.1
        private const val SHAPE_CHANGE_NOTICEABLE = 0.25
        private const val COLOR_CHANGE_NOTICEABLE = 0.2

        /** Motivo legible de una abstención, para explicaciones e informes. */
        fun reasonText(reason: ObservationComparability.Reason): String = when (reason) {
            ObservationComparability.Reason.NO_BASELINE -> "no hay una observación anterior con imagen"
            ObservationComparability.Reason.BASELINE_LOOKUP_FAILED -> "no se pudo consultar la observación anterior"
            ObservationComparability.Reason.BASELINE_IMAGE_UNREADABLE -> "no se pudo leer la imagen anterior"
            ObservationComparability.Reason.BASELINE_IMAGE_TOO_SMALL -> "la imagen anterior es demasiado pequeña"
            ObservationComparability.Reason.CURRENT_IMAGE_TOO_SMALL -> "la imagen actual es demasiado pequeña"
            ObservationComparability.Reason.BASELINE_LIGHTING_INSUFFICIENT -> "la imagen anterior tiene poca luz"
            ObservationComparability.Reason.CURRENT_LIGHTING_INSUFFICIENT -> "la imagen actual tiene poca luz"
            ObservationComparability.Reason.BASELINE_IMAGE_BLURRY -> "la imagen anterior está desenfocada"
            ObservationComparability.Reason.CURRENT_IMAGE_BLURRY -> "la imagen actual está desenfocada"
            ObservationComparability.Reason.ASPECT_RATIO_MISMATCH -> "las dos fotos tienen proporciones distintas"
            ObservationComparability.Reason.BASELINE_SEGMENTATION_FAILED ->
                "no se pudo delimitar el lunar en la imagen anterior"
            ObservationComparability.Reason.CURRENT_SEGMENTATION_FAILED ->
                "no se pudo delimitar el lunar en la imagen actual"
            ObservationComparability.Reason.REGISTRATION_UNRELIABLE -> "no se pudieron alinear las dos fotos con fiabilidad"
            ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED -> "no se pudo medir el cambio entre las dos fotos"
        }
    }
}
