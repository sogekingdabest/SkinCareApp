package com.monsteraltech.skincare.body.mole.comparison

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.body.mole.comparison.PhotoComparisonViewModel.PairResult
import com.monsteraltech.skincare.body.mole.comparison.PhotoComparisonViewModel.UiState
import com.monsteraltech.skincare.body.mole.timeline.AdviceBox
import com.monsteraltech.skincare.body.mole.timeline.ClosePhoto
import com.monsteraltech.skincare.body.mole.timeline.FailureNotice
import com.monsteraltech.skincare.body.mole.timeline.LoadingNotice
import com.monsteraltech.skincare.body.mole.timeline.Notice
import com.monsteraltech.skincare.body.mole.timeline.PANEL_SHAPE
import com.monsteraltech.skincare.body.mole.timeline.ScreenHeader
import com.monsteraltech.skincare.body.mole.timeline.TimelinePhoto
import com.monsteraltech.skincare.body.mole.timeline.WIDE_FROM
import com.monsteraltech.skincare.body.mole.timeline.moleTitle
import com.monsteraltech.skincare.body.mole.timeline.sliderColors
import kotlin.math.roundToInt

private val PHOTO_SHAPE = RoundedCornerShape(20.dp)

internal class ComparisonActions(
    val leave: () -> Unit, val retry: () -> Unit, val chooseBefore: (String) -> Unit, val chooseAfter: (String) -> Unit,
)

/** Dos fotos del mismo lunar, juntas o una encima de otra, y qué cambia entre ellas. */
@Composable
internal fun PhotoComparisonScreen(state: UiState, actions: ComparisonActions) = BodyMapTheme {
    val colors = LocalBodyMapColors.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_FROM
        val screenHeight = maxHeight
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val top = insets.calculateTopPadding()
        val bottom = insets.calculateBottomPadding()
        Box(Modifier.fillMaxSize().background(colors.field)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            val title = stringResource(R.string.comparison_title)
            when (state) {
                is UiState.Ready -> if (wide) Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight().padding(top = top).verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
                        ScreenHeader(title, moleTitle(state.title), actions.leave)
                        Photos(state, actions, (screenHeight - 260.dp).coerceAtLeast(220.dp))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp)
                        .background(colors.panel, RoundedCornerShape(topStart = 28.dp))
                        .padding(top = top).verticalScroll(rememberScrollState()).padding(bottom = bottom)) { Change(state.result, state.after.seenOn) }
                } else Column(Modifier.fillMaxSize().padding(top = top).background(colors.panel).verticalScroll(rememberScrollState())) {
                    Column(Modifier.background(colors.field)) {
                        ScreenHeader(title, moleTitle(state.title), actions.leave)
                        Photos(state, actions, (screenHeight * 0.55f).coerceAtLeast(220.dp))
                        Column(Modifier.fillMaxWidth().background(colors.panel, PANEL_SHAPE).padding(bottom = bottom)) { Change(state.result, state.after.seenOn) }
                    }
                }
                else -> Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom).verticalScroll(rememberScrollState())) {
                    ScreenHeader(title, null, actions.leave)
                    when (state) {
                        is UiState.Failed -> FailureNotice(state.authentication, state.missing, actions.leave, actions.retry)
                        is UiState.OnePhoto -> Notice(stringResource(R.string.comparison_one_photo),
                            stringResource(R.string.comparison_one_photo_text), stringResource(R.string.timeline_back), actions.leave)
                        else -> LoadingNotice()
                    }
                }
            }
        }
    }
}

