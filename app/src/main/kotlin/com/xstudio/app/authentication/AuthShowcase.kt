package com.xstudio.app.authentication

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.xstudio.app.R
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XOrangeDeep
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue

private enum class ShowcaseKind { PHOTO, VIDEO, SOCIAL, MOTION }

private val Kinds = ShowcaseKind.values().toList()

// Card palettes (dark and light cards alternate, like the reference).
private val DarkCard = Color(0xFF111112)
private val DarkPanel = Color(0xFF1A1A1C)
private val LightCard = Color(0xFFEFEDE4)
private val LightPanel = Color(0xFFE2DFD3)
private val OnDark = Color(0xFFFFFFFF)
private val OnDarkMuted = Color(0xFF8E8E93)
private val OnLight = Color(0xFF151515)
private val OnLightMuted = Color(0xFF6C6A60)

/**
 * The swipeable "what you can make" showcase: one big centre card with the neighbours peeking in from both sides,
 * scaling and fading as they move, and it advances by itself every few seconds (it also follows the finger).
 */
@Composable
fun ShowcaseCarousel(modifier: Modifier = Modifier) {
    val start = remember { (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % Kinds.size) }
    val pagerState = rememberPagerState(initialPage = start) { Int.MAX_VALUE }

    LaunchedEffect(pagerState) {
        delay(1800)
        while (true) {
            delay(3400)
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(
                    pagerState.currentPage + 1,
                    animationSpec = tween(950, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    BoxWithConstraints(modifier) {
        val cardWidth = maxWidth * 0.74f
        val cardHeight = minOf(maxHeight, cardWidth * 1.5f)
        // On short screens the extra info panels are dropped so the picture keeps its room.
        val compact = cardHeight < 440.dp
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .align(Alignment.Center),
            contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
            pageSpacing = maxWidth * 0.045f,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.CenterVertically
        ) { page ->
            val distance = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                .absoluteValue.coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = lerp(1f, 0.88f, distance)
                        scaleX = s
                        scaleY = s
                        alpha = lerp(1f, 0.6f, distance)
                    }
            ) {
                ShowcaseCard(Kinds[page % Kinds.size], compact)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ card pieces

@Composable
private fun ShowcaseCard(kind: ShowcaseKind, compact: Boolean) {
    val dark = kind == ShowcaseKind.PHOTO || kind == ShowcaseKind.SOCIAL
    val shape = RoundedCornerShape(30.dp)
    val ink = if (dark) OnDark else OnLight
    val muted = if (dark) OnDarkMuted else OnLightMuted
    val panel = if (dark) DarkPanel else LightPanel
    Column(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(if (dark) DarkCard else LightCard, shape)
            .border(1.dp, if (dark) Color(0x1FFFFFFF) else Color(0x14000000), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (kind) {
            ShowcaseKind.PHOTO -> {
                ChipRow(dark, "AI Enhance" to true, "4K" to false)
                Heading("PHOTO ENHANCER", "Sharper. Cleaner. Yours.", ink)
                BeforeAfterHero(Modifier.weight(1f))
                if (!compact) StatusPanel(
                    panel, ink, muted, "ENHANCING", "3 of 3",
                    listOf("Denoise" to "-82%", "Sharpen details" to "2x", "Colour boost" to "Vivid")
                )
                CtaRow("Enhance Photo", ink, dark)
            }
            ShowcaseKind.VIDEO -> {
                ChipRow(dark, "HD to 4K" to true, "60 FPS" to false)
                Heading("VIDEO ENHANCER", "Upscale any video to 4K", ink)
                VideoHero(Modifier.weight(1f))
                if (!compact) ProgressPanel(panel, ink, muted)
                CtaRow("Enhance Video", ink, dark)
            }
            ShowcaseKind.SOCIAL -> {
                ChipRow(dark, "Live" to true, "For You" to false)
                Heading("X SOCIAL", "Share what you create", ink)
                SocialHero(Modifier.weight(1f))
                CtaRow("Open Feed", ink, dark)
            }
            ShowcaseKind.MOTION -> {
                ChipRow(dark, "Keyframes" to true, "60 FPS" to false)
                Heading("X MOTION", "Animate like a pro", ink)
                MotionHero(Modifier.weight(1f))
                if (!compact) ToolbarRow(panel, ink)
                CtaRow("Start Creating", ink, dark)
            }
        }
    }
}

@Composable
private fun ChipRow(dark: Boolean, first: Pair<String, Boolean>, second: Pair<String, Boolean>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(first, second).forEach { (label, withIcon) ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (dark) Color(0xFF232325) else Color(0x14000000))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (withIcon) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = XOrange, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(label, color = if (dark) OnDark else OnLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Heading(label: String, title: String, ink: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = XOrange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
        Text(title, color = ink, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CtaRow(text: String, ink: Color, dark: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .border(BorderStroke(1.dp, if (dark) Color(0x55FFFFFF) else Color(0x44000000)), shape)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (dark) Color(0xFF2E2E30) else Color(0x1A000000)),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = ink, modifier = Modifier.size(15.dp)) }
    }
}

@Composable
private fun StatusPanel(panel: Color, ink: Color, muted: Color, label: String, count: String, rows: List<Pair<String, String>>) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(panel).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(XOrange))
            Spacer(Modifier.width(7.dp))
            Text(label, color = XOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            Text(count, color = muted, fontSize = 10.sp)
        }
        rows.forEachIndexed { i, (name, value) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (i == rows.lastIndex) XOrange else muted))
                Spacer(Modifier.width(9.dp))
                Text(name, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(value, color = muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ProgressPanel(panel: Color, ink: Color, muted: Color) {
    val t = rememberInfiniteTransition(label = "enhance")
    val p by t.animateFloat(0.12f, 0.94f, infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(panel).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Enhancing frames", color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${(p * 100).toInt()}%", color = XOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x22808080))) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(XOrange, XOrangeDeep))))
        }
        Text("1080p to 4K  ·  30 to 60 fps", color = muted, fontSize = 11.sp)
    }
}

