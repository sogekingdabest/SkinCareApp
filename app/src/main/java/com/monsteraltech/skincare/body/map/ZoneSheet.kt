package com.monsteraltech.skincare.body.map

import android.widget.ImageView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil

/** A partir de este número de lunares, desplazarse por la hoja cuesta más que buscar. */
private const val SEARCH_FROM = 8

internal class ZoneActions(
    val close: () -> Unit,
    val openMole: (String) -> Unit,
    val placeMole: (String) -> Unit,
    val addMole: (BodyRegionId, BodySide) -> Unit,
    val search: (BodyRegionId) -> Unit,
    val showSide: (BodySide) -> Unit,
)

/** Lunares de la luna tocada. No es data class a propósito: repetir el toque también lleva la lista arriba. */
internal class Highlight(val moles: Set<String> = emptySet())

/** Con menos alto que este, medido a tamaño de letra normal, un botón fijo casi taparía la lista. */
private val PINNED_BUTTON_FROM = 440.dp

/**
 * Lunares de una zona, en el orden de [ZoneSummary]. El botón para añadir otro queda siempre a la
 * vista, salvo en pantallas bajas o con letra muy grande, donde va al final de la lista.
 *
 * @param highlight lunares cuya luna se ha tocado en el mapa: pasan arriba, juntos y resaltados.
 */
@Composable
internal fun ZoneContent(
    zone: ZoneSummary, actions: ZoneActions, modifier: Modifier = Modifier, highlight: Highlight = Highlight(),
) {
    val colors = LocalBodyMapColors.current
    val name = stringResource(regionName(zone.region, zone.side))
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val pinButton = with(LocalDensity.current) { windowHeight.toDp() / fontScale } >= PINNED_BUTTON_FROM
    // Sin zona conocida no hay dónde añadir: esos lunares vienen de versiones antiguas.
    val canAdd = zone.region != BodyRegionId.UNKNOWN
    Column(modifier.semantics { paneTitle = name }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, Modifier.semantics { heading() }, color = colors.panelInk, style = MapType.sheetTitle)
                Text(zoneStatus(zone), color = colors.panelSoft, style = MapType.body)
            }
            if (zone.count >= SEARCH_FROM) IconButton({ actions.search(zone.region) }) {
                Icon(painterResource(R.drawable.ic_search), stringResource(R.string.map_search_zone), tint = colors.panelInk)
            }
            IconButton(actions.close, Modifier.offset(x = 12.dp)) {
                Icon(painterResource(R.drawable.ic_map_close), stringResource(R.string.map_close_zone), tint = colors.panelInk)
            }
        }
        if (zone.otherSideCount > 0) PanelLink(pluralStringResource(
            if (zone.side == BodySide.BACK) R.plurals.map_see_front else R.plurals.map_see_back,
            zone.otherSideCount, zone.otherSideCount,
        )) { actions.showSide(zone.side.opposite) }
        if (zone.count == 0) {
            Text(
                stringResource(R.string.map_empty_zone), Modifier.padding(vertical = 12.dp),
                color = colors.panelInk, style = MapType.body,
            )
        } else {
            val list = rememberLazyListState()
            val moles = remember(zone.moles, highlight) { zone.moles.sortedByDescending { it.entry.id in highlight.moles } }
            LaunchedEffect(highlight) { if (highlight.moles.isNotEmpty()) list.animateScrollToItem(0) }
            LazyColumn(Modifier.weight(1f, fill = false).padding(top = 6.dp), list) {
                items(moles, key = { it.entry.id }) { mole -> MoleRow(mole, mole.entry.id in highlight.moles, actions) }
                if (canAdd && !pinButton) item { AddMoleButton(zone, actions) }
            }
        }
        if (canAdd && (pinButton || zone.count == 0)) AddMoleButton(zone, actions)
    }
}

@Composable
private fun AddMoleButton(zone: ZoneSummary, actions: ZoneActions) {
    Button({ actions.addMole(zone.region, zone.side) }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp)) {
        Text(
            stringResource(if (zone.count == 0) R.string.map_add_first_here else R.string.map_add_another_here),
            style = MapType.button,
        )
    }
}

