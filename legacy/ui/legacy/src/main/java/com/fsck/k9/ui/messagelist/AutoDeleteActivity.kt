package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/**
 * « Suppression automatique »: the types of mails, each with its own agreement. The button to agree is only under the
 * list of the mails that would leave.
 */
class AutoDeleteActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    private var version by mutableIntStateOf(0)

    // null = la liste des types.
    private var opened: AutoDeleteKind? by mutableStateOf(null)
    private var days by mutableIntStateOf(AutoDeleteRules.delays.first())

    // null = recherche en cours.
    private var preview: AutoDelete.Preview? by mutableStateOf(null)
    private var accounts: Map<String, String> by mutableStateOf(emptyMap())
    private var search: Job? = null

    private val backToKinds = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = close()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Suppression automatique"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        onBackPressedDispatcher.addCallback(this, backToKinds)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
                    val kind = opened
                    if (kind == null) KindsScreen(version) else PreviewScreen(kind, version)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        version++
        // Un mail ouvert depuis la liste a pu être suivi ou déplacé.
        opened?.let(::load)
    }

    override fun onSupportNavigateUp(): Boolean {
        if (opened != null) close() else finish()
        return true
    }

    private fun open(kind: AutoDeleteKind) {
        days = AutoDelete.consent(this, kind)?.days ?: AutoDeleteRules.delays.first()
        opened = kind
        backToKinds.isEnabled = true
        load(kind)
    }

    private fun close() {
        search?.cancel()
        opened = null
        backToKinds.isEnabled = false
        version++
    }

    private fun load(kind: AutoDeleteKind) {
        search?.cancel()
        preview = null
        val wanted = days
        search = lifecycleScope.launch {
            val (known, found) = withContext(Dispatchers.IO) {
                val all = AutoDelete.accounts()
                // Avec un accord, on montre ce que l'accord couvre ; sinon tous les comptes, qui seront nommés.
                val covered = validConsent(kind)?.takeIf { it.days == wanted }?.accounts ?: all.keys
                all to AutoDelete.preview(applicationContext, mapOf(kind to (wanted to covered))).getValue(kind)
            }
            accounts = known
            preview = found
        }
    }

    private fun validConsent(kind: AutoDeleteKind) = AutoDelete.consent(this, kind)?.takeIf { it.isValid }

    private fun askAgreement(kind: AutoDeleteKind, shown: List<MessageListItem>) {
        val now = if (shown.isEmpty()) "Aucun mail n'est concerné aujourd'hui." else "Tout de suite : ${mails(shown.size)} de la liste."
        MaterialAlertDialogBuilder(this)
            .setTitle("Donner ton accord ?")
            .setMessage(
                "Tu autorises Mon Courrier à mettre dans « À supprimer », une fois par jour, les mails " +
                    "« ${kind.label} » de plus de $days jours.\n\n$now\n\n" +
                    "Compte : ${accounts.values.joinToString(", ")}.\n\n" +
                    "Rien n'est effacé pour de bon : c'est toi qui vides « À supprimer ». " +
                    "Tu peux retirer ton accord à tout moment.",
            )
            .setPositiveButton("Je suis d'accord") { _, _ ->
                val id = AutoDelete.agree(this, kind, days, accounts.keys, shown)
                Toast.makeText(
                    this,
                    if (id == 0L) "C'est noté." else "C'est noté : ${mails(shown.size)} dans « À supprimer ».",
                    Toast.LENGTH_LONG,
                ).show()
                close()
            }
            .setNegativeButton("Non", null)
            .show()
    }

    private fun withdraw(kind: AutoDeleteKind?) {
        AutoDelete.withdraw(this, kind)
        Toast.makeText(this, "Accord retiré. Je ne touche plus à rien.", Toast.LENGTH_LONG).show()
        close()
    }

    private fun undo(journalId: Long) = AutoDelete.undo(this, journalId) { ok ->
        Toast.makeText(
            this,
            if (ok) "Tout est revenu dans ta boîte, et y restera." else "Impossible de tout remettre.",
            Toast.LENGTH_LONG,
        ).show()
        version++
    }

    @Composable
    private fun KindsScreen(version: Int) {
        // version change à chaque retour sur l'écran : tout est relu.
        val consents = AutoDeleteKind.entries.associateWith { AutoDelete.consent(this, it) }.also { version.hashCode() }
        val last = AutoDelete.lastPass(this)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "titre") {
                val isOn = consents.values.any { it?.isValid == true }
                Heading(
                    if (isOn) "Active, avec ton accord" else "Désactivée",
                    "Touche un type de mails pour voir ce qui partirait. Je n'y touche que si tu donnes ton accord, " +
                        "type par type. Les mails vont dans « À supprimer », et c'est toi qui la vides.",
                )
            }
            items(AutoDeleteKind.entries, key = { it.code }) { kind ->
                val consent = consents[kind]
                val state = when {
                    consent == null -> "Pas d'accord : je n'y touche pas"
                    !consent.isValid -> "Les règles ont changé : je n'y touche plus sans un nouvel accord"
                    else -> "Accord donné le ${day(consent.at)} : plus de ${consent.days} jours"
                }
                ToolCard((if (consent?.isValid == true) "✓ " else "") + kind.label, "${kind.about}.\n$state") { open(kind) }
            }
            if (consents.values.any { it != null }) {
                item(key = "arret") { ToolPill("Tout arrêter") { withdraw(null) } }
            }
            if (last != null) {
                item(key = "passage") { LastPassCard(last) }
            }
            item(key = "jamais") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolHeading("🔒 Jamais touchés")
                    TextBodyMedium(
                        text = "Les personnes, la banque et les factures, la santé, les impôts, les colis, les mails " +
                            "suivis, avec pièce jointe ou auxquels tu as répondu, ta liste de confiance, tes archives, " +
                            "et tout mail que tu as remis dans ta boîte.",
                    )
                    TextBodySmall(
                        text = "Au-delà de ${AutoDeleteRules.MAX_PER_PASS} mails d'un coup, je ne touche à rien et je te " +
                            "demande. Un compte ajouté plus tard n'est pas concerné sans un nouvel accord.",
                        color = BoltTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }

    @Composable
    private fun LastPassCard(last: AutoDelete.LastPass) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolHeading("🕘 Dernier passage")
            val what = when {
                last.waiting > 0 -> "${mails(last.waiting)} attendent ta décision : touche leur type ci-dessus. Je n'ai rien touché."
                last.moved > 0 -> "${mails(last.moved)} dans « À supprimer »."
                else -> "Rien à ranger."
            }
            TextBodyMedium(text = "Le ${day(last.at)} : $what")
            if (AutoDelete.canUndo(this@AutoDeleteActivity, last.journalId)) {
                ToolPill("Tout remettre dans ma boîte") { undo(last.journalId) }
            }
        }
    }

    @Composable
    private fun PreviewScreen(kind: AutoDeleteKind, version: Int) {
        val consent = validConsent(kind).also { version.hashCode() }
        val found = preview
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "titre") { PreviewHeader(kind, consent, found) }
            if (found == null) return@LazyColumn
            items(found.mails, key = { it.messageReference.toIdentityString() }) { mail ->
                MailRow(mail) { openMail(this@AutoDeleteActivity, mail) }
            }
            item(key = "decision") { Decision(kind, consent, found.mails) }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PreviewHeader(kind: AutoDeleteKind, consent: AutoDeleteConsent?, found: AutoDelete.Preview?) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(
                kind.label,
                if (consent == null) {
                    "Voici ce qui partirait. Rien n'a bougé. Ton accord se donne en bas de la liste."
                } else {
                    "Accord donné le ${day(consent.at)}, pour les mails de plus de ${consent.days} jours. Change la durée " +
                        "pour donner un autre accord."
                },
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AutoDeleteRules.delays.forEach { delay ->
                    ToolPill("Plus de $delay jours", filled = delay == days) {
                        days = delay
                        load(kind)
                    }
                }
            }
            if (found == null) {
                TextBodyMedium(text = "Je cherche dans ta boîte de réception…")
                return@Column
            }
            TextBodyMedium(text = if (found.mails.isEmpty()) "Aucun mail ne partirait aujourd'hui." else "${mails(found.mails.size)} :")
            if (found.guarded.isNotEmpty()) {
                TextBodySmall(
                    text = "Protégés, ils restent : " +
                        found.guarded.entries.joinToString(", ") { (guard, count) -> "$count ${guard.label}" } + ".",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Decision(kind: AutoDeleteKind, consent: AutoDeleteConsent?, shown: List<MessageListItem>) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (consent == null || consent.days != days) {
                ToolPill("Donner mon accord", filled = true) { askAgreement(kind, shown) }
                ToolPill("Non, ne touche à rien") { close() }
            } else {
                if (shown.isNotEmpty()) {
                    ToolPill("Mettre à supprimer maintenant", filled = true) {
                        AutoDelete.moveNow(this@AutoDeleteActivity, kind, shown)
                        close()
                    }
                    ToolPill("Garder ces mails") {
                        AutoDelete.keep(this@AutoDeleteActivity, shown)
                        close()
                    }
                }
            }
            if (consent != null) ToolPill("Retirer mon accord") { withdraw(kind) }
        }
    }

    @Composable
    private fun Heading(title: String, text: String) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextTitleMedium(text = title)
            TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)
        }
    }

    private fun mails(count: Int) = if (count > 1) "$count mails" else "$count mail"

    private fun day(at: Long) = SimpleDateFormat("d MMMM", Locale.FRENCH).format(Date(at))

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, AutoDeleteActivity::class.java))
    }
}
