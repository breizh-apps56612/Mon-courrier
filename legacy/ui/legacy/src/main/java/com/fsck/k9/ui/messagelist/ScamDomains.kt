package com.fsck.k9.ui.messagelist

import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream

/** The public lists of fraudulent domains that the app keeps on the phone. */
internal enum class ScamSource(val label: String, val points: Int, val certainty: String) {
    RED_FLAG("Red Flag Domains", 3, "un domaine français récent et probablement malveillant"),
    PHISHING("Phishing.Database", 5, "un domaine déjà signalé pour vol de données"),
}

/**
 * A set of domains, kept as sorted numbers: 400 000 domains take 3 MB instead of about 40 MB as texts.
 */
internal class ScamDomains private constructor(private val hashes: LongArray) {
    val size: Int get() = hashes.size

    /** The entry that covers [host]: the host itself or one of its parent domains (« a.b.fr », then « b.fr »). */
    fun entryFor(host: String): String? {
        var name = host.lowercase().trimEnd('.')
        while (name.contains('.')) {
            if (hashes.binarySearch(hash(name)) >= 0) return name
            name = name.substringAfter('.')
        }
        return null
    }

    fun write(out: DataOutputStream) {
        out.writeInt(hashes.size)
        hashes.forEach { out.writeLong(it) }
        out.flush()
    }

    companion object {
        private const val FNV_START = -0x340d631b7bdddcdbL
        private const val FNV_PRIME = 0x100000001b3L
        private const val MAX_DOMAINS = 3_000_000
        private const val FIRST_SIZE = 65_536
        private val domain = Regex("[a-z0-9_-]+(?:\\.[a-z0-9_-]+)+")
        val empty = ScamDomains(LongArray(0))

        private fun hash(text: String): Long {
            var value = FNV_START
            for (c in text) value = (value xor c.code.toLong()) * FNV_PRIME
            return value
        }

        /** Reads one domain per line. Notes (`#`) and lines that are not a domain are left out. */
        fun parse(readers: List<BufferedReader>): ScamDomains {
            var found = LongArray(FIRST_SIZE)
            var count = 0
            readers.forEach { reader ->
                reader.forEachLine { raw ->
                    val line = raw.trim().lowercase()
                    if (count < MAX_DOMAINS && domain.matches(line)) {
                        if (count == found.size) found = found.copyOf(count * 2)
                        found[count++] = hash(line)
                    }
                }
            }
            found = found.copyOf(count)
            found.sort()
            var kept = 0
            for (i in found.indices) if (i == 0 || found[i] != found[i - 1]) found[kept++] = found[i]
            return ScamDomains(found.copyOf(kept))
        }

        fun read(input: DataInputStream): ScamDomains {
            val size = input.readInt()
            require(size in 0..MAX_DOMAINS)
            return ScamDomains(LongArray(size) { input.readLong() })
        }
    }
}
