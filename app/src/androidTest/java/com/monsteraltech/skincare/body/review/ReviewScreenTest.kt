package com.monsteraltech.skincare.body.review

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.MappedMole
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.review.ReviewViewModel.UiState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<UiState>(UiState.Loading)
    private val calls = mutableListOf<String>()

    @Test fun aStepSaysWhichMoleWhereItIsAndHowLongAgoItWasPhotographed() {
        show(UiState.Step(mole("Escápula", 9, BodyRegionId.TORSO, BodyPoint(BodySide.BACK, 0.4, 0.2)), 2, listOf(true, false, false)))
        compose.onNodeWithText("Lunar 2 de 3").assertIsDisplayed()
        compose.onNodeWithText("Escápula").assertIsDisplayed()
        compose.onNodeWithText("Espalda, parte alta", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Última foto hace 9 días").assertIsDisplayed()
        // Solo se dibuja él, por el lado en el que está.
        compose.onNodeWithContentDescription("Cuerpo visto por detrás, 1 lunar situado").assertIsDisplayed()
        compose.onNodeWithText("Hacer foto").performClick()
        compose.onNodeWithText("Dejar para luego").performClick()
        compose.onNodeWithContentDescription("Salir de la revisión").performClick()
        assertEquals(listOf("photo:Escápula", "postpone", "leave"), calls)
    }

    @Test fun unplacedAndZonelessMolesAreReviewedToo() {
        show(UiState.Step(mole("Codo", 8, BodyRegionId.LEFT_ARM), 1, listOf(false)))
        compose.onNodeWithText("Brazo izquierdo").assertIsDisplayed()
        state = UiState.Step(mole("", 40, BodyRegionId.UNKNOWN), 1, listOf(false))
        compose.onNodeWithText("Lunar sin nombre").assertIsDisplayed()
        compose.onNodeWithText("Hacer foto").performClick()
        assertEquals(listOf("photo:"), calls)
    }

    @Test fun theEndSaysWhatWasDoneAndWhenTheNextReviewIs() {
        show(UiState.Finished(listOf(mole("Muslo", 0), mole("Codo", 0)), emptyList(), 7))
        compose.onNodeWithText("Todo revisado").assertIsDisplayed()
        compose.onNodeWithText("2 fotos nuevas: Muslo y Codo.").assertIsDisplayed()
        compose.onNodeWithText("La próxima revisión es en 7 días.").assertIsDisplayed()
        compose.onNodeWithText("Seguir revisando").assertDoesNotExist()
        compose.onNodeWithText("Volver al cuerpo").performClick()
        assertEquals(listOf("leave"), calls)
    }

    @Test fun pendingConsultationsAreSaidInTheStepAndOpenTheirMoleAtTheEnd() {
        val pending = Consultation("foto", Instant.EPOCH, Advice(NextStep.CONSULT_SOON), null, listOf("foto"))
        val shoulder = mole("Escápula", 9).copy(consultation = pending)
        show(UiState.Step(shoulder, 1, listOf(false)))
        compose.onNodeWithText("Consulta pendiente").assertIsDisplayed()
        state = UiState.Step(mole("Codo", 8), 1, listOf(false))
        compose.onNodeWithText("Consulta pendiente").assertDoesNotExist()

        state = UiState.Finished(listOf(mole("Codo", 0)), emptyList(), 7, listOf(shoulder, mole("Muslo", 2).copy(consultation = pending)))
        compose.onNodeWithText("Tus fotos están al día").assertIsDisplayed()
        compose.onNodeWithText("Todo revisado").assertDoesNotExist()
        compose.onAllNodesWithText("Consulta pendiente").assertCountEquals(2)
        compose.onNodeWithText("Escápula").performClick()
        compose.onNodeWithText("Muslo").performClick()
        assertEquals(listOf("open:Escápula", "open:Muslo"), calls)
    }

    @Test fun postponedMolesAreNamedAtTheEndAndCanBeResumed() {
        show(UiState.Finished(listOf(mole("Codo", 0)), listOf(mole("Muslo", 30)), null))
        compose.onNodeWithText("1 lunar por revisar").assertIsDisplayed()
        compose.onNodeWithText("Muslo").assertIsDisplayed()
        compose.onNodeWithText("Foto nueva de Codo.").assertIsDisplayed()
        compose.onNodeWithText("Seguir revisando").performClick()
        compose.onNodeWithText("Volver al cuerpo").performClick()
        assertEquals(listOf("resume", "leave"), calls)
    }

    @Test fun aFailedReadOffersRetryButAMissingSessionOnlyLeaving() {
        show(UiState.Failed(authentication = false))
        compose.onNodeWithText("Reintentar").performClick()
        state = UiState.Failed(authentication = true)
        compose.onNodeWithText("Reintentar").assertDoesNotExist()
        compose.onNodeWithText("Volver al cuerpo").performClick()
        assertEquals(listOf("retry", "leave"), calls)
    }

    @Test fun withLargeTextTheScreenScrollsToItsButtons() {
        show(UiState.Step(mole("Un nombre bastante largo para un lunar", 30, BodyRegionId.RIGHT_LEG), 1, List(12) { false }), fontScale = 3f)
        compose.onNode(hasScrollAction()).assertExists()
        compose.onNodeWithText("Dejar para luego").performScrollTo().performClick()
        compose.onNodeWithText("Hacer foto").performScrollTo().performClick()
        assertEquals(listOf("postpone", "photo:Un nombre bastante largo para un lunar"), calls)
    }

    private fun show(initial: UiState, fontScale: Float = 1f) {
        state = initial
        val actions = ReviewActions(
            takePhoto = { calls += "photo:${it.title}" }, postpone = { calls += "postpone" },
            openMole = { calls += "open:$it" },
            resume = { calls += "resume" }, retry = { calls += "retry" }, leave = { calls += "leave" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ReviewScreen(state, actions)
            }
        }
    }

    private fun mole(title: String, daysAgo: Int, region: BodyRegionId = BodyRegionId.TORSO, point: BodyPoint? = null) =
        MappedMole(MoleListEntry(title, title, "", "", "", "", "", 1, 0, 0, region,
            point?.side ?: BodySide.UNSPECIFIED, point?.x, point?.y), daysAgo, 7)
}
