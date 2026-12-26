package com.monsteraltech.skincare.body.map

import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Un lunar y el tiempo que lleva sin foto. La fase va de 0 (foto de hoy) a 1 (toca revisar):
 * mide tiempo, nunca riesgo.
 *
 * @property consultation el consejo de ir al dermatólogo que tiene sin atender. No cambia la luna:
 * lleva su propia marca.
 */
data class MappedMole(
    val entry: MoleListEntry, val daysSincePhoto: Int, val intervalDays: Int, val consultation: Consultation? = null,
) {
    val due: Boolean get() = daysSincePhoto >= intervalDays
    val phase: Float get() = (daysSincePhoto.toFloat() / intervalDays).coerceIn(0f, 1f)

    /** Dónde está; null si aún está sin situar. */
    val point: BodyPoint? = entry.bodyPoint
}

/**
 * Lunares de una zona vista desde [side]: primero los que tienen una consulta pendiente y después
 * los más atrasados. Los que no tienen lado salen en las dos vistas; [otherSideCount] son los que
 * solo se ven desde el lado contrario.
 */
data class ZoneSummary(
    val region: BodyRegionId, val side: BodySide, val moles: List<MappedMole>, val otherSideCount: Int = 0,
) {
    val count: Int get() = moles.size
    val dueCount: Int get() = moles.count { it.due }
    val consultCount: Int get() = moles.count { it.consultation != null }

    /** Lunar que representa a la zona en la lista, o null si está vacía. */
    val mostOverdue: MappedMole? get() = moles.maxByOrNull { it.daysSincePhoto }
}

/** Estado del cuerpo en un día concreto. */
data class BodyMapSummary(val intervalDays: Int, val moles: List<MappedMole>) {
    val due: List<MappedMole> = moles.filter { it.due }

    /** Con una consulta pendiente, la más urgente primero. */
    val toConsult: List<MappedMole> = moles.filter { it.consultation != null }.byConsultation()

    /** Con zona pero sin punto. Los que ni siquiera tienen zona se cuentan aparte, en la suya. */
    val unplaced: List<MappedMole> = moles.filter { it.point == null && it.entry.bodyRegionId != BodyRegionId.UNKNOWN }
    private val zones: Map<BodyRegionId, List<MappedMole>> = moles.groupBy { it.entry.bodyRegionId }

    fun zone(region: BodyRegionId, side: BodySide): ZoneSummary {
        val (away, here) = zones[region].orEmpty().partition { it.entry.bodySide == side.opposite }
        return ZoneSummary(region, side, here.byConsultation(), away.size)
    }

    /** Los que se dibujan al ver el cuerpo desde [side]. */
    fun placedOn(side: BodySide): List<MappedMole> = moles.filter { it.point?.side == side }

    /** Pendientes que no se ven desde [side]. */
    fun dueAwayFrom(side: BodySide): Int = due.count { it.entry.bodySide == side.opposite }

    /** Días hasta que toque el próximo lunar; null si no hay lunares o ya hay alguno pendiente. */
    val daysUntilNextReview: Int?
        get() = moles.firstOrNull()?.takeIf { due.isEmpty() }?.let { intervalDays - it.daysSincePhoto }

    companion object {
        fun of(
            entries: List<MoleListEntry>, today: LocalDate, zone: ZoneId, intervalDays: Int,
            consultations: Map<String, Consultation> = emptyMap(),
        ): BodyMapSummary {
            val interval = intervalDays.coerceAtLeast(1)
            val mapped = entries.map { MappedMole(it, it.daysSincePhoto(today, zone), interval, consultations[it.id]) }
            return BodyMapSummary(
                interval,
                mapped.sortedWith(compareByDescending<MappedMole> { it.daysSincePhoto }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.entry.title }
                    .thenBy { it.entry.id }),
            )
        }

        /** Las consultas pendientes, de más a menos urgente, y detrás el resto como estaba. */
        private fun List<MappedMole>.byConsultation() = sortedByDescending { it.consultation?.advice?.step }

        /**
         * Días de calendario, como los cuenta una persona: una foto de anoche es de ayer. Una fecha
         * futura (reloj cambiado o copia de otro dispositivo) cuenta como foto de hoy.
         */
        private fun MoleListEntry.daysSincePhoto(today: LocalDate, zone: ZoneId): Int {
            val taken = Instant.ofEpochMilli(lastAnalysisAtEpochMillis ?: createdAtEpochMillis).atZone(zone).toLocalDate()
            return ChronoUnit.DAYS.between(taken, today).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }
    }
}
