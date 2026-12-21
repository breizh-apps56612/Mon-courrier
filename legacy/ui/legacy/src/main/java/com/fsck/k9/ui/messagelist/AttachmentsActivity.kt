package com.fsck.k9.ui.messagelist

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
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
import com.fsck.k9.mail.FetchProfile
import com.fsck.k9.mail.Multipart
import com.fsck.k9.mail.Part
import com.fsck.k9.mail.internet.MimeParameterDecoder
import com.fsck.k9.mail.internet.MimeUtility
import com.fsck.k9.mailstore.LocalPart
import com.fsck.k9.mailstore.LocalStoreProvider
import com.fsck.k9.provider.AttachmentProvider
import com.fsck.k9.provider.AttachmentTempFileProvider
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
    private val localStores: LocalStoreProvider by inject()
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
                found += read(mail, MailSorter.sort(mail, rules).category)
            }
            runOnUiThread { files.value = found }
        }.start()
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AttachmentsScreen(files.value, progress.value, onOpen = ::open, onMail = { openMail(this, it.mail) })
            }
        }
    }

    private fun read(mail: MessageListItem, category: MailCategory): List<AttachmentFile> = runCatching {
        val reference = mail.messageReference
        val folder = localStores.getInstance(reference.accountId).getFolder(reference.folderId)
        folder.open()
        val message = folder.getMessage(reference.uid) ?: return@runCatching emptyList()
        folder.fetch(listOf(message), FetchProfile().apply { add(FetchProfile.Item.BODY) }, null)
        val parts = mutableListOf<Part>()
        collect(message, parts)
        parts.mapNotNull { part ->
            val local = part as? LocalPart ?: return@mapNotNull null
            val name = fileName(part) ?: return@mapNotNull null
            AttachmentFile(mail, name, part.mimeType.orEmpty().lowercase(), local.size, local.partId, kindOf(name, part.mimeType.orEmpty(), category))
        }
    }.getOrDefault(emptyList())

    private fun collect(part: Part, out: MutableList<Part>) {
        val body = part.body
        if (body is Multipart) {
            body.bodyParts.forEach { collect(it, out) }
        } else if (fileName(part) != null) {
            val disposition = part.disposition.orEmpty().lowercase()
            // Les petites images « inline » (logos des newsletters) ne sont pas des pièces jointes.
            if (!(disposition.startsWith("inline") && part.mimeType.orEmpty().startsWith("image/"))) out += part
        }
    }

    private fun fileName(part: Part): String? {
        fun param(header: String?, key: String) = header?.let {
            runCatching { MimeParameterDecoder.decode(it).parameters[key] }.getOrNull()
        }
        val raw = param(part.disposition, "filename") ?: param(part.contentType, "name") ?: return null
        return MimeUtility.unfoldAndDecode(raw).ifBlank { null }
    }

    private fun open(file: AttachmentFile) {
        val internal = AttachmentProvider.getAttachmentUri(file.mail.messageReference.accountId, file.partId)
        Thread {
            // Comme l'écran de lecture : le fichier est d'abord copié (décodé) dans un fichier temporaire partagé.
            val uri = runCatching { AttachmentTempFileProvider.createTempUriForContentUri(this, internal, file.name) }
                .getOrNull()
            runOnUiThread {
                if (uri == null) {
                    Toast.makeText(this, "Ce fichier n'est pas encore sur le téléphone : j'ouvre le mail.", Toast.LENGTH_SHORT).show()
                    openMail(this, file.mail)
                    return@runOnUiThread
                }
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, file.mime.ifBlank { "application/octet-stream" })
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "Aucune appli pour ouvrir ce fichier : j'ouvre le mail.", Toast.LENGTH_SHORT).show()
                    openMail(this, file.mail)
                }
            }
        }.start()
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
)

private val dayFormat = SimpleDateFormat("d MMM yyyy", Locale.FRENCH)

private fun sizeLabel(size: Long): String = when {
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
