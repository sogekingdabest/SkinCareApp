package com.monsteraltech.skincare.body.map

import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.account.AccountSettings
import kotlinx.coroutines.CancellationException

/**
 * Días entre dos fotos de un lunar: los del recordatorio del perfil. Sin ajustes legibles se usan
 * los de un perfil recién creado.
 */
internal suspend fun AccountProfileRepository.reviewInterval(owner: String): Int {
    val settings = try {
        val result = getUserSettings()
        (result.getErrorOrNull()?.exception as? CancellationException)?.let { throw it }
        result.getDataOrNull()?.takeIf { it.userId == owner }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) { null }
    return (settings ?: AccountSettings()).moleCheckupFrequency
}
