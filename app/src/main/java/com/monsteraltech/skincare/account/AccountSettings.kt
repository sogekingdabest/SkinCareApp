package com.monsteraltech.skincare.account

/** Días entre dos fotos de un lunar mientras nadie elige otra cosa: el autoexamen es mensual. */
const val DEFAULT_REVIEW_DAYS = 30

/** El valor inicial de las versiones anteriores; cada perfil lo guardaba al crearse. */
private const val FORMER_DEFAULT_REVIEW_DAYS = 7

data class AccountSettings(
    val userId: String = "",
    val notificationsEnabled: Boolean = true,
    val darkModeEnabled: Boolean = false,
    val language: String = "es",
    val moleCheckupsEnabled: Boolean = false,
    val moleCheckupTime: String = "16:00",
    val moleCheckupFrequency: Int = DEFAULT_REVIEW_DAYS,
    /** Distingue unos 7 días elegidos de los que venían puestos. */
    val moleCheckupFrequencyChosen: Boolean = false,
    val notificationVibration: Boolean = true,
    val notificationSound: Boolean = true,
    val autoBackup: Boolean = false,
    val analysisProfile: AnalysisProfile? = null
)

/**
 * Pasa a [DEFAULT_REVIEW_DAYS] los 7 días que venían puestos en perfiles y copias anteriores. Quien
 * ya tiene encendido el recordatorio semanal lo conserva, también si después lo apaga.
 */
internal fun AccountSettings.withCurrentReviewDefault(): AccountSettings = when {
    moleCheckupFrequencyChosen || moleCheckupFrequency != FORMER_DEFAULT_REVIEW_DAYS -> this
    moleCheckupsEnabled -> copy(moleCheckupFrequencyChosen = true)
    else -> copy(moleCheckupFrequency = DEFAULT_REVIEW_DAYS)
}
