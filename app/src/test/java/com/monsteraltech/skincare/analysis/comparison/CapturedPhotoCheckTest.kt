package com.monsteraltech.skincare.analysis.comparison

import com.monsteraltech.skincare.analysis.comparison.CapturedPhotoCheck.Result
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateObservationComparabilityUseCase
import com.monsteraltech.skincare.utils.OpenCvLibrary
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CapturedPhotoCheckTest {
    private val policy = EvaluateObservationComparabilityUseCase()
    private val check = CapturedPhotoCheck(OpenCvLibrary { false }, policy, Dispatchers.Unconfined)

    @Test fun `without the native library it does not know instead of rejecting the photo`() = runTest {
        assertNull(check(mockk()))
    }

    @Test fun `names what is wrong with a photo`() {
        assertEquals(Result.GOOD, check.resultOf(metrics()))
        assertEquals(Result.SMALL, check.resultOf(metrics(side = 200)))
        assertEquals(Result.BLURRY, check.resultOf(metrics(blurry = true)))
        assertEquals(Result.DARK, check.resultOf(metrics(brightness = 30f, optimal = false, under = true)))
        assertEquals(Result.BRIGHT, check.resultOf(metrics(brightness = 235f, optimal = false, over = true)))
        // Fuera del margen de luz sin llegar a quemada ni a negra.
        assertEquals(Result.DARK, check.resultOf(metrics(brightness = 70f, optimal = false)))
        assertEquals(Result.BRIGHT, check.resultOf(metrics(brightness = 190f, optimal = false)))
    }

    @Test fun `a photo is good exactly when the comparison accepts it`() {
        for (candidate in listOf(metrics(), metrics(side = 200), metrics(blurry = true), metrics(optimal = false),
            metrics(over = true), metrics(under = true))) {
            val comparable = policy("base", metrics(), candidate) is ObservationComparability.Comparable
            assertEquals(comparable, check.resultOf(candidate) == Result.GOOD)
        }
    }

    private fun metrics(
        side: Int = 1024, brightness: Float = 130f, optimal: Boolean = true, over: Boolean = false,
        under: Boolean = false, blurry: Boolean = false,
    ) = ObservationImageMetrics(width = side, height = side, brightness = brightness, isOptimalLighting = optimal,
        isOverexposed = over, isUnderexposed = under, sharpness = 100.0, isBlurry = blurry)
}
