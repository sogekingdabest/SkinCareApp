package com.monsteraltech.skincare.analysis
import androidx.activity.enableEdgeToEdge
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.placement.BodyPlacementActivity
import com.monsteraltech.skincare.body.presentation.BodyRegionContract
import com.monsteraltech.skincare.body.presentation.BodyRegions
import com.monsteraltech.skincare.body.review.ReviewActivity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.google.android.material.R as MaterialR
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.monsteraltech.skincare.utils.InsetEdges
import com.monsteraltech.skincare.utils.applySystemBarInsets
import com.monsteraltech.skincare.utils.extendIntoStatusBar
import com.monsteraltech.skincare.utils.scrollAboveSystemBars
import dagger.hilt.android.AndroidEntryPoint
import com.monsteraltech.skincare.MainActivity
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.BodyPartActivity
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import com.monsteraltech.skincare.body.mole.dialog.MoleSelectorDialog
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import com.monsteraltech.skincare.body.mole.photoDate
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.camera.CaptureArgs
import com.monsteraltech.skincare.camera.CaptureDraftStore
import com.monsteraltech.skincare.camera.PreviewActivity
import javax.inject.Inject
import com.monsteraltech.skincare.databinding.ActivityAnalysisResultEnhancedBinding
import com.monsteraltech.skincare.databinding.ItemResultDetailBinding
import com.monsteraltech.skincare.utils.MedicalDisclaimerHelper
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla de resultado del análisis de una captura. La orquestación del
 * análisis y el guardado viven en [AnalysisResultViewModel]; esta Activity
 * pinta estados, recoge el formulario y navega.
 */
@AndroidEntryPoint
class AnalysisResultActivity : AppCompatActivity() {

