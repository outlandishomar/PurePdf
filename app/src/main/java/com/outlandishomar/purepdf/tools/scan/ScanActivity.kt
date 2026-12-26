package com.outlandishomar.purepdf.tools.scan

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.outlandishomar.purepdf.tools.LocalPalette
import com.outlandishomar.purepdf.tools.ToolFiles
import com.outlandishomar.purepdf.tools.toolPalette
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

/** The Scan tool: photograph pages, fix them up, save them as one PDF. Opened once the camera is allowed. */
class ScanActivity : ComponentActivity() {

    private val session: ScanSession by viewModels()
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
        // the screen stays on while pages are being taken
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onCreate(savedInstanceState)

        // the camera can be taken away in Settings while the app is in the background
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Scan needs the camera to take pictures of pages.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // leftovers of a tool that didn't close cleanly
        if (savedInstanceState == null) ToolFiles.clear(this)
        PDFBoxResourceLoader.init(applicationContext)

        // before Android 10, saving in Downloads/PurePdf needs this; without it the file goes to the app's own folder
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && savedInstanceState == null &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            askToWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalPalette provides palette) {
                    LaunchedEffect(session.engineReady) {
                        if (session.engineReady == false) {
                            Toast.makeText(this@ScanActivity, "Scan can't run on this phone.", Toast.LENGTH_LONG).show()
                            finish()
                        }
                    }
                    ScanRoot(session, onExit = ::finish)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) ToolFiles.clear(this)
    }
}
