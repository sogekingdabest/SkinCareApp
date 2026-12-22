package com.monsteraltech.skincare.body.map

import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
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
        val torso = summary.zone(BodyRegionId.TORSO)
        assertEquals(2, torso.count)
        assertEquals(1, torso.dueCount)
        assertEquals("back", torso.mostOverdue?.entry?.id)
        assertEquals(0, summary.zone(BodyRegionId.RIGHT_ARM).count)
        assertNull(summary.zone(BodyRegionId.RIGHT_ARM).mostOverdue)
        // Los lunares sin zona no se pierden: cuentan como pendientes y tienen su propio grupo.
        assertEquals(listOf("lost", "back"), summary.due.map { it.entry.id })
        assertEquals(1, summary.zone(BodyRegionId.UNKNOWN).count)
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

    private fun summary(interval: Int, vararg moles: MoleListEntry) =
        BodyMapSummary.of(moles.toList(), today, madrid, interval)

    private fun mole(id: String, daysAgo: Long, region: BodyRegionId = BodyRegionId.TORSO, title: String = id) =
        entry(id, today.minusDays(daysAgo).atTime(12, 0), region, title)

    private fun entry(id: String, photo: LocalDateTime, region: BodyRegionId = BodyRegionId.TORSO, title: String = id): MoleListEntry {
        val millis = photo.atZone(madrid).toInstant().toEpochMilli()
        return MoleListEntry(id, title, "", "", "", "", "", 1, millis, millis, region)
    }
}
