/*
 * Copyright 2025-2026 The FairScan authors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Modified for PurePdf: the corner dragging and the magnifying glass follow FairScan's
 * CropScreen.kt, QuadEditingHandler.kt and MagnifyingGlass.kt, rewritten in PurePdf's style.
 */
package com.outlandishomar.purepdf.tools.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.outlandishomar.purepdf.tools.LoadingBody
import com.outlandishomar.purepdf.tools.LocalPalette
import com.outlandishomar.purepdf.tools.PureRed
import com.outlandishomar.purepdf.tools.ToolScaffold
import com.outlandishomar.purepdf.tools.TopTextButton
import com.outlandishomar.purepdf.tools.scan.processing.Point
import com.outlandishomar.purepdf.tools.scan.processing.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val LOUPE_ZOOM = 2.5f

/** Move the page's four corners on the photo; a magnifying glass shows where each one lands. */
@Composable
fun ScanEdgesScreen(page: ScanPage, onCancel: () -> Unit, onApply: (Quad) -> Unit) {
    val photo = page.photo
    val bitmap by produceState<Bitmap?>(null, photo) {
        value = withContext(Dispatchers.IO) { photo?.let { decodeForEditing(it, 2048) } }
    }
    var quad by remember(page.id) { mutableStateOf(page.quad) }

    ToolScaffold(
        title = "Edges",
        subtitle = "Drag each corner onto a corner of the page.",
        onBack = onCancel,
        buttonLabel = "Done",
        buttonEnabled = bitmap != null,
        onButton = { onApply(quad) },
        topAction = { TopTextButton("Whole Photo") { quad = FullQuad } },
    ) {
        val bmp = bitmap
        if (bmp == null) {
            LoadingBody()
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                EdgeEditor(bmp, quad, onChange = { quad = it })
            }
        }
    }
}

@Composable
private fun EdgeEditor(bitmap: Bitmap, quad: Quad, onChange: (Quad) -> Unit) {
    val view = LocalView.current
    val p = LocalPalette.current
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var container by remember { mutableStateOf(IntSize.Zero) }
    var active by remember { mutableIntStateOf(-1) }
    val currentQuad by rememberUpdatedState(quad)
    val currentOnChange by rememberUpdatedState(onChange)

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { container = it }
    ) {
        if (container.width == 0 || container.height == 0) return@Box
        val rect = fitRect(bitmap.width, bitmap.height, container)
        val corners = quad.corners().map { rect.toScreen(it) }

        Canvas(
            Modifier
                .fillMaxSize()
                // so a corner near the screen's edge moves instead of going back
                .systemGestureExclusion { cornerArea(rect.toScreen(currentQuad.topLeft), it.size) }
                .systemGestureExclusion { cornerArea(rect.toScreen(currentQuad.topRight), it.size) }
                .systemGestureExclusion { cornerArea(rect.toScreen(currentQuad.bottomRight), it.size) }
                .systemGestureExclusion { cornerArea(rect.toScreen(currentQuad.bottomLeft), it.size) }
                .pointerInput(rect) {
                    val reach = 40.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val points = currentQuad.corners().map { rect.toScreen(it) }
                        val nearest = points.indices.minByOrNull { (points[it] - down.position).getDistance() }
                            ?: return@awaitEachGesture
                        if ((points[nearest] - down.position).getDistance() > reach) return@awaitEachGesture
                        down.consume()
                        // keep the corner where it was grabbed, not under the fingertip's center
                        val grab = points[nearest] - down.position
                        active = nearest
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val moved = currentQuad.with(nearest, rect.toNormalized(change.position + grab))
                                // a twisted outline can't be flattened, so the corner stops there
                                if (moved.isConvex()) currentOnChange(moved)
                                change.consume()
                            }
                        } finally {
                            active = -1
                        }
                    }
                }
        ) {
            drawImage(
                image,
                dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            )
            val outline = outlinePath(corners)
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(rect)
                addPath(outline)
            }
            drawPath(outside, Color.Black.copy(alpha = 0.45f))
            drawPath(outline, PureRed, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))
            corners.forEachIndexed { i, c ->
                val r = (if (i == active) 15.dp else 11.dp).toPx()
                drawCircle(Color.White, r, c)
                drawCircle(PureRed, r, c, style = Stroke(width = 2.5.dp.toPx()))
            }
        }

        if (active in 0..3) {
            val focus = corners[active]
            Canvas(Modifier.fillMaxSize()) {
                drawLoupe(image, rect, corners, focus, p.bg)
            }
        }
    }
}

