package com.outlandishomar.purepdf.tools.scan

import android.app.Application
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.outlandishomar.purepdf.tools.ToolFiles
import com.outlandishomar.purepdf.tools.ToolResult
import com.outlandishomar.purepdf.tools.scan.processing.Mode
import com.outlandishomar.purepdf.tools.scan.processing.OpticalMeasures
import com.outlandishomar.purepdf.tools.scan.processing.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Size of the page pictures in the review grid and the camera's corner. */
private const val THUMB_PX = 480

/** One photographed page. Its picture is made in the background; [working] while it is. */
class ScanPage(val id: Long, val optics: OpticalMeasures?) {
    /** The photo, the right way up. */
    var photo: File? = null
    /** The page's corners in the photo, in 0..1. */
    var quad by mutableStateOf(FullQuad)
    var image by mutableStateOf<PageImage?>(null)
    var working by mutableStateOf(true)
    /** Clockwise degrees, kept growing so the turn always springs clockwise. */
    var turn by mutableIntStateOf(0)
    /** Bumped by each edit, so an older result that lands late is thrown away. */
    var version = 0
}

enum class ScanStep { Camera, Review, Edges }

/** Everything a scan holds while it's open; kept when the screen turns or the theme changes. */
class ScanSession(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    val finder = DocumentFinder(context)

    /** null while OpenCV loads, false if it can't run on this phone. */
    var engineReady by mutableStateOf<Boolean?>(null)
        private set

    val pages = mutableStateListOf<ScanPage>()
    var step by mutableStateOf(ScanStep.Camera)
    var editing by mutableStateOf<ScanPage?>(null)
        private set
    var result by mutableStateOf<ToolResult?>(null)

    /** The live outline over the camera, corners in 0..1 of the preview. */
    var liveQuad by mutableStateOf<Quad?>(null)
        private set
    private var stabilizer = QuadStabilizer()

    /** A photo is being taken: the shutter waits, and the live outline rests. */
    var capturing by mutableStateOf(false)
        private set

    var torchOn by mutableStateOf(false)

    // The camera's threads live as long as the scan, so a photo that lands after the camera
    // screen closed still has somewhere to go.
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    // one big picture in memory at a time
    private val work = Mutex()
    private var nextId = 0L

    init {
        viewModelScope.launch(Dispatchers.Default) {
            val ok = ScanCv.load()
            if (ok) finder.load()
            withContext(Dispatchers.Main) { engineReady = ok }
        }
    }

    val anyWorking: Boolean get() = pages.any { it.working }

    // ── Camera ──

    /** Runs on the camera's analysis thread, for each frame it keeps. */
    fun analyzeFrame(bitmap: Bitmap, rotation: Int) {
        if (engineReady != true || capturing || step != ScanStep.Camera) return
        val quad = finder.findPage(bitmap, rotation, Mode.LIVE_ANALYSIS)
        viewModelScope.launch(Dispatchers.Main) {
            if (!capturing) liveQuad = stabilizer.update(quad)
        }
    }

    fun resetLive() {
        stabilizer = QuadStabilizer()
        liveQuad = null
    }

    fun startCapture(): Boolean {
        if (capturing || engineReady != true) return false
        capturing = true
        resetLive()
        return true
    }

    /** Called from any thread. */
    fun captureFailed() {
        viewModelScope.launch(Dispatchers.Main) { capturing = false }
        toast("The photo didn't work. Try again.")
    }

    /** The camera took a photo: [bitmap] as the sensor saw it, to be turned by [rotation]. */
    fun onPhoto(bitmap: Bitmap, rotation: Int, optics: OpticalMeasures?) {
        val page = ScanPage(nextId++, optics)
        viewModelScope.launch(Dispatchers.Main) {
            pages += page
            capturing = false
        }
        viewModelScope.launch(Dispatchers.Default) {
            work.withLock {
                var photo: Mat? = null
                try {
                    val file = ToolFiles.newTemp(context, "jpg")
                    val (mat, quad) = keepPhoto(bitmap, rotation, finder, file)
                    photo = mat
                    page.photo = file
                    val image = makePage(mat, quad, optics, ToolFiles.newTemp(context, "jpg"), THUMB_PX)
                    withContext(Dispatchers.Main) {
                        page.quad = quad
                        page.image = image
                        page.working = false
                    }
                } catch (e: Throwable) {
                    withContext(Dispatchers.Main) {
                        pages.remove(page)
                        toast(if (e is OutOfMemoryError) "This phone ran out of memory for that photo." else "That photo couldn't be used. Try again.")
                    }
                    page.photo?.delete()
                } finally {
                    photo?.release()
                }
            }
        }
    }

    // ── Review ──

    fun rotate(page: ScanPage) {
        page.turn += 90
    }

    fun remove(page: ScanPage) {
        pages.remove(page)
        page.version++
        // a page still being made deletes nothing yet; its files go when the scan closes
        if (!page.working) {
            page.photo?.delete()
            page.image?.file?.delete()
        }
    }

    fun move(from: Int, to: Int) {
        pages.add(to, pages.removeAt(from))
    }

    fun editEdges(page: ScanPage) {
        if (page.working || page.photo == null) return
        editing = page
        step = ScanStep.Edges
    }

    fun closeEdges() {
        editing = null
        step = ScanStep.Review
    }

    /** New corners for [page]: its picture is made again from the photo. */
    fun setEdges(page: ScanPage, quad: Quad) {
        closeEdges()
        if (quad == page.quad) return
        val photoFile = page.photo ?: return
        page.quad = quad
        page.working = true
        val version = ++page.version
        viewModelScope.launch(Dispatchers.Default) {
            work.withLock {
                var photo: Mat? = null
                try {
                    photo = loadPhoto(photoFile)
                    val image = makePage(photo, quad, page.optics, ToolFiles.newTemp(context, "jpg"), THUMB_PX)
                    withContext(Dispatchers.Main) {
                        if (page.version == version) {
                            page.image?.file?.delete()
                            page.image = image
                            page.working = false
                        } else {
                            image.file.delete()
                        }
                    }
                } catch (e: Throwable) {
                    withContext(Dispatchers.Main) {
                        if (page.version == version) page.working = false
                        toast("Those edges couldn't be used.")
                    }
                } finally {
                    photo?.release()
                }
            }
        }
    }

    /** The pages in order, ready to write. */
    fun pdfPages(): List<PdfPage> = pages.mapNotNull { p -> p.image?.let { PdfPage(it, p.turn) } }

    private fun toast(text: String) {
        viewModelScope.launch(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
    }

    override fun onCleared() {
        analysisExecutor.shutdown()
        captureExecutor.shutdown()
        finder.close()
    }
}
