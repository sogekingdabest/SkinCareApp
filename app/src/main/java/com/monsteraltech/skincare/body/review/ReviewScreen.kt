package com.monsteraltech.skincare.body.review

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyMap
import com.monsteraltech.skincare.body.map.BodyMapSummary
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.ConsultLine
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.MappedMole
import com.monsteraltech.skincare.body.map.MoleConsultCard
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.body.map.MoonIcon
import com.monsteraltech.skincare.body.map.drawMoon
import com.monsteraltech.skincare.body.map.lastPhoto
import com.monsteraltech.skincare.body.map.moleName
import com.monsteraltech.skincare.body.map.moleNames
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.placement.placeName
import com.monsteraltech.skincare.body.presentation.regionName
import com.monsteraltech.skincare.body.review.ReviewViewModel.UiState
import kotlinx.coroutines.delay

private val WIDE_FROM = 600.dp

/** Alto de la cabecera y los botones, más un cuerpo de unos 220 dp. Con menos, la pantalla se desplaza. */
private val FIXED_ROOM = 430.dp
private val TEXT_ROOM = 170.dp

/** Con más lunares la fila de lunas no cabría: queda solo el recuento. */
private const val MAX_MOONS = 8

private val PANEL_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

internal class ReviewActions(
    val takePhoto: (MoleListEntry) -> Unit,
    val postpone: () -> Unit,
    val openMole: (String) -> Unit,
    val resume: () -> Unit,
    val retry: () -> Unit,
    val leave: () -> Unit,
)

/** Un paso de la revisión: qué lunar toca, dónde está y cómo era en la última foto. */
@Composable
internal fun ReviewScreen(state: UiState, actions: ReviewActions) = BodyMapTheme {
    BoxWithConstraints(Modifier.fillMaxSize().background(LocalBodyMapColors.current.field)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val top = insets.calculateTopPadding()
        val bottom = insets.calculateBottomPadding()
        if (state !is UiState.Step) {
            Column(Modifier.fillMaxSize().padding(top = top).verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
                Header(null, actions)
                Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 480.dp).padding(horizontal = 24.dp, vertical = 32.dp),
                    Arrangement.spacedBy(16.dp)) { Message(state, actions) }
            }
            return@BoxWithConstraints
        }
        if (maxWidth >= WIDE_FROM) Row(Modifier.fillMaxSize()) {
            MoleFigure(state.mole, Modifier.weight(1f).fillMaxHeight().padding(top = top, bottom = bottom))
            Column(
                Modifier.width((this@BoxWithConstraints.maxWidth * 0.45f).coerceIn(300.dp, 420.dp)).fillMaxHeight()
                    .background(LocalBodyMapColors.current.panel, RoundedCornerShape(topStart = 28.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = top + 8.dp, bottom = bottom + 12.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                Header(state, actions, onPanel = true)
                StepPanel(state.mole, actions)
            }
        } else {
            val scrolls = maxHeight - top - bottom < FIXED_ROOM + TEXT_ROOM * LocalDensity.current.fontScale
            Column(Modifier.fillMaxSize().padding(top = top).then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                Header(state, actions)
                MoleFigure(state.mole, Modifier.fillMaxWidth().then(if (scrolls) Modifier.height(260.dp) else Modifier.weight(1f)))
                Column(
                    Modifier.fillMaxWidth().background(LocalBodyMapColors.current.panel, PANEL_SHAPE)
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = bottom + 8.dp),
                    Arrangement.spacedBy(16.dp),
                ) { StepPanel(state.mole, actions) }
            }
        }
    }
}

@Composable
private fun Header(step: UiState.Step?, actions: ReviewActions, onPanel: Boolean = false) {
    val colors = LocalBodyMapColors.current
    val ink = if (onPanel) colors.panelInk else colors.ink
    Column(if (onPanel) Modifier else Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.review_title), Modifier.weight(1f).semantics { heading() }, color = ink, style = MapType.title)
            IconButton(actions.leave, Modifier.offset(x = 12.dp)) {
                Icon(painterResource(R.drawable.ic_map_close), stringResource(R.string.review_leave), tint = ink)
            }
        }
        if (step != null) Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            // Al volver de guardar una foto, TalkBack dice por cuál va.
            Text(stringResource(R.string.review_position, step.position, step.turns.size),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = ink, style = MapType.rowTitle)
            if (step.turns.size in 2..MAX_MOONS) TurnMoons(step)
        }
    }
}

