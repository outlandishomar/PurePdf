package com.outlandishomar.purepdf.tools.scan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.view.HapticFeedbackConstants
import com.outlandishomar.purepdf.sfProFontFamily
import com.outlandishomar.purepdf.tools.DoneScreen
import com.outlandishomar.purepdf.tools.LiftedItem
import com.outlandishomar.purepdf.tools.LocalPalette
import com.outlandishomar.purepdf.tools.PageColumns
import com.outlandishomar.purepdf.tools.PrimaryButton
import com.outlandishomar.purepdf.tools.PureRed
import com.outlandishomar.purepdf.tools.RemoveBadge
import com.outlandishomar.purepdf.tools.SecondaryButton
import com.outlandishomar.purepdf.tools.ToolResult
import com.outlandishomar.purepdf.tools.ToolScaffold
import com.outlandishomar.purepdf.tools.TopTextButton
import com.outlandishomar.purepdf.tools.TurnedPicture
import com.outlandishomar.purepdf.tools.openInReader
import com.outlandishomar.purepdf.tools.pressScale
import com.outlandishomar.purepdf.tools.rememberReorderState
import com.outlandishomar.purepdf.tools.rememberRunner
import com.outlandishomar.purepdf.tools.reorderable
import com.outlandishomar.purepdf.tools.saveToDownloads
import com.outlandishomar.purepdf.tools.savedFolderLabel
import com.outlandishomar.purepdf.tools.shareFiles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Camera, review, edges, then the done screen. */
@Composable
fun ScanRoot(session: ScanSession, onExit: () -> Unit) {
    val context = LocalContext.current
    val done = session.result
    if (done != null) {
        DoneScreen(
            done,
            onOpen = { openInReader(context, done.files.first()) },
            onShare = { shareFiles(context, done.files) },
            onDone = onExit,
        )
        return
    }
    AnimatedContent(
        targetState = session.step,
        transitionSpec = {
            (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith fadeOut(tween(150))
        },
        label = "scanStep",
    ) { step ->
        when (step) {
            ScanStep.Camera -> ScanCameraScreen(
                session,
                onClose = onExit,
                onReview = { if (session.pages.isNotEmpty()) session.step = ScanStep.Review },
            )
            ScanStep.Review -> ScanReviewScreen(
                session,
                onAddMore = { session.step = ScanStep.Camera },
                onResult = { session.result = it },
            )
            ScanStep.Edges -> {
                val page = session.editing
                if (page == null) {
                    LaunchedEffect(Unit) { session.closeEdges() }
                } else {
                    ScanEdgesScreen(
                        page,
                        onCancel = { session.closeEdges() },
                        onApply = { session.setEdges(page, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanReviewScreen(session: ScanSession, onAddMore: () -> Unit, onResult: (ToolResult) -> Unit) {
    val context = LocalContext.current
    val runner = rememberRunner()
    val pages = session.pages
    val count = pages.size

    // every page deleted: back to the camera
    LaunchedEffect(count == 0) { if (count == 0) onAddMore() }

    ToolScaffold(
        title = "Scan",
        subtitle = if (session.anyWorking) "Getting the pages ready…" else "Tap a page to fix its edges. Hold one to move it.",
        onBack = onAddMore,
        buttonLabel = "Save PDF",
        buttonEnabled = count > 0 && !session.anyWorking,
        busy = runner.busy,
        topAction = { TopTextButton("Add Pages", onClick = onAddMore) },
        onButton = {
            val ready = session.pdfPages()
            runner.run("Creating PDF…", onResult) {
                val out = writeScanPdf(context, ready) { done, total ->
                    progress(done, total, "Adding page $done of $total")
                }
                progress(1, 1, "Saving…")
                val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date())
                val saved = saveToDownloads(context, out, "Scan $stamp.pdf")
                ToolResult(listOf(saved), savedFolderLabel())
            }
        },
    ) {
        val grid = rememberLazyGridState()
        val reorder = rememberReorderState(grid) { from, to -> session.move(from, to) }
        LazyVerticalGrid(
            PageColumns,
            Modifier
                .padding(horizontal = 12.dp)
                .reorderable(reorder),
            state = grid,
        ) {
            itemsIndexed(pages, key = { _, page -> page.id }) { i, page ->
                LiftedItem(reorder, page.id) {
                    ScanCell(
                        page,
                        i,
                        onClick = { session.editEdges(page) },
                        onRotate = { session.rotate(page) },
                        onRemove = { session.remove(page) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanCell(page: ScanPage, index: Int, onClick: () -> Unit, onRotate: () -> Unit, onRemove: () -> Unit) {
    val p = LocalPalette.current
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .padding(4.dp)
            .pressScale(interaction, 0.95f)
            .clickable(interaction, indication = null, enabled = !page.working) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(10.dp))
                .background(p.card)
                .border(1.dp, p.border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = page.image?.thumb
            if (thumb != null) {
                TurnedPicture(thumb, page.turn, Modifier.graphicsLayer { alpha = if (page.working) 0.4f else 1f })
            }
            if (page.working) {
                CircularProgressIndicator(color = PureRed, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
            }
            RemoveBadge(onRemove, Modifier.align(Alignment.TopEnd).padding(6.dp))
            RotateBadge(onRotate, Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text("${index + 1}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.subText)
    }
}

/** A small round button that turns the page a quarter, like [RemoveBadge]. */
@Composable
private fun RotateBadge(onClick: () -> Unit, modifier: Modifier) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(26.dp)
            .pressScale(interaction, 0.85f)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interaction, indication = null) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.RotateRight, "Rotate", tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

/** Asked when leaving the camera with pages taken. */
@Composable
fun DiscardDialog(pageCount: Int, onKeep: () -> Unit, onDiscard: () -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onKeep, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = p.card,
            border = BorderStroke(1.dp, p.border),
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth(),
        ) {
            Column(Modifier.padding(22.dp)) {
                Text(
                    "Discard This Scan?",
                    fontFamily = sfProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = p.text,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (pageCount == 1) "The page you took will be lost." else "The $pageCount pages you took will be lost.",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = p.subText,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Keep Scanning", onClick = onKeep, modifier = Modifier.weight(1f))
                    PrimaryButton("Discard", enabled = true, onClick = onDiscard, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
