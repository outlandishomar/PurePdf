package com.outlandishomar.purepdf

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Pushes a page over [base] the same way Acta opens its settings sub-pages:
 * the page slides in from the right while the base drifts left and shrinks a little,
 * and the system back gesture (predictive back) drags the page back out.
 *
 * Set [page] to a non-null value to open it and to null to close it; [onBack] is called
 * when the user goes back (gesture, back button), and should set [page] to null.
 */
@Composable
fun <T : Any> SlidePageHost(
    page: T?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (T) -> Unit,
    base: @Composable () -> Unit
) {
    // page = what the caller wants; displayedPage stays set until the exit animation ends
    var displayedPage by remember { mutableStateOf<T?>(null) }
    // 0 = page fully open, 1 = page fully off-screen to the right
    val dismissProgress = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var containerWidthPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(page) {
        val target = page
        if (target != null) {
            val isFreshOpen = displayedPage == null
            displayedPage = target
            if (isFreshOpen) dismissProgress.snapTo(1f)
            val remaining = dismissProgress.value.coerceIn(0f, 1f)
            dismissProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = (remaining * 300f).toInt().coerceAtLeast(1),
                    easing = FastOutSlowInEasing
                )
            )
        } else if (displayedPage != null) {
            val remaining = (1f - dismissProgress.value).coerceIn(0f, 1f)
            dismissProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (remaining * 300f).toInt().coerceAtLeast(1),
                    easing = FastOutSlowInEasing
                )
            )
            displayedPage = null
        }
    }

    PredictiveBackHandler(enabled = page != null) { progress ->
        var collectedAny = false
        try {
            progress.collect { backEvent ->
                collectedAny = true
                dismissProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            onBack()
        } catch (e: CancellationException) {
            // gesture cancelled: slide the page back to fully open
            if (collectedAny) {
                scope.launch {
                    val remaining = dismissProgress.value.coerceIn(0f, 1f)
                    dismissProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = (remaining * 240f).toInt().coerceAtLeast(1),
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
            throw e
        }
    }

    val density = LocalDensity.current
    val parallaxOffsetPx = remember(density) { with(density) { 64.dp.toPx() } }
    val pageShadowPx = remember(density) { with(density) { 12.dp.toPx() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            // shows around the base while it's shrunk
            .background(MaterialTheme.colorScheme.surface)
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = dismissProgress.value.coerceIn(0f, 1f)
                    if (p < 1f) {
                        val underlyingScale = 1f - 0.06f * (1f - p)
                        translationX = -parallaxOffsetPx * (1f - p)
                        scaleX = underlyingScale
                        scaleY = underlyingScale
                    }
                }
        ) {
            base()
        }

        val current = displayedPage
        if (current != null) {
            // while the page is open/opening, swallow taps so they don't reach the base
            val touchBlocking = if (page != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
            } else Modifier

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = dismissProgress.value.coerceIn(0f, 1f)
                        translationX = containerWidthPx * p
                        shadowElevation = if (p > 0f && p < 1f) pageShadowPx else 0f
                    }
                    .background(MaterialTheme.colorScheme.surface)
                    .then(touchBlocking)
            ) {
                pageContent(current)
            }
        }
    }
}
