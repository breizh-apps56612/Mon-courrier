package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** « Les dossiers de ta vie »: the mails and the files of each part of life. See [LifeFolders]. */
class LifeFoldersActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val attachments by lazy { AttachmentFiles(this) }
    private var opened by mutableStateOf<LifeTheme?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = TITLE
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare le tri et l'IA.
        MailInsight.init(this)
        LifeFolders.refresh(this, now = true)
        val asked = savedInstanceState?.getString(EXTRA_THEME) ?: intent.getStringExtra(EXTRA_THEME)
        show(LifeTheme.entries.firstOrNull { it.name == asked })
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
                    val theme = opened
                    val folders = LifeFolders.folders
                    if (theme == null) {
                        FolderList(folders)
                    } else {
                        BackHandler { show(null) }
                        FolderScreen(theme, folders?.firstOrNull { it.theme == theme }, isReady = folders != null)
                    }
                }
            }
        }
    }

    private fun show(theme: LifeTheme?) {
        opened = theme
        title = theme?.label ?: TITLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_THEME, opened?.name)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        MailAi.onUserActive()
    }

    override fun onSupportNavigateUp(): Boolean {
        if (opened != null) show(null) else finish()
        return true
    }

    @Composable
    private fun Note(text: String) = TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)

    @Composable
    private fun FolderList(folders: List<LifeFolders.Folder>?) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val left = LifeFolders.left
                val state = when {
                    folders == null -> "Lecture de tes mails…"
                    folders.isEmpty() -> "Aucun mail de voiture, de santé, d'école ou de logement trouvé pour l'instant."
                    else -> "Tes mails et leurs fichiers, réunis par sujet. Rien n'est déplacé dans ta boîte."
                }
                val ai = when {
                    !MailAi.isActive -> "L'IA n'est pas active : seuls les mots des mails choisissent le dossier."
                    left > 0 -> "L'IA doit encore regarder $left mails, quand tu ne touches pas l'écran et pendant la charge."
                    else -> "Rangé par l'IA de ton téléphone. Elle peut se tromper : tu peux sortir un mail d'un dossier."
                }
                Note("$state\n$ai")
            }
            items(folders.orEmpty(), key = { it.theme.name }) { folder ->
                val files = folder.mails.count { it.hasAttachments }
                val count = "${folder.mails.size} mail${if (folder.mails.size > 1) "s" else ""}" +
                    if (files > 0) ", dont $files avec un fichier" else ""
                ToolCard("${folder.theme.emoji} ${folder.theme.label}", listOf(folder.story, count).filter { it.isNotBlank() }.joinToString("\n")) {
                    show(folder.theme)
                }
            }
        }
    }

    @Composable
    private fun FolderScreen(theme: LifeTheme, folder: LifeFolders.Folder?, isReady: Boolean) {
        val mails = folder?.mails.orEmpty()
        var files by remember(theme) { mutableStateOf<List<AttachmentFile>?>(null) }
        val withFiles = mails.filter { it.hasAttachments }.take(MAX_FILE_MAILS)
        LaunchedEffect(theme, withFiles.map { it.messageReference.toIdentityString() }) {
            files = withContext(Dispatchers.IO) {
                val rules = MailRulesStore(this@LifeFoldersActivity).rules()
                withFiles.flatMap { attachments.read(it, MailSorter.sort(it, rules).category) }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                when {
                    folder == null -> Note(if (isReady) "Ce dossier est vide." else "Lecture de tes mails…")
                    folder.story.isNotBlank() -> AiTile("Où en est ce dossier, écrit par l'IA", folder.story, emptyList())
                    MailAi.isActive -> Note("L'IA n'a pas encore raconté ce dossier.")
                    else -> Note("L'IA n'est pas active : elle ne raconte pas ce dossier.")
                }
            }
            val shown = files.orEmpty()
            if (shown.isNotEmpty()) {
                item { ToolHeading("📎 Fichiers (${shown.size})") }
                items(shown, key = { "f${it.mail.messageReference.toIdentityString()}/${it.partId}" }) { file ->
                    ToolCard(
                        "${file.kind.label.substringBefore(' ')} ${file.name}",
                        listOf(file.mail.displayName.toString(), sizeLabel(file.size)).filter { it.isNotBlank() }.joinToString(" · "),
                    ) { attachments.open(file) }
                }
            }
            if (mails.isNotEmpty()) item { ToolHeading("✉️ Mails (${mails.size})") }
            items(mails, key = { "m${it.messageReference.toIdentityString()}" }) { mail ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MailRow(mail, MailInsight.sentence(mail.messageReference.toIdentityString()).orEmpty()) { openMail(this@LifeFoldersActivity, mail) }
                    ToolPill("Sortir du dossier") {
                        LifeFolders.takeOut(theme, mail)
                        Toast.makeText(this@LifeFoldersActivity, "Sorti du dossier. Le mail reste dans ta boîte.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            val removed = folder?.removed ?: 0
            if (removed > 0) item { ToolPill("Remettre ce que j'ai sorti ($removed)") { LifeFolders.putBack(theme) } }
        }
    }

    internal companion object {
        private const val TITLE = "Les dossiers de ta vie"
        private const val EXTRA_THEME = "dossier"
        private const val MAX_FILE_MAILS = 60

        /** Opens the list of the folders, or [theme] at once. */
        fun open(context: Context, theme: LifeTheme? = null) =
            context.startActivity(Intent(context, LifeFoldersActivity::class.java).putExtra(EXTRA_THEME, theme?.name))
    }
}
