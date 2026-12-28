package com.monsteraltech.skincare.body.placement

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyFigure
import com.monsteraltech.skincare.body.map.BodyMapColors
import com.monsteraltech.skincare.body.map.FigurePlacement
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.drawBody
import com.monsteraltech.skincare.body.map.drawTopFade
import com.monsteraltech.skincare.body.map.figureName
import com.monsteraltech.skincare.body.presentation.regionName

/** Más cerca que en el mapa: aquí hace falta puntería. */
private const val MAX_SCALE = 2.6f

/**
 * Cuerpo donde se marca el punto: un toque lo pone y, tocando la marca, se arrastra. Con la zona
 * conocida solo vale esa zona. TalkBack y el teclado lo mueven paso a paso.
 */
@Composable
internal fun PlacementFigure(
    state: BodyPlacementViewModel.UiState, mole: BodyPlacementViewModel.Mole,
    onMark: (BodyPoint, BodyRegionId) -> Unit, modifier: Modifier = Modifier,
) {
    val colors = LocalBodyMapColors.current
    val side = state.side
    val region = mole.region.takeIf { it != BodyRegionId.UNKNOWN }
    val zone = BodyFigure.zone(region, side)
    val view = zone?.view ?: BodyFigure.bounds.inflate(8f)
    val draft = state.draft?.takeIf { it.side == side }
    val marked = draft?.let(BodyFigure::offsetOf)

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val placement = remember(view, constraints, density) {
            val area = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            FigurePlacement.fit(view, area.deflate(with(density) { 8.dp.toPx() }), MAX_SCALE * density.density)
        }

        /** Marca [point], en unidades de la silueta, o el punto permitido más cercano a [slop]. */
        fun mark(point: Offset, slop: Float) {
            val inside = BodyFigure.nearest(point, slop, region, side) ?: return
            val where = region ?: BodyFigure.zoneAt(inside, 0f, side) ?: return
            onMark(BodyFigure.pointAt(inside, side), where)
        }
        fun markCenter(): Boolean {
            mark((zone ?: BodyFigure.zone(BodyRegionId.TORSO, side)!!).center, 0f)
            return true
        }
        /** Un paso de [x] e [y] veces la decimosexta parte de lo que se ve. */
        fun move(x: Int, y: Int): Boolean {
            val step = maxOf(view.width, view.height) / 16
            mark((marked ?: return markCenter()) + Offset(x * step, y * step), step * 0.6f)
            return true
        }

        val markTouch by rememberUpdatedState { at: Offset, slop: Float -> mark(placement.toFigure(at), slop / placement.scale) }
        val markerAt by rememberUpdatedState(marked?.let(placement::toScreen))
        val description = stringResource(figureName(side)) + (region?.let { ". " + stringResource(regionName(it, side)) } ?: "")
        val position = if (draft != null && state.region != null) placeName(state.region, draft)
        else stringResource(R.string.place_not_marked)
        val center = stringResource(R.string.place_center)
        val steps = listOf(
            stringResource(R.string.place_up) to (0 to -1), stringResource(R.string.place_down) to (0 to 1),
            stringResource(R.string.place_left) to (-1 to 0), stringResource(R.string.place_right) to (1 to 0),
        )
        var focused by remember { mutableStateOf(false) }
        Canvas(
            Modifier
                .fillMaxSize()
                .then(if (focused) Modifier.border(2.dp, colors.ink, RoundedCornerShape(16.dp)) else Modifier)
                .clipToBounds()
                .semantics {
                    contentDescription = description
                    stateDescription = position
                    // Con TalkBack un doble toque caería siempre en el centro del dibujo.
                    onClick(center) { markCenter() }
                    if (marked != null) customActions = steps.map { (label, step) ->
                        CustomAccessibilityAction(label) { move(step.first, step.second) }
                    }
                }
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> move(0, -1)
                        Key.DirectionDown -> move(0, 1)
                        Key.DirectionLeft -> move(-1, 0)
                        Key.DirectionRight -> move(1, 0)
                        // Con la marca ya puesta la devolvería al centro, y se perdería el ajuste.
                        Key.Enter, Key.Spacebar -> marked == null && markCenter()
                        else -> false
                    }
                }
                .focusable()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val grab = markerAt?.minus(down.position)?.takeIf { it.getDistance() < 28.dp.toPx() }
                        if (grab == null) {
                            // Hasta que se levanta el dedo puede ser un desplazamiento de la pantalla.
                            waitForUpOrCancellation()?.let { it.consume(); markTouch(it.position, 16.dp.toPx()) }
                        } else {
                            down.consume()
                            drag(down.id) { it.consume(); markTouch(it.position + grab, 64.dp.toPx()) }
                        }
                    }
                },
        ) {
            withTransform({
                translate(placement.left, placement.top)
                scale(placement.scale, placement.scale, Offset.Zero)
            }) { drawBody(side, region, if (region == null) 0f else 1f, colors) }
            drawTopFade(placement, colors)
            for (other in mole.others) if (other.side == side) {
                val at = placement.toScreen(BodyFigure.offsetOf(other))
                drawCircle(colors.moonDark, 6.dp.toPx(), at)
                drawCircle(colors.moon, 6.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
            }
            marked?.let { drawMarker(placement.toScreen(it), colors) }
        }
    }
}

/**
 * Diana con el centro libre, para ver qué punto señala. Dos tonos: se distingue sobre cualquier
 * fondo. Sin ámbar, que es solo de lo que toca revisar.
 */
private fun DrawScope.drawMarker(at: Offset, colors: BodyMapColors) {
    fun ring(radius: Float, width: Float, color: Color) = drawCircle(color, radius.dp.toPx(), at, style = Stroke(width.dp.toPx()))
    ring(14f, 7f, colors.moonDark)
    ring(14f, 4f, colors.moon)
    drawCircle(colors.moonDark, 4.dp.toPx(), at)
    drawCircle(colors.moon, 2.5.dp.toPx(), at)
}

/** «Torso, parte alta, lado derecho»: el sitio con palabras, para quien no ve el dibujo. */
@Composable
internal fun placeName(region: BodyRegionId, point: BodyPoint): String {
    val zone = BodyFigure.zone(region, point.side)
    val name = stringResource(regionName(region, point.side))
    if (zone == null) return name
    val area = remember(zone) { zone.path.getBounds() }
    val at = BodyFigure.offsetOf(point)
    val height = stringResource(when ((at.y - area.top) / area.height) {
        in Float.NEGATIVE_INFINITY..0.33f -> R.string.place_high
        in 0.33f..0.67f -> R.string.place_middle
        else -> R.string.place_low
    })
    // Los brazos y las piernas son estrechos y van inclinados: decir de qué lado confundiría.
    if (region != BodyRegionId.HEAD && region != BodyRegionId.TORSO) return stringResource(R.string.place_name, name, height)
    val across = (at.x - area.left) / area.width
    // De frente, la izquierda del dibujo es la derecha de la persona.
    val towardsRight = if (point.side == BodySide.BACK) across - 0.5f else 0.5f - across
    val width = stringResource(when {
        towardsRight > 0.12f -> R.string.place_right_side
        towardsRight < -0.12f -> R.string.place_left_side
        else -> R.string.place_center_line
    })
    return stringResource(R.string.place_name_wide, name, height, width)
}
