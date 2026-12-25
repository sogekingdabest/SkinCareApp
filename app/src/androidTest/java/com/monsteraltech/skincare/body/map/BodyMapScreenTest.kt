package com.monsteraltech.skincare.body.map

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyMapViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.presentation.BodyRegions
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BodyMapScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<UiState>(UiState.Loading)
    private var openZone by mutableStateOf<BodyRegionId?>(null)
    private var side by mutableStateOf(BodySide.FRONT)
    private val calls = mutableListOf<String>()

    @Test fun everyZoneIsDrawnInItsPlaceAndMissedTouchesAreIgnored() {
        assertEquals(BodyRegions.selectable.map { it.id }.toSet(), BodyFigure.zones.map { it.region }.toSet())
        for (zone in BodyFigure.zones) assertEquals(zone.region, BodyFigure.zoneAt(zone.center, 0f, BodySide.FRONT))
        // Un toque justo fuera del brazo derecho, que está a la izquierda del dibujo, aún cuenta.
        assertEquals(BodyRegionId.RIGHT_ARM, BodyFigure.zoneAt(Offset(38f, 263f), 24f, BodySide.FRONT))
        assertNull(BodyFigure.zoneAt(Offset(38f, 263f), 0f, BodySide.FRONT))
        assertNull(BodyFigure.zoneAt(Offset(20f, 60f), 24f, BodySide.FRONT))
    }

    @Test fun fromBehindArmsAndLegsSwapSidesInTheDrawing() {
        assertEquals(BodyRegionId.LEFT_ARM, BodyFigure.zoneAt(Offset(68f, 263f), 0f, BodySide.BACK))
        assertEquals(BodyRegionId.RIGHT_LEG, BodyFigure.zoneAt(Offset(185f, 520f), 0f, BodySide.BACK))
        assertEquals(BodyRegionId.TORSO, BodyFigure.zoneAt(Offset(150f, 262f), 0f, BodySide.BACK))
        for (region in BodyRegions.selectable.map { it.id }) for (side in listOf(BodySide.FRONT, BodySide.BACK)) {
            val center = BodyFigure.zone(region, side)!!.center
            assertEquals(region, BodyFigure.zoneAt(center, 0f, side))
            // Ida y vuelta por las coordenadas guardadas, que no dependen del tamaño del dibujo.
            val stored = BodyFigure.pointAt(center, side)
            assertTrue((BodyFigure.offsetOf(stored) - center).getDistance() < 0.01f)
        }
    }

    @Test fun aMarkOutsideTheAllowedZoneMovesToItsEdgeOrIsIgnored() {
        val torso = BodyFigure.zone(BodyRegionId.TORSO, BodySide.FRONT)!!
        val outside = Offset(150f, 140f) // En el cuello, que es de la cabeza.
        assertTrue(torso.contains(BodyFigure.nearest(outside, 30f, BodyRegionId.TORSO, BodySide.FRONT)!!))
        assertNull(BodyFigure.nearest(outside, 5f, BodyRegionId.TORSO, BodySide.FRONT))
        assertEquals(outside, BodyFigure.nearest(outside, 30f, null, BodySide.FRONT))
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
        assertEquals(listOf("mole:Costado", "add:TORSO:FRONT"), calls)
    }

    @Test fun reviewStartsTheChainedReviewOfTheDueMoles() {
        show(ready(mole("Codo", 8, BodyRegionId.LEFT_ARM), mole("Muslo", 30, BodyRegionId.RIGHT_LEG)))
        compose.onNodeWithText("2 lunares por revisar").assertIsDisplayed()
        compose.onNodeWithText("Muslo y Codo").assertIsDisplayed()
        compose.onNodeWithText("Revisar").performClick()
        compose.runOnIdle { assertEquals(listOf("review") to null, calls to openZone) }
    }

    @Test fun aPendingConsultationIsAnnouncedInThePanelTheZoneAndTheList() {
        val scapula = mole("Escápula", 1, BodyRegionId.TORSO, BodyPoint(BodySide.FRONT, 0.4, 0.2), NextStep.CONSULT_SOON)
        show(ready(mole("Ombligo", 30, BodyRegionId.TORSO), scapula))
        compose.onNodeWithText("1 lunar por revisar").assertIsDisplayed()
        compose.onNode(hasText("1 consulta pendiente") and hasText("Escápula")).assertIsDisplayed().performClick()
        assertEquals(listOf("mole:Escápula"), calls)
        compose.onNode(hasText("Torso") and hasClickAction() and hasContentDescription("1 consulta pendiente"))
            .assertIsDisplayed().performClick()
        compose.onNodeWithText("2 lunares, 1 por revisar, 1 consulta pendiente").assertIsDisplayed()
        // Va antes que el que lleva un mes sin foto.
        val pending = compose.onNode(hasText("Escápula") and hasText("Consulta pendiente") and hasClickAction())
        val other = compose.onNode(hasText("Ombligo") and hasClickAction())
        assertTrue(pending.getBoundsInRoot().bottom <= other.getBoundsInRoot().top)
        compose.onNode(hasText("Ombligo") and hasText("Consulta pendiente")).assertDoesNotExist()
        // Con las fotos al día no se dice «todo revisado» hasta que se marca como atendida.
        compose.runOnIdle { openZone = null; state = ready(scapula) }
        compose.onNodeWithText("Tus fotos están al día").assertIsDisplayed()
        compose.onNodeWithText("Todo revisado").assertDoesNotExist()
        compose.runOnIdle { state = ready(scapula.copy(consultation = null)) }
        compose.onNodeWithText("1 consulta pendiente").assertDoesNotExist()
        compose.onNodeWithText("1 consulta").assertDoesNotExist()
        compose.onNodeWithText("Todo revisado").assertIsDisplayed()
    }

    @Test fun severalPendingConsultationsLeadToTheZoneOfTheMostUrgent() {
        show(ready(
            mole("Codo", 9, BodyRegionId.LEFT_ARM, consult = NextStep.CONSULT),
            mole("Escápula", 1, BodyRegionId.TORSO, BodyPoint(BodySide.BACK, 0.4, 0.2), NextStep.CONSULT_NOW),
        ))
        compose.onNode(hasText("2 consultas pendientes") and hasText("Escápula y Codo")).performClick()
        compose.runOnIdle { assertEquals(BodyRegionId.TORSO to BodySide.BACK, openZone to side) }
        compose.onNode(hasText("Escápula") and hasText("Consulta pendiente")).assertIsDisplayed()
        assertTrue(calls.isEmpty())
    }

    @Test fun withLargeTextThePendingConsultationsStayReachable() {
        show(ready(mole("Codo", 1, BodyRegionId.LEFT_ARM, consult = NextStep.CONSULT)), fontScale = 2f)
        compose.onNode(hasText("1 consulta pendiente") and hasText("Codo")).performScrollTo().performClick()
        assertEquals(listOf("mole:Codo"), calls)
        compose.onNode(hasText("Brazo izquierdo") and hasContentDescription("1 consulta pendiente")).performScrollTo().assertIsDisplayed()
    }

    @Test fun theSelectorAnnouncesPendingMolesOnTheOtherSideAndTurnsTheBody() {
        show(ready(
            mole("Escápula", 9, BodyRegionId.TORSO, BodyPoint(BodySide.BACK, 0.4, 0.2)),
            mole("Ombligo", 1, BodyRegionId.TORSO, BodyPoint(BodySide.FRONT, 0.5, 0.4)),
            mole("Codo", 2, BodyRegionId.RIGHT_ARM),
        ))
        compose.onNodeWithContentDescription("Cuerpo visto por delante, 1 lunar situado").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delante").assertIsSelected()
        compose.onNode(hasText("Torso") and hasClickAction()).assertTextContains("1 lunar")
        compose.onNodeWithContentDescription("Detrás, 1 por revisar").assertIsNotSelected().performClick()
        compose.onNodeWithContentDescription("Cuerpo visto por detrás, 1 lunar situado").assertIsDisplayed()
        compose.onNodeWithContentDescription("Detrás").assertIsSelected()
        compose.onNode(hasText("Torso") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("Espalda") and hasClickAction()).assertTextContains("1 por revisar")
        // El que no tiene lado se ve en las dos vistas, y su brazo ha pasado a la derecha del dibujo.
        val right = compose.onNode(hasText("Brazo derecho") and hasClickAction()).assertTextContains("1 lunar").getBoundsInRoot()
        val left = compose.onNode(hasText("Brazo izquierdo") and hasClickAction()).getBoundsInRoot()
        assertTrue(right.left > left.right)
    }

    @Test fun anOpenZoneOffersItsMolesFromTheOtherSide() {
        show(ready(mole("Escápula", 1, BodyRegionId.TORSO, BodyPoint(BodySide.BACK, 0.4, 0.2))))
        compose.onNode(hasText("Torso") and hasClickAction()).performClick()
        compose.onNodeWithText("Escápula").assertDoesNotExist()
        compose.onNodeWithText("Ver 1 lunar por detrás").performClick()
        compose.onNodeWithText("Escápula").assertIsDisplayed()
        compose.onNodeWithText("Añadir otro lunar aquí").performClick()
        assertEquals(listOf("add:TORSO:BACK"), calls)
    }

    @Test fun unplacedMolesSayItAndCanBePlacedFromTheirZone() {
        show(ready(mole("Codo", 3, BodyRegionId.LEFT_ARM), mole("Sien", 1, BodyRegionId.HEAD, BodyPoint(BodySide.FRONT, 0.5, 0.05))))
        // Solo se dibuja el que tiene punto: al otro no se le inventa un sitio.
        compose.onNodeWithContentDescription("Cuerpo visto por delante, 1 lunar situado").assertIsDisplayed()
        compose.onNodeWithText("Situar 1 lunar en el cuerpo").performClick()
        compose.runOnIdle { assertEquals(BodyRegionId.LEFT_ARM, openZone) }
        compose.onNodeWithText("1 foto · Sin situar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Situar Codo en el cuerpo").performClick()
        assertEquals(listOf("place:Codo"), calls)
        compose.runOnIdle { openZone = BodyRegionId.HEAD }
        compose.onNodeWithText("1 foto").assertIsDisplayed()
        compose.onNodeWithText("Situar").assertDoesNotExist()
    }

    @Test fun touchingAMoonInAnOpenZoneBringsItsMoleToTheList() {
        // Lo bastante separados para que cada uno tenga su propia luna.
        val spots = List(12) {
            mole("Lunar $it", 12 - it, BodyRegionId.TORSO, BodyPoint(BodySide.FRONT, 0.32 + 0.18 * (it % 3), 0.2 + 0.08 * (it / 3)))
        }
        show(ready(*spots.toTypedArray()))
        compose.runOnIdle { openZone = BodyRegionId.TORSO }
        compose.onNodeWithText("Lunar 11").assertDoesNotExist()
        val density = compose.activity.resources.displayMetrics.density
        // Se busca su luna por la pantalla: el encuadre depende del móvil.
        val figure = compose.onNodeWithContentDescription("Cuerpo visto por delante, 12 lunares situados")
        val sheetTop = compose.onNodeWithContentDescription("Volver al cuerpo entero").getBoundsInRoot().top.value * density
        val area = figure.fetchSemanticsNode().boundsInRoot
        val visible = Rect(0f, 0f, area.width, sheetTop - area.top - 14 * density)
        val placement = FigurePlacement.fit(BodyFigure.zone(BodyRegionId.TORSO, BodySide.FRONT)!!.view, visible, 1.7f * density)
        fun touchMoon() = figure.performTouchInput { click(placement.toScreen(BodyFigure.offsetOf(spots[11].point!!))) }
        touchMoon()
        compose.onNodeWithText("Lunar 11").assertIsDisplayed()
        // Tras bajar por la lista, tocar la misma luna vuelve a subirla.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Lunar 10"))
        compose.onNodeWithText("Lunar 11").assertDoesNotExist()
        touchMoon()
        compose.onNodeWithText("Lunar 11").assertIsDisplayed()
        assertEquals(BodyRegionId.TORSO, openZone)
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
        // Al situarlo recibe la zona del punto que se marque.
        compose.onNodeWithContentDescription("Situar Antiguo en el cuerpo").performClick()
        assertEquals(listOf("place:Antiguo"), calls)
        state = ready(mole("Antiguo", 40, BodyRegionId.LEFT_LEG, BodyPoint(BodySide.FRONT, 0.6, 0.7)))
        compose.onNodeWithText("Sin zona").assertDoesNotExist()
        compose.onNodeWithText("1 lunar por revisar").assertIsDisplayed()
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
        compose.onNode(hasContentDescription("Cuerpo visto por delante")).assertDoesNotExist()
        compose.onNodeWithContentDescription("Situar Muslo en el cuerpo").performScrollTo().performClick()
        assertEquals(listOf("place:Muslo"), calls)
    }

    @Test fun whenLittleTextFitsTheAddButtonIsAtTheEndOfTheListInsteadOfCoveringIt() {
        show(ready(*Array(9) { mole("Lunar $it", it, BodyRegionId.TORSO) }), fontScale = 3f)
        compose.runOnIdle { openZone = BodyRegionId.TORSO }
        compose.onNodeWithText("Añadir otro lunar aquí").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Añadir otro lunar aquí"))
        compose.onNodeWithText("Añadir otro lunar aquí").performClick()
        assertEquals(listOf("add:TORSO:FRONT"), calls)
    }

    private fun show(initial: UiState, fontScale: Float = 1f) {
        state = initial
        val actions = BodyMapActions(
            openZone = { region, toSide -> openZone = region; if (toSide != BodySide.UNSPECIFIED) side = toSide },
            zone = ZoneActions(
                close = { openZone = null },
                openMole = { calls += "mole:$it" },
                placeMole = { calls += "place:$it" },
                addMole = { region, fromSide -> calls += "add:$region:$fromSide" },
                search = { calls += "search:$it" },
                showSide = { side = it },
            ),
            review = { calls += "review" },
            retry = { calls += "retry" },
            showDisclaimer = { calls += "disclaimer" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                BodyMapScreen(state, openZone, side, actions)
            }
        }
    }

    private fun ready(vararg moles: MappedMole) =
        UiState.Ready(BodyMapSummary(INTERVAL, moles.sortedByDescending { it.daysSincePhoto }))

    private fun mole(
        title: String, daysAgo: Int, region: BodyRegionId, point: BodyPoint? = null, consult: NextStep? = null,
    ) = MappedMole(
        MoleListEntry(title, title, "", "", "", "", "", 1, 0, 0, region,
            point?.side ?: BodySide.UNSPECIFIED, point?.x, point?.y),
        daysAgo, INTERVAL, consult?.let { Consultation("photo", Instant.EPOCH, Advice(it), null, listOf("photo")) },
    )

    private companion object { const val INTERVAL = 7 }
}
