package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.domain.BodyRegionId
import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monsteraltech.skincare.data.identity.ActiveProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.comparison.ObservationComparisonPreparer
import com.monsteraltech.skincare.analysis.comparison.PreparedObservationComparison
import com.monsteraltech.skincare.body.mole.model.MoleData
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.body.mole.domain.model.LesionChangeMeasurements
import com.monsteraltech.skincare.body.mole.domain.model.LesionRegistrationMetrics
import com.monsteraltech.skincare.body.mole.domain.model.ObservationComparability
import com.monsteraltech.skincare.body.mole.domain.usecase.GetBaselineObservationUseCase
import com.monsteraltech.skincare.camera.CapturedPhotoDecoder
import java.util.UUID
import com.monsteraltech.skincare.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class AnalysisResultViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val saveCapture: SaveAnalyzedCapture,
    private val activeProfile: ActiveProfile,
    private val getBaselineObservation: GetBaselineObservationUseCase,
    private val comparisonPreparer: ObservationComparisonPreparer,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val imageAnalysisRunner: ImageAnalysisRunner,
    private val photoDecoder: CapturedPhotoDecoder,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    sealed interface AnalysisState {
        object Idle : AnalysisState
        data class Processing(
            val progress: Int,
            val message: String,
            val stage: ProcessingStage?
        ) : AnalysisState
        data class Ready(val result: MelanomaAIDetector.CombinedAnalysisResult) : AnalysisState
        data class Partial(val result: AnalysisOutcome.Partial) : AnalysisState
        data class Failed(val message: String) : AnalysisState
        object Cancelled : AnalysisState
    }

    sealed interface Event {
        data class ValidationFailed(@StringRes val messageRes: Int) : Event
        data class SaveFailed(val detail: String?) : Event
        object AnalysisCancelled : Event
    }

    sealed interface BaselineObservationState {
        object NewMole : BaselineObservationState
        data class Loading(val moleId: String) : BaselineObservationState
        data class Available(
            val observation: MoleObservation
        ) : BaselineObservationState
        data class Missing(val moleId: String) : BaselineObservationState
        data class Failed(
            val moleId: String,
            val message: String?
        ) : BaselineObservationState
    }

    sealed interface ComparisonPreparationState {
        object NotRequested : ComparisonPreparationState
        data class Loading(
            val baselineObservationId: String
        ) : ComparisonPreparationState
        data class Ready(
            val assessment: ObservationComparability.Comparable,
            val registrationMetrics: LesionRegistrationMetrics,
            val changes: LesionChangeMeasurements
        ) : ComparisonPreparationState
        data class Abstained(
            val assessment: ObservationComparability.NotComparable
        ) : ComparisonPreparationState
    }

    private val _analysisState = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val analysisState: StateFlow<AnalysisState> = _analysisState.asStateFlow()

    private val _baselineObservationState =
        MutableStateFlow<BaselineObservationState>(
            BaselineObservationState.NewMole
        )
    val baselineObservationState: StateFlow<BaselineObservationState> =
        _baselineObservationState.asStateFlow()

    private val _comparisonPreparationState =
        MutableStateFlow<ComparisonPreparationState>(
            ComparisonPreparationState.NotRequested
        )
    val comparisonPreparationState:
        StateFlow<ComparisonPreparationState> =
        _comparisonPreparationState.asStateFlow()

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /** @property adviceToShow el lunar tiene una consulta pendiente de la que el resultado no pudo avisar. */
    data class SavedCapture(
        val moleId: String, val regionId: BodyRegionId, val existingMoleTitle: String? = null, val adviceToShow: Boolean = false
    )
    private val _savedCapture = MutableStateFlow<SavedCapture?>(null)
    val savedCapture = _savedCapture.asStateFlow()
    private val _targetMole = MutableStateFlow<MoleData?>(null)
    val targetMole = _targetMole.asStateFlow()
    /** Lo que otra foto del lunar dejó sin atender. Está puesto antes de que haya resultado. */
    var pendingConsultation: Consultation? = null
        private set
    private var captureId = UUID.randomUUID().toString()
    private var captureOwner: String? = null
    private var targetMoleId: String? = null
    private var analysisJob: Job? = null
    private var photoFile: File? = null
    private var analysisStarted = false

    val isProcessing: Boolean
        get() = _analysisState.value is AnalysisState.Processing

    @VisibleForTesting
    internal fun handleAnalysisCompleted(outcome: AnalysisOutcome) {
        _analysisState.update { current ->
            if (current is AnalysisState.Cancelled) current else when (outcome) {
                is AnalysisOutcome.Complete -> AnalysisState.Ready(outcome.result)
                is AnalysisOutcome.Partial -> AnalysisState.Partial(outcome)
                is AnalysisOutcome.Failed -> AnalysisState.Failed(outcome.error.getUserFriendlyMessage())
            }
        }
    }

    /** Lanza el análisis una única vez (idempotente frente a recreaciones de la Activity). */
    fun startAnalysis(
        photoPath: String,
        isFrontCamera: Boolean,
        targetMoleId: String? = null,
        captureId: String = this.captureId
    ) {
        if (analysisStarted) return
        analysisStarted = true
        this.captureId = captureId
        this.targetMoleId = targetMoleId
        captureOwner = activeProfile.ownerId
        val cancelledOnRestore = savedState.get<Boolean>("analysisCancelled") == true
        photoFile = File(photoPath)
        _analysisState.value = AnalysisState.Processing(0, "Cargando imagen", null)

        analysisJob = viewModelScope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            try {
                // A process may die after the transaction commits but before the UI receives success.
                if (recoverSavedCapture()) return@launch
                if (cancelledOnRestore) {
                    _analysisState.value = AnalysisState.Cancelled
                    return@launch
                }
                if (targetMoleId != null) {
                    val owner = activeProfile.requireOwnerId()
                    _targetMole.value = saveCapture.getMole(targetMoleId, owner).getOrThrow()
                    pendingConsultation = saveCapture.getPendingConsultation(targetMoleId, owner).getOrThrow()
                }
                resolveBaselineObservation(targetMoleId)
                val bitmap = photoDecoder.decode(photoPath, isFrontCamera)
                if (bitmap == null) {
                    failAnalysis(appContext.getString(R.string.analysis_image_load_error))
                    return@launch
                }
                try {
                    currentCoroutineContext().ensureActive()
                } catch (cancellation: CancellationException) {
                    bitmap.recycle()
                    throw cancellation
                }
                _capturedBitmap.value = bitmap
                val evolution = prepareComparison(bitmap, targetMoleId).toEvolutionAssessment()
                val outcome = imageAnalysisRunner.processImage(
                    bitmap = bitmap,
                    evolution = evolution,
                    config = AnalysisConfiguration.default(),
                    onProgress = { progress ->
                        _analysisState.update { current ->
                            if (current is AnalysisState.Processing) {
                                AnalysisState.Processing(progress.progress, progress.message, progress.stage)
                            } else current
                        }
                    }
                )
                currentCoroutineContext().ensureActive()
                handleAnalysisCompleted(outcome)
            } catch (cancellation: CancellationException) {
                _analysisState.value = AnalysisState.Cancelled
                throw cancellation
            } catch (e: Exception) {
                failAnalysis(e.message ?: "")
            }
        }
        analysisJob?.start()
    }

    private fun failAnalysis(message: String) {
        _analysisState.update { current ->
            if (current is AnalysisState.Processing) AnalysisState.Failed(message) else current
        }
    }

    /**
     * Prepara y registra la pareja con la observación anterior y devuelve el
     * estado final (nunca [ComparisonPreparationState.Loading]).
     *
     * Una abstención no bloquea el análisis de imagen individual: llega al
     * análisis como [EvolutionAssessment.Abstained], sin puntuación E.
     */
    @VisibleForTesting
    internal suspend fun prepareComparison(
        currentBitmap: Bitmap,
        targetMoleId: String?
    ): ComparisonPreparationState {
        resolveComparison(currentBitmap, targetMoleId)
        return _comparisonPreparationState.value
    }

    /** Lo que se sabe del cambio, aunque el resto del análisis no haya terminado. */
    val evolution: EvolutionAssessment
        get() = _comparisonPreparationState.value.toEvolutionAssessment()

    private fun ComparisonPreparationState.toEvolutionAssessment(): EvolutionAssessment = when (this) {
        is ComparisonPreparationState.Ready ->
            EvolutionAssessment.Measured(assessment.baselineObservationId, changes)
        is ComparisonPreparationState.Abstained -> EvolutionAssessment.Abstained(assessment)
        // Loading no es un estado final; prepareComparison no lo devuelve.
        ComparisonPreparationState.NotRequested,
        is ComparisonPreparationState.Loading -> EvolutionAssessment.NotRequested
    }

    private suspend fun resolveComparison(
        currentBitmap: Bitmap,
        targetMoleId: String?
    ) {
        if (targetMoleId.isNullOrBlank()) {
            _comparisonPreparationState.value =
                ComparisonPreparationState.NotRequested
            return
        }

        when (val baselineState = _baselineObservationState.value) {
            is BaselineObservationState.Available -> {
                val baseline = baselineState.observation
                _comparisonPreparationState.value =
                    ComparisonPreparationState.Loading(baseline.id)
                try {
                    _comparisonPreparationState.value =
                        when (
                            val prepared = comparisonPreparer.prepare(
                                currentBitmap = currentBitmap,
                                baseline = baseline
                            )
                        ) {
                            is PreparedObservationComparison.Ready ->
                                ComparisonPreparationState.Ready(
                                    assessment = prepared.assessment,
                                    registrationMetrics = prepared.registrationMetrics,
                                    changes = prepared.changes
                                )
                            is PreparedObservationComparison.Abstained ->
                                ComparisonPreparationState.Abstained(prepared.assessment)
                        }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _comparisonPreparationState.value =
                        ComparisonPreparationState.Abstained(
                            ObservationComparability.NotComparable(
                                reason = ObservationComparability.Reason
                                    .BASELINE_IMAGE_UNREADABLE,
                                baselineObservationId = baseline.id,
                                detail = error.message
                            )
                        )
                }
            }
            is BaselineObservationState.Missing -> {
                _comparisonPreparationState.value =
                    ComparisonPreparationState.Abstained(
                        ObservationComparability.NotComparable(
                            reason = ObservationComparability.Reason.NO_BASELINE,
                            baselineObservationId = null,
                            detail = baselineState.moleId
                        )
                    )
            }
            is BaselineObservationState.Failed -> {
                _comparisonPreparationState.value =
                    ComparisonPreparationState.Abstained(
                        ObservationComparability.NotComparable(
                            reason = ObservationComparability.Reason
                                .BASELINE_LOOKUP_FAILED,
                            baselineObservationId = null,
                            detail = baselineState.message
                        )
                    )
            }
            BaselineObservationState.NewMole,
            is BaselineObservationState.Loading -> {
                _comparisonPreparationState.value =
                    ComparisonPreparationState.NotRequested
            }
        }
    }

    private suspend fun resolveBaselineObservation(targetMoleId: String?) {
        if (targetMoleId.isNullOrBlank()) {
            _baselineObservationState.value =
                BaselineObservationState.NewMole
            return
        }

        _baselineObservationState.value =
            BaselineObservationState.Loading(targetMoleId)
        try {
            getBaselineObservation(targetMoleId).fold(
                onSuccess = { observation ->
                    _baselineObservationState.value =
                        observation?.let(
                            BaselineObservationState::Available
                        ) ?: BaselineObservationState.Missing(targetMoleId)
                },
                onFailure = { error ->
                    _baselineObservationState.value =
                        BaselineObservationState.Failed(
                            moleId = targetMoleId,
                            message = error.message
                        )
                }
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            _baselineObservationState.value =
                BaselineObservationState.Failed(
                    moleId = targetMoleId,
                    message = error.message
                )
        }
    }

    fun cancelAnalysis() {
        if (!isProcessing) return
        savedState["analysisCancelled"] = true
        _analysisState.value = AnalysisState.Cancelled
        analysisJob?.cancel()
        _events.trySend(Event.AnalysisCancelled)
    }

    fun saveAsNewMole(
        title: String,
        description: String,
        bodyPart: String,
        bodyPartColorCode: String?,
        userInput: UserAbcdeInput?,
        bodyRegionId: BodyRegionId? = null,
        recordedContext: com.monsteraltech.skincare.analysis.model.LesionMetadata? = null
    ) {
        if (_isSaving.value || _savedCapture.value != null) return
        val result = validateForSave(newMole = true, title = title, bodyPart = bodyPart) ?: return
        val imageFile = photoFile ?: run {
            _events.trySend(Event.SaveFailed(null))
            return
        }
        _isSaving.value = true

        viewModelScope.launch {
            try {
                val saveResult = saveCapture.saveNew(
                    imageFile, AnalysisOutcome.Complete(result),
                    AnalysisAnnotations(title, description, bodyPart, bodyPartColorCode, userInput, bodyRegionId, recordedContext),
                    captureId = captureId
                )
                if (saveResult.isSuccess) {
                    check(recoverSavedCapture()) { "El guardado no tiene observación confirmada" }
                } else {
                    _events.send(Event.SaveFailed(saveResult.exceptionOrNull()?.message))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                _events.send(Event.SaveFailed(e.message))
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun saveToExistingMole(
        mole: MoleData,
        title: String,
        description: String,
        bodyPart: String,
        bodyPartColorCode: String?,
        userInput: UserAbcdeInput?,
        bodyRegionId: BodyRegionId? = null,
        recordedContext: com.monsteraltech.skincare.analysis.model.LesionMetadata? = null
    ) = saveToExistingMole(
        moleId = mole.id,
        title = title,
        description = description,
        bodyPart = bodyPart,
        bodyPartColorCode = bodyPartColorCode,
        userInput = userInput,
        bodyRegionId = bodyRegionId,
        recordedContext = recordedContext
    )

    fun saveToExistingMole(
        moleId: String,
        title: String,
        description: String,
        bodyPart: String,
        bodyPartColorCode: String?,
        userInput: UserAbcdeInput?,
        bodyRegionId: BodyRegionId? = null,
        recordedContext: com.monsteraltech.skincare.analysis.model.LesionMetadata? = null
    ) {
        if (_isSaving.value || _savedCapture.value != null) return
        val result = validateForSave(newMole = false, title = title, bodyPart = bodyPart) ?: return
        val imageFile = photoFile ?: run {
            _events.trySend(Event.SaveFailed(null))
            return
        }
        _isSaving.value = true

        viewModelScope.launch {
            try {
                val saveResult = saveCapture.append(
                    moleId, imageFile, AnalysisOutcome.Complete(result),
                    AnalysisAnnotations(title, description, bodyPart, bodyPartColorCode, userInput, bodyRegionId, recordedContext),
                    captureId = captureId
                )
                if (saveResult.isSuccess) {
                    check(recoverSavedCapture()) { "El guardado no tiene observación confirmada" }
                } else {
                    _events.send(Event.SaveFailed(saveResult.exceptionOrNull()?.message))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                _events.send(Event.SaveFailed(e.message))
            } finally {
                _isSaving.value = false
            }
        }
    }

    private suspend fun recoverSavedCapture(): Boolean {
        check(activeProfile.ownerId == captureOwner) { "El perfil de la captura ha cambiado" }
        val saved = saveCapture.findSaved(captureId) ?: return false
        _savedCapture.value = SavedCapture(saved.mole.id, saved.mole.bodyRegionId ?: BodyRegionId.UNKNOWN,
            saved.mole.title.takeIf { saved.mole.id != captureId }, hasAdviceToShow(saved.mole.id))
        _analysisState.value = AnalysisState.Idle
        return true
    }

    /**
     * Si el lunar se ha elegido al guardar, el resultado no sabía cuál era y pudo decir «Sigue con tus
     * fotos» con una consulta de otra foto pendiente. Si no se puede leer, la foto ya está guardada y no
     * es un error: la lista a la que se vuelve también lo señala.
     */
    private suspend fun hasAdviceToShow(moleId: String): Boolean {
        val owner = captureOwner
        if (targetMoleId != null || moleId == captureId || owner == null) return false
        val pending = saveCapture.getPendingConsultation(moleId, owner).getOrNull()
        return pending != null && pending.photoId != captureId
    }

    /**
     * Devuelve el resultado listo para guardar, o null si la validación falla (evento emitido). Un lunar
     * que ya existe conserva su título y su zona: no hacen falta otra vez.
     */
    private fun validateForSave(
        newMole: Boolean,
        title: String,
        bodyPart: String
    ): MelanomaAIDetector.CombinedAnalysisResult? {
        if (activeProfile.ownerId == null || (captureOwner != null && activeProfile.ownerId != captureOwner)) {
            _events.trySend(Event.ValidationFailed(R.string.save_validation_login))
            return null
        }
        if (newMole && title.isEmpty()) {
            _events.trySend(Event.ValidationFailed(R.string.save_validation_title))
            return null
        }
        if (newMole && bodyPart.isEmpty()) {
            _events.trySend(Event.ValidationFailed(R.string.save_validation_body_part))
            return null
        }
        val state = _analysisState.value
        if (state !is AnalysisState.Ready) {
            _events.trySend(Event.ValidationFailed(R.string.analysis_complete_required))
            return null
        }
        return state.result
    }

    override fun onCleared() {
        super.onCleared()
        // Native operations finish before their interpreter and capture are released.
        val release = {
            _capturedBitmap.value?.recycle()
            _capturedBitmap.value = null
            imageAnalysisRunner.close()
        }
        analysisJob?.invokeOnCompletion { release() } ?: release()
    }
}
