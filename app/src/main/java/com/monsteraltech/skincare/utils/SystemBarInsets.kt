package com.monsteraltech.skincare.utils

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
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
private val NAVIGATION_BARS = WindowInsetsCompat.Type.navigationBars()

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
 *
 * [footer] es un pie opcional (p. ej. «Cargar más») anclado al borde inferior, con la lista
 * restringida a su parte superior. El inset va solo al elemento que toca el borde: el pie lo
 * lleva como margen mientras se ve y la lista lo suma a su padding cuando el pie está en GONE.
 *
 * Con [belowStatusBar], la vista empieza bajo la barra de estado (margen superior), para
 * pantallas sin barra superior propia: así el contenido no se desplaza por detrás de ella.
 */
fun View.scrollAboveSystemBars(footer: View? = null, belowStatusBar: Boolean = false) {
    (this as? ViewGroup)?.clipToPadding = false
    val initialPaddingBottom = paddingBottom
    val initialMargin = (layoutParams as? ViewGroup.MarginLayoutParams)
        ?.let { intArrayOf(it.topMargin, it.bottomMargin) }
    footer?.applySystemBarInsets(margin = InsetEdges(bottom = true))
    var lastInsets: WindowInsetsCompat? = null
    var reservedForFooter: Boolean? = null

    fun applyInsets(insets: WindowInsetsCompat) {
        val keyboardVisible = insets.isVisible(IME)
        val footerShown = footer != null && footer.visibility != View.GONE
        val navigationBar = if (keyboardVisible || footerShown) 0 else insets.getInsets(SYSTEM_BARS).bottom
        reservedForFooter = footerShown
        updatePadding(bottom = initialPaddingBottom + navigationBar)
        if (initialMargin != null) {
            updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = initialMargin[0] + if (belowStatusBar) insets.getInsets(SYSTEM_BARS).top else 0
                bottomMargin = initialMargin[1] + if (keyboardVisible) insets.getInsets(IME).bottom else 0
            }
        }
    }

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        lastInsets = insets
        applyInsets(insets)
        insets
    }
    if (footer != null) {
        // El pie aparece y desaparece con los datos, sin pasar por los insets. Al cambiar, la
        // lista cambia de tamaño: se recalcula fuera del pase de layout.
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if ((footer.visibility != View.GONE) != reservedForFooter) {
                post { lastInsets?.let(::applyInsets) }
            }
        }
    }
    requestApplyInsetsWhenAttached()
}

/**
 * Contenedor que ocupa la pantalla entera por detrás de una barra anclada al borde inferior
 * ([bar], como la navegación de MainActivity). Reserva los bordes laterales y pasa a sus hijos
 * como inset inferior todo lo que tapa la barra: su alto, su margen y la barra de navegación del
 * sistema. El contenido con [scrollAboveSystemBars] se desplaza por detrás de la barra y termina
 * por encima de ella; en Compose llega como `WindowInsets.navigationBars`.
 *
 * La barra debe ser hermana del contenedor, y ambos deben llegar al borde inferior del padre.
 */
fun View.reserveBottomBar(bar: View) {
    val initialPaddingLeft = paddingLeft
    val initialPaddingRight = paddingRight
    var barCoverage = 0
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(SYSTEM_BARS)
        view.updatePadding(left = initialPaddingLeft + bars.left, right = initialPaddingRight + bars.right)
        val navigationBars = insets.getInsets(NAVIGATION_BARS)
        WindowInsetsCompat.Builder(insets)
            .setInsets(
                NAVIGATION_BARS,
                Insets.of(
                    navigationBars.left,
                    navigationBars.top,
                    navigationBars.right,
                    maxOf(navigationBars.bottom, barCoverage),
                ),
            )
            .build()
    }
    // El alto de la barra solo se conoce tras medirla y su margen depende de los insets: cuando
    // cambia lo que tapa, se vuelven a repartir los insets.
    bar.addOnLayoutChangeListener { barView, _, _, _, _, _, _, _, _ ->
        val coverage = barView.height + ((barView.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
        if (coverage != barCoverage) {
            barCoverage = coverage
            post { ViewCompat.requestApplyInsets(this) }
        }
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
