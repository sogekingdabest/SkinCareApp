package com.monsteraltech.skincare.body.mole.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ABCDEScoresTest {

    @Test
    fun `an unmeasured diameter stays unmeasured after a map round trip`() {
        val scores = ABCDEScores(
            asymmetryScore = 1f, borderScore = 2f, colorScore = 3f,
            diameterScore = null, evolutionScore = 0f, totalScore = 4.2f
        )

        val map = scores.toMap()
        assertFalse(map.containsKey("diameterScore"))

        val restored = ABCDEScores.fromMap(map)
        assertNull(restored.diameterScore)
        assertEquals(scores, restored)
    }

    @Test
    fun `a measured diameter and a measured E of zero survive the map round trip`() {
        val scores = ABCDEScores(
            asymmetryScore = 1f, borderScore = 2f, colorScore = 3f,
            diameterScore = 0f, evolutionScore = 0f, totalScore = 3f
        )

        assertEquals(scores, ABCDEScores.fromMap(scores.toMap()))
    }
}
