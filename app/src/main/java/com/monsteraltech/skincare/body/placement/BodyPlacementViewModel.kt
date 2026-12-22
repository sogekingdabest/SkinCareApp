package com.monsteraltech.skincare.body.placement

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.body.data.LegacyBodyRegionMapping
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.domain.model.MoleListQuery
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.mole.repository.MoleRepository
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.data.identity.ActiveProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Punto que se está marcando para un lunar. Nada se guarda hasta que se pide. */
@HiltViewModel
class BodyPlacementViewModel @Inject constructor(
    private val moles: MoleReadRepository,
    private val repository: MoleRepository,
    private val profile: ActiveProfile,
    private val saved: SavedStateHandle,
) : ViewModel() {
    /**
     * [region] es UNKNOWN en los lunares antiguos sin zona propia, aunque ya estén situados: la decide
     * el punto y se pueden mover a otra. [others] son los demás lunares situados, para no confundirse
     * entre vecinos.
     */
    data class Mole(val title: String, val region: BodyRegionId, val placed: Boolean, val others: List<BodyPoint>)

    data class UiState(
        val mole: Mole? = null,
        val failed: Boolean = false,
        val side: BodySide = BodySide.FRONT,
        val draft: BodyPoint? = null,
        /** Zona de [draft]. */
        val region: BodyRegionId? = null,
        val saving: Boolean = false,
        val saveFailed: Boolean = false,
        val done: Boolean = false,
    ) {
        /** Guardando, o ya guardado y a punto de cerrarse. */
        val busy: Boolean get() = saving || done
    }

    private val moleId: String = saved[MoleCaptureContract.EXTRA_MOLE_ID] ?: ""
    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    init { viewModelScope.launch { load() } }

    private suspend fun load() {
        val entries = try {
            moles.observeMoles(profile.requireOwnerId(), MoleListQuery(), Int.MAX_VALUE).first().items
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { emptyList() }
        val entry = entries.firstOrNull { it.id == moleId }
        if (entry == null) {
            _uiState.update { it.copy(failed = true) }
            return
        }
        // Tras recrearse el proceso manda lo que se estaba marcando, no lo guardado.
        val restored = BodyPoint.of(side(DRAFT_SIDE), saved[DRAFT_X], saved[DRAFT_Y])
        val draft = restored ?: entry.bodyPoint
        val visible = listOf(side(SIDE), draft?.side, entry.bodySide, side(MoleCaptureContract.EXTRA_BODY_SIDE), BodySide.FRONT)
            .first { it != null && it != BodySide.UNSPECIFIED }!!
        _uiState.value = UiState(
            mole = Mole(entry.title,
                LegacyBodyRegionMapping.ownRegion(entry.bodyRegionId, entry.bodyPoint != null, entry.bodyPartColorCode, entry.bodyPart),
                entry.bodyPoint != null, entries.filter { it.id != moleId }.mapNotNull { it.bodyPoint }),
            side = visible, draft = draft,
            region = if (restored != null) BodyRegionId.fromValue(saved[DRAFT_REGION]) else entry.bodyRegionId,
        )
    }

    private fun side(key: String): BodySide = BodySide.fromValue(saved[key]) ?: BodySide.UNSPECIFIED

    fun showSide(side: BodySide) {
        saved[SIDE] = side.value
        _uiState.update { it.copy(side = side) }
    }

    fun mark(point: BodyPoint, region: BodyRegionId) {
        if (_uiState.value.busy) return
        saved[DRAFT_SIDE] = point.side.value
        saved[DRAFT_X] = point.x
        saved[DRAFT_Y] = point.y
        saved[DRAFT_REGION] = region.value
        _uiState.update { it.copy(draft = point, region = region, saveFailed = false) }
    }

    fun save() { _uiState.value.draft?.let(::store) }

    fun remove() = store(null)

    private fun store(point: BodyPoint?) {
        val state = _uiState.value
        if (state.mole == null || state.busy) return
        _uiState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val result = repository.placeMole(moleId, point, state.region ?: state.mole.region)
            _uiState.update {
                if (result.isSuccess) it.copy(saving = false, draft = point, done = true)
                else it.copy(saving = false, saveFailed = true)
            }
        }
    }

    private companion object {
        const val SIDE = "side"
        const val DRAFT_SIDE = "draft_side"
        const val DRAFT_X = "draft_x"
        const val DRAFT_Y = "draft_y"
        const val DRAFT_REGION = "draft_region"
    }
}
