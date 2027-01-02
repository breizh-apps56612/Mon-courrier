package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import net.thunderbird.core.android.testing.RobolectricTest
import org.junit.Test

/** What the app reads in the attachments, and the questions about them. */
class AssistantFilesTest : RobolectricTest() {
    private fun file(vararg parts: Pair<String, String>) = File.createTempFile("piece", ".zip").also { file ->
        file.deleteOnExit()
        ZipOutputStream(file.outputStream()).use { zip ->
            parts.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write("""<?xml version="1.0" encoding="UTF-8"?>$text""".toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test
    fun `a Word document keeps its table and its accents`() {
        val w = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main""""
        val cells = listOf("NET PAYÉ", "1 744,10").joinToString("") { "<w:tc><w:p><w:r><w:t>$it</w:t></w:r></w:p></w:tc>" }
        val word = file("word/document.xml" to "<w:document $w><w:body><w:p><w:r><w:t>Bulletin &lt;b&gt;</w:t></w:r></w:p><w:tbl><w:tr>$cells</w:tr></w:tbl></w:body></w:document>")
        val html = DocumentReader.html(word, "docx")
        assertThat(html).contains("<td")
        assertThat(html).contains("&lt;b&gt;")
        assertThat(DocumentReader.text(word, "docx").replace(Regex("\\s+"), " ")).contains("NET PAYÉ")
        assertThat(DocumentReader.text(word, "docx")).contains("1 744,10")
    }

    @Test
    fun `the kind of a file comes from its name, else from its type`() {
        assertThat(listOf("a.PDF" to "application/octet-stream", "photo" to "image/jpeg", "b.xlsx" to "", "vieux.doc" to "application/msword").map { FileKind.of(it.first, it.second) })
            .containsExactly(FileKind.PDF, FileKind.PICTURE, FileKind.DOCUMENT, null)
    }

    @Test
    fun `a question about what a document says is not a search of files`() {
        val content = listOf("que dit le PDF de la mairie ?", "résume la pièce jointe", "trouve les PDF de juin", "quels fichiers parlent de juin 2006 ?", "tu peux pas fouiller en pièce jointe ?")
        assertThat(content.map { FileTerms.asksContent(it) }).containsExactly(true, true, false, false, false)
    }

    @Test
    fun `the AI is told what could not be read`() {
        val notes = listOf(
            FileNote("bail.pdf", FileNote.State.READ, "Loyer : 612 €"),
            FileNote("coffre.pdf", FileNote.State.UNREADABLE),
            FileNote("gros.pdf", FileNote.State.AWAY),
        )
        val told = FileNoteRules.told(notes, listOf("loyer"), 1_000).lines()
        assertThat(told[0]).isEqualTo("Pièce jointe « bail.pdf » : Loyer : 612 €")
        assertThat(told[1]).contains("impossible à lire")
        assertThat(told[2]).contains("serveur")
        assertThat(FileNoteRules.recognised("~ x4 |", 90, 50)).isEqualTo("")
        assertThat(told[0]).doesNotContain("serveur")
    }
}
