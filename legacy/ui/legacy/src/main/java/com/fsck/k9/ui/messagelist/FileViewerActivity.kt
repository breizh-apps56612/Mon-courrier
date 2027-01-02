package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.mail.internet.MessageExtractor
import com.fsck.k9.mail.internet.MimeMessage
import com.fsck.k9.mail.internet.MimeUtility
import com.fsck.k9.provider.AttachmentTempFileProvider
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.zip.ZipFile
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/**
 * The reader of the app: shows an attachment without leaving the app, whatever its type. Nothing it shows can run a
 * script or reach the Internet. From here the person can ask the AI about the file, see what it read of it, or open it
 * with another app.
 */
class FileViewerActivity : BaseActivity() {
    private sealed interface Shown {
        data object Loading : Shown
        class Pages(val pages: FilePages) : Shown
        class Page(val html: String, val isPaper: Boolean) : Shown
        class Media(val file: File) : Shown
        class Failed(val reason: String) : Shown
    }

    private val themeProvider: FeatureThemeProvider by inject()
    private var shown by mutableStateOf<Shown>(Shown.Loading)
    private var isReported = false
    private val source: Uri by lazy { checkNotNull(intent.data) }
    private val name by lazy { intent.getStringExtra(EXTRA_NAME).orEmpty() }
    private val type by lazy { FileKind.mimeOf(name, intent.getStringExtra(EXTRA_TYPE).orEmpty()) }
    private val reference by lazy { intent.getStringExtra(EXTRA_MAIL).orEmpty() }
    private val folder by lazy { File(cacheDir, "liseuse/${System.identityHashCode(this)}-${System.currentTimeMillis()}") }
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { target -> if (target != null) copyTo(target) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { Screen() }
        }
        Thread { load() }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        (shown as? Shown.Pages)?.let { Thread { it.pages.close() }.start() }
        // La copie du fichier ne reste jamais après la lecture.
        folder.deleteRecursively()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    @Suppress("TooGenericExceptionCaught")
    private fun load() {
        val result = try {
            folder.mkdirs()
            val copy = File(folder, "fichier")
            checkNotNull(contentResolver.openInputStream(source)).use { input -> copy.outputStream().use { input.copyTo(it) } }
            check(copy.length() > 0) { "fichier vide" }
            read(copy)
        } catch (e: Throwable) {
            Log.w(TAG, "liseuse : ${e.javaClass.simpleName}")
            Shown.Failed(
                if (e is SecurityException) {
                    "Ce fichier est protégé par un mot de passe. Une autre appli pourra te le demander."
                } else {
                    "Je n'arrive pas à lire ce fichier : il est peut-être abîmé, ou d'une version que je ne connais pas."
                },
            )
        }
        runOnUiThread {
            if (isDestroyed) {
                (result as? Shown.Pages)?.pages?.close()
                folder.deleteRecursively()
                return@runOnUiThread
            }
            shown = result
            if (result is Shown.Failed) report(isGood = false)
        }
    }

    private fun read(copy: File): Shown = when (FileKind.of(name, type)) {
        FileKind.PDF -> Shown.Pages(PdfPages(copy))
        FileKind.PICTURE -> Shown.Pages(PicturePage(Pictures.load(copy, PICTURE_SIZE) ?: error("image illisible")))
        FileKind.DOCUMENT -> Shown.Page(DocumentReader.html(copy, FileText.extension(name, type)), isPaper = true)
        FileKind.WEB -> Shown.Page(FileText.decode(copy.readBytes()), isPaper = false)
        FileKind.TEXT -> Shown.Page(asText(FileText.decode(copy.readBytes())), isPaper = true)
        FileKind.MAIL -> mail(copy)
        FileKind.ARCHIVE -> Shown.Page(archive(copy), isPaper = true)
        FileKind.MEDIA -> Shown.Media(copy)
        null -> error("type inconnu")
    }

    private fun asText(text: String) = "<pre>${DocumentReader.escape(text.cut(FileText.MAX_CHARS))}</pre>"

    private fun archive(copy: File) = ZipFile(copy).use { zip ->
        val files = zip.entries().asSequence().filter { !it.isDirectory }.take(MAX_LISTED).toList()
        "<p>Ce dossier compressé contient ${files.size} fichier${if (files.size > 1) "s" else ""} :</p><table>" +
            files.joinToString("") { "<tr><td>${DocumentReader.escape(it.name)}</td><td>${sizeLabel(it.size)}</td></tr>" } + "</table>"
    }

