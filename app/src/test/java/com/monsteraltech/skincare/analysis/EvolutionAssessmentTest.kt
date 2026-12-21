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

    @Test fun `the score of a registered pair follows the combined shape and colour change`() {
        assertEquals(0f, measured(shape = 0.1, colour = 0.05).score, 0f)
        assertEquals(1f, measured(shape = 0.2, colour = 0.05).score, 0f)
        assertEquals(2f, measured(shape = 0.35, colour = 0.2).score, 0f)
        assertEquals(3f, measured(shape = 0.5, colour = 0.4).score, 0f)
        assertEquals(AbcdeScoring.EVOLUTION_MAX, measured(shape = 1.0, colour = 1.0).score, 0f)
    }

    @Test fun `a measured description never claims a size comparison`() {
        val unchanged = measured(shape = 0.05, colour = 0.05).description
        assertTrue(unchanged, unchanged.startsWith("Sin cambios apreciables"))
        val changed = measured(shape = 0.4, colour = 0.3).description
        assertTrue(changed, changed.contains("forma") && changed.contains("color"))
        val slight = measured(shape = 0.15, colour = 0.15).description
        assertTrue(slight, slight.startsWith("Cambios leves"))
        listOf(unchanged, changed, slight).forEach { description ->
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
