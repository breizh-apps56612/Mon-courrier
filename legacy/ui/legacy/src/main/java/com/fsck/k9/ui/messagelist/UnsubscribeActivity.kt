package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** « Désabonnements »: the lists the person never reads, to leave with one touch. */
class UnsubscribeActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    // null = recherche en cours.
    private var lists: List<NeverReadList>? by mutableStateOf(null)
    private var decisions: List<UnsubscribeProposals.Decision> by mutableStateOf(emptyList())
    private var busy: Set<String> by mutableStateOf(emptySet())

    // Pages de désabonnement ouvertes : seule la personne sait si elle est allée au bout.
    private var opened: Set<String> by mutableStateOf(emptySet())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Désabonnements"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { UnsubscribeScreen() }
        }
        load()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun load() {
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { UnsubscribeProposals.find(applicationContext) }
            lists = found
            decisions = UnsubscribeProposals.decisions(this@UnsubscribeActivity)
        }
    }

    private fun remove(list: NeverReadList) {
        lists = lists?.filter { it.address != list.address }
        decisions = UnsubscribeProposals.decisions(this)
    }

    private fun askLeave(list: NeverReadList) {
        val what = when (val way = list.way) {
            is UnsubscribeWay.OneClick -> "Une demande de désabonnement part tout de suite à ${way.page.host}."
            is UnsubscribeWay.Mail -> "Un mail de désabonnement part tout de suite de ton adresse à ${way.to}."
            is UnsubscribeWay.Page -> "Cette liste demande de finir sur son site : la page ${way.page.host} va s'ouvrir."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Se désabonner de ${list.name} ?")
            .setMessage(
                "$what\n\nSi tu ne connais pas du tout cet expéditeur, ne te désabonne pas : " +
                    "répondre à un inconnu lui confirme que ton adresse existe. Mets plutôt ses mails à supprimer.",
            )
            .setPositiveButton("Se désabonner") { _, _ -> leave(listOf(list)) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun askLeaveAll(all: List<NeverReadList>) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Se désabonner de ${all.size} listes ?")
            .setMessage(
                all.joinToString("\n") { "• ${it.name} (${it.address})" } +
                    "\n\nUne demande part tout de suite à chacune. Garde d'abord celles que tu veux continuer à recevoir.",
            )
            .setPositiveButton("Se désabonner") { _, _ -> leave(all) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun leave(chosen: List<NeverReadList>) {
        val single = chosen.singleOrNull()
        val page = (single?.way as? UnsubscribeWay.Page)?.page
        if (single != null && page != null) {
            openPage(single, page)
            return
        }
        busy = busy + chosen.map { it.address }
        lifecycleScope.launch {
            val left = mutableListOf<NeverReadList>()
            val failed = mutableListOf<NeverReadList>()
            chosen.forEach { list ->
                val done = withContext(Dispatchers.IO) { UnsubscribeProposals.leave(list) }
                busy = busy - list.address
                if (done) {
                    UnsubscribeProposals.markLeft(this@UnsubscribeActivity, list)
                    remove(list)
                    left += list
                } else {
                    failed += list
                }
            }
            if (!isFinishing) report(left, failed)
        }
    }

    private fun report(left: List<NeverReadList>, failed: List<NeverReadList>) {
        val mails = left.flatMap { it.mails }
        val text = buildList {
            if (left.isNotEmpty()) {
                add("Demande envoyée : ${left.joinToString(", ") { it.name }}. Les mails peuvent encore arriver quelques jours.")
            }
            if (failed.isNotEmpty()) {
                add("Ça n'a pas marché pour ${failed.joinToString(", ") { it.name }}. Vérifie ta connexion et réessaie.")
            }
            if (mails.isNotEmpty()) add("Veux-tu aussi mettre les ${mails.size} mails déjà reçus dans « À supprimer » ?")
        }.joinToString("\n\n")
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (left.isEmpty()) "Désabonnement impossible" else "C'est demandé")
            .setMessage(text)
        if (mails.isNotEmpty()) {
            dialog.setPositiveButton("Mettre à supprimer") { _, _ -> trash(left) }
                .setNegativeButton("Non, les garder", null)
        } else {
            dialog.setPositiveButton("OK", null)
            val list = failed.singleOrNull()
            val page = (list?.way as? UnsubscribeWay.OneClick)?.page
            if (list != null && page != null) dialog.setNeutralButton("Ouvrir la page") { _, _ -> openPage(list, page) }
        }
        dialog.show()
    }

    private fun openPage(list: NeverReadList, page: Uri) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, page)) }
            .onSuccess { opened = opened + list.address }
            .onFailure { Toast.makeText(this, "Aucun navigateur pour ouvrir la page.", Toast.LENGTH_LONG).show() }
    }

    private fun pageDone(list: NeverReadList) {
        UnsubscribeProposals.markLeft(this, list)
        remove(list)
        report(listOf(list), emptyList())
    }

    private fun trash(from: List<NeverReadList>) {
        DeferredTrash.init(this)
        val mails = from.flatMap { it.mails }
        val keys = DeferredTrash.add(mails)
        val who = from.joinToString(", ") { it.name }
        ActionJournal.add(this, ActionJournal.Kind.DELETE, "$who : ${mails.size} mails mis à supprimer", refs = keys)
        from.forEach {
            UnsubscribeProposals.dropFromHome(it.address)
            remove(it)
        }
        Toast.makeText(this, "Mis dans « À supprimer », restaurables.", Toast.LENGTH_LONG).show()
    }

    @Composable
    private fun UnsubscribeScreen() {
        Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
            val shown = lists
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "titre") { Header(shown) }
                items(shown.orEmpty(), key = { it.address }) { ListCard(it) }
                if (decisions.isNotEmpty()) {
                    item(key = "decisions") { ToolHeading("Déjà décidé") }
                    items(decisions, key = { "#${it.address}" }) { DecisionCard(it) }
                }
            }
        }
    }

    @Composable
    private fun Header(shown: List<NeverReadList>?) {
        val direct = shown.orEmpty().filter { it.way !is UnsubscribeWay.Page && it.stillWritingSince == null }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextTitleMedium(
                text = when {
                    shown == null -> "Je cherche les listes que tu ne lis pas…"
                    shown.isEmpty() -> "Aucune liste à quitter"
                    else -> UnsubscribeProposals.title(shown.size)
                },
            )
            TextBodySmall(
                text = "Je propose les expéditeurs dont tu laisses au moins 8 mails sur 10 fermés et qui ont un " +
                    "désabonnement officiel. Jamais ta banque, tes factures ni tes colis. Rien ne part sans ton accord.",
                color = BoltTheme.colors.onSurfaceVariant,
            )
            if (direct.size > 1 && busy.isEmpty()) {
                ToolPill("Me désabonner des ${direct.size} en une fois", filled = true) { askLeaveAll(direct) }
            }
        }
    }

    @Composable
    private fun ListCard(list: NeverReadList) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(lookShape(16.dp))
                .background(BoltTheme.colors.surfaceContainerHigh)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextTitleMedium(text = list.name)
            TextBodySmall(text = list.address, color = BoltTheme.colors.onSurfaceVariant)
            TextBodyMedium(text = "${list.mails.size} mails, ${list.unread} jamais ouverts")
            list.stillWritingSince?.let {
                TextBodyMedium(text = "Tu t'es désabonné le ${day(it)}, mais il t'écrit encore.")
            }
            when {
                list.address in busy -> TextBodyMedium(text = "Demande en cours…")
                list.address in opened -> {
                    TextBodyMedium(text = "Page ouverte. As-tu confirmé sur le site ?")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ToolPill("C'est fait", filled = true) { pageDone(list) }
                        ToolPill("Pas encore") { opened = opened - list.address }
                    }
                }
                else -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToolPill("Se désabonner", filled = true) { askLeave(list) }
                    ToolPill("Garder") {
                        UnsubscribeProposals.keep(this@UnsubscribeActivity, list)
                        remove(list)
                    }
                    ToolPill("Mettre ses mails à supprimer") { trash(listOf(list)) }
                }
            }
        }
    }

    @Composable
    private fun DecisionCard(decision: UnsubscribeProposals.Decision) {
        val state = if (decision.isKept) "Tu la gardes" else "Désabonnement demandé le ${day(decision.at)}"
        ToolCard(decision.name.ifBlank { decision.address }, "$state. Touche pour changer d'avis.") {
            MaterialAlertDialogBuilder(this)
                .setTitle(decision.name.ifBlank { decision.address })
                .setMessage(
                    if (decision.isKept) {
                        "Je pourrai de nouveau te proposer de t'en désabonner."
                    } else {
                        "Je l'enlève de cette liste. Pour recevoir à nouveau ses mails, il faut te réinscrire chez lui."
                    },
                )
                .setPositiveButton("D'accord") { _, _ ->
                    UnsubscribeProposals.forget(this, decision.address)
                    load()
                }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }

    private fun day(at: Long) = SimpleDateFormat("d MMMM", Locale.FRENCH).format(Date(at))

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, UnsubscribeActivity::class.java))
    }
}

/** Looks for the proposals once the home screen is calm, away from the main thread. */
@Composable
internal fun RefreshUnsubscribeProposals(context: Context, mailCount: Int) {
    LaunchedEffect(mailCount) {
        delay(CALM_MS)
        withContext(Dispatchers.IO) { runCatching { UnsubscribeProposals.refreshHome(context) } }
    }
}

private const val CALM_MS = 3_000L
