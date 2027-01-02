package com.fsck.k9.ui.messagelist

import android.database.sqlite.SQLiteDatabase
import com.fsck.k9.FakeLegacyAccount
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LocalStore
import com.fsck.k9.mailstore.LocalStoreProvider
import com.fsck.k9.mailstore.LockableDatabase
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import net.thunderbird.core.android.testing.RobolectricTest
import net.thunderbird.core.preference.GeneralSettingsManager
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import net.thunderbird.feature.mail.message.MessageIdFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module
import org.mockito.Answers
import org.mockito.Mockito

private const val DAY = 86_400_000L
private const val HOUR = 3_600_000L

/**
 * The exam of the whole Assistant: the real code of the app with the real model, on invented mails. Skipped unless
 * EXAMEN_MODELE is set: see tools/modele/LISEZMOI.md. The clock of the machine is set to the day of the mailbox.
 */
class AssistantExam : RobolectricTest() {
    private val account = FakeLegacyAccount.create(
        spamFolderId = folder(3),
        archiveFolderId = folder(4),
        trashFolderId = folder(5),
    ).copy(inboxFolderId = folder(1), sentFolderId = folder(2))

    private fun folder(id: Long) = LegacyFolderIdFactory.of(FakeLegacyAccount.create().id.value, id)

