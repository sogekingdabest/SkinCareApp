package com.monsteraltech.skincare.body.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.account.AccountSettings
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lunares por zona y cuáles toca revisar, según el intervalo del recordatorio del perfil activo. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BodyMapViewModel @Inject constructor(
    private val moles: MoleReadRepository,
    private val account: AccountProfileRepository,
    private val profile: ActiveProfile,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    sealed interface UiState {
        object Loading : UiState
        data class Ready(val summary: BodyMapSummary) : UiState
        data class Failed(val authentication: Boolean) : UiState
    }

    private data class Source(val owner: String, val revision: Int = 0)
    private data class Review(val today: LocalDate, val zone: ZoneId, val intervalDays: Int)

    private val source = MutableStateFlow<Source?>(null)
    private val review = MutableStateFlow<Review?>(null)
    private var loadedSource: Source? = null
    private var refreshJob: Job? = null

    val uiState: StateFlow<UiState> = source.filterNotNull().flatMapLatest(::observe)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    /** Zona abierta; sobrevive a la recreación de la pantalla y del proceso. */
    val openZone: StateFlow<BodyRegionId?> = saved.getStateFlow<String?>(OPEN_ZONE, null)
        .map(BodyRegionId::fromValue)
        .stateIn(viewModelScope, SharingStarted.Eagerly, BodyRegionId.fromValue(saved[OPEN_ZONE]))

    /** Lado que se está viendo, delante o detrás. Sobrevive igual que la zona. */
    val side: StateFlow<BodySide> = saved.getStateFlow<String?>(SIDE, null)
        .map(::visibleSide)
        .stateIn(viewModelScope, SharingStarted.Eagerly, visibleSide(saved[SIDE]))

    /**
     * Al volver a la pantalla pueden haber cambiado el día, el intervalo del recordatorio o el
     * perfil. Los lunares ya se observan y no necesitan recarga.
     */
    fun refresh() {
        val owner = profile.ownerId.orEmpty()
        source.value = source.value?.takeIf { it.owner == owner } ?: Source(owner)
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val interval = reviewInterval(owner)
            val zone = ZoneId.systemDefault()
            review.value = Review(LocalDate.now(clock.withZone(zone)), zone, interval)
        }
    }

    fun retry() {
        source.value = Source(profile.ownerId.orEmpty(), (source.value?.revision ?: 0) + 1)
    }

    /** Con un [side] sin indicar se sigue viendo el mismo lado. */
    fun openZone(region: BodyRegionId, side: BodySide = BodySide.UNSPECIFIED) {
        showSide(side)
        saved[OPEN_ZONE] = region.value
    }

    fun showSide(side: BodySide) { if (side != BodySide.UNSPECIFIED) saved[SIDE] = side.value }

    fun closeZone() { saved[OPEN_ZONE] = null }

    private fun observe(current: Source): Flow<UiState> = flow {
        // Al volver a primer plano se conserva lo que ya se veía; solo otro perfil o un reintento
        // vuelven a la carga.
        if (loadedSource != current) emit(UiState.Loading)
        if (current.owner.isBlank()) throw SecurityException("Perfil no disponible")
        emitAll(combine(
            moles.observeMoles(current.owner, MoleListQuery(), Int.MAX_VALUE),
            review.filterNotNull(),
        ) { page, now ->
            loadedSource = current
            UiState.Ready(BodyMapSummary.of(page.items, now.today, now.zone, now.intervalDays))
        })
    }.catch { error ->
        if (error is CancellationException) throw error
        loadedSource = null
        emit(UiState.Failed(error is SecurityException))
    }

    /** Sin ajustes legibles se usa el mismo intervalo que tiene un perfil recién creado. */
    private suspend fun reviewInterval(owner: String): Int {
        val settings = try {
            val result = account.getUserSettings()
            (result.getErrorOrNull()?.exception as? CancellationException)?.let { throw it }
            result.getDataOrNull()?.takeIf { it.userId == owner }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        return (settings ?: AccountSettings()).moleCheckupFrequency
    }

    private companion object {
        const val OPEN_ZONE = "open_zone"
        const val SIDE = "side"

        fun visibleSide(value: String?): BodySide = if (value == BodySide.BACK.value) BodySide.BACK else BodySide.FRONT
    }
}
