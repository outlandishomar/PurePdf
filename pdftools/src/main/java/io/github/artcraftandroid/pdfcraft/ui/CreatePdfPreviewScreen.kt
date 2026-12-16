package io.github.artcraftandroid.pdfcraft.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.pdfcraft.engine.toBitmap
import io.github.artcraftandroid.pdfcraft.ui.viewer.TextMarkup
import io.github.artcraftandroid.pdfcraft.ui.viewer.ViewerTool
import kotlinx.coroutines.withContext

private val PurePdfAccentRed = Color(0xFFCC3333)

/**
 * Preview screen shown right after Create PDF finishes: clean header with page count,
 * vertical rounded page cards, share button, and a floating bottom pill bar with
 * Edit / Comment / Highlight / Sign + Export PDF CTA.
 */
@Composable
fun CreatePdfPreviewScreen(vm: AppViewModel, doc: OpenDocument) {
    val c = pdfColors
    val isDark = c.dark
    val bgColor = if (isDark) Color(0xFF121212) else Color.White
    val titleColor = if (isDark) Color.White else Color(0xFF111111)
    val subTextColor = if (isDark) Color(0xFFB5B5B8) else Color(0xFF666666)
    val pillBgColor = if (isDark) Color(0xFF242426) else Color(0xFFEEEEEE)
    val cardBorderColor = if (isDark) Color(0xFF2E2E32) else Color(0xFFE0E0E4)
    val cardPlaceholderColor = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF4F4F6)
    val bottomBarColor = if (isDark) Color(0xFF1E1E22).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f)
    val bottomBarBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val thumbs = remember(doc.info.generation) { mutableStateMapOf<Int, ImageBitmap>() }
    val view = LocalView.current

    BackHandler { vm.closeDocument() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 56.dp, bottom = 104.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp),
                ) {
                    Text(
                        text = "Create PDF",
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        letterSpacing = (-0.5).sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = LucideIcons.FilePlus2,
                            contentDescription = null,
                            tint = PurePdfAccentRed,
                            modifier = Modifier.size(24.dp),
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillBgColor)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (doc.pageCount == 1) "1 page" else "${doc.pageCount} pages",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = subTextColor,
                            )
                        }
                    }
                }
            }

            itemsIndexed(doc.info.pages, key = { i, _ -> "${doc.info.generation}-$i" }) { i, p ->
                LaunchedEffect(i, doc.info.generation) {
                    if (thumbs[i] == null) {
                        val eng = vm.engine ?: return@LaunchedEffect
                        val scale = 720f / maxOf(p.width, p.height).coerceAtLeast(1f)
                        val img = runCatching {
                            withContext(eng.thumbnails) {
                                eng.session.renderPage(doc.id, i.toUInt(), scale, null).toBitmap().asImageBitmap()
                            }
                        }.getOrNull()
                        if (img != null) thumbs[i] = img
                    }
                }
                val ratio = (p.width / p.height.coerceAtLeast(1f)).coerceIn(0.6f, 1.4f)
                Box(
                    modifier = Modifier
                        .width(236.dp)
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardPlaceholderColor)
                        .border(1.5.dp, cardBorderColor, RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            doc.viewer.goToPage(i)
                            vm.createPreview = false
                        },
                ) {
                    thumbs[i]?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = "Page ${i + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF141414).copy(alpha = 0.78f))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Page ${i + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        // Top bar fade + Back & Share only (no More / no Search)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(bgColor, bgColor.copy(alpha = 0.85f), Color.Transparent),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { vm.closeDocument() },
                    ),
            ) {
                Icon(LucideIcons.ArrowLeft, contentDescription = "Back", tint = titleColor, modifier = Modifier.size(24.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { vm.share(doc) },
                    ),
            ) {
                Icon(LucideIcons.Share2, contentDescription = "Share", tint = titleColor, modifier = Modifier.size(22.dp))
            }
        }

        // Floating Bottom Pill Toolbar (Edit, Comment, Highlight, Sign + Export PDF)
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = bottomBarColor,
            border = BorderStroke(1.dp, bottomBarBorder),
            shadowElevation = 14.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PreviewBarTool(
                    icon = LucideIcons.FilePenLine,
                    label = "Edit",
                    tint = titleColor,
                    labelColor = subTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        vm.createPreview = false
                        vm.enterTool(doc, ViewerTool.Edit)
                    },
                )
                PreviewBarTool(
                    icon = LucideIcons.MessageSquareText,
                    label = "Comment",
                    tint = titleColor,
                    labelColor = subTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        vm.createPreview = false
                        vm.enterTool(doc, ViewerTool.Comment)
                    },
                )
                PreviewBarTool(
                    icon = LucideIcons.Highlighter,
                    label = "Highlight",
                    tint = titleColor,
                    labelColor = subTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        vm.createPreview = false
                        doc.controller.markup = TextMarkup.Highlight
                        vm.enterTool(doc, ViewerTool.Markup)
                    },
                )
                PreviewBarTool(
                    icon = LucideIcons.Signature,
                    label = "Sign",
                    tint = titleColor,
                    labelColor = subTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        vm.createPreview = false
                        vm.enterTool(doc, ViewerTool.FillSign)
                    },
                )
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = PurePdfAccentRed,
                    modifier = Modifier
                        .height(46.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            vm.openExport(doc)
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Export PDF",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = LucideIcons.FileOutput,
                            contentDescription = "Export PDF",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewBarTool(
    icon: ImageVector,
    label: String,
    tint: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
        )
    }
}
