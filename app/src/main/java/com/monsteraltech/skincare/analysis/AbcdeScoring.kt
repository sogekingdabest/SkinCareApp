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
 *
 * E no entra en el total ni en su banda de riesgo: pesa en un único punto, el
 * ajuste ×1,3 de la puntuación combinada cuando E = 3 (ver MelanomaAIDetector).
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

    private const val MEDIUM_RISK_THRESHOLD = 4.75f
    private const val HIGH_RISK_THRESHOLD = 6.8f

    /** Máximo de 1,3A + 0,1B + 0,5C + 0,5D con todos los criterios medidos. */
    const val BASE_MAX =
        ASYMMETRY_MAX * ASYMMETRY_WEIGHT + BORDER_MAX * BORDER_WEIGHT +
            COLOR_MAX * COLOR_WEIGHT + DIAMETER_MAX * DIAMETER_WEIGHT

    /**
     * Divisor histórico (11,9) de la puntuación combinada: máximo base más el
     * máximo de E como si E se sumara. E ya no entra en el total (máximo 8,9);
     * se conserva el valor para no mover las bandas de riesgo combinadas, que
     * siempre se calcularon sin evolución.
     */
    const val COMBINED_NORMALIZATION = BASE_MAX + EVOLUTION_MAX

    /**
     * Total A–D, siempre en la escala 0–8,9.
     *
     * @param diameter puntuación D o null si el diámetro no se ha medido.
     */
    fun totalScore(
        asymmetry: Float,
        border: Float,
        color: Float,
        diameter: Float?
    ): Float {
        var measured = asymmetry * ASYMMETRY_WEIGHT + border * BORDER_WEIGHT + color * COLOR_WEIGHT
        var measuredMax = ASYMMETRY_MAX * ASYMMETRY_WEIGHT + BORDER_MAX * BORDER_WEIGHT +
            COLOR_MAX * COLOR_WEIGHT
        if (diameter != null) {
            measured += diameter * DIAMETER_WEIGHT
            measuredMax += DIAMETER_MAX * DIAMETER_WEIGHT
        }
        return measured * (BASE_MAX / measuredMax)
    }

    /**
     * Margen de ruido de la forma (1 − IoU tras el registro). Dos fotos del
     * mismo lunar sin cambios no solapan del todo por la segmentación; hasta
     * IoU 0,70 se trata como la misma forma.
     */
    const val SHAPE_NOISE_FLOOR = 0.30

    /** Margen de ruido del color (1 − correlación H-S), por luz y balance de blancos. */
    const val COLOR_NOISE_FLOOR = 0.30

    /** Cambio de forma claro: IoU ≤ 0,50 tras alinear. */
    const val SHAPE_STRONG_CHANGE = 0.50

    /** Cambio de color claro: correlación H-S ≤ 0,40. */
    const val COLOR_STRONG_CHANGE = 0.60

    fun shapeChangeAboveNoise(changes: LesionChangeMeasurements) = changes.shapeChange > SHAPE_NOISE_FLOOR

    fun colorChangeAboveNoise(changes: LesionChangeMeasurements) = changes.colorChange > COLOR_NOISE_FLOOR

    /**
     * Puntuación E (0–3) de los cambios medidos sobre una pareja registrada.
     *
     * Solo puntúa lo que supera un margen de ruido, separado de la compuerta de
     * fiabilidad del registro (IoU ≥ 0,35, que por sí sola admitiría hasta 0,65
     * de "cambio" de forma):
     * - 0: ni forma ni color superan su margen;
     * - 1: solo uno de los dos lo supera;
     * - 2: los dos lo superan;
     * - 3: los dos superan además su corte de cambio claro.
     *
     * Un solo canal nunca pasa de E = 1, porque el de forma es el que se mezcla
     * con un registro dudoso. El tamaño no se compara (sin referencia de escala).
     * Los márgenes y cortes son heurísticos y están pendientes de calibrar con
     * pares reales sin cambios.
     */
    fun evolutionScore(changes: LesionChangeMeasurements): Float {
        val shape = shapeChangeAboveNoise(changes)
        val color = colorChangeAboveNoise(changes)
        return when {
            shape && color && changes.shapeChange >= SHAPE_STRONG_CHANGE &&
                changes.colorChange >= COLOR_STRONG_CHANGE -> EVOLUTION_MAX
            shape && color -> 2f
            shape || color -> 1f
            else -> 0f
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
