package com.monsteraltech.skincare.body.placement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.SideSelector
import com.monsteraltech.skincare.body.placement.BodyPlacementViewModel.UiState

private val WIDE_FROM = 600.dp

/** Alto que piden los textos y botones, más un cuerpo de unos 200 dp. Con menos, la pantalla se desplaza. */
private val FIXED_ROOM = 460.dp
private val TEXT_ROOM = 125.dp

private val PANEL_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

internal class PlacementActions(
    val showSide: (BodySide) -> Unit,
    val mark: (BodyPoint, BodyRegionId) -> Unit,
    val save: () -> Unit,
    val remove: () -> Unit,
    val leave: () -> Unit,
)

/** @param justSaved el lunar se acaba de guardar: dejarlo para luego es una salida tan válida como marcarlo. */
@Composable
internal fun BodyPlacementScreen(state: UiState, justSaved: Boolean, actions: PlacementActions) = BodyMapTheme {
    val colors = LocalBodyMapColors.current
    val mole = state.mole
    // Salir ahora cancelaría el guardado, o lo dejaría hecho sin avisar a la pantalla anterior.
    BackHandler(enabled = state.busy) {}
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.field)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val top = insets.calculateTopPadding()
        val bottom = insets.calculateBottomPadding()
        val sideWidth = (maxWidth * 0.45f).coerceIn(300.dp, 420.dp)
        val figure = @Composable { modifier: Modifier ->
            if (mole == null) Box(modifier) else PlacementFigure(state, mole, actions.mark, modifier)
        }
        when {
            state.failed -> Column(Modifier.align(Alignment.Center).padding(24.dp), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.place_load_error), color = colors.ink, style = MapType.panelTitle)
                Button(actions.leave, Modifier.heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.place_close), style = MapType.button)
                }
            }
            maxWidth >= WIDE_FROM -> Row(Modifier.fillMaxSize()) {
                figure(Modifier.weight(1f).fillMaxHeight().padding(top = top, bottom = bottom))
                Column(
                    Modifier.width(sideWidth).fillMaxHeight()
                        .background(colors.panel, RoundedCornerShape(topStart = 28.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = top + 16.dp, bottom = bottom + 12.dp),
                    Arrangement.spacedBy(12.dp),
                ) {
                    Heading(mole, justSaved, onPanel = true)
                    SideSelector(state.side, actions.showSide)
                    Controls(state, justSaved, actions)
                }
            }
            else -> {
                val scrolls = maxHeight - top - bottom < FIXED_ROOM + TEXT_ROOM * LocalDensity.current.fontScale
                Column(Modifier.fillMaxSize().padding(top = top).then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Heading(mole, justSaved, onPanel = false)
                        SideSelector(state.side, actions.showSide)
                    }
                    figure(Modifier.fillMaxWidth().then(if (scrolls) Modifier.height(340.dp) else Modifier.weight(1f)))
                    Column(
                        Modifier.fillMaxWidth()
                            .background(colors.panel, PANEL_SHAPE)
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 8.dp),
                    ) { Controls(state, justSaved, actions) }
                }
            }
        }
    }
}

@Composable
private fun Heading(mole: BodyPlacementViewModel.Mole?, justSaved: Boolean, onPanel: Boolean) {
    val colors = LocalBodyMapColors.current
    val name = mole?.title.orEmpty().ifBlank { stringResource(R.string.map_unnamed_mole) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.place_title), Modifier.semantics { heading() },
            color = if (onPanel) colors.panelInk else colors.ink, style = MapType.sheetTitle,
        )
        if (mole != null) Text(
            stringResource(if (justSaved) R.string.place_text_saved else R.string.place_text, name),
            // Recién guardado, TalkBack lo anuncia sin tener que buscarlo.
            if (justSaved) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            color = if (onPanel) colors.panelSoft else colors.ink, style = MapType.body,
        )
    }
}

@Composable
private fun Controls(state: UiState, justSaved: Boolean, actions: PlacementActions) {
    val colors = LocalBodyMapColors.current
    // Solo se guarda lo que se ve: con la marca en el otro lado, el botón no dice qué haría.
    val visible = state.draft?.takeIf { it.side == state.side }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                state.saveFailed -> stringResource(R.string.place_save_error)
                visible != null && state.region != null -> placeName(state.region, visible)
                else -> stringResource(if (state.side == BodySide.BACK) R.string.place_unmarked_back else R.string.place_unmarked_front)
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.panelInk, style = MapType.rowTitle,
        )
        Button(
            actions.save, Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = visible != null && !state.busy,
        ) { Text(stringResource(R.string.place_save), style = MapType.button) }
        if (state.mole?.placed == true) TextButton(actions.remove, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.busy) {
            Text(stringResource(R.string.place_remove), style = MapType.button)
        }
        TextButton(actions.leave, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.busy) {
            Text(stringResource(if (justSaved) R.string.place_later else R.string.ui_cancel), style = MapType.button)
        }
    }
}
