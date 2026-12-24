package com.monsteraltech.skincare.body.mole.timeline

import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.EvolutionAssessment
import com.monsteraltech.skincare.analysis.SavedResult
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.photoDate
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Una foto en la línea temporal del lunar.
 *
 * @property date null si no se guardó la fecha.
 * @property daysSincePrevious null si es la primera o falta alguna de las dos fechas.
 * @property seenOn cuándo se marcó que un dermatólogo ya vio lo que se aconsejó con ella; null si no se ha marcado.
 */
internal data class TimelinePhoto(
    val id: String, val image: String, val date: String?, val daysSincePrevious: Int?, val seenOn: String?,
    val result: SavedResult, private val evolution: EvolutionAssessment?,
) {
    /** El cambio en una línea; si no se pudo comparar, con el motivo. */
    val summary: String
        get() = (evolution as? EvolutionAssessment.Abstained)
            ?.let { "${result.change.title}: ${EvolutionAssessment.reasonText(it.assessment.reason)}" } ?: result.change.title
}

/** Las fotos cargadas, de la más nueva a la más antigua. */
internal fun AnalysisHistoryPage.timeline(zone: ZoneId): List<TimelinePhoto> = analyses.mapIndexed { index, analysis ->
    val previous = analyses.getOrNull(index + 1)
    TimelinePhoto(
        id = analysis.id, image = analysis.imageUrl, date = photoDate(analysis.createdAt, zone),
        daysSincePrevious = previous?.let { daysBetween(it.createdAt, analysis.createdAt, zone) },
        seenOn = Consultation.seenAt(analysis)?.let { photoDate(it, zone) },
        // La última cargada solo es la primera de todas si no quedan más por cargar.
        result = SavedResult.of(analysis, isFirstPhoto = previous == null && !hasMore),
        evolution = SavedResult.evolution(analysis),
    )
}

/** Días de calendario entre dos fotos; null si falta una fecha o están al revés. */
internal fun daysBetween(from: Instant, to: Instant, zone: ZoneId): Int? {
    if (from.toEpochMilli() <= 0 || to.toEpochMilli() <= 0) return null
    return ChronoUnit.DAYS.between(from.atZone(zone).toLocalDate(), to.atZone(zone).toLocalDate()).toInt().takeIf { it >= 0 }
}
