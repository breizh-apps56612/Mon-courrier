package net.thunderbird.feature.navigation.drawer.dropdown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.mail.folder.FolderRole
import net.thunderbird.feature.mail.folder.FolderType
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.DisplayAccount
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.DisplayFolder
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.MailDisplayAccount
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.MailDisplayFolder
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.UnifiedDisplayAccount
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.UnifiedDisplayFolder
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.Event
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.State
import net.thunderbird.feature.navigation.drawer.dropdown.ui.common.getDisplayAccountName
import net.thunderbird.feature.navigation.drawer.dropdown.ui.folder.prettyFolderName

private const val TIGHT = 1.1f

// Les menus dont le bas n'a pas la couleur du haut.
private val lowGround = setOf(Look.PAYSAGE, Look.CADRAN)
private val rule = 4.dp

/** One line or tile of the menu. */
internal class MenuEntry(val label: String, val icon: ImageVector, val count: Int = 0, val onClick: () -> Unit)

internal class FolderEntry(val label: String, val icon: ImageVector, val folder: DisplayFolder, val isInbox: Boolean)

/** The full screen menu of the looks Casiers and Un par un. */
@Composable
internal fun LookMenu(state: State, onEvent: (Event) -> Unit, colors: LookColors, modifier: Modifier = Modifier) {
    val folders = remember(state.rootFolder) { allFolders(state.rootFolder).distinctBy { it.folderId } }
    val main = remember(folders) { mainFolders(folders) }
    val others = remember(folders) { otherFolders(folders, main) }
    val openFolder: (FolderEntry) -> Unit = { entry ->
        MailCategoryHub.select(null)
        if (entry.isInbox) LookNav.page = LookPage.Home
        onEvent(Event.OnFolderClick(entry.folder))
    }
    val tools = tools(state, onEvent)
    val scroll = rememberScrollState()
    LaunchedEffect(LookNav.menuClosings) { scroll.scrollTo(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("DrawerContent")
            .background(if (LookStore.look.hasNightMenu) colors.night else colors.bg)
            // Derrière les boutons du téléphone, la couleur du bas du menu.
            .drawBehind {
                val ground = colors.menuGround()
                if (LookStore.look in lowGround) drawRect(ground, Offset(0f, size.height - 60.dp.toPx()))
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(scroll),
    ) {
        when (LookStore.look) {
            Look.CASIERS -> CasiersMenu(state, onEvent, colors, main, others, tools, openFolder)
            Look.UN_PAR_UN -> UnParUnMenu(state, onEvent, colors, main, others, tools, openFolder)
            else -> MoreLooksMenu(state, onEvent, colors, main, others, tools, openFolder)
        }
    }
}

private fun mainFolders(folders: List<DisplayFolder>): List<FolderEntry> = listOfNotNull(
    folders.findByType(FolderType.INBOX, FolderRole.INBOX)
        ?.let { FolderEntry("Réception", LookIcons.Inbox, it, isInbox = true) },
    folders.findByType(FolderType.SENT, FolderRole.SENT)
        ?.let { FolderEntry("Envoyés", LookIcons.Send, it, isInbox = false) },
    folders.findByType(FolderType.DRAFTS, FolderRole.DRAFTS)
        ?.let { FolderEntry("Brouillons", LookIcons.Draft, it, isInbox = false) },
    folders.findByType(FolderType.ARCHIVE, FolderRole.ARCHIVE)
        ?.let { FolderEntry("Archives", LookIcons.Archive, it, isInbox = false) },
    folders.findByType(FolderType.SPAM, FolderRole.SPAM)
        ?.let { FolderEntry("Indésirables", LookIcons.Spam, it, isInbox = false) },
    folders.findByType(FolderType.TRASH, FolderRole.TRASH)
        ?.let { FolderEntry("Corbeille", LookIcons.Trash, it, isInbox = false) },
)

private fun otherFolders(folders: List<DisplayFolder>, main: List<FolderEntry>): List<FolderEntry> {
    val known = main.map { it.folder.folderId }.toSet()
    return folders.filter { it.folderId !in known }.mapNotNull { folder ->
        val label = when (folder) {
            is MailDisplayFolder -> prettyFolderName(folder.folder.name)
            is UnifiedDisplayFolder -> if (folder.role == FolderRole.OUTBOX) "À envoyer" else null
            else -> null
        }
        label?.let { FolderEntry(it, LookIcons.Draft, folder, isInbox = false) }
    }
}

private fun tools(state: State, onEvent: (Event) -> Unit): List<MenuEntry> = buildList {
    fun tool(key: String): () -> Unit = { MailCategoryHub.openTool?.invoke(key) }
    add(MenuEntry("Chercher", LookIcons.Search, onClick = tool("search")))
    add(MenuEntry("Fichiers", LookIcons.Clip, onClick = tool("attachments")))
    add(MenuEntry("Assistant", LookIcons.Spark, onClick = tool("assistant")))
    add(MenuEntry("L'IA", LookIcons.Spark, onClick = tool("ai")))
    add(MenuEntry("Ménage", LookIcons.Broom) { MailCategoryHub.openCleanup?.invoke() })
    add(MenuEntry("Outils", lookIcon("tools") ?: LookIcons.Gear, onClick = tool("tools")))
    add(
        MenuEntry("Règles et IA", LookIcons.Rows) {
            LookNav.page = LookPage.FullList
            allFolders(state.rootFolder).findByType(FolderType.INBOX, FolderRole.INBOX)
                ?.let { onEvent(Event.OnFolderClick(it)) }
        },
    )
    if (LookNav.binCount > 0) {
        add(
            MenuEntry("À supprimer", LookIcons.Trash, LookNav.binCount) {
                LookNav.closeMenu?.invoke()
                LookNav.openBin?.invoke()
            },
        )
    }
    add(MenuEntry("Apparence", lookIcon("palette") ?: LookIcons.Moon, onClick = tool("look")))
    add(MenuEntry("Réglages", LookIcons.Gear) { onEvent(Event.OnSettingsClick) })
}

internal const val UNIFIED_INBOX = "Boîte unifiée"
internal const val UNIFIED_INBOX_DETAIL = "Les mails de tous tes comptes"

/** The unified inbox is only useful from two accounts on. */
internal fun State.hasSeveralAccounts(): Boolean = accounts.count { it is MailDisplayAccount } > 1

internal fun State.isUnifiedSelected(): Boolean =
    accounts.any { it is UnifiedDisplayAccount && it.id == selectedAccountId }

internal fun openUnifiedInbox() {
    MailCategoryHub.select(null)
    LookNav.page = LookPage.Home
    MailCategoryHub.openUnifiedInbox?.invoke()
}

internal fun DisplayFolder.shownCount(isInbox: Boolean): Int = if (isInbox) unreadMessageCount else 0

@Suppress("LongParameterList")
@Composable
private fun CasiersMenu(
    state: State,
    onEvent: (Event) -> Unit,
    colors: LookColors,
    main: List<FolderEntry>,
    others: List<FolderEntry>,
    tools: List<MenuEntry>,
    openFolder: (FolderEntry) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp)) {
        LookText(
            text = "Menu",
            color = colors.ink,
            modifier = Modifier.weight(1f).padding(top = 6.dp),
            size = 34,
            weight = FontWeight.ExtraBold,
            lineHeight = TIGHT,
        )
        LookIconButton(LookIcons.Close, "Fermer le menu", colors.ink, 28.dp) { LookNav.closeMenu?.invoke() }
    }
    Accounts(state, onEvent, colors.ink, colors.soft, colors.hair, colors.ink, 20)
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)) { LookNav.aiTile?.invoke() }
    val inboxPair = colors.category("PARCELS")
    Column(
        modifier = Modifier.fillMaxWidth().background(colors.rule).padding(vertical = rule),
        verticalArrangement = Arrangement.spacedBy(rule),
    ) {
        if (state.hasSeveralAccounts()) {
            val pair = colors.category("PEOPLE")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pair.background)
                    .clickable(onClick = ::openUnifiedInbox)
                    .heightIn(min = 72.dp)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Rows, pair.content, 26.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    LookText(UNIFIED_INBOX, pair.content, size = 18, weight = FontWeight.Bold, maxLines = 1)
                    LookText(UNIFIED_INBOX_DETAIL, pair.content, size = 15, maxLines = 1)
                }
                if (state.isUnifiedSelected()) LookIcon(LookIcons.Check, pair.content, 24.dp, "Affichée")
            }
        }
        main.chunked(FOLDERS_IN_A_ROW).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(rule)) {
                line.forEach { entry ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (entry.isInbox) inboxPair.background else colors.fill)
                            .clickable { openFolder(entry) }
                            .height(100.dp)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val content = if (entry.isInbox) inboxPair.content else colors.ink
                        Row {
                            LookIcon(entry.icon, content, 26.dp)
                            Spacer(Modifier.weight(1f))
                            val count = entry.folder.shownCount(entry.isInbox)
                            if (count > 0) LookText(count.toString(), content, size = 20, weight = FontWeight.Bold)
                        }
                        LookText(entry.label, content, size = 15, weight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                repeat(FOLDERS_IN_A_ROW - line.size) {
                    Box(Modifier.weight(1f).height(100.dp).background(colors.fill))
                }
            }
        }
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                pair.forEach { tool ->
                    CasiersLine(tool.label, tool.icon, tool.count, colors, Modifier.weight(1f), tool.onClick)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (others.isNotEmpty()) {
            LookText("Autres dossiers", colors.soft, Modifier.padding(top = 20.dp, bottom = 4.dp), 15)
            others.forEach { CasiersLine(it.label, null, it.folder.unreadMessageCount, colors) { openFolder(it) } }
        }
    }
}

