package com.monsteraltech.skincare.body.mole.data.local

import java.time.Instant
import com.monsteraltech.skincare.analysis.AbcdeScoring
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMoleMapperTest {
    private val mapper = LocalMoleMapper()

    @Test
    fun `mole keeps health fields after local round trip`() {
        val timestamp = Instant.ofEpochMilli(1_700_000_000_000L)
        val mole = MoleData(
            id = "mole-1",
            currentAnalysisId = "observation-2",
            userId = "user-1",
            title = "Seguimiento",
            description = "Cambio reciente",
            bodyPart = "Torso",
            bodyPartColorCode = "#FFFFC90E",
            imageUrl = "mole_images/user-1/image.jpg",
            aiResult = "Resultado local",
            createdAt = timestamp,
            updatedAt = timestamp,
            analysisCount = 2,
            lastAnalysisDate = timestamp,
            firstAnalysisDate = timestamp,
            aiProbability = 0.73,
            aiConfidence = 0.82,
            riskLevel = "MEDIUM",
            combinedScore = 0.61,
            abcdeAsymmetry = 1.2,
            abcdeBorder = 2.3,
            abcdeColor = 3.4,
            abcdeDiameter = 1.1,
            abcdeTotalScore = 8.0,
            recommendation = "Consultar cambios",
            analysisMetadata = mapOf("userEvolution" to 2.0, "source" to "on-device")
        )

        val restored = mapper.toModel(mapper.toEntity(mole))

        assertEquals(mole.id, restored.id)
        assertEquals(mole.currentAnalysisId, restored.currentAnalysisId)
        assertEquals(mole.imageUrl, restored.imageUrl)
        assertEquals(mole.aiProbability, restored.aiProbability)
        assertEquals(mole.abcdeTotalScore, restored.abcdeTotalScore)
        assertEquals(mole.createdAt.toEpochMilli(), restored.createdAt.toEpochMilli())
        assertEquals("on-device", restored.analysisMetadata["source"])
        assertNotNull(restored.analysisMetadata["userEvolution"])
    }

    @Test
    fun `analysis keeps scores and metadata after local round trip`() {
        val analysis = AnalysisData(
            id = "analysis-1",
            moleId = "mole-1",
            description = "Nueva observación",
            analysisResult = "Resultado",
            aiProbability = 0.45f,
            aiConfidence = 0.76f,
            abcdeScores = ABCDEScores(
                asymmetryScore = 1f,
                borderScore = 2f,
                colorScore = 3f,
                diameterScore = null,
                evolutionScore = 2f,
                totalScore = 9f
            ),
            combinedScore = 0.54f,
            riskLevel = "MEDIUM",
            recommendation = "Seguimiento",
            imageUrl = "mole_images/user-1/analysis.jpg",
            analysisMetadata = mapOf("validCapture" to true)
        )

        val restored = mapper.toModel(mapper.toEntity(analysis, "user-1"))

        assertEquals(analysis.id, restored.id)
        assertEquals(analysis.abcdeScores, restored.abcdeScores)
        assertEquals(analysis.combinedScore, restored.combinedScore)
        assertEquals(true, restored.analysisMetadata["validCapture"])
    }
    @Test
    fun `an unmeasured diameter survives the not-null column as an explicit state`() {
        val analysis = AnalysisData(
            id = "analysis-2",
            moleId = "mole-1",
            analysisResult = "Resultado",
            riskLevel = "LOW",
            recommendation = "Seguimiento",
            abcdeScores = ABCDEScores(asymmetryScore = 1f, diameterScore = null, totalScore = 3f),
            analysisMetadata = mapOf("validCapture" to true)
        )

        val entity = mapper.toEntity(analysis, "user-1")
        assertEquals(0f, entity.diameterScore)
        assertTrue(entity.analysisMetadataJson.contains("\"diameterMeasurement\":\"UNCALIBRATED\""))

        val restored = mapper.toModel(entity)
        assertNull(restored.abcdeScores.diameterScore)
        assertEquals(analysis.abcdeScores, restored.abcdeScores)
        assertEquals(true, restored.analysisMetadata["validCapture"])
    }

    private fun legacyEntity(diameter: Float, total: Float) = mapper.toEntity(
        AnalysisData(
            id = "old", moleId = "mole-1",
            abcdeScores = ABCDEScores(asymmetryScore = 1f, borderScore = 2f, colorScore = 1f,
                diameterScore = diameter, totalScore = total)
        ),
        "user-1"
    )

    @Test
    fun `an older record's screen-scale diameter reads as unmeasured with the current total`() {
        // Fórmula antigua: 1,3 + 0,2 + 0,5 + 0,5·2 = 3,0, con D sacado del DPI de la pantalla.
        val entity = legacyEntity(diameter = 2f, total = 3f)
        assertFalse(entity.analysisMetadataJson.contains("diameterMeasurement"))

        val restored = mapper.toModel(entity)

        assertNull(restored.abcdeScores.diameterScore)
        assertEquals(AbcdeScoring.totalScore(1f, 2f, 1f, diameter = null), restored.abcdeScores.totalScore, 1e-5f)
        assertEquals(ABCDEScores.DIAMETER_LEGACY_SCREEN_SCALE,
            restored.analysisMetadata[ABCDEScores.DIAMETER_MEASUREMENT_KEY])
        // Las columnas no se tocan: el backup exporta la entidad tal cual.
        assertEquals(2f, entity.diameterScore)
        assertEquals(3f, entity.totalScore)
    }

    @Test
    fun `an older total that does not follow the old formula is kept`() {
        val restored = mapper.toModel(legacyEntity(diameter = 2f, total = 7f))
        assertNull(restored.abcdeScores.diameterScore)
        assertEquals(7f, restored.abcdeScores.totalScore, 0f)
    }

    @Test
    fun `annotating an older record keeps its own marker instead of the uncalibrated one`() {
        val entity = legacyEntity(diameter = 2f, total = 3f)
        val legacy = mapper.toModel(entity)
        // Como LocalObservationStore.annotate: solo se reescribe el JSON de metadatos.
        val json = mapper.toEntity(
            legacy.copy(analysisMetadata = legacy.analysisMetadata + ("note" to "x")), "user-1"
        ).analysisMetadataJson
        val annotated = entity.copy(analysisMetadataJson = json)

        assertTrue(json.contains("\"diameterMeasurement\":\"LEGACY_SCREEN_SCALE\""))
        assertEquals(legacy.abcdeScores, mapper.toModel(annotated).abcdeScores)
    }

    @Test
    fun `the mole summary never copies an unmeasured diameter as zero`() {
        val uncalibrated = mapper.toEntity(
            AnalysisData(id = "new", moleId = "mole-1", abcdeScores = ABCDEScores(diameterScore = null)), "user-1")
        assertEquals(0f, uncalibrated.diameterScore)
        assertNull(mapper.summaryScores(uncalibrated).diameterScore)

        val legacy = mapper.summaryScores(legacyEntity(diameter = 2f, total = 3f))
        assertNull(legacy.diameterScore)
        assertEquals(AbcdeScoring.totalScore(1f, 2f, 1f, diameter = null), legacy.totalScore, 1e-5f)
    }

    @Test fun `region identity roundtrips without depending on stored name or color`() {
        val original = com.monsteraltech.skincare.body.mole.model.MoleData(id = "m", userId = "owner",
            bodyPart = "Changed label", bodyPartColorCode = "#AABBCC",
            bodyRegionId = com.monsteraltech.skincare.body.domain.BodyRegionId.RIGHT_ARM)
        val entity = LocalMoleMapper().toEntity(original)
        assertEquals("right_arm", entity.bodyRegionId)
        val restored = LocalMoleMapper().toModel(entity)
        assertEquals(original.bodyRegionId, restored.bodyRegionId)
        assertEquals(original.bodyPartColorCode, restored.bodyPartColorCode)
        assertEquals(original.bodyPart, restored.bodyPart)
    }

    @Test
    fun `the place on the body survives the round trip and incomplete data counts as unplaced`() {
        val point = BodyPoint(BodySide.BACK, 0.25, 0.75)
        val stored = mapper.toEntity(MoleData(id = "m", bodyPoint = point))
        assertEquals("back", stored.bodySide)
        assertEquals(point, mapper.toModel(stored).bodyPoint)

        val sideOnly = mapper.toModel(mapper.toEntity(MoleData(id = "m", bodySide = BodySide.FRONT)))
        assertEquals(BodySide.FRONT, sideOnly.bodySide)
        assertNull(sideOnly.bodyPoint)

        val untouched = mapper.toModel(mapper.toEntity(MoleData(id = "m")))
        assertEquals(BodySide.UNSPECIFIED, untouched.bodySide)
        assertNull(untouched.bodyPoint)

        val broken = listOf(stored.copy(bodyPointY = null), stored.copy(bodyPointX = 1.2), stored.copy(bodySide = "unspecified"),
            stored.copy(bodySide = "sideways"))
        for (entity in broken) assertNull(mapper.toModel(entity).bodyPoint)
    }
}
