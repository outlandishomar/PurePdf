package io.github.artcraftandroid.pdfcraft.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.pdfcraft.PdfTool
import io.github.artcraftandroid.pdfcraft.ToolCategory
import io.github.artcraftandroid.pdfcraft.ui.PdfcraftTheme
import io.github.artcraftandroid.pdfcraft.ui.ThemeChoice
import io.github.artcraftandroid.pdfcraft.ui.pdfColors

/** A file row of the view model's lists. */
data class FileRow(
    val key: String,
    val name: String,
    /** A local path to draw its thumbnail from, if there is one. */
    val thumbPath: String?,
    val location: String,
    val date: Long,
    val size: Long,
    val starred: Boolean,
    val open: () -> Unit,
)

/** A tool that starts by choosing a PDF. */
enum class FileTool { Edit, FillSign, Organize, Compress, Export, Protect, Comment, Crop, Ocr }

/** A tool's pale tile behind its icon, from its hue. */
private fun tint(hue: Color, dark: Boolean): Color =
    if (dark) Color(hue.red * 0.22f + 0.07f, hue.green * 0.22f + 0.07f, hue.blue * 0.22f + 0.09f) else Color(hue.red * 0.12f + 0.88f, hue.green * 0.12f + 0.88f, hue.blue * 0.12f + 0.88f)

/**
 * Every tool, by category (All, Create, Edit, Convert), as outlined cards: pdfcraft's Tools
 * tab, shown inside PurePdf's. [onTool] opens the one tapped.
 */
@Composable
fun ToolsTab(dark: Boolean, onTool: (PdfTool) -> Unit) {
    PdfcraftTheme(if (dark) ThemeChoice.Dark else ThemeChoice.Light) {
        val c = pdfColors
        var cat by rememberSaveable { mutableStateOf(ToolCategory.All) }
        Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
            // text tabs with a 2 dp underline under the chosen one
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                for (k in ToolCategory.entries) {
                    Column(Modifier.clickable(role = Role.Tab) { cat = k }.width(IntrinsicSize.Max)) {
                        Text(stringResource(k.label), color = if (k == cat) c.label else c.textTertiary, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = if (k == cat) FontWeight.SemiBold else FontWeight.Normal)
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (k == cat) c.label else Color.Transparent))
                    }
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(140.dp), modifier = Modifier.weight(1f),
                // room at the end for the Open button floating over the list
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(
                    PdfTool.entries.filter { cat == ToolCategory.All || cat in it.categories }.sortedBy { t -> cat.order.indexOf(t.name).takeIf { it >= 0 } ?: Int.MAX_VALUE },
                    key = { it.name },
                ) { t ->
                    val name = stringResource(t.label)
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(12.dp)).clickable { onTool(t) }.padding(16.dp).semantics { contentDescription = name },
                    ) {
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(5.dp)).background(tint(t.hue, c.dark)), contentAlignment = Alignment.Center) {
                            Icon(t.icon, null, tint = t.hue, modifier = Modifier.size(32.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(name, color = c.label, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(t.about), color = c.label, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                }
            }
        }
    }
}
