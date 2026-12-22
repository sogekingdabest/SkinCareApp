package com.monsteraltech.skincare.body.map

import android.icu.text.ListFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.map.BodyMapViewModel.UiState
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val WIDE_FROM = 600.dp
private val HEADER = 56.dp

/** Alto de la leyenda y el panel con texto de tamaño normal; decide si las etiquetas caben. */
private val LEGEND_ROOM = 44.dp
private val PANEL_ROOM = 136.dp

private val PANEL_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

internal class BodyMapActions(
    val openZone: (BodyRegionId) -> Unit,
    val zone: ZoneActions,
    val retry: () -> Unit,
    val showDisclaimer: () -> Unit,
)

/**
 * Pantalla principal: el cuerpo entero, qué toca revisar y, al tocar una zona, sus lunares.
 *
 * Tres disposiciones: cuerpo con etiquetas y hoja inferior; lista de zonas cuando el texto o la
 * pantalla no dejan sitio a las etiquetas; y dos columnas en pantallas anchas.
 */
@Composable
internal fun BodyMapScreen(state: UiState, openZone: BodyRegionId?, actions: BodyMapActions) = BodyMapTheme {
    val summary = (state as? UiState.Ready)?.summary
    // Sin lunares cargados no hay hoja que enseñar, aunque se haya restaurado una zona abierta.
    val shownZone = openZone.takeIf { summary != null }

    // La pestaña oculta sigue en STARTED: solo la visible puede quedarse con el gesto de volver.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    BackHandler(shownZone != null && lifecycle == Lifecycle.State.RESUMED) { actions.zone.close() }

    BoxWithConstraints(Modifier.fillMaxSize().background(LocalBodyMapColors.current.field)) {
        val density = LocalDensity.current
        // Los bordes laterales los reserva el contenedor de MainActivity; el inferior incluye su barra.
        val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val wide = maxWidth >= WIDE_FROM
        val sideWidth = (maxWidth * 0.45f).coerceIn(300.dp, 420.dp)
        val mapWidth = if (wide) maxWidth - sideWidth else maxWidth
        val mapHeight = maxHeight - top - bottom - HEADER -
            if (wide) 0.dp else LEGEND_ROOM + PANEL_ROOM * density.fontScale
        val labels = with(density) {
            mapHeight > 0.dp && labelsFit(mapWidth.toPx(), mapHeight.toPx(), this.density, fontScale)
        }
        when {
            wide -> WideMap(state, summary, shownZone, actions, labels, sideWidth, top, bottom)
            labels -> TallMap(state, summary, shownZone, actions, maxHeight * 0.6f, top, bottom)
            else -> ZoneListMap(state, summary, shownZone, actions, top, bottom)
        }
    }
}

@Composable
private fun TallMap(
    state: UiState, summary: BodyMapSummary?, openZone: BodyRegionId?, actions: BodyMapActions,
    maxSheetHeight: Dp, top: Dp, bottom: Dp,
) {
    val density = LocalDensity.current
    var panelHeight by remember { mutableIntStateOf(0) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    val hidden by animateFloatAsState(if (openZone == null) 0f else 1f, tween(300), label = "panel")
    // Una hoja más baja que el panel deja más sitio para acercar la zona: el margen puede ser negativo.
    val covered = if (openZone == null || sheetHeight == 0) 0.dp else with(density) { (sheetHeight - panelHeight).toDp() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(top = top)) {
            Header()
            BodyMap(
                summary, openZone, actions.openZone, labels = true,
                modifier = Modifier.weight(1f).fillMaxWidth(), bottomInset = covered,
            )
            Column(
                Modifier
                    .onSizeChanged { panelHeight = it.height }
                    .graphicsLayer { translationY = hidden * size.height }
                    .then(if (openZone == null) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                if (summary != null && summary.moles.isNotEmpty()) {
                    MoonLegend(summary.intervalDays, Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp))
                }
                ReviewPanel(
                    state, actions,
                    Modifier
                        .fillMaxWidth()
                        .background(LocalBodyMapColors.current.panel, PANEL_SHAPE)
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom),
                )
            }
        }
        ZoneSheet(summary, openZone, actions.zone, maxSheetHeight, bottom, { sheetHeight = it }, Modifier.align(Alignment.BottomCenter))
    }
}

