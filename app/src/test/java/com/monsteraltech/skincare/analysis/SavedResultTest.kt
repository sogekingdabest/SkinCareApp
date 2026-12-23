package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedResultTest {
    private fun saved(
        level: String = "LOW", score: Float? = null, metadata: Map<String, Any> = emptyMap(), recommendation: String = ""
    ) = AnalysisData(
        id = "a", moleId = "m", riskLevel = level, recommendation = recommendation,
        abcdeScores = ABCDEScores(evolutionScore = score), analysisMetadata = metadata
    )

    private fun measured(shape: Double, color: Double) = mapOf(
        ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_MEASURED,
        ABCDEScores.EVOLUTION_BASELINE_KEY to "anterior",
        ABCDEScores.EVOLUTION_ALGORITHM_KEY to "v1",
        ABCDEScores.EVOLUTION_SHAPE_CHANGE_KEY to shape,
        ABCDEScores.EVOLUTION_COLOR_CHANGE_KEY to color
    )

    @Test fun `el cambio guardado se cuenta como en la pantalla de resultado`() {
        val result = SavedResult.of(saved(score = 1f, metadata = measured(0.1, 0.45)), isFirstPhoto = false)
        assertEquals("Posible cambio de color", result.change.title)
        assertEquals(NextStep.REPEAT_PHOTO, result.advice!!.step)
    }

    @Test fun `la primera foto no se confunde con una que se guardo sin comparar`() {
        assertEquals("Primera foto", SavedResult.of(saved(), isFirstPhoto = true).change.title)
        assertEquals("Sin comparar", SavedResult.of(saved(), isFirstPhoto = false).change.title)
    }

    @Test fun `una abstencion dice el motivo y no suena a que todo sigue igual`() {
        fun abstained(reason: String) = SavedResult.of(saved(metadata = mapOf(
            ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
            ABCDEScores.EVOLUTION_REASON_KEY to reason)), isFirstPhoto = false).change
        assertTrue(abstained("CURRENT_IMAGE_BLURRY").detail.startsWith("La foto nueva está desenfocada"))
        for (reason in listOf("CURRENT_IMAGE_BLURRY", "MOTIVO_DESCONOCIDO")) {
            assertEquals("No se ha podido comparar", abstained(reason).title)
            assertTrue(abstained(reason).detail.endsWith("Eso no quiere decir que el lunar siga igual."))
        }
    }

    @Test fun `una puntuacion antigua sin sus medidas no se presenta como un cambio de ahora`() {
        val change = SavedResult.of(saved(score = 3f), isFirstPhoto = false).change
        assertEquals("Comparada con un método anterior", change.title)
    }

    @Test fun `las recomendaciones antiguas se redactan sin hablar de riesgo`() {
        val old = "🔶 Riesgo alto identificado. Consulte con un dermatólogo en las próximas 2-4 semanas."
        val steps = mapOf(
            "VERY_LOW" to NextStep.KEEP_TRACKING, "BAJO" to NextStep.KEEP_TRACKING, "MEDIUM" to NextStep.CONSULT,
            "ALTO" to NextStep.CONSULT_SOON, "MUY ALTO" to NextStep.CONSULT_NOW
        )
        for ((level, step) in steps) {
            val advice = SavedResult.of(saved(level, recommendation = old), isFirstPhoto = true).advice!!
            assertEquals(level, step, advice.step)
            assertFalse(level, advice.text.contains("riesgo", ignoreCase = true))
        }
    }

    @Test fun `la urgencia guardada tambien cuenta`() {
        val advice = SavedResult.of(saved("LOW", metadata = mapOf("urgencyLevel" to "URGENT")), isFirstPhoto = true).advice!!
        assertEquals(NextStep.CONSULT_NOW, advice.step)
    }

    @Test fun `sin resultado guardado no se inventa una recomendacion`() {
        assertNull(SavedResult.of(saved(level = ""), isFirstPhoto = true).advice)
    }
}
