package net.thunderbird.feature.navigation.drawer.dropdown.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.atom.icon.Icon
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.feature.mail.folder.FolderRole
import net.thunderbird.feature.mail.folder.FolderType
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.DisplayFolder
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.DisplayTreeFolder
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.MailDisplayFolder
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.UnifiedDisplayFolder
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import net.thunderbird.components.ui.bolt.atom.DividerHorizontal
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.DisplayAccount
import net.thunderbird.feature.navigation.drawer.dropdown.domain.entity.UnifiedDisplayAccount
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.Event
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.State
import net.thunderbird.feature.navigation.drawer.dropdown.ui.account.AccountList
import net.thunderbird.feature.navigation.drawer.dropdown.ui.common.DRAWER_WIDTH
import net.thunderbird.feature.navigation.drawer.dropdown.ui.common.getAdditionalWidth
import net.thunderbird.feature.navigation.drawer.dropdown.ui.folder.FolderList
import net.thunderbird.feature.navigation.drawer.dropdown.ui.setting.AccountSettingList

private const val ANIMATION_DURATION_MS = 300

@Composable
private fun areSystemAnimationsEnabled(): Boolean {
    return Settings.Global.getFloat(
        LocalContext.current.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) != 0f
}

private fun accountSelectorTransitionSpec(
    areAnimationsEnabled: Boolean,
): AnimatedContentTransitionScope<Boolean>.() -> ContentTransform = {
    if (areAnimationsEnabled) {
        val animationSpec = tween<IntOffset>(durationMillis = ANIMATION_DURATION_MS, easing = FastOutSlowInEasing)
        if (targetState) {
            slideInVertically(animationSpec = animationSpec) { -it } togetherWith
                slideOutVertically(animationSpec = animationSpec) { it }
        } else {
            slideInVertically(animationSpec = animationSpec) { it } togetherWith
                slideOutVertically(animationSpec = animationSpec) { -it }
        }
    } else {
        slideInVertically(animationSpec = snap()) { 0 } togetherWith
            slideOutVertically(animationSpec = snap()) { 0 }
    }
}

@Composable
internal fun DrawerContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Mon Courrier : les thèmes Casiers et Un par un ont leur propre menu.
    val lookColors = currentLookColors()
    if (lookColors != null) {
        LookMenu(state, onEvent, lookColors, modifier)
        return
    }

    val additionalWidth = getAdditionalWidth()
    val areAnimationsEnabled = areSystemAnimationsEnabled()

    Surface(
        modifier = modifier
            .width(DRAWER_WIDTH + additionalWidth)
            .fillMaxHeight()
            .testTag("DrawerContent"),
        color = BoltTheme.colors.surfaceContainerLow,
    ) {
        val selectedAccount = state.accounts.firstOrNull { it.id == state.selectedAccountId }

        Row(
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Rail(
                state = state,
                selectedAccount = selectedAccount,
                onEvent = onEvent,
            )
            AnimatedContent(
                targetState = state.showAccountSelection,
                label = "AccountSelectorVisibility",
                transitionSpec = accountSelectorTransitionSpec(areAnimationsEnabled),
                modifier = Modifier.weight(1f),
            ) { targetState ->
                if (targetState) {
                    AccountContent(
                        state = state,
                        onEvent = onEvent,
                        selectedAccount = selectedAccount,
                    )
                } else {
                    FolderContent(
                        state = state,
                        onEvent = onEvent,
                    )
                }
            }
        }
    }
}

internal fun allFolders(tree: DisplayTreeFolder): List<DisplayFolder> =
    tree.children.flatMap { listOfNotNull(it.displayFolder) + allFolders(it) }

internal fun List<DisplayFolder>.findByType(type: FolderType, role: FolderRole): DisplayFolder? =
    firstOrNull { it is MailDisplayFolder && it.folder.type == type }
        ?: firstOrNull { it is UnifiedDisplayFolder && it.role == role }

