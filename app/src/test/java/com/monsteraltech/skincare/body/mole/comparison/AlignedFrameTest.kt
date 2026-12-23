package com.monsteraltech.skincare.body.mole.comparison

import androidx.compose.ui.geometry.Offset
import com.monsteraltech.skincare.body.mole.domain.model.LesionAlignment
import org.junit.Assert.assertEquals
import org.junit.Test

class AlignedFrameTest {
    /** El lunar pasa de (300, 400) a (450, 600), al doble de tamaño y girado un cuarto de vuelta. */
    private val alignment = LesionAlignment(
        baselineCenterX = 0.5, baselineCenterY = 0.5, currentCenterX = 0.5, currentCenterY = 0.5,
        scale = 2.0, clockwiseDegrees = 90.0, currentAreaFraction = 0.05
    )

    private fun assertAt(x: Double, y: Double, at: Offset) {
        assertEquals(x, at.x.toDouble(), 0.001); assertEquals(y, at.y.toDouble(), 0.001)
    }

    @Test fun `el lunar queda en el mismo sitio en las dos fotos`() {
        val frame = AlignedFrame.of(alignment, 600, 800, 900, 1200)
        assertAt(0.5, 0.5, frame.after.map(Offset(450f, 600f)))
        assertAt(0.5, 0.5, frame.before.map(Offset(300f, 400f)))
    }

    @Test fun `la foto anterior se gira en el sentido del reloj y se iguala en tamano`() {
        val frame = AlignedFrame.of(alignment, 600, 800, 900, 1200)
        // 10 px a la derecha antes son 30 hacia abajo ahora: el doble de lunar en una foto 1,5 veces mayor.
        assertEquals(0f, (frame.before.map(Offset(310f, 400f)) - frame.after.map(Offset(450f, 630f))).getDistance(), 0.001f)
    }

    @Test fun `el encuadre no se sale de la foto aunque el lunar este en una esquina`() {
        val frame = AlignedFrame.of(alignment.copy(currentCenterX = 0.05, currentCenterY = 0.95), 600, 800, 900, 1200)
        val corner = frame.after.map(Offset(0f, 1200f))
        assertAt(0.0, 1.0, corner)
        // Aun descentrado, el lunar de las dos fotos coincide.
        assertEquals(0f, (frame.before.map(Offset(300f, 400f)) - frame.after.map(Offset(45f, 1140f))).getDistance(), 0.001f)
    }

    @Test fun `un lunar muy grande se ve entero`() {
        val frame = AlignedFrame.of(alignment.copy(currentAreaFraction = 0.45), 600, 800, 900, 1200)
        assertAt(0.0, 0.125, frame.after.map(Offset(0f, 262.5f)))
        assertAt(1.0, 1.0, frame.after.map(Offset(900f, 1050f)))
    }
}
