package com.fsck.k9.ui.messagelist

/** A file found by the assistant, with the sentence of the file where the words are. */
internal data class FileHit(val file: AttachmentFile, val reason: String, val score: Int, val complete: Boolean)

/** Looks for words or a date in the name and the text of all the attachments kept on the phone. */
internal class AttachmentSearch(private val attachments: AttachmentFiles) {
    data class Report(
        val hits: List<FileHit>,
        /** No file holds everything that was asked: [hits] are the closest ones. */
        val partial: Boolean,
        val total: Int,
        /** Files with a text to read that are still only on the mail server. */
        val missing: List<AttachmentFile>,
        /** Photos and scanned pages: only their name could be compared. */
        val withoutText: Int,
        /** Password, damaged file, or a kind of file that the app cannot read. */
        val unreadable: Int,
    )

    /** Every attachment of the mails kept on the phone (inbox and archives), newest first. Blocking. */
    fun list(cancelled: () -> Boolean, onProgress: (String) -> Unit): List<AttachmentFile> {
        val mails = LocalMails.load().filter { it.hasAttachments }
        val files = mutableListOf<AttachmentFile>()
        mails.forEachIndexed { index, mail ->
            if (cancelled()) return files
            if (index % PROGRESS_STEP == 0) onProgress("Je liste les pièces jointes… ${index * 100 / mails.size} %")
            files += attachments.read(mail, MailCategory.PEOPLE)
        }
        return files
    }

    /** Blocking: the first search reads every file, the next ones use the text already read. */
    fun run(terms: FileTerms, cancelled: () -> Boolean, onProgress: (String) -> Unit): Report {
        val files = list(cancelled, onProgress).filter { terms.acceptsType(it.name, it.mime) }
        val missing = mutableListOf<AttachmentFile>()
        var withoutText = 0
        var unreadable = 0
        val found = mutableListOf<Pair<AttachmentFile, FileTerms.Match>>()
        files.forEachIndexed { index, file ->
            if (cancelled()) return@forEachIndexed
            if (index % PROGRESS_STEP == 0) {
                onProgress("Je fouille les pièces jointes pour « ${terms.label} »… ${index + 1} sur ${files.size}")
            }
            var content = ""
            when {
                attachments.isPicture(file) -> {
                    // Seulement si l'appli a déjà reconnu ses lettres : ce serait trop long maintenant.
                    content = attachments.known(file)
                    if (content.length < MIN_TEXT) withoutText++
                }
                !FileText.isReadable(file.name, file.mime) -> unreadable++
                !file.local -> missing += file
                else -> {
                    val text = attachments.text(file)
                    if (text == null) unreadable++ else if (text.length < MIN_TEXT) withoutText++
                    content = text.orEmpty()
                }
            }
            val mail = "${file.mail.displayName} ${file.mail.displayAddress?.address.orEmpty()} ${file.mail.subject.orEmpty()}"
            terms.match(file.name, content, mail, file.mail.messageDate)?.let { found += file to it }
        }
        val complete = found.filter { it.second.complete }
        // Un fichier qui ne correspond que par son mail ne compte que si aucun fichier ne correspond lui-même.
        val kept = complete.filter { it.second.own }.ifEmpty { complete }
        val partial = kept.isEmpty()
        val shown = if (partial) found.filter { it.second.ownShare >= HALF }.take(MAX_CLOSE) else kept
        val hits = shown.map { (file, match) -> FileHit(file, reasonOf(match), match.score, match.complete) }
            .sortedWith(compareByDescending<FileHit> { it.score }.thenByDescending { it.file.mail.messageDate })
        return Report(hits, partial && hits.isNotEmpty(), files.size, missing, withoutText, unreadable)
    }

    /** Downloads the files left on the server. Stops after a few failures in a row (no connection). Blocking. */
    fun download(files: List<AttachmentFile>, cancelled: () -> Boolean, onProgress: (String) -> Unit): Int {
        var done = 0
        var failedInARow = 0
        files.forEachIndexed { index, file ->
            if (cancelled() || failedInARow >= MAX_FAILURES) return done
            onProgress("Je télécharge les pièces jointes… ${index + 1} sur ${files.size}")
            if (runCatching { attachments.fetch(file) }.getOrDefault(false)) {
                done++
                failedInARow = 0
            } else {
                failedInARow++
            }
        }
        return done
    }

    private fun reasonOf(match: FileTerms.Match) = when {
        match.snippet.isNotBlank() -> "« ${match.snippet} »"
        match.own -> "trouvé dans le nom du fichier"
        else -> "trouvé par le mail qui l'a apporté"
    }

    companion object {
        private const val PROGRESS_STEP = 5
        private const val MIN_TEXT = 15
        private const val MAX_CLOSE = 5
        private const val MAX_FAILURES = 3
        private const val HALF = 0.5f

        /** The answer shown in the conversation. [onDownload] starts the reading of the files left on the server. */
        fun answer(terms: FileTerms, report: Report, onDownload: (List<AttachmentFile>) -> Unit): ChatEntry {
            val count = report.hits.size
            val files = if (report.total > 1) "les ${report.total} pièces jointes" else "la seule pièce jointe"
            val text = buildString {
                append(
                    when {
                        report.total == 0 -> "Il n'y a aucune pièce jointe de ce genre dans les mails gardés sur le téléphone."
                        report.partial -> "Aucune pièce jointe ne contient tout « ${terms.label} ». Voici les plus proches :"
                        count == 0 -> "J'ai fouillé $files (nom et contenu) : rien pour « ${terms.label} »."
                        else -> "J'ai fouillé $files (nom et contenu). Touche un fichier pour l'ouvrir :"
                    },
                )
                val limits = buildList {
                    if (report.missing.isNotEmpty()) {
                        add("${report.missing.size} encore sur le serveur de ta boîte, dont je n'ai lu que le nom")
                    }
                    if (report.withoutText > 0) add("${report.withoutText} photo(s) ou scan(s) sans texte lisible")
                    if (report.unreadable > 0) add("${report.unreadable} que je ne sais pas lire")
                }
                if (limits.isNotEmpty()) append("\nÀ savoir : ${limits.joinToString(" ; ")}.")
            }
            if (count == 0 && report.missing.isEmpty()) return ChatEntry(fromUser = false, text = text)
            val title = "Pièces jointes : $count fichier${if (count > 1) "s" else ""} (« ${terms.label} »)"
            return ChatEntry(
                fromUser = false,
                text = text,
                actions = listOf(
                    ProposedAction(
                        ActionKind.SEARCH,
                        title,
                        files = report.hits,
                        query = terms.label,
                        missing = report.missing,
                        onDownload = { onDownload(report.missing) },
                    ),
                ),
            )
        }
    }
}
