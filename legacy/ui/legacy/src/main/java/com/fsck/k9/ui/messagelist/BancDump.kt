package com.fsck.k9.ui.messagelist

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Base64
import java.io.DataOutputStream
import java.io.File
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * « Copier ma base pour le banc » : a copy of the app's own data (accounts, mails already on the phone, settings),
 * encrypted for the private test bench only. Only the bench (private repository banc-de-test) holds the private
 * key; this file cannot be read by anyone else, including on the way. Scheduled mails are left out, so the bench can
 * never send anything.
 *
 * Light copy: the mail store of each account (<uuid>.db) is copied without its mails (folders and settings only), its
 * attachments folder and big files are left out. The bench gets the accounts (with their passwords), folders and
 * settings, then downloads the mails again from the server, so the file stays small enough to send from the phone.
 *
 * File format: "MCBANC01", length of the RSA-OAEP(SHA-256) encrypted AES key, that key, 12-byte IV, AES-256-GCM(zip).
 */
object BancDump {
    // Clé publique du banc (copie/cle-publique.b64 du dépôt privé banc-de-test, branche ma-boite).
    private const val PUBLIC_KEY = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAv2+BtJgqCa1ncDcwyGsSBMVwi4PS+63Ud5gGNWQi19RS8V6AESUsNfMZ6wWM9/4pGl8n7f+yjbLrQaojD4uQpdvp2eLx0fgY6FoqxSFW659mU/ZSUzPPch6EB/sNE/WBRIttxuaP/YZOimJ5f7ftYuTghol/OsLOrCJZ9mdlguCt4Qu5JqbLDI4ZUKLaWgdLtEyvIueLFCarSGgjPmVlaSwUik2BVxhfQ0O7TDxZ1TRT3y8eaqPM7TYFidlOEVoNQeRiGnKJkMepTxm8S0BGvLKIipxJeCdzrII5jKrw4X5Zpfu6NNE9qIiiOJvwvzA8OvrpI71dBE24ZMVohxTVNIIahuI27Z+TbsH2sKndosmG5Z9jOlCIWp/q4H7lsCs6ji2D0s6WYreQ36tBnx05Y06xw1O9M0yDU6IQVv5DXBeUNRQ3jjytpDrIQa8uYGZcTEaqqcKl0LIVEHKXBSKsuBloMK3N7RG7s0zgG2Eg57ZjtvWyk/Y0f2zMrSvZL6otAgMBAAE="

    private val folders = listOf("databases", "shared_prefs", "files", "no_backup")
    private val skipped = setOf("mon_courrier_programmes", "mon_courrier_registre")
    private const val MAX_FILE = 20L * 1024 * 1024
    private val mailStore = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}.*")

    data class Summary(val files: Int, val bytes: Long)

    fun export(context: Context, uri: Uri): Summary {
        val app = context.applicationContext
        val base = File(app.applicationInfo.dataDir)
        val aesKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(X509EncodedKeySpec(Base64.decode(PUBLIC_KEY, Base64.DEFAULT)))
        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding").apply {
            init(
                Cipher.ENCRYPT_MODE,
                publicKey,
                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT),
            )
        }
        val encryptedKey = rsa.doFinal(aesKey)
        val aes = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        }
        var count = 0
        var total = 0L
        val stream = app.contentResolver.openOutputStream(uri, "wt") ?: error("Impossible d'écrire le fichier")
        stream.use {
            DataOutputStream(it).apply {
                write("MCBANC01".toByteArray(Charsets.US_ASCII))
                writeInt(encryptedKey.size)
                write(encryptedKey)
                write(iv)
                flush()
            }
            // Le zip est chiffré au fil de l'eau : jamais toute la base en mémoire.
            ZipOutputStream(CipherOutputStream(it, aes)).use { out ->
                folders.map { name -> File(base, name) }.filter { dir -> dir.isDirectory }.forEach { folder ->
                    folder.walkTopDown()
                        .onEnter { dir -> dir.name !in skipped && !mailStore.matches(dir.name) }
                        .filter { file -> file.isFile && (file.length() in 1..MAX_FILE || isStore(file)) }
                        .filter { file -> !mailStore.matches(file.name) || isStore(file) }
                        .forEach { file ->
                            if (isStore(file)) {
                                val emptied = emptiedStore(app, file)
                                out.putNextEntry(ZipEntry(file.relativeTo(base).path))
                                emptied.inputStream().use { input -> input.copyTo(out) }
                                out.closeEntry()
                                count++
                                total += emptied.length()
                                emptied.parentFile?.deleteRecursively()
                                return@forEach
                            }
                            out.putNextEntry(ZipEntry(file.relativeTo(base).path))
                            file.inputStream().use { input -> input.copyTo(out) }
                            out.closeEntry()
                            count++
                            total += file.length()
                        }
                }
            }
        }
        return Summary(count, total)
    }

    private fun isStore(file: File) = file.name.endsWith(".db") && mailStore.matches(file.name)

    /** A copy of an account's mail store with its folders but without any mail (the bench downloads them again). */
    private fun emptiedStore(context: Context, store: File): File {
        val dir = File(context.cacheDir, "banc-copie").apply { deleteRecursively(); mkdirs() }
        listOf("", "-wal", "-journal").forEach { suffix ->
            val source = File(store.path + suffix)
            if (source.isFile) source.copyTo(File(dir, store.name + suffix), overwrite = true)
        }
        val copy = File(dir, store.name)
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            listOf("messages_fulltext", "message_parts", "threads", "messages", "pending_commands", "outbox_state", "notifications")
                .forEach { table -> runCatching { db.execSQL("DELETE FROM $table") } }
            runCatching { db.execSQL("UPDATE folders SET last_updated = 0") }
            runCatching { db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } }
            runCatching { db.execSQL("VACUUM") }
        }
        return copy
    }
}
