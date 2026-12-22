package com.monsteraltech.skincare.body.placement

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyFigure
import com.monsteraltech.skincare.body.map.FigurePlacement
import com.monsteraltech.skincare.body.placement.BodyPlacementViewModel.Mole
import com.monsteraltech.skincare.body.placement.BodyPlacementViewModel.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BodyPlacementScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(UiState())
    private val calls = mutableListOf<String>()

    @Test fun aTouchMarksTheExactPointOnTheVisibleSide() {
        show(BodyRegionId.TORSO)
        compose.onNodeWithText("Guardar aquí").assertIsNotEnabled()
        compose.onNodeWithText("Aún sin marcar por delante").assertIsDisplayed()
        // Junto al hombro derecho, que de frente queda a la izquierda.
        touch(BodyRegionId.TORSO, Offset(105f, 200f))
        assertPoint(BodySide.FRONT, Offset(105f, 200f))
        compose.onNodeWithText("Torso, parte alta, lado derecho").assertIsDisplayed()
        compose.onNodeWithText("Guardar aquí").assertIsEnabled().performClick()
        assertEquals(listOf("save"), calls)
    }

    @Test fun fromBehindTheSamePartOfTheDrawingIsTheOtherSideOfThePerson() {
        show(BodyRegionId.TORSO)
        touch(BodyRegionId.TORSO, Offset(105f, 200f))
        compose.onNodeWithContentDescription("Detrás").performClick()
        // La marca sigue por delante: desde aquí ni se ve ni se puede guardar.
        compose.onNodeWithText("Aún sin marcar por detrás").assertIsDisplayed()
        compose.onNodeWithText("Guardar aquí").assertIsNotEnabled()
        touch(BodyRegionId.TORSO, Offset(105f, 200f), BodySide.BACK)
        assertPoint(BodySide.BACK, Offset(105f, 200f))
        compose.onNodeWithText("Espalda, parte alta, lado izquierdo").assertIsDisplayed()
    }

    @Test fun outsideItsZoneNothingIsMarkedAndDraggingStaysInside() {
        show(BodyRegionId.RIGHT_ARM)
        touch(BodyRegionId.RIGHT_ARM, Offset(150f, 300f))
        assertNull(state.draft)
        val start = Offset(68f, 263f)
        touch(BodyRegionId.RIGHT_ARM, start)
        assertPoint(BodySide.FRONT, start)
        val placement = placement(BodyRegionId.RIGHT_ARM, BodySide.FRONT)
        figure().performTouchInput {
            down(placement.toScreen(start))
            moveTo(placement.toScreen(Offset(66f, 230f)))
            moveTo(placement.toScreen(Offset(64f, 200f)))
            up()
        }
        assertPoint(BodySide.FRONT, Offset(64f, 200f))
        figure().performTouchInput {
            down(placement.toScreen(Offset(64f, 200f)))
            moveTo(placement.toScreen(Offset(95f, 200f)))
            up()
        }
        val zone = BodyFigure.zone(BodyRegionId.RIGHT_ARM, BodySide.FRONT)!!
        assertTrue(zone.contains(BodyFigure.offsetOf(state.draft!!)))
    }

    @Test fun anOldMoleWithoutAZoneTakesItFromThePoint() {
        show(BodyRegionId.UNKNOWN, side = BodySide.BACK)
        val leg = Offset(185f, 600f)
        touch(null, leg, BodySide.BACK)
        assertPoint(BodySide.BACK, leg)
        assertEquals(BodyRegionId.RIGHT_LEG, state.region)
        compose.onNodeWithText("Pierna derecha, parte media").assertIsDisplayed()
    }

    @Test fun talkBackCanMarkAndMoveThePointWithoutSeeingTheDrawing() {
        show(BodyRegionId.TORSO)
        figure().assert(hasState("Sin marcar"))
        figure().performSemanticsAction(SemanticsActions.OnClick)
        figure().assert(hasState("Torso, parte media, centro"))
        val before = BodyFigure.offsetOf(state.draft!!)
        repeat(5) { action("Subir la marca") }
        figure().assert(hasState("Torso, parte alta, centro"))
        repeat(2) { action("Mover la marca a la derecha") }
        figure().assert(hasState("Torso, parte alta, lado izquierdo"))
        val after = BodyFigure.offsetOf(state.draft!!)
        assertTrue(after.y < before.y && after.x > before.x)
        repeat(30) { action("Subir la marca") }
        assertTrue(BodyFigure.zone(BodyRegionId.TORSO, BodySide.FRONT)!!.contains(BodyFigure.offsetOf(state.draft!!)))
    }

    @Test fun theKeyboardMovesTheMarkToo() {
        show(BodyRegionId.HEAD)
        figure().requestFocus()
        figure().performKeyInput { pressKey(Key.Enter) }
        val before = BodyFigure.offsetOf(state.draft!!)
        figure().performKeyInput { pressKey(Key.DirectionDown) }
        val moved = state.draft!!
        assertTrue(BodyFigure.offsetOf(moved).y > before.y)
        // Con la marca ya puesta, Intro y espacio no la devuelven al centro.
        figure().performKeyInput { pressKey(Key.Enter); pressKey(Key.Spacebar) }
        assertEquals(moved, state.draft)
    }

    @Test fun goingBackWaitsUntilThePlaceIsSaved() {
        var left = 0
        val leaving = object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { left++ } }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.addCallback(leaving) }
        show(BodyRegionId.TORSO)
        fun back(): Int {
            compose.waitForIdle()
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            return left
        }
        assertEquals(1, back())
        compose.runOnIdle { state = state.copy(saving = true) }
        assertEquals(1, back())
        compose.runOnIdle { state = state.copy(saving = false, done = true) }
        assertEquals(1, back())
        compose.runOnIdle { state = state.copy(done = false, saveFailed = true) }
        assertEquals(2, back())
    }

    @Test fun leavingIsAlwaysPossibleAndAPlacedMoleCanBeTakenOff() {
        show(BodyRegionId.TORSO, justSaved = true)
        compose.onNodeWithText("Lunar guardado", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Quitar del mapa").assertDoesNotExist()
        compose.onNodeWithText("Ahora no").performClick()
        val point = BodyPoint(BodySide.FRONT, 0.5, 0.3)
        compose.runOnIdle { state = state.copy(mole = state.mole!!.copy(placed = true), draft = point, saveFailed = true) }
        compose.onNodeWithText("No se ha podido guardar el sitio. Vuelve a intentarlo.").assertIsDisplayed()
        compose.onNodeWithText("Quitar del mapa").performClick()
        assertEquals(listOf("leave", "remove"), calls)
    }

    @Test fun withLargeTextEveryControlIsReachableByScrolling() {
        show(BodyRegionId.TORSO, fontScale = 4f)
        compose.onNodeWithText("Guardar aquí").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("leave"), calls)
    }

    @Test fun aMissingMoleOnlyOffersToGoBack() {
        show(BodyRegionId.TORSO)
        compose.runOnIdle { state = UiState(failed = true) }
        compose.onNodeWithText("No se ha podido abrir este lunar").assertIsDisplayed()
        compose.onNodeWithText("Volver").performClick()
        assertEquals(listOf("leave"), calls)
    }

    private fun show(region: BodyRegionId, side: BodySide = BodySide.FRONT, justSaved: Boolean = false, fontScale: Float = 1f) {
        state = UiState(Mole("Lunar", region, false, listOf(BodyPoint(BodySide.FRONT, 0.55, 0.35))), side = side, region = region)
        val actions = PlacementActions(
            showSide = { state = state.copy(side = it) },
            mark = { point, zone -> state = state.copy(draft = point, region = zone) },
            save = { calls += "save" }, remove = { calls += "remove" }, leave = { calls += "leave" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                BodyPlacementScreen(state, justSaved, actions)
            }
        }
    }

    private fun figure() = compose.onNode(SemanticsMatcher("dibujo del cuerpo") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Cuerpo visto") } == true
    })

    private fun hasState(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private fun action(label: String) {
        val actions = figure().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertTrue(compose.runOnUiThread { actions.single { it.label == label }.action() })
        compose.waitForIdle()
    }

    /** El mismo encuadre que hace la pantalla. */
    private fun placement(region: BodyRegionId?, side: BodySide): FigurePlacement {
        val density = compose.activity.resources.displayMetrics.density
        val size = figure().fetchSemanticsNode().size
        val view = BodyFigure.zone(region, side)?.view ?: BodyFigure.bounds.inflate(8f)
        return FigurePlacement.fit(view, Rect(0f, 0f, size.width.toFloat(), size.height.toFloat()).deflate(8 * density), 2.6f * density)
    }

    private fun touch(region: BodyRegionId?, at: Offset, side: BodySide = BodySide.FRONT) {
        val screen = placement(region, side).toScreen(at)
        figure().performTouchInput { click(screen) }
        compose.waitForIdle()
    }

    /** Un píxel de pantalla puede ser media unidad de la silueta. */
    private fun assertPoint(side: BodySide, expected: Offset) {
        val actual = state.draft!!
        assertEquals(side, actual.side)
        val offset = BodyFigure.offsetOf(actual)
        assertTrue("$offset en vez de $expected", (offset - expected).getDistance() < 1f)
    }
}