/** Hoja de la zona abierta. Se cierra con la X, con volver o arrastrándola hacia abajo. */
@Composable
private fun ZoneSheet(
    summary: BodyMapSummary?, openZone: BodyRegionId?, actions: ZoneActions,
    maxHeight: Dp, bottom: Dp, onHeight: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val colors = LocalBodyMapColors.current
    // Conserva la última zona mientras la hoja se va.
    var shown by remember { mutableStateOf(openZone) }
    if (openZone != null) shown = openZone
    var dragged by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(openZone) { if (openZone != null) dragged = 0f }
    val closeDistance = with(LocalDensity.current) { 96.dp.toPx() }
    AnimatedVisibility(
        openZone != null, modifier,
        enter = slideInVertically(tween(350)) { it }, exit = slideOutVertically(tween(250)) { it },
    ) {
        val zone = summary?.zone(shown ?: return@AnimatedVisibility) ?: return@AnimatedVisibility
        Column(
            Modifier
                .offset { IntOffset(0, dragged.roundToInt()) }
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .onSizeChanged { onHeight(it.height) }
                .background(colors.panel, PANEL_SHAPE)
                .draggable(
                    rememberDraggableState { dragged = (dragged + it).coerceAtLeast(0f) },
                    Orientation.Vertical,
                    onDragStopped = { velocity ->
                        if (dragged > closeDistance || velocity > closeDistance * 8) actions.close() else dragged = 0f
                    },
                )
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = bottom + 12.dp),
        ) {
            Spacer(
                Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp)
                    .background(colors.handle, RoundedCornerShape(2.dp)),
            )
            ZoneContent(zone, actions, Modifier.padding(top = 6.dp))
        }
    }
}

/** Con letra grande o poca altura: el cuerpo queda como atajo y las zonas pasan a una lista legible. */
@Composable
private fun ZoneListMap(
    state: UiState, summary: BodyMapSummary?, openZone: BodyRegionId?, actions: BodyMapActions, top: Dp, bottom: Dp,
) {
    val colors = LocalBodyMapColors.current
    if (openZone != null && summary != null) {
        ZoneContent(
            summary.zone(openZone), actions.zone,
            Modifier.fillMaxSize().background(colors.panel)
                .padding(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = bottom + 12.dp),
        )
        return
    }
    // El margen va por fuera del desplazamiento: la lista no debe pasar bajo la barra de estado.
    Column(Modifier.fillMaxSize().padding(top = top).verticalScroll(rememberScrollState())) {
        Header()
        BodyMap(summary, null, actions.openZone, labels = false, modifier = Modifier.fillMaxWidth().height(300.dp))
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp).background(colors.panel, PANEL_SHAPE)
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom),
        ) {
            ReviewSummary(state, actions)
            if (summary != null && summary.moles.isNotEmpty()) MoonLegend(summary.intervalDays, Modifier.padding(vertical = 12.dp))
            if (summary != null) ZoneRows(summary, actions.openZone)
            DisclaimerLink(actions.showDisclaimer)
        }
    }
}

@Composable
private fun WideMap(
    state: UiState, summary: BodyMapSummary?, openZone: BodyRegionId?, actions: BodyMapActions,
    labels: Boolean, sideWidth: Dp, top: Dp, bottom: Dp,
) {
    val colors = LocalBodyMapColors.current
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).padding(top = top, bottom = bottom)) {
            Header()
            BodyMap(summary, openZone, actions.openZone, labels, Modifier.weight(1f).fillMaxWidth())
        }
        val side = Modifier
            .width(sideWidth).fillMaxHeight()
            .background(colors.panel, RoundedCornerShape(topStart = 28.dp))
            .padding(start = 24.dp, end = 24.dp, top = top + 16.dp, bottom = bottom + 12.dp)
        if (openZone != null && summary != null) ZoneContent(summary.zone(openZone), actions.zone, side)
        else Column(side.verticalScroll(rememberScrollState())) {
            ReviewSummary(state, actions)
            if (summary != null && summary.moles.isNotEmpty()) MoonLegend(summary.intervalDays, Modifier.padding(vertical = 12.dp))
            if (summary != null && !labels) ZoneRows(summary, actions.openZone)
            DisclaimerLink(actions.showDisclaimer)
        }
    }
}

@Composable
private fun Header() {
    Box(Modifier.heightIn(min = HEADER).padding(horizontal = 16.dp, vertical = 8.dp), Alignment.CenterStart) {
        Text(
            stringResource(R.string.map_title), Modifier.semantics { heading() },
            color = LocalBodyMapColors.current.ink, style = MapType.title,
        )
    }
}

