package com.monsteraltech.skincare.body.map

import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyMapSummaryTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 22)

    @Test fun `the moon grows with the days since the last photo and is full when the interval is reached`() {
        val summary = summary(30, mole("new", 0), mole("half", 15), mole("almost", 29), mole("full", 30), mole("late", 90))
        assertEquals(listOf("late", "full", "almost", "half", "new"), summary.moles.map { it.entry.id })
        assertEquals(listOf(1f, 1f, 29f / 30, 0.5f, 0f), summary.moles.map { it.phase })
        assertEquals(listOf("late", "full"), summary.due.map { it.entry.id })
        assertFalse(summary.moles.first { it.entry.id == "almost" }.due)
    }

    @Test fun `days are calendar days so a photo from last night is from yesterday`() {
        val lateLastNight = entry("m", LocalDateTime.of(2026, 12, 21, 23, 55))
        assertEquals(1, BodyMapSummary.of(listOf(lateLastNight), today, madrid, 7).moles.single().daysSincePhoto)
        // El mismo instante ya es día 22 en Auckland.
        assertEquals(0, BodyMapSummary.of(listOf(lateLastNight), today, ZoneId.of("Pacific/Auckland"), 7).moles.single().daysSincePhoto)
    }

    @Test fun `a clock change does not add or remove a day`() {
        val beforeChange = entry("m", LocalDateTime.of(2026, 10, 24, 12, 0))
        val summary = BodyMapSummary.of(listOf(beforeChange), LocalDate.of(2026, 10, 26), madrid, 7)
        assertEquals(2, summary.moles.single().daysSincePhoto)
    }

    @Test fun `a photo dated in the future counts as taken today`() {
        val mole = summary(7, mole("future", -3)).moles.single()
        assertEquals(0, mole.daysSincePhoto)
        assertFalse(mole.due)
    }

    @Test fun `a mole without a last analysis uses its creation date`() {
        val legacy = mole("legacy", 10).copy(lastAnalysisAtEpochMillis = null)
        assertEquals(10, summary(7, legacy).moles.single().daysSincePhoto)
    }

    @Test fun `each zone counts only its own moles and is represented by the most overdue`() {
        val summary = summary(
            7,
            mole("chest", 2, BodyRegionId.TORSO), mole("back", 9, BodyRegionId.TORSO),
            mole("arm", 1, BodyRegionId.LEFT_ARM), mole("lost", 20, BodyRegionId.UNKNOWN),
        )
        val torso = summary.zone(BodyRegionId.TORSO, BodySide.FRONT)
        assertEquals(2, torso.count)
        assertEquals(1, torso.dueCount)
        assertEquals("back", torso.mostOverdue?.entry?.id)
        assertEquals(0, summary.zone(BodyRegionId.RIGHT_ARM, BodySide.FRONT).count)
        assertNull(summary.zone(BodyRegionId.RIGHT_ARM, BodySide.FRONT).mostOverdue)
        // Los lunares sin zona no se pierden: cuentan como pendientes y tienen su propio grupo.
        assertEquals(listOf("lost", "back"), summary.due.map { it.entry.id })
        assertEquals(1, summary.zone(BodyRegionId.UNKNOWN, BodySide.BACK).count)
    }

    @Test fun `the next review is announced only when nothing is due`() {
        assertEquals(3, summary(7, mole("a", 1), mole("b", 4)).daysUntilNextReview)
        assertNull(summary(7, mole("a", 1), mole("b", 7)).daysUntilNextReview)
        assertNull(summary(7).daysUntilNextReview)
    }

    @Test fun `an invalid interval never divides by zero`() {
        val mole = summary(0, mole("a", 0)).moles.single()
        assertEquals(0f, mole.phase)
        assertTrue(summary(0, mole("a", 1)).moles.single().due)
    }

    @Test fun `moles with the same delay keep a stable alphabetical order`() {
        val summary = summary(7, mole("2", 3, title = "muslo"), mole("1", 3, title = "Codo"), mole("3", 3, title = "Codo"))
        assertEquals(listOf("1", "3", "2"), summary.moles.map { it.entry.id })
    }

    @Test fun `each side shows its own moles and also the ones without a side`() {
        val summary = summary(
            7,
            mole("belly", 9).at(BodySide.FRONT, 0.5, 0.4), mole("shoulder blade", 20).at(BodySide.BACK, 0.4, 0.2),
            mole("spine", 1).at(BodySide.BACK, 0.5, 0.3), mole("somewhere", 8), mole("back side only", 3).copy(bodySide = BodySide.BACK),
        )
        val front = summary.zone(BodyRegionId.TORSO, BodySide.FRONT)
        assertEquals(listOf("belly", "somewhere"), front.moles.map { it.entry.id })
        assertEquals(3, front.otherSideCount)
        val back = summary.zone(BodyRegionId.TORSO, BodySide.BACK)
        assertEquals(listOf("shoulder blade", "somewhere", "back side only", "spine"), back.moles.map { it.entry.id })
        assertEquals(1, back.otherSideCount)
        // El pendiente sin lado se ve en las dos vistas: no hay que ir a buscarlo a la otra.
        assertEquals(1, summary.dueAwayFrom(BodySide.FRONT))
        assertEquals(1, summary.dueAwayFrom(BodySide.BACK))
    }

    @Test fun `only moles with an exact point are drawn and the rest stay unplaced in their zone`() {
        val summary = summary(
            7,
            mole("placed", 1).at(BodySide.FRONT, 0.5, 0.4), mole("no point", 5), mole("side only", 9).copy(bodySide = BodySide.BACK),
            mole("half a point", 4).copy(bodySide = BodySide.FRONT, bodyPointX = 0.5), mole("no zone", 30, BodyRegionId.UNKNOWN),
        )
        assertEquals(listOf("placed"), summary.placedOn(BodySide.FRONT).map { it.entry.id })
        assertTrue(summary.placedOn(BodySide.BACK).isEmpty())
        assertEquals(BodyPoint(BodySide.FRONT, 0.5, 0.4), summary.placedOn(BodySide.FRONT).single().point)
        assertEquals(listOf("side only", "no point", "half a point"), summary.unplaced.map { it.entry.id })
    }

    @Test fun `pending consultations go first in their zone, the most urgent before, and never change the moon`() {
        val entries = listOf(
            mole("late", 40), mole("soon", 1), mole("now", 3), mole("fine", 2), mole("arm", 0, BodyRegionId.LEFT_ARM),
        )
        val summary = BodyMapSummary.of(entries, today, madrid, 7, mapOf(
            "soon" to consultation(NextStep.CONSULT_SOON), "now" to consultation(NextStep.CONSULT_NOW),
            "arm" to consultation(NextStep.CONSULT), "deleted" to consultation(NextStep.CONSULT_NOW),
        ))
        assertEquals(listOf("now", "soon", "arm"), summary.toConsult.map { it.entry.id })
        val torso = summary.zone(BodyRegionId.TORSO, BodySide.FRONT)
        assertEquals(listOf("now", "soon", "late", "fine"), torso.moles.map { it.entry.id })
        assertEquals(2, torso.consultCount)
        // La luna sigue midiendo solo el tiempo: ni la zona ni los pendientes de foto cambian.
        assertEquals("late", torso.mostOverdue?.entry?.id)
        assertEquals(listOf("late"), summary.due.map { it.entry.id })
        assertEquals(listOf("late", "now", "fine", "soon", "arm"), summary.moles.map { it.entry.id })
    }

    private fun consultation(step: NextStep) = Consultation("photo", Instant.EPOCH, Advice(step), null, listOf("photo"))

    private fun MoleListEntry.at(side: BodySide, x: Double, y: Double) = copy(bodySide = side, bodyPointX = x, bodyPointY = y)

    private fun summary(interval: Int, vararg moles: MoleListEntry) =
        BodyMapSummary.of(moles.toList(), today, madrid, interval)

    private fun mole(id: String, daysAgo: Long, region: BodyRegionId = BodyRegionId.TORSO, title: String = id) =
        entry(id, today.minusDays(daysAgo).atTime(12, 0), region, title)

    private fun entry(id: String, photo: LocalDateTime, region: BodyRegionId = BodyRegionId.TORSO, title: String = id): MoleListEntry {
        val millis = photo.atZone(madrid).toInstant().toEpochMilli()
        return MoleListEntry(id, title, "", "", "", "", "", 1, millis, millis, region)
    }
}
