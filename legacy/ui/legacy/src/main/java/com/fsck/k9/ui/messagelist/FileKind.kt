package com.fsck.k9.ui.messagelist

import com.fsck.k9.helper.MimeTypeUtil

/** How the reader of the app shows a file. */
internal enum class FileKind {
    PDF, PICTURE, DOCUMENT, WEB, TEXT, MAIL, ARCHIVE, MEDIA;

    companion object {
        const val PDF_TYPE = "application/pdf"
        private val pictures = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val texts = setOf("txt", "log", "md", "ics", "vcf", "xml", "json", "yml", "yaml", "ini")

        /** Null when only another app can show this file. */
        fun of(name: String, mime: String): FileKind? {
            val type = mimeOf(name, mime)
            val extension = FileText.extension(name, type)
            return when {
                type == PDF_TYPE -> PDF
                extension in DocumentReader.types -> DOCUMENT
                extension in pictures || type in setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp", "image/heic", "image/heif") -> PICTURE
                extension == "html" || extension == "htm" -> WEB
                extension == "eml" || type == "message/rfc822" -> MAIL
                extension == "zip" -> ARCHIVE
                type.startsWith("audio/") || type.startsWith("video/") -> MEDIA
                extension in texts -> TEXT
                else -> null
            }
        }

        /**
         * Type propre : « application/pdf » pour tout PDF, même annoncé « application/octet-stream » ou « x-pdf ». Un fichier
         * annoncé sans type précis (octet-stream) prend le type de son extension (.jpg, .png, .docx…) : sinon la galerie
         * ou l'appli de bureautique ne le reconnaît pas (vu par le banc sur une vraie boîte, 21 déc. 2026).
         */
        fun mimeOf(name: String, mime: String): String {
            val declared = mime.substringBefore(';').trim().lowercase()
            return when {
                name.lowercase().endsWith(".pdf") || "pdf" in declared -> PDF_TYPE
                declared.isBlank() || MimeTypeUtil.isDefaultMimeType(declared) -> MimeTypeUtil.getMimeTypeByExtension(name)
                else -> declared
            }
        }
    }
}
