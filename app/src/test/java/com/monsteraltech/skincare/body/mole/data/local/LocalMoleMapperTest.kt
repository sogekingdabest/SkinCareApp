package com.monsteraltech.skincare.body.mole.data.local

import java.time.Instant
import com.monsteraltech.skincare.body.mole.model.ABCDEScores
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.model.MoleData
import java.util.Date
import org.junit.Assert.assertEquals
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
                diameterScore = 1f,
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

    @Test
    fun `a stored diameter without the uncalibrated marker keeps its historical score`() {
        val legacy = mapper.toEntity(
            AnalysisData(id = "old", moleId = "mole-1", abcdeScores = ABCDEScores(diameterScore = 2f)),
            "user-1"
        )
        assertEquals(2f, mapper.toModel(legacy).abcdeScores.diameterScore)
        val zero = mapper.toEntity(AnalysisData(id = "old-zero", moleId = "mole-1"), "user-1")
        assertEquals(0f, mapper.toModel(zero).abcdeScores.diameterScore)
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
}
