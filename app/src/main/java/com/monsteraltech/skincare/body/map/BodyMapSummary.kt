package com.monsteraltech.skincare.body.map

import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Un lunar y el tiempo que lleva sin foto. La fase va de 0 (foto de hoy) a 1 (toca revisar):
 * mide tiempo, nunca riesgo.
 */
data class MappedMole(val entry: MoleListEntry, val daysSincePhoto: Int, val intervalDays: Int) {
    val due: Boolean get() = daysSincePhoto >= intervalDays
    val phase: Float get() = (daysSincePhoto.toFloat() / intervalDays).coerceIn(0f, 1f)
}

/** Lunares de una zona, los más atrasados primero. */
data class ZoneSummary(val region: BodyRegionId, val moles: List<MappedMole>) {
    val count: Int get() = moles.size
    val dueCount: Int get() = moles.count { it.due }

    /** Lunar que representa a la zona en el mapa, o null si está vacía. */
    val mostOverdue: MappedMole? get() = moles.firstOrNull()
}

/**
 * Estado del cuerpo en un día concreto. Hoy solo se guarda la zona de cada lunar, no su punto:
 * el mapa resume por zonas y no sitúa lunares sueltos.
 */
data class BodyMapSummary(val intervalDays: Int, val moles: List<MappedMole>) {
    val due: List<MappedMole> = moles.filter { it.due }
    private val zones: Map<BodyRegionId, ZoneSummary> = moles.groupBy { it.entry.bodyRegionId }
        .mapValues { (region, inZone) -> ZoneSummary(region, inZone) }

    fun zone(region: BodyRegionId): ZoneSummary = zones[region] ?: ZoneSummary(region, emptyList())

    /** Días hasta que toque el próximo lunar; null si no hay lunares o ya hay alguno pendiente. */
    val daysUntilNextReview: Int?
        get() = moles.firstOrNull()?.takeIf { due.isEmpty() }?.let { intervalDays - it.daysSincePhoto }

    companion object {
        fun of(entries: List<MoleListEntry>, today: LocalDate, zone: ZoneId, intervalDays: Int): BodyMapSummary {
            val interval = intervalDays.coerceAtLeast(1)
            val mapped = entries.map { MappedMole(it, it.daysSincePhoto(today, zone), interval) }
            return BodyMapSummary(
                interval,
                mapped.sortedWith(compareByDescending<MappedMole> { it.daysSincePhoto }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.entry.title }
                    .thenBy { it.entry.id }),
            )
        }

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
