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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** All the attachments of the mails kept on the phone, sorted into invoices, tickets, PDF, pictures and others. */
class AttachmentsActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val attachments by lazy { AttachmentFiles(this) }
    private val files = mutableStateOf<List<AttachmentFile>?>(null)
    private val progress = mutableStateOf("Lecture des mails…")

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
        }.start()
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AttachmentsScreen(files.value, progress.value, onOpen = attachments::open, onMail = { openMail(this, it.mail) })
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private const val MAX_MAILS = 400
        private val invoice = Regex("factur|invoice|avis d.?echeance|releve|quittance|echeancier|avis d.?imposition|bulletin|fiche de paie|recu")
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
)

private val dayFormat = SimpleDateFormat("d MMM yyyy", Locale.FRENCH)

internal fun sizeLabel(size: Long): String = when {
    size <= 0 -> ""
    size < 1024 * 1024 -> "${(size + 1023) / 1024} Ko"
    else -> String.format(Locale.FRENCH, "%.1f Mo", size / 1024.0 / 1024.0)
}

@Composable
private fun AttachmentsScreen(
    files: List<AttachmentFile>?,
    progress: String,
    onOpen: (AttachmentFile) -> Unit,
    onMail: (AttachmentFile) -> Unit,
) {
    var kind by remember { mutableStateOf<AttachmentKind?>(null) }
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
            val shown = if (kind == null) files else files.filter { it.kind == kind }
            if (shown.isEmpty()) {
                TextBodyMedium(
                    text = "Aucune pièce jointe dans les mails gardés sur le téléphone.",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            } else {
                TextBodySmall(
                    text = "Touche un fichier pour l'ouvrir, ou « Mail » pour voir le mail qui l'a apporté.",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { "${it.mail.messageReference.toIdentityString()}/${it.partId}" }) { file ->
                    FileRow(file, onOpen = { onOpen(file) }, onMail = { onMail(file) })
                }
            }
        }
    }
}

@Composable
private fun FileRow(file: AttachmentFile, onOpen: () -> Unit, onMail: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerLow)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            TextLabelLarge(text = "${file.kind.label.substringBefore(' ')} ${file.name}", color = BoltTheme.colors.onSurface)
            TextBodySmall(
                text = listOf(
                    file.mail.displayName.toString(),
                    dayFormat.format(Date(file.mail.messageDate)),
                    sizeLabel(file.size),
                ).filter { it.isNotBlank() }.joinToString(" · "),
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
        ToolPill("Mail", onClick = onMail)
    }
}
