package com.monsteraltech.skincare.body.placement

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.TextView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.AnalysisResultActivity
import com.monsteraltech.skincare.body.BodyPartActivity
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.data.local.MoleEntity
import com.monsteraltech.skincare.camera.CaptureArgs
import com.monsteraltech.skincare.data.image.privateImageStore
import com.monsteraltech.skincare.testing.TestingDependencies
import dagger.hilt.android.EntryPointAccessors
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.OpenCVLoader

/** De la foto al mapa con las pantallas de verdad: analizar, guardar y marcar el lunar, o dejarlo para luego. */
@RunWith(AndroidJUnit4::class)
class SaveNewMoleFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = EntryPointAccessors.fromApplication(context, TestingDependencies::class.java)
    private val title = "Prueba ${UUID.randomUUID()}"
    private lateinit var owner: String

    @Before fun openLocalProfile() {
        // En la app lo cargan la pantalla principal y la cámara, por las que aquí no se pasa.
        assertTrue(OpenCVLoader.initLocal())
        owner = app.profile().activateLocalProfile()
    }

    @After fun leaveNothingBehind() {
        instrumentation.runOnMainSync {
            Stage.entries.filter { it != Stage.DESTROYED }.forEach { stage ->
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).forEach(Activity::finish)
            }
        }
        savedMole()?.let { mole ->
            privateImageStore(context).delete(mole.imagePath)
            app.database().openHelper.writableDatabase.execSQL("DELETE FROM moles WHERE id = ?", arrayOf(mole.id))
        }
    }

    @Test fun theStepOpensOnThePhotographedSideAndCanBeLeftForLater() {
        saveFrom(BodySide.BACK)
        compose.onNodeWithContentDescription("Detrás").assertIsSelected()
        compose.onNodeWithText("Ahora no").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("la zona del lunar") { resumed() is BodyPartActivity }
        val mole = savedMole()!!
        assertEquals(BodyRegionId.TORSO.value, mole.bodyRegionId)
        assertEquals("Torso", mole.bodyPart)
        // Se sabe por qué lado se hizo la foto, pero sin marcar no se guarda ningún sitio.
        assertEquals(BodySide.UNSPECIFIED.value, mole.bodySide)
        assertNull(mole.bodyPointX)
        assertNull(mole.bodyPointY)
    }

    @Test fun theMarkedPointIsSavedWithTheMole() {
        saveFrom(BodySide.UNSPECIFIED)
        compose.onNodeWithContentDescription("Delante").assertIsSelected()
        compose.onNode(SemanticsMatcher("dibujo del cuerpo") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Cuerpo visto") } == true
        }).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Guardar aquí").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("la zona del lunar") { resumed() is BodyPartActivity }
        val mole = savedMole()!!
        assertEquals(BodySide.FRONT.value, mole.bodySide)
        assertTrue(mole.bodyPointX!! in 0.0..1.0 && mole.bodyPointY!! in 0.0..1.0)
    }

    private fun saveFrom(side: BodySide) {
        val draft = app.drafts().create()
        val photo = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(photo).run {
            drawColor(Color.rgb(222, 178, 150))
            drawOval(230f, 240f, 370f, 360f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(96, 58, 40) })
        }
        draft.file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        app.drafts().markReady(draft.id)
        val args = CaptureArgs(draft.id, regionId = BodyRegionId.TORSO, side = side)
        ActivityScenario.launch<AnalysisResultActivity>(args.toIntent(context, AnalysisResultActivity::class.java))
        waitFor("el resultado del análisis") {
            val save = resumed()?.findViewById<View>(R.id.saveButton)
            save != null && save.isEnabled && save.isShown
        }
        var zone: CharSequence? = null
        instrumentation.runOnMainSync {
            val screen = resumed()!!
            zone = screen.findViewById<TextView>(R.id.bodyPartTextView).text
            screen.findViewById<TextView>(R.id.titleEditText).text = title
            screen.findViewById<View>(R.id.saveButton).performClick()
        }
        assertEquals(if (side == BodySide.BACK) "Espalda" else "Torso", zone.toString())
        waitFor("el paso de marcarlo") { resumed() is BodyPlacementActivity }
        waitFor("el lunar en el paso de marcarlo") {
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes(atLeastOneRootRequired = false).any { node ->
                node.config[SemanticsProperties.Text].any { it.text.startsWith("Lunar guardado") && title in it.text }
            }
        }
    }

    private fun savedMole(): MoleEntity? = runBlocking {
        app.database().moleDao().getAllMoles(owner).singleOrNull { it.title == title }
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
