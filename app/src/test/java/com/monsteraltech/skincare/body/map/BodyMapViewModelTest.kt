package com.monsteraltech.skincare.body.map

import androidx.lifecycle.SavedStateHandle
import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.account.AccountResult
import com.monsteraltech.skincare.account.AccountSettings
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.Consultation
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.map.BodyMapViewModel.UiState
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.mole.domain.model.MoleListPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BodyMapViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<MoleReadRepository>()
    private val account = mockk<AccountProfileRepository>()
    private val profile = TestProfile()
    private val clock = MovingClock(Instant.parse("2026-12-22T12:00:00Z"))
    private val entries = MutableStateFlow(listOf(entry("recent", 2), entry("old", 10)))
    private var settings = AccountSettings(userId = "fixture", moleCheckupFrequency = 7)

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { repository.observeMoles(any(), any(), any()) } answers {
            entries.map { MoleListPage(it, it.size, it.size) }
        }
        coEvery { account.getUserSettings() } answers { AccountResult.success(settings) }
    }

    @After fun close() { Dispatchers.resetMain() }

    @Test fun `uses the reminder interval of the profile and follows live changes`() = runTest(dispatcher) {
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(listOf("old"), model.ready().due.map { it.entry.id })
        entries.value = entries.value + entry("older", 40); runCurrent()
        assertEquals(listOf("older", "old"), model.ready().due.map { it.entry.id })
        verify(exactly = 1) { repository.observeMoles(any(), any(), any()) }
    }

    @Test fun `a pending consultation reaches the map and leaves it once attended`() = runTest(dispatcher) {
        val pending = MutableStateFlow(mapOf(
            "recent" to Consultation("photo", clock.now, Advice(NextStep.CONSULT_SOON), null, listOf("photo"))))
        every { repository.observeMoles(any(), any(), any()) } answers {
            pending.map { MoleListPage(entries.value, 2, 2, it) }
        }
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(listOf("recent"), model.ready().toConsult.map { it.entry.id })
        pending.value = emptyMap(); runCurrent()
        assertTrue(model.ready().toConsult.isEmpty())
    }

    @Test fun `coming back applies a new interval and a new day without going through loading`() = runTest(dispatcher) {
        val model = model()
        val seen = mutableListOf<UiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect(seen::add) }
        model.refresh(); runCurrent()
        settings = settings.copy(moleCheckupFrequency = 30)
        model.refresh(); runCurrent()
        assertTrue(model.ready().due.isEmpty())
        clock.now += Duration.ofDays(20)
        model.refresh(); runCurrent()
        assertEquals(listOf("old"), model.ready().due.map { it.entry.id })
        assertEquals(1, seen.count { it == UiState.Loading })
    }

    @Test fun `waits for the interval before saying what is due`() = runTest(dispatcher) {
        val pending = CompletableDeferred<AccountResult<AccountSettings>>()
        coEvery { account.getUserSettings() } coAnswers { pending.await() }
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(UiState.Loading, model.uiState.value)
        pending.complete(AccountResult.success(settings)); runCurrent()
        assertEquals(1, model.ready().due.size)
    }

    @Test fun `unreadable or foreign settings fall back to the interval of a new profile`() = runTest(dispatcher) {
        coEvery { account.getUserSettings() } throws IOException("fixture")
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(AccountSettings().moleCheckupFrequency, model.ready().intervalDays)
        coEvery { account.getUserSettings() } returns AccountResult.success(AccountSettings(userId = "other", moleCheckupFrequency = 90))
        model.refresh(); runCurrent()
        assertEquals(AccountSettings().moleCheckupFrequency, model.ready().intervalDays)
    }

    @Test fun `another profile never shows the moles of the previous one`() = runTest(dispatcher) {
        val other = CompletableDeferred<Unit>()
        every { repository.observeMoles("other", any(), any()) } returns flow {
            other.await(); emit(MoleListPage(emptyList(), 0, 0))
        }
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(2, model.ready().moles.size)
        profile.owner = "other"; settings = settings.copy(userId = "other")
        model.refresh(); runCurrent()
        assertEquals(UiState.Loading, model.uiState.value)
        other.complete(Unit); runCurrent()
        assertTrue(model.ready().moles.isEmpty())
    }

    @Test fun `a missing profile never queries health records`() = runTest(dispatcher) {
        profile.owner = null
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(UiState.Failed(authentication = true), model.uiState.value)
        verify(exactly = 0) { repository.observeMoles(any(), any(), any()) }
    }

    @Test fun `a failed read can be retried`() = runTest(dispatcher) {
        var attempt = 0
        every { repository.observeMoles(any(), any(), any()) } answers {
            if (++attempt == 1) flow { throw IOException("fixture") } else entries.map { MoleListPage(it, it.size, it.size) }
        }
        val model = model(); observe(model); model.refresh(); runCurrent()
        assertEquals(UiState.Failed(authentication = false), model.uiState.value)
        model.retry(); runCurrent()
        assertEquals(2, model.ready().moles.size)
    }

    @Test fun `the open zone survives recreation and can be closed`() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        model(saved).openZone(BodyRegionId.LEFT_LEG)
        val restored = model(saved)
        assertEquals(BodyRegionId.LEFT_LEG, restored.openZone.value)
        restored.closeZone(); runCurrent()
        assertNull(restored.openZone.value)
        assertNull(model(SavedStateHandle(mapOf("open_zone" to "not-a-zone"))).openZone.value)
    }

    @Test fun `the visible side survives recreation and an unspecified side keeps the current one`() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val model = model(saved)
        assertEquals(BodySide.FRONT, model.side.value)
        model.openZone(BodyRegionId.TORSO, BodySide.BACK); runCurrent()
        assertEquals(BodySide.BACK, model.side.value)
        model.openZone(BodyRegionId.HEAD); runCurrent()
        assertEquals(BodySide.BACK, model.side.value)
        model.closeZone()
        assertEquals(BodySide.BACK, model(saved).side.value)
        model.showSide(BodySide.FRONT)
        assertEquals(BodySide.FRONT, model(saved).side.value)
        assertEquals(BodySide.FRONT, model(SavedStateHandle(mapOf("side" to "unspecified"))).side.value)
    }

    private fun model(saved: SavedStateHandle = SavedStateHandle()) =
        BodyMapViewModel(repository, account, profile, clock, saved)

    private fun TestScope.observe(model: BodyMapViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }

    private fun BodyMapViewModel.ready() = (uiState.value as UiState.Ready).summary

    private fun entry(id: String, daysAgo: Long): MoleListEntry {
        val photo = clock.now.minus(Duration.ofDays(daysAgo)).toEpochMilli()
        return MoleListEntry(id, id, "", "", "", "", "", 1, photo, photo, BodyRegionId.TORSO)
    }

    private class MovingClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private class TestProfile : ActiveProfile {
        var owner: String? = "fixture"
        override val ownerId get() = owner
        override val isLocal = true
        override fun activateLocalProfile() = "fixture"
        override fun activateAccountProfile() = Unit
        override fun clear() = Unit
    }
}
