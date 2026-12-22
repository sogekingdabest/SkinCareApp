package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import com.monsteraltech.skincare.body.mole.domain.model.LesionRegistrationMetrics
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateLesionRegistrationUseCase
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateObservationComparabilityUseCase
import com.monsteraltech.skincare.camera.guidance.ImageQualityAnalyzer
import com.monsteraltech.skincare.utils.OpenCvLibrary
import kotlinx.coroutines.CancellationException
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import javax.inject.Inject

/**
 * Implementación para las referencias locales del esquema actual.
 *
 * La decodificación limita el lado mayor para evitar cargar una imagen
 * histórica a resolución completa en memoria. Los esquemas remotos se
 * rechazan explícitamente hasta disponer de un almacén de imágenes estable.
 */
class LocalObservationComparisonPreparer @Inject constructor(
    private val imageDecoder: LocalObservationImageDecoder,
    private val evaluator: EvaluateObservationComparabilityUseCase,
    private val registrationEngine: LesionPairRegistrationEngine,
    private val evaluateRegistration: EvaluateLesionRegistrationUseCase,
    private val openCv: OpenCvLibrary
) : ObservationComparisonPreparer {

    override suspend fun prepare(
        currentBitmap: Bitmap,
        baseline: MoleObservation
    ): PreparedObservationComparison {
        val baselineBitmap = try {
            imageDecoder.decode(baseline.imageReference)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return unreadable(baseline, error.message)
        } ?: return unreadable(baseline, "La referencia no contiene una imagen válida")

        return try {
            openCv.requireLoaded()
            val baselineMetrics = analyze(baselineBitmap)
            val currentMetrics = analyze(currentBitmap)
            when (
                val assessment = evaluator(
                    baselineObservationId = baseline.id,
                    baseline = baselineMetrics,
                    current = currentMetrics
                )
            ) {
                is ObservationComparability.Comparable ->
                    prepareRegistration(
                        baselineBitmap = baselineBitmap,
                        currentBitmap = currentBitmap,
                        qualityAssessment = assessment
                    )
                is ObservationComparability.NotComparable ->
                    PreparedObservationComparison.Abstained(assessment)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: LinkageError) {
            // Sin OpenCV no hay comparación, pero el análisis sigue y avisa del motor que falta.
            notComparable(baseline, ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED, error.message)
        } catch (error: Exception) {
            unreadable(baseline, error.message)
        } finally {
            // Los cambios ya están medidos: la imagen base no se retiene.
            baselineBitmap.recycle()
        }
    }

    private suspend fun prepareRegistration(
        baselineBitmap: Bitmap,
        currentBitmap: Bitmap,
        qualityAssessment: ObservationComparability.Comparable
    ): PreparedObservationComparison = preparedFromRegistration(
        registration = registrationEngine.register(
            baselineBitmap = baselineBitmap,
            currentBitmap = currentBitmap
        ),
        qualityAssessment = qualityAssessment,
        isReliable = { metrics -> evaluateRegistration(metrics) }
    )

    private suspend fun analyze(bitmap: Bitmap): ObservationImageMetrics {
        val rgba = Mat()
        val gray = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val quality = qualityAnalyzer.analyze(gray)
            ObservationImageMetrics(
                width = bitmap.width,
                height = bitmap.height,
                brightness = quality.brightness,
                isOptimalLighting = quality.isOptimalLighting,
                isOverexposed = quality.isOverexposed,
                isUnderexposed = quality.isUnderexposed,
                sharpness = quality.sharpness,
                isBlurry = quality.isBlurry
            )
        } finally {
            gray.release()
            rgba.release()
        }
    }

    private fun unreadable(
        baseline: MoleObservation,
        detail: String?
    ) = notComparable(
        baseline = baseline,
        reason = ObservationComparability.Reason.BASELINE_IMAGE_UNREADABLE,
        detail = detail
    )

    private fun notComparable(
        baseline: MoleObservation,
        reason: ObservationComparability.Reason,
        detail: String?
    ) = notComparable(baseline.id, reason, detail)

    private companion object {
        val qualityAnalyzer = ImageQualityAnalyzer()
    }
}

/**
 * Traduce el registro de la pareja a cambios medidos o a una abstención
 * tipada. Un registro fallido o fuera de los umbrales nunca expone cambios.
 */
internal fun preparedFromRegistration(
    registration: LesionPairRegistrationResult,
    qualityAssessment: ObservationComparability.Comparable,
    isReliable: (LesionRegistrationMetrics) -> Boolean
): PreparedObservationComparison {
    val baselineId = qualityAssessment.baselineObservationId
    return when (registration) {
        is LesionPairRegistrationResult.Registered ->
            if (isReliable(registration.metrics)) {
                PreparedObservationComparison.Ready(
                    assessment = qualityAssessment,
                    registrationMetrics = registration.metrics,
                    changes = registration.changes
                )
            } else {
                notComparable(
                    baselineObservationId = baselineId,
                    reason = ObservationComparability.Reason.REGISTRATION_UNRELIABLE,
                    detail = "iou=${registration.metrics.alignedMaskIou}, " +
                        "scale=${registration.metrics.appliedScale}, " +
                        "centroid=${registration.metrics.originalCentroidDistance}"
                )
            }
        is LesionPairRegistrationResult.Failed -> {
            val reason = when (registration.stage) {
                LesionPairRegistrationResult.FailureStage.BASELINE_SEGMENTATION ->
                    ObservationComparability.Reason.BASELINE_SEGMENTATION_FAILED
                LesionPairRegistrationResult.FailureStage.CURRENT_SEGMENTATION ->
                    ObservationComparability.Reason.CURRENT_SEGMENTATION_FAILED
                LesionPairRegistrationResult.FailureStage.REGISTRATION ->
                    ObservationComparability.Reason.REGISTRATION_UNRELIABLE
                LesionPairRegistrationResult.FailureStage.CHANGE_MEASUREMENT ->
                    ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED
            }
            notComparable(baselineId, reason, registration.detail)
        }
    }
}

private fun notComparable(
    baselineObservationId: String,
    reason: ObservationComparability.Reason,
    detail: String?
) = PreparedObservationComparison.Abstained(
    assessment = ObservationComparability.NotComparable(
        reason = reason,
        baselineObservationId = baselineObservationId,
        detail = detail
    )
)
