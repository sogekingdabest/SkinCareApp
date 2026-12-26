package com.monsteraltech.skincare.body.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.presentation.BodyRegions
import kotlin.math.max
import kotlin.math.min

private val LABEL_WIDTH = 104.dp
private val EDGE = 16.dp

/** Alto de una etiqueta con el nombre en dos líneas; por debajo de esta separación se pisarían. */
private val LABEL_ROOM = 78.dp

/** Lo que crece una etiqueta que además cuenta consultas pendientes. */
private val CONSULT_LINE = 18.dp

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
private fun labeledPlacement(
    width: Float, height: Float, density: Float, fontScale: Float, consultations: Boolean,
): FigurePlacement? {
    if (fontScale >= MAX_LABEL_FONT_SCALE) return null
    val labels = (EDGE + LABEL_WIDTH + 8.dp).value * density
    // A la altura de las etiquetas de los brazos el cuerpo ocupa 100 unidades a cada lado del eje.
    val scale = min((height - 12 * density) / BodyFigure.bounds.height, (width / 2 - labels) / 100f)
        .coerceAtMost(MAX_OVERVIEW_SCALE * density)
    val room = if (consultations) LABEL_ROOM + CONSULT_LINE else LABEL_ROOM
    if (scale * (ARM_LINE - HEAD_LINE) < room.value * density) return null
    return FigurePlacement.fit(BodyFigure.bounds, Rect(0f, 0f, width, height), scale)
}

private const val HEAD_LINE = 47f
private const val ARM_LINE = 263f
private const val LEG_LINE = 563f
private const val MAX_OVERVIEW_SCALE = 0.95f
private const val MAX_ZONE_SCALE = 1.7f

/** Radio de las lunas con el cuerpo entero y con una zona abierta. */
private val MOON = 8.dp
private val ZONE_MOON = 11.dp

/** Con el cuerpo muy pequeño la luna tampoco pasa de estas unidades, más o menos medio brazo. */
private const val MAX_MOON_UNITS = 13f

/** Separación mínima entre lunas, en radios: deja sitio a la vecina y al número de un grupo. */
private const val MOON_SPACING = 2.9f

/** Por debajo de este tamaño la cruz de una consulta pendiente no se distinguiría. */
private val MIN_CONSULT_MARK = 11.dp

/** Por debajo de este radio el número de un grupo no se leería. */
private val MIN_COUNTED_MOON = 7.dp

private class LabelSpec(val region: BodyRegionId, val leftSide: Boolean, val line: Float, val target: Offset)

/**
 * En el orden en que los lee TalkBack, con la zona que ocupa cada sitio de frente;
 * [LabelSpec.target] es el borde del cuerpo al que apunta la guía.
 */
private val LABELS = listOf(
    LabelSpec(BodyRegionId.HEAD, true, HEAD_LINE, Offset(116f, HEAD_LINE + 30)),
    LabelSpec(BodyRegionId.TORSO, false, HEAD_LINE, Offset(196f, 168f)),
    LabelSpec(BodyRegionId.RIGHT_ARM, true, ARM_LINE, Offset(50f, ARM_LINE)),
    LabelSpec(BodyRegionId.LEFT_ARM, false, ARM_LINE, Offset(250f, ARM_LINE)),
    LabelSpec(BodyRegionId.RIGHT_LEG, true, LEG_LINE, Offset(96f, LEG_LINE)),
    LabelSpec(BodyRegionId.LEFT_LEG, false, LEG_LINE, Offset(204f, LEG_LINE)),
)

/**
 * Cuerpo visto desde [side] con la luna de cada lunar en su punto. Los que están sin situar no se
 * dibujan: se cuentan en su zona. Con [labels], cada zona tiene además su botón con nombre y
 * recuento, que es la vía principal para TalkBack; tocar el dibujo es un atajo.
 *
 * @param onMoles lunares de la luna tocada con una zona abierta; [highlighted] son los elegidos.
 * @param bottomInset lo que tapa el panel inferior: el cuerpo se encuadra por encima.
 */
