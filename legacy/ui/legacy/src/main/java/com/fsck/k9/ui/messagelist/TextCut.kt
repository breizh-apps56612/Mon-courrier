package com.fsck.k9.ui.messagelist

/**
 * Les [max] premiers caractères d'un texte montré à l'écran, sans couper un emoji. Un emoji tient sur deux caractères :
 * avec take(), une coupe au milieu affiche « � », et les lecteurs d'écran peuvent buter dessus.
 */
internal fun String.cut(max: Int): String {
    val isInsideEmoji = max in 1 until length && this[max - 1].isHighSurrogate() && this[max].isLowSurrogate()
    return take(if (isInsideEmoji) max - 1 else max)
}
