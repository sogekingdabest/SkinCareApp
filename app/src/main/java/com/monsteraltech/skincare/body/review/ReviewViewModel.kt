package com.monsteraltech.skincare.body.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.body.map.BodyMapSummary
import com.monsteraltech.skincare.body.map.MappedMole
import com.monsteraltech.skincare.body.map.reviewInterval
import com.monsteraltech.skincare.body.mole.domain.model.MoleListQuery
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Revisión encadenada: los lunares pendientes al empezar, uno detrás de otro. No guarda qué se ha
 * revisado: un lunar está hecho cuando su última foto ya no lo deja pendiente, así que la revisión
 * sigue donde toca aunque el proceso muera con la cámara abierta.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val moles: MoleReadRepository,
    private val account: AccountProfileRepository,
    private val profile: ActiveProfile,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    sealed interface UiState {
        object Loading : UiState
        data class Failed(val authentication: Boolean) : UiState

        /** [mole] es el que toca, el número [position] de [turns], que dice cuáles están ya hechos. */
        data class Step(val mole: MappedMole, val position: Int, val turns: List<Boolean>) : UiState

        /**
         * No queda ninguno, o solo los que se han dejado para luego. [toConsult] son todos los lunares
         * con una consulta pendiente, aunque no tocara fotografiarlos.
         */
        data class Finished(
            val reviewed: List<MappedMole>, val postponed: List<MappedMole>, val daysUntilNextReview: Int?,
            val toConsult: List<MappedMole> = emptyList(),
        ) : UiState
    }

    private data class Day(val today: LocalDate, val zone: ZoneId, val intervalDays: Int)

    private val attempt = MutableStateFlow(0)
    private val day = MutableStateFlow<Day?>(null)
    private val postponed = saved.getStateFlow(POSTPONED, arrayListOf<String>())
    private var refreshJob: Job? = null

    val uiState: StateFlow<UiState> = attempt.flatMapLatest(::observe)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    /** Al volver de la cámara pueden haber cambiado el día o el perfil. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val interval = account.reviewInterval(profile.ownerId.orEmpty())
            val zone = ZoneId.systemDefault()
            day.value = Day(LocalDate.now(clock.withZone(zone)), zone, interval)
        }
    }

    fun retry() { attempt.value++ }

    /** Deja el lunar actual para luego y pasa al siguiente. */
    fun postpone() {
        val current = (uiState.value as? UiState.Step)?.mole?.entry?.id ?: return
        saved[POSTPONED] = ArrayList(postponed.value - current + current)
    }

    /** Vuelve a los que se dejaron para luego. */
    fun resume() { saved[POSTPONED] = arrayListOf<String>() }

    private fun observe(attempt: Int): Flow<UiState> = flow {
        if (attempt > 0) emit(UiState.Loading)
        val owner = profile.ownerId?.takeIf(String::isNotBlank) ?: throw SecurityException("Perfil no disponible")
        emitAll(combine(
            moles.observeMoles(owner, MoleListQuery(), Int.MAX_VALUE), day.filterNotNull(), postponed,
        ) { page, day, later ->
            state(BodyMapSummary.of(page.items, day.today, day.zone, day.intervalDays, page.consultations), later)
        })
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(UiState.Failed(error is SecurityException))
    }

    private fun state(summary: BodyMapSummary, later: List<String>): UiState {
        val queue = saved.get<ArrayList<String>>(QUEUE)
            ?: summary.due.mapTo(arrayListOf()) { it.entry.id }.also { saved[QUEUE] = it }
        val known = summary.moles.associateBy { it.entry.id }
        // Los borrados durante la revisión dejan de contar.
        val turns = queue.mapNotNull(known::get)
        val current = turns.indexOfFirst { it.due && it.entry.id !in later }
        if (current >= 0) return UiState.Step(turns[current], current + 1, turns.map { !it.due })
        val (left, done) = turns.partition { it.due }
        return UiState.Finished(done, left, summary.daysUntilNextReview, summary.toConsult)
    }

    private companion object {
        const val QUEUE = "review_queue"
        const val POSTPONED = "review_postponed"
    }
}