    /** A mail sent as a file. */
    private fun mail(copy: File): Shown {
        val message = copy.inputStream().use { MimeMessage.parseMimeMessage(it, true, getLogger()) }
        val head = listOf("De" to message.from.joinToString { it.toString() }, "Objet" to message.subject.orEmpty())
            .joinToString("") { (label, value) -> "<p><b>$label :</b> ${DocumentReader.escape(value)}</p>" }
        val plain = MimeUtility.findFirstPartByMimeType(message, "text/plain")?.let { MessageExtractor(getLogger()).getTextFromPart(it) }
        if (!plain.isNullOrBlank()) return Shown.Page(head + asText(plain), isPaper = true)
        val html = MimeUtility.findFirstPartByMimeType(message, "text/html")?.let { MessageExtractor(getLogger()).getTextFromPart(it) }
        return Shown.Page(head + html.orEmpty(), isPaper = false)
    }

    private fun getLogger(): net.thunderbird.components.core.logging.Logger = org.koin.java.KoinJavaComponent.getKoin().get()

    /** Read by the test bench: the file was really shown, or not. Neither the name nor the content is written. */
    private fun report(isGood: Boolean) {
        if (isReported) return
        isReported = true
        Log.i("BancVisionneuse", "${if (isGood) "OK" else "ECHEC liseuse"} type=$type taille=${File(folder, "fichier").length()} octets dans la liseuse")
    }

    // ---------------------------------------------------------------- L'écran