@Composable
private fun ToolbarRow(panel: Color, ink: Color) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(panel).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        listOf(Icons.Rounded.Layers, Icons.Rounded.ContentCut, Icons.Rounded.TextFields, Icons.Rounded.MusicNote, Icons.Rounded.AutoAwesome)
            .forEachIndexed { i, icon ->
                Icon(icon, null, tint = if (i == 4) XOrange else ink, modifier = Modifier.size(20.dp))
            }
    }
}

// ------------------------------------------------------------------------------------------ hero visuals

@Composable
private fun BeforeAfterHero(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "ba")
    val split by t.animateFloat(
        0.22f, 0.78f,
        infiniteRepeatable(tween(3600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "split"
    )
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))) {
        val w = maxWidth
        Image(painterResource(R.drawable.photo_mountain_before), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Image(
            painterResource(R.drawable.photo_mountain_after), null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().drawWithContent {
                clipRect(left = size.width * split) { this@drawWithContent.drawContent() }
            }
        )
        Box(Modifier.offset(x = w * split - 1.dp).width(2.dp).fillMaxHeight().background(Color.White))
        Box(
            Modifier.align(Alignment.CenterStart).offset(x = w * split - 15.dp).size(30.dp)
                .clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.SwapHoriz, null, tint = Color(0xFF111111), modifier = Modifier.size(18.dp)) }
        Tag("BEFORE", Modifier.align(Alignment.TopStart).padding(8.dp))
        Tag("AFTER", Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
        modifier = modifier.clip(RoundedCornerShape(999.dp)).background(Color(0x99000000)).padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
private fun VideoHero(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "video")
    val progress by t.animateFloat(0.05f, 0.95f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "prog")
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))) {
        Image(painterResource(R.drawable.photo_city_night), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.Center).size(46.dp).clip(CircleShape).background(Color(0x66000000)).border(1.dp, Color(0x66FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        Tag("4K", Modifier.align(Alignment.TopEnd).padding(8.dp))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().clip(CircleShape).background(XOrange))
            }
            Row {
                Text("00:${(progress * 30).toInt().toString().padStart(2, '0')}", color = Color.White, fontSize = 9.sp, modifier = Modifier.weight(1f))
                Text("00:30", color = Color(0xCCFFFFFF), fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun Avatar(brush: Brush, size: Dp, initial: String, ring: Boolean = false) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .then(if (ring) Modifier.border(2.dp, XOrange, CircleShape).padding(3.dp).clip(CircleShape) else Modifier)
            .background(brush),
        contentAlignment = Alignment.Center
    ) { Text(initial, color = Color.White, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SocialHero(modifier: Modifier) {
    val brushes = remember {
        listOf(
            Brush.linearGradient(listOf(Color(0xFFFF8A5C), Color(0xFFB04A8A))),
            Brush.linearGradient(listOf(Color(0xFF35E0FF), Color(0xFF5B2A6E))),
            Brush.linearGradient(listOf(Color(0xFFFFD98A), Color(0xFFE8702A))),
            Brush.linearGradient(listOf(Color(0xFF9FD6B0), Color(0xFF143C33)))
        )
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("A", "M", "K", "S").forEachIndexed { i, c -> Avatar(brushes[i], 40.dp, c, ring = true) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(DarkPanel).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(brushes[0], 28.dp, "A")
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("alex.shots", color = OnDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Golden hour  ·  2m", color = OnDarkMuted, fontSize = 10.sp)
                }
            }
            Image(
                painterResource(R.drawable.photo_beach_sunset), null, contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FavoriteBorder, null, tint = XOrange, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp)); Text("2.4K", color = OnDark, fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ChatBubbleOutline, null, tint = OnDark, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp)); Text("128", color = OnDark, fontSize = 11.sp)
                }
                Icon(Icons.AutoMirrored.Rounded.Send, null, tint = OnDark, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun MotionHero(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "motion")
    val playhead by t.animateFloat(0.08f, 0.92f, infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart), label = "ph")
    val bob by t.animateFloat(-4f, 4f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp))) {
            Image(painterResource(R.drawable.photo_forest_mist), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.Center).offset(y = bob.dp)
                    .border(1.5.dp, Color.White, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("X MOTION", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp) }
        }
        // Timeline: three tracks, a moving playhead and keyframe diamonds.
        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1B1B1D)).padding(horizontal = 8.dp, vertical = 8.dp)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                TrackRow(0.05f, 0.55f, XOrange)
                TrackRow(0.30f, 0.60f, Color(0xFF5B8CFF))
                TrackRow(0.12f, 0.42f, Color(0xFF8E8E93))
            }
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width * playhead
                drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                listOf(0.18f to 0.17f, 0.42f to 0.5f, 0.66f to 0.83f).forEach { (fx, fy) ->
                    val c = Offset(size.width * fx, size.height * fy)
                    val r = 4.dp.toPx()
                    val d = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close() }
                    drawPath(d, Color.White)
                }
            }
        }
    }
}

@Composable
private fun TrackRow(startFraction: Float, endFraction: Float, color: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp)) {
        Box(
            Modifier.offset(x = maxWidth * startFraction).width(maxWidth * (endFraction - startFraction)).fillMaxHeight()
                .clip(RoundedCornerShape(5.dp)).background(color.copy(alpha = 0.9f))
        )
    }
}