/** A round glass over the corner being moved, showing the photo around it larger. */
private fun DrawScope.drawLoupe(image: ImageBitmap, rect: Rect, corners: List<Offset>, focus: Offset, background: Color) {
    val radius = 58.dp.toPx()
    val center = loupeCenter(focus, radius, gap = 46.dp.toPx(), margin = 8.dp.toPx(), width = size.width)
    val circle = Path().apply { addOval(Rect(center, radius)) }
    clipPath(circle) {
        drawRect(background, topLeft = center - Offset(radius, radius), size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2))
        withTransform({
            translate(center.x - focus.x * LOUPE_ZOOM, center.y - focus.y * LOUPE_ZOOM)
            scale(LOUPE_ZOOM, LOUPE_ZOOM, pivot = Offset.Zero)
        }) {
            drawImage(
                image,
                dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            )
            drawPath(outlinePath(corners), PureRed, style = Stroke(width = 2.dp.toPx() / LOUPE_ZOOM, join = StrokeJoin.Round))
        }
        // where the corner is
        val arm = 7.dp.toPx()
        val stroke = 1.5.dp.toPx()
        drawLine(Color.White, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke)
        drawLine(Color.White, center - Offset(0f, arm), center + Offset(0f, arm), stroke)
    }
    drawCircle(Color.White, radius, center, style = Stroke(width = 3.dp.toPx()))
    drawCircle(Color.Black.copy(alpha = 0.15f), radius + 1.5.dp.toPx(), center, style = Stroke(width = 1.dp.toPx()))
}

/** Above the finger; to its left if there is no room above; else to its right. */
private fun loupeCenter(at: Offset, radius: Float, gap: Float, margin: Float, width: Float): Offset {
    val aboveY = at.y - gap - radius
    if (aboveY - radius >= margin) {
        return Offset(at.x.coerceIn(margin + radius, max(margin + radius, width - margin - radius)), aboveY)
    }
    val y = max(at.y, margin + radius)
    val leftX = at.x - gap - radius
    if (leftX - radius >= margin) return Offset(leftX, y)
    return Offset(min(at.x + gap + radius, width - margin - radius), y)
}

private fun outlinePath(corners: List<Offset>) = Path().apply {
    moveTo(corners[0].x, corners[0].y)
    for (i in 1 until corners.size) lineTo(corners[i].x, corners[i].y)
    close()
}

private fun cornerArea(corner: Offset, size: IntSize): Rect {
    val r = 48f
    return Rect(
        max(0f, corner.x - r),
        max(0f, corner.y - r),
        min(size.width.toFloat(), corner.x + r),
        min(size.height.toFloat(), corner.y + r),
    )
}

/** Where a picture of [w]×[h] sits when fitted, centered, in [container]. */
private fun fitRect(w: Int, h: Int, container: IntSize): Rect {
    val scale = min(container.width / w.toFloat(), container.height / h.toFloat())
    val dw = w * scale
    val dh = h * scale
    val left = (container.width - dw) / 2f
    val top = (container.height - dh) / 2f
    return Rect(left, top, left + dw, top + dh)
}

private fun Rect.toScreen(p: Point) = Offset(left + p.x.toFloat() * width, top + p.y.toFloat() * height)

private fun Rect.toNormalized(o: Offset) = Point(
    ((o.x - left) / width).toDouble().coerceIn(0.0, 1.0),
    ((o.y - top) / height).toDouble().coerceIn(0.0, 1.0),
)

private fun Quad.corners() = listOf(topLeft, topRight, bottomRight, bottomLeft)

private fun Quad.with(index: Int, p: Point): Quad = when (index) {
    0 -> copy(topLeft = p)
    1 -> copy(topRight = p)
    2 -> copy(bottomRight = p)
    else -> copy(bottomLeft = p)
}

/** The photo, small enough to keep in memory while editing. */
private fun decodeForEditing(file: File, maxSide: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (e: Throwable) {
    null
}