@Composable
private fun Photos(state: UiState.Ready, actions: ComparisonActions, maxPhoto: Dp) {
    var overlaid by rememberSaveable { mutableStateOf(false) }
    // Al cambiar de pareja se empieza otra vez por la foto de antes.
    var shown by rememberSaveable(state.before.id, state.after.id) { mutableFloatStateOf(0f) }
    var choosing by rememberSaveable { mutableStateOf<Choosing?>(null) }
    val before = state.before.date ?: stringResource(R.string.timeline_no_date)
    val after = state.after.date ?: stringResource(R.string.timeline_no_date)
    val overlay = state.result?.overlay
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
        ViewSelector(overlaid) { overlaid = it }
        when {
            !overlaid -> Row(Modifier.fillMaxWidth().height(minOf(240.dp, maxPhoto)).clip(PHOTO_SHAPE), Arrangement.spacedBy(4.dp)) {
                val beforeText = stringResource(R.string.comparison_before_from, before)
                val afterText = stringResource(R.string.comparison_after_from, after)
                ClosePhoto(state.before.image, Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = beforeText })
                ClosePhoto(state.after.image, Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = afterText })
            }
            overlay != null -> OverlaidPhotos(overlay, shown, { shown = it }, before, after,
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = maxPhoto))
            else -> NoOverlay(state.result)
        }
        if (overlaid && overlay != null) FadeSlider(shown, before, after) { shown = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhotoPicker(R.string.comparison_before, before, Modifier.weight(1f)) { choosing = Choosing.BEFORE }
            PhotoPicker(R.string.comparison_after, after, Modifier.weight(1f)) { choosing = Choosing.AFTER }
        }
        if (overlaid && overlay != null)
            Text(stringResource(R.string.comparison_overlay_note), color = LocalBodyMapColors.current.ink, style = MapType.body)
    }
    choosing?.let { side ->
        val isBefore = side == Choosing.BEFORE
        PhotoDialog(
            stringResource(if (isBefore) R.string.comparison_choose_before else R.string.comparison_choose_after),
            if (isBefore) state.beforeOptions else state.afterOptions, if (isBefore) state.before else state.after,
            onChoose = { choosing = null; if (isBefore) actions.chooseBefore(it) else actions.chooseAfter(it) },
            onDismiss = { choosing = null },
        )
    }
}

private enum class Choosing { BEFORE, AFTER }

@Composable
private fun ViewSelector(overlaid: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalBodyMapColors.current
    Row(Modifier.clip(CircleShape).border(1.5.dp, colors.ink, CircleShape).selectableGroup()) {
        for (option in listOf(false, true)) {
            val selected = option == overlaid
            Box(
                Modifier.background(if (selected) colors.action else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { onChange(option) }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp),
                Alignment.Center,
            ) {
                Text(stringResource(if (option) R.string.comparison_overlaid else R.string.comparison_side_by_side),
                    color = if (selected) colors.onAction else colors.ink, style = MapType.zone)
            }
        }
    }
}

/** La de después encima de la de antes, alineadas. Tocar cambia de una a otra: así salta a la vista lo que varía. */
@Composable
private fun OverlaidPhotos(
    overlay: PhotoComparisonViewModel.Overlay, shown: Float, onShown: (Float) -> Unit, before: String, after: String, modifier: Modifier,
) {
    val beforeImage = remember(overlay) { overlay.before.asImageBitmap() }
    val afterImage = remember(overlay) { overlay.after.asImageBitmap() }
    val description = stringResource(R.string.comparison_overlay_description, before, after)
    val state = shownText(shown, before, after)
    Canvas(
        modifier.fillMaxWidth().aspectRatio(1f).clip(PHOTO_SHAPE).background(LocalBodyMapColors.current.rule)
            .clickable(onClickLabel = stringResource(R.string.comparison_switch), role = Role.Button) { onShown(if (shown < 0.5f) 1f else 0f) }
            .semantics { contentDescription = description; stateDescription = state },
    ) {
        photo(beforeImage, overlay.frame.before, 1f)
        if (shown > 0f) photo(afterImage, overlay.frame.after, shown)
    }
}