    @Composable
    private fun Screen() {
        Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (reference.isNotEmpty()) {
                        ToolPill("💬 Demander à l'IA", filled = true) { AssistantActivity.open(this@FileViewerActivity, reference) }
                        ToolPill("📄 Texte lu") { showText() }
                        if (!intent.getBooleanExtra(EXTRA_FROM_MAIL, false)) ToolPill("✉ Mail") { openItsMail() }
                    }
                    ToolPill("💾 Enregistrer") { save.launch(name) }
                    ToolPill("↗ Autre appli") { openElsewhere(Intent.ACTION_VIEW) }
                    ToolPill("📤 Partager") { openElsewhere(Intent.ACTION_SEND) }
                }
                Box(Modifier.weight(1f)) { Content(shown) }
            }
        }
    }

    @Composable
    private fun Content(content: Shown) {
        when (content) {
            Shown.Loading -> TextBodyMedium(text = "J'ouvre le fichier…", color = BoltTheme.colors.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            is Shown.Failed -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextBodyMedium(text = content.reason, color = BoltTheme.colors.onSurface)
                ToolPill("Ouvrir avec une autre appli", filled = true) { openElsewhere(Intent.ACTION_VIEW) }
            }
            is Shown.Pages -> PagesView(content.pages) { report(isGood = true) }
            is Shown.Page -> Web(content)
            is Shown.Media -> Player(content.file)
        }
    }

    @Composable
    private fun Web(page: Shown.Page) {
        val colors = BoltTheme.colors
        fun css(color: Color) = String.format("#%06X", color.toArgb() and 0xFFFFFF)
        val style = "<style>body{background:${css(colors.surface)};color:${css(colors.onSurface)};font-family:sans-serif;font-size:16px;" +
            "line-height:1.45;margin:16px;word-wrap:break-word}p{margin:0 0 .6em}h1,h2,h3,h4{line-height:1.25;margin:.9em 0 .4em}" +
            "table{border-collapse:collapse;margin:.6em 0}td{border:1px solid ${css(colors.outlineVariant)};padding:6px 9px;vertical-align:top}" +
            "td p{margin:0}img{max-width:100%;height:auto}pre{white-space:pre-wrap;font-family:inherit;margin:0}.c{text-align:center}.r{text-align:right}" +
            ".l{margin-left:1.2em}.n{opacity:.6}section{border:1px solid ${css(colors.outlineVariant)};padding:14px;margin:0 0 14px}</style>"
        val head = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    // Un fichier reçu ne doit ni exécuter de programme, ni prévenir son expéditeur qu'il a été ouvert.
                    settings.javaScriptEnabled = false
                    settings.blockNetworkLoads = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            Toast.makeText(context, "Les liens de ce fichier sont bloqués, par prudence.", Toast.LENGTH_SHORT).show()
                            return true
                        }

                        override fun onPageFinished(view: WebView, url: String?) = report(isGood = true)
                    }
                    if (page.isPaper) setBackgroundColor(colors.surface.toArgb())
                    val html = if (page.isPaper) "<!DOCTYPE html><html><head>$head$style</head><body>${page.html}</body></html>" else head + page.html
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
        )
    }

    @Composable
    private fun Player(file: File) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        val controls = MediaController(context)
                        setMediaController(controls)
                        setOnPreparedListener {
                            report(isGood = true)
                            start()
                            controls.show(0)
                        }
                        setOnErrorListener { _, _, _ ->
                            shown = Shown.Failed("Ce son ou cette vidéo ne peut pas être lu ici.")
                            report(isGood = false)
                            true
                        }
                        setVideoPath(file.path)
                    }
                },
                onRelease = { it.stopPlayback() },
            )
        }
    }

    // ---------------------------------------------------------------- Les boutons

    /** What the AI knows of this file: nothing is hidden, and a wrong reading can be seen. */
    private fun showText() {
        Toast.makeText(this, "Je lis le fichier…", Toast.LENGTH_SHORT).show()
        Thread {
            val note = runCatching {
                val mail = LocalMails.loadEverywhere().first { it.messageReference.toIdentityString() == reference }
                val reader = AttachmentFiles(applicationContext)
                val file = reader.read(mail, MailCategory.PEOPLE).first { it.name == name }
                reader.text(file, withPictures = true)
                FileMemory.find(applicationContext, file)
            }.getOrNull()
            val text = when {
                note == null -> "Je n'ai pas pu retrouver ce fichier parmi les mails gardés sur ton téléphone."
                note.state == FileNote.State.READ -> note.text.cut(MAX_SHOWN)
                note.state == FileNote.State.UNREADABLE -> "L'IA ne peut pas lire ce fichier."
                else -> "Je n'ai trouvé aucun texte dans ce fichier."
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                MaterialAlertDialogBuilder(this).setTitle("Ce que l'IA a lu et retenu").setMessage(text).setPositiveButton("Fermer", null).show()
            }
        }.start()
    }

    private fun openItsMail() {
        val mail = MessageReference.parse(reference) ?: return
        startActivity(MessageHomeActivity.actionDisplayMessageIntent(this, mail))
    }

    private fun openElsewhere(action: String) {
        Thread {
            val uri = runCatching {
                AttachmentTempFileProvider.getMimeTypeUri(AttachmentTempFileProvider.createTempUriForContentUri(this, source, name), type)
            }.getOrNull()
            runOnUiThread {
                val intent = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (action == Intent.ACTION_SEND) intent.setType(type).putExtra(Intent.EXTRA_STREAM, uri) else intent.setDataAndType(uri, type)
                try {
                    checkNotNull(uri)
                    startActivity(if (action == Intent.ACTION_SEND) Intent.createChooser(intent, null) else intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "Aucune autre appli ne sait ouvrir ce fichier.", Toast.LENGTH_LONG).show()
                } catch (e: IllegalStateException) {
                    Toast.makeText(this, "Le fichier n'a pas pu être préparé.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun copyTo(target: Uri) {
        Thread {
            val isDone = runCatching {
                checkNotNull(contentResolver.openInputStream(source)).use { input ->
                    checkNotNull(contentResolver.openOutputStream(target, "wt")).use { input.copyTo(it) }
                }
            }.isSuccess
            runOnUiThread { Toast.makeText(this, if (isDone) "Fichier enregistré." else "L'enregistrement a échoué.", Toast.LENGTH_SHORT).show() }
        }.start()
    }

    companion object {
        private const val TAG = "MonCourrier"
        private const val EXTRA_NAME = "nom"
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_MAIL = "mail"
        private const val EXTRA_FROM_MAIL = "depuis_le_mail"
        private const val PICTURE_SIZE = 3_000
        private const val MAX_LISTED = 500
        private const val MAX_SHOWN = 20_000

        /**
         * Shows the attachment at [source], an address of the app. Returns false when only another app can show this
         * type of file. [reference] is the mail that brought it, or null.
         */
        internal fun open(context: Context, source: Uri, name: String?, mime: String?, reference: String?, isFromMail: Boolean): Boolean {
            if (FileKind.of(name.orEmpty(), mime.orEmpty()) == null) return false
            val intent = Intent(context, FileViewerActivity::class.java).setData(source).putExtra(EXTRA_NAME, name.orEmpty())
                .putExtra(EXTRA_TYPE, mime.orEmpty()).putExtra(EXTRA_MAIL, reference.orEmpty()).putExtra(EXTRA_FROM_MAIL, isFromMail)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return true
        }
    }
}
