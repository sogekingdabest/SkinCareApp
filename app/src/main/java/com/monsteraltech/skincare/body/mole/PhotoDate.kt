package com.monsteraltech.skincare.body.mole

import java.text.DateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

/** Fecha corta de una foto, como «16 dic 2026»; null si no se guardó. */
internal fun photoDate(takenAt: Instant): String? {
    if (takenAt.toEpochMilli() <= 0) return null
    return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-ES")).format(Date.from(takenAt))
}
