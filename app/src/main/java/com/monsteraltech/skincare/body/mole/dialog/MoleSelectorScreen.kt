package com.monsteraltech.skincare.body.mole.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.map.BodyMapTheme
import com.monsteraltech.skincare.body.map.ConsultLine
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.body.map.fitsPinnedButton
import com.monsteraltech.skincare.body.mole.MoleListViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleListPage
import com.monsteraltech.skincare.body.mole.photoDate
import com.monsteraltech.skincare.body.mole.timeline.FailureNotice
import com.monsteraltech.skincare.body.mole.timeline.LoadingNotice
import com.monsteraltech.skincare.body.mole.timeline.moleTitle
import com.monsteraltech.skincare.body.presentation.BodyRegions
import java.time.Instant

private val SIDES = 20.dp

internal class MoleSelectorActions(
    val search: (String) -> Unit,
    val choose: (MoleListEntry) -> Unit,
    val createNew: () -> Unit,
    val loadMore: () -> Unit,
    val retry: () -> Unit,
    val leave: () -> Unit,
)

/**
 * Los lunares en los que se puede guardar la foto. Solo el título queda fijo; el buscador se desplaza
 * con la lista para que, con letra grande, siempre se vea al menos un lunar entero.
 *
 * @param initialQuery lo que ya se estaba buscando si la pantalla se ha recreado.
 */
@Composable
internal fun MoleSelectorScreen(state: UiState, initialQuery: String, actions: MoleSelectorActions) = BodyMapTheme {
    val colors = LocalBodyMapColors.current
    val title = stringResource(R.string.mole_selector_title)
    var query by remember { mutableStateOf(initialQuery) }
    // Buscar y cargar más pasan por Loading: sin la última lista, parpadearía y volvería arriba.
    var last by remember { mutableStateOf<UiState.Ready?>(null) }
    if (state is UiState.Ready) last = state
    val found = last
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.panel).windowInsetsPadding(WindowInsets.safeDrawing).semantics { paneTitle = title },
        Alignment.TopCenter,
    ) {
        // Descontado el teclado: al escribir, el botón fijo le quitaría el sitio a lo encontrado.
        val pinButton = fitsPinnedButton(maxHeight)
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            Row(Modifier.padding(horizontal = SIDES, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.panelInk, style = MapType.sheetTitle)
                IconButton(actions.leave, Modifier.offset(x = 12.dp)) {
                    Icon(painterResource(R.drawable.ic_map_close), stringResource(R.string.mole_selector_cancel), tint = colors.panelInk)
                }
            }
            when {
                state is UiState.Failed -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    FailureNotice(state.authentication, missing = false, actions.leave, actions.retry)
                }
                found == null -> LoadingNotice()
                else -> {
                    val moles = found.page
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = SIDES, end = SIDES, bottom = 12.dp)) {
                        if (moles.totalCount > 0) item("search") {
                            SearchField(query) { query = it; actions.search(it) }
                            MatchCount(moles, searching = found.query.isNotBlank())
                        } else item("empty") {
                            Text(stringResource(R.string.mole_selector_no_moles), Modifier.padding(vertical = 12.dp),
                                color = colors.panelInk, style = MapType.body)
                        }
                        items(moles.items, { it.id }) { MoleRow(it, it.id in moles.consultations, actions) }
                        if (moles.hasMore) item("more") {
                            TextButton(actions.loadMore, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.list_load_more, moles.items.size, moles.matchingCount),
                                    style = MapType.button, textAlign = TextAlign.Center)
                            }
                        }
                        if (!pinButton) item("new") { NewMoleButton(actions) }
                    }
                    if (pinButton) NewMoleButton(actions, Modifier.padding(horizontal = SIDES))
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val colors = LocalBodyMapColors.current
    val focus = LocalFocusManager.current
    OutlinedTextField(
        query, onQuery, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.mole_selector_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton({ onQuery("") }) {
                Icon(painterResource(R.drawable.ic_map_close), stringResource(R.string.mole_selector_clear_search))
            }
        }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions { focus.clearFocus() },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.panelSoft),
    )
}

@Composable
private fun MatchCount(page: MoleListPage, searching: Boolean) {
    val total = pluralStringResource(R.plurals.map_mole_count, page.totalCount, page.totalCount)
    // Quien no ve la lista se entera así de lo que ha encontrado al escribir.
    Text(
        if (searching) stringResource(R.string.mole_selector_matches, page.matchingCount, total) else total,
        Modifier.padding(top = 8.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = LocalBodyMapColors.current.panelSoft, style = MapType.body,
    )
}

@Composable
private fun MoleRow(mole: MoleListEntry, consultationPending: Boolean, actions: MoleSelectorActions) {
    val colors = LocalBodyMapColors.current
    HorizontalDivider(color = colors.rule)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { actions.choose(mole) }
            .heightIn(min = 80.dp)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MolePhoto(mole.imageReference, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Text(moleTitle(mole.title), color = colors.panelInk, style = MapType.rowTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (consultationPending) ConsultLine()
            // La misma palabra que encuentra el buscador.
            Text(BodyRegions.label(LocalContext.current, mole.bodyRegionId, mole.bodySide, mole.bodyPart), color = colors.panelInk, style = MapType.body)
            Text(photos(mole), color = colors.panelSoft, style = MapType.body)
            if (mole.description.isNotBlank()) Text(
                mole.description, color = colors.panelSoft, style = MapType.body, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun photos(mole: MoleListEntry): String {
    val count = pluralStringResource(R.plurals.map_photo_count, mole.analysisCount, mole.analysisCount)
    val last = mole.lastAnalysisAtEpochMillis?.let { photoDate(Instant.ofEpochMilli(it)) } ?: return count
    // Con espacios fijos: si la línea no cabe, que la fecha baje entera.
    return stringResource(R.string.mole_selector_last_photo, count, last.replace(' ', '\u00A0'))
}

@Composable
private fun NewMoleButton(actions: MoleSelectorActions, modifier: Modifier = Modifier) =
    OutlinedButton(
        actions.createNew, modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 52.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalBodyMapColors.current.action),
        border = BorderStroke(1.5.dp, LocalBodyMapColors.current.action),
    ) { Text(stringResource(R.string.save_as_new_mole), style = MapType.button, textAlign = TextAlign.Center) }
