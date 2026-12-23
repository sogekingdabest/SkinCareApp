package com.monsteraltech.skincare.body.mole.comparison

import androidx.compose.ui.graphics.Matrix
import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Encuadre cuadrado alrededor del lunar, el mismo para las dos fotos. Cada matriz lleva los píxeles de
 * su foto al cuadrado de lado 1 en el que se dibuja.
 */
internal class AlignedFrame private constructor(val before: Matrix, val after: Matrix) {
    companion object {
        /** Lado del encuadre en diámetros del lunar: deja ver piel alrededor. */
        private const val DIAMETERS = 2.2

        /** Un lunar muy pequeño no se amplía más: solo se verían los píxeles. */
        private const val MIN_SIDE = 0.3

        fun of(alignment: LesionAlignment, beforeWidth: Int, beforeHeight: Int, afterWidth: Int, afterHeight: Int): AlignedFrame {
            val afterArea = afterWidth.toDouble() * afterHeight
            val shortSide = minOf(afterWidth, afterHeight).toDouble()
            val diameter = 2 * sqrt(alignment.currentAreaFraction * afterArea / PI)
            val side = (diameter * DIAMETERS).coerceIn(shortSide * MIN_SIDE, shortSide)
            val centerX = alignment.currentCenterX * afterWidth
            val centerY = alignment.currentCenterY * afterHeight
            // Sin salirse de la foto nueva, aunque el lunar quede algo descentrado.
            val left = (centerX - side / 2).coerceIn(0.0, afterWidth - side)
            val top = (centerY - side / 2).coerceIn(0.0, afterHeight - side)
            val after = Matrix().apply {
                scale((1 / side).toFloat(), (1 / side).toFloat())
                translate(-left.toFloat(), -top.toFloat())
            }
            // La escala se midió sobre la fracción de foto que ocupa el lunar: aquí se pasa a píxeles.
            val scale = (alignment.scale * sqrt(afterArea / (beforeWidth.toDouble() * beforeHeight))).toFloat()
            val before = Matrix(after.values.copyOf()).apply {
                translate(centerX.toFloat(), centerY.toFloat())
                rotateZ(alignment.clockwiseDegrees.toFloat())
                scale(scale, scale)
                translate((-alignment.baselineCenterX * beforeWidth).toFloat(), (-alignment.baselineCenterY * beforeHeight).toFloat())
            }
            return AlignedFrame(before, after)
        }
    }
}
