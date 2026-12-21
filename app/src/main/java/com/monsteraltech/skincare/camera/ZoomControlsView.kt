package com.monsteraltech.skincare.camera
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.slider.Slider
import com.monsteraltech.skincare.R
class ZoomControlsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {
    companion object {
        private const val TAG = "ZoomControlsView"
        private const val SEEKBAR_MAX = 100
        private const val DISABLED_ALPHA = 0.38f
    }
    private lateinit var zoomInButton: ImageButton
    private lateinit var zoomOutButton: ImageButton
    private lateinit var zoomResetButton: ImageButton
    private lateinit var zoomOptimalButton: ImageButton
    private lateinit var zoomSeekBar: Slider
    private lateinit var zoomLevelText: TextView
    private lateinit var stabilizationIndicator: View
    private var zoomListener: ZoomControlListener? = null
    private var currentZoomInfo: DigitalZoomController.ZoomInfo? = null
    init {
        initializeView()
        setupClickListeners()
    }
    private fun initializeView() {
        orientation = HORIZONTAL
        LayoutInflater.from(context).inflate(R.layout.view_zoom_controls, this, true)
        zoomOutButton = findViewById(R.id.zoom_out_button)
        zoomInButton = findViewById(R.id.zoom_in_button)
        zoomResetButton = findViewById(R.id.zoom_reset_button)
        zoomOptimalButton = findViewById(R.id.zoom_optimal_button)
        zoomSeekBar = findViewById(R.id.zoom_seekbar)
        zoomLevelText = findViewById(R.id.zoom_level_text)
        stabilizationIndicator = findViewById(R.id.stabilization_indicator)
        zoomSeekBar.valueFrom = 0f
        zoomSeekBar.valueTo = SEEKBAR_MAX.toFloat()
        zoomSeekBar.value = 0f
        setupAccessibility()
    }
    private fun setupClickListeners() {
        zoomInButton.setOnClickListener {
            zoomListener?.onZoomIn()
        }
        zoomOutButton.setOnClickListener {
            zoomListener?.onZoomOut()
        }
        zoomResetButton.setOnClickListener {
            zoomListener?.onZoomReset()
        }
        zoomOptimalButton.setOnClickListener {
            zoomListener?.onZoomOptimal()
        }
        zoomSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val zoomInfo = currentZoomInfo ?: return@addOnChangeListener
                val zoomRange = zoomInfo.maxLevel - zoomInfo.minLevel
                val zoomLevel = zoomInfo.minLevel + (value / SEEKBAR_MAX) * zoomRange
                zoomListener?.onZoomLevelChanged(zoomLevel)
            }
        }
    }
    private fun setupAccessibility() {
        zoomInButton.contentDescription = "Aumentar zoom"
        zoomOutButton.contentDescription = "Disminuir zoom"
        zoomResetButton.contentDescription = "Resetear zoom a 1x"
        zoomOptimalButton.contentDescription = "Zoom óptimo para lunares pequeños"
        zoomSeekBar.contentDescription = "Control deslizante de zoom"
        stabilizationIndicator.contentDescription = "Indicador de estabilización activa"
    }
    fun updateZoomInfo(zoomInfo: DigitalZoomController.ZoomInfo) {
        currentZoomInfo = zoomInfo
        zoomLevelText.text = String.format("%.1fx", zoomInfo.currentLevel)
        val state = ZoomControlsState.from(zoomInfo, zoomSeekBar.valueFrom, zoomSeekBar.valueTo)
        zoomSeekBar.value = state.sliderValue
        // Sin rango (cámara sin zoom) no hay nada que ajustar: se desactivan todos los controles.
        zoomSeekBar.setEnabledAndDimmed(state.zoomAvailable)
        zoomResetButton.setEnabledAndDimmed(state.zoomAvailable)
        zoomOptimalButton.setEnabledAndDimmed(state.zoomAvailable)
        zoomOutButton.setEnabledAndDimmed(state.canZoomOut)
        zoomInButton.setEnabledAndDimmed(state.canZoomIn)
        zoomSeekBar.contentDescription = if (state.zoomAvailable) {
            "Control deslizante de zoom"
        } else {
            "Zoom no disponible en esta cámara"
        }
        stabilizationIndicator.visibility = if (zoomInfo.isStabilizationActive) View.VISIBLE else View.GONE
        val isOptimal = zoomInfo.isOptimalForSmallMoles
        val optimalColor = if (isOptimal) {
            ContextCompat.getColor(context, R.color.md_theme_primary)
        } else {
            ContextCompat.getColor(context, R.color.md_theme_surfaceVariant)
        }
        zoomOptimalButton.backgroundTintList = android.content.res.ColorStateList.valueOf(optimalColor)
        updateAccessibilityInfo(zoomInfo)
    }
    /**
     * Atenúa el control entero: los iconos y los colores del Slider son fijos, y el fondo
     * desactivado de los botones casi no se distingue del normal.
     */
    private fun View.setEnabledAndDimmed(enabled: Boolean) {
        isEnabled = enabled
        alpha = if (enabled) 1f else DISABLED_ALPHA
    }
    private fun updateAccessibilityInfo(zoomInfo: DigitalZoomController.ZoomInfo) {
        val zoomDescription = "Zoom actual: ${String.format("%.1fx", zoomInfo.currentLevel)}"
        zoomLevelText.contentDescription = zoomDescription
        val stabilizationStatus = if (zoomInfo.isStabilizationActive) "activada" else "desactivada"
        stabilizationIndicator.contentDescription = "Estabilización $stabilizationStatus"
        val optimalStatus = if (zoomInfo.isOptimalForSmallMoles) "activo" else "inactivo"
        zoomOptimalButton.contentDescription = "Zoom óptimo para lunares pequeños - $optimalStatus"
    }
    fun setZoomControlListener(listener: ZoomControlListener) {
        this.zoomListener = listener
    }
    interface ZoomControlListener {
        fun onZoomIn()
        fun onZoomOut()
        fun onZoomReset()
        fun onZoomOptimal()
        fun onZoomLevelChanged(level: Float)
    }
}