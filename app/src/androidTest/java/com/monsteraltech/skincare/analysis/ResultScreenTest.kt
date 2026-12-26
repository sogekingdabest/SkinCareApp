package com.monsteraltech.skincare.analysis

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.fragment.app.DialogFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.LocalObservationStore
import com.monsteraltech.skincare.body.mole.dialog.MoleSelectorDialog
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.timeline.MoleTimelineActivity
import com.monsteraltech.skincare.camera.CaptureArgs
import com.monsteraltech.skincare.camera.CaptureDraftStore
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** El resultado abre con el cambio y qué hacer; las cifras quedan plegadas y nada habla de riesgo. */
@RunWith(AndroidJUnit4::class)
class ResultScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = EntryPointAccessors.fromApplication(context, TestingDependencies::class.java)
    private val moleId = UUID.randomUUID().toString()
    private lateinit var owner: String

    @Before fun aMoleWithAPreviousPhoto() {
        owner = app.profile().activateLocalProfile()
        val photo = File.createTempFile("result-", ".jpg", context.cacheDir)
        try {
            photo.outputStream().use { syntheticLesion().compress(Bitmap.CompressFormat.JPEG, 95, it) }
            val mapper = LocalMoleMapper()
            val mole = MoleData(id = moleId, title = "Lunar de prueba", userId = owner, bodyRegionId = BodyRegionId.TORSO)
            runBlocking {
                LocalObservationStore(app.database()).create(mapper.toEntity(mole), mapper.toEntity(AnalysisData(
                    id = UUID.randomUUID().toString(), moleId = moleId, imageUrl = privateImageStore(context).save(photo, owner),
                    createdAt = Instant.parse("2026-01-01T12:00:00Z")), owner))
            }
        } finally { photo.delete() }
    }

    @After fun leaveNothingBehind() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            Stage.entries.filter { it != Stage.DESTROYED }.forEach { stage ->
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).forEach(Activity::finish)
            }
        }
        runBlocking { app.database().moleDao().getAnalysisHistory(owner, moleId) }
            .forEach { privateImageStore(context).delete(it.imagePath) }
        app.database().openHelper.writableDatabase.execSQL("DELETE FROM moles WHERE id = ?", arrayOf(moleId))
    }

    @Test fun aSimilarPhotoOpensWithTheChangeAndKeepsTheFiguresFolded() = withResult(syntheticLesion(), moleId) { scenario, _ ->
        scenario.awaitTitle("Sin cambios apreciables")
        scenario.onActivity {
            assertEquals("Lunar de prueba", it.findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar).subtitle)
            assertEquals("Anterior, 1 ene 2026", it.text(R.id.previousPhotoLabel))
            assertTrue(it.findViewById<View>(R.id.previousImageView).isShown)
            assertTrue(it.findViewById<View>(R.id.adviceBox).isShown)
            assertFalse(it.findViewById<View>(R.id.repeatPhotoButton).isShown)
            assertFalse(it.findViewById<View>(R.id.detailsContainer).isShown)
            assertEquals("Plegado", ViewCompat.getStateDescription(it.findViewById(R.id.detailsToggle)))
            it.findViewById<View>(R.id.detailsToggle).performClick()
        }
        scenario.recreate()
        scenario.awaitTitle("Sin cambios apreciables")
        scenario.onActivity {
            assertTrue(it.findViewById<View>(R.id.detailsContainer).isVisibleInItsParent())
            assertEquals("Desplegado", ViewCompat.getStateDescription(it.findViewById(R.id.detailsToggle)))
            val rows = it.findViewById<ViewGroup>(R.id.detailRows).children.map { row -> row.findViewById<TextView>(R.id.detailLabel).text }
            assertEquals(listOf("Puntuación combinada", "Puntuación de la IA", "Asimetría", "Bordes", "Color", "Diámetro",
                "Evolución", "Total ABCDE"), rows.toList())
            it.texts().forEach { text -> assertFalse(text, text.contains("riesgo", ignoreCase = true)) }
        }
    }

    @Test fun aGoodPhotoDoesNotHideTheConsultationThatIsStillPending() {
        val database = app.database()
        database.openHelper.writableDatabase.execSQL("UPDATE mole_analyses SET riskLevel = 'VERY_HIGH' WHERE moleId = ?", arrayOf(moleId))
        withResult(syntheticLesion(), moleId) { scenario, _ ->
            scenario.awaitTitle("Sin cambios apreciables")
            scenario.onActivity {
                assertEquals("Pide cita cuanto antes", it.text(R.id.adviceTitle))
                assertTrue(it.text(R.id.adviceDetail), it.text(R.id.adviceDetail).startsWith("Es por la foto del 1 ene 2026 y sigue pendiente."))
            }
        }
        runBlocking {
            val photos = database.moleDao().getAnalysisHistory(owner, moleId).map { it.id }
            LocalObservationStore(database).markSeenByDermatologist(owner, moleId, photos, System.currentTimeMillis())
        }
        withResult(syntheticLesion(), moleId) { scenario, _ ->
            scenario.awaitTitle("Sin cambios apreciables")
            scenario.onActivity {
                assertTrue(it.findViewById<View>(R.id.adviceBox).isShown)
                assertFalse(it.text(R.id.adviceDetail), it.text(R.id.adviceDetail).contains("sigue pendiente"))
            }
        }
    }

    @Test fun savingIntoAMoleWithAPendingConsultationEndsOnItsPage() {
        app.database().openHelper.writableDatabase.execSQL("UPDATE mole_analyses SET riskLevel = 'VERY_HIGH' WHERE moleId = ?", arrayOf(moleId))
        // Con un nombre propio, para dar con él entre los que ya tenga el dispositivo.
        val title = "Prueba${moleId.take(8)}"
        app.database().openHelper.writableDatabase
            .execSQL("UPDATE moles SET title = ?, description = 'Cerca del tirante' WHERE id = ?", arrayOf(title, moleId))
        // Desde la cámara no se sabe ni la zona: la pone el lunar.
        withResult(syntheticLesion(), null, region = null) { scenario, _ ->
            // Sin saber de qué lunar es, el resultado no puede avisar.
            scenario.awaitTitle("Sin foto anterior")
            scenario.onActivity { it.findViewById<View>(R.id.assignToExistingMoleButton).performClick() }
            waitFor("el selector") {
                scenario.selector { it.findViewById<TextView>(R.id.searchEditText).text = title }
            }
            waitFor("el lunar en el selector") {
                scenario.selector { list ->
                    // La búsqueda se conforma con una palabra: pueden salir otros del dispositivo.
                    val row = list.findViewById<ViewGroup>(R.id.molesRecyclerView).children
                        .find { it.findViewById<TextView>(R.id.moleTitle).text.toString() == title } ?: return@selector false
                    assertTrue(row.findViewById<View>(R.id.consultationText).isShown)
                    row.performClick()
                }
            }
            waitFor("la página del lunar") {
                resumed()?.let { it is MoleTimelineActivity && it.intent.getStringExtra(MoleViewerArgs.EXTRA_MOLE_ID) == moleId } == true
            }
            val mole = runBlocking { app.database().moleDao().getMole(owner, moleId) }!!
            assertEquals(2, mole.analysisCount)
            assertEquals(BodyRegionId.TORSO.value, mole.bodyRegionId)
            assertEquals("Cerca del tirante", mole.description)
        }
    }

    @Test fun theFirstPhotoOfAMoleHasNothingToCompare() = withResult(syntheticLesion(), null) { scenario, _ ->
        scenario.awaitTitle("Sin foto anterior")
        scenario.onActivity {
            assertFalse(it.findViewById<View>(R.id.previousPhoto).isShown)
            assertFalse(it.findViewById<View>(R.id.newPhotoLabel).isShown)
            assertTrue(it.findViewById<View>(R.id.adviceBox).isShown)
            assertTrue(it.findViewById<View>(R.id.saveButton).isEnabled)
        }
    }

    @Test fun aBlurryPhotoIsNotComparedAndCanBeRepeated() {
        val blurry = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(syntheticLesion(), 24, 24, true), 600, 600, true)
        withResult(blurry, moleId) { scenario, draft ->
            scenario.awaitTitle("No se ha podido comparar")
            scenario.onActivity {
                assertTrue(it.text(R.id.changeDetail), it.text(R.id.changeDetail).startsWith("La foto nueva está desenfocada."))
                assertTrue(it.findViewById<View>(R.id.repeatPhotoButton).isShown)
                it.findViewById<View>(R.id.repeatPhotoButton).performClick()
                assertTrue(it.isFinishing)
            }
            // Repetir descarta esta foto y no guarda nada.
            assertFalse(draft.file.exists())
            assertEquals(1, runBlocking { app.database().moleDao().countAnalyses(owner, moleId) })
        }
    }

    private fun withResult(
        photo: Bitmap, moleId: String?, region: BodyRegionId? = BodyRegionId.TORSO,
        check: (ActivityScenario<AnalysisResultActivity>, CaptureDraftStore.Draft) -> Unit,
    ) {
        val draft = app.drafts().create()
        draft.file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        app.drafts().markReady(draft.id)
        val args = CaptureArgs(draft.id, regionId = region, moleId = moleId)
        try {
            ActivityScenario.launch<AnalysisResultActivity>(args.toIntent(context, AnalysisResultActivity::class.java))
                .use { check(it, draft) }
        } finally { app.drafts().discard(draft.id) }
    }

    /** Falso si el selector no está abierto o lo que se busca en él aún no ha salido. */
    private fun ActivityScenario<AnalysisResultActivity>.selector(use: (Dialog) -> Any?): Boolean {
        var result: Any? = false
        onActivity { activity ->
            val open = activity.supportFragmentManager.findFragmentByTag(MoleSelectorDialog.TAG) as? DialogFragment
            open?.dialog?.takeIf { it.isShowing }?.let { result = use(it) }
        }
        return result != false
    }

    private fun resumed(): Activity? {
        var activity: Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
        }
        return activity
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 45_000_000_000L
        while (!condition()) {
            assertTrue("No ha aparecido $what", System.nanoTime() < deadline)
            Thread.sleep(100)
        }
    }

    private fun ActivityScenario<AnalysisResultActivity>.awaitTitle(title: String) {
        val deadline = System.nanoTime() + 45_000_000_000L
        var seen = ""
        while (true) {
            onActivity { if (it.findViewById<View>(R.id.changeTitle).isShown) seen = it.text(R.id.changeTitle) }
            if (seen == title) return
            assertTrue("Se esperaba «$title» y se ve «$seen»", System.nanoTime() < deadline)
            Thread.sleep(100)
        }
    }

    private fun AnalysisResultActivity.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun View.isVisibleInItsParent() = visibility == View.VISIBLE

    private fun AnalysisResultActivity.texts(): List<String> {
        fun collect(view: View): List<String> = when {
            view.visibility != View.VISIBLE -> emptyList()
            view is TextView -> listOf(view.text.toString())
            view is ViewGroup -> view.children.flatMap(::collect).toList()
            else -> emptyList()
        }
        return collect(findViewById(R.id.mainContent))
    }
}
