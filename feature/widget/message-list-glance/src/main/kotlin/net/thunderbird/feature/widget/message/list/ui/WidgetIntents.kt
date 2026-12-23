package net.thunderbird.feature.widget.message.list.ui

import android.content.Intent
import net.thunderbird.feature.widget.message.list.MessageListItem

/** The screens the widget opens. Each tap starts its activity directly from the home screen. */
internal class WidgetIntents(
    val openApp: Intent,
    val compose: Intent,
    val reply: (MessageListItem) -> Intent,
    val openMessage: (MessageListItem) -> Intent,
    val assistant: Intent,
    val search: Intent,
    val attachments: Intent,
    val tools: Intent,
    /** Opens or answers a mail known by its identity string (Le mot du jour), or null when it is unknown. */
    val openReference: (String) -> Intent? = { null },
    val replyReference: (String) -> Intent? = { null },
)
