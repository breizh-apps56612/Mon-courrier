package net.thunderbird.feature.widget.message.list

import android.content.Context

/**
 * Which mailbox each widget on the home screen shows: every inbox together, or the inbox of one account.
 * Kept per widget, so two widgets can show two different boxes.
 */
internal object WidgetBoxStore {
    private const val PREFS = "mon_courrier_widget"
    private const val KEY_PREFIX = "box_"
    private const val MODE_PREFIX = "mode_"

    /** The value used for "every inbox together". */
    const val ALL = ""

    fun get(context: Context, appWidgetId: Int): String =
        prefs(context).getString(KEY_PREFIX + appWidgetId, ALL) ?: ALL

    fun isChosen(context: Context, appWidgetId: Int): Boolean = prefs(context).contains(KEY_PREFIX + appWidgetId)

    fun set(context: Context, appWidgetId: Int, box: String) {
        prefs(context).edit().putString(KEY_PREFIX + appWidgetId, box).apply()
    }

    /** The look of the widget; kept after an update of the app. The widget of before by default. */
    fun mode(context: Context, appWidgetId: Int): WidgetMode =
        prefs(context).getString(MODE_PREFIX + appWidgetId, null)
            ?.let { name -> WidgetMode.entries.firstOrNull { it.name == name } } ?: WidgetMode.THEME

    fun setMode(context: Context, appWidgetId: Int, mode: WidgetMode) {
        prefs(context).edit().putString(MODE_PREFIX + appWidgetId, mode.name).apply()
    }

    fun remove(context: Context, appWidgetIds: IntArray) {
        val editor = prefs(context).edit()
        appWidgetIds.forEach {
            editor.remove(KEY_PREFIX + it)
            editor.remove(MODE_PREFIX + it)
        }
        editor.apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** The looks of the widget, switched by the « ⇆ » button of its header. */
internal enum class WidgetMode(val label: String) {
    /** The widget of before, in the colours of the app's theme. */
    THEME("Widget d'avant"),
    WORD_OF_THE_DAY("Mot du jour"),
    MOSAIC("Mosaïque"),
    ;

    val next: WidgetMode get() = entries[(ordinal + 1) % entries.size]
}
