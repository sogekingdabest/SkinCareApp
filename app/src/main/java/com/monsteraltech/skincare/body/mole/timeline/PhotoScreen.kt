package com.monsteraltech.skincare.body.mole.timeline

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.AbcdeScoring
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.SavedResult
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.body.mole.MoleViewerViewModel.UiState
import com.monsteraltech.skincare.body.mole.error.ErrorHandler
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.SavedEvolution
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import com.monsteraltech.skincare.body.mole.photoDate
import java.util.Locale
import kotlin.math.roundToInt

internal class PhotoActions(
    val leave: () -> Unit, val retry: () -> Unit, val compare: () -> Unit, val saveValues: (UserAbcdeInput) -> Unit,
)

/** Una foto guardada, contada en el mismo orden que el resultado: el cambio, qué hacer y, plegadas, las cifras. */
@Composable
internal fun PhotoScreen(state: UiState, saving: Boolean, actions: PhotoActions) = BodyMapTheme {
    val colors = LocalBodyMapColors.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_FROM
        val photoHeight = if (wide) (maxHeight - 160.dp).coerceIn(220.dp, 480.dp) else 320.dp
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val top = insets.calculateTopPadding()
        val bottom = insets.calculateBottomPadding()
        Box(Modifier.fillMaxSize().background(colors.field)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            when {
                state !is UiState.Analysis -> Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom).verticalScroll(rememberScrollState())) {
                    ScreenHeader(null, null, actions.leave)
                    when (state) {
                        is UiState.Error -> FailureNotice(state.result.type == ErrorHandler.ErrorType.AUTHENTICATION_ERROR,
                            state.result.type == ErrorHandler.ErrorType.DATA_NOT_FOUND, actions.leave, actions.retry, R.string.photo_missing)
                        UiState.NoAnalysis -> FailureNotice(authentication = false, missing = true, actions.leave, actions.retry, R.string.photo_missing)
                        else -> LoadingNotice()
                    }
                }
                wide -> Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight().padding(top = top).verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
                        Photo(state, actions, Modifier.height(photoHeight))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp)
                        .background(colors.panel, RoundedCornerShape(topStart = 28.dp))
                        .padding(top = top).verticalScroll(rememberScrollState()).padding(bottom = bottom)) { Result(state, saving, actions) }
                }
                else -> Column(Modifier.fillMaxSize().padding(top = top).background(colors.panel).verticalScroll(rememberScrollState())) {
                    Column(Modifier.background(colors.field)) {
                        Photo(state, actions, Modifier.height(photoHeight))
                        Column(Modifier.fillMaxWidth().background(colors.panel, PANEL_SHAPE).padding(bottom = bottom)) { Result(state, saving, actions) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Photo(state: UiState.Analysis, actions: PhotoActions, modifier: Modifier) {
    val date = photoDate(state.data.createdAt) ?: stringResource(R.string.timeline_no_date)
    val description = stringResource(R.string.timeline_photo_from, date)
    ScreenHeader(date, moleTitle(state.mole.title), actions.leave)
    MolePhoto(state.data.imageUrl, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp).fillMaxWidth().then(modifier)
        .clip(RoundedCornerShape(20.dp)).semantics { contentDescription = description })
}

@Composable
private fun Result(state: UiState.Analysis, saving: Boolean, actions: PhotoActions) {
    val colors = LocalBodyMapColors.current
    val analysis = state.data
    val result = remember(analysis, state.isFirstPhoto) { SavedResult.of(analysis, state.isFirstPhoto) }
    Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(result.change.title, Modifier.semantics { heading() }, color = colors.panelInk, style = MapType.sheetTitle)
            Text(result.change.detail, color = colors.panelSoft, style = MapType.body)
        }
        result.advice?.let { AdviceBox(it, seenOn = Consultation.seenAt(analysis)?.let { seenAt -> photoDate(seenAt) }) }
        Text(stringResource(R.string.result_do_not_wait), color = colors.panelInk, style = MapType.body)
        if (analysis.description.isNotBlank())
            Text(stringResource(R.string.timeline_note, analysis.description), color = colors.panelSoft, style = MapType.body)
        if (state.analysisCount > 1) OutlinedButton(
            actions.compare, Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.action), border = BorderStroke(1.5.dp, colors.action),
        ) { Text(stringResource(R.string.photo_compare), style = MapType.button) }
        Column {
            Section(R.string.result_details_title) { Details(analysis) }
            HorizontalDivider(color = colors.rule)
            Section(R.string.user_abcde_title) { UserValues(analysis, saving, actions.saveValues) }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalBodyMapColors.current
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val state = stringResource(if (open) R.string.result_section_open else R.string.result_section_closed)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.semantics { stateDescription = state }.heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(title), Modifier.weight(1f), color = colors.action, style = MapType.button)
        Icon(painterResource(if (open) R.drawable.ic_result_collapse else R.drawable.ic_result_expand), contentDescription = null, tint = colors.action)
    }
    if (open) Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun Details(analysis: AnalysisData) {
    val scores = analysis.abcdeScores
    Text(stringResource(R.string.result_details_intro), color = LocalBodyMapColors.current.panelSoft, style = MapType.body)
    if (analysis.combinedScore > 0f) Value(R.string.result_combined_score, scoreOf100(analysis.combinedScore))
    if (analysis.aiProbability > 0f) Value(R.string.result_ai_score, scoreOf100(analysis.aiProbability))
    if (scores.hasValues) {
        Value(R.string.result_asymmetry, score(scores.asymmetryScore, AbcdeScoring.ASYMMETRY_MAX))
        Value(R.string.result_border, score(scores.borderScore, AbcdeScoring.BORDER_MAX))
        Value(R.string.result_color, score(scores.colorScore, AbcdeScoring.COLOR_MAX))
        Value(R.string.result_diameter, scores.diameterScore?.let { score(it, AbcdeScoring.DIAMETER_MAX) }
            ?: stringResource(R.string.analysis_diameter_not_measured))
        when (val evolution = SavedEvolution.of(analysis)) {
            is SavedEvolution.Measured -> Value(R.string.result_evolution, score(evolution.score, AbcdeScoring.EVOLUTION_MAX))
            is SavedEvolution.NotComparable -> Value(R.string.result_evolution, stringResource(R.string.analysis_evolution_not_comparable))
            SavedEvolution.NotRequested -> Unit
        }
        Value(R.string.result_abcde_total, score(scores.totalScore, AbcdeScoring.BASE_MAX))
    }
    CriteriaButton()
}

