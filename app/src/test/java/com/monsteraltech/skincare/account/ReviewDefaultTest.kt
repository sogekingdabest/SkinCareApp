package com.monsteraltech.skincare.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewDefaultTest {
    private val former = AccountSettings(moleCheckupFrequency = 7)

    @Test fun `a new profile reviews its moles every thirty days`() {
        assertEquals(30, AccountSettings().moleCheckupFrequency)
        assertEquals(AccountSettings(), AccountSettings().withCurrentReviewDefault())
    }

    @Test fun `the seven days nobody chose become thirty`() {
        assertEquals(former.copy(moleCheckupFrequency = 30), former.withCurrentReviewDefault())
    }

    @Test fun `any other stored interval is left alone`() {
        listOf(1, 3, 14, 30, 60, 90).forEach { days ->
            val settings = AccountSettings(moleCheckupFrequency = days)
            assertEquals(settings, settings.withCurrentReviewDefault())
        }
    }

    @Test fun `an active weekly reminder stays weekly even after it is turned off`() {
        val weekly = former.copy(moleCheckupsEnabled = true).withCurrentReviewDefault()
        assertEquals(7, weekly.moleCheckupFrequency)
        val off = AccountSettingsPatch(moleCheckupsEnabled = false).applyTo(weekly)
        assertEquals(7, off.withCurrentReviewDefault().moleCheckupFrequency)
    }

    @Test fun `seven days picked on purpose are kept through later edits`() {
        val chosen = AccountSettingsPatch(moleCheckupFrequency = 7).applyTo(AccountSettings())
        assertTrue(chosen.moleCheckupFrequencyChosen)
        val edited = AccountSettingsPatch(notificationSound = false).applyTo(chosen)
        assertEquals(edited, edited.withCurrentReviewDefault())
        assertEquals(7, edited.moleCheckupFrequency)
    }
}