    @Test
    fun `exam of the assistant`() {
        val model = System.getenv("EXAMEN_MODELE")
        assumeTrue(model != null)
        val exam = JSONObject(File(checkNotNull(System.getenv("EXAMEN_SUJET"))).readText())
        val output = File(checkNotNull(System.getenv("EXAMEN_SORTIE")))
        provideApp()
        val now = System.currentTimeMillis()
        val box = exam.getJSONObject("boite")
        val texts = mutableMapOf<String, String>()
        val scams = mutableSetOf<String>()
        val pieces = mutableMapOf<String, FileNote>()
        val named = mutableSetOf<String>()
        val all = box.getJSONArray("mails").objects().mapIndexed { index, json ->
            val item = mail(json, index, now)
            val key = item.messageReference.toIdentityString()
            texts[key] = json.getString("texte")
            if (json.optBoolean("arnaque")) scams += key
            json.optString("piece").takeIf { it.isNotEmpty() }?.let {
                pieces[key] = FileNote(json.optString("fichier").ifEmpty { "document.pdf" }, FileNote.State.READ, it)
            }
            if (AssistantFigures.isSlipName(json.optString("fichier"))) named += key
            item
        }
        val inbox = all.filter { it.folderId == account.inboxFolderId }
        // Le tri de l'IA est déjà fait : chaque expéditeur est dans sa case.
        val rules = MailRulesStore.parse(
            box.getJSONArray("mails").objects().filter { !it.optBoolean("envoye") }
                .map { "de:${it.getString("adresse")} = ${it.getString("categorie")} / ${it.getString("sous")}" }.distinct().joinToString("\n"),
        )
        val engine = Engine(EngineConfig(modelPath = checkNotNull(model), backend = Backend.CPU(), maxNumTokens = 8192, cacheDir = output.parent)).also { it.initialize() }
        val system = AssistantPrompt.build(inbox, rules, "")
        // « Les tiroirs » : comme pendant la charge, le modèle lit toute la boîte avant la première question.
        val filed = if (exam.optBoolean("tiroirs")) fill(engine, all, rules, texts, pieces, scams) else emptyMap()
        val answers = JSONArray()
        exam.getJSONArray("questions").objects().forEach { question ->
            val started = System.nanoTime()
            val memory = AssistantMailFacts.Memory()
            val mailbox = AssistantMailFacts.Mailbox(
                load = { all },
                categoryOf = { MailSorter.sort(it, rules).category },
                holding = { words ->
                    val wanted = words.map { Regex("(^|[^\\p{L}\\p{N}])" + AssistantFigures.pattern(it)) }
                    texts.filterValues { text -> MailRulesStore.normalize(text).let { plain -> wanted.all { it.containsMatchIn(plain) } } }.keys
                },
                texts = { keys -> texts.filterKeys { it in keys } },
                isSent = { it.folderId == account.sentFolderId },
                isSuspicious = { it.messageReference.toIdentityString() in scams },
                cardOf = { item ->
                    val text = "${item.subject}\n${texts[item.messageReference.toIdentityString()]}"
                    MailCard("", MailFacts.amounts(text).take(3), MailFacts.dates(text).take(3), MailFacts.numbers(text).take(3), filed[item.messageReference.toIdentityString()])
                },
                memory = memory,
                files = { AssistantMailFacts.Files(listOfNotNull(pieces[it.messageReference.toIdentityString()]?.text)) },
                notes = { item, _ -> listOfNotNull(pieces[item.messageReference.toIdentityString()]) },
                holdingFiles = { words, onlyHead ->
                    val wanted = words.map { Regex("(^|[^\\p{L}\\p{N}])" + AssistantFigures.pattern(it)) }
                    val mails = all.associate { it.messageReference.toIdentityString() to MailRulesStore.normalize("${it.displayName} ${it.subject}") }
                    pieces.filter { (key, note) ->
                        val plain = MailRulesStore.normalize("${note.name} ${note.text}").let { if (onlyHead) it.cut(note.name.length + 400) else it }
                        wanted.any { it.containsMatchIn(plain) } && wanted.all { it.containsMatchIn(plain) || it.containsMatchIn(mails.getValue(key)) }
                    }.keys
                },
                slips = { named },
                filed = { drawer -> filed.filterValues { it.drawer == drawer }.keys },
                see = { what -> if ("faire" in what) "À faire, repéré dans les mails :\n" + box.getString("a_faire") else "Rien." },
            )
            val trace = JSONArray()
            if (answers.length() == 0) filed.entries.forEachIndexed { index, (_, one) -> trace.put("[tiroir] ${all[index].displayName}, ${all[index].subject} : ${one.told}") }
            val entries = mutableListOf<ChatEntry>()
            var entry = ChatEntry(fromUser = false, text = "")
            var failure = ""
            runCatching {
                engine.createConversation(
                    ConversationConfig(
                        systemInstruction = contentsForModel(system),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                ).use { conversation ->
                    var saidAlone = ""
                    val turns = question.getJSONArray("tours")
                    for (i in 0 until turns.length()) {
                        val said = turns.getString(i)
                        trace.put("[personne] $said")
                        val alone = AssistantAlone.screen(said) ?: if (FileTerms.isAboutFiles(said) && !FileTerms.asksContent(said)) {
                            ChatEntry(fromUser = false, text = "(fouille des pièces jointes)")
                        } else {
                            AssistantAlone.answer(said, mailbox, emptyList())
                        }
                        entry = if (alone != null) {
                            saidAlone = "« $said » : « ${alone.text.cut(400).replace("\n", " ")} »"
                            trace.put("[appli seule] ${alone.text}")
                            alone
                        } else {
                            val help = AssistantAlone.help(said, saidAlone, emptyList())
                            saidAlone = ""
                            val before = mutableListOf<String>()
                            val outcome = AssistantBrain.answer(
                                conversation, said, help + said, inbox, rules, mailbox, entries.lastOrNull()?.text.orEmpty(),
                                onSaid = { before += it },
                            ) { }
                            before.forEach { trace.put("[dit avant] $it") }
                            trace.put("[brut] ${outcome.raw}")
                            outcome.entry
                        }
                        trace.put("[affiché] ${entry.text}")
                        entry.actions.forEach { trace.put("[carte] ${it.title} ${it.problem}") }
                        entries += entry
                    }
                }
            }.onFailure { failure = "${it.javaClass.simpleName} : ${it.message} ${it.stackTrace.take(4).joinToString(" < ")}" }
            val cards = entry.actions.map { card ->
                JSONObject().put("genre", card.kind.name).put("titre", card.title).put("mails", card.mails.joinToString(" | ") { "${it.displayName} ${it.subject}" })
                    .put("nombre", card.mails.size).put("details", card.tool?.details.orEmpty()).put("probleme", card.problem).put("filtre", card.ruleLine.orEmpty())
            }
            answers.put(
                JSONObject().put("n", question.getInt("n")).put("texte", entry.text).put("cartes", JSONArray(cards)).put("choix", JSONArray(entry.choices))
                    .put("erreur", failure).put("lu", memory.readText).put("consignes", system).put("trace", trace)
                    .put("secondes", (System.nanoTime() - started) / 1_000_000_000),
            )
            output.writeText(answers.toString())
        }
        engine.close()
    }

    private fun fill(
        engine: Engine,
        all: List<MessageListItem>,
        rules: List<MailRule>,
        texts: Map<String, String>,
        pieces: Map<String, FileNote>,
        scams: Set<String>,
    ): Map<String, Conclusion> = all.chunked(4).flatMap { batch ->
        val keys = batch.map { it.messageReference.toIdentityString() }
        val files = keys.map { DrawerRules.written(listOfNotNull(pieces[it])) }
        val question = DrawerRules.question(batch.mapIndexed { i, mail -> DrawerRules.describe(mail.displayName.toString(), mail.subject.orEmpty(), texts.getValue(keys[i]), files[i]) })
        val reply = engine.createConversation(
            ConversationConfig(systemInstruction = contentsForModel(DrawerRules.PROMPT), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)),
        ).use { it.sendStreaming(question) { } }
        val said = DrawerRules.parse(reply, batch.size)
        batch.mapIndexed { i, mail ->
            keys[i] to DrawerRules.settle(
                said[i], mail.displayName.toString(), mail.subject.orEmpty(), texts.getValue(keys[i]), files[i], missing = 0,
                isAd = MailSorter.sort(mail, rules).category == MailCategory.PROMO, isScam = keys[i] in scams,
            )
        }
    }.toMap()

