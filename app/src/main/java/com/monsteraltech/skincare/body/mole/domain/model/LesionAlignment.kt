package com.monsteraltech.skincare.body.mole.domain.model

/**
 * Cómo llevar la foto anterior encima de la nueva para que el lunar coincida.
 *
 * Los centros son fracciones del ancho y del alto de cada foto. [scale] iguala el tamaño del lunar en
 * las dos: superpuestas así, la pareja sirve para ver forma y color, nunca para saber si ha crecido.
 */
data class LesionAlignment(
    val baselineCenterX: Double,
    val baselineCenterY: Double,
    val currentCenterX: Double,
    val currentCenterY: Double,
    val scale: Double,
    /** Giro que se aplica a la foto anterior, en el sentido de las agujas del reloj. */
    val clockwiseDegrees: Double,
    /** Parte de la foto nueva que ocupa el lunar, de 0 a 1. */
    val currentAreaFraction: Double
)
