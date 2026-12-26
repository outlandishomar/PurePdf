package com.outlandishomar.purepdf.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Shared plumbing ──

/** Runs a tool's work with the busy overlay up, and reports what went wrong in plain words. */
class Runner(private val scope: CoroutineScope, private val context: Context) {
    var busy by mutableStateOf<Busy?>(null)
        private set

    fun progress(done: Int, total: Int, text: String) {
        busy = Busy(text, if (total > 0) done / total.toFloat() else null)
    }

    fun run(text: String, onResult: (ToolResult) -> Unit, work: suspend Runner.() -> ToolResult?) {
        if (busy != null) return
        busy = Busy(text)
        scope.launch {
            try {
                work()?.let(onResult)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                toast("This file is too big for this phone. Nothing was saved.")
            } catch (e: Throwable) {
                toast("Something went wrong. Nothing was saved.")
            } finally {
                busy = null
            }
        }
    }

    private suspend fun toast(text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}

@Composable
fun rememberRunner(): Runner {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember { Runner(scope, context) }
}

/** The PDF a one-file tool works on; null while it opens. Gives up (closes the tool) if it can't. */
@Composable
fun rememberSource(uri: Uri, opener: PdfOpener, onGiveUp: () -> Unit): SourcePdf? {
    var src by remember { mutableStateOf<SourcePdf?>(null) }
    LaunchedEffect(uri) {
        val opened = opener.open(uri)
        if (opened == null) onGiveUp() else src = opened
    }
    return src
}

/** "Report (pages 1-3, 7)" style names: 1-based numbers, runs joined. */
private fun rangesText(pages: List<Int>): String {
    val sorted = pages.sorted()
    val parts = mutableListOf<String>()
    var i = 0
    while (i < sorted.size) {
        var j = i
        while (j + 1 < sorted.size && sorted[j + 1] == sorted[j] + 1) j++
        parts += if (i == j) "${sorted[i] + 1}" else "${sorted[i] + 1}-${sorted[j] + 1}"
        i = j + 1
    }
    return parts.joinToString(", ")
}

private fun pagesTitle(n: Int) = if (n == 1) "1 Page" else "$n Pages"

private fun pdfResult(file: SavedFile, detail: String? = null) = ToolResult(listOf(file), savedFolderLabel(), detail)

/** The page grid that most tools show: three or so pages a row, no padding (see [ReorderState]). */
internal val PageColumns = GridCells.Adaptive(104.dp)

// ── Split ──

@Composable
fun SplitScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    var picked by remember { mutableStateOf(setOf<Int>()) }

    ToolScaffold(
        title = "Split",
        subtitle = "Tap the pages to put in a new PDF.",
        onBack = onBack,
        buttonLabel = if (picked.isEmpty()) "Extract Pages" else "Extract ${pagesTitle(picked.size)}",
        buttonEnabled = picked.isNotEmpty(),
        busy = runner.busy,
        topAction = if (src == null) null else {
            {
                val all = picked.size == src.pageCount
                TopTextButton(if (all) "Clear" else "Select All") {
                    picked = if (all) emptySet() else (0 until src.pageCount).toSet()
                }
            }
        },
        onButton = {
            val s = src ?: return@ToolScaffold
            val pages = picked.sorted()
            runner.run("Extracting pages…", onResult) {
                val out = keepPages(context, s, pages)
                val which = rangesText(pages).let { if (it.length > 40) pagesText(pages.size) else "pages $it" }
                pdfResult(saveToDownloads(context, out, "${s.baseName} ($which).pdf"))
            }
        },
    ) {
        if (src == null) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            LazyVerticalGrid(PageColumns, Modifier.padding(horizontal = 12.dp)) {
                items(src.pageCount, key = { it }) { i ->
                    PageCell(thumbs, i, mark = if (i in picked) Mark.Selected else Mark.None, onClick = {
                        picked = if (i in picked) picked - i else picked + i
                    })
                }
            }
        }
    }
}

// ── Delete Pages ──

