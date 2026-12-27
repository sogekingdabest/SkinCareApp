package com.monsteraltech.skincare.camera

import android.content.res.Configuration
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.camera.guidance.CaptureGuidanceConfig
import kotlin.math.hypot
import kotlin.math.min
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** La cámara con el mensaje más largo, en móviles y tabletas y con varios tamaños de letra. */
@RunWith(AndroidJUnit4::class)
class CameraControlsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val radiusFraction = CaptureGuidanceConfig().guideCircleRadiusFraction
    private val controls = mapOf(
        "indicadores" to R.id.quality_indicators_container,
        "estado" to R.id.capture_status_indicator,
        "foto anterior" to R.id.previous_photo_toggle,
        "mensaje" to R.id.guidance_message,
        "zoom" to R.id.zoom_controls_view,
        "capturar" to R.id.capture_button,
    )

    @Test fun controlsNeverCoverEachOther() = forEachCamera { case, root ->
        val shown = controls.mapValues { (_, id) -> root.findViewById<View>(id) }.filterValues { it.isVisible }.toList()
        shown.forEachIndexed { index, (name, view) ->
            assertTrue("$case: $name se sale", root.bounds().contains(view.bounds()))
            shown.drop(index + 1).forEach { (other, otherView) ->
                assertFalse("$case: $name y $other", Rect.intersects(view.bounds(), otherView.bounds()))
            }
        }
    }

    @Test fun theMoleStaysVisible() = forEachCamera { case, root ->
        val radius = min(root.width, root.height) * radiusFraction
        controls.forEach { (name, id) ->
            // La barra de zoom puede rozar el borde de abajo del círculo en un móvil bajo en horizontal.
            val free = if (id == R.id.zoom_controls_view) radius / 2 else radius
            val distance = root.findViewById<View>(id).bounds().distanceTo(root.width / 2f, root.height / 2f)
            assertTrue("$case: $name a $distance del centro, círculo de $radius", distance >= free)
        }
    }

    private fun forEachCamera(check: (String, ConstraintLayout) -> Unit) = instrumentation.runOnMainSync {
        val phonesAndTablets = listOf(360 to 800, 411 to 923, 600 to 960, 800 to 1280)
        for ((short, long) in phonesAndTablets) for (scale in listOf(1f, 1.3f, 2f)) for (previous in listOf(true, false)) {
            check("${short}x$long, letra $scale, anterior $previous", camera(short, long, scale, previous))
            check("${long}x$short, letra $scale, anterior $previous", camera(long, short, scale, previous))
        }
    }

    private fun camera(widthDp: Int, heightDp: Int, scale: Float, previousPhoto: Boolean): ConstraintLayout {
        val configuration = Configuration().apply {
            screenWidthDp = widthDp
            screenHeightDp = heightDp
            fontScale = scale
        }
        val context = instrumentation.targetContext.createConfigurationContext(configuration)
        val root = LayoutInflater.from(ContextThemeWrapper(context, R.style.Theme_SkinCare_TFM))
            .inflate(R.layout.activity_camera, null) as ConstraintLayout
        root.findViewById<TextView>(R.id.lighting_indicator_text).setText(R.string.quality_light_bad)
        root.findViewById<TextView>(R.id.mole_detection_indicator_text).setText(R.string.quality_mole_bad)
        root.findViewById<TextView>(R.id.guidance_message).setText(R.string.guidance_blurry)
        root.findViewById<View>(R.id.previous_photo_toggle).isVisible = previousPhoto
        root.arrangeCameraControls(radiusFraction)

        fun px(dp: Int) = (dp * context.resources.displayMetrics.density).toInt()
        val bars = if (widthDp < heightDp) Insets.of(0, px(32), 0, px(24)) else Insets.of(px(52), px(52), 0, px(24))
        ViewCompat.dispatchApplyWindowInsets(
            root,
            WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), bars).build(),
        )
        root.measure(
            View.MeasureSpec.makeMeasureSpec(px(widthDp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px(heightDp), View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        return root
    }

    private fun View.bounds() = Rect(left, top, right, bottom)

    private fun Rect.distanceTo(x: Float, y: Float) =
        hypot(x - x.coerceIn(left.toFloat(), right.toFloat()), y - y.coerceIn(top.toFloat(), bottom.toFloat()))
}
