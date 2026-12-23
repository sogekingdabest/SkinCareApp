package com.monsteraltech.skincare.body.mole

import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Fecha corta de una foto, como «16 dic 2026»; null si no se guardó. */
internal fun photoDate(takenAt: Instant, zone: ZoneId = ZoneId.systemDefault()): String? {
    if (takenAt.toEpochMilli() <= 0) return null
    return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-ES"))
        .apply { timeZone = TimeZone.getTimeZone(zone) }.format(Date.from(takenAt))
}
