package com.fsck.k9.ui.messagelist

/**
 * Finds the login code a mail brings (« 482913 »), and nothing else: no promo code, no postcode, no parcel code. No
 * Android code here, so it can be tested. Done by words and not by the AI: the code must be in the notification at once.
 */
internal object CodeRules {
    private const val KIND =
        "(?:verification|securite|confirmation|connexion|validation|authentification|identification|activation|acces|" +
            "a usage unique|usage unique|temporaire|unique|verifier|connecter)"
    private const val DIGITS = "\\d{3}[ -]\\d{3}|\\d{4,8}"
    private const val END = "(?![\\d%€/:]|[.,]\\d| ?(?:€|eur|%)| \\d)"

    private val login = Regex(
        "\\bcodes? (?:[a-z]+ ){0,2}(?:de |d.)?$KIND|\\b(?:verification|security|login|sign-?in|access|one-time|confirmation) code|" +
            "\\botp\\b|\\bpasscode\\b|mot de passe (?:a usage )?(?:unique|temporaire)|\\bcode steam|" +
            "(?:connecter|connexion|identifier|verifier)[^.\\n]{0,80}\\bcode\\b|\\bcode\\b[^.\\n]{0,60}(?:te |vous |se )?(?:connecter|identifier)",
    )
    private val other = Regex("code (?:promo|postal|de reduction|avantage|barre|client|cadeau|parrain|de retrait|de collecte|imb|naf|iban)")

    private val after = Regex("\\bcode\\b[^\\d.!?\\n]{0,70}[:.]?\\s{0,8}(?:[a-z]-)?($DIGITS)$END")
    private val before = Regex("(?<![\\d.,/])($DIGITS) (?:est|is) (?:votre|ton|le|your|the)\\b[^.\\n]{0,40}\\bcode\\b")
    private val alone = Regex("(?m)^[ \\t*]*(?:[a-z]-)?($DIGITS)[ \\t*]*$")
    private val six = Regex("(?<![\\d.,/+-])(?:\\d{6}|\\d{3} \\d{3})(?![\\d%€/]|[.,]\\d| ?(?:€|eur)| \\d)")
    private val numbered = Regex("(?:n°|no|numero|commande|dossier|reference|ref|client|facture|compte|contrat|tel)[ .:n°]{0,4}$")
    private val letters = Regex("(?m)^[ \\t*]*((?=[A-Z0-9]*\\d)(?=[A-Z0-9]*[A-Z])[A-Z0-9]{5,8})[ \\t*]*$")

    /** The code as it must be typed, without spaces, or null. */
    fun find(subject: String, text: String): String? {
        val own = subject + "\n" + TodoRules.ownText(text)
        val plain = TodoRules.plain(own)
        if (!login.containsMatchIn(plain) || other.containsMatchIn(plain)) return null
        val digits = before.find(plain)?.groupValues?.get(1)
            ?: after.findAll(plain).map { it.groupValues[1] }.firstOrNull(::isCode)
            ?: alone.findAll(plain).map { it.groupValues[1] }.firstOrNull(::isCode)
            ?: onlySix(plain)
        return digits?.filter { it.isDigit() } ?: letters.find(own)?.groupValues?.get(1)
    }

    /** « 2027 » alone is a year. */
    private fun isCode(value: String) = !Regex("20[2-4]\\d").matches(value)

    /** The mail holds one number of six digits, and it is not the number of an order or of a customer. */
    private fun onlySix(plain: String): String? = six.findAll(plain)
        .filter { !numbered.containsMatchIn(plain.substring((it.range.first - NEAR).coerceAtLeast(0), it.range.first)) }
        .map { m -> m.value.filter { it.isDigit() } }.distinct().toList().singleOrNull()

    /** « 482 913 »: easier to read out loud. */
    fun spaced(code: String): String = if (code.length == 6 && code.all { it.isDigit() }) "${code.take(3)} ${code.drop(3)}" else code

    private const val NEAR = 16
}
