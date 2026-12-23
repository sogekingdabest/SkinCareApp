package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.LesionRegistrationMetrics
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability

/**
 * Frontera Android que carga la captura base, la registra con la actual y mide
 * sus cambios. La imagen base se libera antes de devolver el resultado.
 */
interface ObservationComparisonPreparer {
    suspend fun prepare(
        currentBitmap: Bitmap,
        baseline: MoleObservation
    ): PreparedObservationComparison
}

sealed interface PreparedObservationComparison {
    /** Par comparable, registrado de forma fiable y con cambios medidos. */
    data class Ready(
        val assessment: ObservationComparability.Comparable,
        val registrationMetrics: LesionRegistrationMetrics,
        val changes: LesionChangeMeasurements,
        val alignment: LesionAlignment
    ) : PreparedObservationComparison

    data class Abstained(
        val assessment: ObservationComparability.NotComparable
    ) : PreparedObservationComparison
}
