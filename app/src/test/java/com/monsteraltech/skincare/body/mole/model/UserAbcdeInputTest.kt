package com.monsteraltech.skincare.body.mole.model

import com.monsteraltech.skincare.analysis.AbcdeScoring
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput.Companion.ComparisonBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UserAbcdeInputTest {

    @Test
    fun `total pondera cada criterio segun la formula del analisis`() {
        val input = UserAbcdeInput(asymmetry = 2f, border = 8f, color = 6f, diameter = 5f, evolution = 0f)
        // (2*1.3) + (8*0.1) + (6*0.5) + (5*0.5) = 2.6 + 0.8 + 3.0 + 2.5 = 8.9
        assertEquals(8.9f, input.total(), 0.001f)
    }

    @Test
    fun `la evolucion no cambia el total, igual que en la app`() {
        val base = UserAbcdeInput(asymmetry = 1f, border = 1f, color = 1f, diameter = 1f, evolution = 0f)
        assertEquals(base.total(), base.copy(evolution = 3f).total(), 0f)
    }

    @Test
    fun `sin D medido por la app el total del usuario usa su misma renormalizacion`() {
        // El usuario coincide con la app en A, B y C y deja D a 0.
        val input = UserAbcdeInput(asymmetry = 2f, border = 4f, color = 3f, diameter = 0f)
        val appTotal = AbcdeScoring.totalScore(2f, 4f, 3f, diameter = null)

        assertEquals(appTotal, input.totalComparableTo(appDiameterScore = null), 1e-5f)
        assertEquals(ComparisonBucket.SIMILAR, UserAbcdeInput.comparisonBucket(appTotal, input.totalComparableTo(null)))
        // Antes se comparaba la suma en bruto: 4,5 frente a 6,26, "algunas diferencias".
        assertEquals(4.5f, input.total(), 1e-5f)
        // Su D tampoco cuenta mientras la app no lo mida.
        assertEquals(input.totalComparableTo(null), input.copy(diameter = 5f).totalComparableTo(null), 0f)
    }

    @Test
    fun `con D medido por la app el total comparable es el total completo`() {
        val input = UserAbcdeInput(asymmetry = 1f, border = 2f, color = 3f, diameter = 2f)
        assertEquals(input.total(), input.totalComparableTo(appDiameterScore = 2f), 0f)
    }

    @Test
    fun `sin valores el total es cero`() {
        assertEquals(0f, UserAbcdeInput().total(), 0.0f)
    }

    @Test
    fun `los buckets de comparacion siguen los cortes de diferencia`() {
        assertEquals(ComparisonBucket.SIMILAR, UserAbcdeInput.comparisonBucket(5f, 5.5f))
        assertEquals(ComparisonBucket.SOMEWHAT_SIMILAR, UserAbcdeInput.comparisonBucket(5f, 7f))
        assertEquals(ComparisonBucket.SOME_DIFFERENCES, UserAbcdeInput.comparisonBucket(5f, 9f))
        assertEquals(ComparisonBucket.VERY_DIFFERENT, UserAbcdeInput.comparisonBucket(5f, 11f))
    }

    @Test
    fun `la diferencia es simetrica`() {
        assertEquals(
            UserAbcdeInput.difference(3f, 8f),
            UserAbcdeInput.difference(8f, 3f),
            0.0f
        )
    }

    @Test
    fun `el mapa de metadatos incluye todas las claves y el total`() {
        val input = UserAbcdeInput(asymmetry = 1f, border = 2f, color = 3f, diameter = 4f, evolution = 1f)
        val map = input.toMetadataMap()
        assertEquals(1f, map["userAsymmetry"])
        assertEquals(2f, map["userBorder"])
        assertEquals(3f, map["userColor"])
        assertEquals(4f, map["userDiameter"])
        assertEquals(1f, map["userEvolution"])
        assertEquals(input.total(), map["userTotal"] as Float, 0.001f)
    }

    @Test
    fun `fromMetadata reconstruye los valores guardados`() {
        val original = UserAbcdeInput(asymmetry = 1.5f, border = 4f, color = 2f, diameter = 3f, evolution = 1f)
        val restored = UserAbcdeInput.fromMetadata(original.toMetadataMap())
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun `fromMetadata devuelve null si no hay valores de usuario`() {
        assertNull(UserAbcdeInput.fromMetadata(emptyMap()))
        assertNull(UserAbcdeInput.fromMetadata(mapOf("title" to "lunar", "bodyPart" to "Torso")))
    }

    @Test
    fun `fromMetadata acepta valores numericos de distintos tipos`() {
        // Firestore puede devolver Double o Long en lugar de Float.
        val metadata = mapOf<String, Any>(
            "userAsymmetry" to 1.5,
            "userBorder" to 4L
        )
        val restored = UserAbcdeInput.fromMetadata(metadata)
        assertNotNull(restored)
        assertEquals(1.5f, restored!!.asymmetry, 0.0f)
        assertEquals(4f, restored.border, 0.0f)
    }
}
