/*
 * Copyright 2025-2026 The FairScan authors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Modified for PurePdf: built from FairScan's ImageSegmentation.kt, ImageProcessor.kt,
 * QuadStabilizer.kt and AndroidPdfWriter.kt. No OCR, no settings, pages kept as files.
 */
package com.outlandishomar.purepdf.tools.scan

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.outlandishomar.purepdf.tools.ToolFiles
import com.outlandishomar.purepdf.tools.pdfMemory
import com.outlandishomar.purepdf.tools.scan.processing.ColorMode
import com.outlandishomar.purepdf.tools.scan.processing.EstimatedDimensions
import com.outlandishomar.purepdf.tools.scan.processing.ImageSize
import com.outlandishomar.purepdf.tools.scan.processing.Mask
import com.outlandishomar.purepdf.tools.scan.processing.Mode
import com.outlandishomar.purepdf.tools.scan.processing.OpticalMeasures
import com.outlandishomar.purepdf.tools.scan.processing.PaperFormats
import com.outlandishomar.purepdf.tools.scan.processing.Point
import com.outlandishomar.purepdf.tools.scan.processing.Quad
import com.outlandishomar.purepdf.tools.scan.processing.autoColorMode
import com.outlandishomar.purepdf.tools.scan.processing.decodeJpegOrPng
import com.outlandishomar.purepdf.tools.scan.processing.detectDocumentQuad
import com.outlandishomar.purepdf.tools.scan.processing.encodeJpeg
import com.outlandishomar.purepdf.tools.scan.processing.estimateRealDimensions
import com.outlandishomar.purepdf.tools.scan.processing.extractDocument
import com.outlandishomar.purepdf.tools.scan.processing.norm
import com.outlandishomar.purepdf.tools.scan.processing.rotate
import com.outlandishomar.purepdf.tools.scan.processing.scaledTo
import com.outlandishomar.purepdf.tools.scan.processing.toCv
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.support.common.FileUtil
import org.tensorflow.lite.support.common.ops.NormalizeOp
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/** The whole photo, as corners in 0..1. Used when no page was found. */
val FullQuad = Quad(Point(0.0, 0.0), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))

/** Pixels of a finished page: about A4 at 170 dpi. */
private const val PAGE_PIXELS = 3_000_000L
private const val PAGE_JPEG_QUALITY = 80
private const val SOURCE_JPEG_QUALITY = 92

/** OpenCV's native code, loaded once. */
object ScanCv {
    @Volatile
    private var ready: Boolean? = null

    fun load(): Boolean = synchronized(this) {
        ready ?: (try { OpenCVLoader.initLocal() } catch (e: Throwable) { false }).also { ready = it }
    }
}

// ── Finding the page ──

/**
 * The small model that tells, for each spot of a photo, whether it's paper. Without it (a phone
 * where it can't run), every page starts as the whole photo and the user moves the corners.
 */
class DocumentFinder(private val context: Context) : Closeable {
    private val lock = Any()
    private var interpreter: Interpreter? = null
    private var closed = false

    // FairScan saw the model crash on Android 7 emulators. If it ever takes the app down there,
    // the next scan goes on without it instead of crashing again.
    private val guarded = Build.VERSION.SDK_INT < Build.VERSION_CODES.O
    private val prefs = context.getSharedPreferences("purepdf_scan", Context.MODE_PRIVATE)

    val available: Boolean get() = interpreter != null

    /** Loads the model; slow, so not on the main thread. */
    fun load() {
        synchronized(lock) {
            if (closed || interpreter != null) return
            if (guarded && prefs.getBoolean(KEY_CRASHED, false)) return
            if (guarded) prefs.edit().putBoolean(KEY_CRASHED, true).commit()
            interpreter = try {
                val model = FileUtil.loadMappedFile(context, MODEL_FILE)
                Interpreter(model, Interpreter.Options().apply { numThreads = 2 })
            } catch (e: Throwable) {
                null
            }
        }
    }

    /** Where the paper is in [bitmap] (an ARGB_8888 picture), or null without the model. */
    fun segment(bitmap: Bitmap): Segmentation? = synchronized(lock) {
        val model = interpreter ?: return null
        try {
            val (_, h, w, _) = model.getOutputTensor(0).shape()
            val processor = ImageProcessor.Builder()
                .add(ResizeOp(h, w, ResizeOp.ResizeMethod.BILINEAR))
                // ImageNet normalization
                .add(NormalizeOp(floatArrayOf(123.675f, 116.28f, 103.53f), floatArrayOf(58.395f, 57.12f, 57.375f)))
                .build()
            val input = TensorImage(DataType.FLOAT32)
            input.load(bitmap)
            val output = ByteBuffer.allocateDirect(4 * h * w).order(ByteOrder.nativeOrder())
            model.run(processor.process(input).tensorBuffer.buffer, output)
            output.rewind()
            val probmap = FloatArray(w * h)
            output.asFloatBuffer().get(probmap)
            for (i in probmap.indices) probmap[i] = probmap[i].coerceIn(0f, 1f)
            Segmentation(probmap, w, h)
        } catch (e: Throwable) {
            null
        }
    }