/** Lo que el usuario apuntó de esta foto; si no apuntó nada, puede hacerlo ahora. */
@Composable
private fun UserValues(analysis: AnalysisData, saving: Boolean, save: (UserAbcdeInput) -> Unit) {
    val colors = LocalBodyMapColors.current
    val scores = analysis.abcdeScores
    val savedValues = remember(analysis) { UserAbcdeInput.fromMetadata(analysis.analysisMetadata) }
    if (savedValues != null) {
        Value(R.string.result_asymmetry, score(savedValues.asymmetry, AbcdeScoring.ASYMMETRY_MAX))
        Value(R.string.result_border, score(savedValues.border, AbcdeScoring.BORDER_MAX))
        Value(R.string.result_color, score(savedValues.color, AbcdeScoring.COLOR_MAX))
        Value(R.string.result_diameter, score(savedValues.diameter, AbcdeScoring.DIAMETER_MAX))
        Value(R.string.result_evolution, score(savedValues.evolution, AbcdeScoring.EVOLUTION_MAX))
        Totals(scores, savedValues)
        return
    }
    var asymmetry by rememberSaveable { mutableFloatStateOf(0f) }
    var border by rememberSaveable { mutableFloatStateOf(0f) }
    var color by rememberSaveable { mutableFloatStateOf(0f) }
    var diameter by rememberSaveable { mutableFloatStateOf(0f) }
    var evolution by rememberSaveable { mutableFloatStateOf(0f) }
    val values = UserAbcdeInput(asymmetry, border, color, diameter, evolution)
    Text(stringResource(R.string.user_abcde_description), color = colors.panelInk, style = MapType.body)
    CriterionSlider(R.string.result_asymmetry, asymmetry, AbcdeScoring.ASYMMETRY_MAX) { asymmetry = it }
    CriterionSlider(R.string.result_border, border, AbcdeScoring.BORDER_MAX) { border = it }
    CriterionSlider(R.string.result_color, color, AbcdeScoring.COLOR_MAX) { color = it }
    CriterionSlider(R.string.result_diameter, diameter, AbcdeScoring.DIAMETER_MAX) { diameter = it }
    CriterionSlider(R.string.result_evolution, evolution, AbcdeScoring.EVOLUTION_MAX) { evolution = it }
    Totals(scores, values)
    CriteriaButton()
    Button({ save(values) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !saving) {
        Text(stringResource(if (saving) R.string.user_abcde_saving else R.string.user_abcde_save), style = MapType.button)
    }
}

/** Los dos totales en la misma escala; el de la app solo si lo calculó. */
@Composable
private fun Totals(scores: ABCDEScores, values: UserAbcdeInput) {
    Value(R.string.photo_your_total, score(values.totalComparableTo(scores.diameterScore), AbcdeScoring.BASE_MAX))
    if (scores.hasValues) Value(R.string.photo_app_total, score(scores.totalScore, AbcdeScoring.BASE_MAX))
}

@Composable
private fun CriterionSlider(@StringRes label: Int, value: Float, max: Float, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    val shown = score(value, max)
    Column {
        Value(label, shown)
        // De décima en décima, como se muestra.
        Slider(value, { onChange((it * 10).roundToInt() / 10f) }, Modifier.fillMaxWidth().semantics { contentDescription = name; stateDescription = shown },
            valueRange = 0f..max, colors = sliderColors())
    }
}

@Composable
private fun CriteriaButton() {
    val colors = LocalBodyMapColors.current
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.result_criteria_info), style = MapType.button) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.photo_understood)) } },
        title = { Text(stringResource(R.string.abcde_info_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                for ((title, content) in CRITERIA) Column {
                    Text(stringResource(title), style = MapType.rowTitle)
                    Text(stringResource(content), style = MapType.body)
                }
            }
        },
        containerColor = colors.panel, titleContentColor = colors.panelInk, textContentColor = colors.panelInk,
    )
}

