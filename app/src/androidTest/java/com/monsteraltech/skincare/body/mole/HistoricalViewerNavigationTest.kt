package com.monsteraltech.skincare.body.mole

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.children
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.monsteraltech.skincare.body.mole.data.local.*
import com.monsteraltech.skincare.body.mole.model.*
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import com.monsteraltech.skincare.data.image.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class HistoricalViewerNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun images(view: View): List<ImageView> = when (view) {
        is ImageView -> listOf(view)
        is ViewGroup -> view.children.flatMap(::images).toList()
        else -> emptyList()
    }

    @Test fun historicalHeaderAndImageComeFromTheSelectedStoredObservation() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val db = Room.inMemoryDatabaseBuilder(context, SkinCareDatabase::class.java).build()
        val images = privateImageStore(context)
        val store = LocalObservationStore(db)
        val mapper = LocalMoleMapper()
        val owner = object : ActiveProfile {
            override val ownerId = "viewer-${UUID.randomUUID()}"
            override val isLocal = true
            override fun activateLocalProfile() = ownerId
            override fun activateAccountProfile() = Unit
            override fun clear() = Unit
        }
        val references = mutableListOf<String>()
        fun photo(color: Int): String {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            val temporary = File.createTempFile("viewer-fixture", ".png", context.cacheDir)
            try {
                temporary.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                return images.save(temporary, owner.ownerId).also { references.add(it) }
            } finally { bitmap.recycle(); temporary.delete() }
        }
        val repository = MoleRepository(db, owner, images, PrivateImagePersistence(images, Dispatchers.IO), store)
        val model = MoleViewerViewModel(context, repository, owner)
        val callbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPreCreated(activity: Activity, state: Bundle?) {
                if (activity is MoleViewerActivity) {
                    ViewModelProvider(activity as ViewModelStoreOwner, object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T = model as T
                    })[MoleViewerViewModel::class.java]
                }
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        val application = context.applicationContext as Application
        try {
            val first = AnalysisData(id = "first", moleId = "m", createdAt = Instant.parse("2026-11-01T10:00:00Z"), description = "First observation", imageUrl = photo(Color.BLUE))
            store.create(mapper.toEntity(MoleData(id = "m", userId = owner.ownerId, title = "Canonical title")), mapper.toEntity(first, owner.ownerId))
            store.append(owner.ownerId, "m", mapper.toEntity(first.copy(id = "current", createdAt = Instant.parse("2026-12-01T10:00:00Z"), description = "Current observation", imageUrl = photo(Color.RED)), owner.ownerId))
            application.registerActivityLifecycleCallbacks(callbacks)
            val intent = MoleViewerArgs("m", "first").toIntent(context).putExtra("LUNAR_TITLE", "stale title")
            ActivityScenario.launch<MoleViewerActivity>(intent).use { scenario ->
                // waitUntil hace avanzar el reloj de Compose: sin él, la imagen no llega a pedirse.
                compose.waitUntil("La foto antigua, azul, y no la actual, roja", 5_000) {
                    var shown = false
                    scenario.onActivity { activity ->
                        val bitmap = (images(activity.window.decorView).firstOrNull()?.drawable as? BitmapDrawable)?.bitmap
                        shown = bitmap != null && bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) == Color.BLUE
                    }
                    shown
                }
                compose.onNodeWithText("Canonical title").assertExists()
                compose.onNodeWithText("Tu nota: First observation").assertExists()
                compose.onNodeWithText("Primera foto").assertExists()
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks)
            references.forEach(images::delete)
            db.close()
        }
    }
}
