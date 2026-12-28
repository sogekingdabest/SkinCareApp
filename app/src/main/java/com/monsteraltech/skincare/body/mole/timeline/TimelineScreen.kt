package com.monsteraltech.skincare.body.mole.timeline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.body.mole.AnalysisHistoryViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.photoDate
import com.monsteraltech.skincare.body.placement.placeName
import com.monsteraltech.skincare.body.presentation.regionName
import java.time.Instant
import java.time.ZoneId

internal class TimelineActions(
    val leave: () -> Unit,
    val retry: () -> Unit,
    val takePhoto: (MoleListEntry) -> Unit,
    val compare: () -> Unit,
    val place: () -> Unit,
    val openPhoto: (String) -> Unit,
    val loadMore: () -> Unit,
    val toggleSeen: () -> Unit,
)

/** La página de un lunar: qué ha cambiado en la última foto, qué hacer y todas sus fotos en el tiempo. */
@Composable
internal fun TimelineScreen(state: UiState, actions: TimelineActions) = BodyMapTheme {
    val colors = LocalBodyMapColors.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_FROM
        val screenHeight = maxHeight
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val top = insets.calculateTopPadding()
        val bottom = insets.calculateBottomPadding()
        // El contenido se corta en la barra de estado: detrás de la hora no se leería.
        Box(Modifier.fillMaxSize().background(colors.field)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (state !is UiState.Ready) {
                Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom).verticalScroll(rememberScrollState())) {
                    ScreenHeader(null, null, actions.leave)
                    if (state is UiState.Failed) FailureNotice(state.authentication, state.missing, actions.leave, actions.retry)
                    else LoadingNotice()
                }
                return@Box
            }
            val mole = state.page.mole
            val photos = remember(state.page) { state.page.timeline(ZoneId.systemDefault()) }
            if (wide) Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(top = top).verticalScroll(rememberScrollState())) {
                    LatestPhotos(mole, photos, actions, Modifier, (screenHeight - 260.dp).coerceIn(120.dp, 200.dp))
                    Summary(mole, photos, state.page.consultation, actions, Modifier.padding(bottom = bottom))
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp).background(colors.panel, RoundedCornerShape(topStart = 28.dp))
                        .padding(top = top),
                    contentPadding = PaddingValues(top = 16.dp, bottom = bottom + 12.dp),
                ) { photoList(state, photos, actions) }
            } else LazyColumn(Modifier.fillMaxSize().padding(top = top).background(colors.panel), contentPadding = PaddingValues(bottom = bottom + 12.dp)) {
                item("latest") { LatestPhotos(mole, photos, actions, Modifier.background(colors.field), 200.dp) }
                item("summary") { Summary(mole, photos, state.page.consultation, actions, Modifier.background(colors.field)) }
                photoList(state, photos, actions)
            }
        }
    }
}

@Composable
private fun placeOf(mole: MoleListEntry): String {
    val point = mole.bodyPoint
    return if (point != null) placeName(mole.bodyRegionId, point)
    else stringResource(regionName(mole.bodyRegionId, if (mole.bodySide == BodySide.BACK) BodySide.BACK else BodySide.FRONT))
}

/** Las dos últimas fotos, una al lado de la otra. Tocarlas abre la comparación. */
@Composable
private fun LatestPhotos(mole: MoleListEntry, photos: List<TimelinePhoto>, actions: TimelineActions, modifier: Modifier, photoHeight: Dp) {
    val colors = LocalBodyMapColors.current
    Column(modifier) {
        ScreenHeader(moleTitle(mole.title), placeOf(mole), actions.leave)
        val latest = photos.firstOrNull() ?: return@Column
        val previous = photos.getOrNull(1)
        val latestDate = latest.date ?: stringResource(R.string.timeline_no_date)
        val previousDate = previous?.let { it.date ?: stringResource(R.string.timeline_no_date) }
        val description = if (previousDate == null) stringResource(R.string.timeline_photo_from, latestDate)
            else stringResource(R.string.timeline_photos_from, previousDate, latestDate)
        val action = stringResource(if (previous == null) R.string.timeline_open_photo else R.string.timeline_compare)
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)
                .clickable(onClickLabel = action, role = Role.Button) {
                    if (previous == null) actions.openPhoto(latest.id) else actions.compare()
                }
                .semantics(mergeDescendants = true) { contentDescription = description },
            Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(photoHeight).clip(RoundedCornerShape(20.dp)), Arrangement.spacedBy(4.dp)) {
                if (previous != null) ClosePhoto(previous.image, Modifier.weight(1f).fillMaxHeight())
                ClosePhoto(latest.image, Modifier.weight(1f).fillMaxHeight())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (previousDate != null) Text(previousDate, Modifier.weight(1f), color = colors.ink, style = MapType.smallStrong)
                Text(latestDate, Modifier.weight(1f), color = colors.ink, style = MapType.smallStrong)
            }
        }
    }
}

