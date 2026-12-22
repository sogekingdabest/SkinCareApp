package com.monsteraltech.skincare.backup

import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import com.google.gson.Gson
import com.monsteraltech.skincare.account.AccountSettings
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.data.local.LocalMoleMapper
import com.monsteraltech.skincare.body.mole.data.local.LocalObservationStore
import com.monsteraltech.skincare.body.mole.data.local.SkinCareDatabase
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.data.identity.ActiveProfile
import com.monsteraltech.skincare.data.image.FilePrivateImageStore
import com.monsteraltech.skincare.data.image.PrivateImageStore
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupConsistencyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val mapper = LocalMoleMapper()
    private lateinit var database: SkinCareDatabase
    private lateinit var observations: LocalObservationStore
    private lateinit var root: File
    private lateinit var images: FilePrivateImageStore
    private val profile = TestProfile()
    private val settings = TestSettings()

    @Before fun setup() {
        root = Files.createTempDirectory(context.cacheDir.toPath(), "backup_consistency_").toFile()
        images = FilePrivateImageStore(File(root, "private"), File(root, "legacy"), File(root, "cache"))
        database = Room.inMemoryDatabaseBuilder(context, SkinCareDatabase::class.java).build()
        observations = LocalObservationStore(database)
    }
    @After fun close() {
        database.close()
        check(root.canonicalFile.toPath().startsWith(context.cacheDir.canonicalFile.toPath()))
        root.deleteRecursively()
    }

    private fun service(store: PrivateImageStore = images) = LocalBackupService(context, database, profile, settings, store,
        BackupRestoreCoordinator(store, Dispatchers.IO), BackupRecordRestorer(database, store), Dispatchers.IO)

    private fun analysis(id: String, image: String, time: Long = 1000) = mapper.toEntity(AnalysisData(
        id = id, moleId = "m", description = id, analysisResult = "result-$id", imageUrl = image,
        riskLevel = "LOW", recommendation = "fixture", createdAt = Instant.ofEpochMilli(time)), profile.ownerId)

    private fun photo(name: String): String {
        val source = File(root, name).apply { writeText("bytes-$name") }
        return images.save(source, profile.ownerId)
    }
    private fun password() = "fixture-password".toCharArray()
    private fun imageCount() = File(root, "private").walkTopDown().count { it.isFile }

    @Test fun encryptedRoundTripAcrossProfilesAndRepeatedImportPreserveStableIDsAndFiles() = runBlocking {
        val first = analysis("first", photo("first-photo"))
        observations.create(mapper.toEntity(MoleData(id = "m", userId = profile.ownerId, title = "Source")), first)
        observations.append(profile.ownerId, "m", analysis("second", photo("second-photo"), 2000))
        val source = observations.current(profile.ownerId, "m")
        val backup = File(root, "copy.skb")
        assertEquals(2, service().exportTo(Uri.fromFile(backup), password()).getOrThrow().imageCount)
        profile.owner = "target"
        val imported = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(BackupSummary(1, 2, 2), imported.summary)
        val targetMole = database.moleDao().getAllMoles("target").single()
        val targetBefore = observations.current("target", targetMole.id)
        assertNotEquals("m", targetMole.id)
        assertEquals("result-second", targetBefore.analysis!!.analysisResult)
        val count = imageCount()
        val repeated = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(BackupSummary(0, 0, 0), repeated.summary)
        assertTrue(RestoreWarning.EXISTING_DATA_PRESERVED in repeated.warnings)
        assertEquals(targetBefore, observations.current("target", targetMole.id))
        assertEquals(count, imageCount())
        assertEquals(source, observations.current("source", "m"))
        assertEquals("target", settings.lastWrite!!.userId)
        assertFalse(settings.lastWrite!!.autoBackup)
        database.withTransaction {
            database.openHelper.writableDatabase.execSQL("DELETE FROM mole_analyses WHERE userId = ?", arrayOf("source"))
            database.openHelper.writableDatabase.execSQL("DELETE FROM moles WHERE userId = ?", arrayOf("source"))
        }
        val afterSourceDeletion = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(BackupSummary(0, 0, 0), afterSourceDeletion.summary)
        assertEquals(listOf(targetMole.id), database.moleDao().getAllMoles("target").map { it.id })
        assertEquals(targetBefore, observations.current("target", targetMole.id))
        assertEquals(count, imageCount())
    }

    @Test fun restoringAnOlderCopyKeepsLocalCurrentObservationAndManualAnnotations() = runBlocking {
        observations.create(mapper.toEntity(MoleData(id = "m", userId = profile.ownerId)), analysis("first", photo("first-photo")))
        val backup = File(root, "old.skb")
        service().exportTo(Uri.fromFile(backup), password()).getOrThrow()
        observations.append(profile.ownerId, "m", analysis("latest", photo("latest-photo"), 3000))
        observations.annotate(profile.ownerId, "m", "first", mapOf("userTotal" to 9))
        val before = observations.current(profile.ownerId, "m")
        val fileCount = imageCount()
        service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(before, observations.current(profile.ownerId, "m"))
        assertEquals(9.0, mapper.toModel(database.moleDao().getAnalysis(profile.ownerId, "m", "first")!!).analysisMetadata["userTotal"])
        assertEquals(fileCount, imageCount())
    }

    @Test fun missingSourceImagePreventsExportFromTruncatingTheDestination() = runBlocking {
        val reference = photo("photo")
        observations.create(mapper.toEntity(MoleData(id = "m", userId = profile.ownerId)), analysis("first", reference))
        images.delete(reference)
        val destination = File(root, "existing.skb").apply { writeText("original destination") }
        val secret = password()
        assertTrue(service().exportTo(Uri.fromFile(destination), secret).isFailure)
        assertEquals("original destination", destination.readText())
        assertTrue(secret.all { it == '\u0000' })
    }

    @Test fun restoringRecoversMissingPhotoWithoutReplacingClinicalFieldsOrAnnotations() = runBlocking {
        val reference = photo("photo")
        observations.create(mapper.toEntity(MoleData(id = "m", userId = profile.ownerId)), analysis("first", reference))
        val backup = File(root, "repair.skb")
        service().exportTo(Uri.fromFile(backup), password()).getOrThrow()
        observations.annotate(profile.ownerId, "m", "first", mapOf("userTotal" to 4))
        val before = observations.current(profile.ownerId, "m").analysis!!
        images.delete(reference)
        val restored = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(1, restored.summary.imageCount)
        val after = observations.current(profile.ownerId, "m").analysis!!
        assertTrue(images.resolve(after.imagePath)?.isFile == true)
        assertEquals(before, after.copy(imagePath = before.imagePath))
    }

    @Test fun settingsFailureAfterActualRoomCommitReportsWarningAndKeepsRecoveredPhoto() = runBlocking {
        val backup = rawBackup(includePhoto = true)
        settings.fail = true
        val report = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertEquals(BackupSummary(1, 1, 1), report.summary)
        assertTrue(RestoreWarning.SETTINGS_NOT_RESTORED in report.warnings)
        val current = observations.current(profile.ownerId, "m")
        assertTrue(images.resolve(current.analysis!!.imagePath)?.isFile == true)
    }

    @Test fun oldArchiveOmittingPhotosIsAcceptedWithExplicitWarning() = runBlocking {
        val backup = rawBackup(includePhoto = false)
        val report = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
        assertTrue(RestoreWarning.MISSING_IMAGES in report.warnings)
        assertEquals("", observations.current(profile.ownerId, "m").analysis!!.imagePath)
    }

    @Test fun profileChangeDuringCopyRollsBackOwnedFilesAndNeverWritesAnotherProfile() = runBlocking {
        val backup = rawBackup(includePhoto = true)
        val switching = object : PrivateImageStore by images {
            override fun save(source: File, ownerId: String) = images.save(source, ownerId).also { profile.owner = "another" }
        }
        val secret = password()
        assertTrue(service(switching).importFrom(Uri.fromFile(backup), secret).isFailure)
        assertTrue(database.moleDao().getAllMoles("source").isEmpty())
        assertTrue(database.moleDao().getAllMoles("another").isEmpty())
        assertEquals(0, imageCount())
        assertNull(settings.lastWrite)
        assertTrue(secret.all { it == '\u0000' })
    }

    @Test fun placeOnTheBodySurvivesTheCopyAndOnlyCompletesUnplacedMoles() = runBlocking {
        val point = BodyPoint(BodySide.BACK, 0.4375, 0.2)
        val dao = database.moleDao()
        observations.create(mapper.toEntity(MoleData(id = "m", userId = profile.ownerId, bodyRegionId = BodyRegionId.TORSO,
            bodyPart = "Torso", bodyPartColorCode = "#FFFFC90E")), analysis("first", photo("photo")))
        observations.place(profile.ownerId, "m", point, BodyRegionId.TORSO)
        val backup = File(root, "placed.skb")
        service().exportTo(Uri.fromFile(backup), password()).getOrThrow()
        suspend fun restored(): BodyPoint? {
            service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
            return mapper.toModel(dao.getAllMoles(profile.ownerId).single()).bodyPoint
        }
        // Lo que ya está situado en el móvil manda sobre la copia.
        val moved = BodyPoint(BodySide.FRONT, 0.5, 0.3)
        observations.place(profile.ownerId, "m", moved, BodyRegionId.TORSO)
        assertEquals(moved, restored())
        observations.place(profile.ownerId, "m", null, BodyRegionId.TORSO)
        assertEquals(point, restored())
        profile.owner = "target"
        assertEquals(point, restored())
    }

    @Test fun aNewerCopyGivesItsZoneToAMoleRestoredWithoutOne() = runBlocking {
        val point = BodyPoint(BodySide.BACK, 0.1, 0.4)
        val dao = database.moleDao()
        val old = rawBackup(includePhoto = true, version = 1, label = "Etiqueta antigua", color = "")
        val placed = File(root, "placed.skb")
        suspend fun restore(file: File) = service().importFrom(Uri.fromFile(file), password()).getOrThrow()
        suspend fun mole() = dao.getAllMoles(profile.ownerId).single()
        profile.owner = "other-phone"
        restore(old)
        observations.place(profile.ownerId, mole().id, point, BodyRegionId.LEFT_ARM)
        service().exportTo(Uri.fromFile(placed), password()).getOrThrow()

        profile.owner = "this-phone"
        restore(old)
        assertEquals(BodyRegionId.UNKNOWN.value, mole().bodyRegionId)
        restore(placed)
        assertEquals(BodyRegionId.LEFT_ARM.value, mole().bodyRegionId)
        assertEquals(point, mapper.toModel(mole()).bodyPoint)
        // Si aquí se corrige el sitio, la zona corregida también manda sobre la copia.
        val corrected = BodyPoint(BodySide.FRONT, 0.5, 0.3)
        observations.place(profile.ownerId, mole().id, corrected, BodyRegionId.TORSO)
        restore(placed)
        assertEquals(BodyRegionId.TORSO.value, mole().bodyRegionId)
        assertEquals(corrected, mapper.toModel(mole()).bodyPoint)
    }

    @Test fun realArchivesFromEveryOlderVersionAreRestoredWithoutAPlace() = runBlocking {
        for (version in 1..3) {
            profile.owner = "restored-v$version"
            val backup = rawBackup(includePhoto = true, version = version)
            val report = service().importFrom(Uri.fromFile(backup), password()).getOrThrow()
            assertEquals("v$version", BackupSummary(1, 1, 1), report.summary)
            val mole = database.moleDao().getAllMoles(profile.ownerId).single()
            assertEquals("v$version", BodyRegionId.TORSO.value, mole.bodyRegionId)
            assertEquals("v$version", BodySide.UNSPECIFIED.value, mole.bodySide)
            assertNull("v$version", mole.bodyPointX)
            assertNotNull("v$version", observations.current(profile.ownerId, mole.id).analysis)
        }
    }

    /** La copia tal como la escribía cada versión: sin los campos que entonces no existían. */
    private fun rawBackup(
        includePhoto: Boolean, version: Int = 2, label: String = "Torso", color: String = "#FFFFC90E"
    ): File {
        val entry = "images/${"a".repeat(64)}.bin"
        val savedAnalysis = analysis("capture", "original.jpg")
        val mole = mapper.toEntity(MoleData(id = "m", userId = profile.ownerId, analysisCount = 1,
            aiResult = "result", currentAnalysisId = "capture", imageUrl = "original.jpg", bodyRegionId = BodyRegionId.TORSO,
            bodyPart = label, bodyPartColorCode = color))
        val payload = BackupPayload(version, 1000, listOf(mole), if (version == 1) emptyList() else listOf(savedAnalysis),
            if (includePhoto) mapOf("original.jpg" to entry) else emptyMap(), AccountSettings(autoBackup = true))
        return File(root, "raw.skb").also { file -> file.outputStream().use { output ->
            EncryptedBackupCodec().encrypt(output, password()) { plain ->
                val data = DataOutputStream(plain)
                val tree = Gson().toJsonTree(payload).asJsonObject
                tree.getAsJsonArray("moles").forEach { stored ->
                    stored.asJsonObject.remove("bodySide")
                    if (version < 3) stored.asJsonObject.remove("bodyRegionId")
                    if (version < 2) stored.asJsonObject.remove("currentAnalysisId")
                }
                val json = tree.toString().toByteArray(Charsets.UTF_8)
                data.writeInt(json.size); data.write(json); data.writeInt(if (includePhoto) 1 else 0)
                if (includePhoto) { data.writeUTF(entry); data.writeLong(5); data.write("photo".toByteArray()) }
            }
        } }
    }

    private class TestProfile : ActiveProfile {
        var owner = "source"
        override val ownerId get() = owner
        override val isLocal = true
        override fun activateLocalProfile() = owner
        override fun activateAccountProfile() = Unit
        override fun clear() = Unit
    }
    private class TestSettings : BackupSettingsStore {
        var fail = false
        var lastWrite: AccountSettings? = null
        override suspend fun read(ownerId: String) = AccountSettings(userId = ownerId)
        override suspend fun write(settings: AccountSettings, ownerId: String): Boolean {
            lastWrite = settings
            return !fail
        }
    }
}
