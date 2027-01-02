package com.fsck.k9.ui.messagelist

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import app.k9mail.legacy.message.controller.SimpleMessagingListener
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mail.FetchProfile
import com.fsck.k9.mail.Message
import com.fsck.k9.mail.Multipart
import com.fsck.k9.mail.Part
import com.fsck.k9.mail.internet.MimeParameterDecoder
import com.fsck.k9.mail.internet.MimeUtility
import com.fsck.k9.mailstore.LocalMessage
import com.fsck.k9.mailstore.LocalPart
import com.fsck.k9.mailstore.LocalStoreProvider
import com.fsck.k9.provider.AttachmentProvider
import com.fsck.k9.provider.AttachmentTempFileProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import net.thunderbird.feature.account.AccountId
import org.koin.java.KoinJavaComponent.getKoin

/** Lists, downloads, reads and opens the attachments of the mails kept on the phone. */
internal class AttachmentFiles(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val localStores: LocalStoreProvider = getKoin().get()
    private val controller: MessagingController = getKoin().get()
    private var opening = false

    /** The attachments of a mail kept on the phone. Blocking. */
    fun read(mail: MessageListItem, category: MailCategory): List<AttachmentFile> = runCatching {
        val reference = mail.messageReference
        val folder = localStores.getInstance(reference.accountId).getFolder(reference.folderId)
        folder.open()
        val message = folder.getMessage(reference.uid) ?: return@runCatching emptyList()
        folder.fetch(listOf(message), FetchProfile().apply { add(FetchProfile.Item.BODY) }, null)
        val parts = mutableListOf<Part>()
        collect(message, parts)
        val names = mutableMapOf<String, Int>()
        parts.mapNotNull { part ->
            val local = part as? LocalPart ?: return@mapNotNull null
            val name = fileName(part) ?: return@mapNotNull null
            AttachmentFile(
                mail,
                name,
                part.mimeType.orEmpty().lowercase(),
                local.size,
                local.partId,
                AttachmentsActivity.kindOf(name, part.mimeType.orEmpty(), category),
                local = part.body != null,
                place = names.merge(name, 1, Int::plus)!! - 1,
            )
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

    /** Finds the message and the part of this attachment in the phone's storage. Blocking. */
    private fun locate(file: AttachmentFile): Pair<LocalMessage, Part>? = runCatching {
        val reference = file.mail.messageReference
        val folder = localStores.getInstance(reference.accountId).getFolder(reference.folderId)
        folder.open()
        val message = folder.getMessage(reference.uid) ?: return@runCatching null
        folder.fetch(listOf(message), FetchProfile().apply { add(FetchProfile.Item.BODY) }, null)
        val parts = mutableListOf<Part>()
        collect(message, parts)
        val part = parts.firstOrNull { (it as? LocalPart)?.partId == file.partId } ?: return@runCatching null
        message to part
    }.getOrNull()

    /** Downloads an attachment that only exists on the server (big files are not downloaded with the mail). */
    private fun download(file: AttachmentFile, message: LocalMessage, part: Part): Boolean {
        val done = CountDownLatch(1)
        var ok = false
        controller.loadAttachment(
            file.mail.messageReference.accountId,
            message,
            part,
            object : SimpleMessagingListener() {
                override fun loadAttachmentFinished(accountId: AccountId, message: Message, part: Part) {
                    ok = true
                    done.countDown()
                }

                override fun loadAttachmentFailed(accountId: AccountId, message: Message, part: Part, reason: String?) {
                    done.countDown()
                }
            },
        )
        done.await(3, TimeUnit.MINUTES)
        return ok
    }

    private fun tempFileFor(uri: Uri): File {
        return File(File(context.cacheDir, "temp"), sha1(uri.toString()))
    }

    private fun sha1(value: String) = MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    /** Un fichier non vide ; pour un PDF, il doit commencer par « %PDF » (dans les 1024 premiers octets). */
    private fun looksValid(file: AttachmentFile, copy: File): Boolean {
        if (copy.length() == 0L) return false
        if (FileKind.mimeOf(file.name, file.mime) != FileKind.PDF_TYPE) return true
        val head = copy.inputStream().use { input -> ByteArray(1024).let { buffer -> buffer.copyOf(input.read(buffer).coerceAtLeast(0)) } }
        return String(head, Charsets.ISO_8859_1).contains("%PDF")
    }

    fun open(file: AttachmentFile) {
        if (opening) return
        opening = true
        val internal = AttachmentProvider.getAttachmentUri(file.mail.messageReference.accountId, file.partId)
        Toast.makeText(context, "Ouverture de ${file.name}…", Toast.LENGTH_SHORT).show()
        Thread {
            val outcome = runCatching {
                val found = locate(file) ?: error("pièce jointe introuvable sur le téléphone")
                if (found.second.body == null) {
                    main.post { Toast.makeText(context, "Téléchargement depuis ta boîte mail…", Toast.LENGTH_LONG).show() }
                    if (!download(file, found.first, found.second)) error("le téléchargement a échoué (connexion ?)")
                }
                // Une ancienne copie (vide ou abîmée) ne doit jamais resservir.
                tempFileFor(internal).delete()
                var uri = AttachmentTempFileProvider.createTempUriForContentUri(context, internal, file.name)
                if (!looksValid(file, tempFileFor(internal))) {
                    // Copie locale vide ou abîmée : on la reprend depuis le serveur, une fois.
                    tempFileFor(internal).delete()
                    main.post { Toast.makeText(context, "Téléchargement depuis ta boîte mail…", Toast.LENGTH_LONG).show() }
                    if (!download(file, found.first, found.second)) error("le téléchargement a échoué (connexion ?)")
                    uri = AttachmentTempFileProvider.createTempUriForContentUri(context, internal, file.name)
                    if (!looksValid(file, tempFileFor(internal))) {
                        tempFileFor(internal).delete()
                        error("le fichier reçu est vide ou abîmé")
                    }
                }
                // Le type doit voyager avec l'adresse : sans lui, Drive dit « Impossible d'afficher le PDF ».
                AttachmentTempFileProvider.getMimeTypeUri(uri, FileKind.mimeOf(file.name, file.mime))
            }
            main.post {
                opening = false
                val uri = outcome.getOrNull()
                if (uri == null) {
                    Toast.makeText(
                        context,
                        "Impossible d'ouvrir ce fichier : ${outcome.exceptionOrNull()?.message}. J'ouvre le mail.",
                        Toast.LENGTH_LONG,
                    ).show()
                    openMail(context, file.mail)
                    return@post
                }
                // La liseuse de l'appli d'abord ; une autre appli seulement pour ce qu'elle ne sait pas montrer.
                if (FileViewerActivity.open(context, internal, file.name, file.mime, file.mail.messageReference.toIdentityString(), isFromMail = false)) return@post
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, FileKind.mimeOf(file.name, file.mime))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
                try {
                    context.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "Aucune appli pour ouvrir ce fichier : j'ouvre le mail.", Toast.LENGTH_SHORT).show()
                    openMail(context, file.mail)
                }
            }
        }.start()
    }

    /** Brings a file from the mail server to the phone. Blocking; false when it could not be done. */
    fun fetch(file: AttachmentFile): Boolean {
        val (message, part) = locate(file) ?: return false
        return part.body != null || download(file, message, part)
    }

    fun isPicture(file: AttachmentFile) = FileKind.of(file.name, file.mime) == FileKind.PICTURE

    /** What [FileMemory] already knows of this file, without reading it. */
    fun known(file: AttachmentFile): String = FileMemory.find(context, file)?.text.orEmpty()

    /**
     * What is written in the file, read once and then kept by [FileMemory]. Empty when there is no text in it. Null when
     * the file cannot be read (password, damaged, still on the server). The letters of a photo or of a scan are
     * recognised only [withPictures]: it takes some seconds for each page. Blocking.
     */
    fun text(file: AttachmentFile, withPictures: Boolean = false): String? = synchronized(reading) {
        val kept = FileMemory.find(context, file)
        if (kept != null && kept.state != FileNote.State.READING && !(withPictures && kept.state == FileNote.State.PICTURE)) {
            return kept.text.takeIf { kept.state != FileNote.State.UNREADABLE }
        }
        val copy = File.createTempFile("lecture", ".tmp", context.cacheDir)
        try {
            val source = localStores.getInstance(file.mail.messageReference.accountId)
                .getAttachmentDataSource(file.partId.toString()) ?: return null
            copy.outputStream().use { out -> source.writeTo(out) }
            // Rien reçu : le fichier n'est pas vraiment là, on ne retient pas « sans texte ».
            if (copy.length() == 0L || !FileMemory.begin(context, file)) return null
            val (state, text) = readCopy(copy, file, withPictures)
            FileMemory.save(context, file, state, text)
            text.takeIf { state != FileNote.State.UNREADABLE }
        } finally {
            copy.delete()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun readCopy(copy: File, file: AttachmentFile, withPictures: Boolean): Pair<FileNote.State, String> = try {
        val isPdf = FileText.extension(file.name, file.mime) == "pdf"
        val written = when {
            isPicture(file) -> ""
            isPdf -> pdfText(copy)
            FileText.isReadable(file.name, file.mime) -> FileText.read(copy, file.name, file.mime)
            else -> error("type inconnu")
        }
        val isScan = isPicture(file) || (isPdf && written.length < MIN_TEXT)
        val text = if (isScan && withPictures) {
            FileOcr.open(context).use { if (isPdf) it.pdf(copy) else it.picture(copy) }.ifEmpty { written }
        } else {
            written
        }
        when {
            isScan && !withPictures -> FileNote.State.PICTURE to text
            text.isBlank() -> FileNote.State.NO_TEXT to ""
            else -> FileNote.State.READ to text
        }
    } catch (e: Throwable) {
        // Un PDF géant peut manquer de mémoire : il est compté comme illisible, l'appli continue.
        Log.w("MonCourrier", "Lecture d'une pièce jointe impossible : ${e.javaClass.simpleName}")
        FileNote.State.UNREADABLE to ""
    }

    private fun pdfText(copy: File): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        val memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)
        return PDDocument.load(copy, memory).use { document ->
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
                endPage = MAX_PAGES
            }
            FileText.clean(stripper.getText(document))
        }
    }

    private companion object {
        const val MAX_PAGES = 150
        const val MIN_TEXT = 15

        /** One file is read at a time, whoever asks: two big PDF at once would fill the memory. */
        val reading = Any()
    }
}
