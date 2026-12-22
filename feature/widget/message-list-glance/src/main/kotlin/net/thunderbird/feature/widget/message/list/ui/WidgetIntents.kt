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
)
