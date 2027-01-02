package com.fsck.k9.ui.messagelist

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import java.io.Closeable
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/** What is shown page after page: a PDF, or a picture (one page). */
internal interface FilePages : Closeable {
    val count: Int

    /** Width divided by height. */
    fun ratio(index: Int): Float

    /** Null once closed. Blocking. */
    fun render(index: Int, width: Int): Bitmap?
}

internal class PdfPages(file: File) : FilePages {
    private val source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

    // Un PDF protégé ou abîmé est refusé ici.
    private val document = runCatching { PdfRenderer(source) }.onFailure { source.close() }.getOrThrow()
    private var isClosed = false
    override val count = document.pageCount
    private val ratios = List(count.coerceAtMost(MAX_MEASURED)) { index ->
        document.openPage(index).use { it.width.toFloat() / it.height.coerceAtLeast(1) }.coerceIn(MIN_RATIO, MAX_RATIO)
    }

    override fun ratio(index: Int) = ratios.getOrNull(index) ?: ratios.lastOrNull() ?: 1f

    // PdfRenderer n'accepte qu'une page ouverte à la fois.
    @Synchronized
    override fun render(index: Int, width: Int): Bitmap? {
        if (isClosed) return null
        return document.openPage(index).use { page ->
            val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, MAX_HEIGHT)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        document.close()
        runCatching { source.close() }
    }

    private companion object {
        const val MAX_MEASURED = 400
        const val MAX_HEIGHT = 6_000
        const val MIN_RATIO = 0.1f
        const val MAX_RATIO = 10f
    }
}

internal class PicturePage(private val picture: Bitmap) : FilePages {
    override val count = 1
    override fun ratio(index: Int) = picture.width.toFloat() / picture.height.coerceAtLeast(1)
    override fun render(index: Int, width: Int) = picture
    override fun close() = Unit
}

private const val MAX_ZOOM = 5f
private const val TAP_ZOOM = 2.5f
private const val MAX_WIDTH = 2_600
private const val SETTLE_MS = 200L

/** The pages one under the other. Two fingers or a double tap enlarge them, one finger moves them. */
@Composable
internal fun PagesView(pages: FilePages, onShown: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val screen = constraints.maxWidth
        val list = rememberLazyListState()
        var zoom by remember { mutableFloatStateOf(1f) }
        var sharpZoom by remember { mutableFloatStateOf(1f) }
        var side by remember { mutableFloatStateOf(0f) }

        fun slide(by: Float) {
            side = (side + by).coerceIn(0f, screen * (zoom - 1f))
        }

        // L'endroit sous les doigts reste sous les doigts.
        fun zoomTo(wanted: Float, at: Offset) {
            val next = wanted.coerceIn(1f, MAX_ZOOM)
            val change = next / zoom
            if (change == 1f) return
            val x = (side + at.x) * change - at.x
            val y = (list.firstVisibleItemScrollOffset + at.y) * change - at.y
            zoom = next
            side = x.coerceIn(0f, screen * (next - 1f))
            list.requestScrollToItem(list.firstVisibleItemIndex, y.roundToInt().coerceAtLeast(0))
        }

        // Les pages ne sont redessinées plus finement que quand les doigts s'arrêtent.
        LaunchedEffect(zoom) {
            delay(SETTLE_MS)
            sharpZoom = zoom
        }
        val renderWidth = (screen * sharpZoom).roundToInt().coerceIn(1, maxOf(screen, MAX_WIDTH))
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pages) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val centre = event.calculateCentroid()
                                if (centre.isSpecified) zoomTo(zoom * event.calculateZoom(), centre)
                                val pan = event.calculatePan()
                                slide(-pan.x)
                                list.dispatchRawDelta(-pan.y)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(pages) { detectTapGestures(onDoubleTap = { zoomTo(if (zoom > 1f) 1f else TAP_ZOOM, it) }) }
                .draggable(rememberDraggableState { slide(-it) }, Orientation.Horizontal, enabled = zoom > 1f),
        ) {
            LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(8.dp, if (pages.count == 1) Alignment.CenterVertically else Alignment.Top),
                modifier = Modifier.fillMaxHeight().layout { measurable, limits ->
                    val wide = (screen * zoom).roundToInt()
                    val placed = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                    layout(screen, placed.height) { placed.place(-side.roundToInt(), 0) }
                },
            ) {
                items(pages.count, key = { it }) { index ->
                    var picture by remember { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(renderWidth) {
                        val drawn = withContext(Dispatchers.IO) { runCatching { pages.render(index, renderWidth) }.getOrNull() }
                        if (drawn != null) {
                            picture = drawn
                            if (index == 0) onShown()
                        }
                    }
                    Box(Modifier.fillMaxWidth().aspectRatio(pages.ratio(index)).background(androidx.compose.ui.graphics.Color.White)) {
                        picture?.let {
                            Image(
                                bitmap = it.asImageBitmap(),
                                contentDescription = "Page ${index + 1} sur ${pages.count}",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        if (pages.count > 1) {
            val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .clip(lookShape(999.dp))
                    .background(BoltTheme.colors.surfaceContainerHighest)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                TextLabelLarge(text = "$current / ${pages.count}", color = BoltTheme.colors.onSurface)
            }
        }
    }
}