@Composable
private fun zoneStatus(zone: ZoneSummary): String {
    if (zone.count == 0) return stringResource(R.string.map_no_moles)
    val count = pluralStringResource(R.plurals.map_mole_count, zone.count, zone.count)
    val photos = if (zone.dueCount == 0) count else stringResource(R.string.map_zone_due, count, zone.dueCount)
    return when {
        zone.consultCount > 0 -> stringResource(
            R.string.map_zone_consult, photos,
            pluralStringResource(R.plurals.map_consultations, zone.consultCount, zone.consultCount),
        )
        zone.dueCount == 0 -> stringResource(R.string.map_zone_reviewed, count)
        else -> photos
    }
}

@Composable
private fun MoleRow(mole: MappedMole, highlighted: Boolean, actions: ZoneActions) {
    val colors = LocalBodyMapColors.current
    // Con letra grande el botón le quitaría al texto la mitad de la fila.
    val buttonBelow = LocalDensity.current.fontScale >= MAX_LABEL_FONT_SCALE
    val unplaced = mole.point == null
    HorizontalDivider(color = colors.rule)
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                // Sobresale por los lados para que la foto y la flecha no queden pegadas al borde.
                val bleed = 10.dp.toPx()
                if (highlighted) drawRoundRect(
                    colors.pill, Offset(-bleed, 0f), size.copy(width = size.width + 2 * bleed), CornerRadius(14.dp.toPx()),
                )
            }
            .clickable(role = Role.Button) { actions.openMole(mole.entry.id) }
            .heightIn(min = 80.dp)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp)) {
            MolePhoto(mole.entry.imageReference, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)))
            // La luna se apoya en la esquina de la foto, separada de ella por el color del panel.
            MoonBadge(mole, 26.dp, Modifier.align(Alignment.BottomEnd).background(colors.panel, CircleShape).padding(2.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                moleName(mole), color = colors.panelInk, style = MapType.rowTitle,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (mole.consultation != null) Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                ConsultMark(16.dp)
                Text(
                    stringResource(R.string.map_mole_consultation), color = colors.panelInk,
                    style = MapType.body.copy(fontWeight = FontWeight.Bold),
                )
            }
            Text(lastPhoto(mole), color = colors.panelInk, style = MapType.body)
            val photos = pluralStringResource(R.plurals.map_photo_count, mole.entry.analysisCount, mole.entry.analysisCount)
            Text(
                if (unplaced) stringResource(R.string.map_mole_unplaced, photos) else photos,
                color = if (highlighted) colors.panelInk else colors.panelSoft, style = MapType.body,
            )
            if (unplaced && buttonBelow) PlaceButton(mole, actions)
        }
        if (unplaced && !buttonBelow) PlaceButton(mole, actions)
        else Icon(painterResource(R.drawable.ic_map_chevron), contentDescription = null, tint = colors.panelInk)
    }
}

@Composable
private fun PlaceButton(mole: MappedMole, actions: ZoneActions) {
    val colors = LocalBodyMapColors.current
    val description = stringResource(R.string.map_place_mole, moleName(mole))
    OutlinedButton(
        { actions.placeMole(mole.entry.id) },
        Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.action),
        border = BorderStroke(1.5.dp, colors.action),
    ) { Text(stringResource(R.string.map_place), style = MapType.button) }
}

@Composable
internal fun moleName(mole: MappedMole): String =
    mole.entry.title.ifBlank { stringResource(R.string.map_unnamed_mole) }

/** @param sayDue añade que toca revisar; sobra donde solo hay pendientes. */
@Composable
internal fun lastPhoto(mole: MappedMole, sayDue: Boolean = true): String {
    val days = mole.daysSincePhoto
    val ago = if (days == 0) stringResource(R.string.map_photo_today)
    else pluralStringResource(R.plurals.map_photo_days_ago, days, days)
    return if (mole.due && sayDue) stringResource(R.string.map_photo_due, ago) else ago
}

/** Glide sigue siendo el cargador de la app y sabe leer las referencias privadas. */
@Composable
internal fun MolePhoto(reference: String, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Box(modifier.background(colors.rule)) {
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            modifier = Modifier.fillMaxSize(),
            onReset = { Glide.with(it).clear(it) },
            onRelease = { Glide.with(it.context.applicationContext).clear(it) },
            update = { view ->
                Glide.with(view)
                    .load(reference.takeIf(String::isNotBlank)?.let { ImageLoadingUtil.getImageSource(view.context, it) })
                    .fallback(R.drawable.ic_image_error_small)
                    .error(R.drawable.ic_image_error_small)
                    .centerCrop()
                    .into(view)
            },
        )
    }
}
