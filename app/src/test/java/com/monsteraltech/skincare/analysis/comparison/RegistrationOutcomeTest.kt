package com.monsteraltech.skincare.analysis.comparison

import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.LesionRegistrationMetrics
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.body.mole.domain.usecase.EvaluateLesionRegistrationUseCase
import org.junit.Assert.assertEquals
import org.junit.Test

class RegistrationOutcomeTest {
    private val metrics = ObservationImageMetrics(
        width = 1024, height = 768, brightness = 120f, isOptimalLighting = true,
        isOverexposed = false, isUnderexposed = false, sharpness = 100.0, isBlurry = false
    )
    private val quality = ObservationComparability.Comparable("obs-1", metrics, metrics)
    private val changes = LesionChangeMeasurements("test-change-v1", shapeChange = 0.18, colorChange = 0.12)
    private val alignment = LesionAlignment(
        baselineCenterX = 0.5, baselineCenterY = 0.5, currentCenterX = 0.52, currentCenterY = 0.48,
        scale = 1.03, clockwiseDegrees = 2.0, currentAreaFraction = 0.13
    )
    private val gate = EvaluateLesionRegistrationUseCase()

    private fun registration(iou: Double) = LesionPairRegistrationResult.Registered(
        metrics = LesionRegistrationMetrics(
            algorithmVersion = "test-v1",
            baselineAreaFraction = 0.12,
            currentAreaFraction = 0.13,
            originalCentroidDistance = 0.04,
            appliedScale = 1.03,
            appliedRotationDegrees = 2.0,
            alignedMaskIou = iou
        ),
        changes = changes,
        alignment = alignment
    )

    private fun prepared(result: LesionPairRegistrationResult) =
        preparedFromRegistration(result, quality) { gate(it) }

    @Test fun `a reliable registration exposes the changes measured on that pair`() {
        val ready = prepared(registration(iou = 0.82)) as PreparedObservationComparison.Ready
        assertEquals(quality, ready.assessment)
        assertEquals(changes, ready.changes)
        assertEquals(alignment, ready.alignment)
    }

    @Test fun `a registration below the gate abstains even though changes were computed`() {
        val abstained = prepared(registration(iou = 0.2)) as PreparedObservationComparison.Abstained
        assertEquals(ObservationComparability.Reason.REGISTRATION_UNRELIABLE, abstained.assessment.reason)
        assertEquals("obs-1", abstained.assessment.baselineObservationId)
    }

    @Test fun `every registration failure stage becomes a typed abstention`() {
        val expected = mapOf(
            LesionPairRegistrationResult.FailureStage.BASELINE_SEGMENTATION to
                ObservationComparability.Reason.BASELINE_SEGMENTATION_FAILED,
            LesionPairRegistrationResult.FailureStage.CURRENT_SEGMENTATION to
                ObservationComparability.Reason.CURRENT_SEGMENTATION_FAILED,
            LesionPairRegistrationResult.FailureStage.REGISTRATION to
                ObservationComparability.Reason.REGISTRATION_UNRELIABLE,
            LesionPairRegistrationResult.FailureStage.CHANGE_MEASUREMENT to
                ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED
        )
        assertEquals(LesionPairRegistrationResult.FailureStage.entries.toSet(), expected.keys)
        expected.forEach { (stage, reason) ->
            val abstained = prepared(LesionPairRegistrationResult.Failed(stage, "detalle"))
                as PreparedObservationComparison.Abstained
            assertEquals(stage.name, reason, abstained.assessment.reason)
            assertEquals(stage.name, "obs-1", abstained.assessment.baselineObservationId)
            assertEquals(stage.name, "detalle", abstained.assessment.detail)
        }
    }
}
