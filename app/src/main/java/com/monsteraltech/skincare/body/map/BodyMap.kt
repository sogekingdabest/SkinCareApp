package com.monsteraltech.skincare.body.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.presentation.BodyRegions
import kotlin.math.max
import kotlin.math.min

private val LABEL_WIDTH = 104.dp
private val EDGE = 16.dp

/** Alto de una etiqueta con el nombre en dos líneas; por debajo de esta separación se pisarían. */
private val LABEL_ROOM = 78.dp

/** Por encima de este tamaño de letra las etiquetas no caben junto al cuerpo y pasan a lista. */
internal const val MAX_LABEL_FONT_SCALE = 1.3f

/** Encaje de la silueta en la pantalla: `punto = origen + unidades * escala`, en píxeles. */
internal data class FigurePlacement(val scale: Float, val left: Float, val top: Float) {
    fun toScreen(point: Offset) = Offset(left + point.x * scale, top + point.y * scale)
    fun toFigure(point: Offset) = Offset((point.x - left) / scale, (point.y - top) / scale)

    companion object {
        /** Centra [target], en unidades de la silueta, dentro de [area]. */
        fun fit(target: Rect, area: Rect, maxScale: Float): FigurePlacement {
            val scale = min(min(area.width / target.width, area.height / target.height), maxScale).coerceAtLeast(0.01f)
            return FigurePlacement(scale, area.center.x - target.center.x * scale, area.center.y - target.center.y * scale)
        }
    }
}

/** Colocación del cuerpo entero con sus seis etiquetas a los lados, o null si no caben. */
private fun labeledPlacement(width: Float, height: Float, density: Float, fontScale: Float): FigurePlacement? {
    if (fontScale >= MAX_LABEL_FONT_SCALE) return null
    val labels = (EDGE + LABEL_WIDTH + 8.dp).value * density
    // A la altura de las etiquetas de los brazos el cuerpo ocupa 100 unidades a cada lado del eje.
    val scale = min((height - 12 * density) / BodyFigure.bounds.height, (width / 2 - labels) / 100f)
        .coerceAtMost(MAX_OVERVIEW_SCALE * density)
    if (scale * (ARM_LINE - HEAD_LINE) < LABEL_ROOM.value * density) return null
    return FigurePlacement.fit(BodyFigure.bounds, Rect(0f, 0f, width, height), scale)
}

private const val HEAD_LINE = 47f
private const val ARM_LINE = 263f
private const val LEG_LINE = 563f
private const val MAX_OVERVIEW_SCALE = 0.95f
private const val MAX_ZONE_SCALE = 1.7f

private class LabelSpec(val region: BodyRegionId, val leftSide: Boolean, val line: Float, val target: Offset)

/** En el orden en que los lee TalkBack; [LabelSpec.target] es el borde del cuerpo al que apunta la guía. */
private val LABELS = listOf(
    LabelSpec(BodyRegionId.HEAD, true, HEAD_LINE, Offset(116f, HEAD_LINE + 30)),
    LabelSpec(BodyRegionId.TORSO, false, HEAD_LINE, Offset(196f, 168f)),
    LabelSpec(BodyRegionId.RIGHT_ARM, true, ARM_LINE, Offset(50f, ARM_LINE)),
    LabelSpec(BodyRegionId.LEFT_ARM, false, ARM_LINE, Offset(250f, ARM_LINE)),
    LabelSpec(BodyRegionId.RIGHT_LEG, true, LEG_LINE, Offset(96f, LEG_LINE)),
    LabelSpec(BodyRegionId.LEFT_LEG, false, LEG_LINE, Offset(204f, LEG_LINE)),
)

/**
 * Cuerpo de frente con la luna de cada zona. Con [labels], cada zona tiene además su botón con
 * nombre y recuento, que es la vía principal para TalkBack; tocar el dibujo es un atajo.
 *
 * @param bottomInset lo que tapa el panel inferior: el cuerpo se encuadra por encima.
 */