@Composable
fun DeletePagesScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    var marked by remember { mutableStateOf(setOf<Int>()) }
    val all = src != null && marked.size >= src.pageCount

    ToolScaffold(
        title = "Delete Pages",
        subtitle = if (all) "A PDF needs at least one page. Keep one." else "Tap the pages to remove.",
        onBack = onBack,
        buttonLabel = if (marked.isEmpty()) "Delete Pages" else "Delete ${pagesTitle(marked.size)}",
        buttonEnabled = marked.isNotEmpty() && !all,
        busy = runner.busy,
        onButton = {
            val s = src ?: return@ToolScaffold
            val keep = (0 until s.pageCount).filter { it !in marked }
            runner.run("Deleting pages…", onResult) {
                val out = keepPages(context, s, keep)
                pdfResult(saveToDownloads(context, out, "${s.baseName} (edited).pdf"))
            }
        },
    ) {
        if (src == null) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            LazyVerticalGrid(PageColumns, Modifier.padding(horizontal = 12.dp)) {
                items(src.pageCount, key = { it }) { i ->
                    PageCell(thumbs, i, mark = if (i in marked) Mark.Deleted else Mark.None, onClick = {
                        marked = if (i in marked) marked - i else marked + i
                    })
                }
            }
        }
    }
}

// ── Rotate ──

@Composable
fun RotateScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    // degrees each page is turned, kept growing so the spring always turns clockwise
    val turns = remember { mutableStateListOf<Int>() }
    LaunchedEffect(src) { if (src != null && turns.isEmpty()) repeat(src.pageCount) { turns += 0 } }
    val changed = turns.any { it % 360 != 0 }

    ToolScaffold(
        title = "Rotate",
        subtitle = "Tap a page to turn it. Rotate All turns every page.",
        onBack = onBack,
        buttonLabel = "Save",
        buttonEnabled = changed,
        busy = runner.busy,
        topAction = if (src == null) null else {
            { TopTextButton("Rotate All") { for (i in turns.indices) turns[i] += 90 } }
        },
        onButton = {
            val s = src ?: return@ToolScaffold
            val result = turns.toList()
            runner.run("Rotating…", onResult) {
                val out = rotatePages(context, s, result)
                pdfResult(saveToDownloads(context, out, "${s.baseName} (rotated).pdf"))
            }
        },
    ) {
        if (src == null || turns.size != src.pageCount) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            LazyVerticalGrid(PageColumns, Modifier.padding(horizontal = 12.dp)) {
                items(src.pageCount, key = { it }) { i ->
                    PageCell(thumbs, i, rotation = turns[i], onClick = { turns[i] += 90 })
                }
            }
        }
    }
}

// ── Reorder ──

@Composable
fun ReorderScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    val order = remember { mutableStateListOf<Int>() }
    LaunchedEffect(src) { if (src != null && order.isEmpty()) order.addAll(0 until src.pageCount) }
    val changed = order.withIndex().any { (i, page) -> i != page }

    ToolScaffold(
        title = "Reorder",
        subtitle = "Hold a page, then drag it to its new place.",
        onBack = onBack,
        buttonLabel = "Save",
        buttonEnabled = changed,
        busy = runner.busy,
        topAction = if (changed) {
            {
                TopTextButton("Reset") {
                    val sorted = order.sorted()
                    order.clear()
                    order.addAll(sorted)
                }
            }
        } else null,
        onButton = {
            val s = src ?: return@ToolScaffold
            val pages = order.toList()
            runner.run("Saving…", onResult) {
                val out = keepPages(context, s, pages)
                pdfResult(saveToDownloads(context, out, "${s.baseName} (reordered).pdf"))
            }
        },
    ) {
        if (src == null || order.size != src.pageCount) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            val grid = rememberLazyGridState()
            val reorder = rememberReorderState(grid) { from, to -> order.add(to, order.removeAt(from)) }
            LazyVerticalGrid(
                PageColumns,
                Modifier
                    .padding(horizontal = 12.dp)
                    .reorderable(reorder),
                state = grid,
            ) {
                itemsIndexed(order, key = { _, page -> page }) { _, page ->
                    LiftedItem(reorder, page) { PageCell(thumbs, page) }
                }
            }
        }
    }
}

/** An item that can be picked up: it follows the finger, grows a little, and sits above the rest. */
@Composable
internal fun LazyGridItemScope.LiftedItem(
    reorder: ReorderState,
    key: Any,
    content: @Composable () -> Unit,
) {
    val lifted = reorder.isLifted(key)
    val dragging = reorder.draggingKey == key
    val scale by animateFloatAsState(if (dragging) 1.06f else 1f, spring(dampingRatio = 0.8f, stiffness = 400f), label = "lift")
    Box(
        Modifier
            .zIndex(if (lifted) 1f else 0f)
            .then(if (lifted) Modifier else Modifier.animateItem())
            .graphicsLayer {
                val o = reorder.offsetOf(key)
                translationX = o.x
                translationY = o.y
                scaleX = scale
                scaleY = scale
                alpha = if (dragging) 0.92f else 1f
            }
    ) { content() }
}

