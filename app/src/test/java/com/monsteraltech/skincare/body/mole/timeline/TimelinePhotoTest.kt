package com.monsteraltech.skincare.body.mole.timeline

import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelinePhotoTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val mole = MoleListEntry("m", "Lunar", "", "Torso", "", "", "", 0, 0, 0)

    private fun photo(id: String, takenAt: String?, metadata: Map<String, Any> = emptyMap()) = AnalysisData(
        id = id, moleId = "m", riskLevel = "LOW",
        createdAt = takenAt?.let(Instant::parse) ?: Instant.EPOCH, analysisMetadata = metadata,
    )

    private fun timeline(vararg photos: AnalysisData, total: Int = photos.size) =
        AnalysisHistoryPage(mole, photos.toList(), total).timeline(madrid)

    @Test
    fun `los dias se cuentan por el calendario y no por horas`() {
        // 23:30 y 00:30 en Madrid: una hora, pero otro día.
        val rows = timeline(photo("b", "2026-12-15T23:30:00Z"), photo("a", "2026-12-15T22:30:00Z"))
        assertEquals(1, rows[0].daysSincePrevious)
        assertNull(rows[1].daysSincePrevious)
        assertEquals("16 dic 2026", rows[0].date)
    }

    @Test
    fun `una foto sin fecha no dice que es de 1970 ni cuenta dias`() {
        val rows = timeline(photo("b", "2026-12-15T10:00:00Z"), photo("a", null))
        assertNull(rows[1].date)
        assertNull(rows[0].daysSincePrevious)
    }

    @Test
    fun `solo es la primera foto si no quedan mas por cargar`() {
        assertEquals("Primera foto", timeline(photo("a", "2026-12-15T10:00:00Z")).single().summary)
        assertEquals("Sin comparar", timeline(photo("a", "2026-12-15T10:00:00Z"), total = 2).single().summary)
    }

    @Test
    fun `si no se pudo comparar la fila dice por que`() {
        val abstained = mapOf(ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
            ABCDEScores.EVOLUTION_REASON_KEY to "CURRENT_IMAGE_BLURRY")
        val rows = timeline(photo("b", "2026-12-15T10:00:00Z", abstained), photo("a", "2026-11-15T10:00:00Z"))
        assertEquals("No se ha podido comparar: la foto nueva está desenfocada", rows[0].summary)
        assertEquals(30, rows[0].daysSincePrevious)
    }
}