    @Inject lateinit var drafts: CaptureDraftStore
    private var captureArgs: CaptureArgs? = null
    private var hasNavigated = false
    private var savedInstanceStateForForm: Bundle? = null
    private var targetHeaderLoaded = false
    private val viewModel: AnalysisResultViewModel by viewModels()
    private val contextViewModel: AnalysisContextViewModel by viewModels()
    private lateinit var binding: ActivityAnalysisResultEnhancedBinding
    private lateinit var progressManager: ProgressManager
    private lateinit var disclaimerHelper: MedicalDisclaimerHelper
    private var bodyPartColorCode: String? = null
    private var selectedBodyPart: String = ""
    private var selectedBodyRegionId: BodyRegionId? = null
    private var overlayShown = false
    private var targetMoleId: String? = null
    private var inReview = false
    private var userInputTouched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceStateForForm = savedInstanceState
        binding = ActivityAnalysisResultEnhancedBinding.inflate(layoutInflater)
        enableEdgeToEdge()
        setContentView(binding.root)
        binding.root.applySystemBarInsets(padding = InsetEdges.HORIZONTAL)
        binding.toolbar.extendIntoStatusBar()
        inReview = intent.getBooleanExtra(MoleCaptureContract.EXTRA_REVIEW, false)
        if (inReview) binding.mainContent.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = resources.getDimensionPixelSize(R.dimen.review_save_height) +
                2 * resources.getDimensionPixelSize(R.dimen.review_save_margin)
        }
        binding.reviewBar.applySystemBarInsets(padding = InsetEdges(bottom = true))
        binding.mainContent.scrollAboveSystemBars()

        selectedBodyRegionId = BodyRegionContract.read(intent)
        bodyPartColorCode =
            intent.getStringExtra(
                MoleCaptureContract.EXTRA_BODY_PART_COLOR
            )
        targetMoleId =
            intent.getStringExtra(MoleCaptureContract.EXTRA_MOLE_ID)
                ?.takeIf(String::isNotBlank)
        setupUI()
        selectedBodyRegionId = savedInstanceState?.getString("selectedRegion")?.let(BodyRegionId::fromValue)
            ?: selectedBodyRegionId
        setupBodyPart()
        setupRecordedContext()
        userInputTouched = savedInstanceState?.getBoolean("userInputTouched") == true
        setupSection(binding.toggleUserInputButton, binding.userInputContainer,
            open = savedInstanceState?.getBoolean("manualInputVisible") == true)
        setupSection(binding.detailsToggle, binding.detailsContainer,
            open = savedInstanceState?.getBoolean("detailsVisible") == true)
        setupBackNavigation()
        observeViewModel()

        try {
            captureArgs = CaptureArgs.read(intent, savedInstanceState, drafts)
            val args = requireNotNull(captureArgs)
            viewModel.startAnalysis(drafts.file(args.captureId).absolutePath, args.isFrontCamera,
                args.moleId, args.captureId)
        } catch (error: Exception) {
            showError(getString(R.string.analysis_image_load_error))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        captureArgs?.save(outState)
        outState.putString("selectedRegion", selectedBodyRegionId?.value)
        outState.putBoolean("manualInputVisible", binding.userInputContainer.isVisible)
        outState.putBoolean("userInputTouched", userInputTouched)
        outState.putBoolean("detailsVisible", binding.detailsContainer.isVisible)
        super.onSaveInstanceState(outState)
    }

    private fun setupUI() {
        disclaimerHelper = MedicalDisclaimerHelper(this)
        binding.resultPhotos.clipToOutline = true
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) placeSummarySideBySide()
        progressManager = ProgressManager(
            context = this,
            progressBar = binding.processingProgressBar,
            statusText = binding.processingStatusText,
            cancelButton = binding.cancelProcessingButton
        )
        progressManager.setCancelListener { viewModel.cancelAnalysis() }

        binding.saveButton.setOnClickListener {
            saveCurrentObservation()
        }
        binding.assignToExistingMoleButton.setOnClickListener { showMoleSelectorDialog() }
        if (targetMoleId != null) {
            binding.saveButton.setText(R.string.save_follow_up)
            binding.assignToExistingMoleButton.visibility = View.GONE
        }
        binding.saveButton.isVisible = !inReview
        binding.reviewSaveButton.setOnClickListener { saveCurrentObservation() }
        // La cámara sigue debajo, con el mismo lunar.
        binding.repeatPhotoButton.setOnClickListener { discardAndFinish() }
        binding.infoButton.setOnClickListener { showABCDEInfo() }
        binding.disclaimerInfoButton.setOnClickListener {
            disclaimerHelper.showInformationalDisclaimer(this)
        }
        setupBodyPartSpinner()
        setupUserInputSection()
    }

    /** En horizontal las fotos llenarían la pantalla y habría que deslizar para leer el resultado. */
    private fun placeSummarySideBySide() {
        binding.summary.orientation = LinearLayout.HORIZONTAL
        binding.summaryPhotos.updateLayoutParams<LinearLayout.LayoutParams> { width = 0; weight = 1f }
        binding.summaryText.updateLayoutParams<LinearLayout.LayoutParams> {
            width = 0
            weight = 1f
            topMargin = 0
            marginStart = resources.getDimensionPixelSize(R.dimen.result_column_gap)
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.analysisState.collect { renderAnalysisState(it) } }
                launch {
                    viewModel.capturedBitmap.collect { bitmap ->
                        bitmap?.let { binding.resultImageView.setImageBitmap(it) }
                    }
                }
                launch { viewModel.baselineObservationState.collect(::renderPreviousPhoto) }
                launch { viewModel.isSaving.collect { renderSaving(it) } }
                launch { viewModel.events.collect { handleEvent(it) } }
                launch {
                    viewModel.savedCapture.collect { saved ->
                        if (saved != null && !hasNavigated) {
                            hasNavigated = true
                            if (inReview) {
                                // La propia revisión dice por cuál va: un aviso taparía sus botones.
                                startActivity(ReviewActivity.resumeIntent(this@AnalysisResultActivity))
                                finish()
                                captureArgs?.let { drafts.discard(it.captureId) }
                                return@collect
                            }
                            navigateBack(saved.regionId)
                            // Encima del destino de siempre: al marcarlo o saltárselo se llega a él. Esa pantalla
                            // ya dice que se ha guardado; un aviso flotante taparía sus botones.
                            if (saved.existingMoleTitle == null) startActivity(BodyPlacementActivity.intent(
                                this@AnalysisResultActivity, saved.moleId, captureArgs?.side ?: BodySide.UNSPECIFIED, justSaved = true))
                            else {
                                // Su página dice de qué foto viene el consejo y deja marcarlo como atendido.
                                if (saved.adviceToShow) startActivity(MoleViewerArgs(saved.moleId).toIntent(this@AnalysisResultActivity))
                                Toast.makeText(this@AnalysisResultActivity,
                                    getString(R.string.save_associated_success, saved.existingMoleTitle), Toast.LENGTH_SHORT).show()
                            }
                            captureArgs?.let { drafts.discard(it.captureId) }
                        }
                    }
                }
                launch {
                    viewModel.targetMole.collect { mole ->
                        if (mole != null) {
                            binding.toolbar.subtitle = mole.title
                            selectedBodyRegionId = mole.bodyRegionId
                            setupBodyPart()
                            if (!targetHeaderLoaded && savedInstanceStateForForm == null) {
                                binding.titleEditText.setText(mole.title)
                                binding.descriptionEditText.setText(mole.description)
                            }
                            targetHeaderLoaded = true
                        }
                    }
                }
            }
        }
    }

    private fun renderAnalysisState(state: AnalysisResultViewModel.AnalysisState) {
        renderSaving(viewModel.isSaving.value)
        when (state) {
            is AnalysisResultViewModel.AnalysisState.Idle -> Unit
            is AnalysisResultViewModel.AnalysisState.Processing -> {
                if (!overlayShown) {
                    overlayShown = true
                    showProcessingOverlay()
                    progressManager.startProcessing()
                }
                progressManager.updateProgressWithAccessibility(state.progress, state.message)
                state.stage?.let { stage ->
                    progressManager.showStageWithAccessibility(stage)
                    val stageText = "Etapa ${stage.ordinal + 1}/5: ${stage.message}"
                    binding.processingStageText.text = stageText
                    binding.processingStageText.contentDescription = "Progreso del análisis: $stageText"
                }
            }
            is AnalysisResultViewModel.AnalysisState.Ready -> {
                if (overlayShown) {
                    progressManager.completeProcessingWithAccessibility()
                }
                displayResults(state.result)
                binding.processingOverlay.postDelayed({ hideProcessingOverlay() }, 1500)
            }
            is AnalysisResultViewModel.AnalysisState.Partial -> {
                hideProcessingOverlay()
                displayPartialResult(state.result)
            }
            is AnalysisResultViewModel.AnalysisState.Cancelled -> {
                hideProcessingOverlay()
                displayUnavailable(getString(R.string.analysis_cancelled), getString(R.string.result_cancelled_detail))
            }
            is AnalysisResultViewModel.AnalysisState.Failed -> {
                progressManager.showErrorWithAccessibility(state.message)
                hideProcessingOverlay()
                showError(state.message)
            }
        }
    }

    private fun handleEvent(event: AnalysisResultViewModel.Event) {
        when (event) {
            is AnalysisResultViewModel.Event.ValidationFailed ->
                if (event.messageRes == R.string.save_validation_body_part) {
                    // En su sitio: un aviso flotante taparía el botón de guardar.
                    binding.bodyPartInputLayout.error = getString(event.messageRes)
                    binding.bodyPartContainer.post { reveal(binding.bodyPartContainer) }
                } else Toast.makeText(this, getString(event.messageRes), Toast.LENGTH_SHORT).show()
            is AnalysisResultViewModel.Event.SaveFailed ->
                Toast.makeText(
                    this,
                    getString(R.string.save_error, event.detail ?: getString(R.string.error_unknown)),
                    Toast.LENGTH_LONG
                ).show()
            is AnalysisResultViewModel.Event.AnalysisCancelled -> {
                progressManager.showCancelledWithAccessibility()
                hideProcessingOverlay()
                Toast.makeText(this, getString(R.string.analysis_cancelled), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderSaving(isSaving: Boolean) {
        val canSave = viewModel.analysisState.value is AnalysisResultViewModel.AnalysisState.Ready && !isSaving
        binding.saveButton.isEnabled = canSave
        binding.assignToExistingMoleButton.isEnabled = canSave
        binding.repeatPhotoButton.isEnabled = !isSaving
        binding.saveButton.text = getString(
            if (isSaving) R.string.user_abcde_saving else if (targetMoleId != null) R.string.save_follow_up else R.string.save_as_new_mole
        )
        binding.reviewSaveButton.isEnabled = canSave
        binding.reviewSaveButton.setText(if (isSaving) R.string.user_abcde_saving else R.string.review_save_and_continue)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (viewModel.isSaving.value) return
                if (viewModel.isProcessing) {
                    AlertDialog.Builder(this@AnalysisResultActivity)
                        .setTitle("Cancelar análisis")
                        .setMessage("¿Deseas cancelar el análisis en curso?")
                        .setPositiveButton("Sí") { _, _ ->
                            viewModel.cancelAnalysis()
                            discardAndFinish()
                        }
                        .setNegativeButton("No", null)
                        .show()
                } else {
                    discardAndFinish()
                }
            }
        })
    }

    private fun discardAndFinish() {
        captureArgs?.let { drafts.discard(it.captureId) }
        finish()
    }

    private fun showProcessingOverlay() {
        binding.processingOverlay.visibility = View.VISIBLE
        binding.mainContent.visibility = View.GONE
        binding.reviewBar.isVisible = false
        progressManager.show()
    }

    private fun hideProcessingOverlay() {
        binding.processingOverlay.visibility = View.GONE
        binding.mainContent.visibility = View.VISIBLE
        binding.reviewBar.isVisible = inReview
        progressManager.hide()
    }

    private fun setupBodyPart() {
        val region = BodyRegions.item(selectedBodyRegionId)
        if (region != null) {
            selectedBodyPart = getString(region.nameRes)
            bodyPartColorCode = region.legacyColor
            binding.bodyPartTextView.text = selectedBodyPart
            binding.bodyPartTextView.visibility = View.VISIBLE
            binding.bodyPartInputLayout.visibility = View.GONE
        } else {
            binding.bodyPartTextView.visibility = View.GONE
            binding.bodyPartInputLayout.visibility = View.VISIBLE
        }
        // Un lunar sin zona la recibe al situarlo en el cuerpo: la que se eligiera aquí no se guardaría.
        binding.bodyPartContainer.isVisible = region != null || targetMoleId == null
    }

    private fun setupBodyPartSpinner() {
        val choices = listOf(getString(R.string.body_region_prompt)) + BodyRegions.selectable.map { getString(it.nameRes) }
        val adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, choices)
        binding.bodyPartSpinner.setAdapter(adapter)
        binding.bodyPartSpinner.setOnItemClickListener { _, _, position, _ ->
            val region = BodyRegions.selectable.getOrNull(position - 1)
            selectedBodyRegionId = region?.id
            selectedBodyPart = region?.let { getString(it.nameRes) }.orEmpty()
            bodyPartColorCode = region?.legacyColor
            binding.bodyPartInputLayout.error = null
            renderSiteSuggestion()
        }
    }

    private fun setupRecordedContext() {
        val form = binding.captureContext
        val sexes = listOf(null, com.monsteraltech.skincare.analysis.model.AnalysisSex.MALE,
            com.monsteraltech.skincare.analysis.model.AnalysisSex.FEMALE)
        val sites = listOf(null) + com.monsteraltech.skincare.analysis.model.AnatomicalSite.entries
        val sexNames = resources.getStringArray(R.array.analysis_sex_choices)
        val siteNames = resources.getStringArray(R.array.analysis_site_choices)
        form.contextSexInput.setAdapter(android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1, sexNames))
        form.contextSiteInput.setAdapter(android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1, siteNames))
        form.contextSexInput.setOnItemClickListener { _, _, position, _ -> contextViewModel.setSex(sexes[position]) }
        form.contextSiteInput.setOnItemClickListener { _, _, position, _ -> contextViewModel.setSite(sites[position]) }
        form.contextAgeInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                contextViewModel.setAge(s?.toString().orEmpty())
                form.contextAgeLayout.error = null
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                contextViewModel.draft.collect { draft ->
                    if (form.contextAgeInput.text.toString() != draft.ageText) form.contextAgeInput.setText(draft.ageText)
                    form.contextSexInput.setText(sexNames[sexes.indexOf(draft.sex)], false)
                    form.contextSiteInput.setText(siteNames[sites.indexOf(draft.site)], false)
                }
            }
        }
        renderSiteSuggestion()
    }

    private fun renderSiteSuggestion() {
        val suggested = com.monsteraltech.skincare.analysis.model.AnatomicalSite.suggestion(selectedBodyRegionId)
        binding.captureContext.contextSiteLayout.helperText = suggested?.let {
            getString(R.string.analysis_site_suggestion, resources.getStringArray(R.array.analysis_site_choices)[it.ordinal + 1])
        }
    }

    private fun recordedContextOrError(): com.monsteraltech.skincare.analysis.model.LesionMetadata? {
        val context = contextViewModel.context()
        if (context == null) {
            if (contextViewModel.hasValidOwner) {
                binding.captureContext.contextAgeLayout.error = getString(R.string.analysis_profile_invalid_age)
                binding.captureContext.contextAgeLayout.run { post { reveal(this) } }
            } else Toast.makeText(this, R.string.save_validation_login, Toast.LENGTH_SHORT).show()
        }
        return context
    }

    /** El botón fijo de la revisión deja guardar sin bajar: lleva hasta el campo que lo impide. */
    private fun reveal(field: View) {
        // El margen inferior del contenido queda detrás de la barra de navegación.
        field.requestRectangleOnScreen(Rect(0, 0, field.width, field.height + binding.mainContent.paddingBottom))
    }

    // --- Valoración ABCDE manual del usuario ---

    private fun setupUserInputSection() {
        setupSliderListener(binding.userAsymmetrySlider, binding.userAsymmetryValue, 2.0f)
        setupSliderListener(binding.userBorderSlider, binding.userBorderValue, 8.0f)
        setupSliderListener(binding.userColorSlider, binding.userColorValue, 6.0f)
        setupSliderListener(binding.userDiameterSlider, binding.userDiameterValue, 5.0f)
        setupSliderListener(binding.userEvolutionSlider, binding.userEvolutionValue, 3.0f)
        setupInfoButtons()
    }

    private fun currentUserInput() = UserAbcdeInput(
        asymmetry = binding.userAsymmetrySlider.value,
        border = binding.userBorderSlider.value,
        color = binding.userColorSlider.value,
        diameter = binding.userDiameterSlider.value,
        evolution = binding.userEvolutionSlider.value
    )

    /** Solo se guarda lo que el usuario ha puesto: desplegar la sección sin tocar nada no es valorar con ceros. */
    private fun currentUserInputIfGiven(): UserAbcdeInput? = if (userInputTouched) currentUserInput() else null

    private fun setupSliderListener(
        slider: com.google.android.material.slider.Slider,
        valueText: android.widget.TextView,
        maxValue: Float
    ) {
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) userInputTouched = true
            valueText.text = String.format("%.1f/%.0f", value, maxValue)
            updateUserTotalAndComparison()
        }
    }

    private fun updateUserTotalAndComparison() {
        val abcde = when (val state = viewModel.analysisState.value) {
            is AnalysisResultViewModel.AnalysisState.Ready -> state.result.abcdeResult
            is AnalysisResultViewModel.AnalysisState.Partial -> (state.result.abcde as? AnalysisSignal.Available)?.value
            else -> null
        }
        // Mientras no hay resultado se muestra el total A–D completo del usuario.
        val userTotal = abcde?.let { currentUserInput().totalComparableTo(it.diameterScore) }
            ?: currentUserInput().total()
        binding.userTotalScore.text = String.format("%.1f", userTotal)
        val aiTotal = abcde?.totalScore
        if (aiTotal == null) {
            binding.comparisonText.setText(R.string.analysis_abcde_unavailable)
            return
        }
        val difference = UserAbcdeInput.difference(aiTotal, userTotal)
        val messageRes = when (UserAbcdeInput.comparisonBucket(aiTotal, userTotal)) {
            UserAbcdeInput.Companion.ComparisonBucket.SIMILAR -> R.string.user_abcde_comparison_similar
            UserAbcdeInput.Companion.ComparisonBucket.SOMEWHAT_SIMILAR -> R.string.user_abcde_comparison_somewhat
            UserAbcdeInput.Companion.ComparisonBucket.SOME_DIFFERENCES -> R.string.user_abcde_comparison_different
            UserAbcdeInput.Companion.ComparisonBucket.VERY_DIFFERENT -> R.string.user_abcde_comparison_very_different
        }
        binding.comparisonText.text = getString(messageRes, difference)
    }

    private fun setupInfoButtons() {
        binding.asymmetryInfoButton.setOnClickListener {
            showABCDECriterionInfo(
                getString(R.string.abcde_asymmetry_info_title),
                getString(R.string.abcde_asymmetry_info_content)
            )
        }
        binding.borderInfoButton.setOnClickListener {
            showABCDECriterionInfo(
                getString(R.string.abcde_border_info_title),
                getString(R.string.abcde_border_info_content)
            )
        }
        binding.colorInfoButton.setOnClickListener {
            showABCDECriterionInfo(
                getString(R.string.abcde_color_info_title),
                getString(R.string.abcde_color_info_content)
            )
        }
        binding.diameterInfoButton.setOnClickListener {
            showABCDECriterionInfo(
                getString(R.string.abcde_diameter_info_title),
                getString(R.string.abcde_diameter_info_content)
            )
        }
        binding.evolutionInfoButton.setOnClickListener {
            showABCDECriterionInfo(
                getString(R.string.abcde_evolution_info_title),
                getString(R.string.abcde_evolution_info_content)
            )
        }
    }

    private fun showABCDECriterionInfo(title: String, content: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(content)
            .setPositiveButton("Entendido", null)
            .setIcon(R.drawable.ic_info)
            .show()
    }

    // --- Presentación de resultados ---

    private fun displayResults(result: MelanomaAIDetector.CombinedAnalysisResult) {
        val evolution = result.abcdeResult.evolution
        val change = ChangeSummary.of(evolution)
        showSummary(change.title, change.detail, Advice.of(evolution, result.combinedRiskLevel, result.urgencyLevel),
            offerRepeat = Advice.isWorthRepeating(evolution))
        showDetails(scoreOf100(result.combinedScore), scoreOf100(result.aiProbability), result.abcdeResult)
    }

    /** Falta una de las dos partes: se dice lo que se sabe del cambio, pero no se puede guardar. */
    private fun displayPartialResult(result: AnalysisOutcome.Partial) {
        val evolution = viewModel.evolution
        if (evolution is EvolutionAssessment.NotRequested) {
            showSummary(getString(R.string.result_incomplete_title), getString(R.string.result_incomplete_detail),
                advice = null, offerRepeat = true)
        } else {
            val change = ChangeSummary.of(evolution)
            showSummary(change.title, change.detail,
                Advice.of(evolution).takeIf { it.step >= NextStep.CONSULT }, offerRepeat = true, incomplete = true)
        }
        showDetails(
            combined = getString(R.string.analysis_unavailable),
            ai = (result.ai as? AnalysisSignal.Available)?.let { scoreOf100(it.value.probability) }
                ?: getString(R.string.analysis_unavailable),
            abcde = (result.abcde as? AnalysisSignal.Available)?.value
        )
    }

    private fun displayUnavailable(title: String, detail: String) {
        showSummary(title, detail, advice = null, offerRepeat = true)
        binding.detailsToggle.isVisible = false
        binding.detailsContainer.isVisible = false
        binding.aiTotalScore.setText(R.string.analysis_unavailable)
        binding.comparisonText.setText(R.string.analysis_abcde_unavailable)
    }

    private fun showSummary(title: String, detail: String, advice: Advice?, offerRepeat: Boolean, incomplete: Boolean = false) {
        binding.changeTitle.text = title
        binding.changeDetail.text = detail
        binding.incompleteNotice.isVisible = incomplete
        binding.repeatPhotoButton.isVisible = offerRepeat
        // Un solo consejo a la vez: que esta foto salga bien no quita el que otra dejó pendiente.
        val pending = viewModel.pendingConsultation?.takeIf { it.outweighs(advice) }
        showAdvice(pending?.advice ?: advice, pending?.let(::pendingDetail) ?: advice?.detail)
    }

    private fun pendingDetail(pending: Consultation): String =
        photoDate(pending.takenAt)?.let { getString(R.string.result_pending_consultation, it) }
            ?: getString(R.string.result_pending_consultation_undated)

    private fun showAdvice(advice: Advice?, detail: String?) {
        binding.adviceBox.isVisible = advice != null
        if (advice == null) return
        binding.adviceTitle.text = advice.title
        binding.adviceDetail.text = detail
        // El color acompaña: lo que hay que hacer lo dicen el texto y el icono.
        val (container, content) = when (advice.step) {
            NextStep.KEEP_TRACKING -> MaterialR.attr.colorSurfaceContainerHigh to MaterialR.attr.colorOnSurface
            NextStep.REPEAT_PHOTO -> MaterialR.attr.colorSecondaryContainer to MaterialR.attr.colorOnSecondaryContainer
            NextStep.CONSULT, NextStep.CONSULT_SOON -> MaterialR.attr.colorTertiaryContainer to MaterialR.attr.colorOnTertiaryContainer
            NextStep.CONSULT_NOW -> MaterialR.attr.colorErrorContainer to MaterialR.attr.colorOnErrorContainer
        }
        val ink = MaterialColors.getColor(binding.adviceBox, content)
        binding.adviceBox.backgroundTintList = ColorStateList.valueOf(MaterialColors.getColor(binding.adviceBox, container))
        binding.adviceTitle.setTextColor(ink)
        binding.adviceDetail.setTextColor(ink)
        binding.adviceIcon.imageTintList = ColorStateList.valueOf(ink)
        binding.adviceIcon.setImageResource(when (advice.step) {
            NextStep.KEEP_TRACKING -> R.drawable.ic_result_track
            NextStep.REPEAT_PHOTO -> R.drawable.ic_nav_camera
            NextStep.CONSULT, NextStep.CONSULT_SOON, NextStep.CONSULT_NOW -> R.drawable.ic_result_appointment
        })
    }

    /** La foto con la que se compara, al lado y con el mismo recorte. */
    private fun renderPreviousPhoto(state: AnalysisResultViewModel.BaselineObservationState) {
        val previous = (state as? AnalysisResultViewModel.BaselineObservationState.Available)?.observation ?: return
        val source = ImageLoadingUtil.getImageSource(this, previous.imageReference) ?: return
        for (photo in listOf(binding.previousImageView, binding.resultImageView)) {
            photo.scaleX = PreviewActivity.COMPARISON_ZOOM
            photo.scaleY = PreviewActivity.COMPARISON_ZOOM
        }
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-ES"))
        binding.previousPhotoLabel.text =
            getString(R.string.preview_previous_photo, date.format(Date(previous.capturedAtEpochMillis)))
        binding.previousPhoto.isVisible = true
        binding.photoGap.isVisible = true
        binding.photoLabels.isVisible = true
        Glide.with(this).load(source).error(R.drawable.ic_image_error).into(binding.previousImageView)
    }

    // --- Detalles técnicos ---

    private fun showDetails(combined: String, ai: String, abcde: ABCDEAnalyzerOpenCV.ABCDEResult?) {
        binding.detailsToggle.isVisible = true
        binding.detailRows.removeAllViews()
        addDetail(R.string.result_combined_score, combined)
        addDetail(R.string.result_ai_score, ai)
        if (abcde == null) {
            addDetail(R.string.result_abcde_total, getString(R.string.analysis_unavailable))
        } else {
            val seen = abcde.details
            addDetail(R.string.result_asymmetry, score(abcde.asymmetryScore, AbcdeScoring.ASYMMETRY_MAX), seen.asymmetryDetails.description)
            addDetail(R.string.result_border, score(abcde.borderScore, AbcdeScoring.BORDER_MAX), seen.borderDetails.description)
            addDetail(R.string.result_color, score(abcde.colorScore, AbcdeScoring.COLOR_MAX), seen.colorDetails.description)
            val diameter = abcde.diameterScore
            if (diameter == null) addDetail(R.string.result_diameter, getString(R.string.analysis_diameter_not_measured),
                getString(R.string.result_diameter_not_measured))
            else addDetail(R.string.result_diameter, score(diameter, AbcdeScoring.DIAMETER_MAX), seen.diameterDetails.description)
            when (val evolution = abcde.evolution) {
                is EvolutionAssessment.Measured ->
                    addDetail(R.string.result_evolution, score(evolution.score, AbcdeScoring.EVOLUTION_MAX), evolution.description)
                is EvolutionAssessment.Abstained ->
                    addDetail(R.string.result_evolution, getString(R.string.analysis_evolution_not_comparable))
                EvolutionAssessment.NotRequested -> Unit
            }
            addDetail(R.string.result_abcde_total, score(abcde.totalScore, AbcdeScoring.BASE_MAX))
        }
        binding.aiTotalScore.text = abcde?.let { decimal(it.totalScore) } ?: getString(R.string.analysis_unavailable)
        updateUserTotalAndComparison()
    }

    private fun addDetail(@StringRes label: Int, value: String, note: String? = null) {
        val row = ItemResultDetailBinding.inflate(layoutInflater, binding.detailRows, true)
        row.detailLabel.setText(label)
        row.detailValue.text = value
        row.detailNote.text = note?.trim()
        row.detailNote.isVisible = !note.isNullOrBlank()
    }

    private fun scoreOf100(fraction: Float) = getString(R.string.result_score_of_100, decimal(fraction * 100))

    private fun score(value: Float, max: Float) =
        "${decimal(value)}/${if (max % 1f == 0f) max.toInt().toString() else decimal(max)}"

    private fun decimal(value: Float) = String.format(Locale.getDefault(), "%.1f", value)

    /** Cabecera que pliega y despliega lo que tiene debajo. */
    private fun setupSection(toggle: MaterialButton, content: View, open: Boolean) {
        fun show(open: Boolean) {
            content.isVisible = open
            toggle.setIconResource(if (open) R.drawable.ic_result_collapse else R.drawable.ic_result_expand)
            ViewCompat.setStateDescription(toggle, getString(if (open) R.string.result_section_open else R.string.result_section_closed))
        }
        show(open)
        toggle.setOnClickListener { show(!content.isVisible) }
    }

    // --- Guardado y navegación ---

    private fun showMoleSelectorDialog() {
        if (recordedContextOrError() == null) return
        val dialog = MoleSelectorDialog.newInstance()
        dialog.setOnMoleSelectedListener { selectedMole ->
            val recordedContext = recordedContextOrError() ?: return@setOnMoleSelectedListener
            val title = binding.titleEditText.text.toString()
            val description = binding.descriptionEditText.text.toString()
            if (selectedMole != null) {
                viewModel.saveToExistingMole(
                    moleId = selectedMole.id,
                    title = title,
                    // La nota de la última foto pasa a ser la del lunar: en blanco borraría la que tiene.
                    description = description.ifBlank { selectedMole.description },
                    bodyPart = selectedBodyPart,
                    bodyPartColorCode = bodyPartColorCode,
                    bodyRegionId = selectedBodyRegionId,
                    userInput = currentUserInputIfGiven(),
                    recordedContext = recordedContext
                )
            } else {
                viewModel.saveAsNewMole(
                    title = title,
                    description = description,
                    bodyPart = selectedBodyPart,
                    bodyPartColorCode = bodyPartColorCode,
                    bodyRegionId = selectedBodyRegionId,
                    userInput = currentUserInputIfGiven(),
                    recordedContext = recordedContext
                )
            }
        }
        dialog.show(supportFragmentManager, MoleSelectorDialog.TAG)
    }

    private fun saveCurrentObservation() {
        val recordedContext = recordedContextOrError() ?: return
        val moleId = targetMoleId
        if (moleId == null) {
            viewModel.saveAsNewMole(
                title = binding.titleEditText.text.toString(),
                description = binding.descriptionEditText.text.toString(),
                bodyPart = selectedBodyPart,
                bodyPartColorCode = bodyPartColorCode,
                bodyRegionId = selectedBodyRegionId,
                userInput = currentUserInputIfGiven(),
                recordedContext = recordedContext
            )
            return
        }

        viewModel.saveToExistingMole(
            moleId = moleId,
            title = binding.titleEditText.text.toString(),
            description = binding.descriptionEditText.text.toString(),
            bodyPart = selectedBodyPart,
            bodyPartColorCode = bodyPartColorCode,
            bodyRegionId = selectedBodyRegionId,
            userInput = currentUserInputIfGiven(),
            recordedContext = recordedContext
        )
    }

    private fun navigateBack(regionId: BodyRegionId) {
        val intent = if (regionId != BodyRegionId.UNKNOWN) {
            Intent(this, BodyPartActivity::class.java).apply {
                putExtra(BodyRegionContract.EXTRA_REGION_ID, regionId.value)
            }
        } else {
            Intent(this, MainActivity::class.java)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
        finish()
    }

    private fun showABCDEInfo() {
        AlertDialog.Builder(this)
            .setTitle(R.string.abcde_info_title)
            .setMessage(R.string.abcde_info_content)
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun showError(message: String) {
        displayUnavailable(getString(R.string.result_failed_title), message)
    }

    override fun onDestroy() {
        // Detach the drawable before the ViewModel releases its bitmap on final destruction.
        if (::binding.isInitialized) binding.resultImageView.setImageDrawable(null)
        super.onDestroy()
    }
}