// ── Merge ──

private class MergeItem(val id: Long, val pdf: SourcePdf)

@Composable
fun MergeScreen(uris: List<Uri>, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val scope = rememberCoroutineScope()
    val files = remember { mutableStateListOf<MergeItem>() }
    var loading by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    var nextId by remember { mutableLongStateOf(0L) }

    suspend fun openAll(list: List<Uri>) {
        for (u in list) opener.open(u)?.let { files += MergeItem(nextId++, it) }
    }
    LaunchedEffect(Unit) {
        openAll(uris)
        loading = false
        if (files.isEmpty()) onBack()
    }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { picked ->
        if (picked.isNotEmpty()) scope.launch {
            adding = true
            openAll(picked)
            adding = false
        }
    }

    ToolScaffold(
        title = "Merge",
        subtitle = if (files.size < 2 && !loading) "Add at least one more PDF to merge."
        else "Hold a file, then drag it to change the order.",
        onBack = onBack,
        buttonLabel = if (files.size >= 2) "Merge ${files.size} PDFs" else "Merge",
        buttonEnabled = files.size >= 2 && !adding,
        busy = runner.busy ?: if (adding) Busy("Opening…") else null,
        topAction = if (loading) null else {
            { TopTextButton("Add PDFs") { add.launch(PDF_MIME) } }
        },
        onButton = {
            val list = files.map { it.pdf }
            runner.run("Merging…", onResult) {
                val out = mergePdfs(context, list)
                pdfResult(saveToDownloads(context, out, "${list.first().baseName} (merged).pdf"))
            }
        },
    ) {
        if (loading) LoadingBody() else {
            val grid = rememberLazyGridState()
            val reorder = rememberReorderState(grid) { from, to -> files.add(to, files.removeAt(from)) }
            LazyVerticalGrid(
                GridCells.Fixed(1),
                Modifier
                    .padding(horizontal = 16.dp)
                    .reorderable(reorder),
                state = grid,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(files, key = { _, item -> item.id }) { _, item ->
                    LiftedItem(reorder, item.id) {
                        val thumbs = rememberPageThumbs(item.pdf.file)
                        FileCard(item.pdf, thumbs, trailing = {
                            Spacer(Modifier.width(8.dp))
                            RemoveBadge(onClick = { files.remove(item) })
                        })
                    }
                }
            }
        }
    }
}

// ── Compress ──

@Composable
fun CompressScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    var level by remember { mutableStateOf(CompressLevel.Medium) }
    var notSmaller by remember { mutableStateOf<CompressLevel?>(null) }

    ToolScaffold(
        title = "Compress",
        subtitle = "Makes the pictures inside smaller. The text stays sharp.",
        onBack = onBack,
        buttonLabel = "Compress",
        buttonEnabled = src != null && notSmaller != level,
        busy = runner.busy,
        onButton = {
            val s = src ?: return@ToolScaffold
            val chosen = level
            runner.run("Compressing…", onResult) {
                val out = compressPdf(context, s, chosen) { done, total ->
                    progress(done, total, "Compressing page $done of $total")
                }
                val before = s.sizeBytes
                val after = out.length()
                if (after >= before * 0.97) {
                    // not worth a new file
                    out.delete()
                    notSmaller = chosen
                    null
                } else {
                    progress(1, 1, "Saving…")
                    val saved = saveToDownloads(context, out, "${s.baseName} (compressed).pdf")
                    val percent = ((1 - after.toDouble() / before) * 100).toInt()
                    pdfResult(saved, "${formatSize(before)} → ${formatSize(after)} · $percent% smaller")
                }
            }
        },
    ) {
        if (src == null) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                FileCard(src, thumbs)
                Spacer(Modifier.height(24.dp))
                SectionLabel("Compression")
                Segmented(CompressLevel.entries, level, { it.label }, { level = it })
                Spacer(Modifier.height(10.dp))
                Text(
                    level.detail,
                    fontSize = 13.sp,
                    color = LocalPalette.current.subText,
                    modifier = Modifier.padding(start = 4.dp),
                )
                AnimatedVisibility(
                    visible = notSmaller == level,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Note(
                        "This PDF can't get smaller at this level, so nothing was saved." +
                            if (level != CompressLevel.High) " Try a higher level." else "",
                        Modifier.padding(top = 20.dp),
                    )
                }
            }
        }
    }
}

