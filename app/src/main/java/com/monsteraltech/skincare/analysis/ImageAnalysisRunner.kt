package com.monsteraltech.skincare.analysis

import android.graphics.Bitmap

interface ImageAnalysisRunner {
    /**
     * @param evolution criterio E ya resuelto sobre la pareja registrada; el
     * procesador no compara imágenes, solo lo puntúa junto con A–D.
     */
    suspend fun processImage(
        bitmap: Bitmap,
        evolution: EvolutionAssessment = EvolutionAssessment.NotRequested,
        config: AnalysisConfiguration = AnalysisConfiguration.default(),
        onProgress: (AnalysisProgress) -> Unit = {}
    ): AnalysisOutcome

    fun close()
}

/** Native operations are isolated so orchestration can be tested without loading OpenCV or LiteRT. */
interface AnalysisEngines {
    fun prepare(bitmap: Bitmap, config: AnalysisConfiguration): Bitmap
    suspend fun infer(bitmap: Bitmap): MelanomaAIDetector.AIInferenceResult
    suspend fun analyzeABCDE(bitmap: Bitmap, evolution: EvolutionAssessment): ABCDEAnalyzerOpenCV.ABCDEResult
    fun combine(ai: MelanomaAIDetector.AIInferenceResult, abcde: ABCDEAnalyzerOpenCV.ABCDEResult): MelanomaAIDetector.CombinedAnalysisResult
    fun close()
}
