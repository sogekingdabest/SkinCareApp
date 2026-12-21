package com.monsteraltech.skincare.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AbcdeScoringTest {

    @Test fun `the normalisation constants are derived from the criterion ranges`() {
        assertEquals(8.9f, AbcdeScoring.BASE_MAX, 1e-5f)
        // 11,9 histórico = máximo base + máximo de E sumado.
        assertEquals(11.9f, AbcdeScoring.COMBINED_NORMALIZATION, 1e-5f)
    }

    @Test fun `with every criterion measured the total is the plain weighted sum`() {
        val total = AbcdeScoring.totalScore(asymmetry = 1f, border = 4f, color = 3f, diameter = 2f, evolution = null)
        assertEquals(1.3f + 0.4f + 1.5f + 1f, total, 1e-5f)
    }

    @Test fun `an uncalibrated diameter is excluded and the total keeps its scale`() {
        val total = AbcdeScoring.totalScore(asymmetry = 1f, border = 4f, color = 3f, diameter = null, evolution = null)
        assertEquals((1.3f + 0.4f + 1.5f) * 8.9f / 6.4f, total, 1e-4f)
        val maximum = AbcdeScoring.totalScore(2f, 8f, 6f, diameter = null, evolution = null)
        assertEquals(AbcdeScoring.BASE_MAX, maximum, 1e-4f)
        assertEquals(0f, AbcdeScoring.totalScore(0f, 0f, 0f, diameter = null, evolution = null), 0f)
    }

    @Test fun `an unmeasured diameter never lowers the total like a zero score would`() {
        val unmeasured = AbcdeScoring.totalScore(1.5f, 3f, 4f, diameter = null, evolution = null)
        val countedAsZero = AbcdeScoring.totalScore(1.5f, 3f, 4f, diameter = 0f, evolution = null)
        assertTrue(unmeasured > countedAsZero)
    }

    @Test fun `evolution multiplies the renormalised total`() {
        val base = AbcdeScoring.totalScore(1f, 4f, 3f, diameter = null, evolution = null)
        val evolved = AbcdeScoring.totalScore(1f, 4f, 3f, diameter = null, evolution = 2f)
        assertEquals(base * 1.4f, evolved, 1e-4f)
    }

    @Test fun `risk thresholds are unchanged on the base scale`() {
        assertEquals(ABCDEAnalyzerOpenCV.RiskLevel.LOW, AbcdeScoring.riskLevel(4.74f))
        assertEquals(ABCDEAnalyzerOpenCV.RiskLevel.MEDIUM, AbcdeScoring.riskLevel(4.75f))
        assertEquals(ABCDEAnalyzerOpenCV.RiskLevel.HIGH, AbcdeScoring.riskLevel(6.8f))
    }

    @Test fun `combination normalisation saturates at one`() {
        assertEquals(0.5f, AbcdeScoring.normalizedForCombination(5.95f), 1e-5f)
        assertEquals(1f, AbcdeScoring.normalizedForCombination(14.24f), 0f)
    }
}
