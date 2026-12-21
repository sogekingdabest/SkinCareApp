package com.monsteraltech.skincare.body.mole.model

import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedEvolutionTest {

    @Test fun `a measured E of zero is shown, not hidden`() {
        val metadata = mapOf<String, Any>(ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_MEASURED)
        assertEquals(SavedEvolution.Measured(0f), SavedEvolution.of(ABCDEScores(evolutionScore = 0f), metadata))
        assertEquals(SavedEvolution.Measured(2f), SavedEvolution.of(ABCDEScores(evolutionScore = 2f), metadata))
    }

    @Test fun `an abstention is recovered from the metadata with its reason`() {
        val metadata = mapOf<String, Any>(
            ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
            ABCDEScores.EVOLUTION_REASON_KEY to "REGISTRATION_UNRELIABLE"
        )
        assertEquals(
            SavedEvolution.NotComparable(ObservationComparability.Reason.REGISTRATION_UNRELIABLE),
            SavedEvolution.of(ABCDEScores(evolutionScore = null), metadata)
        )
    }

    @Test fun `an unknown saved reason still reads as not comparable`() {
        val metadata = mapOf<String, Any>(
            ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
            ABCDEScores.EVOLUTION_REASON_KEY to "A_FUTURE_REASON"
        )
        assertEquals(SavedEvolution.NotComparable(null), SavedEvolution.of(ABCDEScores(), metadata))
    }

    @Test fun `first observations and older records have no evolution row`() {
        assertEquals(SavedEvolution.NotRequested, SavedEvolution.of(ABCDEScores(), emptyMap()))
    }
}
