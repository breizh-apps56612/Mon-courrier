package com.fsck.k9.ui.base

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration

private const val PREFS = "mon_courrier"
private const val KEY_LOOK = "look"

// Les thèmes à angles droits (Look.isSquare) prennent les icônes et les barres de Casiers.
private val squareLooks = setOf("casiers", "journal", "arrivees", "timbres")
private const val LOOK_CLASSIC = "classique"

private const val MCC_CASIERS = 998
private const val MCC_UN_PAR_UN = 997

/**
 * Mon Courrier: gives every screen the icons and widget styles of the look the person chose, without changing the
 * official files. The screens (and only them) are told they run in a made-up "country", so that Android itself picks
 * the files of the `-mcc998` (Casiers and its like) or `-mcc997` (Un par un and its like) folders of app-thunderbird when there is one, and the
 * official file otherwise. Works like [LocaleContextWrapper].
 */
internal class LookContextWrapper(baseContext: Context, private val lookCode: Int) : ContextWrapper(baseContext) {
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        overrideConfiguration.mcc = lookCode
        return super.createConfigurationContext(overrideConfiguration)
    }

    companion object {
        fun wrap(baseContext: Context): Context {
            val look = baseContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LOOK, null)
            val code = when (look) {
                LOOK_CLASSIC -> return baseContext
                in squareLooks -> MCC_CASIERS
                else -> MCC_UN_PAR_UN
            }
            return LookContextWrapper(baseContext, code)
        }
    }
}
