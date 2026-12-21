package com.monsteraltech.skincare.camera
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.ZoomState
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
class DigitalZoomController(private val lifecycleOwner: LifecycleOwner) {
    companion object {
        private const val TAG = "DigitalZoomController"
        private const val MIN_ZOOM_RATIO = 1.0f
        private const val MAX_ZOOM_RATIO = 5.0f
        private const val ZOOM_STEP = 0.1f
        private const val STABILIZATION_THRESHOLD = 2.0f
        private const val OPTIMAL_ZOOM_THRESHOLD = 2.5f
    }
    private val _currentZoomLevel = MutableStateFlow(MIN_ZOOM_RATIO)
    val currentZoomLevel: StateFlow<Float> = _currentZoomLevel.asStateFlow()
    private val _isStabilizationEnabled = MutableStateFlow(false)
    val isStabilizationEnabled: StateFlow<Boolean> = _isStabilizationEnabled.asStateFlow()
    private val _maxZoomRatio = MutableStateFlow(MAX_ZOOM_RATIO)
    val maxZoomRatio: StateFlow<Float> = _maxZoomRatio.asStateFlow()
    /**
     * Estado para los controles de zoom. Emite también cuando solo cambia el máximo: al enlazar
     * una cámara, el nivel suele seguir en 1x y lo único nuevo es su rango.
     */
    val zoomInfo: Flow<ZoomInfo> =
        combine(currentZoomLevel, maxZoomRatio, isStabilizationEnabled) { level, max, stabilized ->
            ZoomInfo(
                currentLevel = level,
                minLevel = MIN_ZOOM_RATIO,
                maxLevel = max,
                isStabilizationActive = stabilized,
                isOptimalForSmallMoles = level >= OPTIMAL_ZOOM_THRESHOLD
            )
        }
    private var camera: Camera? = null
    private var cameraControl: CameraControl? = null
    private var zoomStateObserver: Observer<ZoomState>? = null
    fun initialize(camera: Camera) {
        // Quitar el observer anterior si la cámara se re-vincula (p. ej. tras onPause/onResume),
        // para no acumular observers duplicados.
        zoomStateObserver?.let { previous ->
            this.camera?.cameraInfo?.zoomState?.removeObserver(previous)
        }
        this.camera = camera
        this.cameraControl = camera.cameraControl
        zoomStateObserver = Observer { zoomState ->
            val currentRatio = zoomState.zoomRatio
            // El máximo va antes: un colector en Main.immediate se ejecuta dentro de la
            // asignación del nivel y leería el máximo de la cámara anterior.
            _maxZoomRatio.value = minOf(zoomState.maxZoomRatio, MAX_ZOOM_RATIO)
            _currentZoomLevel.value = currentRatio
            val shouldStabilize = currentRatio >= STABILIZATION_THRESHOLD
            if (_isStabilizationEnabled.value != shouldStabilize) {
                _isStabilizationEnabled.value = shouldStabilize
                Log.d(TAG, "Estabilización ${if (shouldStabilize) "activada" else "desactivada"} en zoom ${currentRatio}x")
            }
        }
        camera.cameraInfo.zoomState.observe(lifecycleOwner, zoomStateObserver!!)
        Log.d(TAG, "DigitalZoomController inicializado")
    }
    fun setZoomLevel(level: Float): Boolean {
        val cameraControl = this.cameraControl ?: return false
        val clampedLevel = level.coerceIn(MIN_ZOOM_RATIO, _maxZoomRatio.value)
        return try {
            cameraControl.setZoomRatio(clampedLevel)
            Log.d(TAG, "Zoom establecido a ${clampedLevel}x")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error estableciendo zoom", e)
            false
        }
    }
    fun zoomIn(): Boolean {
        val newLevel = (_currentZoomLevel.value + ZOOM_STEP).coerceAtMost(_maxZoomRatio.value)
        return setZoomLevel(newLevel)
    }
    fun zoomOut(): Boolean {
        val newLevel = (_currentZoomLevel.value - ZOOM_STEP).coerceAtLeast(MIN_ZOOM_RATIO)
        return setZoomLevel(newLevel)
    }
    fun resetZoom(): Boolean {
        return setZoomLevel(MIN_ZOOM_RATIO)
    }
    fun setOptimalZoomForSmallMoles(): Boolean {
        val optimalZoom = 3.0f.coerceAtMost(_maxZoomRatio.value)
        return setZoomLevel(optimalZoom)
    }
    fun enableStabilization(enabled: Boolean) {
        _isStabilizationEnabled.value = enabled
        Log.d(TAG, "Estabilización ${if (enabled) "habilitada" else "deshabilitada"} manualmente")
    }
    fun getCurrentZoomLevel(): Float {
        return _currentZoomLevel.value
    }
    fun cleanup() {
        zoomStateObserver?.let { observer ->
            camera?.cameraInfo?.zoomState?.removeObserver(observer)
        }
        camera = null
        cameraControl = null
        zoomStateObserver = null
        Log.d(TAG, "DigitalZoomController limpiado")
    }
    data class ZoomInfo(
        val currentLevel: Float,
        val minLevel: Float,
        val maxLevel: Float,
        val isStabilizationActive: Boolean,
        val isOptimalForSmallMoles: Boolean
    )
}