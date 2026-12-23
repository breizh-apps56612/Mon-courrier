package net.thunderbird.feature.widget.message.list

import android.content.Context

/**
 * Which mailbox each widget on the home screen shows: every inbox together, or the inbox of one account.
 * Kept per widget, so two widgets can show two different boxes.
 */
internal object WidgetBoxStore {
    private const val PREFS = "mon_courrier_widget"
    private const val KEY_PREFIX = "box_"

    /** The value used for "every inbox together". */
    const val ALL = ""

    fun get(context: Context, appWidgetId: Int): String =
        prefs(context).getString(KEY_PREFIX + appWidgetId, ALL) ?: ALL

    fun isChosen(context: Context, appWidgetId: Int): Boolean = prefs(context).contains(KEY_PREFIX + appWidgetId)

    fun set(context: Context, appWidgetId: Int, box: String) {
        prefs(context).edit().putString(KEY_PREFIX + appWidgetId, box).apply()
    }

    fun remove(context: Context, appWidgetIds: IntArray) {
        val editor = prefs(context).edit()
        appWidgetIds.forEach { editor.remove(KEY_PREFIX + it) }
        editor.apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
