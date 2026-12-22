package com.fsck.k9.notification

/**
 * Mon Courrier: smart notifications. The app sets [decide] when it starts. It gets the sender address, the sender
 * name, the subject and the preview of a new mail, and returns false when the mail must not get its own
 * notification (for example a promo, which goes into the daily summary instead).
 */
object SmartNotificationGate {
    @Volatile
    var decide: ((address: String, name: String, subject: String, preview: String) -> Boolean)? = null

    /** The colour and the name of the category of a mail, or `null` to keep the look of the account. */
    @Volatile
    var style: ((address: String, name: String, subject: String, preview: String) -> Style?)? = null

    class Style(val color: Int, val label: String)

    fun styleOf(address: String, name: String, subject: String, preview: String): Style? =
        runCatching { style?.invoke(address, name, subject, preview) }.getOrNull()

    fun shouldNotify(address: String, name: String, subject: String, preview: String): Boolean =
        runCatching { decide?.invoke(address, name, subject, preview) ?: true }.getOrDefault(true)
}
