package com.monsteraltech.skincare.camera
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.enableEdgeToEdge
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.DrawableImageViewTarget
import com.bumptech.glide.request.transition.Transition
import com.monsteraltech.skincare.utils.fitContentToSafeDrawing
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.AnalysisResultActivity
import com.monsteraltech.skincare.analysis.comparison.CapturedPhotoCheck
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil
import com.monsteraltech.skincare.body.presentation.regionName
import com.monsteraltech.skincare.databinding.ActivityPreviewBinding
import com.monsteraltech.skincare.utils.UIUtils
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
@AndroidEntryPoint
class PreviewActivity : AppCompatActivity() {
    @Inject lateinit var drafts: CaptureDraftStore
    private var args: CaptureArgs? = null
    @Inject lateinit var photoDecoder: CapturedPhotoDecoder
    @Inject lateinit var checkPhoto: CapturedPhotoCheck
    private val followUpViewModel: FollowUpViewModel by viewModels()
    private var displayedBitmap: Bitmap? = null
    private var check: CapturedPhotoCheck.Result? = null
    private var previousIsUpright: Boolean? = null
    private var decodeJob: Job? = null
    companion object {
        private const val TAG = "PreviewActivity"

        /** Al comparar se acerca el centro, que es lo que enmarca el círculo de la cámara. */
        const val COMPARISON_ZOOM = 1.5f
    }
    private lateinit var binding: ActivityPreviewBinding
    private var photoFile: File? = null
    private var isFrontCamera: Boolean = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPreviewBinding.inflate(layoutInflater)
        enableEdgeToEdge()
        setContentView(binding.root)
        fitContentToSafeDrawing()
        binding.confirmButton.isEnabled = false
        try {
            args = CaptureArgs.read(intent, savedInstanceState, drafts)
            isFrontCamera = args!!.isFrontCamera
            photoFile = drafts.file(args!!.captureId)
            if (photoFile!!.isFile) displayImage(photoFile!!.absolutePath)
            else handleImageError("Imagen no encontrada")
        } catch (error: Exception) {
            handleImageError("Referencia de captura no válida")
        }
        setupButtons()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { followUpViewModel.followUp.filterNotNull().collect(::showFollowUp) }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = discardPhoto()
        })
    }
    private fun displayImage(photoPath: String) {
        decodeJob = lifecycleScope.launch {
            try {
                val bitmap = photoDecoder.decode(photoPath, isFrontCamera)
                if (bitmap == null) {
                    handleImageError("Error decodificando imagen")
                    return@launch
                }
                displayedBitmap = bitmap
                binding.previewImage.setImageBitmap(bitmap)
                binding.confirmButton.isEnabled = true
                check = checkPhoto(bitmap)
                renderCheck()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "Error mostrando imagen", error)
                handleImageError("Error procesando imagen: ${error.message}")
            }
        }
    }
    /** Dice de qué lunar es la foto y pone la anterior al lado, con el mismo recorte. */
    private fun showFollowUp(followUp: FollowUpViewModel.FollowUp) {
        val mole = followUp.mole
        binding.moleHeader.isVisible = true
        binding.moleTitle.text = mole.title.ifBlank { getString(R.string.map_unnamed_mole) }
        binding.molePlace.setText(regionName(mole.bodyRegionId ?: BodyRegionId.UNKNOWN, mole.bodySide))
        val previous = followUp.previous ?: return
        val source = ImageLoadingUtil.getImageSource(this, previous.reference) ?: return
        val sideBySide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        binding.photos.orientation = if (sideBySide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (photo in listOf(binding.previousPhoto, binding.newPhoto)) {
            photo.layoutParams = if (sideBySide) LinearLayout.LayoutParams(0, MATCH_PARENT, 1f) else LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        }
        for (image in listOf(binding.previousImage, binding.previewImage)) {
            image.scaleX = COMPARISON_ZOOM
            image.scaleY = COMPARISON_ZOOM
        }
        binding.previousPhoto.isVisible = true
        binding.photoGap.isVisible = true
        binding.newLabel.isVisible = true
        // De lado a lado cada foto es más estrecha: la fecha larga taparía el lunar.
        val date = DateFormat.getDateInstance(if (sideBySide) DateFormat.MEDIUM else DateFormat.LONG, Locale.forLanguageTag("es-ES"))
        binding.previousLabel.text = getString(R.string.preview_previous_photo, date.format(Date(previous.takenAtEpochMillis)))
        Glide.with(this).load(source).error(R.drawable.ic_image_error).into(object : DrawableImageViewTarget(binding.previousImage) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                super.onResourceReady(resource, transition)
                previousIsUpright = resource.intrinsicHeight >= resource.intrinsicWidth
                renderCheck()
            }
        })
    }

    private fun renderCheck() {
        val result = check ?: return
        val photo = displayedBitmap ?: return
        val issue = when (result) {
            CapturedPhotoCheck.Result.GOOD -> null
            CapturedPhotoCheck.Result.DARK -> R.string.preview_dark
            CapturedPhotoCheck.Result.BRIGHT -> R.string.preview_bright
            CapturedPhotoCheck.Result.BLURRY -> R.string.preview_blurry
            CapturedPhotoCheck.Result.SMALL -> R.string.preview_small
        }
        // Una vertical y otra horizontal tampoco se comparan, por bien que hayan salido.
        val turnTo = previousIsUpright?.takeIf { it != (photo.height >= photo.width) }
        binding.photoCheck.text = when {
            issue != null -> getString(R.string.preview_not_comparable, getString(issue))
            turnTo != null -> getString(if (turnTo) R.string.preview_turn_upright else R.string.preview_turn_sideways)
            else -> getString(R.string.preview_good)
        }
        val good = issue == null && turnTo == null
        binding.photoCheck.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (good) R.drawable.ic_check_circle else R.drawable.ic_map_info, 0, 0, 0)
        binding.photoCheck.isVisible = true
    }

    private fun setupButtons() {
        binding.confirmButton.setOnClickListener {
            confirmAndNavigateToAnalysis()
        }
        binding.discardButton.setOnClickListener {
            discardPhoto()
        }
    }
    private fun confirmAndNavigateToAnalysis() {
        val photoPath = photoFile?.absolutePath
        if (photoPath == null || !File(photoPath).exists()) {
            UIUtils.showErrorToast(this, getString(R.string.error_data_not_found))
            return
        }
        val intent = requireNotNull(args).toIntent(this, AnalysisResultActivity::class.java)
        binding.confirmButton.isEnabled = false
        startActivity(intent)
        finish()
    }
    private fun discardPhoto() {
        args?.let { drafts.discard(it.captureId) }
        setResult(RESULT_CANCELED)
        finish()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        args?.save(outState)
        super.onSaveInstanceState(outState)
    }

    private fun handleImageError(message: String) {
        Log.e(TAG, "Error de imagen: $message")
        binding.previewImage.setImageResource(R.drawable.cat)
        UIUtils.showErrorToast(this, getString(R.string.ui_error))
        binding.confirmButton.isEnabled = false
    }
    override fun onDestroy() {
        super.onDestroy()
        binding.previewImage.setImageDrawable(null)
        val release = {
            displayedBitmap?.recycle()
            displayedBitmap = null
        }
        decodeJob?.invokeOnCompletion { release() } ?: release()
    }
}
