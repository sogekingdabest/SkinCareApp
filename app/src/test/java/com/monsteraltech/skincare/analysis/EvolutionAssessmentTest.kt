package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvolutionAssessmentTest {
    private fun measured(shape: Double, colour: Double) =
        EvolutionAssessment.Measured("obs-0", LesionChangeMeasurements("test-change-v1", shape, colour))

    @Test fun `segmentation jitter and a small colour shift stay at zero`() {
        // IoU 0,80 tras alinear y una diferencia H-S pequeña: ruido habitual del mismo lunar.
        assertEquals(0f, measured(shape = 0.2, colour = 0.1).score, 0f)
        assertEquals(0f, measured(shape = 0.3, colour = 0.3).score, 0f)
    }

    @Test fun `a single channel never scores above one`() {
        // Forma en el límite de la compuerta de fiabilidad (IoU 0,35): antes daba E = 2 por sí sola.
        assertEquals(1f, measured(shape = 0.65, colour = 0.0).score, 0f)
        assertEquals(1f, measured(shape = 0.0, colour = 1.0).score, 0f)
        assertEquals(1f, measured(shape = 0.35, colour = 0.29).score, 0f)
    }

    @Test fun `higher scores need change above the noise in both shape and colour`() {
        assertEquals(2f, measured(shape = 0.35, colour = 0.35).score, 0f)
        assertEquals(2f, measured(shape = 0.65, colour = 0.55).score, 0f)
        assertEquals(2f, measured(shape = 0.45, colour = 0.9).score, 0f)
        assertEquals(AbcdeScoring.EVOLUTION_MAX, measured(shape = 0.55, colour = 0.65).score, 0f)
    }

    @Test fun `a measured description never claims a size comparison`() {
        val unchanged = measured(shape = 0.2, colour = 0.1).description
        assertTrue(unchanged, unchanged.startsWith("Sin cambios por encima del margen de ruido"))
        val changed = measured(shape = 0.4, colour = 0.4).description
        assertTrue(changed, changed.contains("forma") && changed.contains("color"))
        val shapeOnly = measured(shape = 0.4, colour = 0.1).description
        assertTrue(shapeOnly, shapeOnly.contains("forma") && !shapeOnly.contains("color"))
        listOf(unchanged, changed, shapeOnly).forEach { description ->
            assertTrue(description, description.endsWith("Tamaño no comparado (sin referencia de escala)."))
            assertFalse(description, Regex("\\d+\\s*%").containsMatchIn(description))
        }
    }

    @Test fun `no abstention reason ever produces a score`() {
        ObservationComparability.Reason.entries.forEach { reason ->
            val abstained = EvolutionAssessment.Abstained(
                ObservationComparability.NotComparable(reason = reason, baselineObservationId = "obs-0")
            )
            assertNull(reason.name, abstained.score)
            assertTrue(reason.name, abstained.description.startsWith("no calculada ("))
            assertTrue(reason.name, EvolutionAssessment.reasonText(reason).isNotBlank())
        }
    }

    @Test fun `a capture without a previous observation has no evolution at all`() {
        assertNull(EvolutionAssessment.NotRequested.score)
    }
}
