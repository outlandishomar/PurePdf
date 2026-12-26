package com.outlandishomar.purepdf.tools

import android.graphics.Bitmap
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.outlandishomar.purepdf.sfProFontFamily
import kotlin.math.roundToInt

val PureRed = Color(0xFFCC3333)

class ToolPalette(
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val raised: Color,
    val border: Color,
    val text: Color,
    val subText: Color,
)

fun toolPalette(dark: Boolean) = if (dark) {
    ToolPalette(
        dark = true,
        bg = Color(0xFF121212),
        card = Color(0xFF1A1B1F),
        raised = Color(0xFF2C2E36),
        border = Color(0xFF282A30),
        text = Color(0xFFF3F4F6),
        subText = Color(0xFF9E9EA6),
    )
} else {
    ToolPalette(
        dark = false,
        bg = Color(0xFFFFFFFF),
        card = Color(0xFFF6F6F9),
        raised = Color(0xFFFFFFFF),
        border = Color(0xFFE5E5EA),
        text = Color(0xFF111111),
        subText = Color(0xFF6B6B73),
    )
}

val LocalPalette = staticCompositionLocalOf { toolPalette(false) }

/** Critically damped: settles without bouncing. */
private fun <T> calm() = spring<T>(dampingRatio = 1f, stiffness = 320f)

/** Shrinks a little the moment it's pressed, like a real button. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (isPressed) pressed else 1f, calm(), label = "press")
    return this.scale(s)
}

/** What a tool is busy with; [progress] is null while it can't tell how far it is. */
data class Busy(val text: String, val progress: Float? = null)

/**
 * Every tool's screen: back button, title, one line of help, the tool's content, and one red
 * button at the bottom.
 */
@Composable
fun ToolScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    buttonLabel: String,
    buttonEnabled: Boolean,
    onButton: () -> Unit,
    busy: Busy? = null,
    topAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    BackHandler(onBack = { if (busy == null) onBack() })

    Box(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .systemBarsPadding()
            .imePadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", enabled = busy == null, onClick = onBack)
                topAction?.invoke()
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 14.dp)
            ) {
                Text(
                    title,
                    fontFamily = sfProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-0.6).sp,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, fontSize = 14.sp, lineHeight = 19.sp, color = p.subText, maxLines = 2)
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                content = content,
            )
            PrimaryButton(
                buttonLabel,
                enabled = buttonEnabled && busy == null,
                onClick = onButton,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
            )
        }

        AnimatedVisibility(
            visible = busy != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
        ) {
            // keep the last text while fading out
            var last by remember { mutableStateOf(Busy("")) }
            if (busy != null) last = busy
            BusyOverlay(last)
        }
    }
}

@Composable
private fun BusyOverlay(busy: Busy) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (p.dark) 0.6f else 0.35f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = p.card,
            border = BorderStroke(1.dp, p.border),
            shadowElevation = 18.dp,
            modifier = Modifier.padding(horizontal = 48.dp),
        ) {
            Column(
                Modifier
                    .width(220.dp)
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (busy.progress == null) {
                    CircularProgressIndicator(color = PureRed, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                } else {
                    val shown by animateFloatAsState(busy.progress, calm(), label = "progress")
                    LinearProgressIndicator(
                        progress = { shown },
                        color = PureRed,
                        trackColor = p.border,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    busy.text,
                    fontFamily = sfProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = p.text,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun CircleIconButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = p.card,
        border = BorderStroke(1.dp, p.border),
        modifier = Modifier
            .size(40.dp)
            .pressScale(interaction, 0.9f)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = p.text, modifier = Modifier.size(20.dp))
        }
    }
}

/** The red button: the one thing the screen is for. */
@Composable
fun PrimaryButton(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val color by animateColorAsState(if (enabled) PureRed else p.card, tween(180), label = "btn")
    val textColor by animateColorAsState(if (enabled) Color.White else p.subText, tween(180), label = "btnText")
    Surface(
        shape = CircleShape,
        color = color,
        border = if (enabled) null else BorderStroke(1.dp, p.border),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .pressScale(interaction)
            .clickable(interaction, indication = null, enabled = enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontFamily = sfProFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = textColor)
        }
    }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = p.card,
        border = BorderStroke(1.dp, p.border),
        modifier = modifier
            .height(54.dp)
            .pressScale(interaction)
            .clickable(interaction, indication = null, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontFamily = sfProFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.text)
        }
    }
}

