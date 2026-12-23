package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the main screen shows in place of the inbox list, with the looks Casiers and Un par un. */
sealed interface LookPage {
    data object Home : LookPage

    /** The mails of the inbox, all of them or those of a category (its name in `MailCategoryHub`). */
    data class Mails(val category: String? = null, val sub: String? = null, val detail: String? = null) : LookPage

    /** The classic list: several mails at once, chips, rules and AI. */
    data object FullList : LookPage
}

/** Link between the menu and the main screen for the looks Casiers and Un par un. */
object LookNav {
    var page: LookPage by mutableStateOf(LookPage.Home)

    /** Set by the drawer. */
    var openMenu: (() -> Unit)? = null
    var closeMenu: (() -> Unit)? = null

    /** Grows each time the menu is closed, so that it opens again from its top. */
    var menuClosings: Int by mutableStateOf(0)

    /** Set by the main screen: number of mails waiting in « À supprimer », and the window that lists them. */
    var binCount: Int by mutableStateOf(0)
    var openBin: (() -> Unit)? = null

    /**
     * Set by the main screen: what the AI is doing, with the ways to « À faire » and « Registre », drawn in the menu.
     */
    var aiTile: (@Composable () -> Unit)? = null
}