@Composable
private fun Rail(
    state: State,
    selectedAccount: DisplayAccount?,
    onEvent: (Event) -> Unit,
) {
    val folders = allFolders(state.rootFolder)
    val shortcuts = listOf(
        Triple(Icons.Outlined.Inbox, "Boîte de réception", folders.findByType(FolderType.INBOX, FolderRole.INBOX)),
        Triple(Icons.Outlined.Send, "Envoyés", folders.findByType(FolderType.SENT, FolderRole.SENT)),
        Triple(Icons.Outlined.Archive, "Archive", folders.findByType(FolderType.ARCHIVE, FolderRole.ARCHIVE)),
        Triple(Icons.Outlined.Delete, "Corbeille", folders.findByType(FolderType.TRASH, FolderRole.TRASH)),
    )
    val isUnified = selectedAccount is UnifiedDisplayAccount

    Column(
        modifier = Modifier
            .width(64.dp)
            .fillMaxHeight()
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        selectedAccount?.let {
            net.thunderbird.feature.navigation.drawer.dropdown.ui.account.AccountAvatar(
                account = it,
                onClick = { onEvent(Event.OnAccountSelectorClick) },
                selected = state.showAccountSelection,
            )
        }
        Spacer(Modifier.height(8.dp))
        shortcuts.forEach { (icon, label, folder) ->
            val isCurrent = folder != null && folder.folderId == state.selectedFolder?.folderId
            RailButton(icon, label, isCurrent) {
                if (folder != null) {
                    MailCategoryHub.select(null)
                    onEvent(Event.OnFolderClick(folder))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        RailButton(Icons.Outlined.Sync, "Synchroniser", false) {
            onEvent(if (isUnified) Event.OnSyncAllAccounts else Event.OnSyncAccount)
        }
        RailButton(Icons.Outlined.Settings, "Réglages", false) { onEvent(Event.OnSettingsClick) }
    }
}

@Composable
private fun RailButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) BoltTheme.colors.primary else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountContent(
    state: State,
    onEvent: (Event) -> Unit,
    selectedAccount: DisplayAccount?,
) {
    Surface(
        color = BoltTheme.colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            AccountList(
                accounts = state.accounts,
                selectedAccount = selectedAccount,
                onAccountClick = { onEvent(Event.OnAccountClick(it)) },
                showStarredCount = state.config.showStarredCount,
                modifier = Modifier.weight(1f),
            )
            DividerHorizontal()
            AccountSettingList(
                onAddAccountClick = { onEvent(Event.OnAddAccountClick) },
                onSyncAllAccountsClick = { onEvent(Event.OnSyncAllAccounts) },
                onSettingsClick = { onEvent(Event.OnSettingsClick) },
                isLoading = state.isLoading,
            )
        }
    }
}

private val categoryTints = mapOf(
    "PARCELS" to (Color(0xFF9FE1CB) to Color(0xFF04342C)),
    "BANK" to (Color(0xFFFAC775) to Color(0xFF412402)),
    "SOCIAL" to (Color(0xFFCECBF6) to Color(0xFF26215C)),
    "PROMO" to (Color(0xFFF5C4B3) to Color(0xFF4A1B0C)),
    "PEOPLE" to (Color(0xFFB5D4F4) to Color(0xFF042C53)),
)

// Mode sombre : fond foncé et texte clair de la même teinte, pour ne pas éblouir.
private val categoryTintsDark = mapOf(
    "PARCELS" to (Color(0xFF0E4A3F) to Color(0xFF9FE1CB)),
    "BANK" to (Color(0xFF553807) to Color(0xFFFAC775)),
    "SOCIAL" to (Color(0xFF34306B) to Color(0xFFCECBF6)),
    "PROMO" to (Color(0xFF5A2A1A) to Color(0xFFF5C4B3)),
    "PEOPLE" to (Color(0xFF0F3A62) to Color(0xFFB5D4F4)),
)

@Composable
private fun CategoryTile(
    label: String,
    count: Int,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) BoltTheme.colors.primary else background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        TextLabelLarge(
            text = label,
            color = if (selected) BoltTheme.colors.onPrimary else foreground,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        TextTitleMedium(
            text = count.toString(),
            color = if (selected) BoltTheme.colors.onPrimary else foreground,
        )
    }
}

@Composable
private fun CategoryTiles(inbox: DisplayFolder?, onEvent: (Event) -> Unit) {
    val counts = MailCategoryHub.counts
    val selected = MailCategoryHub.selected
    val pick: (String?) -> Unit = { key ->
        MailCategoryHub.select(key)
        inbox?.let { onEvent(Event.OnFolderClick(it)) }
    }
    val dark = BoltTheme.colors.surface.luminance() < 0.5f
    val tints = if (dark) categoryTintsDark else categoryTints
    val unreadTint = if (dark) Color(0xFF2A3633) to Color(0xFFE1E8E5) else Color(0xFFE1E8E5) to Color(0xFF13201C)
    val tiles = buildList {
        add(Triple(null as String?, "Tout" to MailCategoryHub.unread, unreadTint))
        MailCategoryHub.entries.filter { (counts[it.key] ?: 0) > 0 }.forEach {
            val tint = tints.getValue(it.key)
            add(Triple(it.key as String?, it.label to (counts[it.key] ?: 0), tint))
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(IntrinsicSize.Min),
            ) {
                rowTiles.forEach { (key, labelCount, tint) ->
                    CategoryTile(
                        label = if (key == null) "Non lus" else labelCount.first,
                        count = labelCount.second,
                        background = tint.first,
                        foreground = tint.second,
                        selected = selected == key && key != null,
                        modifier = Modifier.weight(1f),
                        onClick = { pick(key) },
                    )
                }
                if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FolderContent(
    state: State,
    onEvent: (Event) -> Unit,
) {
    val inbox = allFolders(state.rootFolder).findByType(FolderType.INBOX, FolderRole.INBOX)

    Surface(
        color = BoltTheme.colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            TextTitleMedium(
                text = "Ma boîte",
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            )
            CategoryTiles(inbox = inbox, onEvent = onEvent)
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BoltTheme.colors.primary)
                    .clickable { MailCategoryHub.openCleanup?.invoke() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                TextLabelLarge(text = "Faire le ménage dans ma boîte", color = BoltTheme.colors.onPrimary)
            }
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple("search", "🔎", "Chercher"),
                    Triple("attachments", "📎", "Fichiers"),
                    Triple("todo", "✅", "À faire"),
                    Triple("tools", "🧰", "Outils"),
                ).forEach { (key, emoji, label) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(BoltTheme.colors.surfaceContainerHighest)
                            .clickable { MailCategoryHub.openTool?.invoke(key) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TextLabelLarge(text = emoji)
                        TextLabelLarge(text = label, color = BoltTheme.colors.onSurface)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BoltTheme.colors.surfaceContainerHighest)
                    .clickable { MailCategoryHub.openTool?.invoke("register") }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextLabelLarge(text = "📜")
                TextLabelLarge(text = "Registre", color = BoltTheme.colors.onSurface)
            }
            TextLabelLarge(
                text = "Dossiers",
                color = BoltTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
            FolderList(
                isExpandedInitial = state.config.expandAllFolder,
                rootFolder = state.rootFolder,
                selectedFolder = state.selectedFolder,
                onFolderClick = { folder ->
                    MailCategoryHub.select(null)
                    onEvent(Event.OnFolderClick(folder))
                },
                showStarredCount = state.config.showStarredCount,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
