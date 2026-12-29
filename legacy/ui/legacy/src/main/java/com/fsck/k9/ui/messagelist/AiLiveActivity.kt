package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import kotlinx.coroutines.delay
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** The parts of the screen of the AI. */
internal enum class AiTab(val label: String) {
    LIVE("En direct"),
    REGISTER("Registre"),
    MEASURE("Mesures"),
    HOW("Comment ça marche"),
}

/**
 * Everything the AI does, in one screen: what it is doing right now (the mails it is reading, the answer it is writing
 * word by word, each decision), the register of what it did, and how it works. Everything stays on the phone.
 */
class AiLiveActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val tab = mutableStateOf(AiTab.LIVE)
    private var isShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Ce que fait l'IA"
        tab.value = savedInstanceState?.getString(EXTRA_TAB)?.let(AiTab::valueOf)
            ?: intent.getStringExtra(EXTRA_TAB)?.let(AiTab::valueOf) ?: AiTab.LIVE
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(com.fsck.k9.ui.R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare l'IA.
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { AiScreen(tab.value, ::showTab) }
        }
    }

    override fun onStart() {
        super.onStart()
        isShown = true
        showTab(tab.value)
    }

    override fun onStop() {
        isShown = false
        MailAi.unwatch(this)
        AiMeasure.stop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_TAB, tab.value.name)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        MailAi.onUserActive()
    }

    /** The AI works under the eyes of the person only in « En direct » : elsewhere it leaves the screen smooth. */
    private fun showTab(chosen: AiTab) {
        tab.value = chosen
        if (chosen != AiTab.MEASURE) AiMeasure.stop()
        if (chosen == AiTab.LIVE && isShown) MailAi.watch(this) else MailAi.unwatch(this)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private const val EXTRA_TAB = "onglet"

        internal fun open(context: Context, tab: AiTab) {
            context.startActivity(
                Intent(context, AiLiveActivity::class.java).putExtra(EXTRA_TAB, tab.name),
            )
        }
    }
}

@Composable
private fun AiScreen(tab: AiTab, onTab: (AiTab) -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiTab.entries.forEach { ToolPill(it.label, filled = it == tab) { onTab(it) } }
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    AiTab.LIVE -> AiLiveScreen()
                    AiTab.REGISTER -> AiRegisterScreen()
                    AiTab.MEASURE -> AiMeasureScreen()
                    AiTab.HOW -> AiHowScreen()
                }
            }
        }
    }
}