private fun DrawScope.photo(image: ImageBitmap, toUnitSquare: Matrix, alpha: Float) = withTransform({
    scale(size.width, size.height, Offset.Zero)
    transform(toUnitSquare)
}) {
    drawImage(image, dstSize = IntSize(image.width, image.height), alpha = alpha, filterQuality = FilterQuality.Medium)
}

@Composable
private fun FadeSlider(shown: Float, before: String, after: String, onChange: (Float) -> Unit) {
    val description = stringResource(R.string.comparison_slider)
    val state = shownText(shown, before, after)
    Slider(shown, onChange, Modifier.fillMaxWidth().semantics { contentDescription = description; stateDescription = state },
        colors = sliderColors())
}

@Composable
private fun shownText(shown: Float, before: String, after: String): String = when (shown) {
    0f -> stringResource(R.string.comparison_before_from, before)
    1f -> stringResource(R.string.comparison_after_from, after)
    else -> stringResource(R.string.comparison_mixed, (shown * 100).roundToInt())
}

@Composable
private fun NoOverlay(result: PairResult?) {
    val colors = LocalBodyMapColors.current
    val text = if (result == null) stringResource(R.string.comparison_measuring)
        else stringResource(R.string.comparison_no_overlay, result.overlayProblem.orEmpty())
    Box(Modifier.fillMaxWidth().heightIn(min = 220.dp).background(colors.panel, PHOTO_SHAPE).padding(24.dp), Alignment.Center) {
        Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.panelInk, style = MapType.rowTitle, textAlign = TextAlign.Center)
    }
}

/** Dice de cuándo es la foto y deja elegir otra. */
@Composable
private fun PhotoPicker(label: Int, date: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalBodyMapColors.current
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).border(1.5.dp, colors.ink, RoundedCornerShape(14.dp))
            .clickable(onClickLabel = stringResource(R.string.comparison_choose), role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.Center,
    ) {
        Text(stringResource(label), color = colors.ink, style = MapType.small)
        Text(date, color = colors.ink, style = MapType.zone)
    }
}

@Composable
private fun PhotoDialog(
    title: String, photos: List<TimelinePhoto>, chosen: TimelinePhoto, onChoose: (String) -> Unit, onDismiss: () -> Unit,
) = Dialog(onDismiss) {
    val colors = LocalBodyMapColors.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(colors.panel).padding(vertical = 20.dp)) {
        Text(title, Modifier.padding(horizontal = 20.dp).semantics { heading() }, color = colors.panelInk, style = MapType.panelTitle)
        LazyColumn(Modifier.weight(1f, fill = false).selectableGroup(), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(photos, key = { it.id }) { photo ->
                Row(
                    Modifier.fillMaxWidth().background(if (photo.id == chosen.id) colors.pill else Color.Transparent)
                        .selectable(photo.id == chosen.id, role = Role.RadioButton) { onChoose(photo.id) }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    MolePhoto(photo.image, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
                    Text(photo.date ?: stringResource(R.string.timeline_no_date), color = colors.panelInk, style = MapType.rowTitle)
                }
            }
        }
        TextButton(onDismiss, Modifier.padding(horizontal = 12.dp).align(Alignment.End).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.comparison_cancel), style = MapType.button)
        }
    }
}

@Composable
private fun Change(result: PairResult?, afterSeenOn: String?) {
    val colors = LocalBodyMapColors.current
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp)) {
            Text(result?.change?.title ?: stringResource(R.string.comparison_measuring), Modifier.semantics { heading() },
                color = colors.panelInk, style = MapType.sheetTitle)
            if (result != null) Text(result.change.detail, color = colors.panelSoft, style = MapType.body)
        }
        if (result == null) return@Column
        result.advice?.let { AdviceBox(it, seenOn = afterSeenOn) }
        Text(stringResource(R.string.result_do_not_wait), color = colors.panelInk, style = MapType.body)
        Text(stringResource(if (result.fromSaved) R.string.comparison_from_saved else R.string.comparison_measured_now),
            color = colors.panelSoft, style = MapType.small)
    }
}
