package com.monsteraltech.skincare.camera

import android.content.res.Configuration
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.utils.InsetEdges
import com.monsteraltech.skincare.utils.applySystemBarInsets

/** Ancho mínimo a cada lado del círculo para que los textos quepan ahí. */
private const val SIDE_ROOM_DP = 170f

/** Ancho mínimo de la barra de zoom a la derecha del círculo: el de un móvil estrecho en vertical. */
private const val ZOOM_MIN_WIDTH_DP = 360f

/**
 * Reparte los controles de la cámara alrededor del círculo de la guía, que es donde se ve el lunar.
 * El layout los pone encima y debajo; si a los lados hay sitio, como con el móvil en horizontal, los
 * textos pasan a su izquierda y los controles a su derecha.
 *
 * La vista previa ocupa toda la pantalla: aquí se separa cada control de las barras del sistema.
 */
internal fun ConstraintLayout.arrangeCameraControls(circleRadiusFraction: Float) {
    val beside = resources.configuration.roomBesideCircle(circleRadiusFraction) >= SIDE_ROOM_DP
    if (beside) placeBesideCircle(circleRadiusFraction)
    fun inset(id: Int, edges: InsetEdges) = findViewById<View>(id).applySystemBarInsets(margin = edges)
    inset(R.id.quality_indicators_container, InsetEdges(left = true, top = true))
    inset(R.id.previous_photo_toggle, InsetEdges(top = true, right = true))
    // Lo que se apoya en otro control ya queda separado por él.
    inset(R.id.capture_status_indicator, InsetEdges(top = !beside))
    inset(R.id.guidance_message, InsetEdges(left = true, right = !beside))
    inset(R.id.zoom_controls_view, InsetEdges(left = !beside, right = true, bottom = beside))
    inset(R.id.capture_button, InsetEdges(right = beside, bottom = !beside))
}

/** El radio se toma del alto, que en horizontal es el lado corto; en vertical el sitio está encima y debajo. */
private fun Configuration.roomBesideCircle(radiusFraction: Float): Float = screenWidthDp / 2f - screenHeightDp * radiusFraction

private fun ConstraintLayout.placeBesideCircle(radiusFraction: Float) {
    val gap = resources.getDimensionPixelSize(R.dimen.spacing_medium)
    val root = ConstraintSet.PARENT_ID
    ConstraintSet().apply {
        clone(this@placeBesideCircle)
        constrainDefaultHeight(R.id.guide_circle, ConstraintSet.MATCH_CONSTRAINT_PERCENT)
        constrainPercentHeight(R.id.guide_circle, 2 * radiusFraction)

        connect(R.id.guidance_message, ConstraintSet.TOP, R.id.quality_indicators_container, ConstraintSet.BOTTOM, gap / 2)
        connect(R.id.guidance_message, ConstraintSet.END, R.id.guide_circle, ConstraintSet.START, gap)
        clear(R.id.capture_status_indicator, ConstraintSet.END)
        connect(R.id.capture_status_indicator, ConstraintSet.START, R.id.quality_indicators_container, ConstraintSet.END, gap)
        connect(R.id.capture_status_indicator, ConstraintSet.TOP, R.id.quality_indicators_container, ConstraintSet.TOP)
        connect(R.id.capture_status_indicator, ConstraintSet.BOTTOM, R.id.quality_indicators_container, ConstraintSet.BOTTOM)

        clear(R.id.capture_button, ConstraintSet.START)
        connect(R.id.capture_button, ConstraintSet.END, root, ConstraintSet.END, gap)
        connect(R.id.capture_button, ConstraintSet.TOP, R.id.previous_photo_toggle, ConstraintSet.BOTTOM)
        connect(R.id.capture_button, ConstraintSet.BOTTOM, R.id.zoom_controls_view, ConstraintSet.TOP, 0)
        // Si no cabe a la derecha del círculo, se extiende hacia él por debajo y no tapa el centro.
        connect(R.id.zoom_controls_view, ConstraintSet.START, R.id.guide_circle, ConstraintSet.END, gap)
        constrainMinWidth(R.id.zoom_controls_view, (ZOOM_MIN_WIDTH_DP * resources.displayMetrics.density).toInt())
        setHorizontalBias(R.id.zoom_controls_view, 1f)
        connect(R.id.zoom_controls_view, ConstraintSet.BOTTOM, root, ConstraintSet.BOTTOM, gap / 2)
    }.applyTo(this)
}
