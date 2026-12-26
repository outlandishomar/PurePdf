package com.outlandishomar.purepdf.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.IdentityHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ── Pages ──

/**
 * A new document of [source]'s pages at [indices], in that order, with its title and author and
 * the bookmarks that lead to those pages. Save it before closing [source].
 */
internal fun copyPages(source: PDDocument, indices: List<Int>): PDDocument {
    val target = PDDocument()
    val kept = IdentityHashMap<COSDictionary, PDPage>()
    val pages = indices.filter { it in 0 until source.numberOfPages }.map { source.getPage(it) }
    // what a page inherits from the source's page tree has to move onto the page itself,
    // or it comes out blank or turned
    for (page in pages) {
        page.resources?.let { page.resources = it }
        page.mediaBox = page.mediaBox
        page.cropBox = page.cropBox
        page.rotation = page.rotation
        kept[page.cosObject] = page
    }

    // read while the pages still belong to the source
    val outline = PDDocumentOutline()
    source.documentCatalog.documentOutline?.let { copyOutline(source, it, outline, kept, IdentityHashMap()) }

    pages.forEach { target.addPage(it) }
    if (outline.hasChildren()) target.documentCatalog.documentOutline = outline
    target.documentInformation = source.documentInformation
    return target
}

private fun copyOutline(
    source: PDDocument,
    from: PDOutlineNode,
    to: PDOutlineNode,
    kept: Map<COSDictionary, PDPage>,
    seen: IdentityHashMap<COSDictionary, Boolean>,
) {
    for (item in from.children()) {
        // damaged files can link their bookmarks in a circle
        if (seen.put(item.cosObject, true) != null) return
        val page = try { item.findDestinationPage(source) } catch (e: Exception) { null }?.let { kept[it.cosObject] }
        val copy = PDOutlineItem()
        copy.title = item.title ?: ""
        copy.isBold = item.isBold
        copy.isItalic = item.isItalic
        copyOutline(source, item, copy, kept, seen)
        if (page != null) copy.destination = PDPageXYZDestination().apply { this.page = page }
        if (page != null || copy.hasChildren()) to.addLast(copy)
    }
}

/** A new PDF of [src]'s pages at [indices] (0-based), in that order. Used by Split, Delete and Reorder. */
suspend fun keepPages(context: Context, src: SourcePdf, indices: List<Int>): File = withContext(Dispatchers.IO) {
    val out = ToolFiles.newTemp(context, "pdf")
    PDDocument.load(src.file, pdfMemory()).use { doc ->
        copyPages(doc, indices).use { it.save(out) }
    }
    out
}

/** [src] with each page turned by [turns] degrees more (clockwise). */
suspend fun rotatePages(context: Context, src: SourcePdf, turns: List<Int>): File = withContext(Dispatchers.IO) {
    val out = ToolFiles.newTemp(context, "pdf")
    PDDocument.load(src.file, pdfMemory()).use { doc ->
        turns.forEachIndexed { i, turn ->
            if (turn % 360 != 0 && i < doc.numberOfPages) {
                val page = doc.getPage(i)
                page.rotation = ((page.rotation + turn) % 360 + 360) % 360
            }
        }
        doc.save(out)
    }
    out
}

suspend fun mergePdfs(context: Context, sources: List<SourcePdf>): File = withContext(Dispatchers.IO) {
    val out = ToolFiles.newTemp(context, "pdf")
    val merger = PDFMergerUtility()
    sources.forEach { merger.addSource(it.file) }
    merger.destinationFileName = out.path
    merger.mergeDocuments(pdfMemory())
    out
}

// ── Compress ──

enum class CompressLevel(val label: String, val detail: String, val maxSide: Int, val quality: Float) {
    Low("Low", "Best quality", 2400, 0.8f),
    Medium("Medium", "Good balance", 1600, 0.6f),
    High("High", "Smallest file", 1100, 0.4f),
}

/** [src] with its pictures made smaller; the text and drawings stay as they are. */
suspend fun compressPdf(
    context: Context,
    src: SourcePdf,
    level: CompressLevel,
    onProgress: (Int, Int) -> Unit,
): File = withContext(Dispatchers.IO) {
    val out = ToolFiles.newTemp(context, "pdf")
    PDDocument.load(src.file, pdfMemory()).use { doc ->
        // a picture used on many pages is made smaller once
        val done = IdentityHashMap<COSBase, PDImageXObject?>()
        val seenForms = IdentityHashMap<COSBase, Boolean>()

        fun shrink(resources: PDResources?) {
            if (resources == null) return
            for (name in resources.xObjectNames.toList()) {
                val x = try { resources.getXObject(name) } catch (e: Exception) { null } ?: continue
                when (x) {
                    is PDImageXObject -> {
                        val key = x.cosObject
                        val smaller = if (done.containsKey(key)) done[key] else smallerImage(doc, x, level).also { done[key] = it }
                        if (smaller != null) resources.put(name, smaller)
                    }
                    is PDFormXObject -> if (seenForms.put(x.cosObject, true) == null) shrink(x.resources)
                }
            }
        }

        val total = doc.numberOfPages
        doc.pages.forEachIndexed { i, page ->
            coroutineContext.ensureActive()
            shrink(page.resources)
            onProgress(i + 1, total)
        }
        doc.save(out)
    }
    out
}

