package com.fsck.k9.ui.messagelist

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** All the attachments of the mails kept on the phone, sorted into invoices, tickets, PDF, pictures and others. */
class AttachmentsActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val attachments by lazy { AttachmentFiles(this) }
    private val files = mutableStateOf<List<AttachmentFile>?>(null)
    private val progress = mutableStateOf("Lecture des mails…")
    private val known = mutableStateOf<Map<AttachmentFile, FileNote>>(emptyMap())

    /** The drawer of each mail, by its reference: see [MailCards]. */
    private val drawers = mutableStateOf<Map<String, Drawer>>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Pièces jointes"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        val rules = MailRulesStore(this).rules()
        Thread {
            val mails = LocalMails.load().filter { it.hasAttachments }.take(MAX_MAILS)
            val found = mutableListOf<AttachmentFile>()
            mails.forEachIndexed { index, mail ->
                if (index % 10 == 0) runOnUiThread { progress.value = "Lecture des pièces jointes… ${index * 100 / mails.size} %" }
                found += attachments.read(mail, MailSorter.sort(mail, rules).category)
            }
            runOnUiThread { files.value = found }
            val notes = found.mapNotNull { file -> FileMemory.find(applicationContext, file)?.let { file to it } }.toMap()
            // Un « document.pdf » qui commence par « Facture » est rangé avec les factures.
            val sorted = found.map { file ->
                val isInvoice = file.kind != AttachmentKind.TICKET && billHead.containsMatchIn(MailRulesStore.normalize(notes[file]?.text.orEmpty().cut(HEAD)))
                if (isInvoice) file.copy(kind = AttachmentKind.INVOICE) else file
            }
            runOnUiThread {
                known.value = found.indices.mapNotNull { index -> notes[found[index]]?.let { sorted[index] to it } }.toMap()
                files.value = sorted
            }
            readDrawers(sorted)
        }.start()
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AttachmentsScreen(files.value, known.value, drawers.value, progress.value, onOpen = attachments::open, onMail = { openMail(this, it.mail) })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Au retour de l'écran des tiroirs, un mail a pu changer de place.
        files.value?.let { list -> Thread { readDrawers(list) }.start() }
    }

    private fun readDrawers(list: List<AttachmentFile>) {
        val rules = MailRulesStore(this).rules()
        val found = list.map { it.mail }.distinctBy { it.messageReference }
            .mapNotNull { mail -> MailCards.conclusionOf(applicationContext, mail, rules)?.let { mail.messageReference.toIdentityString() to it.drawer } }.toMap()
        runOnUiThread { drawers.value = found }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private const val MAX_MAILS = 400
        private const val HEAD = 150
        private val invoice = Regex("factur|invoice|avis d.?echeance|releve|quittance|echeancier|avis d.?imposition|bulletin|fiche de paie|recu")
        private val billHead = Regex("\\b(facture|bulletin de (paie|salaire)|quittance|avis d.(imposition|echeance))\\b")
        private val ticket = Regex("billet|ticket|boarding|embarquement|reservation|sncf|ouigo|tgv|vol |flight|carte d.?embarquement|e-billet|voucher|concert|place")

        fun kindOf(name: String, mime: String, category: MailCategory): AttachmentKind {
            val n = MailRulesStore.normalize(name)
            return when {
                ticket.containsMatchIn(n) -> AttachmentKind.TICKET
                invoice.containsMatchIn(n) || (category == MailCategory.BANK && mime.contains("pdf")) -> AttachmentKind.INVOICE
                mime.contains("pdf") || n.endsWith(".pdf") -> AttachmentKind.PDF
                mime.startsWith("image/") -> AttachmentKind.IMAGE
                else -> AttachmentKind.OTHER
            }
        }
    }
}

enum class AttachmentKind(val label: String) {
    INVOICE("🧾 Factures"),
    TICKET("🎫 Billets"),
    PDF("📄 PDF"),
    IMAGE("🖼 Photos"),
    OTHER("📎 Autres"),
}

data class AttachmentFile(
    val mail: MessageListItem,
    val name: String,
    val mime: String,
    val size: Long,
    val partId: Long,
    val kind: AttachmentKind,
    /** False when the file is still only on the mail server. */
    val local: Boolean = true,
    /** 0, or more when the same mail has other files of the same name before this one. */
    val place: Int = 0,
)