/** A small red text button for the top bar, like "Select All". */
@Composable
fun TopTextButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = PureRed.copy(alpha = 0.12f),
        modifier = Modifier
            .pressScale(interaction, 0.94f)
            .clickable(interaction, indication = null, onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = PureRed,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

/** A row of 2 or 3 choices; the chosen one sits on a raised thumb that slides to it. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val view = LocalView.current
    val index = options.indexOf(selected).coerceAtLeast(0)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (p.dark) Color(0xFF1A1B1F) else Color(0xFFEEEEF2),
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
    ) {
        BoxWithConstraints(Modifier.padding(3.dp)) {
            val segment = maxWidth / options.size
            val x by animateDpAsState(segment * index, calm(), label = "thumb")
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = p.raised,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset(x = x)
                    .width(segment)
                    .fillMaxHeight(),
            ) {}
            Row(Modifier.fillMaxSize()) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                if (!isSelected) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSelect(option)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) p.text else p.subText,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = LocalPalette.current.subText,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

/** The file a tool works on: its first page, name, and size. */
@Composable
fun FileCard(src: SourcePdf, thumbs: PageThumbs?, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = p.card,
        border = BorderStroke(1.dp, p.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp, 56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (p.dark) Color(0xFF2C2E36) else Color(0xFFE9E9EE)),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbs != null) {
                    val bitmap = rememberThumb(thumbs, 0)
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(src.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(
                    "${formatSize(src.sizeBytes)} · ${pagesText(src.pageCount)}",
                    fontSize = 13.sp,
                    color = p.subText,
                    maxLines = 1,
                )
            }
            trailing?.invoke()
        }
    }
}

fun pagesText(n: Int) = if (n == 1) "1 page" else "$n pages"

@Composable
fun rememberThumb(thumbs: PageThumbs, index: Int): Bitmap? {
    val bitmap by produceState(thumbs.cached(index), thumbs, index) {
        if (value == null) value = thumbs.page(index)
    }
    return bitmap
}

/** How a page in the grid is marked. */
enum class Mark { None, Selected, Deleted }

/**
 * One page in a grid: its picture, turned by [rotation] degrees, and its number. A [mark] shows
 * whether it's picked.
 */
