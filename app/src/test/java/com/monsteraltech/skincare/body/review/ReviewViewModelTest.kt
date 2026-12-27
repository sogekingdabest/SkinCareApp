package com.monsteraltech.skincare.body.review

import androidx.lifecycle.SavedStateHandle
import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.account.AccountResult
import com.monsteraltech.skincare.account.AccountSettings
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleListPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.review.ReviewViewModel.UiState
import com.monsteraltech.skincare.data.identity.ActiveProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<MoleReadRepository>()
    private val account = mockk<AccountProfileRepository>()
    private val profile = mockk<ActiveProfile> { every { ownerId } returns "fixture" }
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private val entries = MutableStateFlow(listOf(entry("codo", 8), entry("reciente", 2), entry("muslo", 30), entry("sien", 12)))

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { repository.observeMoles(any(), any(), any()) } answers { entries.map { MoleListPage(it, it.size, it.size) } }
        coEvery { account.getUserSettings() } returns
            AccountResult.success(AccountSettings(userId = "fixture", moleCheckupFrequency = 7))
    }

    @After fun close() { Dispatchers.resetMain() }

    @Test fun `goes through the due moles from the most overdue and advances when one has a new photo`() = runTest(dispatcher) {
        val model = start()
        assertEquals(step("muslo", 1, false, false, false), model.summary())
        photograph("muslo")
        assertEquals(step("sien", 2, true, false, false), model.summary())
        photograph("sien"); photograph("codo")
        assertEquals("hechos=[muslo, sien, codo] luego=[] proxima=5", model.summary())
    }

    @Test fun `a mole that was not due at the start never joins the review`() = runTest(dispatcher) {
        val model = start()
        entries.value += entry("importado", 90); runCurrent()
        assertEquals(step("muslo", 1, false, false, false), model.summary())
    }

    @Test fun `postponed moles are skipped and offered again at the end`() = runTest(dispatcher) {
        val model = start()
        model.postpone(); runCurrent()
        assertEquals(step("sien", 2, false, false, false), model.summary())
        photograph("sien"); photograph("codo")
        assertEquals("hechos=[sien, codo] luego=[muslo] proxima=null", model.summary())
        // Al final ya no hay ninguno que dejar.
        model.postpone(); runCurrent()
        assertEquals("hechos=[sien, codo] luego=[muslo] proxima=null", model.summary())
        model.resume(); runCurrent()
        assertEquals(step("muslo", 1, false, true, true), model.summary())
        photograph("muslo")
        assertEquals("hechos=[muslo, sien, codo] luego=[] proxima=5", model.summary())
    }

    @Test fun `a mole deleted during the review stops counting`() = runTest(dispatcher) {
        val model = start()
        entries.value = entries.value.filter { it.id != "muslo" }; runCurrent()
        assertEquals(step("sien", 1, false, false), model.summary())
    }

    @Test fun `a restored process continues the same review where it was`() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val model = start(saved)
        model.postpone(); runCurrent()
        photograph("sien")
        assertEquals(step("codo", 3, false, true, false), model.summary())
        val restored = start(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        assertEquals(step("codo", 3, false, true, false), restored.summary())
    }

    @Test fun `pending consultations are named in their step and all of them at the end`() = runTest(dispatcher) {
        fun pending(step: NextStep) = Consultation("foto", now, Advice(step), seenAt = null, listOf("foto"))
        val consultations = mapOf("muslo" to pending(NextStep.CONSULT), "reciente" to pending(NextStep.CONSULT_NOW))
        every { repository.observeMoles(any(), any(), any()) } answers { entries.map { MoleListPage(it, it.size, it.size, consultations) } }
        val model = start()
        // No cambian el orden de la revisión, que va por el tiempo sin foto.
        assertEquals(step("muslo", 1, false, false, false), model.summary())
        assertEquals(NextStep.CONSULT, (model.uiState.value as UiState.Step).mole.consultation?.advice?.step)
        photograph("muslo"); photograph("sien"); photograph("codo")
        assertEquals(listOf("reciente", "muslo"), (model.uiState.value as UiState.Finished).toConsult.map { it.entry.id })
    }

    @Test fun `with nothing due it ends without having reviewed anything`() = runTest(dispatcher) {
        entries.value = listOf(entry("reciente", 2))
        assertEquals("hechos=[] luego=[] proxima=5", start().summary())
    }

    @Test fun `a missing profile never queries health records`() = runTest(dispatcher) {
        every { profile.ownerId } returns null
        assertEquals(UiState.Failed(authentication = true), start().uiState.value)
        verify(exactly = 0) { repository.observeMoles(any(), any(), any()) }
    }

    @Test fun `a failed read can be retried`() = runTest(dispatcher) {
        var attempt = 0
        every { repository.observeMoles(any(), any(), any()) } answers {
            if (++attempt == 1) flow { throw IOException("fixture") } else entries.map { MoleListPage(it, it.size, it.size) }
        }
        val model = start()
        assertEquals(UiState.Failed(authentication = false), model.uiState.value)
        model.retry(); runCurrent()
        assertEquals(step("muslo", 1, false, false, false), model.summary())
    }

    private fun TestScope.start(saved: SavedStateHandle = SavedStateHandle()): ReviewViewModel {
        val model = ReviewViewModel(repository, account, profile, Clock.fixed(now, ZoneOffset.UTC), saved)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.refresh(); runCurrent()
        return model
    }

    private fun TestScope.photograph(id: String) {
        entries.value = entries.value.map { if (it.id == id) entry(id, 0) else it }
        runCurrent()
    }

    private fun step(id: String, position: Int, vararg done: Boolean) = "$id $position ${done.toList()}"

    private fun ReviewViewModel.summary(): String = when (val state = uiState.value) {
        is UiState.Step -> "${state.mole.entry.id} ${state.position} ${state.turns}"
        is UiState.Finished -> "hechos=${state.reviewed.map { it.entry.id }} luego=${state.postponed.map { it.entry.id }} " +
            "proxima=${state.daysUntilNextReview}"
        else -> state.toString()
    }

    private fun entry(id: String, daysAgo: Long): MoleListEntry {
        val photo = now.minus(Duration.ofDays(daysAgo)).toEpochMilli()
        return MoleListEntry(id, id, "", "", "", "", "", 1, photo, photo, BodyRegionId.TORSO)
    }
}