private val dayFormat = SimpleDateFormat("d MMM yyyy", Locale.FRENCH)

internal fun sizeLabel(size: Long): String = when {
    size <= 0 -> ""
    size < 1024 * 1024 -> "${(size + 1023) / 1024} Ko"
    else -> String.format(Locale.FRENCH, "%.1f Mo", size / 1024.0 / 1024.0)
}

private const val PREVIEW = 110

private fun memoryLine(known: Map<AttachmentFile, FileNote>): String {
    val read = known.values.count { it.state == FileNote.State.READ }
    return if (read == 0) {
        "L'IA les lira pendant que tu utilises l'appli, puis pendant la charge."
    } else {
        "L'IA en a déjà lu et retenu $read : tu peux l'interroger dessus."
    }
}

@Composable
private fun AttachmentsScreen(
    files: List<AttachmentFile>?,
    known: Map<AttachmentFile, FileNote>,
    drawers: Map<String, Drawer>,
    progress: String,
    onOpen: (AttachmentFile) -> Unit,
    onMail: (AttachmentFile) -> Unit,
) {
    var kind by remember { mutableStateOf<AttachmentKind?>(null) }
    var drawer by remember { mutableStateOf<Drawer?>(null) }
    fun drawerOf(file: AttachmentFile) = drawers[file.mail.messageReference.toIdentityString()]?.takeIf { it != Drawer.NOTHING }
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (files == null) {
                TextBodyMedium(text = progress, color = BoltTheme.colors.onSurfaceVariant)
                return@Column
            }
            val counts = files.groupingBy { it.kind }.eachCount()
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolPill("Tout ${files.size}", filled = kind == null) { kind = null }
                AttachmentKind.entries.filter { (counts[it] ?: 0) > 0 }.forEach { k ->
                    ToolPill("${k.label} ${counts[k]}", filled = kind == k) { kind = if (kind == k) null else k }
                }
            }
            val inDrawers = files.groupingBy { drawerOf(it) }.eachCount()
            if (drawers.isNotEmpty()) {
                TextBodySmall(text = "Les tiroirs de l'IA", color = BoltTheme.colors.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Drawer.entries.filter { (inDrawers[it] ?: 0) > 0 }.forEach { d ->
                        ToolPill("${d.emoji} ${d.label} ${inDrawers[d]}", filled = drawer == d) { drawer = if (drawer == d) null else d }
                    }
                }
            }
            val shown = files.filter { (kind == null || it.kind == kind) && (drawer == null || drawerOf(it) == drawer) }
            if (shown.isEmpty()) {
                TextBodyMedium(
                    text = if (files.isEmpty()) "Aucune pièce jointe dans les mails gardés sur le téléphone." else "Aucun fichier ici avec ces deux choix.",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            } else {
                TextBodySmall(
                    text = "Touche un fichier pour l'ouvrir, ou « Mail » pour voir le mail qui l'a apporté. " + memoryLine(known),
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { "${it.mail.messageReference.toIdentityString()}/${it.partId}" }) { file ->
                    FileRow(file, known[file], drawerOf(file), onOpen = { onOpen(file) }, onMail = { onMail(file) })
                }
            }
        }
    }
}

@Composable
private fun FileRow(file: AttachmentFile, note: FileNote?, drawer: Drawer?, onOpen: () -> Unit, onMail: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerLow)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            ToolLabel(text = "${file.kind.label.substringBefore(' ')} ${file.name}", color = BoltTheme.colors.onSurface)
            TextBodySmall(
                text = listOf(
                    file.mail.displayName.toString(),
                    dayFormat.format(Date(file.mail.messageDate)),
                    sizeLabel(file.size),
                    drawer?.let { "${it.emoji} ${it.label}" }.orEmpty(),
                ).filter { it.isNotBlank() }.joinToString(" · "),
                color = BoltTheme.colors.onSurfaceVariant,
            )
            val about = note?.text.orEmpty().cut(PREVIEW)
            if (about.isNotEmpty()) TextBodySmall(text = about, color = BoltTheme.colors.onSurface)
        }
        ToolPill("Mail", onClick = onMail)
    }
}
