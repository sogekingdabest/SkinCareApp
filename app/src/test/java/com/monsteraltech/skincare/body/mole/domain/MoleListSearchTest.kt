package com.monsteraltech.skincare.body.mole.domain

import com.monsteraltech.skincare.body.mole.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class MoleListSearchTest {
    private val entry = MoleListEntry("m", "ÁREA NUEVA", "Texto", "Brazo", "zone", "", "Resultado estable", 72, 1577880000000, null)
    private fun matches(query: MoleListQuery) = MoleListSearch.matches(entry, query) { "Espalda" }
    @Test fun `body search preserves Unicode case matching and analysis text`() {
        assertTrue(matches(MoleListQuery("área")))
        assertTrue(matches(MoleListQuery("estable")))
        assertFalse(matches(MoleListQuery("brazo")))
    }
    @Test fun `selector matches any token against dates body region and count`() {
        assertTrue(matches(MoleListQuery("unmatched brazo", selector = true)))
        assertTrue(matches(MoleListQuery("72", selector = true)))
        assertTrue(matches(MoleListQuery("2020", selector = true)))
    }
    @Test fun `selector finds the zone on screen and the one saved with the mole`() {
        assertTrue(matches(MoleListQuery("espalda", selector = true)))
        assertTrue(matches(MoleListQuery("brazo", selector = true)))
        assertFalse(matches(MoleListQuery("espalda")))
    }
    @Test fun `blank queries include every record and absent dates are safe`() {
        assertTrue(matches(MoleListQuery("  ", selector = true)))
        assertFalse(matches(MoleListQuery("no-match", selector = true)))
    }
}