@Composable
fun PageCell(
    thumbs: PageThumbs,
    index: Int,
    modifier: Modifier = Modifier,
    rotation: Int = 0,
    mark: Mark = Mark.None,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val bitmap = rememberThumb(thumbs, index)
    val borderColor by animateColorAsState(if (mark != Mark.None) PureRed else p.border, tween(150), label = "cellBorder")
    val borderWidth by animateDpAsState(if (mark != Mark.None) 2.dp else 1.dp, tween(150), label = "cellBorderW")
    val dim by animateFloatAsState(if (mark == Mark.Deleted) 0.35f else 1f, calm(), label = "dim")

    Column(
        modifier
            .padding(4.dp)
            .then(
                if (onClick != null) {
                    Modifier
                        .pressScale(interaction, 0.95f)
                        .clickable(interaction, indication = null) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onClick()
                        }
                } else Modifier
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(10.dp))
                .background(p.card)
                .border(borderWidth, borderColor, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                TurnedPicture(bitmap, rotation, Modifier.graphicsLayer { alpha = dim })
            }
            MarkBadge(mark, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text("${index + 1}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.subText)
    }
}

/** [bitmap] fitted in its box and turned by [rotation] with a spring, still fitting once turned. */
@Composable
fun TurnedPicture(bitmap: Bitmap, rotation: Int, modifier: Modifier = Modifier, padding: Dp = 6.dp) {
    BoxWithConstraints(modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        val boxW = maxWidth.value
        val boxH = maxHeight.value
        val ratio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        fun fit(r: Float): Pair<Float, Float> = if (r > boxW / boxH) boxW to boxW / r else boxH * r to boxH
        val (w, h) = fit(ratio)
        val sideways = ((rotation / 90f).roundToInt() % 2) != 0
        val (turnedW, _) = fit(1f / ratio)
        val turn by animateFloatAsState(rotation.toFloat(), spring(dampingRatio = 0.8f, stiffness = 250f), label = "turn")
        val scale by animateFloatAsState(if (sideways) turnedW / h else 1f, spring(dampingRatio = 1f, stiffness = 250f), label = "turnScale")
        Image(
            bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .size(w.dp, h.dp)
                .graphicsLayer {
                    rotationZ = turn
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
private fun MarkBadge(mark: Mark, modifier: Modifier) {
    AnimatedVisibility(
        visible = mark != Mark.None,
        enter = scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(100)),
        exit = scaleOut(tween(120)) + fadeOut(tween(120)),
        modifier = modifier,
    ) {
        var last by remember { mutableStateOf(Mark.Selected) }
        if (mark != Mark.None) last = mark
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(PureRed),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (last == Mark.Deleted) Icons.Filled.Delete else Icons.Filled.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** A small round "x" to take something out of a list. */
@Composable
fun RemoveBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(26.dp)
            .pressScale(interaction, 0.85f)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

@Composable
fun LoadingBody() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = PureRed, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
    }
}

/** A short note under the options, e.g. why nothing was saved. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = PureRed.copy(alpha = if (p.dark) 0.14f else 0.08f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(text, fontSize = 14.sp, lineHeight = 19.sp, color = p.text, modifier = Modifier.padding(14.dp))
    }
}

// ── Password ──

@Composable
fun PasswordDialog(request: PasswordRequest) {
    val p = LocalPalette.current
    var password by remember(request) { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val submit = { if (password.isNotEmpty()) request.answer(password) }

    Dialog(onDismissRequest = { request.answer(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
                    "Password Needed",
                    fontFamily = sfProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = p.text,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "“${request.fileName}” is locked. Enter its password to open it.",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = p.subText,
                )
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = p.bg,
                    border = BorderStroke(1.dp, if (request.wrong) PureRed else p.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (password.isEmpty()) Text("Password", fontSize = 15.sp, color = p.subText)
                            BasicTextField(
                                value = password,
                                onValueChange = { password = it },
                                singleLine = true,
                                textStyle = TextStyle(color = p.text, fontSize = 15.sp),
                                cursorBrush = SolidColor(PureRed),
                                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus),
                            )
                        }
                        Box(
                            Modifier
                                .size(42.dp)
                                .clickable(remember { MutableInteractionSource() }, indication = null) { visible = !visible },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (visible) "Hide password" else "Show password",
                                tint = p.subText,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (request.wrong) {
                    Spacer(Modifier.height(8.dp))
                    Text("Wrong password. Try again.", fontSize = 13.sp, color = PureRed)
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Cancel", onClick = { request.answer(null) }, modifier = Modifier.weight(1f))
                    PrimaryButton("Open", enabled = password.isNotEmpty(), onClick = submit, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    LaunchedEffect(request) { runCatching { focus.requestFocus() } }
}

// ── Done ──

/** What a tool made, for the done screen. [detail] is an extra line, like how much was saved. */
class ToolResult(
    val files: List<SavedFile>,
    val folder: String,
    val detail: String? = null,
)

@Composable
fun DoneScreen(result: ToolResult, onOpen: () -> Unit, onShare: () -> Unit, onDone: () -> Unit) {
    val p = LocalPalette.current
    val view = LocalView.current
    BackHandler(onBack = onDone)

    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        )
        pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
    }
    val single = result.files.size == 1
    val isPdf = result.files.firstOrNull()?.mime == PDF_MIME

    Column(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .size(84.dp)
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                        alpha = ((pop.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(PureRed),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                if (isPdf) "PDF Saved" else if (single) "Image Saved" else "${result.files.size} Images Saved",
                fontFamily = sfProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                letterSpacing = (-0.4).sp,
                color = p.text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            if (single) {
                Text(
                    result.files.first().name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = p.text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(result.folder, fontSize = 14.sp, color = p.subText, textAlign = TextAlign.Center)
            if (result.detail != null) {
                Spacer(Modifier.height(14.dp))
                Surface(shape = CircleShape, color = PureRed.copy(alpha = 0.12f)) {
                    Text(
                        result.detail,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureRed,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        PrimaryButton("Open", enabled = true, onClick = onOpen)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Share", onClick = onShare, modifier = Modifier.weight(1f))
            SecondaryButton("Done", onClick = onDone, modifier = Modifier.weight(1f))
        }
    }
}
