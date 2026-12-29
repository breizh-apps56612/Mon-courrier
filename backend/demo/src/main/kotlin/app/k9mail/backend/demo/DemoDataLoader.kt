package app.k9mail.backend.demo

import com.fsck.k9.mail.Message
import com.fsck.k9.mail.internet.MimeMessage
import java.io.InputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import net.thunderbird.components.core.logging.Logger

internal class DemoDataLoader(
    private val logger: Logger,
) {

    @OptIn(ExperimentalSerializationApi::class)
    fun loadFolders(): DemoFolders {
        return getResourceAsStream("/mailbox/contents.json").use { inputStream ->
            Json.decodeFromStream<DemoFolders>(inputStream)
        }
    }

    fun loadMessage(folderServerId: String, messageServerId: String): Message {
        return getResourceAsStream("/mailbox/$folderServerId/$messageServerId.eml").use { inputStream ->
            MimeMessage.parseMimeMessage(withCurrentDates(inputStream), false, logger).apply {
                uid = messageServerId
                // Comme un vrai serveur : la date d'arrivée est celle du mail, pas celle de l'installation.
                sentDate?.let { internalDate = it }
            }
        }
    }

    /**
     * Mon Courrier : « {{JOUR+1}} » devient la date de demain (« 5 janvier 2027 ») et « {{RECU-3}} » la date d'un mail
     * reçu il y a trois jours, pour que les fonctions du jour J et des contrats aient toujours quelque chose à montrer.
     * Ces mails sont datés d'environ cent jours : plus récents, ils pousseraient hors de l'écran ceux que le banc cherche.
     */
    private fun withCurrentDates(input: InputStream): InputStream {
        val bytes = input.readBytes()
        // Les autres mails gardent leurs octets, quel que soit leur encodage.
        if ("{{" !in bytes.toString(Charsets.ISO_8859_1)) return bytes.inputStream()
        val now = ZonedDateTime.now()
        return placeholder.replace(bytes.toString(Charsets.UTF_8)) { match ->
            val date = now.plusDays(match.groupValues[2].toLong())
            if (match.groupValues[1] == "JOUR") {
                "${date.dayOfMonth} ${months[date.monthValue - 1]} ${date.year}"
            } else {
                // Un peu avant maintenant : un mail ne vient jamais du futur.
                DateTimeFormatter.RFC_1123_DATE_TIME.format(date.minusMinutes(2))
            }
        }.toByteArray().inputStream()
    }

    private fun getResourceAsStream(name: String): InputStream {
        return this.javaClass.getResourceAsStream(name) ?: error("Resource '$name' not found")
    }

    private companion object {
        val placeholder = Regex("\\{\\{(JOUR|RECU)([+-]\\d+)\\}\\}")
        val months = listOf(
            "janvier", "février", "mars", "avril", "mai", "juin",
            "juillet", "août", "septembre", "octobre", "novembre", "décembre",
        )
    }
}
