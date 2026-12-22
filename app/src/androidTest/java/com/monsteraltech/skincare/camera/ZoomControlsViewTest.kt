package com.monsteraltech.skincare.camera

import android.content.res.Configuration
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.monsteraltech.skincare.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoomControlsViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val controls = mapOf(
        "slider" to R.id.zoom_seekbar,
        "out" to R.id.zoom_out_button,
        "in" to R.id.zoom_in_button,
        "reset" to R.id.zoom_reset_button,
        "optimal" to R.id.zoom_optimal_button,
    )

    @Test fun onlyDisabledControlsAreDimmed() = instrumentation.runOnMainSync {
        val view = ZoomControlsView(ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_SkinCare_TFM))

        // La misma vista pasa por todos los casos: un control atenuado tiene que recuperarse.
        view.assertDisabled(level = 1f, max = 1f, expected = controls.keys)
        view.assertDisabled(level = 3f, max = 5f, expected = emptySet())
        view.assertDisabled(level = 1f, max = 5f, expected = setOf("out"))
        view.assertDisabled(level = 5f, max = 5f, expected = setOf("in"))
    }

    @Test fun levelTextIsReadableOnTheDarkBarInBothThemes() = instrumentation.runOnMainSync {
        listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES).forEach { night ->
            val configuration = Configuration().apply { uiMode = night }
            val context = instrumentation.targetContext.createConfigurationContext(configuration)
            val view = ZoomControlsView(ContextThemeWrapper(context, R.style.Theme_SkinCare_TFM))
            val text = view.findViewById<TextView>(R.id.zoom_level_text)
            val contrast = ColorUtils.calculateContrast(text.currentTextColor, Color.BLACK)
            assertTrue("night=$night contrast=$contrast", contrast >= 4.5)
        }
    }

    private fun ZoomControlsView.assertDisabled(level: Float, max: Float, expected: Set<String>) {
        updateZoomInfo(
            DigitalZoomController.ZoomInfo(
                currentLevel = level,
                minLevel = 1f,
                maxLevel = max,
                isStabilizationActive = false,
                isOptimalForSmallMoles = false,
            )
        )
        val views = controls.mapValues { (_, id) -> findViewById<View>(id) }
        val case = "level=$level max=$max"
        assertEquals("$case disabled", expected, views.filterValues { !it.isEnabled }.keys)
        assertEquals("$case dimmed", expected, views.filterValues { it.alpha < 1f }.keys)
        assertTrue("$case still visible", views.values.all { it.alpha > 0f })
    }
}
