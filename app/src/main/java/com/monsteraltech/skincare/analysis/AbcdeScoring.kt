package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements

/**
 * Agregación numérica de los criterios ABCDE, sin dependencias de OpenCV.
 *
 * Los pesos 1,3/0,1/0,5/0,5 y el corte 4,75 proceden del TDS de Stolz, con la
 * "D" reinterpretada como diámetro (decisión propia de la app, no validada).
 * Rangos: A∈[0,2], B∈[0,8], C∈[0,6], D∈[0,5]; máximo base [BASE_MAX] = 8,9.
 *
 * Un criterio no medido (hoy, D sin referencia física de escala) no puntúa y
 * el total se renormaliza sobre los criterios medidos. Así conserva la escala
 * 0–8,9 que usan los umbrales, la normalización combinada y la comparación con
 * la valoración del usuario, sin sesgar el resultado hacia "bajo riesgo" como
 * haría contar el criterio ausente como 0.
 */
object AbcdeScoring {
    const val ASYMMETRY_MAX = 2f
    const val BORDER_MAX = 8f
    const val COLOR_MAX = 6f
    const val DIAMETER_MAX = 5f
    const val EVOLUTION_MAX = 3f

    private const val ASYMMETRY_WEIGHT = 1.3f
    private const val BORDER_WEIGHT = 0.1f
    private const val COLOR_WEIGHT = 0.5f
    private const val DIAMETER_WEIGHT = 0.5f
    private const val EVOLUTION_FACTOR = 0.2f

    private const val MEDIUM_RISK_THRESHOLD = 4.75f
    private const val HIGH_RISK_THRESHOLD = 6.8f

    /** Máximo de 1,3A + 0,1B + 0,5C + 0,5D con todos los criterios medidos. */
    const val BASE_MAX =
        ASYMMETRY_MAX * ASYMMETRY_WEIGHT + BORDER_MAX * BORDER_WEIGHT +
            COLOR_MAX * COLOR_WEIGHT + DIAMETER_MAX * DIAMETER_WEIGHT

    /**
     * Divisor histórico (11,9) de la puntuación combinada: máximo base más el
     * máximo de E como si E se sumara. E multiplica (×(1 + 0,2E), máximo real
     * 14,24); se conserva el valor para no mover las bandas de riesgo de los
     * resultados sin evolución en este cambio.
     */
    const val COMBINED_NORMALIZATION = BASE_MAX + EVOLUTION_MAX

    /**
     * @param diameter puntuación D o null si el diámetro no se ha medido.
     * @param evolution puntuación E o null si no hay comparación temporal.
     */
    fun totalScore(
        asymmetry: Float,
        border: Float,
        color: Float,
        diameter: Float?,
        evolution: Float?
    ): Float {
        var measured = asymmetry * ASYMMETRY_WEIGHT + border * BORDER_WEIGHT + color * COLOR_WEIGHT
        var measuredMax = ASYMMETRY_MAX * ASYMMETRY_WEIGHT + BORDER_MAX * BORDER_WEIGHT +
            COLOR_MAX * COLOR_WEIGHT
        if (diameter != null) {
            measured += diameter * DIAMETER_WEIGHT
            measuredMax += DIAMETER_MAX * DIAMETER_WEIGHT
        }
        var total = measured * (BASE_MAX / measuredMax)
        if (evolution != null) total *= 1f + evolution * EVOLUTION_FACTOR
        return total
    }

    /**
     * Puntuación E (0–3) de los cambios medidos sobre una pareja registrada.
     *
     * Conserva los cortes 0,2/0,5/0,8 de la heurística anterior, que sumaba
     * también el cambio de tamaño; sin referencia de escala el tamaño no entra.
     * Son cortes heurísticos: falta medir en dispositivos reales la tasa de
     * "cambio" entre dos fotos del mismo lunar sin cambios.
     */
    fun evolutionScore(changes: LesionChangeMeasurements): Float {
        val totalChange = changes.shapeChange + changes.colorChange
        return when {
            totalChange < 0.2 -> 0f
            totalChange < 0.5 -> 1f
            totalChange < 0.8 -> 2f
            else -> EVOLUTION_MAX
        }
    }

    fun riskLevel(totalScore: Float): ABCDEAnalyzerOpenCV.RiskLevel = when {
        totalScore < MEDIUM_RISK_THRESHOLD -> ABCDEAnalyzerOpenCV.RiskLevel.LOW
        totalScore < HIGH_RISK_THRESHOLD -> ABCDEAnalyzerOpenCV.RiskLevel.MEDIUM
        else -> ABCDEAnalyzerOpenCV.RiskLevel.HIGH
    }

    /** Total ABCDE llevado a [0, 1] para combinarlo con la puntuación de la IA. */
    fun normalizedForCombination(totalScore: Float): Float =
        minOf(1f, totalScore / COMBINED_NORMALIZATION)
}