@Composable
private fun AiLiveScreen() {
    val state by AiLive.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    // Relu deux fois par seconde : ces chiffres viennent de l'IA, pas de l'état en direct.
    val waiting = remember(now) { MailAi.waitingCount }
    val sorted = remember(state.batchesDone, now / 5_000) { MailAi.sortedBySub() }
    val totalSorted = sorted.values.sumOf { it.values.sum() }

    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { PhaseCard(state, now, waiting) }
            item { Steps(state) }
            item { Counters(totalSorted, waiting, state) }
            if (state.batch.isNotEmpty()) {
                item { ToolHeading("Mails du lot en cours") }
                items(state.batch) { item -> BatchRow(item) }
            }
            if (state.stream.isNotBlank()) {
                item { ToolHeading("Ce que l'IA écrit, mot à mot") }
                item { StreamBox(state.stream, writing = state.phase == AiLive.Phase.WRITING) }
            }
            if (sorted.isNotEmpty()) {
                item { ToolHeading("Ce que l'IA a rangé ($totalSorted mails)") }
                item { CategoryChart(sorted) }
            }
            if (state.recent.isNotEmpty()) {
                item { ToolHeading("Dernières décisions") }
                items(state.recent) { decision -> DecisionRow(decision, now) }
            }
            item {
                TextBodySmall(
                    text = "Tout se passe sur ton téléphone : rien n'est envoyé sur Internet. Ce que l'IA a " +
                        "fait avant est dans l'onglet « Registre ».",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun PhaseCard(state: AiLive.State, now: Long, waiting: Int) {
    val seconds = if (state.batchStarted > 0) (now - state.batchStarted) / 1000 else 0
    val (icon, title, detail) = when (state.phase) {
        AiLive.Phase.LOADING -> Triple(
            "📦",
            "Chargement du modèle en mémoire",
            (if (MailAi.isStrongUsed) "Quelques secondes." else "Environ 2,5 Go à charger, quelques secondes.") +
                " La première fois peut être plus longue.",
        )
        AiLive.Phase.READING -> Triple(
            "👀",
            "Lecture de ${state.batch.size} mails",
            "L'IA lit l'expéditeur, l'objet et le début du texte… $seconds s",
        )
        AiLive.Phase.WRITING -> {
            val writingMs = (now - state.firstTokenAt).coerceAtLeast(1)
            val speed = state.stream.length * 1000 / writingMs
            Triple("✍️", "L'IA écrit ses réponses", "$speed caractères par seconde · $seconds s pour ce lot")
        }
        // Cet écran ouvert, le tri ne s'arrête plus que pour une réponse demandée à l'IA.
        AiLive.Phase.PAUSED -> Triple("⏸", "En pause", "L'IA termine une réponse demandée. Le tri reprend juste après.")
        AiLive.Phase.IDLE -> if (!MailAi.isActive) {
            Triple("💤", "IA désactivée", "Installe-la ou active-la dans Menu > L'IA.")
        } else if (waiting > 0) {
            Triple("⏳", "Prête à trier", "$waiting mails attendent leur tour.")
        } else {
            Triple("✅", "Rien à trier pour l'instant", "Les mails affichés sont tous rangés. Les nouveaux arriveront ici.")
        }
    }
    val active = state.phase in setOf(AiLive.Phase.LOADING, AiLive.Phase.READING, AiLive.Phase.WRITING)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(18.dp))
            .background(if (active && LookStore.look == Look.CLASSIC) BoltTheme.colors.primaryContainer else BoltTheme.colors.surfaceContainerHigh)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (active) Pulse(BoltTheme.colors.primary)
            ToolEmoji(icon)
        }
        Column(modifier = Modifier.weight(1f)) {
            TextLabelLarge(text = title)
            TextBodySmall(text = detail, color = BoltTheme.colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun Pulse(color: Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha",
    )
    Box(modifier = Modifier.size(44.dp).alpha(alpha).clip(CircleShape).background(color))
}

/** The three steps of a batch, the current one highlighted. */
@Composable
private fun Steps(state: AiLive.State) {
    val current = when (state.phase) {
        AiLive.Phase.LOADING -> 0
        AiLive.Phase.READING -> 1
        AiLive.Phase.WRITING -> 2
        else -> -1
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("1. Charger", "2. Lire", "3. Ranger").forEachIndexed { index, label ->
            val done = current > index
            val on = current == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(lookShape(10.dp))
                    .background(
                        when {
                            on -> BoltTheme.colors.primary
                            done -> BoltTheme.colors.primary.copy(alpha = 0.35f)
                            else -> BoltTheme.colors.surfaceContainerHighest
                        },
                    )
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                TextBodySmall(text = label, color = if (on) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurface)
            }
        }
    }
}

@Composable
private fun Counters(totalSorted: Int, waiting: Int, state: AiLive.State) {
    val perMail = if (state.mailsDone > 0) state.busyMs / state.mailsDone / 100 / 10.0 else null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Triés par l'IA", totalSorted.toString(), Modifier.weight(1f))
            Stat("En attente", waiting.toString(), Modifier.weight(1f))
            Stat("Par mail", perMail?.let { "${"%.1f".format(it)} s" } ?: "–", Modifier.weight(1f))
        }
        val total = totalSorted + waiting
        if (total > 0) {
            Bar(fraction = totalSorted.toFloat() / total, color = BoltTheme.colors.primary)
            TextBodySmall(
                text = "${totalSorted * 100 / total} % des mails vus sont rangés par l'IA" +
                    if (state.lastLoadMs > 0) {
                        " · modèle chargé en " + (if (state.lastLoadMs < 1000) "moins d'une seconde" else "${state.lastLoadMs / 1000} s") +
                            when (MailAi.backendName) {
                                "GPU" -> " sur la puce graphique"
                                "CPU" -> " sur le processeur"
                                else -> ""
                            }
                    } else {
                        ""
                    },
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(lookShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(vertical = 10.dp, horizontal = 12.dp),
    ) {
        TextTitleMedium(text = value)
        TextBodySmall(text = label, color = BoltTheme.colors.onSurfaceVariant)
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(lookShape(5.dp))
            .background(BoltTheme.colors.surfaceContainerHighest),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(10.dp)
                .clip(lookShape(5.dp))
                .background(color),
        )
    }
}

@Composable
private fun BatchRow(item: AiLive.Item) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolEmoji(if (item.result == null) "⏳" else "✓")
        Column(modifier = Modifier.weight(1f)) {
            TextBodyMedium(text = item.who.cut(40), maxLines = 1)
            TextBodySmall(text = item.subject.cut(70), color = BoltTheme.colors.onSurfaceVariant, maxLines = 1)
        }
        item.result?.let { SortTag(it) }
    }
}

