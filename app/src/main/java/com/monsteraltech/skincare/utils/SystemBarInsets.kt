package com.monsteraltech.skincare.utils

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding

/*
 * Edge-to-edge con Views. Desde targetSdk 35 la ventana se dibuja bajo la barra de estado,
 * la de navegación y los recortes de pantalla, así que cada pantalla reserva ese espacio.
 *
 * Las funciones guardan el padding o el margen de XML y le suman los insets vigentes: los
 * cambios (teclado, rotación, multiventana) no acumulan espacio. Una vista solo admite un
 * listener de insets, así que cada vista se configura con una única llamada.
 */

private val SYSTEM_BARS = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
private val IME = WindowInsetsCompat.Type.ime()

/** Bordes de una vista que reciben insets. */
data class InsetEdges(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    companion object {
        val NONE = InsetEdges()
        val ALL = InsetEdges(left = true, top = true, right = true, bottom = true)
        val HORIZONTAL = InsetEdges(left = true, right = true)
        val TOP_AND_HORIZONTAL = InsetEdges(left = true, top = true, right = true)
    }
}

/**
 * Pantallas sin barra superior propia: el contenido queda dentro del área segura (barras,
 * recortes y teclado), como `safeDrawingPadding()` en Compose. Al aparecer el teclado la
 * raíz se encoge, de modo que un scroll mantiene visible el campo enfocado.
 */
fun Activity.fitContentToSafeDrawing() {
    findViewById<View>(android.R.id.content)
        .applySystemBarInsets(padding = InsetEdges.ALL, keyboard = true, consume = true)
}

/**
 * Suma los insets de las barras del sistema al padding y al margen de los bordes indicados.
 * Con [keyboard], el borde inferior del padding usa el teclado cuando es más alto que la barra
 * de navegación. Con [consume], los hijos ya no reciben esos insets.
 */
fun View.applySystemBarInsets(
    padding: InsetEdges = InsetEdges.NONE,
    margin: InsetEdges = InsetEdges.NONE,
    keyboard: Boolean = false,
    consume: Boolean = false,
) {
    val initialPadding = intArrayOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    val initialMargin = (layoutParams as? ViewGroup.MarginLayoutParams)
        ?.let { intArrayOf(it.leftMargin, it.topMargin, it.rightMargin, it.bottomMargin) }
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(SYSTEM_BARS)
        val bottom = if (keyboard) maxOf(bars.bottom, insets.getInsets(IME).bottom) else bars.bottom
        view.updatePadding(
            left = initialPadding[0] + if (padding.left) bars.left else 0,
            top = initialPadding[1] + if (padding.top) bars.top else 0,
            right = initialPadding[2] + if (padding.right) bars.right else 0,
            bottom = initialPadding[3] + if (padding.bottom) bottom else 0,
        )
        if (initialMargin != null && margin != InsetEdges.NONE) {
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = initialMargin[0] + if (margin.left) bars.left else 0
                topMargin = initialMargin[1] + if (margin.top) bars.top else 0
                rightMargin = initialMargin[2] + if (margin.right) bars.right else 0
                bottomMargin = initialMargin[3] + if (margin.bottom) bars.bottom else 0
            }
        }
        if (consume) WindowInsetsCompat.CONSUMED else insets
    }
    requestApplyInsetsWhenAttached()
}

/**
 * Barra superior cuyo fondo se extiende por detrás de la barra de estado. Crece en altura lo
 * mismo que el inset, así que su contenido conserva la altura de XML por debajo. La raíz de la
 * pantalla solo debe reservar los bordes laterales.
 */
fun View.extendIntoStatusBar() {
    val initialPaddingTop = paddingTop
    val initialHeight = layoutParams.height
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val top = insets.getInsets(SYSTEM_BARS).top
        view.updatePadding(top = initialPaddingTop + top)
        if (initialHeight > 0) view.updateLayoutParams { height = initialHeight + top }
        insets
    }
    requestApplyInsetsWhenAttached()
}

/**
 * Contenido con scroll que llega al borde inferior de la pantalla: se desplaza por detrás de
 * la barra de navegación y su último elemento termina por encima de ella. Con el teclado
 * visible, el margen inferior encoge la vista para que el campo enfocado no quede tapado.
 */
fun View.scrollAboveSystemBars() {
    (this as? ViewGroup)?.clipToPadding = false
    val initialPaddingBottom = paddingBottom
    val initialMarginBottom = (layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val keyboardVisible = insets.isVisible(IME)
        val navigationBar = insets.getInsets(SYSTEM_BARS).bottom
        view.updatePadding(bottom = initialPaddingBottom + if (keyboardVisible) 0 else navigationBar)
        if (initialMarginBottom != null) {
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = initialMarginBottom + if (keyboardVisible) insets.getInsets(IME).bottom else 0
            }
        }
        insets
    }
    requestApplyInsetsWhenAttached()
}

private fun View.requestApplyInsetsWhenAttached() {
    if (isAttachedToWindow) {
        ViewCompat.requestApplyInsets(this)
        return
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            view.removeOnAttachStateChangeListener(this)
            ViewCompat.requestApplyInsets(view)
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
    })
}
