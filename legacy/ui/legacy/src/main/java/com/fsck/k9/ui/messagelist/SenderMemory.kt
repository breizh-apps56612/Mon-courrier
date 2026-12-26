package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LocalStoreProvider
import java.util.concurrent.ConcurrentHashMap
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.common.contact.ContactRepository
import net.thunderbird.core.common.mail.toEmailAddressOrNull
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import org.koin.java.KoinJavaComponent.getKoin

/**
 * What the mails kept on the phone say of each sender: who offers to unsubscribe, who signs with their name, and whom
 * the person wrote to. Each mail is read once. Nothing leaves the phone.
 */
internal object SenderMemory {
    private const val PREFS = "mon_courrier_expediteurs"
    private const val KEY_BULK = "envois_en_nombre"
    private const val KEY_SIGNED = "signatures"
    private const val KEY_WRITTEN_TO = "destinataires"
    private const val KEY_LAST = "dernier_mail_"
    private const val PAGE = 200
    private const val TEXT_CHARS = 8000
    private const val MAX_TRIES = 5
    private const val CONTACTS_KEPT_MS = 10 * 60_000L

    private var prefs: SharedPreferences? = null

    @Volatile
    private var bulk: Set<String> = emptySet()

    @Volatile
    private var signed: Set<String> = emptySet()

    @Volatile
    private var writtenTo: Set<String> = emptySet()

    /** Grows each time something new is known of a sender: the mails are then sorted again. */
    @Volatile
    var version = 0
        private set

    // La recherche dans le carnet d'adresses est lente : la réponse est gardée quelques minutes.
    private val contacts = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var contactsAt = 0L

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        bulk = p.getStringSet(KEY_BULK, null).orEmpty().toSet()
        signed = p.getStringSet(KEY_SIGNED, null).orEmpty().toSet()
        writtenTo = p.getStringSet(KEY_WRITTEN_TO, null).orEmpty().toSet()
        prefs = p
    }

    fun factsOf(address: String): SenderFacts {
        val key = address.trim().lowercase()
        return SenderFacts(isKnown = key in writtenTo || isContact(key), isBulk = key in bulk, hasSigned = key in signed)
    }

    private fun isContact(address: String): Boolean {
        if (prefs == null || address.isBlank()) return false
        val now = System.currentTimeMillis()
        if (now - contactsAt > CONTACTS_KEPT_MS) {
            contacts.clear()
            contactsAt = now
        }
        return contacts.getOrPut(address) {
            runCatching {
                address.toEmailAddressOrNull()?.let { getKoin().get<ContactRepository>().hasContactFor(it) }
            }.getOrNull() ?: false
        }
    }

    /** Reads the mails that arrived since the last time. Quick when there is none. Blocking: never on the main thread. */
    @Synchronized
    fun refresh() {
        val p = prefs ?: return
        val accounts = runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList())
        val mine = accounts.flatMap { account -> account.identities.mapNotNull { it.email } + account.email }
            .mapTo(HashSet()) { it.lowercase() }
        // Le tri doit marcher même si la base est occupée : ces mails seront lus la prochaine fois.
        accounts.forEach { account ->
            runCatching { readNew(account, mine, p) }.onFailure { Log.w("MonCourrierTri", "expéditeurs non lus", it) }
        }
    }

    private fun readNew(account: LegacyAccount, mine: Set<String>, p: SharedPreferences) {
        val lastKey = KEY_LAST + account.id.value
        val sentFolder = account.sentFolderId?.let { LegacyFolderIdFactory.toLegacyId(it) }
        val newBulk = HashSet<String>()
        val newSigned = HashSet<String>()
        val newWrittenTo = HashSet<String>()
        val tries = HashMap<String, Int>()
        val database = getKoin().get<LocalStoreProvider>().getInstance(account.id).database
        val newest = database.execute(false) { db ->
            db.rawQuery("SELECT MAX(id) FROM messages", null).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        }
        val known = p.getLong(lastKey, 0L)
        // Une boîte vidée puis rechargée recommence sa numérotation.
        var last = if (known > newest) 0L else known
        if (last == newest && last == known) return
        while (last < newest) {
            val before = last
            database.execute(false) { db ->
                db.rawQuery(QUERY, arrayOf(before.toString())).use { cursor ->
                    while (cursor.moveToNext()) {
                        last = cursor.getLong(0)
                        val sender = Address.unpack(cursor.getString(1)).firstOrNull() ?: continue
                        val address = sender.address?.trim()?.lowercase().orEmpty()
                        if (address.isBlank()) continue
                        val isSent = if (sentFolder != null) cursor.getLong(3) == sentFolder else address in mine
                        when {
                            isSent -> Address.unpack(cursor.getString(2)).mapNotNullTo(newWrittenTo) {
                                it.address?.trim()?.lowercase()
                            }
                            address in mine -> Unit
                            cursor.getInt(4) == 1 -> newBulk += address
                            // Quelques mails par expéditeur suffisent. Une adresse privée est déjà celle d'une personne.
                            address !in signed && address !in newSigned &&
                                address.substringAfterLast('@') !in SenderInfoDialog.personalProviders &&
                                (tries[address] ?: 0) < MAX_TRIES -> {
                                tries[address] = (tries[address] ?: 0) + 1
                                val text = StyleProfile.ownText(cursor.getString(5).orEmpty())
                                if (PersonSigns.isSigned(address, sender.personal.orEmpty(), text)) newSigned += address
                            }
                        }
                    }
                }
            }
            if (last == before) last = newest
        }
        val hasNews = !bulk.containsAll(newBulk) || !signed.containsAll(newSigned) ||
            !writtenTo.containsAll(newWrittenTo - mine)
        if (hasNews) {
            bulk = bulk + newBulk
            signed = signed + newSigned
            writtenTo = writtenTo + (newWrittenTo - mine)
            version++
        }
        p.edit().putStringSet(KEY_BULK, bulk).putStringSet(KEY_SIGNED, signed).putStringSet(KEY_WRITTEN_TO, writtenTo)
            .putLong(lastKey, last).apply()
        // Journal sans données personnelles : seulement des nombres.
        Log.i("MonCourrierTri", "expéditeurs : ${bulk.size} en nombre, ${signed.size} signent, ${writtenTo.size} connus")
    }

    private const val IS_BULK =
        "(CAST(p.header AS TEXT) LIKE '%list-unsubscribe:%' OR CAST(p.header AS TEXT) LIKE '%precedence: bulk%')"
    private const val QUERY =
        "SELECT m.id, m.sender_list, m.to_list, m.folder_id, CASE WHEN $IS_BULK THEN 1 ELSE 0 END, " +
            "CASE WHEN $IS_BULK THEN NULL ELSE substr(f.fulltext, 1, $TEXT_CHARS) END " +
            "FROM messages m LEFT JOIN message_parts p ON p.id = m.message_part_id " +
            "LEFT JOIN messages_fulltext f ON f.docid = m.id " +
            "WHERE m.id > CAST(? AS INTEGER) AND m.deleted = 0 AND m.empty = 0 ORDER BY m.id LIMIT $PAGE"
}