@Composable
private fun Summary(
    mole: MoleListEntry, photos: List<TimelinePhoto>, consultation: Consultation?, actions: TimelineActions, modifier: Modifier,
) {
    val colors = LocalBodyMapColors.current
    Column(
        modifier.fillMaxWidth().background(colors.panel, PANEL_SHAPE).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        val latest = photos.firstOrNull()
        // Lo primero, aunque venga de una foto antigua y las siguientes hayan salido bien.
        val pending = consultation?.takeIf { it.isPending }
        if (pending != null) Box(Modifier.padding(bottom = 8.dp)) { AdviceBox(pending.advice, pendingDetail(pending, latest), onSeen = actions.toggleSeen) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(latest?.result?.change?.title ?: stringResource(R.string.timeline_empty), Modifier.semantics { heading() },
                color = colors.panelInk, style = MapType.sheetTitle)
            Text(latest?.result?.change?.detail ?: stringResource(R.string.timeline_empty_text), color = colors.panelSoft, style = MapType.body)
        }
        // Un solo consejo a la vez: «Sigue con tus fotos» quitaría peso al de ir al dermatólogo.
        val advice = latest?.result?.advice
        if (pending == null && advice != null) AdviceBox(if (latest.seenOn == null) advice else Advice(NextStep.KEEP_TRACKING))
        if (consultation?.seenAt != null) SeenByDermatologist(consultation.seenAt, actions.toggleSeen)
        if (latest != null) Text(stringResource(R.string.result_do_not_wait), color = colors.panelInk, style = MapType.body)
        if (mole.description.isNotBlank()) Text(stringResource(R.string.timeline_note, mole.description), color = colors.panelSoft, style = MapType.body)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button({ actions.takePhoto(mole) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(if (latest == null) R.string.timeline_first_photo else R.string.timeline_take_photo), style = MapType.button)
            }
            if (photos.size > 1) OutlinedButton(
                actions.compare, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.action), border = BorderStroke(1.5.dp, colors.action),
            ) { Text(stringResource(R.string.timeline_compare), style = MapType.button, textAlign = TextAlign.Center) }
            TextButton(actions.place, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(if (mole.bodyPoint == null) R.string.viewer_place else R.string.viewer_move), style = MapType.button, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Por qué sigue el aviso: lo que dijo la última foto o, si viene de otra, de cuál. */
@Composable
private fun pendingDetail(pending: Consultation, latest: TimelinePhoto?): String {
    if (pending.photoId == latest?.id) return pending.advice.detail
    val date = photoDate(pending.takenAt) ?: return stringResource(R.string.consultation_from_undated_photo)
    return stringResource(R.string.consultation_from_photo, date)
}

/** Queda dicho y se puede deshacer: un toque por error no puede callar el aviso para siempre. */
@Composable
private fun SeenByDermatologist(seenAt: Instant, undo: () -> Unit) {
    Column {
        Text(stringResource(R.string.consultation_seen_on, photoDate(seenAt).orEmpty()), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = LocalBodyMapColors.current.panelInk, style = MapType.body)
        TextButton(undo, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.consultation_remind_again), style = MapType.button)
        }
    }
}

private fun LazyListScope.photoList(state: UiState.Ready, photos: List<TimelinePhoto>, actions: TimelineActions) {
    val page = state.page
    if (photos.isEmpty()) return
    item("count") {
        Text(pluralStringResource(R.plurals.map_photo_count, page.totalCount, page.totalCount),
            Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
            color = LocalBodyMapColors.current.panelInk, style = MapType.panelTitle)
    }
    itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
        PhotoRow(photo, isNewest = index == 0, isOldest = index == photos.lastIndex && !page.hasMore) { actions.openPhoto(photo.id) }
    }
    if (page.hasMore) item("more") {
        TextButton(actions.loadMore, Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.timeline_load_more), style = MapType.button)
        }
    }
}

@Composable
private fun PhotoRow(photo: TimelinePhoto, isNewest: Boolean, isOldest: Boolean, onClick: () -> Unit) {
    val colors = LocalBodyMapColors.current
    // «Repite la foto» ya no dice nada de una foto pasada; que se pidiera consultar, sí.
    val consult = photo.result.advice?.takeIf { it.step >= NextStep.CONSULT }
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.timeline_open_photo), role = Role.Button, onClick = onClick)
            .drawBehind {
                val dot = Offset(28.dp.toPx(), size.height / 2)
                val line = 2.dp.toPx()
                drawLine(colors.handle, Offset(dot.x, if (isNewest) dot.y else 0f), Offset(dot.x, if (isOldest) dot.y else size.height), line)
                drawCircle(if (consult != null && photo.seenOn == null) colors.action else colors.panel, 6.dp.toPx(), dot)
                drawCircle(colors.action, 6.dp.toPx(), dot, style = Stroke(line))
            }
            .padding(start = 48.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        MolePhoto(photo.image, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Text(photo.date ?: stringResource(R.string.timeline_no_date), color = colors.panelInk, style = MapType.rowTitle)
            Text(photo.summary, color = colors.panelInk, style = MapType.body)
            if (photo.seenOn != null) Text(stringResource(R.string.consultation_seen), color = colors.panelInk, style = MapType.body)
            else if (consult != null) Text(consult.title, color = colors.action, style = MapType.smallStrong)
            photo.daysSincePrevious?.let { days ->
                Text(if (days == 0) stringResource(R.string.timeline_same_day) else pluralStringResource(R.plurals.timeline_days_later, days, days),
                    color = colors.panelSoft, style = MapType.body)
            }
        }
        Icon(painterResource(R.drawable.ic_map_chevron), contentDescription = null, tint = colors.panelInk)
    }
}
