package com.monsteraltech.skincare.analysis.comparison

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.analysis.AbcdeScoring
import com.monsteraltech.skincare.utils.OpenCvLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LesionRegistrationTest {
    private val engine = OpenCvLesionPairRegistrationEngine(Dispatchers.Default, OpenCvLibrary())

    /** El mismo lunar, algo alargado, con otro centro, otro tamaño y otro giro. */
    private fun photo(height: Int, x: Float, y: Float, zoom: Float, clockwise: Float): Bitmap =
        Bitmap.createBitmap(600, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(96, 58, 40) }
            Canvas(bitmap).run {
                drawColor(Color.rgb(205, 160, 135))
                translate(x, y); rotate(clockwise); scale(zoom, zoom)
                drawOval(-104f, -66f, 104f, 66f, paint)
            }
        }

    /** Con el móvil girado, el mismo lunar no puede pasar por uno que ha cambiado de forma. */
    @Test fun aTurnedPhoneIsNotAChangeOfShape() = runBlocking {
        // Las fotos del móvil no son cuadradas: el ángulo tiene que salir igual en las dos.
        for (height in listOf(600, 800)) for ((before, after) in listOf(10f to 40f, 25f to -20f, -30f to 5f, 0f to 85f)) {
            val result = engine.register(photo(height, 300f, height / 2f, 1f, before), photo(height, 330f, height / 2f - 20, 1.2f, after))
            val pair = result as LesionPairRegistrationResult.Registered
            val turn = "de $before a $after en 600x$height"
            assertEquals(turn, (after - before).toDouble(), pair.alignment.clockwiseDegrees, 2.0)
            assertTrue("$turn: IoU ${pair.metrics.alignedMaskIou}", pair.metrics.alignedMaskIou > 0.95)
            assertFalse(turn, AbcdeScoring.shapeChangeAboveNoise(pair.changes))
            assertEquals(turn, 1.2, pair.alignment.scale, 0.03)
            assertEquals(turn, 330 / 600.0, pair.alignment.currentCenterX, 0.01)
            assertEquals(turn, (height / 2 - 20.0) / height, pair.alignment.currentCenterY, 0.01)
        }
    }
}
