package com.xstudio.app.core.designsystem

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * X Studio design kit. Look (matches the reference photo-app design): pure black canvas, flat charcoal
 * cards and chips, big rounded corners, one warm orange accent used for primary actions and the active state.
 *
 * IMPORTANT: every text colour here is set explicitly. Material's default behaviour merges the
 * theme text style (which is white) over the button content colour, which is what made text on
 * light buttons invisible. Never rely on LocalContentColor alone with XStudioTypography.
 */
object XKit {
    val AccentA = XOrange
    val AccentB = XOrangeDeep
    val AccentBrush: Brush = Brush.linearGradient(listOf(AccentA, AccentB))
    val Danger = Color(0xFFFF6B7A)
    val Warn = Color(0xFFFFCF5A)
    val Success = Color(0xFF5BE3A8)
    val Ink = Color(0xFF111111)
    val Card = Color(0xFF1A1A1A)
    val CardStrong = Color(0xFF242424)
    val Line = Color(0x1FFFFFFF)
    val Dim = Color(0xB3FFFFFF)
    val Faint = Color(0x80FFFFFF)
}

enum class XVariant { Primary, Secondary, Accent, Danger, Ghost }

// ------------------------------------------------------------------------------------------ motion

/**
 * Press feedback: springs down to 96 % while pressed, plus a light haptic tick on tap.
 * Put it FIRST in the modifier chain so the whole control (background, border) scales, not just its content.
 */
@Composable
fun Modifier.xClickable(enabled: Boolean = true, haptic: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "press"
    )
    val feedback = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = source, indication = null, enabled = enabled) {
            if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** Fade + gentle rise the first time the element appears. [delayMs] staggers siblings. */
@Composable
fun Modifier.xAppear(delayMs: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        progress.animateTo(1f, tween(440, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 26.dp.toPx()
    }
}

/** Wraps a whole page so it fades and rises in when it opens (used for pages we do not otherwise restyle). */
@Composable
fun PageReveal(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().xAppear()) { content() }
}

// ------------------------------------------------------------------------------------------ buttons

/**
 * Drop-in replacement for material3 Button. Same shape of API (onClick, modifier, enabled, RowScope content),
 * but the label colour is forced, so it is readable in every state including disabled.
 */
@Composable
fun XCompatButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: XVariant = XVariant.Primary,
    height: Dp = 50.dp,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(999.dp)
    val fg: Color
    val bg: Brush
    val stroke: Color
    when (variant) {
        XVariant.Primary -> { fg = Color.White; bg = XKit.AccentBrush; stroke = Color(0x00FFFFFF) }
        XVariant.Accent -> { fg = Color.White; bg = XKit.AccentBrush; stroke = Color(0x00FFFFFF) }
        XVariant.Danger -> { fg = Color.White; bg = Brush.verticalGradient(listOf(Color(0xCCE5484D), Color(0x99B42B3A))); stroke = Color(0x33FFFFFF) }
        XVariant.Ghost -> { fg = Color.White; bg = SolidColor(Color.Transparent); stroke = Color(0x00FFFFFF) }
        XVariant.Secondary -> { fg = Color.White; bg = SolidColor(XChipFill); stroke = Color(0x00FFFFFF) }
    }
    Row(
        modifier = modifier
            .xClickable(enabled = enabled, onClick = onClick)
            .heightIn(min = height)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, stroke, shape)
            .alpha(if (enabled) 1f else 0.42f)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(
            LocalContentColor provides fg,
            LocalTextStyle provides TextStyle(color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        ) {
            content()
        }
    }
}

@Composable
fun XActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: XVariant = XVariant.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 52.dp
) {
    XCompatButton(onClick = onClick, modifier = modifier, enabled = enabled && !loading, variant = variant, height = height) {
        if (loading) {
            CircularProgressIndicator(color = LocalContentColor.current, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = LocalContentColor.current, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun XIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 42.dp) {
    Box(
        modifier = modifier
            .xClickable(onClick = onClick)
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF2E2E2E), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

// ------------------------------------------------------------------------------------------ layout

@Composable
fun XTopBar(title: String, subtitle: String?, onBack: (() -> Unit)?, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onBack != null) XIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = XKit.Dim, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/**
 * Standard page for an editing feature: soft glow at the top, back button + title, scrolling body and an
 * optional sticky action bar that sits above the floating dock.
 */
@Composable
fun XScreen(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    hasBottomBar: Boolean = false,
    bottomBar: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(XDarkBg)
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            XTopBar(title, subtitle, onBack, trailing)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(Modifier.height(2.dp))
                content()
                Spacer(Modifier.height(if (hasBottomBar) 210.dp else 130.dp))
            }
        }
        if (hasBottomBar) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000))))
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) { bottomBar() }
        }
    }
}