/** A smaller JPEG of [image], or null when it can't be made smaller or is better left alone. */
private fun smallerImage(doc: PDDocument, image: PDImageXObject, level: CompressLevel): PDImageXObject? = try {
    val cos = image.cosObject
    val w = image.width
    val h = image.height
    when {
        // masks, line art and see-through pictures lose too much as JPEG
        image.isStencil || image.bitsPerComponent == 1 -> null
        cos.containsKey(COSName.SMASK) || cos.containsKey(COSName.MASK) -> null
        w * h < 96 * 96 -> null
        else -> {
            val before = cos.length
            var sub = 1
            while (max(w, h) / (sub * 2) >= level.maxSide) sub *= 2
            val decoded = image.getImage(null, sub)
            val bitmap = fitInside(onWhite(decoded), level.maxSide)
            val jpeg = JPEGFactory.createFromImage(doc, bitmap, level.quality)
            bitmap.recycle()
            if (jpeg.cosObject.length < before * 0.9) jpeg else null
        }
    }
} catch (e: Throwable) {
    // a picture that can't be read, or doesn't fit in memory, stays as it is
    null
}

// ── Images to PDF ──

enum class PageSize(val label: String) { Fit("Fit Image"), A4("A4") }

/** A PDF with one page for each picture, in order, turned the way the camera held it. */
suspend fun imagesToPdf(
    context: Context,
    uris: List<Uri>,
    size: PageSize,
    onProgress: (Int, Int) -> Unit,
): File = withContext(Dispatchers.IO) {
    val out = ToolFiles.newTemp(context, "pdf")
    PDDocument(pdfMemory()).use { doc ->
        uris.forEachIndexed { i, uri ->
            coroutineContext.ensureActive()
            val bitmap = decodeUpright(context, uri, 2400)
            if (bitmap != null) {
                val image = JPEGFactory.createFromImage(doc, bitmap, 0.85f)
                val iw = bitmap.width.toFloat()
                val ih = bitmap.height.toFloat()
                bitmap.recycle()
                val a4 = PDRectangle.A4
                val page = when (size) {
                    // as wide as A4, as tall as the picture needs
                    PageSize.Fit -> PDPage(PDRectangle(a4.width, a4.width * ih / iw))
                    PageSize.A4 -> PDPage(if (iw > ih) PDRectangle(a4.height, a4.width) else a4)
                }
                doc.addPage(page)
                val box = page.mediaBox
                val margin = if (size == PageSize.A4) 24f else 0f
                val scale = min((box.width - 2 * margin) / iw, (box.height - 2 * margin) / ih)
                val dw = iw * scale
                val dh = ih * scale
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(image, (box.width - dw) / 2, (box.height - dh) / 2, dw, dh)
                }
            }
            onProgress(i + 1, uris.size)
        }
        if (doc.numberOfPages == 0) throw IllegalStateException("None of the pictures could be read")
        doc.save(out)
    }
    out
}

/** The picture at [uri], at most [maxSide] pixels long, on white and the right way up. */
fun decodeUpright(context: Context, uri: Uri, maxSide: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        decoded?.let { upright(context, uri, fitInside(onWhite(it), maxSide)) }
    }
} catch (e: Throwable) {
    null
}

/** Phone photos are often stored sideways with a tag saying how to turn them; turn them. */
private fun upright(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
    val exif = try {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
    } catch (e: Exception) {
        null
    } ?: return bitmap
    if (exif.rotationDegrees == 0 && !exif.isFlipped) return bitmap
    val matrix = Matrix()
    if (exif.isFlipped) matrix.postScale(-1f, 1f)
    matrix.postRotate(exif.rotationDegrees.toFloat())
    val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (turned !== bitmap) bitmap.recycle()
    return turned
}

/** JPEG has no see-through parts: put them on white instead of black. */
private fun onWhite(bitmap: Bitmap): Bitmap {
    if (!bitmap.hasAlpha()) return bitmap
    val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    Canvas(out).apply {
        drawColor(Color.WHITE)
        drawBitmap(bitmap, 0f, 0f, null)
    }
    bitmap.recycle()
    return out
}

private fun fitInside(bitmap: Bitmap, maxSide: Int): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    if (longest <= maxSide) return bitmap
    val scale = maxSide.toFloat() / longest
    val scaled = Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * scale).roundToInt().coerceAtLeast(1),
        (bitmap.height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
    if (scaled !== bitmap) bitmap.recycle()
    return scaled
}

// ── PDF to Images ──

enum class ImageFormat(val label: String, val ext: String, val mime: String) {
    Jpg("JPG", "jpg", "image/jpeg"),
    Png("PNG", "png", "image/png"),
}

/**
 * Draws each page of [src] as a picture, about 150 dpi, and hands each one to [onPage] with its
 * 1-based number, one at a time so only one picture is in the cache at once.
 */
suspend fun pdfToImages(
    context: Context,
    src: SourcePdf,
    format: ImageFormat,
    onPage: suspend (File, Int, Int) -> Unit,
) = withContext(Dispatchers.IO) {
    ParcelFileDescriptor.open(src.file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            val total = renderer.pageCount
            for (i in 0 until total) {
                coroutineContext.ensureActive()
                val file = ToolFiles.newTemp(context, format.ext)
                renderer.openPage(i).use { page ->
                    val scale = min(150f / 72f, 3000f / max(page.width, page.height).coerceAtLeast(1))
                    val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    file.outputStream().use { os ->
                        if (format == ImageFormat.Png) bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)
                        else bitmap.compress(Bitmap.CompressFormat.JPEG, 92, os)
                    }
                    bitmap.recycle()
                }
                onPage(file, i + 1, total)
            }
        }
    }
}