@Composable
internal fun BodyMap(
    summary: BodyMapSummary?,
    openZone: BodyRegionId?,
    onZone: (BodyRegionId) -> Unit,
    labels: Boolean,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val colors = LocalBodyMapColors.current
    // La zona sigue resaltada mientras la vista vuelve al cuerpo entero.
    var highlighted by remember { mutableStateOf(openZone) }
    if (openZone != null) highlighted = openZone
    val description = stringResource(R.string.map_figure_description)

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val height = (constraints.maxHeight - with(density) { bottomInset.toPx() }).coerceAtLeast(1f)
        val overview = remember(width, height, density, labels) {
            (if (labels) labeledPlacement(width, height, density.density, density.fontScale) else null)
                ?: FigurePlacement.fit(
                    BodyFigure.bounds.inflate(8f), Rect(0f, 0f, width, height), MAX_OVERVIEW_SCALE * density.density,
                )
        }
        val target = BodyFigure.zone(openZone)?.let {
            FigurePlacement.fit(it.view, Rect(0f, 0f, width, height), MAX_ZONE_SCALE * density.density)
        } ?: overview

        // Compose ya respeta el ajuste del sistema que quita las animaciones.
        val glide = tween<Float>(500, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
        val scale by animateFloatAsState(target.scale, glide, label = "escala")
        val left by animateFloatAsState(target.left, glide, label = "izquierda")
        val top by animateFloatAsState(target.top, glide, label = "arriba")
        val zoomed by animateFloatAsState(if (openZone == null) 0f else 1f, tween(220), label = "zona abierta")

        // Las guías de la izquierda salen de donde acaba el nombre, que depende del idioma y la letra.
        val measurer = rememberTextMeasurer()
        val names = LABELS.associate { it.region to stringResource(regionName(it.region)) }
        val nameWidths = remember(names, density) {
            val room = Constraints(maxWidth = with(density) { LABEL_WIDTH.roundToPx() })
            names.mapValues { (_, name) -> measurer.measure(name, MapType.zone, constraints = room).getLineRight(0) }
        }

        val currentOnZone by rememberUpdatedState(onZone)
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val now = FigurePlacement(scale, left, top)
                        BodyFigure.zoneAt(now.toFigure(tap), slop = 16.dp.toPx() / scale)?.let(currentOnZone)
                    }
                },
        ) {
            if (labels && zoomed < 1f) drawGuides(overview, nameWidths, 1 - zoomed, colors.ink)
            // Al acercar una zona el cuerpo no puede pisar el título; por abajo sí sigue tras la hoja.
            clipRect(top = 0f, bottom = size.height * 2) {
                withTransform({
                    translate(left, top)
                    scale(scale, scale, Offset.Zero)
                }) { drawFigure(summary, highlighted, zoomed, colors) }
            }
            val fade = 28.dp.toPx()
            val cut = (-(top + BodyFigure.bounds.top * scale) / fade).coerceIn(0f, 1f)
            if (cut > 0f) drawRect(
                Brush.verticalGradient(listOf(colors.field, colors.field.copy(alpha = 0f)), endY = fade),
                size = Size(size.width, fade), alpha = cut,
            )
        }

        if (labels) AnimatedVisibility(openZone == null, enter = fadeIn(tween(220, 180)), exit = fadeOut(tween(120))) {
            Box(Modifier.fillMaxSize()) {
                for (label in LABELS) ZoneLabel(
                    zone = summary?.zone(label.region),
                    region = label.region,
                    onClick = { onZone(label.region) },
                    modifier = with(density) {
                        Modifier.absoluteOffset(
                            labelLeft(label, overview, width, this@with.density).toDp(),
                            (overview.top + label.line * overview.scale - LABEL_LINE_Y.toPx()).coerceAtLeast(0f).toDp(),
                        )
                    },
                )
            }
        }
    }
}

/** Si las etiquetas no caben, la pantalla muestra las zonas en una lista. */
internal fun labelsFit(width: Float, height: Float, density: Float, fontScale: Float): Boolean =
    labeledPlacement(width, height, density, fontScale) != null

