package com.fsck.k9.ui.messagelist

import android.os.Bundle
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** The mails that the list showed last, so the clean-up screen can analyse them. */
object InboxSnapshot {
    var items: List<MessageListItem> = emptyList()
}

private const val DAY_MS = 24L * 60 * 60 * 1000

private val webmail = setOf(
    "gmail.com", "googlemail.com", "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr",
    "yahoo.com", "yahoo.fr", "laposte.net", "orange.fr", "wanadoo.fr", "free.fr", "sfr.fr", "neuf.fr",
    "icloud.com", "me.com", "proton.me", "protonmail.com", "gmx.com", "gmx.fr", "bbox.fr",
)

private val tints = mapOf(
    MailCategory.PARCELS to (Color(0xFF9FE1CB) to Color(0xFF085041)),
    MailCategory.BANK to (Color(0xFFFAC775) to Color(0xFF854F0B)),
    MailCategory.SOCIAL to (Color(0xFFCECBF6) to Color(0xFF534AB7)),
    MailCategory.PROMO to (Color(0xFFF5C4B3) to Color(0xFF993C1D)),
    MailCategory.PEOPLE to (Color(0xFFB5D4F4) to Color(0xFF185FA5)),
)

private data class Sender(
    val key: String,
    val label: String,
    val category: MailCategory,
    val mails: List<MessageListItem>,
) {
    val unread: Int get() = mails.count { !it.isRead }
    val oldest: Long get() = mails.minOf { it.messageDate }
}

private data class Suggestion(
    val title: String,
    val detail: String,
    val mails: List<MessageListItem>,
    val canDelete: Boolean,
)

class CleanupActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val messagingController: MessagingController by inject()
    private val mails = mutableStateOf(InboxSnapshot.items)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Ménage de ma boîte"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                CleanupScreen(
                    all = mails.value,
                    onArchive = { list, what -> confirm("Archiver", list, what) { archive(list) } },
                    onDelete = { list, what -> confirm("Supprimer", list, what) { delete(list) } },
                )
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun confirm(verb: String, list: List<MessageListItem>, what: String, action: () -> Unit) {
        val warning = if (verb == "Supprimer") "\nLes mails iront dans la corbeille." else "\nIls resteront dans tes archives."
        MaterialAlertDialogBuilder(this)
            .setTitle("$verb ${list.size} mail${if (list.size > 1) "s" else ""} ?")
            .setMessage(what + warning)
            .setNegativeButton("Annuler", null)
            .setPositiveButton(verb) { _, _ -> action() }
            .show()
    }

    private fun archive(list: List<MessageListItem>) {
        messagingController.archiveMessages(list.map { it.messageReference })
        remove(list)
    }

    private fun delete(list: List<MessageListItem>) {
        messagingController.deleteMessages(list.map { it.messageReference })
        remove(list)
    }

    private fun remove(list: List<MessageListItem>) {
        val gone = list.map { it.uniqueId }.toSet()
        mails.value = mails.value.filter { it.uniqueId !in gone }
        InboxSnapshot.items = mails.value
    }
}

