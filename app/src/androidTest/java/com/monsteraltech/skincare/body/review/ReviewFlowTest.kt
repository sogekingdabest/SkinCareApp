package com.monsteraltech.skincare.body.review

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.AnalysisResultActivity
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.LocalObservationStore
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.camera.CaptureArgs
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.camera.PreviewActivity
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Un paso entero de la revisión con las pantallas de verdad, salvo la cámara: de un lunar al siguiente. */
@RunWith(AndroidJUnit4::class)
class ReviewFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = EntryPointAccessors.fromApplication(context, TestingDependencies::class.java)
    private val camera = CameraStandIn()
    private val moles = List(2) { UUID.randomUUID().toString() }
    private lateinit var owner: String

    @Before fun twoVeryOverdueMoles() {
        owner = app.profile().activateLocalProfile()
        instrumentation.addMonitor(camera)
        // De hace años, para ir por delante de cualquier otro lunar que tenga el dispositivo.
        moles.forEachIndexed { index, id -> addMole(id, title(index), Instant.parse("200$index-01-01T12:00:00Z")) }
    }

    @After fun leaveNothingBehind() {
        instrumentation.removeMonitor(camera)
        instrumentation.runOnMainSync {
            Stage.entries.filter { it != Stage.DESTROYED }.forEach { stage ->
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).forEach(Activity::finish)
            }
        }
        for (id in moles) {
            runBlocking { app.database().moleDao().getAnalysisHistory(owner, id) }
                .forEach { privateImageStore(context).delete(it.imagePath) }
            app.database().openHelper.writableDatabase.execSQL("DELETE FROM moles WHERE id = ?", arrayOf(id))
        }
    }

    @Test fun savingTheNewPhotoMovesOnToTheNextMole() {
        ActivityScenario.launch(ReviewActivity::class.java)
        waitForText(title(0))
        val review = resumed()!!
        compose.onNodeWithText("Hacer foto").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("la cámara") { camera.asked != null }
        val asked = camera.asked!!
        assertEquals(moles[0], asked.getStringExtra(MoleCaptureContract.EXTRA_MOLE_ID))
        assertEquals(BodyRegionId.TORSO.value, asked.getStringExtra(MoleCaptureContract.EXTRA_BODY_REGION_ID))
        assertEquals(BodySide.BACK.value, asked.getStringExtra(MoleCaptureContract.EXTRA_BODY_SIDE))
        assertTrue(asked.getBooleanExtra(MoleCaptureContract.EXTRA_REVIEW, false))

        val draft = draft(syntheticLesion())
        val args = CaptureArgs(draft.id, regionId = BodyRegionId.TORSO, moleId = moles[0], side = BodySide.BACK, review = true)
        instrumentation.runOnMainSync { review.startActivity(args.toIntent(review, PreviewActivity::class.java)) }
        waitFor("la foto anterior junto a la nueva") {
            onScreen<PreviewActivity> {
                it.findViewById<View>(R.id.confirm_button).isEnabled && it.findViewById<View>(R.id.previous_photo).isShown &&
                    it.findViewById<ImageView>(R.id.previous_image).drawable != null && it.findViewById<View>(R.id.photo_check).isShown
            }
        }
        onScreen<PreviewActivity> {
            assertEquals(title(0), it.findViewById<TextView>(R.id.mole_title).text.toString())
            assertEquals("Espalda", it.findViewById<TextView>(R.id.mole_place).text.toString())
            assertEquals("Anterior, 1 de enero de 2000", it.findViewById<TextView>(R.id.previous_label).text.toString())
            assertEquals("Luz y nitidez correctas", it.findViewById<TextView>(R.id.photo_check).text.toString())
            it.findViewById<View>(R.id.confirm_button).performClick()
        }
        waitFor("el resultado del análisis") {
            onScreen<AnalysisResultActivity> { it.findViewById<View>(R.id.reviewSaveButton).run { isShown && isEnabled } }
        }
        onScreen<AnalysisResultActivity> {
            assertFalse(it.findViewById<View>(R.id.saveButton).isShown)
            assertEquals("Sin cambios apreciables", it.findViewById<TextView>(R.id.changeTitle).text.toString())
            assertFalse(it.findViewById<View>(R.id.detailsContainer).isShown)
            assertEquals("Espalda", it.findViewById<TextView>(R.id.bodyPartTextView).text.toString())
            it.findViewById<View>(R.id.reviewSaveButton).performClick()
        }
        waitFor("la revisión") { resumed() is ReviewActivity }
        // La misma revisión, no otra encima.
        assertSame(review, resumed())
        waitForText(title(1))
        compose.onNodeWithText("Lunar 2 de", substring = true).assertExists()
        val history = runBlocking { app.database().moleDao().getAnalysisHistory(owner, moles[0]) }
        assertEquals(2, history.size)
        assertNotNull(history.single { it.id == draft.id })
        assertFalse(draft.file.exists())
        // Dejar el segundo para luego no lo da por hecho.
        compose.onNodeWithText("Dejar para luego").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("el paso siguiente") { texts().none { it == title(1) } || texts().any { it == "Seguir revisando" } }
        assertEquals(1, runBlocking { app.database().moleDao().countAnalyses(owner, moles[1]) })
    }

    @Test fun aPhotoTurnedSidewaysIsWarnedBeforeAnalysingIt() {
        val draft = draft(Bitmap.createBitmap(syntheticLesion(), 0, 75, 600, 450))
        ActivityScenario.launch<PreviewActivity>(CaptureArgs(draft.id, moleId = moles[0]).toIntent(context, PreviewActivity::class.java))
        waitFor("el aviso de que está girada") {
            onScreen<PreviewActivity> { it.findViewById<TextView>(R.id.photo_check).text.startsWith("La anterior es vertical") }
        }
        // Es un aviso: la foto se puede usar igualmente.
        onScreen<PreviewActivity> {
            assertTrue(it.findViewById<View>(R.id.confirm_button).isEnabled)
            it.findViewById<View>(R.id.discard_button).performClick()
        }
        waitFor("que se descarte") { !draft.file.exists() }
    }

    private fun draft(photo: Bitmap) = app.drafts().create().also { draft ->
        draft.file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        app.drafts().markReady(draft.id)
    }

    private fun title(index: Int) = "Revisión ${moles[index].take(8)}"

    private fun addMole(id: String, title: String, takenAt: Instant) = runBlocking {
        val photo = File.createTempFile("review-", ".jpg", context.cacheDir)
        try {
            photo.outputStream().use { syntheticLesion().compress(Bitmap.CompressFormat.JPEG, 95, it) }
            val mapper = LocalMoleMapper()
            val mole = MoleData(id = id, title = title, userId = owner, bodyRegionId = BodyRegionId.TORSO, bodySide = BodySide.BACK)
            LocalObservationStore(app.database()).create(mapper.toEntity(mole), mapper.toEntity(AnalysisData(
                id = UUID.randomUUID().toString(), moleId = id, imageUrl = privateImageStore(context).save(photo, owner),
                createdAt = takenAt), owner))
        } finally { photo.delete() }
    }

    /** Recoge la petición de abrir la cámara, que en un emulador no tiene qué fotografiar. */
    private class CameraStandIn : Instrumentation.ActivityMonitor() {
        @Volatile var asked: Intent? = null

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.component?.className != CameraActivity::class.java.name) return null
            asked = intent
            return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        }
    }

    private fun texts(): List<String> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
        .fetchSemanticsNodes(atLeastOneRootRequired = false).flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun waitForText(text: String) = waitFor("«$text»") { text in texts() }

    private inline fun <reified T : Activity> onScreen(crossinline check: (T) -> Any?): Boolean {
        val activity = resumed() as? T ?: return false
        var result: Any? = null
        instrumentation.runOnMainSync { result = check(activity) }
        return result != false
    }

    private fun resumed(): Activity? {
        var activity: Activity? = null
        val read = Runnable {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
        }
        if (Thread.currentThread() === context.mainLooper.thread) read.run() else instrumentation.runOnMainSync(read)
        return activity
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 45_000_000_000L
        while (!condition()) {
            assertTrue("No ha aparecido $what", System.nanoTime() < deadline)
            Thread.sleep(100)
        }
    }
}
