package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * « Qui est-ce ? » : who sent this mail. Only when the person asks, and only the domain name of the sender (for
 * example edf.fr) leaves the phone: it is looked up on Wikipédia and on the sender's own site. Never the text of the
 * mail, never the address. The AI on the phone then sums up what was found.
 */
object SenderInfoDialog {
    private const val TIMEOUT_MS = 8_000
    private const val MAX_PAGE_BYTES = 300_000
    private const val USER_AGENT = "MonCourrier/1.0 (Android; application de courriel)"
    private val network = Executors.newSingleThreadExecutor()

    // Adresses de particuliers : on ne cherche pas une personne sur le web.
    internal val personalProviders = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr",
        "msn.com", "yahoo.com", "yahoo.fr", "icloud.com", "me.com", "mac.com", "laposte.net", "orange.fr",
        "wanadoo.fr", "free.fr", "sfr.fr", "neuf.fr", "bbox.fr", "numericable.fr", "gmx.fr", "gmx.com", "gmx.de",
        "proton.me", "protonmail.com", "aol.com", "aliceadsl.fr", "club-internet.fr", "yandex.com", "mail.com",
    )

    fun show(context: Context, senderName: String, senderAddress: String) {
        val domain = registrableDomain(senderAddress.substringAfter('@', ""))
        val view = TextView(context).apply {
            setPadding(64, 24, 64, 24)
            textSize = 15f
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(context).apply { addView(view) }
        var open = true
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Qui est-ce ?")
            .setView(scroll)
            .setPositiveButton("Fermer", null)
            .setOnDismissListener { open = false }
            .show()
        val main = Handler(Looper.getMainLooper())
        fun say(text: String) = main.post { if (open) view.text = text }

        if (domain.isBlank()) {
            view.text = "Je ne trouve pas l'adresse de l'expéditeur."
            return
        }
        if (domain in personalProviders) {
            view.text = "$senderName écrit depuis une adresse personnelle ($domain). C'est sans doute un particulier : " +
                "je ne cherche pas les personnes sur le web.\n\nRien n'a été envoyé sur Internet."
            return
        }
        val sent = "Envoyé sur Internet : seulement « $domain », à Wikipédia et au site $domain."
        view.text = "● Je cherche « $domain » sur Wikipédia et sur son site…\n\n$sent"
        network.execute {
            val cached = SenderInfoCache.get(context, domain)
            if (cached == null) {
                AiRegister.add(
                    AiRegister.Kind.ASKED,
                    "« Qui est-ce ? » : « $domain » cherché sur Internet",
                    listOf("Seul ce nom de domaine a été envoyé, à Wikipédia et au site $domain"),
                )
            }
            val sources = cached ?: lookUp(domain).also { SenderInfoCache.put(context, domain, it) }
            if (!open) return@execute
            if (sources.isBlank()) {
                say("Je n'ai rien trouvé sur « $domain ».\n\n$sent")
                return@execute
            }
            if (!MailAi.isModelReady) {
                say("Trouvé sur le web :\n\n$sources\n\n$sent")
                return@execute
            }
            say("● L'IA lit ce qui a été trouvé…\n\n$sent")
            val asker = Any()
            MailAi.takeOver(asker)
            MailAi.runOnAiThread {
                val reply = runCatching {
                    val engine = MailAi.engineForAssistant() ?: error("modèle absent")
                    engine.createConversation(
                        ConversationConfig(
                            systemInstruction = Contents.of(PROMPT),
                            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                        ),
                    ).use { conversation ->
                        conversation.sendStreaming(
                            "Expéditeur : $senderName <adresse en $domain>\n\nTrouvé sur le web :\n$sources",
                        ) { partial -> say(partial.trim() + " ▌") }
                    }
                }
                MailAi.giveBack(asker)
                MailAi.scheduleClose()
                say(
                    reply.fold(
                        onSuccess = { it.trim() },
                        onFailure = { "Trouvé sur le web :\n\n$sources" },
                    ) + "\n\nSources : Wikipédia et le site $domain.\n$sent",
                )
            }
        }
        dialog.setCanceledOnTouchOutside(true)
    }

    /** « notifications.impots.gouv.fr » → « impots.gouv.fr », « mail.amazon.fr » → « amazon.fr ». */
    internal fun registrableDomain(host: String): String {
        val labels = host.lowercase().trim().trimEnd('.').split('.').filter { it.isNotBlank() }
        if (labels.size <= 2) return labels.joinToString(".")
        val secondLevel = labels[labels.size - 2]
        val keep = if (secondLevel in setOf("gouv", "co", "com", "org", "asso", "ac", "gov", "net") &&
            labels.last().length == 2
        ) {
            3
        } else {
            2
        }
        return labels.takeLast(keep).joinToString(".")
    }

    /** What Wikipédia and the site itself say. Empty when nothing was found. */
    private fun lookUp(domain: String): String {
        val parts = mutableListOf<String>()
        runCatching { site(domain) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { parts.add("Site $domain : $it") }
        runCatching { wikipedia(domain) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { parts.add("Wikipédia : $it") }
        return parts.joinToString("\n\n")
    }

    private fun wikipedia(domain: String): String? {
        val query = URLEncoder.encode("\"$domain\"", "UTF-8")
        val search = JSONObject(
            get("https://fr.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch=$query")
                ?: return null,
        )
        val title = search.optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")
            ?.takeIf { it.isNotBlank() } ?: return null
        val page = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
        val summary = JSONObject(get("https://fr.wikipedia.org/api/rest_v1/page/summary/$page") ?: return null)
        val extract = summary.optString("extract").trim()
        return if (extract.isBlank()) null else "« $title » : ${extract.take(900)}"
    }

    private fun site(domain: String): String? {
        val html = get("https://$domain/") ?: get("https://www.$domain/") ?: return null
        fun meta(name: String): String? = Regex(
            """<meta[^>]+(?:name|property)\s*=\s*["']$name["'][^>]*content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        ).find(html)?.groupValues?.get(1)
            ?: Regex(
                """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]*(?:name|property)\s*=\s*["']$name["']""",
                RegexOption.IGNORE_CASE,
            ).find(html)?.groupValues?.get(1)
        val title = Regex("<title[^>]*>([^<]{1,200})</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        val found = listOfNotNull(
            meta("og:site_name")?.let { "nom : $it" },
            title?.let { "titre : $it" },
            (meta("description") ?: meta("og:description"))?.let { "description : $it" },
        ).joinToString(" ; ") { decode(it).replace(Regex("\\s+"), " ").trim() }
        return found.take(700).ifBlank { null }
    }

    private fun decode(text: String): String = text
        .replace("&amp;", "&").replace("&#39;", "'").replace("&apos;", "'").replace("&quot;", "\"")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#[xX]([0-9a-fA-F]+);")) { it.groupValues[1].toIntOrNull(16)?.toChar()?.toString().orEmpty() }
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toIntOrNull()?.toChar()?.toString().orEmpty() }

    private fun get(address: String): String? {
        var url = URL(address)
        repeat(4) {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9")
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val next = connection.getHeaderField("Location") ?: return null
                    url = URL(url, next)
                    // Seulement en https, pour ne rien envoyer en clair.
                    if (url.protocol != "https") return null
                    return@repeat
                }
                if (code !in 200..299) return null
                val bytes = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (out.size() < MAX_PAGE_BYTES) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                return String(bytes, Charsets.UTF_8)
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    private val PROMPT = """
        Tu expliques en français, simplement, qui a envoyé un mail, à partir de ce qui a été trouvé sur le web.
        Écris trois à cinq phrases : qui c'est (entreprise, organisme, service), ce qu'il fait, et pourquoi il écrit
        sans doute (facture, livraison, publicité, compte…).
        Si ce qui a été trouvé ne parle pas vraiment de cet expéditeur, dis-le franchement au lieu d'inventer.
        N'invente aucune information absente du texte fourni. Pas de titre, pas de markdown.
    """.trimIndent()
}

/** Keeps what was found for each domain, so the same sender is not looked up twice. */
internal object SenderInfoCache {
    private const val PREFS = "mon_courrier_qui"
    private const val MAX_AGE_MS = 30L * 24 * 3600 * 1000

    fun get(context: Context, domain: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = prefs.getLong("t:$domain", 0)
        if (System.currentTimeMillis() - at > MAX_AGE_MS) return null
        return prefs.getString("v:$domain", null)?.takeIf { it.isNotBlank() }
    }

    fun put(context: Context, domain: String, value: String) {
        if (value.isBlank()) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("v:$domain", value)
            .putLong("t:$domain", System.currentTimeMillis())
            .apply()
    }
}
