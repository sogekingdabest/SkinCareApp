package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability.Reason

/** Qué ha cambiado respecto a la foto anterior: lo primero que se lee del resultado. */
data class ChangeSummary(val title: String, val detail: String) {
    companion object {
        private const val SIZE_NOT_COMPARED = "El tamaño no se compara: míralo tú."

        fun of(evolution: EvolutionAssessment): ChangeSummary = when (evolution) {
            EvolutionAssessment.NotRequested -> firstPhoto()
            is EvolutionAssessment.Abstained ->
                if (evolution.assessment.reason == Reason.NO_BASELINE) firstPhoto()
                else ChangeSummary(
                    "No se ha podido comparar",
                    EvolutionAssessment.reasonText(evolution.assessment.reason).replaceFirstChar(Char::uppercase) +
                        ". Eso no quiere decir que el lunar siga igual."
                )
            is EvolutionAssessment.Measured -> measured(evolution)
        }

        private fun firstPhoto() = ChangeSummary(
            "Sin foto anterior",
            "Esta será la referencia: cuando la repitas, aquí verás qué ha cambiado."
        )

        private fun measured(evolution: EvolutionAssessment.Measured): ChangeSummary {
            val shape = AbcdeScoring.shapeChangeAboveNoise(evolution.changes)
            val color = AbcdeScoring.colorChangeAboveNoise(evolution.changes)
            val (title, detail) = when {
                evolution.score == AbcdeScoring.EVOLUTION_MAX ->
                    "Cambio claro de forma y color" to "La diferencia con la foto anterior es grande."
                shape && color ->
                    "Posible cambio de forma y color" to "Los dos se apartan de la foto anterior más de lo normal entre dos fotos."
                shape -> "Posible cambio de forma" to "Puede ser real o deberse al encuadre o al enfoque."
                color -> "Posible cambio de color" to "Puede ser real o deberse a la luz."
                else -> "Sin cambios apreciables" to "La forma y el color se parecen a los de la foto anterior."
            }
            return ChangeSummary(title, "$detail $SIZE_NOT_COMPARED")
        }
    }
}

/** Qué conviene hacer después de la foto, de menos a más urgente. */
enum class NextStep(val title: String, val detail: String) {
    KEEP_TRACKING(
        "Sigue con tus fotos",
        "Repítela cuando el mapa te avise, con la misma luz y a la misma distancia."
    ),
    REPEAT_PHOTO(
        "Repite la foto",
        "Hazla con la misma luz y a la misma distancia que la anterior. " +
            "Si lo sigues viendo distinto, consulta con un dermatólogo."
    ),
    CONSULT(
        "Enséñaselo a un dermatólogo",
        "Pide cita para los próximos uno o dos meses y lleva tus fotos."
    ),
    CONSULT_SOON(
        "Pide cita con un dermatólogo",
        "Intenta que sea en las próximas 2 a 4 semanas y lleva tus fotos."
    ),
    CONSULT_NOW(
        "Pide cita cuanto antes",
        "Enséñaselo a un dermatólogo lo antes posible y lleva tus fotos."
    )
}

/**
 * La recomendación y por qué se da. Manda la señal más prudente de las dos: el cambio entre fotos o
 * el análisis de esta foto. Que las fotos se parezcan nunca rebaja lo que pide el análisis.
 */
data class Advice(val step: NextStep, private val reason: String? = null) {
    val title: String get() = step.title
    val detail: String get() = listOfNotNull(reason, step.detail).joinToString(" ")

    /** En una sola línea, como se guarda con la observación. */
    val text: String get() = "$title. $detail"

    companion object {
        private const val BECAUSE_IT_CHANGED = "Es por el cambio respecto a la foto anterior."
        private const val BECAUSE_OF_ITS_LOOK = "Es por el aspecto del lunar en el análisis automático, que es experimental."

        /** @param risk y [urgency] son null si el análisis de la foto no terminó. */
        fun of(
            evolution: EvolutionAssessment,
            risk: MelanomaAIDetector.RiskLevel? = null,
            urgency: MelanomaAIDetector.UrgencyLevel? = null
        ): Advice {
            val change = fromChange(evolution)
            val look = fromLook(risk, urgency)
            val step = maxOf(change, look)
            return Advice(step, when {
                step < NextStep.CONSULT -> null
                look == step -> BECAUSE_OF_ITS_LOOK
                else -> BECAUSE_IT_CHANGED
            })
        }

        /** Si otra foto ahora mismo puede aclarar la comparación. */
        fun isWorthRepeating(evolution: EvolutionAssessment): Boolean = fromChange(evolution) == NextStep.REPEAT_PHOTO

        private fun fromChange(evolution: EvolutionAssessment): NextStep = when (evolution) {
            EvolutionAssessment.NotRequested -> NextStep.KEEP_TRACKING
            is EvolutionAssessment.Abstained -> when (evolution.assessment.reason) {
                // El problema es la foto anterior o no la hay: repetir esta no lo arregla.
                Reason.NO_BASELINE, Reason.BASELINE_LOOKUP_FAILED, Reason.BASELINE_IMAGE_UNREADABLE,
                Reason.BASELINE_IMAGE_TOO_SMALL, Reason.BASELINE_LIGHTING_INSUFFICIENT, Reason.BASELINE_IMAGE_BLURRY,
                Reason.BASELINE_SEGMENTATION_FAILED -> NextStep.KEEP_TRACKING
                // Un cambio muy grande también acaba aquí: no se puede alinear.
                Reason.CURRENT_IMAGE_TOO_SMALL, Reason.CURRENT_LIGHTING_INSUFFICIENT, Reason.CURRENT_IMAGE_BLURRY,
                Reason.ASPECT_RATIO_MISMATCH, Reason.CURRENT_SEGMENTATION_FAILED, Reason.REGISTRATION_UNRELIABLE,
                Reason.CHANGE_MEASUREMENT_FAILED -> NextStep.REPEAT_PHOTO
            }
            is EvolutionAssessment.Measured -> when {
                evolution.score >= AbcdeScoring.EVOLUTION_MAX -> NextStep.CONSULT_SOON
                evolution.score >= 2f -> NextStep.CONSULT
                evolution.score > 0f -> NextStep.REPEAT_PHOTO
                else -> NextStep.KEEP_TRACKING
            }
        }

        private fun fromLook(risk: MelanomaAIDetector.RiskLevel?, urgency: MelanomaAIDetector.UrgencyLevel?): NextStep = when {
            risk == MelanomaAIDetector.RiskLevel.VERY_HIGH || urgency == MelanomaAIDetector.UrgencyLevel.URGENT ->
                NextStep.CONSULT_NOW
            risk == MelanomaAIDetector.RiskLevel.HIGH || urgency == MelanomaAIDetector.UrgencyLevel.CONSULT ->
                NextStep.CONSULT_SOON
            risk == MelanomaAIDetector.RiskLevel.MEDIUM -> NextStep.CONSULT
            else -> NextStep.KEEP_TRACKING
        }
    }
}
