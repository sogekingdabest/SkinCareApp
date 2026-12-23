package com.monsteraltech.skincare.body.mole.comparison

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.ChangeSummary
import com.monsteraltech.skincare.analysis.EvolutionAssessment
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.analysis.SavedResult
import com.monsteraltech.skincare.analysis.comparison.LocalObservationImageDecoder
import com.monsteraltech.skincare.analysis.comparison.ObservationComparisonPreparer
import com.monsteraltech.skincare.analysis.comparison.PreparedObservationComparison
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.repository.AnalysisHistoryPage
import com.monsteraltech.skincare.body.mole.domain.repository.MoleReadRepository
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.timeline.TimelinePhoto
import com.monsteraltech.skincare.body.mole.timeline.timeline
import com.monsteraltech.skincare.data.identity.ActiveProfile
import com.monsteraltech.skincare.di.DefaultDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Dos fotos cualesquiera de un lunar, la de antes y la de después. Mide si hace falta, pero no guarda nada. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PhotoComparisonViewModel @Inject constructor(
    private val repository: MoleReadRepository,
    private val profile: ActiveProfile,
    private val images: LocalObservationImageDecoder,
    private val preparer: ObservationComparisonPreparer,
    private val saved: SavedStateHandle,
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : ViewModel() {
    internal sealed interface UiState {
        object Loading : UiState
        data class Failed(val authentication: Boolean, val missing: Boolean) : UiState
        /** Aún no hay dos fotos que comparar. */
        data class OnePhoto(val title: String) : UiState
        /** @property photos de la más nueva a la más antigua. @property result null mientras se mide. */
        data class Ready(
            val title: String, val photos: List<TimelinePhoto>, val before: TimelinePhoto, val after: TimelinePhoto, val result: PairResult?,
        ) : UiState {
            val beforeOptions get() = photos.drop(photos.indexOf(after) + 1)
            val afterOptions get() = photos.take(photos.indexOf(before))
        }
    }

    /**
     * @property fromSaved si es el resultado que se guardó con la foto, y no una medida de ahora.
     * @property overlay null si no se pueden superponer: entonces [overlayProblem] dice por qué.
     */
    internal data class PairResult(
        val change: ChangeSummary, val advice: Advice?, val fromSaved: Boolean, val overlay: Overlay?, val overlayProblem: String?,
    )

    internal class Overlay(val before: Bitmap, val after: Bitmap, val frame: AlignedFrame)

    private data class Request(val owner: String, val revision: Int = 0)
    private data class PhotoPair(val before: AnalysisData, val after: AnalysisData)
    private data class Selection(val page: AnalysisHistoryPage, val pair: PhotoPair?)

    private val moleId = saved.get<String>(MoleViewerArgs.EXTRA_MOLE_ID).orEmpty()
    private val request = MutableStateFlow<Request?>(null)
    /** Lo que ya se ve: volver a la pantalla no la vacía mientras se lee otra vez. */
    private var loaded: Request? = null
    /** La última pareja medida: volver a la pantalla no la mide otra vez. */
    private var last: Pair<PhotoPair, PairResult>? = null

    internal val uiState = request.filterNotNull().flatMapLatest { current ->
        flow {
            if (loaded != current) emit(UiState.Loading)
            if (current.owner.isBlank()) throw SecurityException("Perfil no disponible")
            if (moleId.isBlank()) throw NoSuchElementException("Lunar no disponible")
            emitAll(combine(
                repository.observeHistory(current.owner, moleId, Int.MAX_VALUE),
                saved.getStateFlow<String?>(BEFORE, null), saved.getStateFlow<String?>(AFTER, null),
            ) { page, before, after -> Selection(page, chosen(page.analyses, before, after)) }
                .distinctUntilChanged()
                .transformLatest { (page, pair) ->
                    loaded = current
                    if (pair == null) return@transformLatest emit(UiState.OnePhoto(page.mole.title))
                    val photos = page.timeline(ZoneId.systemDefault())
                    val ready = UiState.Ready(page.mole.title, photos, photos.first { it.id == pair.before.id },
                        photos.first { it.id == pair.after.id }, last?.takeIf { it.first == pair }?.second)
                    emit(ready)
                    if (ready.result == null) emit(ready.copy(result = compare(pair).also { last = pair to it }))
                })
        }.catch { error ->
            if (error is CancellationException) throw error
            loaded = null
            emit(UiState.Failed(error is SecurityException, error is NoSuchElementException))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun start() {
        val owner = profile.ownerId.orEmpty()
        if (request.value?.owner != owner) request.value = Request(owner)
    }

    fun retry() = request.update { it?.copy(revision = it.revision + 1) }

    internal fun chooseBefore(id: String) = choose { it.copy(before = it.beforeOptions.firstOrNull { photo -> photo.id == id } ?: it.before) }

    internal fun chooseAfter(id: String) = choose { it.copy(after = it.afterOptions.firstOrNull { photo -> photo.id == id } ?: it.after) }

    private fun choose(change: (UiState.Ready) -> UiState.Ready) {
        val next = change(uiState.value as? UiState.Ready ?: return)
        saved[BEFORE] = next.before.id
        saved[AFTER] = next.after.id
    }

    /** La pareja elegida o, si no hay ninguna válida, la foto que se abrió con aquella con la que se comparó. */
    private fun chosen(photos: List<AnalysisData>, beforeId: String?, afterId: String?): PhotoPair? {
        if (photos.size < 2) return null
        val before = photos.indexOfFirst { it.id == beforeId }
        val after = photos.indexOfFirst { it.id == afterId }
        if (after in 0..<before) return PhotoPair(photos[before], photos[after])
        val opened = photos.indexOfFirst { it.id == saved.get<String>(MoleViewerArgs.EXTRA_ANALYSIS_ID) }.coerceAtLeast(0)
        // La primera foto no tiene otra antes: se compara con la siguiente.
        if (opened == photos.lastIndex) return PhotoPair(photos[opened], photos[opened - 1])
        val older = photos.drop(opened + 1)
        return PhotoPair(older.firstOrNull { it.id == SavedResult.baselineId(photos[opened]) } ?: older.first(), photos[opened])
    }

    private suspend fun compare(pair: PhotoPair): PairResult = withContext(dispatcher) {
        val (before, after) = pair
        val afterImage = decode(after)
        val prepared = afterImage?.let {
            preparer.prepare(it, MoleObservation(before.id, before.moleId, before.imageUrl, before.createdAt.toEpochMilli()))
        }
        val now = when (prepared) {
            is PreparedObservationComparison.Ready -> EvolutionAssessment.Measured(before.id, prepared.changes)
            is PreparedObservationComparison.Abstained -> EvolutionAssessment.Abstained(prepared.assessment)
            null -> EvolutionAssessment.Abstained(ObservationComparability.NotComparable(
                ObservationComparability.Reason.CHANGE_MEASUREMENT_FAILED, before.id, detail = null))
        }
        // Dos medidas de la misma pareja confundirían: si se comparó al guardarla, vale aquella.
        val then = SavedResult.evolution(after).takeIf { it is EvolutionAssessment.Measured && SavedResult.baselineId(after) == before.id }
        val shown = then ?: now
        val beforeImage = if (prepared is PreparedObservationComparison.Ready) decode(before) else null
        PairResult(
            change = ChangeSummary.of(shown),
            // Que dos fotos se parezcan no rebaja lo que se recomendó al guardar la de después.
            advice = listOfNotNull(SavedResult.of(after, isFirstPhoto = false).advice, Advice.of(shown))
                .maxBy { it.step }.takeIf { it.step >= NextStep.CONSULT },
            fromSaved = then != null,
            overlay = if (prepared is PreparedObservationComparison.Ready && beforeImage != null) Overlay(beforeImage, afterImage,
                AlignedFrame.of(prepared.alignment, beforeImage.width, beforeImage.height, afterImage.width, afterImage.height)) else null,
            overlayProblem = when {
                now is EvolutionAssessment.Abstained -> EvolutionAssessment.reasonText(now.assessment.reason)
                beforeImage == null -> EvolutionAssessment.reasonText(ObservationComparability.Reason.BASELINE_IMAGE_UNREADABLE)
                else -> null
            },
        )
    }

    private suspend fun decode(photo: AnalysisData): Bitmap? = try {
        images.decode(photo.imageUrl)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val BEFORE = "comparison_before"
        const val AFTER = "comparison_after"
    }
}
