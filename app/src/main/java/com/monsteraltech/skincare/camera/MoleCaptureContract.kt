package com.monsteraltech.skincare.camera

object MoleCaptureContract {
    const val EXTRA_CAPTURE_ID = "CAPTURE_ID"
    const val EXTRA_BODY_REGION_ID = com.monsteraltech.skincare.body.presentation.BodyRegionContract.EXTRA_REGION_ID
    const val EXTRA_PHOTO_PATH = "PHOTO_PATH"
    const val EXTRA_IS_FRONT_CAMERA = "IS_FRONT_CAMERA"
    const val EXTRA_BODY_PART_COLOR = "BODY_PART_COLOR"
    const val EXTRA_MOLE_ID = "MOLE_ID"

    /** Lado del cuerpo que se veía al pedir la foto: solo decide por dónde se empieza a situar el lunar. */
    const val EXTRA_BODY_SIDE = "BODY_SIDE"

    /** La foto es un paso de la revisión: al guardarla se vuelve a ella, no a la zona. */
    const val EXTRA_REVIEW = "REVIEW"
}
