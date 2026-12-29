package net.thunderbird.feature.navigation.drawer.api.look

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The looks of Mon Courrier. [CLASSIC] is the look the app had before, kept as it was. */
enum class Look(
    val key: String,
    val label: String,
    val description: String,
    /** Square corners and thick icons, with a band of the colour of the category, as in Casiers. Else as Un par un. */
    val isSquare: Boolean = false,
    /** The menu is written in white on the darkest colour, in light mode too. */
    val hasNightMenu: Boolean = false,
) {
    UN_PAR_UN(
        "un_par_un",
        "Un par un",
        "Une carte à la fois : tu réponds, tu ranges, et la suivante arrive.",
        hasNightMenu = true,
    ),
    CASIERS(
        "casiers",
        "Casiers",
        "Un casier de couleur par catégorie, avec le nombre de mails non lus.",
        isSquare = true,
    ),
    JOURNAL(
        "journal",
        "Le journal",
        "Ta boîte en une de journal : le mail important en gros titre, puis les rubriques.",
        isSquare = true,
    ),
    ARRIVEES(
        "arrivees",
        "Arrivées",
        "Un tableau de gare : l'heure, qui arrive, et sur quelle ligne.",
        isSquare = true,
        hasNightMenu = true,
    ),
    FIL(
        "fil_du_jour",
        "Le fil du jour",
        "Tes mails au moment où ils sont arrivés : matin, après-midi, soir, nuit.",
        hasNightMenu = true,
    ),
    BULLES(
        "bulles",
        "Bulles",
        "Les gens d'abord : une bulle par expéditeur, plus grosse s'il t'a beaucoup écrit.",
    ),
    TIMBRES(
        "timbres",
        "Timbres",
        "Un album de timbres : chaque mail est un timbre, oblitéré quand tu l'as lu.",
        isSquare = true,
    ),
    CLASSIC("classique", "Classique", "La liste de mails d'avant, avec les pastilles de tri."),
}

/** A background and the colour of what is written on it. */
@Immutable
data class LookPair(val background: Color, val content: Color)

@Immutable
data class LookColors(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val fill: Color,
    val panel: Color,
    val ink: Color,
    val soft: Color,
    val hair: Color,
    val rule: Color,
    val accent: Color,
    val onAccent: Color,
    val primary: Color,
    val onPrimary: Color,
    val night: Color,
    val onNight: Color,
    val nightLine: Color,
    val back1: Color,
    val back2: Color,
    val categories: Map<String, LookPair>,
    /** Night, morning, afternoon and evening, for Le fil du jour only. */
    val moments: List<LookPair> = emptyList(),
) {
    /** The colours of a mail category, by the name used in `MailCategoryHub`. */
    fun category(key: String?): LookPair = categories[key] ?: LookPair(fill, ink)
}

@Immutable
data class LookPalette(
    val look: Look,
    val key: String,
    val label: String,
    val light: LookColors,
    val dark: LookColors,
)

/** The look and the colour set the person chose. Kept with the other settings of Mon Courrier, so it is backed up. */
object LookStore {
    private const val PREFS = "mon_courrier"
    private const val KEY_LOOK = "look"
    private const val KEY_PALETTE = "look_couleurs_"

    private var prefs: SharedPreferences? = null

    // Classique tant que [init] n'a pas lu le choix : les tests des écrans d'origine ne changent pas.
    var look: Look by mutableStateOf(Look.CLASSIC)
        private set

    private var paletteKeys: Map<Look, String> by mutableStateOf(emptyMap())

    /** The colour set in use, or `null` with the classic look. */
    val palette: LookPalette? get() = paletteOf(look)

    /** Called when the app starts, before any screen. */
    fun init(context: Context) {
        val stored = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = stored
        val key = stored.getString(KEY_LOOK, null)
        look = Look.entries.firstOrNull { it.key == key } ?: Look.UN_PAR_UN
        paletteKeys = Look.entries.mapNotNull { look ->
            stored.getString(KEY_PALETTE + look.key, null)?.let { look to it }
        }.toMap()
    }

    fun palettes(look: Look): List<LookPalette> =
        (lookPalettes + lookPalettesMore).filter { it.look == look }

    fun paletteOf(look: Look): LookPalette? {
        val choices = palettes(look)
        return choices.firstOrNull { it.key == paletteKeys[look] } ?: choices.firstOrNull()
    }

    fun choose(look: Look) {
        this.look = look
        prefs?.edit()?.putString(KEY_LOOK, look.key)?.apply()
    }

    fun choose(palette: LookPalette) {
        paletteKeys = paletteKeys + (palette.look to palette.key)
        prefs?.edit()?.putString(KEY_PALETTE + palette.look.key, palette.key)?.apply()
    }
}

/** The colours of the look in use, or `null` with the classic look. */
@Composable
@ReadOnlyComposable
fun currentLookColors(): LookColors? {
    val palette = LookStore.palette ?: return null
    return if (isSystemInDarkTheme()) palette.dark else palette.light
}
