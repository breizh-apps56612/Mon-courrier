package com.fsck.k9.ui.messagelist

import android.content.Context
import android.net.Uri
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves the settings of Mon Courrier in one file the person keeps (Drive, computer, new phone): sorting rules,
 * smart notifications, AI choices and sorting already done, assistant history. Accounts and passwords are not in
 * it: the export screen of the settings does that.
 */
object SettingsBackup {
    private const val VERSION = 1
    private val prefFiles =
        listOf("mon_courrier", "mon_courrier_notif", "mon_courrier_ai", MailLessons.PREFS, ScamStore.PREFS)

    // État du téléchargement propre à ce téléphone : jamais copié.
    private val skippedKeys = setOf("last_error", "download_id", "want_download")
    private val files = listOf("assistant_historique.json")

    data class Summary(val rules: Int, val values: Int, val files: Int)

    fun export(context: Context, uri: Uri): Summary {
        val app = context.applicationContext
        val root = JSONObject()
            .put("app", "Mon Courrier")
            .put("version", VERSION)
            .put("date", System.currentTimeMillis())
        val prefs = JSONObject()
        var values = 0
        prefFiles.forEach { name ->
            val out = JSONObject()
            app.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (key in skippedKeys || value == null) return@forEach
                val typed = when (value) {
                    is String -> JSONObject().put("t", "s").put("v", value)
                    is Boolean -> JSONObject().put("t", "b").put("v", value)
                    is Int -> JSONObject().put("t", "i").put("v", value)
                    is Long -> JSONObject().put("t", "l").put("v", value)
                    is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(value.map { it.toString() }))
                    else -> null
                } ?: return@forEach
                out.put(key, typed)
                values++
            }
            prefs.put(name, out)
        }
        root.put("prefs", prefs)
        val fileContent = JSONObject()
        files.forEach { name ->
            val file = File(app.filesDir, name)
            if (file.isFile) fileContent.put(name, file.readText())
        }
        root.put("files", fileContent)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(root.toString(2).toByteArray()) }
            ?: error("Impossible d'écrire le fichier")
        return Summary(MailRulesStore(app).rules().size, values, fileContent.length())
    }

    /** Reads a backup and replaces the current settings with it. Throws when the file is not a backup. */
    fun restore(context: Context, uri: Uri): Summary {
        val app = context.applicationContext
        val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("Impossible de lire le fichier")
        val root = JSONObject(text)
        require(root.optString("app") == "Mon Courrier") { "Ce fichier n'est pas une sauvegarde de Mon Courrier." }
        val prefs = root.getJSONObject("prefs")
        var values = 0
        prefFiles.filter { prefs.has(it) }.forEach { name ->
            val saved = prefs.getJSONObject(name)
            val editor = app.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            // Garde l'état local du téléchargement, remplace le reste.
            app.getSharedPreferences(name, Context.MODE_PRIVATE).all.keys
                .filter { it !in skippedKeys }
                .forEach { editor.remove(it) }
            saved.keys().forEach { key ->
                if (key in skippedKeys) return@forEach
                val typed = saved.getJSONObject(key)
                when (typed.getString("t")) {
                    "s" -> editor.putString(key, typed.getString("v"))
                    "b" -> editor.putBoolean(key, typed.getBoolean("v"))
                    "i" -> editor.putInt(key, typed.getInt("v"))
                    "l" -> editor.putLong(key, typed.getLong("v"))
                    "f" -> editor.putFloat(key, typed.getDouble("v").toFloat())
                    "set" -> {
                        val array = typed.getJSONArray("v")
                        editor.putStringSet(key, (0 until array.length()).map { array.getString(it) }.toSet())
                    }
                }
                values++
            }
            editor.commit()
        }
        val savedFiles = root.optJSONObject("files") ?: JSONObject()
        var restoredFiles = 0
        files.filter { savedFiles.has(it) }.forEach { name ->
            File(app.filesDir, name).writeText(savedFiles.getString(name))
            restoredFiles++
        }
        return Summary(MailRulesStore(app).rules().size, values, restoredFiles)
    }
}
