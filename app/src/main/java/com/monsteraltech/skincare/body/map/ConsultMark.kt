package com.monsteraltech.skincare.body.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.mole.timeline.adviceColors

/**
 * Marca de un lunar con una consulta pendiente: una cruz médica. Va aparte de la luna, que solo mide
 * el tiempo sin foto, y es cuadrada para no confundirse con ella. La misma forma está en
 * `ic_consult_mark` para las listas de vistas.
 */
internal fun DrawScope.drawConsultMark(center: Offset, size: Float, colors: BodyMapColors) {
    fun box(width: Float, height: Float, corner: Float, color: Color) = drawRoundRect(
        color, center - Offset(width / 2, height / 2), Size(width, height), CornerRadius(corner),
    )
    // El borde claro la separa del cuerpo, que es del mismo color que su fondo.
    box(size, size, size * 0.3f, colors.onCapsule)
    box(size * 0.84f, size * 0.84f, size * 0.22f, colors.capsule)
    box(size * 0.54f, size * 0.19f, 0f, colors.onCapsule)
    box(size * 0.19f, size * 0.54f, 0f, colors.onCapsule)
}

/** Decorativa: quien la usa lo dice con texto. */
@Composable
internal fun ConsultMark(size: Dp, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Canvas(modifier.size(size)) { drawConsultMark(center, this.size.minDimension, colors) }
}

/** La marca con su texto, para la ficha de un lunar. */
@Composable
internal fun ConsultLine() = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    ConsultMark(16.dp)
    Text(
        stringResource(R.string.map_mole_consultation), color = LocalBodyMapColors.current.panelInk,
        style = MapType.body.copy(fontWeight = FontWeight.Bold),
    )
}

/**
 * Las consultas pendientes, por delante de lo que toca fotografiar. Con una sola lleva a su lunar,
 * que es donde se marca como atendida; con varias, a la zona de la más urgente.
 */
@Composable
internal fun ConsultBand(moles: List<MappedMole>, actions: BodyMapActions, modifier: Modifier = Modifier) {
    val first = moles.first()
    val title = pluralStringResource(R.plurals.map_consultations, moles.size, moles.size)
    ConsultCard(title, moleNames(moles), first.consultation!!, modifier) {
        if (moles.size == 1) actions.zone.openMole(first.entry.id)
        else actions.openZone(first.entry.bodyRegionId, first.entry.bodySide)
    }
}

/** La consulta pendiente de un solo lunar. */
@Composable
internal fun MoleConsultCard(mole: MappedMole, modifier: Modifier = Modifier, onClick: () -> Unit) =
    ConsultCard(stringResource(R.string.map_mole_consultation), moleName(mole), mole.consultation!!, modifier, onClick)

@Composable
private fun ConsultCard(title: String, detail: String, consultation: Consultation, modifier: Modifier, onClick: () -> Unit) {
    val (container, ink) = adviceColors(consultation.advice.step)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ConsultMark(24.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = ink, style = MapType.rowTitle)
            Text(detail, color = ink, style = MapType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.ic_map_chevron), contentDescription = null, tint = ink)
    }
}
