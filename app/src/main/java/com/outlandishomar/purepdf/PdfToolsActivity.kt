package com.outlandishomar.purepdf

import android.net.Uri
import io.github.artcraftandroid.pdfcraft.ToolHostActivity
import io.github.artcraftandroid.pdfcraft.ui.ThemeChoice

/** Runs the Tools tab's tools (the pdftools module) in PurePdf's theme, adding their results to Recent. */
class PdfToolsActivity : ToolHostActivity() {
    override val themeChoice: ThemeChoice
        get() = when (getSharedPreferences("purepdf_settings", MODE_PRIVATE).getString("theme", "system")) {
            "light" -> ThemeChoice.Light
            "dark" -> ThemeChoice.Dark
            else -> ThemeChoice.System
        }

    override fun onDocumentSaved(uri: Uri, name: String) = RecentsManager.saveRecent(this, uri, name)
}
