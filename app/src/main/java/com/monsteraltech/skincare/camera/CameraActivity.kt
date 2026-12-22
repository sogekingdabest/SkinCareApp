package com.monsteraltech.skincare.camera
import android.Manifest
import android.graphics.Color
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.presentation.BodyRegionContract
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.PointF
import android.os.Bundle
import android.util.Log
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.viewModels
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.monsteraltech.skincare.BuildConfig
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil
import com.monsteraltech.skincare.camera.guidance.CaptureGuidanceConfig
import com.monsteraltech.skincare.camera.guidance.CaptureGuidanceOverlay
import com.monsteraltech.skincare.camera.guidance.CaptureState
import com.monsteraltech.skincare.camera.guidance.ExperimentalCapturePreferences
import com.monsteraltech.skincare.camera.guidance.GuideState
import com.monsteraltech.skincare.camera.guidance.SimplifiedGuidanceManager
import com.monsteraltech.skincare.utils.InsetEdges
import com.monsteraltech.skincare.utils.OpenCvLibrary
import com.monsteraltech.skincare.utils.UIUtils
import com.monsteraltech.skincare.utils.applySystemBarInsets
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@AndroidEntryPoint
class CameraActivity : AppCompatActivity() {
    private val captureViewModel: CameraCaptureViewModel by viewModels()
    private val followUpViewModel: FollowUpViewModel by viewModels()
    @Inject lateinit var frameProcessorFactory: CaptureFrameProcessorFactory
    @Inject lateinit var openCv: OpenCvLibrary
    private lateinit var frameProcessor: CaptureFrameProcessor
    companion object {
        private const val TAG = "CameraActivity"
        private const val HIGH_ZOOM_EXPOSURE_THRESHOLD = 2.0f

        /** Deja ver a la vez la foto anterior y lo que enfoca la cámara. */
        private const val PREVIOUS_PHOTO_ALPHA = 0.45f
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var previewView: PreviewView
    private var imageCapture: ImageCapture? = null
    private var currentCameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
    private var isFlashEnabled: Boolean = false

    private lateinit var guidanceOverlay: CaptureGuidanceOverlay
    private val guidanceConfig = CaptureGuidanceConfig()
    private var currentGuidanceResult: SimplifiedGuidanceManager.GuidanceResult? = null
    private var captureValidityModelEnabled = false

    private var isOpenCvReady = false
    private var isCameraBound = false
    private var boundCamera: Camera? = null

    private lateinit var previewLauncher: ActivityResultLauncher<Intent>
    private lateinit var permissionLauncher: ActivityResultLauncher<String>
    private lateinit var captureButton: FloatingActionButton
    private lateinit var captureStatusIndicator: ImageView
    private lateinit var lightingIndicator: ImageView
    private lateinit var lightingIndicatorText: TextView
    private lateinit var moleIndicator: ImageView
    private lateinit var moleIndicatorText: TextView
    private lateinit var guidanceMessageText: TextView
    private lateinit var previousPhotoOverlay: ImageView
    private lateinit var previousPhotoToggle: View
    private lateinit var digitalZoomController: DigitalZoomController
    private lateinit var zoomControlsView: ZoomControlsView
    private var bodyRegionId: BodyRegionId? = null
    private var targetMoleId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La preview siempre es oscura: iconos claros en las barras con cualquier tema.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContentView(R.layout.activity_camera)
        bodyRegionId = BodyRegionContract.read(intent)
        targetMoleId =
            intent.getStringExtra(MoleCaptureContract.EXTRA_MOLE_ID)
                ?.takeIf(String::isNotBlank)
        val experimentalCapturePreferences = ExperimentalCapturePreferences(this)
        captureValidityModelEnabled =
            ExperimentalCapturePreferences.isCaptureValidityEffective(
                modelAvailable = BuildConfig.CAPTURE_VALIDITY_MODEL_ENABLED,
                userEnabled = experimentalCapturePreferences.captureValidityEnabled
            )
        frameProcessor = frameProcessorFactory.create(
            scope = lifecycleScope,
            config = guidanceConfig,
            semanticGateEnabled = captureValidityModelEnabled,
            onResult = ::updateUI,
            onError = { Log.e(TAG, "Error procesando frame", it) }
        )

        previewLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                UIUtils.showSuccessToast(this, getString(R.string.ui_operation_completed))
            } else if (result.resultCode == RESULT_CANCELED) {
                UIUtils.showInfoToast(this, getString(R.string.ui_changes_discarded))
            }
        }
        permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                UIUtils.showErrorToast(this, getString(R.string.error_permission_denied))
            }
        }

        setupUI()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { captureViewModel.preview.collect { args ->
                    if (args != null) {
                        previewLauncher.launch(args.toIntent(this@CameraActivity, PreviewActivity::class.java))
                        captureViewModel.previewOpened(args.captureId)
                    }
                } }
                launch { captureViewModel.isCapturing.collect { capturing ->
                    captureButton.isEnabled = !capturing && currentGuidanceResult?.state is CaptureState.ReadyToCapture
                } }
                launch { followUpViewModel.followUp.filterNotNull().collect(::showPreviousPhoto) }
                launch { followUpViewModel.showsPrevious.collect(::renderPreviousPhoto) }
            }
        }
        cameraExecutor = Executors.newSingleThreadExecutor()
        loadOpenCv()

        digitalZoomController = DigitalZoomController(this)
        zoomControlsView.setZoomControlListener(object : ZoomControlsView.ZoomControlListener {
            override fun onZoomIn() { digitalZoomController.zoomIn() }
            override fun onZoomOut() { digitalZoomController.zoomOut() }
            override fun onZoomReset() { digitalZoomController.resetZoom() }
            override fun onZoomOptimal() { digitalZoomController.setOptimalZoomForSmallMoles() }
            override fun onZoomLevelChanged(level: Float) { digitalZoomController.setZoomLevel(level) }
        })
        observeZoomState()

        if (!hasCameraPermission()) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setupUI() {
        previewView = findViewById(R.id.preview_view)
        captureButton = findViewById(R.id.capture_button)
        captureStatusIndicator = findViewById(R.id.capture_status_indicator)
        guidanceMessageText = findViewById(R.id.guidance_message)
        zoomControlsView = findViewById(R.id.zoom_controls_view)
        lightingIndicator = findViewById(R.id.lighting_indicator)
        lightingIndicatorText = findViewById(R.id.lighting_indicator_text)
        moleIndicator = findViewById(R.id.mole_detection_indicator)
        moleIndicatorText = findViewById(R.id.mole_detection_indicator_text)

        // La preview ocupa toda la pantalla; los controles se separan de las barras del sistema.
        findViewById<View>(R.id.quality_indicators_container)
            .applySystemBarInsets(margin = InsetEdges(left = true, top = true))
        guidanceMessageText.applySystemBarInsets(margin = InsetEdges.TOP_AND_HORIZONTAL)
        captureStatusIndicator.applySystemBarInsets(margin = InsetEdges(top = true))
        zoomControlsView.applySystemBarInsets(margin = InsetEdges.HORIZONTAL)
        captureButton.applySystemBarInsets(margin = InsetEdges(bottom = true))

        guidanceOverlay = CaptureGuidanceOverlay(this)
        guidanceOverlay.updateConfig(guidanceConfig)
        findViewById<FrameLayout>(R.id.guidance_overlay_container).addView(guidanceOverlay)

        previousPhotoOverlay = findViewById(R.id.previous_photo_overlay)
        previousPhotoToggle = findViewById(R.id.previous_photo_toggle)
        previousPhotoOverlay.alpha = PREVIOUS_PHOTO_ALPHA
        previousPhotoOverlay.outlineProvider = GuideCircleOutline(guidanceConfig.guideCircleRadiusFraction)
        previousPhotoOverlay.clipToOutline = true
        previousPhotoToggle.applySystemBarInsets(margin = InsetEdges(top = true, right = true))
        previousPhotoToggle.setOnClickListener { followUpViewModel.togglePrevious() }

        captureButton.isEnabled = false
        captureButton.setOnClickListener { takePhotoWithValidation() }
        previewView.contentDescription = getString(R.string.guidance_status_description)
        captureButton.contentDescription = getString(R.string.capture_button_description)
    }

    /** La foto guardada y la vista de la cámara tienen la misma forma y el mismo recorte, así que encajan. */
    private fun showPreviousPhoto(followUp: FollowUpViewModel.FollowUp) {
        val source = followUp.previous?.let { ImageLoadingUtil.getImageSource(this, it.reference) } ?: return
        Glide.with(this).load(source).into(previousPhotoOverlay)
        Glide.with(this).load(source).centerCrop().into(findViewById(R.id.previous_photo_thumbnail))
        previousPhotoToggle.isVisible = true
        renderPreviousPhoto(followUpViewModel.showsPrevious.value)
    }

    private fun renderPreviousPhoto(shown: Boolean) {
        previousPhotoOverlay.isVisible = shown && previousPhotoToggle.isVisible
        findViewById<TextView>(R.id.previous_photo_label)
            .setText(if (shown) R.string.camera_previous_hide else R.string.camera_previous_show)
        previousPhotoToggle.contentDescription = getString(
            if (shown) R.string.camera_previous_hide_description else R.string.camera_previous_show_description)
    }

    /** Recorta la foto anterior al círculo de la guía: fuera de él solo estorbaría. */
    private class GuideCircleOutline(private val radiusFraction: Float) : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = (minOf(view.width, view.height) * radiusFraction).toInt()
            val x = view.width / 2
            val y = view.height / 2
            outline.setOval(x - radius, y - radius, x + radius, y + radius)
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** La cámara se puede abrir mientras tanto: el guiado empieza cuando están listas las dos. */
    private fun loadOpenCv() {
        lifecycleScope.launch {
            isOpenCvReady = withContext(Dispatchers.IO) { openCv.load() }
            if (!isOpenCvReady) {
                UIUtils.showErrorToast(this@CameraActivity, getString(R.string.ui_error))
            } else if (isCameraBound) {
                frameProcessor.start()
            }
        }
    }

    /**
     * Observa el zoom durante toda la vida de la Activity: los controles siguen el
     * estado completo (nivel y rango de la cámara) y la compensación de exposición,
     * solo el nivel. Se reinicia automáticamente con el ciclo de vida (sin acumular
     * colectores por rebind).
     */
    private fun observeZoomState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { digitalZoomController.zoomInfo.collect(zoomControlsView::updateZoomInfo) }
                launch {
                    digitalZoomController.currentZoomLevel.collect { zoomLevel ->
                        boundCamera?.cameraControl?.setExposureCompensationIndex(
                            if (zoomLevel >= HIGH_ZOOM_EXPOSURE_THRESHOLD) -1 else 0
                        )
                    }
                }
            }
        }
    }

    private fun startCamera() {
        if (isCameraBound) return
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val provider = cameraProviderFuture.get()
            cameraProvider = provider

            val preview = Preview.Builder()
                .setTargetRotation(previewView.display.rotation)
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            imageCapture = ImageCapture.Builder()
                .setFlashMode(if (isFlashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setTargetRotation(previewView.display.rotation)
                .build()

            val imageAnalyzer = ImageAnalysis.Builder()
                .setTargetRotation(previewView.display.rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analyzer ->
                    analyzer.setAnalyzer(cameraExecutor, frameProcessor::submit)
                }

            try {
                frameProcessor.stop()
                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    this,
                    currentCameraSelector,
                    preview,
                    imageCapture,
                    imageAnalyzer
                )
                boundCamera = camera
                digitalZoomController.initialize(camera)
                isCameraBound = true
                currentGuidanceResult = null
                captureButton.isEnabled = false
                if (isOpenCvReady) frameProcessor.start()
                Log.d(TAG, "Cámara iniciada con análisis en tiempo real")
            } catch (e: Exception) {
                Log.e(TAG, "Error iniciando cámara", e)
                UIUtils.showErrorToast(this, getString(R.string.ui_error))
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun updateUI(
        guidanceResult: SimplifiedGuidanceManager.GuidanceResult,
        frameWidth: Int,
        frameHeight: Int
    ) {
        currentGuidanceResult = guidanceResult

        guidanceOverlay.setAnalysisFrameSize(frameWidth, frameHeight)
        val molePosition = guidanceResult.molePosition?.let { PointF(it.x.toFloat(), it.y.toFloat()) }
        guidanceOverlay.updateMolePosition(molePosition, guidanceResult.moleConfidence)
        guidanceOverlay.updateGuideState(guidanceResult.guideState)

        val statusIcon = when (guidanceResult.guideState) {
            GuideState.SEARCHING -> R.drawable.ic_search
            GuideState.CENTERING -> R.drawable.ic_center_focus_weak
            GuideState.POOR_LIGHTING -> R.drawable.ic_wb_sunny
            GuideState.BLURRY -> R.drawable.ic_blur_on
            GuideState.READY -> R.drawable.ic_check_circle
        }
        captureStatusIndicator.setImageResource(statusIcon)

        val canCapture = guidanceResult.state is CaptureState.ReadyToCapture && !captureViewModel.isCapturing.value && captureViewModel.preview.value == null
        captureButton.isEnabled = canCapture
        captureButton.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (canCapture) R.color.risk_very_low else R.color.risk_high)
        )

        val messageColor = when (guidanceResult.guideState) {
            GuideState.READY -> ContextCompat.getColor(this, R.color.risk_very_low)
            GuideState.POOR_LIGHTING -> ContextCompat.getColor(this, R.color.risk_high)
            else -> ContextCompat.getColor(this, R.color.risk_moderate)
        }
        guidanceMessageText.setTextColor(messageColor)
        guidanceMessageText.text = guidanceResult.message

        updateQualityIndicators(guidanceResult)
    }

    private fun updateQualityIndicators(guidanceResult: SimplifiedGuidanceManager.GuidanceResult) {
        val isLightingGood = guidanceResult.guideState != GuideState.POOR_LIGHTING
        val lightingColor = ContextCompat.getColor(
            this, if (isLightingGood) R.color.risk_very_low else R.color.risk_high
        )
        lightingIndicator.setColorFilter(lightingColor)
        lightingIndicatorText.text =
            getString(if (isLightingGood) R.string.quality_light_ok else R.string.quality_light_bad)
        lightingIndicatorText.setTextColor(lightingColor)

        val isReady = guidanceResult.state is CaptureState.ReadyToCapture
        val isMoleDetected = isReady || guidanceResult.state is CaptureState.MoleDetected
        val moleTextRes = when {
            isReady -> R.string.quality_mole_ok
            isMoleDetected -> R.string.quality_mole_partial
            else -> R.string.quality_mole_bad
        }
        val moleColor = ContextCompat.getColor(
            this,
            when {
                isReady -> R.color.risk_very_low
                isMoleDetected -> R.color.risk_moderate
                else -> R.color.risk_high
            }
        )
        moleIndicator.setColorFilter(moleColor)
        moleIndicatorText.text = getString(moleTextRes)
        moleIndicatorText.setTextColor(moleColor)
    }

    private fun takePhotoWithValidation() {
        val guidanceResult = currentGuidanceResult
        if (guidanceResult?.state !is CaptureState.ReadyToCapture) {
            UIUtils.showInfoToast(this, guidanceResult?.message ?: getString(R.string.guidance_centering))
            return
        }
        takePhoto()
    }

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return
        if (captureViewModel.isCapturing.value || captureViewModel.preview.value != null) return
        val draft = try { captureViewModel.prepare(currentCameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA, bodyRegionId, targetMoleId,
            CaptureArgs.readSide(intent), intent.getBooleanExtra(MoleCaptureContract.EXTRA_REVIEW, false)) } catch (error: Exception) {
            UIUtils.showErrorToast(this, getString(R.string.ui_error))
            return
        }
        val originalFile = draft.file
        captureButton.isEnabled = false
        val outputOptions = ImageCapture.OutputFileOptions.Builder(originalFile).build()
        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (originalFile.exists()) {
                        try { captureViewModel.completed(draft.id) } catch (error: Exception) {
                            captureViewModel.failed(draft.id)
                            Log.e(TAG, "Error conservando la captura", error)
                            UIUtils.showErrorToast(this@CameraActivity, getString(R.string.ui_error))
                        }
                    } else {
                        captureViewModel.failed(draft.id)
                        Log.e(TAG, "Error: Archivo de imagen no encontrado después de captura")
                        UIUtils.showErrorToast(this@CameraActivity, getString(R.string.error_data_not_found))
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    captureViewModel.failed(draft.id)
                    Log.e(TAG, "Error capturando foto", exception)
                    UIUtils.showErrorToast(this@CameraActivity, getString(R.string.ui_error))
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        if (hasCameraPermission()) {
            startCamera()
        }
    }

    override fun onPause() {
        super.onPause()
        frameProcessor.stop()
        releaseCamera()
    }

    override fun onDestroy() {
        super.onDestroy()
        frameProcessor.stop()
        releaseCamera()
        cameraExecutor.shutdown()
        if (::digitalZoomController.isInitialized) {
            digitalZoomController.cleanup()
        }
        if (::frameProcessor.isInitialized) frameProcessor.close()
    }

    private fun releaseCamera() {
        cameraProvider?.unbindAll()
        boundCamera = null
        isCameraBound = false
    }
}