    private fun mail(json: JSONObject, index: Int, now: Long) = MessageListItem(
        account = account,
        subject = json.getString("objet"),
        threadCount = 0,
        // Le plus récent d'abord, à l'heure près.
        messageDate = now - json.getInt("il_y_a") * DAY - HOUR / 2 - index * 60_000L,
        internalDate = 0,
        displayName = json.getString("de"),
        displayAddress = Address(json.getString("adresse")),
        displayMessageDateTime = "",
        previewText = json.getString("texte").replace(Regex("\\s+"), " ").take(500),
        isMessageEncrypted = false,
        isRead = json.optBoolean("lu", true),
        isStarred = false,
        isAnswered = false,
        isForwarded = false,
        hasAttachments = json.has("piece"),
        uniqueId = index.toLong(),
        folderId = checkNotNull(if (json.optBoolean("envoye")) account.sentFolderId else account.inboxFolderId),
        messageUid = "mail-$index",
        messageId = MessageIdFactory.create(),
        threadRoot = index.toLong(),
        contactColor = 0,
    )

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    /** The parts of the app around the Assistant: an account that can move mails, with a few folders. */
    private fun provideApp() {
        val db = SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE folders (id INTEGER PRIMARY KEY, name TEXT, local_only INTEGER, type TEXT)")
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY, folder_id INTEGER, uid TEXT, message_id TEXT, deleted INTEGER, empty INTEGER)")
        listOf("INBOX", "Envoyés", "Indésirables", "Archives", "Corbeille", "Travaux", "Famille", "Factures").forEachIndexed { index, name ->
            db.execSQL("INSERT INTO folders VALUES (?, ?, 0, 'regular')", arrayOf<Any>(index + 1, name))
        }
        val database = Mockito.mock(LockableDatabase::class.java) { call ->
            call.arguments.filterIsInstance<LockableDatabase.DbCallback<*>>().firstOrNull()?.doDbWork(db)
        }
        val store = Mockito.mock(LocalStore::class.java) { call -> if (call.method.returnType == LockableDatabase::class.java) database else Answers.RETURNS_DEFAULTS.answer(call) }
        val stores = Mockito.mock(LocalStoreProvider::class.java) { call -> if (call.method.returnType == LocalStore::class.java) store else Answers.RETURNS_DEFAULTS.answer(call) }
        val controller = Mockito.mock(MessagingController::class.java) { call -> if (call.method.returnType == Boolean::class.javaPrimitiveType) true else Answers.RETURNS_DEFAULTS.answer(call) }
        val settings = Mockito.mock(GeneralSettingsManager::class.java, Answers.RETURNS_DEEP_STUBS)
        if (GlobalContext.getOrNull() == null) startKoin { }
        GlobalContext.get().loadModules(
            listOf(
                module {
                    single { stores }
                    single { controller }
                    single { settings }
                },
            ),
        )
    }
}
