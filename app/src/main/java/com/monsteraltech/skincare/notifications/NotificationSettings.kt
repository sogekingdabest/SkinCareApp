package com.monsteraltech.skincare.notifications
import com.monsteraltech.skincare.account.AccountSettings
import com.monsteraltech.skincare.account.DEFAULT_REVIEW_DAYS
data class NotificationSettings(
    val moleCheckups: Boolean = false,
    val moleCheckupTime: String = "16:00",
    val moleCheckupFrequency: Int = DEFAULT_REVIEW_DAYS,
    val vibration: Boolean = true,
    val sound: Boolean = true
)
fun AccountSettings.toNotificationSettings(): NotificationSettings {
    return NotificationSettings(
        moleCheckups = this.moleCheckupsEnabled,
        moleCheckupTime = this.moleCheckupTime,
        moleCheckupFrequency = this.moleCheckupFrequency,
        vibration = this.notificationVibration,
        sound = this.notificationSound
    )
}
fun NotificationSettings.toAccountSettings(currentSettings: AccountSettings): AccountSettings {
    return currentSettings.copy(
        moleCheckupsEnabled = this.moleCheckups,
        moleCheckupTime = this.moleCheckupTime,
        moleCheckupFrequency = this.moleCheckupFrequency,
        notificationVibration = this.vibration,
        notificationSound = this.sound
    )
}