// ── PDF to Images ──

@Composable
fun PdfToImagesScreen(uri: Uri, opener: PdfOpener, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val src = rememberSource(uri, opener, onBack)
    var format by remember { mutableStateOf(ImageFormat.Jpg) }

    ToolScaffold(
        title = "PDF to Images",
        subtitle = "Each page is saved as a picture.",
        onBack = onBack,
        buttonLabel = if (src == null) "Save Images" else if (src.pageCount == 1) "Save 1 Image" else "Save ${src.pageCount} Images",
        buttonEnabled = src != null,
        busy = runner.busy,
        onButton = {
            val s = src ?: return@ToolScaffold
            val chosen = format
            runner.run("Saving…", onResult) {
                val folder = s.baseName
                val saved = mutableListOf<SavedFile>()
                val digits = s.pageCount.toString().length
                pdfToImages(context, s, chosen) { file, n, total ->
                    progress(n, total, "Saving page $n of $total")
                    val number = n.toString().padStart(digits, '0')
                    saved += saveToDownloads(context, file, "${s.baseName} $number.${chosen.ext}", chosen.mime, folder)
                }
                ToolResult(saved, savedFolderLabel(folder))
            }
        },
    ) {
        if (src == null) LoadingBody() else {
            val thumbs = rememberPageThumbs(src.file)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                FileCard(src, thumbs)
                Spacer(Modifier.height(24.dp))
                SectionLabel("Format")
                Segmented(ImageFormat.entries, format, { it.label }, { format = it })
                Spacer(Modifier.height(10.dp))
                Text(
                    if (format == ImageFormat.Jpg) "Smaller files, good for photos." else "Sharpest text, bigger files.",
                    fontSize = 13.sp,
                    color = LocalPalette.current.subText,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Saved in ${savedFolderLabel(src.baseName)}",
                    fontSize = 13.sp,
                    color = LocalPalette.current.subText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

// ── Images to PDF ──

private class PickedImage(val id: Long, val uri: Uri)

@Composable
fun ImagesToPdfScreen(uris: List<Uri>, onBack: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    var nextId = remember { 0L }
    val images = remember { mutableStateListOf<PickedImage>().apply { uris.forEach { add(PickedImage(nextId++, it)) } } }
    var size by remember { mutableStateOf(PageSize.Fit) }

    ToolScaffold(
        title = "Images to PDF",
        subtitle = "Hold a picture, then drag it to change the order.",
        onBack = onBack,
        buttonLabel = "Create PDF",
        buttonEnabled = images.isNotEmpty(),
        busy = runner.busy,
        onButton = {
            val list = images.map { it.uri }
            val chosen = size
            runner.run("Creating PDF…", onResult) {
                val out = imagesToPdf(context, list, chosen) { done, total ->
                    progress(done, total, "Adding picture $done of $total")
                }
                progress(1, 1, "Saving…")
                val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date())
                pdfResult(saveToDownloads(context, out, "Images $stamp.pdf"))
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionLabel("Page Size")
            Segmented(PageSize.entries, size, { it.label }, { size = it })
            Spacer(Modifier.height(16.dp))
        }
        val grid = rememberLazyGridState()
        val reorder = rememberReorderState(grid) { from, to -> images.add(to, images.removeAt(from)) }
        LazyVerticalGrid(
            PageColumns,
            Modifier
                .padding(horizontal = 12.dp)
                .reorderable(reorder),
            state = grid,
        ) {
            itemsIndexed(images, key = { _, item -> item.id }) { i, item ->
                LiftedItem(reorder, item.id) {
                    ImageCell(item.uri, i, onRemove = { images.remove(item) })
                }
            }
        }
    }
}

@Composable
private fun ImageCell(uri: Uri, index: Int, onRemove: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { decodeUpright(context, uri, 360) }
    }
    Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(10.dp))
                .background(p.card),
        ) {
            bitmap?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            RemoveBadge(onRemove, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text("${index + 1}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.subText)
    }
}
