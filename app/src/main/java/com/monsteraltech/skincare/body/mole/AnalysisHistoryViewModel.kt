package com.monsteraltech.skincare.body.mole

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AnalysisHistoryViewModel @Inject constructor(
    private val repository: MoleReadRepository,
    private val moles: MoleRepository,
    private val profile: ActiveProfile,
    private val saved: SavedStateHandle
) : ViewModel() {
    sealed interface UiState {
        object Loading : UiState
        data class Ready(val page: AnalysisHistoryPage) : UiState
        data class Failed(val authentication: Boolean, val missing: Boolean) : UiState
    }
    private data class Request(val owner: String, val id: String, val limit: Int, val revision: Int = 0)
    private val request = MutableStateFlow<Request?>(null)
    /** Lo que ya se ve: ampliar la lista o volver a la pantalla no la vacía mientras se lee otra vez. */
    private var shown: Request? = null
    val uiState = request.flatMapLatest { current ->
        flow<UiState> {
            if (current == null || shown?.copy(limit = current.limit) != current) emit(UiState.Loading)
            if (current != null) {
                if (current.owner.isBlank()) throw SecurityException("Perfil no disponible")
                if (current.id.isBlank()) throw NoSuchElementException("Lunar no disponible")
                emitAll(repository.observeHistory(current.owner, current.id, current.limit).map { shown = current; UiState.Ready(it) })
            }
        }.catch { error ->
            if (error is CancellationException) throw error
            shown = null
            emit(UiState.Failed(error is SecurityException, error is NoSuchElementException))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)
    private val _notSaved = Channel<Unit>(Channel.BUFFERED)
    /** La marca del dermatólogo no se ha podido guardar: el aviso sigue como estaba. */
    val notSaved: Flow<Unit> = _notSaved.receiveAsFlow()

    fun start(moleId: String) {
        val owner = profile.ownerId.orEmpty()
        if (request.value?.let { it.owner == owner && it.id == moleId } == true) return
        request.value = Request(owner, moleId, (saved.get<Int>("history_limit") ?: PAGE_SIZE).coerceAtLeast(PAGE_SIZE))
    }
    fun loadMore() {
        if ((uiState.value as? UiState.Ready)?.page?.hasMore != true) return
        request.update { it?.copy(limit = minOf(it.limit.toLong() + PAGE_SIZE, Int.MAX_VALUE.toLong()).toInt())
            ?.also { next -> saved["history_limit"] = next.limit } }
    }
    /** Si el consejo está pendiente, queda como visto por un dermatólogo; si ya lo estaba, vuelve a avisar. */
    fun toggleSeenByDermatologist() {
        val page = (uiState.value as? UiState.Ready)?.page ?: return
        val consultation = page.consultation ?: return
        viewModelScope.launch {
            moles.markSeenByDermatologist(page.mole.id, consultation.photoIds, seen = consultation.isPending)
                .onFailure { _notSaved.trySend(Unit) }
        }
    }
    fun retry() { request.update { it?.copy(revision = it.revision + 1) } }
    companion object { const val PAGE_SIZE = 50 }
}
