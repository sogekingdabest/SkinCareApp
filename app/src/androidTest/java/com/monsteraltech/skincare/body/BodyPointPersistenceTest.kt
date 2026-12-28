package com.monsteraltech.skincare.body

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.LocalObservationStore
import com.monsteraltech.skincare.body.mole.data.local.SkinCareDatabase
import com.monsteraltech.skincare.body.mole.data.repository.LocalMoleReadRepository
import com.monsteraltech.skincare.body.mole.domain.model.MoleListQuery
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.data.image.privateImageStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BodyPointPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val mapper = LocalMoleMapper()

    private fun mole(region: BodyRegionId = BodyRegionId.TORSO) = mapper.toEntity(MoleData(id = "m", userId = "owner",
        title = "Lunar", bodyPart = "Etiqueta original", bodyPartColorCode = "#FFFFC90E", bodyRegionId = region,
        aiResult = "result", analysisCount = 1, currentAnalysisId = "first"))
    private fun moleWithoutAZone() = mole().copy(bodyPartColorCode = "", bodyRegionId = "unknown")
    private fun analysis(id: String) = mapper.toEntity(AnalysisData(id = id, moleId = "m", imageUrl = "$id.jpg"), "owner")

    @Test fun versionThreeMigratesKeepingEverythingAndLeavesMolesUnplaced() = runBlocking {
        val name = "points-v3-${UUID.randomUUID()}.db"
        val helper = versionThree(name)
        var migrated: SkinCareDatabase? = null
        val mole = mole()
        val analysis = analysis("first")
        try {
            insert(helper.writableDatabase, "moles", mole)
            insert(helper.writableDatabase, "mole_analyses", analysis)
            helper.close()
            val opened = Room.databaseBuilder(context, SkinCareDatabase::class.java, name)
                .addMigrations(*SkinCareDatabase.MIGRATIONS).build().also { migrated = it }
            // El lunar original lleva los valores por defecto: ni lado ni punto.
            assertEquals(mole, opened.moleDao().getMole("owner", "m"))
            assertEquals(listOf(analysis), opened.moleDao().getAnalysisHistory("owner", "m"))
            LocalObservationStore(opened).place("owner", "m", BodyPoint(BodySide.BACK, 0.3, 0.4), BodyRegionId.TORSO)
            assertEquals(BodyPoint(BodySide.BACK, 0.3, 0.4), mapper.toModel(opened.moleDao().getMole("owner", "m")!!).bodyPoint)
        } finally { helper.close(); migrated?.close(); context.deleteDatabase(name) }
    }

    @Test fun placingChangesOnlyThePlaceAndNewPhotosKeepIt() = withDatabase { db ->
        val store = LocalObservationStore(db)
        val dao = db.moleDao()
        store.create(mole(), analysis("first"))
        val before = dao.getMole("owner", "m")!!
        val point = BodyPoint(BodySide.FRONT, 0.52, 0.31)
        store.place("owner", "m", point, BodyRegionId.HEAD)
        // La zona conocida no cambia aunque el punto diga otra, y tampoco la fecha.
        assertEquals(before.copy(bodySide = "front", bodyPointX = 0.52, bodyPointY = 0.31), dao.getMole("owner", "m"))
        store.append("owner", "m", analysis("second"))
        assertEquals(point, mapper.toModel(dao.getMole("owner", "m")!!).bodyPoint)
        val reader = LocalMoleReadRepository(context, db, privateImageStore(context), Dispatchers.IO)
        assertEquals(point, reader.observeMoles("owner", MoleListQuery(), 10).first().items.single().bodyPoint)
        store.place("owner", "m", null, BodyRegionId.TORSO)
        val removed = dao.getMole("owner", "m")!!
        assertEquals("unspecified", removed.bodySide)
        assertNull(removed.bodyPointX)
        assertNull(removed.bodyPointY)
        assertEquals(2, removed.analysisCount)
    }

    @Test fun oldMoleWithoutAZoneTakesItFromThePointAndKeepsItsLabel() = withDatabase { db ->
        val store = LocalObservationStore(db)
        store.create(moleWithoutAZone(), analysis("first"))
        store.place("owner", "m", null, BodyRegionId.LEFT_ARM)
        assertEquals("unknown", db.moleDao().getMole("owner", "m")!!.bodyRegionId)
        store.place("owner", "m", BodyPoint(BodySide.BACK, 0.1, 0.4), BodyRegionId.LEFT_ARM)
        val placed = db.moleDao().getMole("owner", "m")!!
        assertEquals("left_arm", placed.bodyRegionId)
        assertEquals("Etiqueta original", placed.bodyPart)
    }

    @Test fun aZoneTakenFromThePointIsCorrectedWithItAndIsLostWithIt() = withDatabase { db ->
        val store = LocalObservationStore(db)
        store.create(moleWithoutAZone(), analysis("first"))
        suspend fun region() = db.moleDao().getMole("owner", "m")!!.bodyRegionId
        store.place("owner", "m", BodyPoint(BodySide.BACK, 0.1, 0.4), BodyRegionId.LEFT_ARM)
        store.append("owner", "m", analysis("second"))
        store.place("owner", "m", BodyPoint(BodySide.FRONT, 0.5, 0.3), BodyRegionId.TORSO)
        assertEquals("torso", region())
        store.place("owner", "m", null, BodyRegionId.TORSO)
        assertEquals("unknown", region())
    }

    @Test fun aZoneChosenWhenSavingIsNeverLost() = withDatabase { db ->
        val store = LocalObservationStore(db)
        store.create(mole(), analysis("first"))
        suspend fun region() = db.moleDao().getMole("owner", "m")!!.bodyRegionId
        store.place("owner", "m", BodyPoint(BodySide.FRONT, 0.5, 0.3), BodyRegionId.TORSO)
        store.place("owner", "m", BodyPoint(BodySide.BACK, 0.1, 0.4), BodyRegionId.LEFT_ARM)
        assertEquals("torso", region())
        store.place("owner", "m", null, BodyRegionId.TORSO)
        assertEquals("torso", region())
    }

    @Test fun anotherOwnerCannotPlaceTheMole() = withDatabase { db ->
        val store = LocalObservationStore(db)
        store.create(mole(), analysis("first"))
        val before = db.moleDao().getMole("owner", "m")
        assertThrows(NoSuchElementException::class.java) {
            runBlocking { store.place("another", "m", BodyPoint(BodySide.BACK, 0.5, 0.5), BodyRegionId.TORSO) }
        }
        assertEquals(before, db.moleDao().getMole("owner", "m"))
    }

    private fun withDatabase(test: suspend (SkinCareDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, SkinCareDatabase::class.java).build()
        try { runBlocking { test(db) } } finally { db.close() }
    }

    /** La base tal como la creaba la versión 3, a partir de su esquema exportado. */
    private fun versionThree(name: String): SupportSQLiteOpenHelper {
        val schema = JSONObject(instrumentation.context.assets
            .open("com.monsteraltech.skincare.body.mole.data.local.SkinCareDatabase/3.json")
            .bufferedReader().use { it.readText() }).getJSONObject("database")
        return FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.getJSONArray("indices")
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val queries = schema.getJSONArray("setupQueries")
                    for (i in 0 until queries.length()) db.execSQL(queries.getString(i))
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
    }

    private fun insert(db: SupportSQLiteDatabase, table: String, row: Any) {
        val values = JSONObject(Gson().toJson(row)).apply { remove("bodySide") }
        val keys = values.keys().asSequence().toList()
        db.execSQL("INSERT INTO $table (${keys.joinToString(",")}) VALUES (${keys.joinToString(",") { "?" }})",
            keys.map { values.get(it) }.toTypedArray())
    }
}
