package io.github.artcraftandroid.pdfcraft

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.artcraftandroid.pdfcraft.ui.LucideIcons
import io.github.artcraftandroid.pdfcraft.ui.viewer.ToolHues

/** The tools of the Tools tab, in the order All lists them. */
enum class PdfTool(
    internal val icon: ImageVector,
    @StringRes internal val label: Int,
    @StringRes internal val about: Int,
    internal val hue: Color,
    internal val categories: Set<ToolCategory>,
) {
    FillSign(LucideIcons.Signature, R.string.common_tool_fill_sign, R.string.home_about_fill_sign, ToolHues.sign, emptySet()),
    Comment(LucideIcons.MessageSquareText, R.string.home_tool_add_comment, R.string.home_about_comment, ToolHues.comment, emptySet()),
    Create(LucideIcons.FilePlus2, R.string.common_tool_create_pdf, R.string.home_about_create, ToolHues.create, setOf(ToolCategory.Create)),
    Combine(LucideIcons.Combine, R.string.common_tool_combine, R.string.home_about_combine, ToolHues.combine, setOf(ToolCategory.Create, ToolCategory.Edit)),
    Organize(LucideIcons.LayoutGrid, R.string.common_tool_organize, R.string.home_about_organize, ToolHues.organize, setOf(ToolCategory.Edit)),
    Crop(LucideIcons.Crop, R.string.common_tool_crop, R.string.home_about_crop, ToolHues.crop, setOf(ToolCategory.Edit)),
    Edit(LucideIcons.FilePenLine, R.string.common_tool_edit_pdf, R.string.home_about_edit, ToolHues.edit, setOf(ToolCategory.Edit)),
    Compress(LucideIcons.FileArchive, R.string.common_tool_compress, R.string.home_about_compress, ToolHues.compress, setOf(ToolCategory.Convert)),
    Export(LucideIcons.FileOutput, R.string.common_tool_export, R.string.home_about_export, ToolHues.export, setOf(ToolCategory.Convert)),
    Protect(LucideIcons.FileLock2, R.string.common_tool_set_password, R.string.home_about_protect, ToolHues.protect, setOf(ToolCategory.Edit)),
    ;

    companion object {
        /** The native engine ships for these processors and needs Android 10. */
        val supported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" || it == "x86_64" }
    }
}

/** The categories along the top of the Tools tab. */
enum class ToolCategory(@StringRes internal val label: Int, internal val order: List<String> = emptyList()) {
    All(R.string.home_category_all),
    Create(R.string.home_category_create),

    // these two list their tools in an order of their own
    Edit(R.string.home_category_edit, listOf("Edit", "Crop", "Organize", "Combine", "Protect")),
    Convert(R.string.home_category_convert, listOf("Export", "Compress")),
}
