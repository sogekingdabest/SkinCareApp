package com.monsteraltech.skincare.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/** Lunar dibujado, centrado y con luz y nitidez suficientes para el ABCDE y la comparación. [side] no cambia la escena. */
internal fun syntheticLesion(side: Int = 600): Bitmap {
    val photo = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    Canvas(photo).run {
        scale(side / 600f, side / 600f)
        drawColor(Color.rgb(205, 160, 135))
        paint.color = Color.rgb(96, 58, 40)
        drawOval(220f, 235f, 380f, 365f, paint)
        // Textura del lunar: sin ella la imagen se considera borrosa.
        paint.color = Color.rgb(60, 34, 24)
        for (x in 250..350 step 10) for (y in 265..335 step 10) drawCircle(x.toFloat(), y.toFloat(), 2f, paint)
    }
    return photo
}
