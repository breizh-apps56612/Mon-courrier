package com.fsck.k9.notification

import android.app.PendingIntent
import app.k9mail.legacy.message.controller.MessageReference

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

    /** The login code a new mail brings, or `null`. */
    @Volatile
    var code: (
        (reference: MessageReference, address: String, name: String, subject: String, preview: String) -> Code?
    )? = null

    /** [value] is shown in the title of the notification, [copy] puts it in the clipboard. */
    class Code(val value: String, val copy: PendingIntent)

    fun codeOf(reference: MessageReference, address: String, name: String, subject: String, preview: String): Code? =
        runCatching { code?.invoke(reference, address, name, subject, preview) }.getOrNull()

    fun styleOf(address: String, name: String, subject: String, preview: String): Style? =
        runCatching { style?.invoke(address, name, subject, preview) }.getOrNull()

    fun shouldNotify(address: String, name: String, subject: String, preview: String): Boolean =
        runCatching { decide?.invoke(address, name, subject, preview) ?: true }.getOrDefault(true)
}