    /** The page's corners in [bitmap], in 0..1, turned by [rotation] like the photo will be. */
    fun findPage(bitmap: Bitmap, rotation: Int, mode: Mode): Quad? {
        val seg = segment(bitmap) ?: return null
        return try {
            detectDocumentQuad(seg, ImageSize(bitmap.width, bitmap.height), mode)
                ?.scaledTo(seg.width, seg.height, 1, 1)
                ?.rotate90(rotation / 90, ImageSize(1, 1))
        } catch (e: Throwable) {
            null
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            runCatching { interpreter?.close() }
            interpreter = null
            // got this far without the process dying: the model is fine on this phone
            if (guarded) prefs.edit().putBoolean(KEY_CRASHED, false).apply()
        }
    }

    private companion object {
        const val MODEL_FILE = "fairscan-segmentation-model.tflite"
        const val KEY_CRASHED = "model_crashed"
    }
}

/** The model's answer: how sure it is that each spot is paper, 0..1. */
class Segmentation(private val probmap: FloatArray, override val width: Int, override val height: Int) : Mask {
    override fun toMat(): Mat {
        val mask = Mat(height, width, CvType.CV_8UC1)
        val data = ByteArray(width * height)
        for (i in probmap.indices) data[i] = if (probmap[i] >= 0.5f) 255.toByte() else 0
        mask.put(0, 0, data)
        return mask
    }
}

/** A mask that is just the inside of [quad], for pages whose corners the user placed. */
private class QuadMask(private val quad: Quad, override val width: Int, override val height: Int) : Mask {
    override fun toMat(): Mat {
        val mask = Mat.zeros(height, width, CvType.CV_8UC1)
        val points = MatOfPoint(quad.topLeft.toCv(), quad.topRight.toCv(), quad.bottomRight.toCv(), quad.bottomLeft.toCv())
        Imgproc.fillConvexPoly(mask, points, Scalar(255.0))
        points.release()
        return mask
    }
}

/** Keeps the live outline still: a new one shows only once it stopped moving for 3 frames. */
class QuadStabilizer {
    private var stableCount = 0
    private var last: Quad? = null

    fun update(raw: Quad?): Quad? {
        val previous = last
        last = raw
        if (raw == null) {
            stableCount = 0
            return null
        }
        if (previous == null) {
            stableCount = 1
            return null
        }
        stableCount = if (previous.maxCornerDistanceTo(raw) < 0.03) stableCount + 1 else 1
        return if (stableCount >= 3) raw else null
    }
}

private fun Quad.maxCornerDistanceTo(other: Quad): Double = maxOf(
    norm(topLeft, other.topLeft),
    norm(topRight, other.topRight),
    norm(bottomRight, other.bottomRight),
    norm(bottomLeft, other.bottomLeft),
)

fun lerpQuad(a: Quad, b: Quad, t: Float): Quad {
    fun lerp(p: Point, q: Point) = Point(p.x + t * (q.x - p.x), p.y + t * (q.y - p.y))
    return Quad(lerp(a.topLeft, b.topLeft), lerp(a.topRight, b.topRight), lerp(a.bottomRight, b.bottomRight), lerp(a.bottomLeft, b.bottomLeft))
}

// ── Making a page ──

/** A finished page: the flattened, cleaned picture and the paper size it was taken from. */
class PageImage(
    val file: File,
    val thumb: Bitmap,
    val dimensions: EstimatedDimensions,
)

/**
 * Turns a camera [bitmap] (as the sensor saw it) the right way up, saves it as [out], and
 * returns it as a BGR picture with where the page is in it. [bitmap] is recycled.
 */
fun keepPhoto(bitmap: Bitmap, rotation: Int, finder: DocumentFinder?, out: File): Pair<Mat, Quad> {
    val quad = finder?.findPage(bitmap, rotation, Mode.CAPTURE)
    val rgba = Mat()
    Utils.bitmapToMat(bitmap, rgba)
    bitmap.recycle()
    val bgr = Mat()
    Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
    rgba.release()
    val upright = rotate(bgr, rotation)
    bgr.release()
    out.writeBytes(encodeJpeg(upright, SOURCE_JPEG_QUALITY))
    return upright to (quad ?: FullQuad)
}