@Composable
private fun CleanupScreen(
    all: List<MessageListItem>,
    onArchive: (List<MessageListItem>, String) -> Unit,
    onDelete: (List<MessageListItem>, String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val rules = remember(all) { MailRulesStore(context).rules() }
    val senders = remember(all) { buildSenders(all, rules) }
    var filter by remember { mutableStateOf<MailCategory?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        if (all.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                TextBodyMedium(
                    text = "Aucun mail à analyser. Ouvre ta boîte de réception, laisse la liste se charger, puis reviens ici.",
                )
            }
            return@Surface
        }

        val now = System.currentTimeMillis()
        val shown = senders.filter { filter == null || it.category == filter }
        val maxCount = shown.maxOfOrNull { it.mails.size } ?: 1
        val suggestions = remember(all) { buildSuggestions(senders, now) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Totals(all, now) }
            item { CategoryBar(senders, filter) { filter = if (filter == it) null else it } }
            if (suggestions.isNotEmpty()) {
                item { TextTitleMedium(text = "Propositions") }
                items(suggestions, key = { it.title }) { s ->
                    SuggestionCard(s, onArchive, onDelete)
                }
            }
            item {
                TextTitleMedium(
                    text = if (filter == null) "Qui t'écrit le plus" else "Expéditeurs : ${filter!!.label}",
                )
            }
            items(shown.take(40), key = { it.key }) { sender ->
                SenderRow(
                    sender = sender,
                    maxCount = maxCount,
                    expanded = open == sender.key,
                    onToggle = { open = if (open == sender.key) null else sender.key },
                    onArchive = onArchive,
                    onDelete = onDelete,
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private fun senderKey(item: MessageListItem): Pair<String, String> {
    val address = item.displayAddress?.address.orEmpty().lowercase()
    val domain = address.substringAfter('@', "")
    return if (domain.isBlank() || domain in webmail) {
        address.ifBlank { item.displayName.toString() } to item.displayName.toString().ifBlank { address }
    } else {
        domain to domain
    }
}

private fun buildSenders(all: List<MessageListItem>, rules: List<MailRule>): List<Sender> =
    all.groupBy { senderKey(it).first }.map { (key, mails) ->
        val category = mails.groupingBy { MailSorter.classify(it, rules) }.eachCount().maxByOrNull { it.value }!!.key
        Sender(key, senderKey(mails.first()).second, category, mails.sortedByDescending { it.messageDate })
    }.sortedByDescending { it.mails.size }

private fun buildSuggestions(senders: List<Sender>, now: Long): List<Suggestion> {
    val everything = senders.flatMap { s -> s.mails.map { s.category to it } }
    fun pick(category: MailCategory?, readOnly: Boolean, days: Int) = everything.filter { (c, m) ->
        (category == null || c == category) && (!readOnly || m.isRead) && (readOnly || !m.isRead) &&
            now - m.messageDate > days * DAY_MS
    }.map { it.second }

    return listOfNotNull(
        pick(MailCategory.PROMO, true, 30).takeIf { it.isNotEmpty() }?.let {
            Suggestion("Promos déjà lues", "Lues, vieilles de plus de 30 jours", it, true)
        },
        pick(MailCategory.SOCIAL, true, 14).takeIf { it.isNotEmpty() }?.let {
            Suggestion("Réseaux sociaux déjà lus", "Lus, vieux de plus de 14 jours", it, true)
        },
        pick(MailCategory.PARCELS, true, 30).takeIf { it.isNotEmpty() }?.let {
            Suggestion("Colis déjà suivis", "Lus, vieux de plus de 30 jours", it, false)
        },
        pick(null, false, 180).takeIf { it.isNotEmpty() }?.let {
            Suggestion("Jamais ouverts depuis 6 mois", "Non lus, tous types confondus", it, true)
        },
    )
}

@Composable
private fun Totals(all: List<MessageListItem>, now: Long) {
    val old = all.count { now - it.messageDate > 90 * DAY_MS }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat("Mails", all.size, Modifier.weight(1f))
        Stat("Non lus", all.count { !it.isRead }, Modifier.weight(1f))
        Stat("+ de 3 mois", old, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(12.dp),
    ) {
        TextBodySmall(text = label, color = BoltTheme.colors.onSurfaceVariant)
        TextTitleMedium(text = value.toString())
    }
}

@Composable
private fun CategoryBar(senders: List<Sender>, selected: MailCategory?, onPick: (MailCategory) -> Unit) {
    val perCategory = MailCategory.entries.associateWith { c -> senders.filter { it.category == c }.sumOf { it.mails.size } }
    val total = perCategory.values.sum().coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(10.dp)),
        ) {
            MailCategory.entries.filter { (perCategory[it] ?: 0) > 0 }.forEach { c ->
                Box(
                    modifier = Modifier
                        .weight((perCategory.getValue(c)).toFloat())
                        .height(28.dp)
                        .background(tints.getValue(c).first.copy(alpha = if (selected == null || selected == c) 1f else 0.35f))
                        .clickable { onPick(c) },
                )
            }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MailCategory.entries.filter { (perCategory[it] ?: 0) > 0 }.forEach { c ->
                val count = perCategory.getValue(c)
                val on = selected == c
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (on) tints.getValue(c).second else tints.getValue(c).first)
                        .clickable { onPick(c) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    TextLabelLarge(
                        text = "${c.label} $count · ${count * 100 / total} %",
                        color = if (on) Color.White else Color(0xFF13201C),
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    s: Suggestion,
    onArchive: (List<MessageListItem>, String) -> Unit,
    onDelete: (List<MessageListItem>, String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextBodyMedium(text = "${s.title} : ${s.mails.size}")
        TextBodySmall(text = s.detail, color = BoltTheme.colors.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Archiver", true) { onArchive(s.mails, s.title) }
            if (s.canDelete) ActionButton("Supprimer", false) { onDelete(s.mails, s.title) }
        }
    }
}

@Composable
private fun SenderRow(
    sender: Sender,
    maxCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onArchive: (List<MessageListItem>, String) -> Unit,
    onDelete: (List<MessageListItem>, String) -> Unit,
) {
    val (light, dark) = tints.getValue(sender.category)
    val read = sender.mails.size - sender.unread
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextBodyMedium(
                text = sender.label,
                modifier = Modifier.width(112.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.weight(1f).height(20.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(sender.mails.size.toFloat() / maxCount)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp)),
                ) {
                    if (sender.unread > 0) {
                        Box(Modifier.weight(sender.unread.toFloat()).height(20.dp).background(dark))
                    }
                    if (read > 0) {
                        Box(Modifier.weight(read.toFloat()).height(20.dp).background(light))
                    }
                }
            }
            TextLabelLarge(text = sender.mails.size.toString(), modifier = Modifier.width(36.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        if (expanded) {
            val date = DateFormat.getMediumDateFormat(androidx.compose.ui.platform.LocalContext.current).format(sender.oldest)
            TextBodySmall(
                text = "${sender.category.label} · ${sender.mails.size} mails, dont ${sender.unread} non lus · le plus ancien : $date",
                color = BoltTheme.colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionButton("Archiver tout", true) { onArchive(sender.mails, sender.label) }
                if (read > 0 && sender.unread > 0) {
                    ActionButton("Archiver les lus", false) { onArchive(sender.mails.filter { it.isRead }, sender.label + " (lus)") }
                }
                ActionButton("Supprimer tout", false) { onDelete(sender.mails, sender.label) }
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) BoltTheme.colors.primary else BoltTheme.colors.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        TextLabelLarge(text = text, color = if (filled) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurface)
    }
}
