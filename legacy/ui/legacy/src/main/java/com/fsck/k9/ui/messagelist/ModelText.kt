package com.fsck.k9.ui.messagelist

import com.google.ai.edge.litertlm.Contents

/**
 * Le texte tel que le moteur de l'IA l'accepte. Un emoji tient sur deux caractères : un objet de mail coupé au milieu
 * d'un emoji laisse une moitié que le moteur ne sait pas lire, et il arrête alors toute l'appli (SIGABRT). Les emojis
 * sont donc retirés de tout ce que l'IA reçoit ; ils ne changent rien au sens d'un mail.
 */
internal fun String.forModel(): String = if (none { it.isSurrogate() }) this else filterNot { it.isSurrogate() }

/** À utiliser à la place de Contents.of, partout. */
internal fun contentsForModel(text: String): Contents = Contents.of(text.forModel())

/** Les [count] premiers caractères, sans laisser la moitié d'un emoji à la fin. Pour tout texte montré ou enregistré. */
internal fun String.cut(count: Int): String {
    val start = take(count)
    return if (start.isNotEmpty() && start.length < length && start.last().isHighSurrogate()) start.dropLast(1) else start
}
