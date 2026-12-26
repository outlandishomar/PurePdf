package com.outlandishomar.purepdf

import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.outlandishomar.purepdf.tools.CircleIconButton
import com.outlandishomar.purepdf.tools.LocalPalette
import com.outlandishomar.purepdf.tools.toolPalette

private val licenses = listOf(
    "PurePdf" to "GPL-3.0",
    "Sav PDF Viewer Pro, by Saverio Morelli" to "GPL-3.0. PurePdf's reader is a fork of it.",
    "PdfBox-Android, Apache PDFBox" to "Apache-2.0. The engine of the Tools tab.",
    "AndroidPdfViewer" to "Apache-2.0",
    "PdfiumAndroid" to "Apache-2.0",
    "FairScan, by the FairScan authors" to "GPL-3.0. Scan finds and cleans up pages with its code.",
    "FairScan segmentation model" to "GPL-3.0. The model that finds the page in a photo.",
    "OpenCV" to "Apache-2.0. Flattens and cleans up scanned pages.",
    "LiteRT (TensorFlow Lite)" to "Apache-2.0. Runs the page-finding model on the phone.",
    "CameraX" to "Apache-2.0",
    "AndroidX, Jetpack Compose, Material Components" to "Apache-2.0",
    "Kotlin, Kotlin coroutines" to "Apache-2.0",
)

/** The open-source licenses of what the app is built from. */
class LicensesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = when (getSharedPreferences("purepdf_settings", MODE_PRIVATE).getString("theme", "system")) {
            "light" -> false
            "dark" -> true
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        val p = toolPalette(dark)
        window.setBackgroundDrawable(ColorDrawable(p.bg.toArgb()))
        super.onCreate(savedInstanceState)

        setContent {
            CompositionLocalProvider(LocalPalette provides p) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(p.bg)
                        .systemBarsPadding()
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = ::finish)
                    }
                    Text(
                        "Licenses",
                        fontFamily = sfProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        letterSpacing = (-0.6).sp,
                        color = p.text,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 32.dp)
                    ) {
                        for ((name, license) in licenses) {
                            Spacer(Modifier.height(18.dp))
                            Text(name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(license, color = p.subText, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
