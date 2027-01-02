package com.fsck.k9.ui.messagelist

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The memory of the attachments (Alexis, 2 janv. 2027) : each file is read once, ahead of any question, and its text is
 * kept with the mail that brought it. The assistant and the search then find it at once.
 *
 * The small files are read shortly after the app opens; the big ones, the photos and the scans while the phone charges.
 * Everything stays on the phone, in a folder that no backup copies.
 */
internal object FileMemory {
    private const val TAG = "MonCourrierPJ"
    private const val MAX_TRIES = 3
    private const val START_DELAY_MS = 15_000L
    private const val QUICK_MS = 90_000L
    private const val PAUSE_MS = 150L
    private const val AGAIN_MS = 5 * 60_000L
    private const val QUICK_BYTES = 4L * 1024 * 1024
    private const val MAX_FETCHED_BYTES = 20L * 1024 * 1024

    // Les logos et les signatures sont de toutes petites images.
    const val MIN_PICTURE_BYTES = 25_000L
    private const val MAX_TOLD = 12
    private const val HEAD_CHARS = 400

    private class Base(context: Context) :
        SQLiteOpenHelper(context, File(context.noBackupFilesDir, "mon_courrier_pieces.db").path, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE files (mail TEXT, name TEXT, place INTEGER, state TEXT, tries INTEGER DEFAULT 0, text TEXT, plain TEXT, " +
                    "PRIMARY KEY (mail, name, place))",
            )
            db.execSQL("CREATE TABLE mails (mail TEXT PRIMARY KEY)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Volatile
    private var base: Base? = null

    private fun db(context: Context): SQLiteDatabase = (
        base ?: synchronized(this) {
            base ?: Base(context.applicationContext).also {
                base = it
                // L'ancien cache des textes : remplacé par cette mémoire.
                File(context.cacheDir, "mon_courrier_pj_v1").deleteRecursively()
            }
        }
        ).writableDatabase

    private fun keys(file: AttachmentFile) = arrayOf(MailCards.keyOf(file.mail), file.name, file.place.toString())

    private const val THIS = "mail = ? AND name = ? AND place = ?"

    // ---------------------------------------------------------------- Ce qui est retenu

    fun find(context: Context, file: AttachmentFile): FileNote? = notes(context, THIS, keys(file)).firstOrNull()

    /** What is known of the attachments of this mail. Blocking. */
    fun of(context: Context, mail: MessageListItem): List<FileNote> =
        if (mail.hasAttachments) notes(context, "mail = ?", arrayOf(MailCards.keyOf(mail))) else emptyList()

    /**
     * What each attachment of this mail says, one note per file, reading now those nobody has read yet. Needs no screen.
     * [fetch] brings a file left on the server and says if it came; without it, such a file is [FileNote.State.AWAY].
     * Blocking.
     */
    fun texts(
        context: Context,
        mail: MessageListItem,
        withPictures: Boolean = true,
        onRead: (AttachmentFile) -> Unit = {},
        fetch: (AttachmentFiles, AttachmentFile) -> Boolean = { _, _ -> false },
    ): List<FileNote> {
        if (!mail.hasAttachments) return emptyList()
        val reader = AttachmentFiles(context)
        return reader.read(mail, MailCategory.PEOPLE).filterNot { reader.isPicture(it) && it.size in 0 until MIN_PICTURE_BYTES }.map { file ->
            val known = find(context, file)
            val isDone = known != null && known.state != FileNote.State.READING && !(withPictures && known.state == FileNote.State.PICTURE)
            when {
                isDone -> checkNotNull(known)
                !reader.isPicture(file) && !FileText.isReadable(file.name, file.mime) -> FileNote(file.name, FileNote.State.UNREADABLE)
                !file.local && !runCatching { fetch(reader, file) }.getOrDefault(false) -> FileNote(file.name, FileNote.State.AWAY)
                else -> {
                    onRead(file)
                    reader.text(file, withPictures)
                    find(context, file) ?: FileNote(file.name, FileNote.State.UNREADABLE)
                }
            }
        }
    }

    private fun notes(context: Context, where: String, keys: Array<String>): List<FileNote> =
        db(context).query("files", arrayOf("name", "state", "text"), where, keys, null, null, "place").use { row ->
            buildList {
                while (row.moveToNext()) {
                    add(FileNote(row.getString(0), FileNote.State.valueOf(row.getString(1)), row.getString(2).orEmpty()))
                }
            }
        }

    /** Call before a file is read. False when the app was already stopped several times by this file: it is left alone. */
    fun begin(context: Context, file: AttachmentFile): Boolean {
        val db = db(context)
        val tries = db.query("files", arrayOf("tries"), "$THIS AND state = 'READING'", keys(file), null, null, null)
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        if (tries >= MAX_TRIES) {
            save(context, file, FileNote.State.UNREADABLE, "")
            return false
        }
        put(context, file, FileNote.State.READING, "", tries + 1)
        return true
    }

    fun save(context: Context, file: AttachmentFile, state: FileNote.State, text: String) = put(context, file, state, text, 0)

    private fun put(context: Context, file: AttachmentFile, state: FileNote.State, text: String, tries: Int) {
        val (mail, name, place) = keys(file)
        db(context).insertWithOnConflict(
            "files",
            null,
            ContentValues().apply {
                put("mail", mail)
                put("name", name)
                put("place", place.toInt())
                put("state", state.name)
                put("tries", tries)
                put("text", text)
                put("plain", MailRulesStore.normalize("$name $text"))
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Forgets a file whose reading did not go to its end, so that it is read again. */
    fun forget(context: Context, file: AttachmentFile) {
        db(context).delete("files", THIS, keys(file))
    }

    /**
     * The mails with an attachment that holds every one of these [words] (patterns without accents). A word may also be
     * in the subject or in the sender, when the file holds at least one. [onlyHead] looks only in the name and the first
     * lines, which say what the document is. By the reference of the mail, the names of the files.
     */
    fun holding(context: Context, mails: List<MessageListItem>, words: List<Regex>, onlyHead: Boolean = false): Map<String, List<String>> {
        if (words.isEmpty()) return emptyMap()
        val lines = mails.filter { it.hasAttachments }.associate { mail ->
            MailCards.keyOf(mail) to (mail.messageReference.toIdentityString() to MailRulesStore.normalize("${mail.displayName} ${mail.subject.orEmpty()}"))
        }
        val found = mutableMapOf<String, MutableList<String>>()
        db(context).rawQuery("SELECT mail, name, plain FROM files WHERE state = 'READ'", null).use { row ->
            while (row.moveToNext()) {
                val (reference, line) = lines[row.getString(0)] ?: continue
                val plain = row.getString(2).orEmpty().let { if (onlyHead) it.cut(row.getString(1).length + HEAD_CHARS) else it }
                val inFile = words.count { it.containsMatchIn(plain) }
                if (inFile > 0 && (inFile == words.size || words.all { it.containsMatchIn(plain) || it.containsMatchIn(line) })) {
                    found.getOrPut(reference) { mutableListOf() } += row.getString(1)
                }
            }
        }
        return found
    }

    /** Forgets everything that was read: the files themselves stay in the mails, and are read again. Blocking. */
    fun clear(context: Context) {
        db(context).delete("files", null, null)
        db(context).delete("mails", null, null)
        tried.clear()
    }

    /** How many files are known by their text. */
    fun count(context: Context): Int =
        db(context).rawQuery("SELECT COUNT(*) FROM files WHERE state = 'READ'", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    // ---------------------------------------------------------------- La lecture en avance

    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "pieces-jointes")
    }
    private val isWaiting = AtomicBoolean()

    @Volatile
    private var readAt = 0L

    // Ce qui a déjà été essayé depuis l'ouverture de l'appli : un fichier récalcitrant ne fait pas tourner en boucle.
    private val tried = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Called when the app opens: a little later, reads the small new files, without disturbing the screen. */
    fun soon(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if ((readAt != 0L && now - readAt < AGAIN_MS) || !isWaiting.compareAndSet(false, true)) return
        val app = context.applicationContext
        executor.execute {
            runCatching {
                Thread.sleep(START_DELAY_MS)
                read(app, System.currentTimeMillis() + QUICK_MS, { false }, isCharging = false)
            }.onFailure { Log.w(TAG, "lecture en avance arrêtée : ${it.javaClass.simpleName}") }
            readAt = SystemClock.elapsedRealtime()
            isWaiting.set(false)
        }
    }

    /**
     * Reads the attachments nobody has read yet, newest first. While the phone charges, also brings those left on the
     * server (not on mobile data) and recognises the letters of the photos and of the scans. Returns true when some are
     * left to read right after. Blocking.
     */
    fun read(context: Context, until: Long, stopped: () -> Boolean, isCharging: Boolean): Boolean {
        ScamStore.init(context)
        val mails = LocalMails.loadEverywhere()
        if (mails.isEmpty()) return false
        forgetGone(context, mails)
        val done = db(context).rawQuery("SELECT mail FROM mails", null).use { row -> buildSet { while (row.moveToNext()) add(row.getString(0)) } }
        // La pièce jointe d'une arnaque n'est jamais téléchargée ni lue d'avance.
        val queue = mails.filter { it.hasAttachments && MailCards.keyOf(it) !in done && "$isCharging${MailCards.keyOf(it)}" !in tried && !ScamStore.isSuspicious(it) }
        if (queue.isEmpty()) return false
        val started = System.currentTimeMillis()
        val reader = AttachmentFiles(context)
        val mayFetch = isCharging && context.getSystemService(ConnectivityManager::class.java)?.let { it.activeNetwork != null && !it.isActiveNetworkMetered } == true
        val learnt = mutableListOf<String>()
        var left = queue.size
        for (mail in queue) {
            if (stopped() || System.currentTimeMillis() >= until) break
            val key = MailCards.keyOf(mail)
            var isComplete = true
            for (file in reader.read(mail, MailCategory.PEOPLE)) {
                // Entre deux fichiers, pas au milieu d'un : la lecture d'un fichier va toujours à son bout.
                if (stopped()) return false
                val known = find(context, file)
                if (known != null && known.state != FileNote.State.READING && !(isCharging && known.state == FileNote.State.PICTURE)) {
                    if (known.state == FileNote.State.PICTURE) isComplete = false
                    continue
                }
                if (reader.isPicture(file) && file.size in 0 until MIN_PICTURE_BYTES) continue
                if (!reader.isPicture(file) && !FileText.isReadable(file.name, file.mime)) continue
                val isHere = file.local || (mayFetch && file.size <= MAX_FETCHED_BYTES && runCatching { reader.fetch(file) }.getOrDefault(false))
                if (!isHere || (!isCharging && file.size > QUICK_BYTES)) {
                    isComplete = false
                    continue
                }
                val text = reader.text(file, withPictures = isCharging)
                val state = find(context, file)?.state
                if (state == null || state == FileNote.State.PICTURE) isComplete = false
                if (!text.isNullOrBlank()) learnt += "${file.name.cut(60)} (${mail.displayName.toString().cut(40)})"
                if (!isCharging) Thread.sleep(PAUSE_MS)
            }
            tried += "$isCharging$key"
            left--
            if (isComplete) db(context).insertWithOnConflict("mails", null, ContentValues().apply { put("mail", key) }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        Log.i(TAG, "pièces jointes : ${learnt.size} lues, $left mails restants, en charge $isCharging")
        if (learnt.isNotEmpty()) {
            AiRegister.add(
                AiRegister.Kind.READ,
                if (learnt.size == 1) "1 pièce jointe lue et retenue" else "${learnt.size} pièces jointes lues et retenues",
                learnt.take(MAX_TOLD) + if (learnt.size > MAX_TOLD) listOf("et ${learnt.size - MAX_TOLD} autres") else emptyList(),
                tookMs = System.currentTimeMillis() - started,
            )
        }
        return left > 0
    }

    /** What the files of a mail deleted for good said is deleted too. */
    private fun forgetGone(context: Context, mails: List<MessageListItem>) {
        val present = mails.mapTo(HashSet()) { MailCards.keyOf(it) }
        val db = db(context)
        val gone = db.rawQuery("SELECT mail FROM files UNION SELECT mail FROM mails", null).use { row ->
            buildList { while (row.moveToNext()) row.getString(0).let { if (it !in present) add(it) } }
        }
        gone.forEach { key ->
            db.delete("files", "mail = ?", arrayOf(key))
            db.delete("mails", "mail = ?", arrayOf(key))
        }
    }
}
