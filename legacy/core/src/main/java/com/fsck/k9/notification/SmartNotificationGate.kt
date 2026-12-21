package com.fsck.k9.notification

/**
 * Mon Courrier: smart notifications. The app sets [decide] when it starts. It gets the sender address, the sender
 * name, the subject and the preview of a new mail, and returns false when the mail must not get its own
 * notification (for example a promo, which goes into the daily summary instead).
 */
object SmartNotificationGate {
    @Volatile
    var decide: ((address: String, name: String, subject: String, preview: String) -> Boolean)? = null

    fun shouldNotify(address: String, name: String, subject: String, preview: String): Boolean =
        runCatching { decide?.invoke(address, name, subject, preview) ?: true }.getOrDefault(true)
}
