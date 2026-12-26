package com.outlandishomar.purepdf

import android.content.Context
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.toArgb
import androidx.activity.result.PickVisualMediaRequest
import com.outlandishomar.purepdf.tools.PdfTool
import com.outlandishomar.purepdf.tools.ToolActivity
import com.outlandishomar.purepdf.tools.ToolInput
import com.outlandishomar.purepdf.tools.scan.ScanActivity
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.provider.OpenableColumns
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner

// Simple data class for recent files
data class RecentPdf(val uri: String, val name: String, val timestamp: Long, val isFavorite: Boolean = false)

object RecentsManager {
    private const val RECENT_FILES = "recents"
    
    fun saveRecent(context: Context, uri: Uri, name: String) {
        val prefs = context.getSharedPreferences(RECENT_FILES, Context.MODE_PRIVATE)
        val currentList = getRecents(context).toMutableList()
        val existingItem = currentList.find { it.uri == uri.toString() }
        val isFav = existingItem?.isFavorite ?: false
        
        // Remove existing item to move to top
        currentList.removeAll { it.uri == uri.toString() }
        
        // Add new item to top
        currentList.add(0, RecentPdf(uri.toString(), name, System.currentTimeMillis(), isFav))
        
        // Keep only top 20
        // removeAt(lastIndex) بدل removeLast(): الأخيرة بتتحول لدالة Java 21 مش موجودة قبل أندرويد 15
        while (currentList.size > 20) {
            currentList.removeAt(currentList.lastIndex)
        }
        
        // Serialize
        val serializedString = currentList.joinToString(";;;") { "${it.uri}|${it.name}|${it.timestamp}|${it.isFavorite}" }
        prefs.edit().putString(RECENT_FILES, serializedString).apply()
    }
    
    fun getRecents(context: Context): List<RecentPdf> {
        val prefs = context.getSharedPreferences(RECENT_FILES, Context.MODE_PRIVATE)
        val recentString = prefs.getString(RECENT_FILES, "") ?: ""
        if (recentString.isBlank()) return emptyList()
        
        return recentString.split(";;;").mapNotNull { part ->
            val data = part.split("|")
            if (data.size >= 3) {
                val isFav = if (data.size >= 4) data[3].toBoolean() else false
                RecentPdf(data[0], data[1], data[2].toLongOrNull() ?: 0L, isFav)
            } else null
        }
    }

    fun removeRecent(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(RECENT_FILES, Context.MODE_PRIVATE)
        val currentList = getRecents(context).toMutableList()
        currentList.removeAll { it.uri == uri.toString() }
        val serializedString = currentList.joinToString(";;;") { "${it.uri}|${it.name}|${it.timestamp}|${it.isFavorite}" }
        prefs.edit().putString(RECENT_FILES, serializedString).apply()
    }

    fun toggleFavorite(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(RECENT_FILES, Context.MODE_PRIVATE)
        val currentList = getRecents(context).toMutableList()
        val index = currentList.indexOfFirst { it.uri == uri.toString() }
        if (index != -1) {
            val item = currentList[index]
            currentList[index] = item.copy(isFavorite = !item.isFavorite)
            val serializedString = currentList.joinToString(";;;") { "${it.uri}|${it.name}|${it.timestamp}|${it.isFavorite}" }
            prefs.edit().putString(RECENT_FILES, serializedString).apply()
        }
    }
}

fun getFileName(context: Context, uri: Uri): String {
    var result: String? = null
    if (uri.scheme == "content") {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    result = cursor.getString(index)
                }
            }
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result ?: "Unknown Document"
}

private const val PICKING_FOR = "pickingFor"

class MainActivity : AppCompatActivity() {

