package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import com.monsteraltech.skincare.body.mole.domain.model.ObservationImageMetrics
import com.monsteraltech.skincare.camera.guidance.ImageQualityAnalyzer
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Lado menor de las imágenes con las que mide la guía de la cámara. La nitidez depende del tamaño: a
 * tamaño completo, una foto bien enfocada queda por debajo del límite que la guía acaba de dar por bueno.
 */
private const val MEASURED_SIDE = 480

/** Luz y nitidez de una foto. OpenCV tiene que estar cargado. */
internal suspend fun measureImage(bitmap: Bitmap): ObservationImageMetrics {
    val rgba = Mat()
    val gray = Mat()
    return try {
        Utils.bitmapToMat(bitmap, rgba)
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val scale = MEASURED_SIDE.toDouble() / minOf(bitmap.width, bitmap.height)
        if (scale < 1) Imgproc.resize(gray, gray, Size(), scale, scale, Imgproc.INTER_AREA)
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

private val qualityAnalyzer = ImageQualityAnalyzer()
