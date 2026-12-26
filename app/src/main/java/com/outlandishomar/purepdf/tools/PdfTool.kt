package com.outlandishomar.purepdf.tools

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.ui.graphics.vector.ImageVector

/** What the system picker asks for when a tool's card is tapped; Camera opens the camera instead. */
enum class ToolInput { Pdf, Pdfs, Images, Camera }

/** The tools of the Tools tab, in the order their cards are shown. */
enum class PdfTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val input: ToolInput,
) {
    Scan("Scan", "Turn paper into a clean PDF", Icons.Outlined.DocumentScanner, ToolInput.Camera),
    Merge("Merge", "Join PDFs into one", Icons.Outlined.CallMerge, ToolInput.Pdfs),
    Split("Split", "Take pages into a new file", Icons.Outlined.ContentCut, ToolInput.Pdf),
    DeletePages("Delete Pages", "Remove pages you don't need", Icons.Outlined.DeleteOutline, ToolInput.Pdf),
    Rotate("Rotate", "Turn pages the right way", Icons.Outlined.RotateRight, ToolInput.Pdf),
    Reorder("Reorder", "Drag pages into order", Icons.Outlined.SwapVert, ToolInput.Pdf),
    Compress("Compress", "Make the file smaller", Icons.Outlined.Compress, ToolInput.Pdf),
    ImagesToPdf("Images to PDF", "Turn photos into a PDF", Icons.Outlined.PhotoLibrary, ToolInput.Images),
    PdfToImages("PDF to Images", "Save each page as a picture", Icons.Outlined.Image, ToolInput.Pdf);

    companion object {
        val supported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N

        fun byName(name: String?): PdfTool? = entries.firstOrNull { it.name == name }
    }
}