private const val FOLDERS_IN_A_ROW = 3

@Composable
private fun CasiersLine(
    label: String,
    icon: ImageVector?,
    count: Int,
    colors: LookColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                LookIcon(icon, colors.ink)
                Spacer(Modifier.width(12.dp))
            }
            LookText(label, colors.ink, Modifier.weight(1f), 17, FontWeight.SemiBold, maxLines = 2)
            if (count > 0) LookText(count.toString(), colors.ink, size = 18, weight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hair))
    }
}

@Suppress("LongParameterList")
@Composable
private fun UnParUnMenu(
    state: State,
    onEvent: (Event) -> Unit,
    colors: LookColors,
    main: List<FolderEntry>,
    others: List<FolderEntry>,
    tools: List<MenuEntry>,
    openFolder: (FolderEntry) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(end = 12.dp, top = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Accounts(state, onEvent, colors.onNight, colors.onNight, colors.nightLine, colors.accent, 24)
        }
        LookIconButton(LookIcons.Close, "Fermer le menu", colors.onNight, 28.dp) { LookNav.closeMenu?.invoke() }
    }
    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 28.dp)) {
        Box(Modifier.padding(top = 4.dp, bottom = 16.dp)) { LookNav.aiTile?.invoke() }
        if (state.hasSeveralAccounts()) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = ::openUnifiedInbox).heightIn(min = 54.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookText(UNIFIED_INBOX, colors.accent, Modifier.weight(1f), 32, FontWeight.Bold, TIGHT, 1)
                if (state.isUnifiedSelected()) LookIcon(LookIcons.Check, colors.accent, 26.dp, "Affichée")
            }
        }
        main.forEach { entry ->
            val color = if (entry.isInbox) colors.accent else colors.onNight
            Row(
                modifier = Modifier.fillMaxWidth().clickable { openFolder(entry) }.heightIn(min = 54.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookText(entry.label, color, Modifier.weight(1f), 32, FontWeight.Bold, TIGHT, 1)
                val count = entry.folder.shownCount(entry.isInbox)
                if (count > 0) LookText(count.toString(), color, size = 32, weight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.nightLine))
        Spacer(Modifier.height(12.dp))
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                pair.forEach { tool ->
                    Row(
                        modifier = Modifier.weight(1f).clickable(onClick = tool.onClick).heightIn(min = 50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LookIcon(tool.icon, colors.onNight, 22.dp)
                        Spacer(Modifier.width(12.dp))
                        LookText(
                            if (tool.count > 0) "${tool.label} ${tool.count}" else tool.label,
                            colors.onNight,
                            size = 17,
                            weight = FontWeight.Medium,
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (others.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.nightLine))
            LookText(
                "Autres dossiers",
                colors.onNight,
                Modifier.padding(top = 16.dp, bottom = 4.dp),
                15,
                FontWeight.Bold,
            )
            others.forEach { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { openFolder(entry) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LookText(entry.label, colors.onNight, Modifier.weight(1f), 17)
                    val count = entry.folder.unreadMessageCount
                    if (count > 0) LookText(count.toString(), colors.onNight, size = 17, weight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun DisplayAccount.address(): String? = (this as? MailDisplayAccount)?.email

/** The account in use; a touch shows the others. */
@Suppress("LongParameterList")
@Composable
internal fun Accounts(
    state: State,
    onEvent: (Event) -> Unit,
    ink: Color,
    quiet: Color,
    line: Color,
    selectedColor: Color,
    side: Int,
) {
    var isOpen by remember { mutableStateOf(false) }
    val selected = state.accounts.firstOrNull { it.id == state.selectedAccountId }
    val label = selected?.address() ?: selected?.let { getDisplayAccountName(it) } ?: "Mes comptes"
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isOpen = !isOpen }
                .heightIn(min = 48.dp)
                .padding(horizontal = side.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookText(label, quiet, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            LookIcon(LookIcons.Down, quiet, 18.dp, "Changer de compte")
        }
        if (state.accounts.any { it.hasError }) {
            LookText(
                "Un compte a un problème de connexion : ouvre les Réglages.",
                ink,
                Modifier.padding(horizontal = side.dp, vertical = 6.dp),
                weight = FontWeight.Bold,
            )
        }
        if (isOpen) {
            Column(Modifier.padding(horizontal = side.dp, vertical = 6.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                state.accounts.forEach { account ->
                    val isSelected = account.id == state.selectedAccountId
                    val color = if (isSelected) selectedColor else ink
                    AccountLine(
                        text = when (account) {
                            is UnifiedDisplayAccount -> "Tous les comptes"
                            else -> account.address() ?: getDisplayAccountName(account)
                        },
                        color = color,
                        isSelected = isSelected,
                    ) {
                        isOpen = false
                        LookNav.page = LookPage.Home
                        onEvent(Event.OnAccountClick(account))
                    }
                }
                AccountLine("Ajouter un compte", ink, false) { onEvent(Event.OnAddAccountClick) }
                AccountLine("Relever tous les comptes", ink, false) { onEvent(Event.OnSyncAllAccounts) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            }
        }
    }
}

@Composable
private fun AccountLine(text: String, color: Color, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookText(
            text,
            color,
            Modifier.weight(1f),
            weight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
        if (isSelected) LookIcon(LookIcons.Check, color, 22.dp, "Compte choisi")
    }
}