/** The photo saved by [keepPhoto], as a BGR picture. */
fun loadPhoto(file: File): Mat = decodeJpegOrPng(file.readBytes())

/**
 * Flattens the page inside [quad] (corners in 0..1) of [photo], makes it look like a copy
 * (white paper, clear text; color kept only when the page has some), and saves it as [out].
 */
fun makePage(photo: Mat, quad: Quad, optics: OpticalMeasures?, out: File, thumbPx: Int): PageImage {
    val w = photo.cols()
    val h = photo.rows()
    val corners = quad.scaledTo(1, 1, w, h)
    val maskW = max(1, w / 4)
    val maskH = max(1, h / 4)
    val colorMode = try {
        autoColorMode(photo, QuadMask(quad.scaledTo(1, 1, maskW, maskH), maskW, maskH), corners)
    } catch (e: Throwable) {
        ColorMode.COLOR
    }
    val page = extractDocument(photo, corners, 0, colorMode, colorMode, PAGE_PIXELS, optics)
    try {
        out.writeBytes(encodeJpeg(page, PAGE_JPEG_QUALITY))
        val dimensions = estimateRealDimensions(corners, w, h, optics).snapToStandardFormat()
        return PageImage(out, toBitmap(page, thumbPx), dimensions)
    } finally {
        page.release()
    }
}

/** [bgr] made at most [maxSide] pixels long, as a Bitmap. */
fun toBitmap(bgr: Mat, maxSide: Int): Bitmap {
    val scale = min(1.0, maxSide.toDouble() / max(bgr.cols(), bgr.rows()))
    val small = Mat()
    Imgproc.resize(bgr, small, Size(max(1.0, bgr.cols() * scale), max(1.0, bgr.rows() * scale)), 0.0, 0.0, Imgproc.INTER_AREA)
    val rgba = Mat()
    Imgproc.cvtColor(small, rgba, Imgproc.COLOR_BGR2RGBA)
    small.release()
    val bitmap = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
    Utils.matToBitmap(rgba, bitmap)
    rgba.release()
    return bitmap
}

// ── The PDF ──

/** One page of the PDF: its picture, and how far the user turned it (clockwise degrees). */
class PdfPage(val image: PageImage, val turn: Int)

/** A PDF with one page per scan, each the size of the paper it was taken from. */
suspend fun writeScanPdf(context: Context, pages: List<PdfPage>, onProgress: (Int, Int) -> Unit): File =
    withContext(Dispatchers.IO) {
        val out = ToolFiles.newTemp(context, "pdf")
        PDDocument(pdfMemory()).use { doc ->
            doc.documentInformation.creationDate = Calendar.getInstance()
            doc.documentInformation.creator = "PurePdf"
            pages.forEachIndexed { i, p ->
                coroutineContext.ensureActive()
                val image = JPEGFactory.createFromByteArray(doc, p.image.file.readBytes())
                val (widthMm, heightMm) = paperSizeMm(p.image.dimensions, image.width, image.height)
                // PDF has 72 points per inch, 1 inch = 25.4 mm
                val widthPt = (widthMm * 72.0 / 25.4).toFloat()
                val heightPt = (heightMm * 72.0 / 25.4).toFloat()
                val page = PDPage(PDRectangle(widthPt, heightPt))
                page.rotation = ((p.turn % 360) + 360) % 360
                doc.addPage(page)
                PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
                onProgress(i + 1, pages.size)
            }
            doc.save(out)
        }
        out
    }

/** The page in mm: the real paper when it could be measured, else A4-sized at the picture's shape. */
private fun paperSizeMm(dimensions: EstimatedDimensions, widthPx: Int, heightPx: Int): Pair<Double, Double> =
    when (dimensions) {
        is EstimatedDimensions.Physical -> fitInA4(dimensions.widthMm, dimensions.heightMm)
        is EstimatedDimensions.Ratio -> {
            val mmPerPx = PaperFormats.A4.heightMm / max(widthPx, heightPx).coerceAtLeast(1)
            fitInA4(widthPx * mmPerPx, heightPx * mmPerPx)
        }
    }

/** Big papers are made no bigger than A4 (or Letter's width), so they print and read well. */
private fun fitInA4(widthMm: Double, heightMm: Double): Pair<Double, Double> {
    val scale = minOf(297.0 / max(widthMm, heightMm), 215.9 / min(widthMm, heightMm).coerceAtLeast(1.0), 1.0)
    return widthMm * scale to heightMm * scale
}
