package io.github.artcraftandroid.pdfcraft

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import io.github.artcraftandroid.pdfcraft.ui.AppMotion
import io.github.artcraftandroid.pdfcraft.ui.AppRoot
import io.github.artcraftandroid.pdfcraft.ui.AppViewModel
import io.github.artcraftandroid.pdfcraft.ui.DarkPdfColors
import io.github.artcraftandroid.pdfcraft.ui.FilePickKind
import io.github.artcraftandroid.pdfcraft.ui.LightPdfColors
import io.github.artcraftandroid.pdfcraft.ui.PdfcraftTheme
import io.github.artcraftandroid.pdfcraft.ui.ThemeChoice
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where Create PDF imports its files from when chosen directly from the popup. */
enum class CreateSource { Photos, Files }

/**
 * Runs one of pdfcraft's tools over the app: the Tools tab starts it with a [PdfTool], and it
 * finishes when the tool (or the document it opened) is closed. This is pdfcraft's MainActivity
 * without its Home; the app extends it for what depends on the app ([themeChoice],
 * [onDocumentSaved]).
 */
open class ToolHostActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** Light, dark, or as the phone. */
    protected open val themeChoice: ThemeChoice get() = ThemeChoice.System

    /** A tool saved a new PDF at [uri] (in Downloads, or the folder chosen for scans). */
    protected open fun onDocumentSaved(uri: Uri, name: String) = Unit

    private var pickKind = FilePickKind.Open
    private val pickMany = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> answered { vm.onFilesPicked(pickKind, uris) } }
    private val pickOne = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> answered { vm.onFilesPicked(pickKind, listOfNotNull(uri)) } }

    private val saveCopy = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> answered { vm.copyTo(uri) } }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> answered { vm.onScanPhoto(ok) } }
    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> answered { vm.addImage(uri) } }
    private val pickSignature = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> answered { vm.importSignatureImage(uri) } }
    private val pickPhotos = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris -> answered { vm.onPhotosPicked(uris) } }
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> answered { uri?.let(vm::addLocalFolder) } }
    private val pickScanFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> answered { vm.onScanFolderPicked(uri) } }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> answered { vm.onMicPermission(granted) } }

    /** Take a picker's answer, then stop waiting for it (in this order, so the tool never looks done in between). */
    private inline fun answered(take: () -> Unit) {
        take()
        vm.awaitingResult = false
    }

    private fun isDark(): Boolean = when (themeChoice) {
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
        ThemeChoice.System -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        PdfcraftRuntime.start(this)
        // transparent system bars with no contrast scrim: every screen paints the bands behind the
        // status bar and the navigation buttons itself, in its own colours (AppRoot)
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark() },
            navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark() },
        )
        window.isNavigationBarContrastEnforced = false
        // the surface of the app's theme, not the phone's, until the first frame and behind the pickers
        window.setBackgroundDrawable(ColorDrawable((if (isDark()) DarkPdfColors else LightPdfColors).surface.toArgb()))
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(PICK_KIND)?.let { name -> FilePickKind.entries.firstOrNull { it.name == name }?.let { pickKind = it } }
        // the window's recomposer gets pdfcraft's motion scale, so E-ink mode can stop every
        // animation; otherwise it follows Android's animator duration scale
        AppMotion.readSystem(this)
        AppMotion.eInk = vm.eInkMode
        window.decorView.compositionContext = window.decorView.createLifecycleAwareWindowRecomposer(AppMotion, lifecycle)
        if (savedInstanceState == null) begin(intent)
        collectRequests()
        setContent {
            PdfcraftTheme(themeChoice, eInk = vm.eInkMode) {
                AppRoot(
                    vm,
                    onPickSignatureImage = { pickSignature.launchSafely(IMAGES) },
                    onDone = ::close,
                )
            }
        }
    }

    /** What the intent asks for: a tool, or the licences. */
    private fun begin(intent: Intent) {
        when (val what = intent.getStringExtra(EXTRA_SHOW)) {
            SHOW_LICENCES -> vm.showLicences = true
            SHOW_CREATE_PHOTOS -> vm.pickPhotosToPdf()
            SHOW_CREATE_FILES -> vm.pickFiles(FilePickKind.Create)
            else -> PdfTool.entries.firstOrNull { it.name == what }?.let(vm::start)
        }
    }

    /** Back to PurePdf, with any message not yet shown as a toast over it. */
    private fun close() {
        if (isFinishing) return
        while (true) {
            val m = vm.messages.tryReceive().getOrNull() ?: break
            Toast.makeText(applicationContext, m.text, Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICK_KIND, pickKind.name)
    }

    /** The view model's requests that need the activity: other apps, pickers, the camera, printing. */
    private fun collectRequests() {
        lifecycleScope.launch { for (i in vm.intents) launchSafely { startActivity(i) } }
        lifecycleScope.launch { for ((uri, name) in vm.savedDocuments) onDocumentSaved(uri, name) }
        lifecycleScope.launch { for ((file, name) in vm.prints) print(file, name) }
        lifecycleScope.launch { for (name in vm.saveCopyRequests) saveCopy.launchSafely(name) }
        lifecycleScope.launch {
            for (kind in vm.filePicks) {
                pickKind = kind
                when (kind) {
                    FilePickKind.Combine -> pickMany.launchSafely(arrayOf("application/pdf", "image/*", "text/plain") + OFFICE_TYPES)
                    FilePickKind.Create -> pickMany.launchSafely(arrayOf("image/*", "text/plain", "application/pdf") + OFFICE_TYPES)
                    FilePickKind.Insert, FilePickKind.Open -> pickOne.launchSafely(arrayOf("application/pdf"))
                    // .p12 / .pfx: providers type them as PKCS #12, or not at all
                    FilePickKind.DigitalId -> pickOne.launchSafely(arrayOf("application/x-pkcs12", "application/pkcs12", "application/octet-stream"))
                }
            }
        }
        lifecycleScope.launch {
            for (f in vm.cameraShots) takePhoto.launchSafely(FileProvider.getUriForFile(this@ToolHostActivity, "$packageName.files", f))
        }
        lifecycleScope.launch { for (d in vm.imagePicks) pickImage.launchSafely(IMAGES) }
        lifecycleScope.launch { for (u in vm.photoPicks) pickPhotos.launchSafely(IMAGES) }
        // the folder picker opens at Documents, where PDFs usually are (Download itself can't be chosen)
        val documents = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")
        lifecycleScope.launch { for (u in vm.accessRequests) pickFolder.launchSafely(documents) }
        lifecycleScope.launch { for (u in vm.scanFolderRequests) pickScanFolder.launchSafely(documents) }
        lifecycleScope.launch {
            for (u in vm.micRequests) {
                // refused before: explain first; otherwise Android's own prompt
                if (shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)) vm.micRationale = true
                else micPermission.launchSafely(android.Manifest.permission.RECORD_AUDIO)
            }
        }
        // keep the screen on while reading, if asked, until half an hour without a touch
        lifecycleScope.launch {
            while (true) {
                val on = vm.keepScreenOn && vm.document != null && System.currentTimeMillis() - lastTouch < 30L * 60 * 1000
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                delay(5_000)
            }
        }
    }

    private var lastTouch = System.currentTimeMillis()

    // a keyboard (or desktop mode): keys the viewer takes when no text field has them
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        vm.viewerKey(keyCode, event.isCtrlPressed) || super.onKeyDown(keyCode, event)

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouch = System.currentTimeMillis()
    }

    private inline fun launchSafely(block: () -> Unit): Boolean {
        try {
            block()
            return true
        } catch (e: ActivityNotFoundException) {
            vm.tell(getString(R.string.main_error_no_app))
        } catch (e: SecurityException) {
            vm.tell(getString(R.string.main_error_not_allowed))
        }
        return false
    }

    /** Open a picker and wait for its answer. */
    private fun <T> ActivityResultLauncher<T>.launchSafely(input: T) {
        vm.awaitingResult = launchSafely { launch(input) }
    }

    override fun onPause() {
        super.onPause()
        vm.onPause()
    }

    override fun onResume() {
        super.onResume()
        AppMotion.readSystem(this)
        vm.onResumed()
    }

    /** Hand [file] to Android's print framework. */
    private fun print(file: File, name: String) {
        val pm = getSystemService(PrintManager::class.java) ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
                if (cancel?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
            }

            override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancel: CancellationSignal?, callback: WriteResultCallback) {
                try {
                    file.inputStream().use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        runCatching { pm.print(name, adapter, null) }.onFailure { vm.tell(getString(R.string.main_error_print_not_allowed)) }
    }

    companion object {
        private const val EXTRA_SHOW = "show"
        private const val SHOW_LICENCES = "licences"
        private const val SHOW_CREATE_PHOTOS = "create_photos"
        private const val SHOW_CREATE_FILES = "create_files"
        private const val PICK_KIND = "pickKind"
        private val IMAGES = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

        fun toolIntent(context: Context, host: Class<out Activity>, tool: PdfTool): Intent = Intent(context, host).putExtra(EXTRA_SHOW, tool.name)

        fun createPdfIntent(context: Context, host: Class<out Activity>, source: CreateSource): Intent = Intent(context, host).putExtra(
            EXTRA_SHOW,
            when (source) {
                CreateSource.Photos -> SHOW_CREATE_PHOTOS
                CreateSource.Files -> SHOW_CREATE_FILES
            },
        )

        fun licencesIntent(context: Context, host: Class<out Activity>): Intent = Intent(context, host).putExtra(EXTRA_SHOW, SHOW_LICENCES)
    }
}

/**
 * Office documents Create PDF and Combine accept: Word, Excel and PowerPoint (the engine converts
 * the current formats; the older binary ones are offered so it can say to resave them), and RTF.
 */
private val OFFICE_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
    "application/rtf", "text/rtf",
)
