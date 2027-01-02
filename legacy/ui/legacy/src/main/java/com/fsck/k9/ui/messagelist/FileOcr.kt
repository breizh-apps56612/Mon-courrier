package com.fsck.k9.ui.messagelist

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.Closeable
import java.io.File

/**
 * Recognises the letters of a photo or of a scanned page, on the phone (Tesseract, free, nothing is sent). One file at a
 * time, and never on the thread of the screen: a page takes some seconds.
 */
internal class FileOcr private constructor(private val engine: TessBaseAPI) : Closeable {
    private fun read(page: Bitmap): String {
        engine.setImage(page)
        val text = engine.utF8Text.orEmpty()
        val confidence = engine.meanConfidence()
        engine.clear()
        return FileNoteRules.recognised(text, confidence, MIN_CONFIDENCE)
    }

    fun picture(file: File): String {
        val picture = Pictures.load(file, SIZE) ?: error("image illisible")
        return read(picture).also { picture.recycle() }
    }

    /** The first pages of a PDF made of scans. */
    fun pdf(file: File): String = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { source ->
        PdfRenderer(source).use { document ->
            (0 until document.pageCount.coerceAtMost(MAX_PAGES)).map { index ->
                document.openPage(index).use { page ->
                    val scale = SIZE.toFloat() / maxOf(page.width, page.height)
                    val picture = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    picture.eraseColor(Color.WHITE)
                    page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    read(picture).also { picture.recycle() }
                }
            }.filter { it.isNotEmpty() }.joinToString(" ")
        }
    }

    override fun close() = engine.recycle()

    companion object {
        private const val SIZE = 2_400
        private const val MAX_PAGES = 12
        private const val MIN_CONFIDENCE = 55
        private const val LANGUAGE = "fra"

        fun open(context: Context): FileOcr {
            val folder = File(context.noBackupFilesDir, "mon_courrier_lecture")
            val data = File(folder, "tessdata/$LANGUAGE.traineddata")
            if (!data.exists()) {
                checkNotNull(data.parentFile).mkdirs()
                val partial = File(data.path + ".part")
                context.assets.open("tessdata/$LANGUAGE.traineddata").use { input -> partial.outputStream().use { input.copyTo(it) } }
                partial.renameTo(data)
            }
            val engine = TessBaseAPI()
            if (!engine.init(folder.absolutePath, LANGUAGE)) {
                engine.recycle()
                data.delete()
                error("lecture des images indisponible")
            }
            engine.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            return FileOcr(engine)
        }
    }
}

/** Loads a picture the right way up, without filling the memory. */
internal object Pictures {
    fun load(file: File, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= size) sample *= 2
        val picture = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }.getOrDefault(0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return picture
        }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
    }
}
