package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.model.AnalysisData
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsultationTest {
    private fun photo(id: String, day: Int, level: String = "LOW", seenAt: Number? = null) = AnalysisData(
        id = id, moleId = "m", riskLevel = level, createdAt = Instant.parse("2026-12-%02dT10:00:00Z".format(day)),
        analysisMetadata = if (seenAt == null) emptyMap() else mapOf(Consultation.SEEN_AT_KEY to seenAt)
    )

    @Test fun `sin consejos de consultar no hay nada pendiente`() {
        assertNull(Consultation.of(emptyList()))
        assertNull(Consultation.of(listOf(photo("b", 2), photo("a", 1))))
    }

    @Test fun `una foto posterior que sale bien no retira el consejo`() {
        val shown = Consultation.of(listOf(photo("c", 3), photo("b", 2, "HIGH"), photo("a", 1)))!!
        assertTrue(shown.isPending)
        assertEquals("b", shown.photoId)
        assertEquals(NextStep.CONSULT_SOON, shown.advice.step)
    }

    @Test fun `manda el mas urgente y entre iguales el mas reciente, pero se marcan todos`() {
        val urgent = Consultation.of(listOf(photo("c", 3, "MEDIUM"), photo("b", 2, "VERY_HIGH"), photo("a", 1, "HIGH")))!!
        assertEquals("b", urgent.photoId)
        assertEquals(setOf("a", "b", "c"), urgent.photoIds.toSet())
        assertEquals("b", Consultation.of(listOf(photo("b", 2, "HIGH"), photo("a", 1, "HIGH")))!!.photoId)
    }

    @Test fun `lo ya visto no tapa un consejo nuevo`() {
        val shown = Consultation.of(listOf(photo("c", 3, "MEDIUM"), photo("a", 1, "VERY_HIGH", seenAt = 1_000L)))!!
        assertTrue(shown.isPending)
        assertEquals(listOf("c"), shown.photoIds)
    }

    @Test fun `si esta todo visto se cuenta y se deshace lo ultimo que se marco`() {
        // La base de datos devuelve los números de los metadatos como Double.
        val shown = Consultation.of(listOf(
            photo("d", 4), photo("c", 3, "MEDIUM", 5_000.0), photo("b", 2, "HIGH", 5_000.0), photo("a", 1, "VERY_HIGH", 1_000.0)))!!
        assertFalse(shown.isPending)
        assertEquals(Instant.ofEpochMilli(5_000), shown.seenAt)
        assertEquals("b", shown.photoId)
        assertEquals(setOf("b", "c"), shown.photoIds.toSet())
    }

    @Test fun `en una foto nueva manda el consejo pendiente solo si es mas urgente`() {
        val pending = Consultation.of(listOf(photo("a", 1, "HIGH")))!!
        assertTrue(pending.outweighs(null))
        for (step in listOf(NextStep.KEEP_TRACKING, NextStep.REPEAT_PHOTO, NextStep.CONSULT)) assertTrue(pending.outweighs(Advice(step)))
        for (step in listOf(NextStep.CONSULT_SOON, NextStep.CONSULT_NOW)) assertFalse(pending.outweighs(Advice(step)))
        assertFalse(Consultation.of(listOf(photo("a", 1, "HIGH", seenAt = 1_000L)))!!.outweighs(null))
    }

    @Test fun `una marca ilegible no calla el aviso`() {
        assertTrue(Consultation.of(listOf(photo("a", 1, "HIGH", seenAt = 0)))!!.isPending)
    }
}
