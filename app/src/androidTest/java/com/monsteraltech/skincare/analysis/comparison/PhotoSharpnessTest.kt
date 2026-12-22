package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.analysis.comparison.CapturedPhotoCheck.Result
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateObservationComparabilityUseCase
import com.monsteraltech.skincare.testing.syntheticLesion
import com.monsteraltech.skincare.utils.OpenCvLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoSharpnessTest {
    private val check = CapturedPhotoCheck(OpenCvLibrary(), EvaluateObservationComparabilityUseCase(), Dispatchers.Default)

    /** La guía mide a 480 px: la misma escena guardada a más tamaño no puede pasar a ser borrosa. */
    @Test fun theVerdictDoesNotDependOnThePhotoSize() = runBlocking {
        val outOfFocus = Bitmap.createScaledBitmap(syntheticLesion(), 40, 40, true)
        for (side in listOf(600, 1200, 2400)) {
            assertEquals("Nítida a $side", Result.GOOD, check(syntheticLesion(side)))
            assertEquals("Desenfocada a $side", Result.BLURRY, check(Bitmap.createScaledBitmap(outOfFocus, side, side, true)))
        }
    }
}
