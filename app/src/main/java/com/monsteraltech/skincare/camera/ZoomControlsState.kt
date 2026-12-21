package com.monsteraltech.skincare.camera

/**
 * Estado de los controles de zoom para un [DigitalZoomController.ZoomInfo], separado de la
 * vista para poder probarlo en la JVM.
 *
 * El Slider de Material lanza IllegalStateException al dibujarse si su valor es NaN o queda
 * fuera de [valueFrom, valueTo]. Una cámara sin zoom (muchas frontales informan
 * `maxZoomRatio = 1.0`) da un rango nulo, y la división por él da NaN.
 */
internal data class ZoomControlsState(
    val sliderValue: Float,
    val zoomAvailable: Boolean,
    val canZoomIn: Boolean,
    val canZoomOut: Boolean,
) {
    companion object {
        fun from(
            zoomInfo: DigitalZoomController.ZoomInfo,
            sliderFrom: Float,
            sliderTo: Float,
        ): ZoomControlsState {
            val zoomRange = zoomInfo.maxLevel - zoomInfo.minLevel
            // `!(x > 0)` también descarta NaN, que no es mayor ni menor que nada.
            if (!(zoomRange > 0f)) {
                return ZoomControlsState(
                    sliderValue = sliderFrom,
                    zoomAvailable = false,
                    canZoomIn = false,
                    canZoomOut = false,
                )
            }
            val fraction = ((zoomInfo.currentLevel - zoomInfo.minLevel) / zoomRange)
                .takeUnless { it.isNaN() }
                ?.coerceIn(0f, 1f)
                ?: 0f
            return ZoomControlsState(
                sliderValue = sliderFrom + fraction * (sliderTo - sliderFrom),
                zoomAvailable = true,
                canZoomIn = zoomInfo.currentLevel < zoomInfo.maxLevel,
                canZoomOut = zoomInfo.currentLevel > zoomInfo.minLevel,
            )
        }
    }
}