private val CRITERIA = listOf(
    R.string.abcde_asymmetry_info_title to R.string.abcde_asymmetry_info_content,
    R.string.abcde_border_info_title to R.string.abcde_border_info_content,
    R.string.abcde_color_info_title to R.string.abcde_color_info_content,
    R.string.abcde_diameter_info_title to R.string.abcde_diameter_info_content,
    R.string.abcde_evolution_info_title to R.string.abcde_evolution_info_content,
)

@Composable
private fun Value(@StringRes label: Int, value: String) {
    val colors = LocalBodyMapColors.current
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label), Modifier.weight(1f), color = colors.panelInk, style = MapType.body)
        Text(value, color = colors.panelInk, style = MapType.zone)
    }
}

/** Los registros más antiguos no guardaron estas puntuaciones. */
private val ABCDEScores.hasValues get() = totalScore > 0f || asymmetryScore > 0f || borderScore > 0f || colorScore > 0f

@Composable
private fun scoreOf100(fraction: Float) = stringResource(R.string.result_score_of_100, decimal(fraction * 100))

private fun score(value: Float, max: Float) = "${decimal(value)}/${if (max % 1f == 0f) max.toInt().toString() else decimal(max)}"

private fun decimal(value: Float) = String.format(Locale.getDefault(), "%.1f", value)
