package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** « À faire »: what the mails ask for, with a reminder offered for each. See [MailTodo]. */
class TodoActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    // La lettre demandée par une notification attend que les contrats soient relus : l'appli vient parfois de démarrer.
    private val letterFor = mutableStateOf<String?>(null)
    private val files by lazy { AttachmentFiles(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "À faire"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare le tri et l'IA.
        MailTodo.init(this)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { TodoScreen(MailTodo.state) }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onResume() {
        super.onResume()
        MailTodo.refreshNow()
    }

    /** « Billet » of a notification opens the ticket of the mail, or the mail without it. « Résilier » opens the letter. */
    private fun handle(intent: Intent) {
        letterFor.value = intent.getStringExtra(EXTRA_CONTRACT)
        val ref = intent.getStringExtra(EXTRA_FILE) ?: return
        Thread {
            val mail = LocalMails.load().firstOrNull { it.messageReference.toIdentityString() == ref }
            val category = mail?.let { MailSorter.sort(it, MailRulesStore(this).rules()).category }
            val found = if (mail != null && category != null) files.read(mail, category) else emptyList()
            // Le billet d'abord, puis un PDF, puis n'importe quel autre fichier.
            val file = found.firstOrNull { it.kind == AttachmentKind.TICKET }
                ?: found.firstOrNull { it.kind == AttachmentKind.PDF || it.kind == AttachmentKind.INVOICE } ?: found.firstOrNull()
            runOnUiThread {
                when {
                    isDestroyed -> Unit
                    file != null -> files.open(file)
                    mail != null -> openMail(this, mail)
                    else -> Toast.makeText(this, "Ce mail n'est plus sur le téléphone.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        // L'IA partage la puce qui dessine l'écran : elle attend que la personne ne touche plus à rien.
        MailAi.onUserActive()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    @Composable
    private fun TodoScreen(state: MailTodo.State) {
        val contract = letterFor.value?.let { ref -> ContractGuard.open.firstOrNull { it.mail.ref == ref } }
        LaunchedEffect(contract) {
            if (contract == null) return@LaunchedEffect
            letterFor.value = null
            ContractGuard.write(this@TodoActivity, contract)
        }
        Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Note(intro(state))
                DayTiles()
                ContractTiles()
                AiPlanTile()
                TodoKind.entries.forEach { kind ->
                    val items = state.items.filter { it.fact.kind == kind }
                    if (items.isNotEmpty()) {
                        ToolHeading("${heading(kind)} (${items.size})")
                        items.forEach { TodoCard(it) }
                    }
                }
                AiAllTiles()
                if (state.done.isNotEmpty()) {
                    ToolHeading("✓ Déjà fait")
                    state.done.take(DONE_SHOWN).forEach { item ->
                        ToolCard("${item.mail.displayName} : ${item.mail.subject.orEmpty()}", "Touche pour le remettre à faire") {
                            MailTodo.setDone(item, isDone = false)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Note(text: String) = TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)

    private fun intro(state: MailTodo.State): String {
        val found = when {
            !state.isScanned -> return "Lecture de tes mails…"
            state.items.isEmpty() -> "Rien à faire repéré dans ta boîte de réception."
            else -> "Repéré dans ta boîte de réception. Touche une ligne pour ouvrir le mail."
        }
        val ai = when {
            !MailAi.isActive -> "L'IA n'est pas active : seules les demandes écrites clairement sont repérées."
            state.waitingForAi > 0 -> "L'IA doit encore vérifier ${state.waitingForAi} mail(s), quand tu ne touches pas l'écran."
            else -> "Vérifié par l'IA sur ton téléphone. Elle peut se tromper ou en oublier."
        }
        return "$found\n$ai"
    }

    private fun heading(kind: TodoKind) = when (kind) {
        TodoKind.PAY -> "🧾 Factures à payer"
        TodoKind.MEETING -> "⏰ Rendez-vous"
        TodoKind.REPLY -> "✍️ Réponses attendues"
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun TodoCard(item: MailTodo.Item) {
        val now = System.currentTimeMillis()
        val fact = item.fact
        val details = listOfNotNull(
            listOf(whenLabel(fact, now), fact.amount).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
            fact.what.ifBlank { null },
            item.mail.subject.orEmpty().ifBlank { "(sans objet)" },
        )
        ToolCard(item.mail.displayName.toString(), details.joinToString("\n")) { openMail(this, item.mail) }
        // Les boutons passent à la ligne : « C'est fait » se voit sans faire glisser.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val suggested = TodoRules.suggestReminder(fact, now)
            if (item.reminder != null) {
                ToolPill("🔔 Rappel ${shortTime(item.reminder)}", filled = true) { MailTodo.cancelReminder(item) }
            } else {
                if (suggested != null) {
                    ToolPill("⏰ Me le rappeler ${shortTime(suggested)}", filled = true) { remind(item, suggested) }
                }
                ToolPill("Autre moment") {
                    LaterPicker.pick(this@TodoActivity, "Me le rappeler quand ?") { remind(item, it) }
                }
            }
            ToolPill("✓ C'est fait") { MailTodo.setDone(item, isDone = true) }
            if (fact.due != null) ToolPill("Agenda") {
                addToCalendar(
                    this@TodoActivity,
                    "${fact.kind.label} : ${item.mail.subject.orEmpty()}",
                    item.mail.displayName.toString(),
                    fact.due,
                    fact.hasTime,
                )
            }
        }
    }

    private fun remind(item: MailTodo.Item, at: Long) {
        MailTodo.setReminder(item, at)
        Toast.makeText(this, "Rappel ${LaterPicker.label(at)}, par une notification.", Toast.LENGTH_LONG).show()
    }

    private fun shortTime(at: Long) =
        SimpleDateFormat("EEE d MMM${yearIfOther(at)} 'à' H'h'mm", Locale.FRENCH).format(Date(at))

    /** The year is written only when it is not this one, or not close. */
    private fun yearIfOther(at: Long) = if (at - System.currentTimeMillis() > FAR_DAYS * TodoRules.DAY_MS) " yyyy" else ""

    /** « Avant le mardi 5 janvier (dans 14 jours) ». */
    private fun whenLabel(fact: TodoFact, now: Long): String {
        val due = fact.due ?: return ""
        val year = yearIfOther(due)
        val pattern = if (fact.hasTime) "EEEE d MMMM$year 'à' H'h'mm" else "EEEE d MMMM$year"
        val date = SimpleDateFormat(pattern, Locale.FRENCH).format(Date(due))
        // Arrondi : le jour du changement d'heure ne dure pas 24 heures.
        val days = ((TodoRules.startOfDay(due) - TodoRules.startOfDay(now)).toDouble() / TodoRules.DAY_MS).roundToInt()
        val left = when {
            days < 0 -> "date passée"
            days == 0 -> "aujourd'hui"
            days == 1 -> "demain"
            else -> "dans $days jours"
        }
        return if (fact.kind == TodoKind.PAY) "Avant le $date ($left)" else "Le $date ($left)"
    }

    internal companion object {
        private const val EXTRA_FILE = "fichier"
        private const val EXTRA_CONTRACT = "contrat"
        private const val FAR_DAYS = 300
        private const val DONE_SHOWN = 5

        /** Opens the ticket or the file joined to this mail. */
        fun fileIntent(context: Context, ref: String): Intent = Intent(context, TodoActivity::class.java).putExtra(EXTRA_FILE, ref)

        /** Opens the letter that ends the contract of this mail. */
        fun contractIntent(context: Context, ref: String): Intent = Intent(context, TodoActivity::class.java).putExtra(EXTRA_CONTRACT, ref)
    }
}
