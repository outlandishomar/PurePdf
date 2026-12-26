package com.outlandishomar.purepdf.tools

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/** Small pictures of a PDF's pages, drawn one at a time as the grid shows them. */
class PageThumbs(file: File) : Closeable {
    private val lock = Any()
    private var closed = false
    private val pfd: ParcelFileDescriptor? =
        runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
    private val renderer: PdfRenderer? = pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() }
    private val cache = object : LruCache<Int, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

    fun cached(index: Int): Bitmap? = cache.get(index)

    suspend fun page(index: Int, widthPx: Int = 300): Bitmap? {
        cache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val r = renderer
                if (closed || r == null || index !in 0 until r.pageCount) return@synchronized null
                try {
                    r.openPage(index).use { page ->
                        val scale = widthPx.toFloat() / page.width.coerceAtLeast(1)
                        val w = widthPx.coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                } catch (e: Throwable) {
                    null
                }
            }
        }?.also { cache.put(index, it) }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
        cache.evictAll()
    }
}

@Composable
fun rememberPageThumbs(file: File): PageThumbs {
    val thumbs = remember(file) { PageThumbs(file) }
    DisposableEffect(thumbs) { onDispose { thumbs.close() } }
    return thumbs
}

/**
 * Drag to reorder in a lazy grid: hold an item, then move it. The item stays under the finger,
 * the others make room, the grid scrolls near its edges, and on release the item springs into
 * its place. The grid must have no content padding.
 */
@Stable
class ReorderState(
    private val grid: LazyGridState,
    private val scope: CoroutineScope,
    private val view: View,
    private val edgePx: Float,
) {
    var onMove: (from: Int, to: Int) -> Unit = { _, _ -> }

    var draggingKey by mutableStateOf<Any?>(null)
        private set
    private var dragDelta by mutableStateOf(Offset.Zero)
    private var settlingKey by mutableStateOf<Any?>(null)
    private var settleOffset by mutableStateOf(Offset.Zero)
    private var waitingFor = -1
    private var scrollJob: Job? = null
    private var settleJob: Job? = null

    fun isLifted(key: Any): Boolean = key == draggingKey || key == settlingKey

    fun offsetOf(key: Any): Offset = when (key) {
        draggingKey -> dragDelta
        settlingKey -> settleOffset
        else -> Offset.Zero
    }

    private fun current(): LazyGridItemInfo? = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }

    private fun LazyGridItemInfo.contains(p: Offset): Boolean =
        p.x >= offset.x && p.x <= offset.x + size.width && p.y >= offset.y && p.y <= offset.y + size.height

    fun start(pointer: Offset) {
        val item = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.contains(pointer) } ?: return
        settleJob?.cancel()
        settlingKey = null
        draggingKey = item.key
        dragDelta = Offset.Zero
        waitingFor = -1
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        scrollJob = scope.launch { autoScroll() }
    }

    fun drag(amount: Offset) {
        if (draggingKey == null) return
        dragDelta += amount
        swapIfNeeded()
    }

    fun end() {
        val key = draggingKey ?: return
        scrollJob?.cancel()
        val from = dragDelta
        draggingKey = null
        dragDelta = Offset.Zero
        settlingKey = key
        settleOffset = from
        settleJob = scope.launch {
            animate(
                Offset.VectorConverter, from, Offset.Zero,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            ) { value, _ -> settleOffset = value }
            settlingKey = null
        }
    }

    private fun swapIfNeeded() {
        val item = current() ?: return
        // the last move hasn't been laid out yet
        if (waitingFor != -1 && item.index != waitingFor) return
        waitingFor = -1
        val center = item.offset.toOffset() + dragDelta +
            Offset(item.size.width / 2f, item.size.height / 2f)
        val target = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key != item.key && it.contains(center) } ?: return
        val first = grid.firstVisibleItemIndex
        val firstOffset = grid.firstVisibleItemScrollOffset
        onMove(item.index, target.index)
        // the grid would otherwise scroll along with a move of its first item
        if (item.index == first || target.index == first) scope.launch { grid.scrollToItem(first, firstOffset) }
        dragDelta += item.offset.toOffset() - target.offset.toOffset()
        waitingFor = target.index
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private suspend fun autoScroll() {
        while (scope.isActive && draggingKey != null) {
            val item = current()
            if (item != null) {
                val top = item.offset.y + dragDelta.y
                val bottom = top + item.size.height
                val end = grid.layoutInfo.viewportEndOffset.toFloat()
                val speed = when {
                    top < edgePx -> -((edgePx - top) / edgePx).coerceIn(0f, 1f) * 22f
                    bottom > end - edgePx -> ((bottom - (end - edgePx)) / edgePx).coerceIn(0f, 1f) * 22f
                    else -> 0f
                }
                if (speed != 0f) {
                    val used = grid.scrollBy(speed)
                    if (used != 0f) {
                        dragDelta += Offset(0f, used)
                        swapIfNeeded()
                    }
                }
            }
            withFrameNanos { }
        }
    }
}

@Composable
fun rememberReorderState(grid: LazyGridState, onMove: (Int, Int) -> Unit): ReorderState {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val state = remember(grid) { ReorderState(grid, scope, view, edge) }
    state.onMove = onMove
    return state
}

/** Put on the grid: hold an item to pick it up. */
fun Modifier.reorderable(state: ReorderState): Modifier = pointerInput(state) {
    detectDragGesturesAfterLongPress(
        onDragStart = { state.start(it) },
        onDrag = { change, amount ->
            change.consume()
            state.drag(amount)
        },
        onDragEnd = { state.end() },
        onDragCancel = { state.end() },
    )
}
