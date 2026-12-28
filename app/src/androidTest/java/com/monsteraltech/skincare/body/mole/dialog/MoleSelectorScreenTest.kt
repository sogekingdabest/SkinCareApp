package com.monsteraltech.skincare.body.mole.dialog

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.MoleListViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleListPage
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoleSelectorScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<UiState>(UiState.Loading)
    private val calls = mutableListOf<String>()

    @Test fun eachMoleSaysItsZoneItsPhotosAndItsPendingConsultation() {
        show(ready(mole("Sien", BodyRegionId.HEAD, photos = 3, note = "Cerca de la ceja"), mole("", BodyRegionId.UNKNOWN), pending = setOf("Sien")))
        compose.onNodeWithText("2 lunares").assertIsDisplayed()
        row("Sien").assertTextContains("Consulta pendiente").assertTextContains("Cabeza")
            .assertTextContains(lastPhoto("3 fotos")).assertTextContains("Cerca de la ceja")
        row("Lunar sin nombre").assertTextContains(lastPhoto("1 foto")).performClick()
        row("Sien").performClick()
        compose.onNodeWithText("Guardar como nuevo lunar").performClick()
        compose.onNodeWithContentDescription("Cancelar").performClick()
        assertEquals(listOf("choose:", "choose:Sien", "new", "leave"), calls)
    }

    @Test fun eachZoneIsCalledAsInTheBodyMap() {
        val old = MoleListEntry("Antiguo", "Antiguo", "", "Hombro", "", "", "", 1, 0, null)
        show(ready(mole("Ombligo", BodyRegionId.TORSO), mole("Escápula", BodyRegionId.TORSO, side = BodySide.BACK),
            mole("Sin situar", BodyRegionId.UNKNOWN), old))
        row("Ombligo").assertTextContains("Torso")
        row("Escápula").assertTextContains("Espalda")
        row("Sin situar").assertTextContains("Sin zona")
        // Lo que se escribió al guardarlo dice más que «Sin zona».
        row("Antiguo").assertTextContains("Hombro")
    }

    @Test fun withLargeTextOnASmallPhoneAWholeMoleFitsAndNothingIsLost() {
        val name = "Escápula izquierda, junto al tirante"
        show(ready(mole(name, BodyRegionId.TORSO, photos = 12), mole("Codo"), pending = setOf(name)), fontScale = 2f)
        compose.onNodeWithContentDescription("Cancelar").assertIsDisplayed()
        val shown = row(name).assertIsDisplayed().fetchSemanticsNode()
        assertEquals("La fila sale cortada", shown.size.height.toFloat(), shown.boundsInRoot.height, 1f)
        // Fijo abajo le quitaría el sitio a la lista: aquí va al final de ella.
        compose.onNodeWithText("Guardar como nuevo lunar").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Guardar como nuevo lunar"))
        compose.onNodeWithText("Guardar como nuevo lunar").performClick()
        assertEquals(listOf("new"), calls)
    }

    @Test fun searchingKeepsTheListUntilTheMatchesArrive() {
        show(ready(mole("Codo"), mole("Muslo")))
        compose.onNode(hasSetTextAction()).performTextInput("mus")
        state = UiState.Loading
        row("Codo").assertIsDisplayed()
        state = ready(mole("Muslo"), total = 2, query = "mus")
        compose.onNodeWithText("1 de 2 lunares").assertIsDisplayed()
        row("Codo").assertDoesNotExist()
        state = ready(total = 2, query = "mus")
        compose.onNodeWithText("0 de 2 lunares").assertIsDisplayed()
        compose.onNodeWithContentDescription("Limpiar búsqueda").performClick()
        compose.onNodeWithContentDescription("Limpiar búsqueda").assertDoesNotExist()
        assertEquals(listOf("search:mus", "search:"), calls)
    }

    @Test fun longListsLoadInParts() {
        show(ready(mole("Codo"), total = 60, matching = 60))
        compose.onNodeWithText("Cargar más (1 de 60)").performClick()
        assertEquals(listOf("more"), calls)
    }

    @Test fun withoutMolesThereIsNothingToSearchAndAFailureCanBeRetried() {
        show(ready())
        compose.onNodeWithText("Aún no tienes lunares guardados.").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Guardar como nuevo lunar").assertIsDisplayed()
        state = UiState.Failed(authentication = false)
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(listOf("retry"), calls)
    }

    /** La fecha va unida para que no se parta entre dos líneas. */
    private fun lastPhoto(count: String) = "$count · " + "Última: 26 dic 2026".replace(' ', '\u00A0')

    private fun row(title: String) = compose.onNode(hasText(title) and hasText("foto", substring = true) and hasClickAction())

    /** El tamaño es el de un móvil pequeño, sea cual sea el dispositivo de la prueba. */
    private fun show(initial: UiState, fontScale: Float = 1f) {
        state = initial
        val actions = MoleSelectorActions(
            search = { calls += "search:$it" }, choose = { calls += "choose:${it.title}" }, createNew = { calls += "new" },
            loadMore = { calls += "more" }, retry = { calls += "retry" }, leave = { calls += "leave" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.requiredSize(360.dp, 640.dp)) { MoleSelectorScreen(state, "", actions) }
            }
        }
    }

    private fun ready(
        vararg moles: MoleListEntry, total: Int = moles.size, matching: Int = moles.size, query: String = "", pending: Set<String> = emptySet(),
    ) = UiState.Ready(MoleListPage(moles.toList(), matching, total, pending.associateWith {
        Consultation("foto", Instant.EPOCH, Advice(NextStep.CONSULT_SOON), null, listOf("foto"))
    }), query)

    private fun mole(title: String, region: BodyRegionId = BodyRegionId.LEFT_ARM, photos: Int = 1, note: String = "",
        side: BodySide = BodySide.UNSPECIFIED) = MoleListEntry(
        title, title, note, "", "", "", "", photos, 0, Instant.parse("2026-12-26T12:00:00Z").toEpochMilli(), region, side)
}
