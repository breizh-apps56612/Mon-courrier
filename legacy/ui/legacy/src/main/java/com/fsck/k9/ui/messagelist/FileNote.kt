package com.fsck.k9.ui.messagelist

/** What the app remembers of one attachment: see [FileMemory]. No Android code here, so it can be tested. */
internal data class FileNote(
    val name: String,
    val state: State,
    val text: String = "",
) {
    enum class State {
        /** Being read: when it is still there later, the app was stopped while it read this file. */
        READING,
        READ,

        /** A photo or a scanned page: its letters are still to be recognised. */
        PICTURE,

        /** Looked at in full: there is no text in it. */
        NO_TEXT,

        /** Password, damaged file, or a kind of file the app cannot read. */
        UNREADABLE,

        /** Still on the server, never written in the memory. */
        AWAY,
    }
}

internal object FileNoteRules {
    private const val MIN_LETTERS = 3
    private const val MIN_WORDS = 4

    private val word = Regex("\\p{L}{$MIN_LETTERS,}")

    /** The letters recognised on a photo of people or of a landscape mean nothing: they are not kept. */
    fun recognised(text: String, confidence: Int, minimum: Int): String {
        val clean = FileText.clean(text)
        return if (confidence < minimum || word.findAll(clean).count() < MIN_WORDS) "" else clean
    }

    /**
     * What the AI is told of the attachments of a mail: [size] characters in all. Of a long document, the passages that
     * hold [words] are given.
     */
    fun told(notes: List<FileNote>, words: List<String>, size: Int): String {
        val read = notes.filter { it.state == FileNote.State.READ }
        val texts = read.map { note ->
            val room = size / read.size
            val text = LongMail.passages(note.text, words, room)
            "Pièce jointe « ${note.name.cut(80)} » : $text" + if (note.text.length > room) " (document long : « […] » marque ce que tu n'as pas lu)" else ""
        }
        val others = notes.filter { it.state != FileNote.State.READ }.map { note ->
            "Pièce jointe « ${note.name.cut(80)} » : " + when (note.state) {
                FileNote.State.NO_TEXT -> "une image sans texte"
                FileNote.State.UNREADABLE -> "impossible à lire (mot de passe, fichier abîmé ou type inconnu), dis-le si elle compte"
                FileNote.State.AWAY -> "encore sur le serveur, pas téléchargée, dis-le si elle compte"
                else -> "pas encore lue, dis-le si elle compte"
            }
        }
        return (texts + others).joinToString("\n")
    }
}
