package com.monsteraltech.skincare.body.mole

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.LocalObservationStore
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.timeline.MoleTimelineActivity
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.data.image.privateImageStore
import com.monsteraltech.skincare.testing.TestingDependencies
import com.monsteraltech.skincare.testing.syntheticLesion
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** La página de un lunar, su antes y después y cada una de sus fotos, con las pantallas de verdad salvo la cámara. */
@RunWith(AndroidJUnit4::class)
class MoleTimelineFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = EntryPointAccessors.fromApplication(context, TestingDependencies::class.java)
    private val store = LocalObservationStore(app.database())
    private val mapper = LocalMoleMapper()
    private val camera = CameraStandIn()
    private val mole = UUID.randomUUID().toString()
    private val photos = List(3) { UUID.randomUUID().toString() }
    private lateinit var owner: String

    @Before fun aMoleWithThreePhotos() {
        owner = app.profile().activateLocalProfile()
        instrumentation.addMonitor(camera)
        val lesion = syntheticLesion()
        runBlocking {
            store.create(mapper.toEntity(MoleData(id = mole, title = "Lunar de prueba", userId = owner, bodyRegionId = BodyRegionId.TORSO,
                bodySide = BodySide.BACK)), mapper.toEntity(photo(0, lesion, "2026-10-01T10:00:00Z"), owner))
            // La segunda se guardó con el análisis pidiendo consulta y sin poder compararse.
            store.append(owner, mole, mapper.toEntity(photo(1, lesion, "2026-11-01T10:00:00Z").copy(
                riskLevel = "HIGH", recommendation = "Riesgo alto", combinedScore = 0.6f, aiProbability = 0.5f,
                abcdeScores = ABCDEScores(1f, 3f, 2f, null, null, 3.4f),
                analysisMetadata = mapOf(ABCDEScores.EVOLUTION_STATUS_KEY to ABCDEScores.EVOLUTION_ABSTAINED,
                    ABCDEScores.EVOLUTION_REASON_KEY to "CURRENT_IMAGE_BLURRY", ABCDEScores.EVOLUTION_BASELINE_KEY to photos[0])), owner))
            store.append(owner, mole, mapper.toEntity(photo(2, lesion, "2026-12-01T10:00:00Z"), owner))
        }
    }

    @After fun leaveNothingBehind() {
        instrumentation.removeMonitor(camera)
        instrumentation.runOnMainSync {
            Stage.entries.filter { it != Stage.DESTROYED }.forEach { stage ->
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).forEach(Activity::finish)
            }
        }
        runBlocking { app.database().moleDao().getAnalysisHistory(owner, mole) }.forEach { privateImageStore(context).delete(it.imagePath) }
        app.database().openHelper.writableDatabase.execSQL("DELETE FROM moles WHERE id = ?", arrayOf(mole))
    }

    @Test fun theMolePageTellsItsStoryWithoutTalkingAboutRisk() {
        open()
        waitForText("Lunar de prueba")
        compose.onNodeWithText("Espalda").assertExists()
        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("3 fotos"))
        list.performScrollToNode(hasText("No se ha podido comparar: la foto nueva está desenfocada"))
        compose.onNodeWithText("31 días después de la anterior", useUnmergedTree = true).assertExists()
        assertNothingAboutRisk()
        list.performScrollToNode(hasText("Hacer otra foto"))
        compose.onNodeWithText("Hacer otra foto").click()
        compose.waitUntil(WAIT) { camera.asked != null }
        val asked = camera.asked!!
        assertEquals(mole, asked.getStringExtra(MoleCaptureContract.EXTRA_MOLE_ID))
        assertEquals(BodyRegionId.TORSO.value, asked.getStringExtra(MoleCaptureContract.EXTRA_BODY_REGION_ID))
        assertEquals(BodySide.BACK.value, asked.getStringExtra(MoleCaptureContract.EXTRA_BODY_SIDE))
    }

    @Test fun theAdviceToSeeADermatologistStaysUntilIMarkItAsSeen() {
        open()
        // Es de la segunda foto; la tercera salió bien y no lo retira.
        waitForText("Es por la foto del 1 nov 2026. Que otra posterior salga bien no lo descarta. Lleva tus fotos a la cita.")
        compose.onNodeWithText("Sigue con tus fotos").assertDoesNotExist()
        compose.onNodeWithText("Ya me lo ha visto un dermatólogo").click()
        waitForText("Volver a avisarme")
        compose.onNodeWithText("Ya me lo ha visto un dermatólogo").assertDoesNotExist()
        compose.onNodeWithText("Sigue con tus fotos").assertExists()
        assertEquals(listOf(false, true, false), seenByDermatologist())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Ya te lo ha visto un dermatólogo"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Volver a avisarme"))
        compose.onNodeWithText("Volver a avisarme").click()
        waitForText("Ya me lo ha visto un dermatólogo")
        assertEquals(listOf(false, false, false), seenByDermatologist())
    }

    @Test fun markingTheLatestPhotoAsSeenAlsoCoversTheOlderAdvice() {
        app.database().openHelper.writableDatabase.execSQL("UPDATE mole_analyses SET riskLevel = 'HIGH' WHERE id = ?", arrayOf(photos[2]))
        open()
        waitForText("Es por el aspecto del lunar", substring = true)
        compose.onNodeWithText("Es por la foto del", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Ya me lo ha visto un dermatólogo").click()
        waitForText("Volver a avisarme")
        compose.onNodeWithText("Pide cita con un dermatólogo").assertDoesNotExist()
        compose.onNodeWithText("Sigue con tus fotos").assertExists()
        assertEquals(listOf(false, true, true), seenByDermatologist())
    }

    @Test fun anyTwoPhotosCanBeComparedSideBySideOrOverlaid() {
        open()
        waitForText("Comparar antes y después")
        compose.onNodeWithText("Comparar antes y después").click()
        waitForText("Sin cambios apreciables")
        compose.onNodeWithText("Comparación hecha ahora con las fotos guardadas. No cambia tu historial.").assertExists()
        compose.onNodeWithContentDescription("Antes: foto del 1 nov 2026").assertExists()
        compose.onNodeWithText("Superpuestas").click()
        compose.onNodeWithText("Superpuestas").assertIsSelected()
        val overlaid = compose.onNodeWithContentDescription("Fotos superpuestas del 1 nov 2026 y del 1 dic 2026")
        overlaid.assert(hasStateDescription("Antes: foto del 1 nov 2026"))
        overlaid.click()
        overlaid.assert(hasStateDescription("Después: foto del 1 dic 2026"))
        // Otra foto de antes: solo se ofrecen las que son más antiguas que la de después.
        compose.onNodeWithText("1 nov 2026", substring = true).click()
        waitForText("Elige la foto de antes")
        compose.onNodeWithText("1 oct 2026").click()
        waitFor { compose.onAllNodesWithText("Elige la foto de antes").fetchSemanticsNodes().isEmpty() }
        waitForText("Sin cambios apreciables")
        compose.onNodeWithContentDescription("Fotos superpuestas del 1 oct 2026 y del 1 dic 2026").assertExists()
    }

    @Test fun aSavedPhotoIsToldLikeTheResultAndKeepsMyOwnScores() {
        ActivityScenario.launch<MoleViewerActivity>(MoleViewerArgs(mole, photos[1]).toIntent(context))
        waitForText("No se ha podido comparar")
        compose.onNodeWithText("Pide cita con un dermatólogo").assertExists()
        compose.onNodeWithText("Total ABCDE").assertDoesNotExist()
        compose.onNodeWithText("Detalles técnicos").click()
        waitForText("Total ABCDE")
        compose.onNodeWithText("60", substring = true).assertExists()
        assertNothingAboutRisk()
        compose.onNodeWithText("Tu valoración ABCDE (opcional)").click()
        waitForText("Guardar")
        compose.onNodeWithContentDescription("Asimetría").performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
        compose.onNodeWithText("Guardar").click()
        waitFor { compose.onAllNodesWithText("Guardar").fetchSemanticsNodes().isEmpty() }
        val saved = runBlocking { app.database().moleDao().getAnalysisHistory(owner, mole) }.single { it.id == photos[1] }
        assertEquals(1.5f, (mapper.toModel(saved).analysisMetadata["userAsymmetry"] as Number).toFloat(), 0.001f)
    }

    /** De la foto más antigua a la más nueva. */
    private fun seenByDermatologist() = runBlocking { app.database().moleDao().getAnalysisHistory(owner, mole) }
        .associateBy { it.id }.let { saved -> photos.map { Consultation.seenAt(mapper.toModel(saved.getValue(it))) != null } }

    private fun open() = ActivityScenario.launch<MoleTimelineActivity>(MoleViewerArgs(mole).toIntent(context))

    private fun photo(index: Int, lesion: Bitmap, takenAt: String): AnalysisData {
        val file = File.createTempFile("timeline-", ".jpg", context.cacheDir)
        try {
            // Cada una con el móvil girado un poco más que la anterior.
            val turned = Bitmap.createBitmap(lesion.width, lesion.height, Bitmap.Config.ARGB_8888)
            Canvas(turned).run {
                drawColor(lesion.getPixel(2, 2).takeIf { Color.alpha(it) == 255 } ?: Color.WHITE)
                rotate(6f * index, lesion.width / 2f, lesion.height / 2f)
                drawBitmap(lesion, 0f, 0f, null)
            }
            file.outputStream().use { turned.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            return AnalysisData(id = photos[index], moleId = mole, imageUrl = privateImageStore(context).save(file, owner), riskLevel = "LOW",
                createdAt = Instant.parse(takenAt))
        } finally { file.delete() }
    }

    private fun assertNothingAboutRisk() = compose.onAllNodesWithText("riesgo", substring = true, ignoreCase = true)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).let { assertEquals(0, it.size) }

    private fun SemanticsNodeInteraction.click() = performSemanticsAction(SemanticsActions.OnClick)

    private fun waitForText(text: String, substring: Boolean = false) = waitFor {
        compose.onAllNodesWithText(text, substring).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(WAIT, condition)

    /** Recoge la petición de abrir la cámara, que en un emulador no tiene qué fotografiar. */
    private class CameraStandIn : Instrumentation.ActivityMonitor() {
        @Volatile var asked: Intent? = null

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.component?.className != CameraActivity::class.java.name) return null
            asked = intent
            return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        }
    }

    private companion object { const val WAIT = 30_000L }
}
