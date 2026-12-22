package com.monsteraltech.skincare.body.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import kotlin.math.abs

/** Incluso recién revisado se ve un filo de luz: es una luna, no un hueco. */
private const val MIN_LIT = 0.05f

/** Hasta que toca revisar queda sombra: la luna llena está reservada a los pendientes. */
private const val MAX_WAXING = 0.92f

/**
 * Luna creciente cuya parte iluminada es [phase]. Llena y ámbar solo si [due]: la forma basta
 * para distinguirla sin ver el color.
 */
internal fun DrawScope.drawMoon(center: Offset, radius: Float, phase: Float, due: Boolean, colors: BodyMapColors) {
    val light = if (due) colors.moonFull else colors.moon
    val outline = radius * 0.19f
    drawCircle(colors.moonDark, radius, center)
    if (due) drawCircle(light, radius, center)
    else drawPath(litPath(center, radius, phase.coerceIn(MIN_LIT, MAX_WAXING)), light)
    drawCircle(light, radius, center, style = Stroke(outline))
}

private fun litPath(center: Offset, radius: Float, phase: Float): Path = Path().apply {
    // Borde derecho de arriba abajo y vuelta por el terminador, una media elipse.
    arcTo(Rect(center, radius), startAngleDegrees = -90f, sweepAngleDegrees = 180f, forceMoveTo = true)
    val halfWidth = (abs(1 - 2 * phase) * radius).coerceAtLeast(0.01f)
    arcTo(
        Rect(Offset(center.x - halfWidth, center.y - radius), Size(halfWidth * 2, radius * 2)),
        startAngleDegrees = 90f,
        sweepAngleDegrees = if (phase < 0.5f) -180f else 180f,
        forceMoveTo = false,
    )
    close()
}

/** Decorativa: quien la usa dice con texto lo mismo que dibuja. */
@Composable
internal fun MoonIcon(phase: Float, due: Boolean, size: Dp, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Canvas(modifier.size(size)) { drawMoon(center, this.size.minDimension / 2 * 0.84f, phase, due, colors) }
}

/** Luna sobre un disco del color del cuerpo, para que su parte clara se vea también en el panel. */
@Composable
internal fun MoonBadge(mole: MappedMole, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(LocalBodyMapColors.current.capsule, CircleShape), Alignment.Center) {
        MoonIcon(mole.phase, mole.due, size * 0.8f)
    }
}

@Composable
internal fun MoonLegend(intervalDays: Int, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    val description = pluralStringResource(R.plurals.map_legend_description, intervalDays, intervalDays)
    val recent = stringResource(R.string.map_legend_recent)
    val due = pluralStringResource(R.plurals.map_legend_due, intervalDays, intervalDays)
    val capsule = modifier
        .fillMaxWidth()
        .background(colors.capsule, RoundedCornerShape(16.dp))
        .heightIn(min = 32.dp)
        .padding(horizontal = 14.dp, vertical = 6.dp)
        .clearAndSetSemantics { contentDescription = description }
    // Con letra grande los dos textos no caben a los lados de las lunas: queda cada extremo en su línea.
    if (LocalDensity.current.fontScale >= MAX_LABEL_FONT_SCALE) Column(capsule, Arrangement.spacedBy(4.dp)) {
        LegendRow(phase = 0.06f, due = false, recent)
        LegendRow(phase = 1f, due = true, due)
    } else Row(
        capsule,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(recent, color = colors.onCapsule, style = MapType.small)
        for (phase in listOf(0.06f, 0.28f, 0.5f, 0.76f)) MoonIcon(phase, due = false, size = 18.dp)
        MoonIcon(1f, due = true, size = 18.dp)
        Text(due, color = colors.onCapsule, style = MapType.small)
    }
}

@Composable
private fun LegendRow(phase: Float, due: Boolean, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MoonIcon(phase, due, size = 24.dp)
        Text(text, color = LocalBodyMapColors.current.onCapsule, style = MapType.small)
    }
}
