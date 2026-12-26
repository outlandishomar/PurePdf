package com.outlandishomar.purepdf.tools

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

/** Runs one tool on the files chosen in the Tools tab, then shows what it made. */
class ToolActivity : ComponentActivity() {

    private val askToWrite = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun isDark(): Boolean = when (getSharedPreferences("purepdf_settings", MODE_PRIVATE).getString("theme", "system")) {
        "light" -> false
        "dark" -> true
        else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = isDark()
        val transparent = android.graphics.Color.TRANSPARENT
        val bars = SystemBarStyle.auto(transparent, transparent) { dark }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        val palette = toolPalette(dark)
        window.setBackgroundDrawable(ColorDrawable(palette.bg.toArgb()))
        super.onCreate(savedInstanceState)

        val tool = PdfTool.byName(intent.getStringExtra(EXTRA_TOOL))
        val files = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_FILES, Uri::class.java).orEmpty()
        if (tool == null || files.isEmpty()) {
            finish()
            return
        }
        // leftovers of a tool that didn't close cleanly
        if (savedInstanceState == null) ToolFiles.clear(this)
        PDFBoxResourceLoader.init(applicationContext)

        // before Android 10, saving in Downloads/PurePdf needs this; without it the files go to the app's own folder
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && savedInstanceState == null &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            askToWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalPalette provides palette) {
                    ToolRoot(tool, files, onExit = ::finish)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) ToolFiles.clear(this)
    }

    companion object {
        private const val EXTRA_TOOL = "tool"
        private const val EXTRA_FILES = "files"

        /** Opens [tool] on [files], letting it read them. */
        fun intent(context: Context, tool: PdfTool, files: List<Uri>): Intent {
            val intent = Intent(context, ToolActivity::class.java)
                .putExtra(EXTRA_TOOL, tool.name)
                .putParcelableArrayListExtra(EXTRA_FILES, ArrayList(files))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri(null, files.first()).apply {
                files.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            return intent
        }
    }
}

@Composable
private fun ToolRoot(tool: PdfTool, files: List<Uri>, onExit: () -> Unit) {
    val context = LocalContext.current
    val opener = remember { PdfOpener(context) }
    var result by remember { mutableStateOf<ToolResult?>(null) }
    val show: (ToolResult) -> Unit = { result = it }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = result,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith fadeOut(tween(150))
            },
            contentKey = { it != null },
            label = "toolDone",
        ) { done ->
            if (done != null) {
                DoneScreen(
                    done,
                    onOpen = {
                        val first = done.files.first()
                        if (first.mime == PDF_MIME) openInReader(context, first) else openInViewer(context, first)
                    },
                    onShare = { shareFiles(context, done.files) },
                    onDone = onExit,
                )
            } else {
                val uri = files.first()
                when (tool) {
                    PdfTool.Merge -> MergeScreen(files, opener, onExit, show)
                    PdfTool.Split -> SplitScreen(uri, opener, onExit, show)
                    PdfTool.DeletePages -> DeletePagesScreen(uri, opener, onExit, show)
                    PdfTool.Rotate -> RotateScreen(uri, opener, onExit, show)
                    PdfTool.Reorder -> ReorderScreen(uri, opener, onExit, show)
                    PdfTool.Compress -> CompressScreen(uri, opener, onExit, show)
                    PdfTool.ImagesToPdf -> ImagesToPdfScreen(files, onExit, show)
                    PdfTool.PdfToImages -> PdfToImagesScreen(uri, opener, onExit, show)
                    // Scan has its own screen (ScanActivity) and never comes here
                    PdfTool.Scan -> LaunchedEffect(Unit) { onExit() }
                }
            }
        }
        opener.request?.let { PasswordDialog(it) }
    }
}