/** Una luna por lunar: llena si sigue pendiente, casi nueva si ya tiene foto. El aro marca la actual. */
@Composable
private fun TurnMoons(step: UiState.Step) {
    val colors = LocalBodyMapColors.current
    Row(
        Modifier.background(colors.capsule, RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
        Arrangement.spacedBy(5.dp),
    ) {
        step.turns.forEachIndexed { index, done ->
            Canvas(Modifier.size(20.dp)) {
                drawMoon(center, 6.dp.toPx(), phase = if (done) 0.06f else 1f, due = !done, colors)
                if (index == step.position - 1) drawCircle(colors.moon, 9.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** El cuerpo acercado a la zona del lunar, con su luna. Sin situar se ve la zona; sin zona, el cuerpo. */
@Composable
private fun MoleFigure(mole: MappedMole, modifier: Modifier) {
    val region = mole.entry.bodyRegionId.takeIf { it != BodyRegionId.UNKNOWN }
    // Solo él: las lunas de los vecinos harían dudar de cuál toca.
    val only = remember(mole) { BodyMapSummary(mole.intervalDays, listOf(mole)) }
    BodyMap(only, region, mole.visibleSide, onZone = {}, labels = false, modifier, highlighted = setOf(mole.entry.id))
}

private val MappedMole.visibleSide: BodySide
    get() = if (entry.bodySide == BodySide.BACK) BodySide.BACK else BodySide.FRONT

@Composable
private fun StepPanel(mole: MappedMole, actions: ReviewActions) {
    val colors = LocalBodyMapColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        MolePhoto(mole.entry.imageReference, Modifier.size(96.dp).clip(RoundedCornerShape(20.dp)))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(moleName(mole), Modifier.semantics { heading() }, color = colors.panelInk, style = MapType.sheetTitle,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (mole.consultation != null) ConsultLine()
            Text(placeOf(mole), color = colors.panelInk, style = MapType.body)
            Text(lastPhoto(mole, sayDue = false), color = colors.panelSoft, style = MapType.body)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button({ actions.takePhoto(mole.entry) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.review_take_photo), style = MapType.button)
        }
        TextButton(actions.postpone, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.review_postpone), style = MapType.button)
        }
    }
}

@Composable
private fun placeOf(mole: MappedMole): String {
    val point = mole.point
    return if (point != null) placeName(mole.entry.bodyRegionId, point)
    else stringResource(regionName(mole.entry.bodyRegionId, mole.visibleSide))
}

/** Final de la revisión, carga o error. */
@Composable
private fun Message(state: UiState, actions: ReviewActions) {
    when (state) {
        is UiState.Step -> Unit
        UiState.Loading -> {
            // La lectura es local: el aviso solo aparece si de verdad tarda.
            var slow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(400); slow = true }
            if (slow) MessageText(stringResource(R.string.map_loading))
        }
        is UiState.Failed -> {
            MessageText(stringResource(R.string.map_load_error),
                stringResource(if (state.authentication) R.string.error_authentication else R.string.map_load_error_text))
            if (state.authentication) MainButton(R.string.review_back_to_body, actions.leave)
            else MainButton(R.string.list_retry, actions.retry)
        }
        is UiState.Finished -> {
            val left = state.postponed.size
            val reviewed = if (state.reviewed.isEmpty()) null else pluralStringResource(
                R.plurals.review_done, state.reviewed.size, state.reviewed.size, moleNames(state.reviewed))
            MoonIcon(if (left == 0) 0.06f else 1f, due = left > 0, size = 88.dp)
            if (left == 0) {
                val next = state.daysUntilNextReview
                MessageText(
                    stringResource(if (state.toConsult.isEmpty()) R.string.map_all_reviewed else R.string.map_photos_up_to_date),
                    reviewed, next?.let { pluralStringResource(R.plurals.map_next_review, it, it) })
                Consultations(state.toConsult, actions)
                MainButton(R.string.review_back_to_body, actions.leave)
            } else {
                MessageText(pluralStringResource(R.plurals.map_review_title, left, left), moleNames(state.postponed), reviewed)
                Consultations(state.toConsult, actions)
                Column {
                    MainButton(R.string.review_resume, actions.resume)
                    TextButton(actions.leave, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.review_back_to_body), style = MapType.button)
                    }
                }
            }
        }
    }
}

/** Lo que las fotos no resuelven, antes de irse. Cada una lleva a su lunar, donde se marca como atendida. */
@Composable
private fun Consultations(moles: List<MappedMole>, actions: ReviewActions) {
    if (moles.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (mole in moles) MoleConsultCard(mole) { actions.openMole(mole.entry.id) }
    }
}

@Composable
private fun MessageText(title: String, vararg lines: String?) {
    val colors = LocalBodyMapColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, color = colors.ink, style = MapType.sheetTitle)
        for (line in lines) if (line != null) Text(line, color = colors.ink, style = MapType.body)
    }
}

@Composable
private fun MainButton(label: Int, onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
    Text(stringResource(label), style = MapType.button)
}
