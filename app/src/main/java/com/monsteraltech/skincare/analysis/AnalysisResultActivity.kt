package com.monsteraltech.skincare.analysis
import androidx.activity.enableEdgeToEdge
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.placement.BodyPlacementActivity
import com.monsteraltech.skincare.body.presentation.BodyRegionContract
import com.monsteraltech.skincare.body.presentation.BodyRegions
import com.monsteraltech.skincare.body.review.ReviewActivity
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.monsteraltech.skincare.utils.InsetEdges
import com.monsteraltech.skincare.utils.applySystemBarInsets
import com.monsteraltech.skincare.utils.extendIntoStatusBar
import com.monsteraltech.skincare.utils.scrollAboveSystemBars
import dagger.hilt.android.AndroidEntryPoint
import com.monsteraltech.skincare.MainActivity
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.BodyPartActivity
import com.monsteraltech.skincare.body.mole.dialog.MoleSelectorDialog
import com.monsteraltech.skincare.body.mole.model.UserAbcdeInput
import com.monsteraltech.skincare.body.mole.util.RiskLevelTranslator
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.camera.CaptureArgs
import com.monsteraltech.skincare.camera.CaptureDraftStore
import javax.inject.Inject
import com.monsteraltech.skincare.databinding.ActivityAnalysisResultEnhancedBinding
import com.monsteraltech.skincare.utils.MedicalDisclaimerHelper
import kotlinx.coroutines.launch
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
    private lateinit var explanationAdapter: ExplanationAdapter
    private lateinit var progressManager: ProgressManager
    private lateinit var disclaimerHelper: MedicalDisclaimerHelper
    private var bodyPartColorCode: String? = null
    private var selectedBodyPart: String = ""
    private var selectedBodyRegionId: BodyRegionId? = null
    private var overlayShown = false
    private var targetMoleId: String? = null
    private var inReview = false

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
        if (savedInstanceState?.getBoolean("manualInputVisible") == true) {
            binding.userInputContainer.isVisible = true
            binding.toggleUserInputButton.setText(R.string.user_abcde_hide_button)
        }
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
        super.onSaveInstanceState(outState)
    }

    private fun setupUI() {
        disclaimerHelper = MedicalDisclaimerHelper(this)
        explanationAdapter = ExplanationAdapter()
        binding.explanationsRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@AnalysisResultActivity)
            adapter = explanationAdapter
        }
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
        binding.historyButton.setOnClickListener { showHistoryDialog() }
        binding.infoButton.setOnClickListener { showABCDEInfo() }
        binding.disclaimerInfoButton.setOnClickListener {
            disclaimerHelper.showInformationalDisclaimer(this)
        }
        setupBodyPartSpinner()
        setupUserInputSection()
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
                            else Toast.makeText(this@AnalysisResultActivity,
                                getString(R.string.save_associated_success, saved.existingMoleTitle), Toast.LENGTH_SHORT).show()
                            captureArgs?.let { drafts.discard(it.captureId) }
                        }
                    }
                }
                launch {
                    viewModel.targetMole.collect { mole ->
                        if (mole != null) {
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
                displayUnavailable(getString(R.string.analysis_cancelled))
            }
            is AnalysisResultViewModel.AnalysisState.Failed -> {
                progressManager.showErrorWithAccessibility(state.message)
                hideProcessingOverlay()
                showError("Error en análisis: ${state.message}")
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
        binding.toggleUserInputButton.setOnClickListener {
            val isVisible = binding.userInputContainer.visibility == View.VISIBLE
            binding.userInputContainer.visibility = if (isVisible) View.GONE else View.VISIBLE
            binding.toggleUserInputButton.text = getString(
                if (isVisible) R.string.user_abcde_add_button else R.string.user_abcde_hide_button
            )
        }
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

    /** Los valores del usuario solo se guardan si desplegó la sección para introducirlos. */
    private fun currentUserInputIfVisible(): UserAbcdeInput? =
        if (binding.userInputContainer.isVisible) currentUserInput() else null

    private fun setupSliderListener(
        slider: com.google.android.material.slider.Slider,
        valueText: android.widget.TextView,
        maxValue: Float
    ) {
        slider.addOnChangeListener { _, value, _ ->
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
        binding.abcdeCard.isVisible = true
        binding.riskIndicator.isVisible = true
        val scorePercentage = (result.combinedScore * 100).toInt()
        binding.combinedScoreText.text = "$scorePercentage%"
        updateRiskIndicator(result.combinedRiskLevel)
        binding.recommendationText.text = result.recommendation
        updateCardColor(result.urgencyLevel)
        displayABCDEScores(result.abcdeResult)
        binding.aiProbabilityText.text =
            ExperimentalScorePresentation.ai(result.aiProbability)
        explanationAdapter.setExplanations(result.explanations)
        // El historial de evolución aún es un diálogo provisional; la pantalla
        // de comparación antes/después lo sustituirá.
        binding.historyButton.isVisible = false
        binding.aiTotalScore.text = String.format("%.1f", result.abcdeResult.totalScore)
        updateUserTotalAndComparison()
    }

    private fun displayPartialResult(result: AnalysisOutcome.Partial) {
        clearCombinedResult(getString(R.string.analysis_partial))
        binding.recommendationText.setText(R.string.analysis_partial_guidance)
        binding.aiProbabilityText.text = when (val ai = result.ai) {
            is AnalysisSignal.Available -> ExperimentalScorePresentation.ai(ai.value.probability)
            is AnalysisSignal.Unavailable -> ai.message
        }
        val abcde = (result.abcde as? AnalysisSignal.Available)?.value
        binding.abcdeCard.isVisible = abcde != null
        if (abcde != null) displayABCDEScores(abcde)
        binding.aiTotalScore.text = abcde?.let { String.format(Locale.getDefault(), "%.1f", it.totalScore) } ?: getString(R.string.analysis_unavailable)
        explanationAdapter.setExplanations(listOfNotNull(
            (result.ai as? AnalysisSignal.Unavailable)?.message,
            (result.abcde as? AnalysisSignal.Unavailable)?.message
        ))
        updateUserTotalAndComparison()
    }

    private fun clearCombinedResult(status: String) {
        binding.combinedScoreText.setText(R.string.analysis_unavailable)
        binding.riskLevelText.text = status
        binding.riskLevelText.setTextColor(binding.recommendationText.currentTextColor)
        binding.riskIndicator.isVisible = false
        binding.analysisCard.setCardBackgroundColor(com.google.android.material.color.MaterialColors.getColor(binding.analysisCard, com.google.android.material.R.attr.colorSurface))
        binding.historyButton.isVisible = false
    }

    private fun displayUnavailable(status: String) {
        clearCombinedResult(status)
        binding.abcdeCard.isVisible = false
        binding.aiProbabilityText.setText(R.string.analysis_unavailable)
        binding.aiTotalScore.setText(R.string.analysis_unavailable)
        binding.comparisonText.setText(R.string.analysis_abcde_unavailable)
        binding.recommendationText.text = status
        explanationAdapter.setExplanations(emptyList())
    }

    private fun updateRiskIndicator(riskLevel: MelanomaAIDetector.RiskLevel) {
        val translatedText = RiskLevelTranslator.translateRiskLevel(this, riskLevel.name)
        val color = getColor(RiskLevelTranslator.getRiskLevelColor(riskLevel.name))
        binding.riskLevelText.setTextColor(color)
        binding.riskIndicator.setBackgroundColor(color)
        binding.riskLevelText.text = "Riesgo: $translatedText"
    }

    private fun updateCardColor(urgencyLevel: MelanomaAIDetector.UrgencyLevel) {
        val color = when (urgencyLevel) {
            MelanomaAIDetector.UrgencyLevel.ROUTINE -> getColor(R.color.card_routine)
            MelanomaAIDetector.UrgencyLevel.MONITOR -> getColor(R.color.card_monitor)
            MelanomaAIDetector.UrgencyLevel.CONSULT -> getColor(R.color.card_consult)
            MelanomaAIDetector.UrgencyLevel.URGENT -> getColor(R.color.card_urgent)
        }
        binding.analysisCard.setCardBackgroundColor(color)
    }

    private fun displayABCDEScores(abcdeResult: ABCDEAnalyzerOpenCV.ABCDEResult) {
        binding.asymmetryScore.text = String.format("%.1f/2", abcdeResult.asymmetryScore)
        binding.asymmetryProgress.setProgress((abcdeResult.asymmetryScore / 2f * 100).toInt(), true)
        binding.borderScore.text = String.format("%.1f/8", abcdeResult.borderScore)
        binding.borderProgress.setProgress((abcdeResult.borderScore / 8f * 100).toInt(), true)
        binding.colorScore.text = String.format("%.1f/6", abcdeResult.colorScore)
        binding.colorProgress.setProgress((abcdeResult.colorScore / 6f * 100).toInt(), true)
        val diameterScore = abcdeResult.diameterScore
        binding.diameterProgress.isInvisible = diameterScore == null
        if (diameterScore == null) {
            binding.diameterScore.setText(R.string.analysis_diameter_not_measured)
        } else {
            binding.diameterScore.text = String.format("%.1f/5", diameterScore)
            binding.diameterProgress.setProgress((diameterScore / 5f * 100).toInt(), true)
        }
        when (val evolution = abcdeResult.evolution) {
            is EvolutionAssessment.Measured -> {
                binding.evolutionLayout.isVisible = true
                binding.evolutionProgress.isInvisible = false
                binding.evolutionScore.text = String.format("%.1f/3", evolution.score)
                binding.evolutionProgress.setProgress((evolution.score / 3f * 100).toInt(), true)
            }
            is EvolutionAssessment.Abstained -> {
                binding.evolutionLayout.isVisible = true
                binding.evolutionProgress.isInvisible = true
                binding.evolutionScore.setText(R.string.analysis_evolution_not_comparable)
            }
            EvolutionAssessment.NotRequested -> binding.evolutionLayout.isVisible = false
        }
        binding.abcdeTotalScore.text = String.format("Score ABCDE: %.1f", abcdeResult.totalScore)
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
                    description = description,
                    bodyPart = selectedBodyPart,
                    bodyPartColorCode = bodyPartColorCode,
                    bodyRegionId = selectedBodyRegionId,
                    userInput = currentUserInputIfVisible(),
                    recordedContext = recordedContext
                )
            } else {
                viewModel.saveAsNewMole(
                    title = title,
                    description = description,
                    bodyPart = selectedBodyPart,
                    bodyPartColorCode = bodyPartColorCode,
                    bodyRegionId = selectedBodyRegionId,
                    userInput = currentUserInputIfVisible(),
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
                userInput = currentUserInputIfVisible(),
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
            userInput = currentUserInputIfVisible(),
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

    private fun showHistoryDialog() {
        AlertDialog.Builder(this)
            .setTitle("Historial de Evolución")
            .setMessage("Función en desarrollo. Aquí se mostrará el historial de cambios del lunar.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showABCDEInfo() {
        AlertDialog.Builder(this)
            .setTitle("Criterios ABCDE")
            .setMessage(
                """
                La regla ABCDE evalúa:
                A - Asimetría: Si una mitad no coincide con la otra
                B - Bordes: Irregulares, desiguales o poco definidos
                C - Color: Múltiples colores o distribución desigual
                D - Diámetro: Mayor a 6mm (tamaño de un borrador de lápiz)
                E - Evolución: Cambios en tamaño, forma o color
                Este análisis combina estos criterios tradicionales con inteligencia artificial para una evaluación más precisa.
                """.trimIndent()
            )
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun showError(message: String) {
        displayUnavailable(message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        // Detach the drawable before the ViewModel releases its bitmap on final destruction.
        if (::binding.isInitialized) binding.resultImageView.setImageDrawable(null)
        super.onDestroy()
    }
}

class ExplanationAdapter : androidx.recyclerview.widget.RecyclerView.Adapter<ExplanationAdapter.ViewHolder>() {
    private var explanations: List<String> = emptyList()

    @Suppress("NotifyDataSetChanged")
    fun setExplanations(newExplanations: List<String>) {
        explanations = newExplanations
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_explanation, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(explanations[position])
    }

    override fun getItemCount() = explanations.size

    class ViewHolder(itemView: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(itemView) {
        private val textView: android.widget.TextView = itemView.findViewById(R.id.explanationText)
        fun bind(explanation: String) {
            textView.text = explanation
        }
    }
}
