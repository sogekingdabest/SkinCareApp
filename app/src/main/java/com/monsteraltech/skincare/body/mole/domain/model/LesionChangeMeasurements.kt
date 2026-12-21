package com.monsteraltech.skincare.body.mole.domain.model

/**
 * Cambios visuales medidos entre dos capturas ya registradas del mismo lunar.
 *
 * Son diferencias técnicas entre dos fotografías, no un diagnóstico. El tamaño
 * no se mide: el registro iguala la escala de la base con la de la captura
 * actual porque, sin una referencia física en la escena, el crecimiento de la
 * lesión no se distingue de un cambio de distancia de la cámara.
 */
data class LesionChangeMeasurements(
    val algorithmVersion: String,
    /** 1 − IoU de las máscaras tras el registro de similitud; 0 = misma forma. */
    val shapeChange: Double,
    /** 1 − correlación de los histogramas tono-saturación de cada lesión; 0 = mismo color. */
    val colorChange: Double
) {
    init {
        require(shapeChange.isFinite() && shapeChange in 0.0..1.0) { "Cambio de forma no válido" }
        require(colorChange.isFinite() && colorChange in 0.0..1.0) { "Cambio de color no válido" }
    }
}