    // a tool's files are chosen here, over the Tools tab: the tool only opens once it has them
    private var pickingFor: String? = null
    private val toolPdf = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> startTool(listOfNotNull(uri)) }
    private val toolFiles = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> startTool(uris) }
    private val toolImages = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris -> startTool(uris) }
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startScan()
        else Toast.makeText(this, "Scan needs the camera to take pictures of pages.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickingFor = savedInstanceState?.getString(PICKING_FOR)

        val openPdfLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                } catch (e: SecurityException) {
                    e.printStackTrace()
                }
                val name = getFileName(this, uri)
                RecentsManager.saveRecent(this, uri, name)
                openPDFFile(uri)
            }
        }

        // List files picker
        val pendingListFiles = mutableStateOf<List<Uri>>(emptyList())

        val listFilesPickerLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            uris.forEach { uri ->
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {}
            }
            pendingListFiles.value = uris
        }

        // List page navigation state
        val openListName = mutableStateOf<String?>(null)
        
        handleIncomingIntent(intent)

        setContent {
            val prefs = remember { getSharedPreferences("purepdf_settings", MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> systemDark
            }
            // Override the configuration so isSystemInDarkTheme() respects the app setting everywhere
            val currentConfig = LocalConfiguration.current
            val overriddenConfig = remember(darkTheme, currentConfig) {
                Configuration(currentConfig).apply {
                    uiMode = if (darkTheme) {
                        (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or android.content.res.Configuration.UI_MODE_NIGHT_YES
                    } else {
                        (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or android.content.res.Configuration.UI_MODE_NIGHT_NO
                    }
                }
            }
            CompositionLocalProvider(LocalConfiguration provides overriddenConfig) {
                MaterialTheme(
                    colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()
                ) {
                // The window behind everything (what shows while a page slides, and under the
                // system bars) and the bars' icons follow the app's theme, not the system's
                val windowColor = MaterialTheme.colorScheme.surface.toArgb()
                LaunchedEffect(darkTheme, windowColor) {
                    window.setBackgroundDrawable(ColorDrawable(windowColor))
                    val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { darkTheme }
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                    // no grey band behind the navigation buttons
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
                }
                var recentItems by remember { mutableStateOf(emptyList<RecentPdf>()) }
                val lifecycleOwner = LocalLifecycleOwner.current
                
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            recentItems = RecentsManager.getRecents(this@MainActivity)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }
                
                HomeScreen(
                    recentItems = recentItems,
                    onOpenPdfClick = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                    onRecentClick = { item -> 
                        val uri = Uri.parse(item.uri)
                        if (!openKnownFile(uri, item.name)) {
                            RecentsManager.removeRecent(this@MainActivity, uri)
                            recentItems = RecentsManager.getRecents(this@MainActivity)
                        }
                    },
                    onToggleFavorite = { item ->
                        val uri = Uri.parse(item.uri)
                        RecentsManager.toggleFavorite(this@MainActivity, uri)
                        recentItems = RecentsManager.getRecents(this@MainActivity)
                    },
                    onToolClick = ::openTool,
                    onLicencesClick = {
                        startActivity(Intent(this@MainActivity, LicensesActivity::class.java))
                    },
                    onThemeChanged = { newTheme ->
                        prefs.edit().putString("theme", newTheme).apply()
                        themeMode = newTheme
                    },
                    currentTheme = themeMode,
                    onListClick = { listName ->
                        openListName.value = listName
                    },
                    onPickFiles = {
                        listFilesPickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    pendingFiles = pendingListFiles.value,
                    onClearPendingFiles = {
                        pendingListFiles.value = emptyList()
                    },
                    onFileClick = { uriString -> openKnownFile(Uri.parse(uriString)) }
                )

                // List detail page
                if (openListName.value != null) {
                    ListPage(
                        listName = openListName.value!!,
                        onBack = { openListName.value = null },
                        onFileClick = { uriString -> openKnownFile(Uri.parse(uriString)) },
                        onPickFiles = {
                            listFilesPickerLauncher.launch(arrayOf("application/pdf"))
                        },
                        pendingFiles = pendingListFiles.value,
                        onClearPendingFiles = {
                            pendingListFiles.value = emptyList()
                        }
                    )
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent?.action == Intent.ACTION_VIEW && incomingIntent.data != null) {
            val uri = incomingIntent.data!!
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
            val name = getFileName(this, uri)
            RecentsManager.saveRecent(this, uri, name)
            openPDFFile(uri)
        }
    }

    /**
     * Open a file from Recent or a list. What the app made itself (the tools' results) can be read
     * without a lasting permission, so a file only counts as gone when it really can't be read.
     */
    private fun openKnownFile(uri: Uri, knownName: String? = null): Boolean {
        val readable = try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            true
        } catch (e: SecurityException) {
            try {
                contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (e: Exception) {
                false
            }
        }
        if (!readable) {
            Toast.makeText(this, "File unavailable", Toast.LENGTH_SHORT).show()
            return false
        }
        RecentsManager.saveRecent(this, uri, knownName ?: getFileName(this, uri))
        openPDFFile(uri)
        return true
    }

    private fun openTool(tool: PdfTool) {
        if (!toolsSupported()) return
        if (tool.input == ToolInput.Camera) {
            openScan()
            return
        }
        pickingFor = tool.name
        try {
            when (tool.input) {
                ToolInput.Pdf -> toolPdf.launch("application/pdf")
                ToolInput.Pdfs -> toolFiles.launch("application/pdf")
                ToolInput.Images -> toolImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                ToolInput.Camera -> Unit
            }
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app to choose files with", Toast.LENGTH_LONG).show()
        }
    }

    /** Scan: the camera is asked for here, over the Tools tab, the first time. */
    private fun openScan() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            Toast.makeText(this, "This device has no camera.", Toast.LENGTH_LONG).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startScan()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startScan() {
        startActivity(Intent(this, ScanActivity::class.java))
    }

    /** The files for the tool tapped last were chosen, or none were. */
    private fun startTool(files: List<Uri>) {
        val tool = PdfTool.byName(pickingFor)
        pickingFor = null
        if (tool != null && files.isNotEmpty()) startActivity(ToolActivity.intent(this, tool, files))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICKING_FOR, pickingFor)
    }

    private fun toolsSupported(): Boolean {
        if (!PdfTool.supported) Toast.makeText(this, "The tools need Android 7 or newer", Toast.LENGTH_LONG).show()
        return PdfTool.supported
    }

    fun openPDFFile(uri: Uri? = null) {
        val intent = Intent(this@MainActivity, PDFViewer::class.java)
        if (uri != null) {
            intent.data = uri
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val uriToOpen = Bundle()
        uriToOpen.putString("uri", uri?.toString() ?: "") //Your id
        intent.putExtras(uriToOpen) //Put your id to your next Intent
        startActivity(intent)
    }
}