@Composable
internal fun BodyMap(
    summary: BodyMapSummary?,
    openZone: BodyRegionId?,
    side: BodySide,
    onZone: (BodyRegionId) -> Unit,
    labels: Boolean,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    highlighted: Set<String> = emptySet(),
    onMoles: (Set<String>) -> Unit = {},
) {
    val colors = LocalBodyMapColors.current
    // La zona sigue resaltada mientras la vista vuelve al cuerpo entero.
    var lastZone by remember { mutableStateOf(openZone) }
    if (openZone != null) lastZone = openZone
    // Al llegar los lunares el panel crece y el cuerpo encoge: esa primera colocación no se anima.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(summary != null) { if (summary != null) { withFrameNanos {}; settled = true } }
    val placed = remember(summary, side) { summary?.placedOn(side).orEmpty() }
    val figure = stringResource(figureName(side))
    val description = if (placed.isEmpty()) figure
    else pluralStringResource(R.plurals.map_figure_moles, placed.size, figure, placed.size)

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val height = (constraints.maxHeight - with(density) { bottomInset.toPx() }).coerceAtLeast(1f)
        val consultations = summary?.toConsult.orEmpty().isNotEmpty()
        val overview = remember(width, height, density, labels, consultations) {
            (if (labels) labeledPlacement(width, height, density.density, density.fontScale, consultations) else null)
                ?: FigurePlacement.fit(
                    BodyFigure.bounds.inflate(8f), Rect(0f, 0f, width, height), MAX_OVERVIEW_SCALE * density.density,
                )
        }
        val target = BodyFigure.zone(openZone, side)?.let {
            FigurePlacement.fit(it.view, Rect(0f, 0f, width, height), MAX_ZONE_SCALE * density.density)
        } ?: overview

        // Compose ya respeta el ajuste del sistema que quita las animaciones.
        val glide = if (settled) tween<Float>(500, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)) else snap()
        val scale by animateFloatAsState(target.scale, glide, label = "escala")
        val left by animateFloatAsState(target.left, glide, label = "izquierda")
        val top by animateFloatAsState(target.top, glide, label = "arriba")
        val zoomed by animateFloatAsState(if (openZone == null) 0f else 1f, tween(220), label = "zona abierta")

        // Las lunas se agrupan ya para la escala de destino: durante la animación solo se desplazan.
        val overviewRadius = min(MOON.value * density.density, MAX_MOON_UNITS * overview.scale)
        val zoneRadius = ZONE_MOON.value * density.density
        val groups = remember(placed, openZone, target.scale, overviewRadius, zoneRadius) {
            if (openZone == null) groupMoons(placed, overviewRadius * MOON_SPACING / target.scale)
            else groupMoons(placed.filter { it.entry.bodyRegionId == openZone }, zoneRadius * MOON_SPACING / target.scale)
        }

        // Las guías de la izquierda salen de donde acaba el nombre, que depende del idioma y la letra.
        val measurer = rememberTextMeasurer()
        val names = LABELS.associate { it.region to stringResource(regionName(it.region.seenFrom(side), side)) }
        val nameWidths = remember(names, density) {
            val room = Constraints(maxWidth = with(density) { LABEL_WIDTH.roundToPx() })
            names.mapValues { (_, name) -> measurer.measure(name, MapType.zone, constraints = room).getLineRight(0) }
        }

        val onTap by rememberUpdatedState<(Offset, Float) -> Unit> { tap, reach ->
            val now = FigurePlacement(scale, left, top)
            val moon = groups.takeIf { openZone != null }?.minByOrNull { (now.toScreen(it.center) - tap).getDistance() }
                ?.takeIf { (now.toScreen(it.center) - tap).getDistance() <= reach * 1.5f }
            if (moon != null) onMoles(moon.moles.mapTo(mutableSetOf()) { it.entry.id })
            else BodyFigure.zoneAt(now.toFigure(tap), slop = reach / scale, side = side)?.let(onZone)
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    detectTapGestures { onTap(it, 16.dp.toPx()) }
                },
        ) {
            if (labels && zoomed < 1f) drawGuides(overview, nameWidths, 1 - zoomed, colors.ink)
            val now = FigurePlacement(scale, left, top)
            // Al acercar una zona el cuerpo no puede pisar el título; por abajo sí sigue tras la hoja.
            clipRect(top = 0f, bottom = size.height * 2) {
                withTransform({
                    translate(left, top)
                    scale(scale, scale, Offset.Zero)
                }) { drawBody(side, lastZone, zoomed, colors) }
                drawTopFade(now, colors)
                val radius = overviewRadius + (zoneRadius - overviewRadius) * zoomed
                for (group in groups) drawMoonGroup(
                    group, now.toScreen(group.center), radius, group.moles.any { it.entry.id in highlighted }, measurer, colors,
                )
            }
        }

        if (labels) AnimatedVisibility(openZone == null, enter = fadeIn(tween(220, 180)), exit = fadeOut(tween(120))) {
            Box(Modifier.fillMaxSize()) {
                for (label in LABELS) {
                    val region = label.region.seenFrom(side)
                    ZoneLabel(
                        zone = summary?.zone(region, side),
                        name = names.getValue(label.region),
                        onClick = { onZone(region) },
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
}

/** Si las etiquetas no caben, la pantalla muestra las zonas en una lista. */
internal fun labelsFit(width: Float, height: Float, density: Float, fontScale: Float, consultations: Boolean): Boolean =
    labeledPlacement(width, height, density, fontScale, consultations) != null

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

/** El cuerpo en sus unidades, sin lunares. [others] apaga, de 0 a 1, las zonas que no son [region]. */
internal fun DrawScope.drawBody(side: BodySide, region: BodyRegionId?, others: Float, colors: BodyMapColors) {
    val lit = region?.seenFrom(side)
    for (zone in BodyFigure.zones) {
        drawPath(zone.path, lerp(colors.body, colors.bodyFaint, if (zone.region == lit) 0f else others))
    }
    drawPath(BodyFigure.seams, colors.field, style = Stroke(4f, cap = StrokeCap.Round))
    drawPath(BodyFigure.details(side), colors.bodyLine, style = Stroke(2.5f, cap = StrokeCap.Round))
}

/** Difumina el corte de arriba cuando el cuerpo, de cerca, no cabe entero. */
internal fun DrawScope.drawTopFade(figure: FigurePlacement, colors: BodyMapColors) {
    val fade = 28.dp.toPx()
    val cut = (-(figure.top + BodyFigure.bounds.top * figure.scale) / fade).coerceIn(0f, 1f)
    if (cut > 0f) drawRect(
        Brush.verticalGradient(listOf(colors.field, colors.field.copy(alpha = 0f)), endY = fade),
        size = Size(size.width, fade), alpha = cut,
    )
}

private fun DrawScope.drawMoonGroup(
    group: MoonGroup, center: Offset, baseRadius: Float, highlighted: Boolean, measurer: TextMeasurer, colors: BodyMapColors,
) {
    val radius = if (group.mole.due) baseRadius * 1.2f else baseRadius
    if (highlighted) drawCircle(colors.moon, radius + 5.dp.toPx(), center, style = Stroke(2.dp.toPx()))
    drawMoon(center, radius, group.mole.phase, group.mole.due, colors)
    if (group.moles.any { it.consultation != null }) drawConsultMark(
        center + Offset(radius * 0.8f, radius * 0.8f), max(baseRadius * 1.35f, MIN_CONSULT_MARK.toPx()), colors,
    )
    if (group.moles.size == 1 || baseRadius < MIN_COUNTED_MOON.toPx()) return
    // El número no crece con la letra del sistema: con letra grande manda la lista de zonas.
    val style = TextStyle(colors.panelInk, 11.dp.toSp(), FontWeight.Bold)
    val count = measurer.measure(group.moles.size.toString(), style)
    val height = 15.dp.toPx()
    val size = Size(max(height, count.size.width + 8.dp.toPx()), height)
    val corner = Offset(center.x + radius * 0.5f, center.y - radius * 0.5f - height)
    val round = CornerRadius(height / 2)
    drawRoundRect(colors.panel, corner, size, round)
    drawRoundRect(colors.moonDark, corner, size, round, style = Stroke(1.dp.toPx()))
    drawText(count, topLeft = corner + Offset((size.width - count.size.width) / 2, (height - count.size.height) / 2))
}

@Composable
private fun ZoneLabel(zone: ZoneSummary?, name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Column(
        modifier
            .width(LABEL_WIDTH)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(name, color = colors.ink, style = MapType.zone)
        if (zone != null) ZoneCounts(zone, colors.ink, colors.ink)
    }
}

/** Recuento de una zona y, si los hay, los que toca revisar, con la luna llena, y los de consultar, con la cruz. */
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
    if (zone.consultCount > 0) Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ConsultMark(14.dp)
        // Junto al cuerpo no cabe «pendiente»; quien lo escucha sí lo oye.
        val pending = pluralStringResource(R.plurals.map_consultations, zone.consultCount, zone.consultCount)
        Text(
            pluralStringResource(R.plurals.map_consultations_short, zone.consultCount, zone.consultCount),
            Modifier.semantics { contentDescription = pending }, color = dueColor, style = MapType.smallStrong,
        )
    }
}

/** El torso visto por detrás es la espalda; las demás zonas se llaman igual por los dos lados. */
internal fun regionName(region: BodyRegionId, side: BodySide): Int =
    if (region == BodyRegionId.TORSO && side == BodySide.BACK) R.string.map_back_zone
    else BodyRegions.item(region)?.nameRes ?: R.string.map_unassigned_zone

internal fun figureName(side: BodySide): Int =
    if (side == BodySide.BACK) R.string.map_figure_back else R.string.map_figure_front
