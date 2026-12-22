package com.monsteraltech.skincare.body.map

import android.widget.ImageView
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil

/** A partir de este número de lunares, desplazarse por la hoja cuesta más que buscar. */
private const val SEARCH_FROM = 8

internal class ZoneActions(
    val close: () -> Unit,
    val openMole: (String) -> Unit,
    val addMole: (BodyRegionId) -> Unit,
    val search: (BodyRegionId) -> Unit,
)

/** Con menos alto que este, medido a tamaño de letra normal, un botón fijo casi taparía la lista. */
private val PINNED_BUTTON_FROM = 440.dp

/**
 * Lunares de una zona, los más atrasados primero. El botón para añadir otro queda siempre a la
 * vista, salvo en pantallas bajas o con letra muy grande, donde va al final de la lista.
 */
@Composable
internal fun ZoneContent(zone: ZoneSummary, actions: ZoneActions, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    val name = stringResource(regionName(zone.region))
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
        if (zone.count == 0) {
            Text(
                stringResource(R.string.map_empty_zone), Modifier.padding(vertical = 12.dp),
                color = colors.panelInk, style = MapType.body,
            )
        } else {
            LazyColumn(Modifier.weight(1f, fill = false).padding(top = 6.dp)) {
                items(zone.moles, key = { it.entry.id }) { mole -> MoleRow(mole) { actions.openMole(mole.entry.id) } }
                if (canAdd && !pinButton) item { AddMoleButton(zone, actions) }
            }
        }
        if (canAdd && (pinButton || zone.count == 0)) AddMoleButton(zone, actions)
    }
}

@Composable
private fun AddMoleButton(zone: ZoneSummary, actions: ZoneActions) {
    Button({ actions.addMole(zone.region) }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp)) {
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
    return if (zone.dueCount == 0) stringResource(R.string.map_zone_reviewed, count)
    else stringResource(R.string.map_zone_due, count, zone.dueCount)
}

@Composable
private fun MoleRow(mole: MappedMole, onClick: () -> Unit) {
    val colors = LocalBodyMapColors.current
    HorizontalDivider(color = colors.rule)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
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
            Text(lastPhoto(mole), color = colors.panelInk, style = MapType.body)
            Text(
                pluralStringResource(R.plurals.map_photo_count, mole.entry.analysisCount, mole.entry.analysisCount),
                color = colors.panelSoft, style = MapType.body,
            )
        }
        Icon(painterResource(R.drawable.ic_map_chevron), contentDescription = null, tint = colors.panelInk)
    }
}

@Composable
internal fun moleName(mole: MappedMole): String =
    mole.entry.title.ifBlank { stringResource(R.string.map_unnamed_mole) }

@Composable
private fun lastPhoto(mole: MappedMole): String {
    val days = mole.daysSincePhoto
    val ago = if (days == 0) stringResource(R.string.map_photo_today)
    else pluralStringResource(R.plurals.map_photo_days_ago, days, days)
    return if (mole.due) stringResource(R.string.map_photo_due, ago) else ago
}

/** Glide sigue siendo el cargador de la app y sabe leer las referencias privadas. */
@Composable
private fun MolePhoto(reference: String, modifier: Modifier = Modifier) {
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