@Composable
private fun SortTag(sort: MailSort) {
    Box(
        modifier = Modifier
            .clip(lookShape(999.dp))
            .background(categoryColor(sort.category).copy(alpha = 0.22f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        TextBodySmall(text = ("${sort.category.label} › ${sort.sub}" + if (sort.detail.isBlank()) "" else " › ${sort.detail}").cut(48), maxLines = 1)
    }
}

@Composable
private fun StreamBox(text: String, writing: Boolean) {
    val cursor = if (writing) "▌" else ""
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(12.dp))
            .background(BoltTheme.colors.surfaceContainerHighest)
            .padding(12.dp),
    ) {
        TextBodySmall(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(text.takeLast(1_500) + cursor) }
            },
        )
    }
}

/** One bar per category, cut in sub-filters, for everything the AI sorted. */
@Composable
private fun CategoryChart(sorted: Map<MailCategory, Map<String, Int>>) {
    val max = sorted.values.maxOf { it.values.sum() }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MailCategory.entries.filter { sorted.containsKey(it) }.forEach { category ->
            val subs = sorted.getValue(category).entries.sortedByDescending { it.value }
            val count = subs.sumOf { it.value }
            val color = categoryColor(category)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextLabelLarge(text = category.label, modifier = Modifier.weight(1f))
                    TextLabelLarge(text = count.toString())
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth(count.toFloat() / max)
                        .height(14.dp)
                        .clip(lookShape(7.dp)),
                ) {
                    subs.forEachIndexed { index, (_, n) ->
                        Box(
                            modifier = Modifier
                                .weight(n.toFloat())
                                .height(14.dp)
                                .background(color.copy(alpha = 1f - 0.6f * index / subs.size.coerceAtLeast(1))),
                        )
                        if (index < subs.lastIndex) Spacer(Modifier.width(2.dp))
                    }
                }
                TextBodySmall(
                    text = subs.take(4).joinToString(" · ") { "${it.key} ${it.value}" } +
                        if (subs.size > 4) " · …" else "",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DecisionRow(decision: AiLive.Decision, now: Long) {
    val ago = (now - decision.at) / 1000
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(categoryColor(decision.sort.category)))
        Column(modifier = Modifier.weight(1f)) {
            TextBodyMedium(text = decision.who.cut(40), maxLines = 1)
            TextBodySmall(
                text = "${decision.sort.category.label} › ${decision.sort.sub}" +
                    (if (decision.sort.detail.isBlank()) "" else " › ${decision.sort.detail}") + " · " +
                    if (ago < 60) "il y a $ago s" else "il y a ${ago / 60} min",
                color = BoltTheme.colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun categoryColor(category: MailCategory): Color = lookTint(category, Color.Unspecified to classicColor(category)).second

private fun classicColor(category: MailCategory): Color = when (category) {
    MailCategory.PARCELS -> Color(0xFFE08A1E)
    MailCategory.BANK -> Color(0xFF2E7D6B)
    MailCategory.SERVICES -> Color(0xFF546E7A)
    MailCategory.SOCIAL -> Color(0xFF3F6FD8)
    MailCategory.PROMO -> Color(0xFFC2477A)
    MailCategory.PEOPLE -> Color(0xFF7A5BC7)
}