@Composable
private fun ReviewPanel(state: UiState, actions: BodyMapActions, modifier: Modifier = Modifier) = Column(modifier) {
    ReviewSummary(state, actions)
    DisclaimerLink(actions.showDisclaimer)
}

/** Qué toca hoy, con un único botón y solo si hay algo que hacer. */
@Composable
private fun ReviewSummary(state: UiState, actions: BodyMapActions) {
    val colors = LocalBodyMapColors.current
    val title: String
    val text: String
    var button: Pair<Int, () -> Unit>? = null
    when (state) {
        UiState.Loading -> {
            // La lectura es local: el aviso solo aparece si de verdad tarda.
            var slow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(400); slow = true }
            title = if (slow) stringResource(R.string.map_loading) else ""
            text = ""
        }
        is UiState.Failed -> {
            title = stringResource(R.string.map_load_error)
            text = stringResource(if (state.authentication) R.string.error_authentication else R.string.map_load_error_text)
            if (!state.authentication) button = R.string.list_retry to actions.retry
        }
        is UiState.Ready -> {
            val due = state.summary.due
            val next = state.summary.daysUntilNextReview
            when {
                due.isNotEmpty() -> {
                    title = pluralStringResource(R.plurals.map_review_title, due.size, due.size)
                    text = dueNames(due)
                    button = R.string.map_review to { actions.openZone(due.first().entry.bodyRegionId) }
                }
                next != null -> {
                    title = stringResource(R.string.map_all_reviewed)
                    text = pluralStringResource(R.plurals.map_next_review, next, next)
                }
                else -> {
                    title = stringResource(R.string.map_start_title)
                    text = stringResource(R.string.map_start_text)
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, color = colors.panelInk, style = MapType.panelTitle)
            if (text.isNotEmpty()) Text(
                text, color = colors.panelSoft, style = MapType.body, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        button?.let { (label, action) ->
            Button(action, Modifier.heightIn(min = 52.dp)) { Text(stringResource(label), style = MapType.button) }
        }
    }
    val unassigned = (state as? UiState.Ready)?.summary?.zone(BodyRegionId.UNKNOWN)?.count ?: 0
    if (unassigned > 0) TextButton({ actions.openZone(BodyRegionId.UNKNOWN) }, Modifier.offset(x = (-12).dp)) {
        Text(pluralStringResource(R.plurals.map_unassigned, unassigned, unassigned), style = MapType.button)
    }
}

/** «A, B y C», o «A, B y 4 más» si son muchos. Los textos de la app están solo en español. */
@Composable
private fun dueNames(due: List<MappedMole>): String {
    val names = due.take(if (due.size <= 3) 3 else 2).map { moleName(it) }
    val rest = due.size - names.size
    val parts = if (rest == 0) names else names + stringResource(R.string.map_more_moles, rest)
    return ListFormatter.getInstance(Locale.forLanguageTag("es")).format(parts)
}

@Composable
private fun ZoneRows(summary: BodyMapSummary, onZone: (BodyRegionId) -> Unit) {
    val colors = LocalBodyMapColors.current
    for (region in ZONE_ORDER) {
        val zone = summary.zone(region)
        HorizontalDivider(color = colors.rule)
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onZone(region) }
                .heightIn(min = 56.dp).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(regionName(region)), color = colors.panelInk, style = MapType.rowTitle)
                ZoneCounts(zone, colors.panelSoft, colors.panelInk)
            }
            zone.mostOverdue?.let { MoonBadge(it, 32.dp) }
            Icon(painterResource(R.drawable.ic_map_chevron), contentDescription = null, tint = colors.panelInk)
        }
    }
}

private val ZONE_ORDER = listOf(
    BodyRegionId.HEAD, BodyRegionId.TORSO, BodyRegionId.RIGHT_ARM,
    BodyRegionId.LEFT_ARM, BodyRegionId.RIGHT_LEG, BodyRegionId.LEFT_LEG,
)

@Composable
private fun DisclaimerLink(onClick: () -> Unit) {
    val colors = LocalBodyMapColors.current
    Row(
        Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_map_info), contentDescription = null, Modifier.size(18.dp), tint = colors.panelSoft)
        Text(
            stringResource(R.string.map_disclaimer), color = colors.panelSoft,
            style = MapType.small.copy(textDecoration = TextDecoration.Underline),
        )
    }
}