/** Altura, dentro de la etiqueta, a la que sale su línea guía: el centro del nombre. */
private val LABEL_LINE_Y = 15.dp

private fun labelLeft(label: LabelSpec, figure: FigurePlacement, width: Float, density: Float): Float {
    val reach = 142 * figure.scale + 24 * density
    val labelWidth = LABEL_WIDTH.value * density
    val edge = EDGE.value * density
    return if (label.leftSide) max(edge, width / 2 - reach - labelWidth) else min(width - labelWidth - edge / 2, width / 2 + reach)
}

private fun DrawScope.drawGuides(figure: FigurePlacement, nameWidths: Map<BodyRegionId, Float>, alpha: Float, color: Color) {
    val stroke = 1.25.dp.toPx()
    for (label in LABELS) {
        val y = max(figure.top + label.line * figure.scale, LABEL_LINE_Y.toPx())
        val side = labelLeft(label, figure, size.width, density)
        val end = figure.toScreen(label.target)
        // Un tramo recto desde la etiqueta y, si el borde del cuerpo queda a otra altura, un quiebro.
        val start = if (label.leftSide) Offset(side + nameWidths.getValue(label.region) + 6.dp.toPx(), y)
        else Offset(side - 6.dp.toPx(), y)
        val elbow = if (label.target.y == label.line) end.copy(y = y)
        else Offset(start.x + (if (label.leftSide) 10 else -10).dp.toPx(), y)
        val forward = if (label.leftSide) elbow.x > start.x else elbow.x < start.x
        if (!forward) continue
        drawLine(color, start, elbow, stroke, StrokeCap.Round, alpha = alpha * 0.55f)
        if (elbow != end) drawLine(color, elbow, end, stroke, StrokeCap.Round, alpha = alpha * 0.55f)
    }
}

private fun DrawScope.drawFigure(summary: BodyMapSummary?, highlighted: BodyRegionId?, zoomed: Float, colors: BodyMapColors) {
    for (zone in BodyFigure.zones) {
        val dimmed = if (zone.region == highlighted) 0f else zoomed
        drawPath(zone.path, lerp(colors.body, colors.bodyFaint, dimmed))
    }
    drawPath(BodyFigure.seams, colors.field, style = Stroke(4f, cap = StrokeCap.Round))
    drawPath(BodyFigure.frontDetails, colors.bodyLine, style = Stroke(2.5f, cap = StrokeCap.Round))
    if (summary == null) return
    for (zone in BodyFigure.zones) {
        if (zone.region != highlighted && zoomed > 0.5f) continue
        val mole = summary.zone(zone.region).mostOverdue ?: continue
        drawMoon(zone.moon, if (mole.due) 16f else 13f, mole.phase, mole.due, colors)
    }
}

@Composable
private fun ZoneLabel(zone: ZoneSummary?, region: BodyRegionId, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Column(
        modifier
            .width(LABEL_WIDTH)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(stringResource(regionName(region)), color = colors.ink, style = MapType.zone)
        if (zone != null) ZoneCounts(zone, colors.ink, colors.ink)
    }
}

/** Recuento de una zona y, si los hay, sus pendientes con la luna llena delante. */
@Composable
internal fun ZoneCounts(zone: ZoneSummary, color: Color, dueColor: Color) {
    Text(
        if (zone.count == 0) stringResource(R.string.map_no_moles)
        else pluralStringResource(R.plurals.map_mole_count, zone.count, zone.count),
        color = color, style = MapType.small,
    )
    if (zone.dueCount > 0) Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        MoonIcon(1f, due = true, size = 14.dp)
        Text(stringResource(R.string.map_due_count, zone.dueCount), color = dueColor, style = MapType.smallStrong)
    }
}

internal fun regionName(region: BodyRegionId): Int = BodyRegions.item(region)?.nameRes ?: R.string.map_unassigned_zone
