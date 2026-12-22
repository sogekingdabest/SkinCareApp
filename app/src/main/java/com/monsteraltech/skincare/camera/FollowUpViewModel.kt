package com.monsteraltech.skincare.camera

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.body.mole.domain.usecase.GetBaselineObservationUseCase
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.data.identity.ActiveProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * El lunar al que se le repite la foto y su foto anterior, para encuadrar igual y comparar. Es una
 * ayuda: si no se puede leer, la foto se hace y se guarda como siempre.
 */
@HiltViewModel
class FollowUpViewModel @Inject constructor(
    private val moles: MoleRepository,
    private val getBaseline: GetBaselineObservationUseCase,
    private val profile: ActiveProfile,
    private val saved: SavedStateHandle,
) : ViewModel() {
    data class FollowUp(val mole: MoleData, val previous: Photo?)
    data class Photo(val reference: String, val takenAtEpochMillis: Long)

    private val _followUp = MutableStateFlow<FollowUp?>(null)

    /** Null mientras carga y en la primera foto de un lunar. */
    val followUp = _followUp.asStateFlow()

    /** Si la foto anterior se ve sobre la cámara. */
    val showsPrevious = saved.getStateFlow(SHOWS_PREVIOUS, true)

    init {
        val moleId = saved.get<String>(MoleCaptureContract.EXTRA_MOLE_ID)?.takeIf(String::isNotBlank)
        val owner = profile.ownerId
        if (moleId != null && owner != null) viewModelScope.launch {
            val mole = moles.getMoleById(owner, moleId).getOrNull() ?: return@launch
            val previous = getBaseline(moleId).getOrNull()
            _followUp.value = FollowUp(mole, previous?.let { Photo(it.imageReference, it.capturedAtEpochMillis) })
        }
    }

    fun togglePrevious() { saved[SHOWS_PREVIOUS] = !showsPrevious.value }

    private companion object { const val SHOWS_PREVIOUS = "shows_previous" }
}
