package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import android.util.Log
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability.Reason
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateObservationComparabilityUseCase
import com.monsteraltech.skincare.di.DefaultDispatcher
import com.monsteraltech.skincare.utils.OpenCvLibrary
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Dice, antes de analizar una foto, si se podrá comparar con otras. Usa la misma regla que la
 * comparación, para que una foto dada por buena no se rechace después.
 */
class CapturedPhotoCheck @Inject constructor(
    private val openCv: OpenCvLibrary,
    private val policy: EvaluateObservationComparabilityUseCase,
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {
    enum class Result { GOOD, DARK, BRIGHT, BLURRY, SMALL }

    /** Null si no se ha podido medir: no se sabe, y no es motivo para frenar la foto. */
    suspend operator fun invoke(bitmap: Bitmap): Result? = withContext(dispatcher) {
        if (!openCv.load()) return@withContext null
        try {
            resultOf(measureImage(bitmap))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "No se ha podido medir la foto", error)
            null
        }
    }

    internal fun resultOf(metrics: ObservationImageMetrics): Result = when (policy.issueWith(metrics)) {
        null -> Result.GOOD
        Reason.CURRENT_IMAGE_TOO_SMALL -> Result.SMALL
        Reason.CURRENT_IMAGE_BLURRY -> Result.BLURRY
        // Con zonas quemadas y oscuras a la vez manda el brillo medio, como en la guía de la cámara.
        else -> if (metrics.isOverexposed || (!metrics.isUnderexposed && metrics.brightness > MID_BRIGHTNESS)) Result.BRIGHT else Result.DARK
    }

    private companion object {
        const val TAG = "CapturedPhotoCheck"
        const val MID_BRIGHTNESS = 128f
    }
}
