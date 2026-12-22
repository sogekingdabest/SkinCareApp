package com.monsteraltech.skincare.body.map

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.map.BodyMapViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.presentation.BodyRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BodyMapScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<UiState>(UiState.Loading)
    private var openZone by mutableStateOf<BodyRegionId?>(null)
    private val calls = mutableListOf<String>()

    @Test fun everyZoneIsDrawnInItsPlaceAndMissedTouchesAreIgnored() {
        assertEquals(BodyRegions.selectable.map { it.id }.toSet(), BodyFigure.zones.map { it.region }.toSet())
        for (zone in BodyFigure.zones) assertEquals(zone.region, BodyFigure.zoneAt(zone.moon, slop = 0f))
        // Un toque justo fuera del brazo derecho, que está a la izquierda del dibujo, aún cuenta.
        assertEquals(BodyRegionId.RIGHT_ARM, BodyFigure.zoneAt(Offset(38f, 263f), slop = 24f))
        assertNull(BodyFigure.zoneAt(Offset(38f, 263f), slop = 0f))
        assertNull(BodyFigure.zoneAt(Offset(20f, 60f), slop = 24f))
    }

    @Test fun eachZoneIsAButtonThatSaysItsNameCountAndPendingMoles() {
        show(ready(mole("Junto al ombligo", 9, BodyRegionId.TORSO), mole("Costado", 1, BodyRegionId.TORSO)))
        val torso = compose.onNode(hasText("Torso") and hasClickAction())
        torso.assertTextContains("2 lunares")
        torso.assertTextContains("1 por revisar")
        compose.onNode(hasText("Cabeza") and hasClickAction()).assertTextContains("Sin lunares")
        torso.performClick()
        compose.onNodeWithText("2 lunares, 1 por revisar").assertIsDisplayed()
        compose.onNodeWithText("Última foto hace 9 días · Toca revisar").assertIsDisplayed()
        compose.onNodeWithText("Última foto ayer").assertIsDisplayed()
        compose.onNodeWithText("Costado").performClick()
        compose.onNodeWithText("Añadir otro lunar aquí").performClick()
        assertEquals(listOf("mole:Costado", "add:TORSO"), calls)
    }

    @Test fun reviewOpensTheZoneOfTheMostOverdueMole() {
        show(ready(mole("Codo", 8, BodyRegionId.LEFT_ARM), mole("Muslo", 30, BodyRegionId.RIGHT_LEG)))
        compose.onNodeWithText("2 lunares por revisar").assertIsDisplayed()
        compose.onNodeWithText("Muslo y Codo").assertIsDisplayed()
        compose.onNodeWithText("Revisar").performClick()
        compose.runOnIdle { assertEquals(BodyRegionId.RIGHT_LEG, openZone) }
    }

    @Test fun backAndTheCloseButtonReturnToTheWholeBody() {
        show(ready(mole("Sien", 2, BodyRegionId.HEAD)))
        repeat(2) { attempt ->
            compose.onNode(hasText("Cabeza") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("Volver al cuerpo entero").assertIsDisplayed()
            if (attempt == 0) compose.onNodeWithContentDescription("Volver al cuerpo entero").performClick()
            else compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle { assertNull(openZone) }
            compose.onNodeWithText("Todo revisado").assertIsDisplayed()
        }
    }

    @Test fun nothingPendingAndFirstUseHaveNoReviewButton() {
        show(ready(mole("Sien", 2, BodyRegionId.HEAD)))
        compose.onNodeWithText("La próxima revisión es en 5 días.").assertIsDisplayed()
        compose.onNodeWithText("Revisar").assertDoesNotExist()
        state = ready()
        compose.onNodeWithText("Empieza por un lunar").assertIsDisplayed()
        compose.onNodeWithText("Revisar").assertDoesNotExist()
    }

    @Test fun molesWithoutAZoneStayReachable() {
        show(ready(mole("Antiguo", 40, BodyRegionId.UNKNOWN)))
        compose.onNodeWithText("Ver 1 lunar sin zona").performClick()
        compose.onNodeWithText("Antiguo").assertIsDisplayed()
        compose.onNodeWithText("Añadir otro lunar aquí").assertDoesNotExist()
    }

    @Test fun aFailedReadOffersRetryButAMissingSessionDoesNot() {
        show(UiState.Failed(authentication = false))
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(listOf("retry"), calls)
        state = UiState.Failed(authentication = true)
        compose.onNodeWithText("Reintentar").assertDoesNotExist()
    }

    @Test fun withLargeTextTheZonesBecomeAListAndTheZoneFillsTheScreen() {
        show(ready(mole("Muslo", 30, BodyRegionId.RIGHT_LEG)), fontScale = 2f)
        val leg = compose.onNode(hasText("Pierna derecha") and hasClickAction())
        leg.performScrollTo().assertTextContains("1 por revisar")
        leg.performClick()
        compose.onNodeWithText("Muslo").assertIsDisplayed()
        compose.onNode(hasContentDescription("Cuerpo visto de frente")).assertDoesNotExist()
    }

    @Test fun whenLittleTextFitsTheAddButtonIsAtTheEndOfTheListInsteadOfCoveringIt() {
        show(ready(*Array(9) { mole("Lunar $it", it, BodyRegionId.TORSO) }), fontScale = 3f)
        compose.runOnIdle { openZone = BodyRegionId.TORSO }
        compose.onNodeWithText("Añadir otro lunar aquí").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Añadir otro lunar aquí"))
        compose.onNodeWithText("Añadir otro lunar aquí").performClick()
        assertEquals(listOf("add:TORSO"), calls)
    }

    private fun show(initial: UiState, fontScale: Float = 1f) {
        state = initial
        val actions = BodyMapActions(
            openZone = { openZone = it },
            zone = ZoneActions(
                close = { openZone = null },
                openMole = { calls += "mole:$it" },
                addMole = { calls += "add:$it" },
                search = { calls += "search:$it" },
            ),
            retry = { calls += "retry" },
            showDisclaimer = { calls += "disclaimer" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                BodyMapScreen(state, openZone, actions)
            }
        }
    }

    private fun ready(vararg moles: MappedMole) =
        UiState.Ready(BodyMapSummary(INTERVAL, moles.sortedByDescending { it.daysSincePhoto }))

    private fun mole(title: String, daysAgo: Int, region: BodyRegionId) =
        MappedMole(MoleListEntry(title, title, "", "", "", "", "", 1, 0, 0, region), daysAgo, INTERVAL)

    private companion object { const val INTERVAL = 7 }
}