@Composable
fun XCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    padding: Dp = 16.dp,
    strong: Boolean = false,
    animateIn: Boolean = true,
    delayMs: Int = 0,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier = modifier
            .let { if (animateIn) it.xAppear(delayMs) else it }
            .fillMaxWidth()
            .animateContentSize(tween(260, easing = FastOutSlowInEasing))
            .clip(shape)
            .background(if (strong) XKit.CardStrong else XKit.Card, shape)
            .border(1.dp, Color(0x14FFFFFF), shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
fun XSectionLabel(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = XKit.Dim, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
        if (trailing != null) Text(trailing, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

// ------------------------------------------------------------------------------------------ selection

@Composable
fun XChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val shape = RoundedCornerShape(999.dp)
    val sel by animateFloatAsState(if (selected) 1f else 0f, tween(200, easing = FastOutSlowInEasing), label = "chip")
    val fg = lerp(XKit.Dim, Color.White, sel)
    Row(
        modifier = modifier
            .xClickable(onClick = onClick)
            .clip(shape)
            .background(XChipFill, shape)
            .background(XKit.AccentBrush, shape, alpha = sel)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun XToggleTile(label: String, checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
    val shape = RoundedCornerShape(18.dp)
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(220, easing = FastOutSlowInEasing), label = "toggle")
    Row(
        modifier = modifier
            .xClickable(onClick = onToggle)
            .clip(shape)
            .background(XChipFill, shape)
            .background(Brush.horizontalGradient(listOf(Color(0x40F08A3C), Color(0x28E8702A))), shape, alpha = on)
            .border(1.dp, lerp(Color(0x00000000), Color(0x99F08A3C), on), shape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(lerp(Color(0x24FFFFFF), XOrange, on), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Check, null, tint = XKit.Ink,
                modifier = Modifier.size(15.dp).graphicsLayer { scaleX = on; scaleY = on; alpha = on }
            )
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            if (hint != null) Text(hint, color = XKit.Faint, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
fun XSliderRow(label: String, value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, valueText: String, steps: Int = 0) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                valueText, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color(0x26FFFFFF)).padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = XOrange,
                inactiveTrackColor = Color(0x33FFFFFF),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            )
        )
    }
}

// ------------------------------------------------------------------------------------------ feedback

@Composable
fun XProgressCard(label: String, progress: Float?, detail: String? = null) {
    XCard(strong = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            if (progress != null) Text("${(progress.coerceIn(0f, 1f) * 100).toInt()}%", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
        XProgressBar(progress)
        if (detail != null) Text(detail, color = XKit.Dim, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
fun XProgressBar(progress: Float?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(99.dp)
    val shimmer by rememberInfiniteTransition(label = "bar").animateFloat(
        initialValue = 0.15f, targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "bar"
    )
    val smooth by animateFloatAsState((progress ?: 0f).coerceIn(0.02f, 1f), tween(320, easing = FastOutSlowInEasing), label = "fill")
    Box(modifier.fillMaxWidth().height(8.dp).clip(shape).background(Color(0x26FFFFFF))) {
        if (progress != null) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(smooth).clip(shape).background(XKit.AccentBrush))
        } else {
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.3f).padding(start = (shimmer * 200).dp).clip(shape).background(XKit.AccentBrush))
        }
    }
}

enum class XNoticeKind { Info, Success, Error, Warning }

@Composable
fun XNotice(text: String, kind: XNoticeKind = XNoticeKind.Info, modifier: Modifier = Modifier) {
    val (tint, icon) = when (kind) {
        XNoticeKind.Success -> XKit.Success to Icons.Filled.CheckCircle
        XNoticeKind.Error -> XKit.Danger to Icons.Filled.ErrorOutline
        XNoticeKind.Warning -> XKit.Warn to Icons.Filled.ErrorOutline
        XNoticeKind.Info -> XKit.AccentB to Icons.Filled.Info
    }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier.xAppear().fillMaxWidth().animateContentSize().clip(shape).background(tint.copy(alpha = 0.12f), shape).border(1.dp, tint.copy(alpha = 0.45f), shape).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
    }
}

/** Picks a notice colour from a free-text status message used by the existing engines. */
fun noticeKindFor(text: String): XNoticeKind {
    val t = text.lowercase()
    return when {
        "fail" in t || "error" in t || "could not" in t || "cannot" in t || "unable" in t || "not supported" in t -> XNoticeKind.Error
        "completed" in t || "saved" in t || "done" in t || "exported" in t || "success" in t || "copied" in t -> XNoticeKind.Success
        else -> XNoticeKind.Info
    }
}

@Composable
fun XDropZone(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .xClickable(onClick = onClick)
            .xAppear()
            .fillMaxWidth()
            .clip(shape)
            .background(XKit.Card, shape)
            .drawBehind {
                drawRoundRect(
                    Color(0x66F08A3C), size = Size(size.width, size.height), cornerRadius = CornerRadius(28.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)))
                )
            }
            .padding(vertical = 34.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(XKit.AccentBrush, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(subtitle, color = XKit.Dim, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------------------------------ input

@Composable
fun XTextInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = false,
    minHeight: Dp = 52.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(if (singleLine) 999.dp else 22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(Color(0xFF1E1E1E), shape)
            .padding(horizontal = 16.dp, vertical = if (singleLine) 0.dp else 12.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingIcon != null) Icon(leadingIcon, null, tint = XKit.Dim, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f).heightIn(min = minHeight - if (singleLine) 0.dp else 24.dp), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
            if (value.isEmpty()) Text(placeholder, color = XKit.Faint, fontSize = 15.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = singleLine,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp, lineHeight = 21.sp),
                cursorBrush = SolidColor(XOrange),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ------------------------------------------------------------------------------------------ tiles

/** Square-ish feature tile used on Home and Search: icon on a tinted plate, title, one-line subtitle. */
@Composable
fun XFeatureTile(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    enabled: Boolean = true,
    delayMs: Int = 0,
    icon: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .xAppear(delayMs)
            .xClickable(enabled = enabled, onClick = onClick)
            .clip(shape)
            .background(XChipFill, shape)
            .alpha(if (enabled) 1f else 0.6f)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x26F08A3C)),
                contentAlignment = Alignment.Center,
                content = icon
            )
            if (badge != null) Text(
                badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(XOrange).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 18.sp)
            Text(subtitle, color = XKit.Dim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun XStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(XChipFill).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label.uppercase(), color = XKit.Faint, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

