package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/**
 * « Les tiroirs de l'IA » (Alexis, 2 janv. 2027) : what the AI kept of each mail and of its files, ahead of any question.
 * The assistant answers from there, so the person can see here what it relies on, and correct it once and for all.
 */
class DrawersActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val attachments by lazy { AttachmentFiles(this) }
    private val reader = Executors.newSingleThreadExecutor()
    private val filler = Executors.newSingleThreadExecutor()
    private var drawers by mutableStateOf<MailCards.Drawers?>(null)
    private var opened by mutableStateOf<Drawer?>(null)
    private var isFilling by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare le tri et l'IA.
        MailInsight.init(this)
        ScamStore.init(this)
        show(Drawer.entries.firstOrNull { it.name == savedInstanceState?.getString(EXTRA_DRAWER) })
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
                    val drawer = opened
                    if (drawer == null) {
                        DrawerList(drawers)
                    } else {
                        BackHandler { show(null) }
                        DrawerScreen(drawer, drawers?.filed.orEmpty().filter { it.conclusion.drawer == drawer })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onPause() {
        super.onPause()
        stopFilling()
    }

    override fun onDestroy() {
        super.onDestroy()
        reader.shutdown()
        filler.shutdown()
    }

    private fun show(drawer: Drawer?) {
        opened = drawer
        title = drawer?.label ?: TITLE
    }

    private fun reload() {
        if (reader.isShutdown) return
        reader.execute {
            val read = runCatching { MailCards.drawers(applicationContext) }.getOrNull() ?: return@execute
            runOnUiThread { drawers = read }
        }
    }

    /** « Ranger maintenant » : the AI reads while this screen stays open, without waiting for the phone to charge. */
    private fun startFilling() {
        if (isFilling) return
        isFilling = true
        MailAi.watch(this)
        filler.execute {
            while (isFilling) {
                // Le passage de la charge est déjà au travail : on montre son avancée, sans le doubler.
                if (MailCards.isBusy) {
                    Thread.sleep(WAIT_MS)
                    reload()
                    continue
                }
                val hasMore = runCatching { MailCards.write(applicationContext, System.currentTimeMillis() + SLICE_MS) { !isFilling } }.getOrDefault(false)
                reload()
                if (!hasMore) break
            }
            val reason = MailAi.pauseReason()
            runOnUiThread {
                if (isFilling && reason != null) Toast.makeText(this, "L'IA s'est arrêtée : $reason.", Toast.LENGTH_LONG).show()
                stopFilling()
            }
        }
    }

    private fun stopFilling() {
        if (!isFilling) return
        isFilling = false
        MailAi.unwatch(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_DRAWER, opened?.name)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        MailAi.onUserActive()
    }

    override fun onSupportNavigateUp(): Boolean {
        if (opened != null) show(null) else finish()
        return true
    }

    @Composable
    private fun Note(text: String) = TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)

    @Composable
    private fun DrawerList(all: MailCards.Drawers?) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Note("L'IA lit chaque mail et ses fichiers à l'avance, et range ici ce qu'elle en retient. L'Assistant répond à partir de ces tiroirs. Rien n'est déplacé dans ta boîte.")
                    val left = all?.left ?: 0
                    when {
                        all == null -> Note("Ouverture des tiroirs…")
                        left == 0 -> Note("Tous tes mails sont rangés.")
                        !MailAi.isActive -> Note("Il reste $left mails à lire, mais l'IA n'est pas active.")
                        isFilling -> Note("L'IA lit tes mails, les documents d'abord. Il en reste $left. Garde cet écran ouvert.")
                        else -> Note("Il reste $left mails à lire. L'IA s'en occupe pendant la charge, écran éteint.")
                    }
                    if (left > 0 && MailAi.isActive) ToolPill(if (isFilling) "Arrêter" else "Ranger maintenant", filled = !isFilling) { if (isFilling) stopFilling() else startFilling() }
                }
            }
            if (all != null && MailAi.isActive) item { ToolPill("Tout relire depuis zéro") { askRestart() } }
            val filed = all?.filed.orEmpty().groupBy { it.conclusion.drawer }
            items(Drawer.entries.filter { it in filed }, key = { it.name }) { drawer ->
                val inside = filed.getValue(drawer).map { it.conclusion }
                ToolCard("${drawer.emoji} ${drawer.label}", if (drawer.isMoney) DrawerRules.describe(inside) else "${inside.size} mail${if (inside.size > 1) "s" else ""}") {
                    show(drawer)
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun DrawerScreen(drawer: Drawer, inside: List<MailCards.Filed>) {
        // Ce qui est à vérifier d'abord : c'est là que la personne est utile.
        val sorted = inside.sortedBy { it.conclusion.sure }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                when {
                    inside.isEmpty() -> Note("Ce tiroir est vide.")
                    drawer.isMoney -> Note(DrawerRules.describe(inside.map { it.conclusion }) + ". Ce qui est à vérifier n'est pas compté.")
                    else -> Note("L'Assistant ne compte rien d'ici.")
                }
            }
            items(sorted, key = { it.mail.messageReference.toIdentityString() }) { one ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MailRow(one.mail, listOf(one.sentence, labelOf(one.conclusion)).filter { it.isNotBlank() }.joinToString("\n")) { openMail(this@DrawersActivity, one.mail) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!one.conclusion.sure && one.conclusion.amount != null) ToolPill("C'est juste", filled = true) { keep(one, one.conclusion) }
                        if (one.conclusion.proof.isNotEmpty()) ToolPill("Ouvrir le document") { openProof(one) }
                        if (drawer.isMoney) ToolPill("Montant") { askAmount(one) }
                        ToolPill("Changer de tiroir") { askDrawer(one) }
                    }
                }
            }
        }
    }

    private fun labelOf(one: Conclusion) = when {
        !one.drawer.isMoney -> ""
        one.amount == null && !one.sure -> "⚠️ Montant à vérifier : il n'est pas lisible à coup sûr"
        one.amount == null -> ""
        else -> (if (one.sure) "" else "⚠️ À vérifier : ") + listOf(AssistantFigures.write(one.amount), one.month).filter { it.isNotEmpty() }.joinToString(", ") +
            (if (one.byHand) " (confirmé par toi)" else "")
    }

    private fun keep(one: MailCards.Filed, conclusion: Conclusion) {
        reader.execute { MailCards.place(applicationContext, one.mail, conclusion) }
        reload()
        Toast.makeText(this, "C'est noté, l'Assistant en tiendra compte.", Toast.LENGTH_SHORT).show()
    }

    private fun askRestart() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Tout relire depuis zéro ?")
            .setMessage("L'IA vide ses tiroirs, puis relit chaque mail et chaque fichier. Tes mails ne bougent pas, et ce que tu as corrigé toi-même est gardé. Cela peut prendre longtemps : laisse cet écran ouvert, ou mets le téléphone en charge.")
            .setPositiveButton("Tout relire") { _, _ ->
                stopFilling()
                reader.execute {
                    runCatching { MailCards.restart(applicationContext) }
                    runOnUiThread { if (!isFinishing) startFilling() }
                }
                reload()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun askDrawer(one: MailCards.Filed) {
        val choices = Drawer.entries.filter { it != one.conclusion.drawer }
        MaterialAlertDialogBuilder(this)
            .setTitle("Ranger ce mail dans")
            .setItems(choices.map { "${it.emoji} ${it.label}" }.toTypedArray()) { _, which -> keep(one, one.conclusion.copy(drawer = choices[which])) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun askAmount(one: MailCards.Filed) {
        val field = EditText(this).apply {
            hint = "Par exemple : 1842,10"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(one.conclusion.amount?.toPlainString()?.replace('.', ',').orEmpty())
        }
        val box = FrameLayout(this).apply {
            setPadding(64, 16, 64, 0)
            addView(field)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Le bon montant, en euros")
            .setView(box)
            .setPositiveButton("Garder") { _, _ ->
                val amount = field.text.toString().replace(" ", "").replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
                if (amount == null) {
                    Toast.makeText(this, "Je n'ai pas compris ce montant.", Toast.LENGTH_SHORT).show()
                } else {
                    keep(one, one.conclusion.copy(amount = amount, quote = "montant donné par toi"))
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun openProof(one: MailCards.Filed) {
        reader.execute {
            val file = attachments.read(one.mail, MailCategory.PEOPLE).firstOrNull { it.name in one.conclusion.proof }
            runOnUiThread {
                if (file == null) Toast.makeText(this, "Ce document n'est plus dans le mail.", Toast.LENGTH_SHORT).show() else attachments.open(file)
            }
        }
    }

    internal companion object {
        private const val TITLE = "Les tiroirs de l'IA"
        private const val EXTRA_DRAWER = "tiroir"
        private const val SLICE_MS = 60_000L
        private const val WAIT_MS = 5_000L

        fun open(context: Context) = context.startActivity(Intent(context, DrawersActivity::class.java))
    }
}
