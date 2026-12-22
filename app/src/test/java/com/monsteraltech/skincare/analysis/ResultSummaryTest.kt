package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.analysis.MelanomaAIDetector.RiskLevel
import com.monsteraltech.skincare.analysis.MelanomaAIDetector.UrgencyLevel
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultSummaryTest {
    private fun measured(shape: Double, colour: Double) =
        EvolutionAssessment.Measured("obs-0", LesionChangeMeasurements("test-change-v1", shape, colour))

    private fun abstained(reason: Reason) =
        EvolutionAssessment.Abstained(ObservationComparability.NotComparable(reason = reason, baselineObservationId = "obs-0"))

    private val unchanged = measured(0.1, 0.1)
    private val clearChange = measured(0.6, 0.7)

    @Test fun `el titular dice que ha cambiado y siempre avisa de que el tamano no se compara`() {
        val titles = mapOf(
            unchanged to "Sin cambios apreciables",
            measured(0.4, 0.1) to "Posible cambio de forma",
            measured(0.1, 0.4) to "Posible cambio de color",
            measured(0.4, 0.4) to "Posible cambio de forma y color",
            clearChange to "Cambio claro de forma y color"
        )
        titles.forEach { (evolution, title) ->
            val change = ChangeSummary.of(evolution)
            assertEquals(title, change.title)
            assertTrue(change.detail, change.detail.endsWith("El tamaño no se compara: míralo tú."))
        }
    }

    @Test fun `sin foto anterior no se habla de cambios`() {
        assertEquals("Sin foto anterior", ChangeSummary.of(EvolutionAssessment.NotRequested).title)
        assertEquals(ChangeSummary.of(EvolutionAssessment.NotRequested), ChangeSummary.of(abstained(Reason.NO_BASELINE)))
    }

    @Test fun `no poder comparar nunca suena a que todo sigue igual`() {
        (Reason.entries - Reason.NO_BASELINE).forEach { reason ->
            val change = ChangeSummary.of(abstained(reason))
            assertEquals(reason.name, "No se ha podido comparar", change.title)
            assertTrue(change.detail, change.detail.first().isUpperCase())
            assertTrue(change.detail, change.detail.endsWith("Eso no quiere decir que el lunar siga igual."))
        }
    }

    @Test fun `cuanto mas claro es el cambio mas urgente es la recomendacion`() {
        fun step(evolution: EvolutionAssessment) = Advice.of(evolution, RiskLevel.VERY_LOW, UrgencyLevel.ROUTINE).step
        assertEquals(NextStep.KEEP_TRACKING, step(unchanged))
        assertEquals(NextStep.REPEAT_PHOTO, step(measured(0.4, 0.1)))
        assertEquals(NextStep.CONSULT, step(measured(0.4, 0.4)))
        assertEquals(NextStep.CONSULT_SOON, step(clearChange))
    }

    @Test fun `dos fotos parecidas nunca rebajan lo que pide el analisis de la foto`() {
        val expected = mapOf(
            RiskLevel.VERY_LOW to NextStep.KEEP_TRACKING, RiskLevel.LOW to NextStep.KEEP_TRACKING,
            RiskLevel.MEDIUM to NextStep.CONSULT, RiskLevel.HIGH to NextStep.CONSULT_SOON, RiskLevel.VERY_HIGH to NextStep.CONSULT_NOW
        )
        expected.forEach { (risk, step) ->
            assertEquals(risk.name, step, Advice.of(unchanged, risk, UrgencyLevel.ROUTINE).step)
            assertEquals(risk.name, step, Advice.of(EvolutionAssessment.NotRequested, risk, UrgencyLevel.ROUTINE).step)
        }
        // Tres factores críticos piden cita ya, aunque la puntuación se quede en medio.
        assertEquals(NextStep.CONSULT_NOW, Advice.of(unchanged, RiskLevel.MEDIUM, UrgencyLevel.URGENT).step)
        assertEquals(NextStep.CONSULT_SOON, Advice.of(unchanged, RiskLevel.LOW, UrgencyLevel.CONSULT).step)
    }

    @Test fun `al pedir cita se dice por que`() {
        val look = Advice.of(unchanged, RiskLevel.MEDIUM, UrgencyLevel.MONITOR)
        assertTrue(look.detail, look.detail.startsWith("Es por el aspecto del lunar en el análisis automático"))
        val change = Advice.of(clearChange, RiskLevel.MEDIUM, UrgencyLevel.MONITOR)
        assertTrue(change.detail, change.detail.startsWith("Es por el cambio respecto a la foto anterior."))
        val tracking = Advice.of(unchanged, RiskLevel.LOW, UrgencyLevel.ROUTINE)
        assertEquals(NextStep.KEEP_TRACKING.detail, tracking.detail)
        assertEquals("Sigue con tus fotos. ${NextStep.KEEP_TRACKING.detail}", tracking.text)
    }

    @Test fun `solo se ofrece repetir si otra foto puede aclarar la comparacion`() {
        assertTrue(Advice.isWorthRepeating(abstained(Reason.CURRENT_IMAGE_BLURRY)))
        // Un cambio muy grande también impide alinear las fotos.
        assertTrue(Advice.isWorthRepeating(abstained(Reason.REGISTRATION_UNRELIABLE)))
        assertTrue(Advice.isWorthRepeating(measured(0.1, 0.4)))
        assertFalse(Advice.isWorthRepeating(abstained(Reason.BASELINE_IMAGE_BLURRY)))
        assertFalse(Advice.isWorthRepeating(EvolutionAssessment.NotRequested))
        assertFalse(Advice.isWorthRepeating(unchanged))
    }

    @Test fun `ningun texto habla de riesgo ni da porcentajes`() {
        val evolutions = listOf(EvolutionAssessment.NotRequested, unchanged, measured(0.4, 0.1), measured(0.1, 0.4),
            measured(0.4, 0.4), clearChange) + Reason.entries.map(::abstained)
        val texts = evolutions.flatMap { evolution ->
            val change = ChangeSummary.of(evolution)
            listOf(change.title, change.detail) + RiskLevel.entries.flatMap { risk ->
                UrgencyLevel.entries.map { Advice.of(evolution, risk, it).text }
            }
        }
        texts.forEach { text ->
            assertFalse(text, text.contains("riesgo", ignoreCase = true))
            assertFalse(text, text.contains('%'))
        }
    }
}
