package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateLesionRegistrationUseCase
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateObservationComparabilityUseCase
import com.monsteraltech.skincare.utils.OpenCvLibrary
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ComparisonWithoutOpenCvTest {
    /** Un [LinkageError] no es una Exception: sin tratarlo, analizar un seguimiento cerraba la app. */
    @Test fun `sin la biblioteca nativa la comparacion se abstiene y libera la foto anterior`() = runTest {
        val previous = mockk<Bitmap>(relaxed = true)
        val decoder = mockk<LocalObservationImageDecoder>()
        coEvery { decoder.decode("anterior") } returns previous
        val preparer = LocalObservationComparisonPreparer(
            decoder, EvaluateObservationComparabilityUseCase(), mockk(),
            EvaluateLesionRegistrationUseCase(), OpenCvLibrary { false }
        )

        val prepared = preparer.prepare(mockk(), MoleObservation("obs-1", "m-1", "anterior", 0L))

        val assessment = (prepared as PreparedObservationComparison.Abstained).assessment
        assertEquals(ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED, assessment.reason)
        assertEquals("obs-1", assessment.baselineObservationId)
        verify { previous.recycle() }
    }
}
