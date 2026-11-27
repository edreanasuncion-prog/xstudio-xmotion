package com.xstudio.app.xsocial

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.xstudio.app.core.designsystem.xClickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.xstudio.app.data.model.SocialAccount
import com.xstudio.app.data.model.SocialAuthor
import com.xstudio.app.data.model.UserRole
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Design tokens taken from the website's social.css. */
object XS {
    val Page = Color(0xFF000000)
    val Accent = Color(0xFFF08A3C)
    val Like = Color(0xFFFF5A7A)
    val Danger = Color(0xFFFF6B7A)
    val Ok = Color(0xFF5BE3A8)
    val Line = Color(0x1FFFFFFF)
    val Dim = Color(0x9EFFFFFF)
    val CardTop = Color(0xFF2A2A2A)
    val CardBottom = Color(0xFF232323)
    val CardBorder = Color(0x12FFFFFF)
    val White = Color.White
    val Ink = Color(0xFF101014)
}

fun Modifier.xsCard(radius: Dp = 26.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(XS.CardTop, XS.CardBottom)), shape)
        .border(1.dp, XS.CardBorder, shape)
}

// ------------------------------------------------------------------------- session + shared state

class SocialSession(
    initial: SocialAccount,
    val navigate: (XRoute) -> Unit,
    val back: () -> Unit
) {
    var refreshCounts: () -> Unit = {}
    var refreshMe: () -> Unit = {}
    var me by mutableStateOf(initial)
    var notifCount by mutableIntStateOf(0)
    var msgCount by mutableIntStateOf(0)
    var live by mutableStateOf(true)
    val events = MutableSharedFlow<SocialApi.RtEvent>(extraBufferCapacity = 32)
    val meId: String get() = me.userId
}

val LocalSession = staticCompositionLocalOf<SocialSession> { error("SocialSession not provided") }

class ToastState {
    var message by mutableStateOf<String?>(null)
    var isError by mutableStateOf(false)
    fun show(msg: String, error: Boolean = false) {
        message = msg
        isError = error
    }
}

val LocalToast = staticCompositionLocalOf { ToastState() }

class ConfirmRequest(
    val title: String,
    val body: String?,
    val ok: String,
    val danger: Boolean,
    val onOk: () -> Unit
)

class ConfirmState {
    var request by mutableStateOf<ConfirmRequest?>(null)
    fun ask(
        title: String,
        body: String? = null,
        ok: String = "OK",
        danger: Boolean = false,
        onOk: () -> Unit
    ) {
        request = ConfirmRequest(title, body, ok, danger, onOk)
    }
}

val LocalConfirm = staticCompositionLocalOf { ConfirmState() }
val LocalBadgePopup = staticCompositionLocalOf<(UserRole) -> Unit> { {} }

// ------------------------------------------------------------------------- avatars + images

@Composable
fun XAvatar(
    username: String,
    avatarPath: String?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val url = remember(avatarPath) { SocialApi.publicUrl(avatarPath) }
    var failed by remember(url) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(SocialFormat.avatarColorArgb(username.ifBlank { "?" }))),
        contentAlignment = Alignment.Center
    ) {
        if (url == null || failed) {
            Text(
                text = username.take(1).uppercase().ifBlank { "?" },
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.42f).sp
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun XAvatar(author: SocialAuthor, size: Dp, modifier: Modifier = Modifier) =
    XAvatar(author.username, author.avatarPath, size, modifier)

/**
 * Loads PRIVATE media (social-media / social-dm) through a signed URL, with a stable cache key so a
 * re-signed URL does not re-download the image. Retries once with a fresh signature if the first one fails.
 */
@Composable
fun SignedImage(
    path: String?,
    modifier: Modifier = Modifier,
    bucket: String = SocialApi.B_MEDIA,
    contentScale: ContentScale = ContentScale.Crop,
    onLoaded: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember(bucket, path) { mutableStateOf<String?>(null) }
    var failed by remember(bucket, path) { mutableStateOf(false) }
    var retried by remember(bucket, path) { mutableStateOf(false) }

    LaunchedEffect(bucket, path) {
        if (path.isNullOrBlank()) {
            failed = true
        } else {
            val u = SocialApi.signedUrl(bucket, path)
            if (u == null) failed = true else url = u
        }
    }

    Box(modifier.background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
        val u = url
        when {
            failed -> Icon(
                Icons.Outlined.BrokenImage,
                contentDescription = "Image unavailable",
                tint = XS.Dim,
                modifier = Modifier.size(26.dp)
            )

            u == null -> Unit

            else -> {
                val key = "$bucket/$path"

                AsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(u)
                        .memoryCacheKey(key)
                        .diskCacheKey(key)
                        .build(),
                    contentDescription = null,
                    contentScale = contentScale,
                    onSuccess = { onLoaded() },
                    onError = {
                        if (!retried && path != null) {
                            retried = true
                            SocialApi.forgetSigned(bucket, path)

                            scope.launch {
                                val fresh = SocialApi.signedUrl(bucket, path)
                                if (fresh == null) failed = true else url = fresh
                            }
                        } else {
                            failed = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

// ------------------------------------------------------------------------- rank badges (website look)

private class BadgeLook(
    val bg: Color,
    val fg: Color,
    val d: List<String>
)

private val BADGES: Map<String, BadgeLook> = mapOf(
    "owner" to BadgeLook(
        Color(0xFFF5B400),
        Color(0xFF2A1C00),
        listOf("M4 17h16l-1.6-8.5-4.4 3.8L12 6.5 10 12.3 5.6 8.5z", "M5 19.5h14")
    ),
    "developer" to BadgeLook(
        Color(0xFF2F6BFF),
        Color.White,
        listOf("M9 8l-4 4 4 4", "M15 8l4 4-4 4")
    ),
    "admin" to BadgeLook(
        Color(0xFFE5484D),
        Color.White,
        listOf("M12 4l7 2.5V12c0 4-3 6.6-7 8-4-1.4-7-4-7-8V6.5z")
    ),
    "beta_tester" to BadgeLook(
        Color(0xFF8B5CF6),
        Color.White,
        listOf("M9 4h6", "M10 4v5l-4.5 8a1.6 1.6 0 0 0 1.4 2.4h10.2A1.6 1.6 0 0 0 18.5 17L14 9V4")
    ),
    "verified" to BadgeLook(
        Color(0xFF1D9BF0),
        Color.White,
        listOf("M7.5 12.5l3 3 6-7")
    ),
    "premium" to BadgeLook(
        Color(0xFFD946EF),
        Color.White,
        listOf("M7 5h10l3 5-8 9-8-9z", "M4 10h16")
    ),
    "pro" to BadgeLook(
        Color(0xFFF97316),
        Color.White,
        listOf("M13 3L5 13h6l-1 8 8-10h-6z")
    ),
    "taotik" to BadgeLook(
        Color(0xFF14B8A6),
        Color.White,
        listOf("M12 3.5l2.5 5.4 5.9.7-4.4 4 1.2 5.8L12 16.5 6.8 19.4 8 13.6l-4.4-4 5.9-.7z")
    ),
    "free" to BadgeLook(
        Color(0xFF6B7280),
        Color.White,
        listOf("M8 12h8")
    )
)

@Composable
private fun DefaultBadge(rank: String, size: Dp) {
    val look = BADGES[rank] ?: BADGES.getValue("free")
    val paths = remember(rank) {
        look.d.map { PathParser().parsePathString(it).toPath() }
    }

    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 24f

        withTransform({ scale(s, s, Offset.Zero) }) {
            drawCircle(look.bg, radius = 12f, center = Offset(12f, 12f))

            withTransform({
                translate(3.6f, 3.6f)
                scale(0.7f, 0.7f, Offset.Zero)
            }) {
                paths.forEach { p ->
                    drawPath(
                        p,
                        look.fg,
                        style = Stroke(
                            width = 2.2f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}

/** The badge beside a username. Free users with no custom image show nothing (same as the website). */
@Composable
fun RankBadge(
    author: SocialAuthor,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val rank = author.rank
    if (rank == "free" && author.badgePath.isNullOrBlank()) return

    val popup = LocalBadgePopup.current
    val url = remember(author.badgePath, rank) {
        SocialApi.publicUrl(author.badgePath)
    }

    var bad by remember(url) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size + 6.dp)
            .clip(CircleShape)
            .clickable { popup(author.parsedRole) },
        contentAlignment = Alignment.Center
    ) {
        if (url == null || bad) {
            DefaultBadge(rank, size)
        } else {
            AsyncImage(
                url,
                contentDescription = author.rankLabel,
                onError = { bad = true },
                modifier = Modifier.size(size)
            )
        }
    }
}

// ------------------------------------------------------------------------- small building blocks

@Composable
fun XSpinner(size: Dp = 22.dp, modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        color = Color.White,
        strokeWidth = 2.dp,
        modifier = modifier.size(size)
    )
}

@Composable
fun CenterSpinner() {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        XSpinner(26.dp)
    }
}

@Composable
fun XEmpty(
    title: String,
    body: String? = null,
    icon: ImageVector? = null,
    content: @Composable () -> Unit = {}
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = XS.Dim, modifier = Modifier.size(34.dp))
        }

        Text(
            title,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold
        )

        if (body != null) {
            Text(
                body,
                color = XS.Dim,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        content()
    }
}

@Composable
fun XError(message: String, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x1FFF6B7A))
            .border(1.dp, Color(0x66FF6B7A), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            message,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )

        if (onRetry != null) {
            XButton("Try again", onRetry, height = 40.dp)
        }
    }
}

@Composable
fun XButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    danger: Boolean = false,
    height: Dp = 44.dp
) {
    val shape = RoundedCornerShape(999.dp)

    val bg = when {
        primary -> com.xstudio.app.core.designsystem.XOrangeBrush
        danger -> Brush.verticalGradient(
            listOf(Color(0x99FF6B7A), Color(0x40FF6B7A))
        )
        else -> androidx.compose.ui.graphics.SolidColor(Color(0xFF2E2E2E))
    }

    val fg = Color.White

    Row(
        modifier = modifier
            .xClickable(enabled = enabled && !loading, onClick = onClick)
            .height(height)
            .clip(shape)
            .background(bg, shape)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = fg,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
        } else {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }

            Text(
                text,
                color = fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun XTextField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 44.dp,
    maxLength: Int = Int.MAX_VALUE,
    keyboardType: KeyboardType = KeyboardType.Text,
    textColor: Color = Color.White,
    enabled: Boolean = true
) {
    BasicTextField(
        value = value,
        onValueChange = {
            if (it.length <= maxLength) onChange(it)
        },
        enabled = enabled,
        singleLine = singleLine,
        textStyle = TextStyle(color = textColor, fontSize = 15.sp),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = VisualTransformation.None,
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = minHeight),
                contentAlignment = if (singleLine) {
                    Alignment.CenterStart
                } else {
                    Alignment.TopStart
                }
            ) {
                if (value.isEmpty()) {
                    Text(hint, color = XS.Dim, fontSize = 15.sp)
                }
                inner()
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XSheet(
    title: String,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = Color(0xFF17171D),
        contentColor = Color.White
    ) {
        Column(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )

            content()
        }
    }
}

@Composable
fun MenuRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val c = if (danger) XS.Danger else Color.White

    Row(
        Modifier.fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(20.dp))
        Text(label, color = c, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun UserLine(
    author: SocialAuthor,
    modifier: Modifier = Modifier,
    sub: String? = null,
    size: Dp = 40.dp,
    onOpen: (() -> Unit)? = null,
    right: @Composable () -> Unit = {}
) {
    val session = LocalSession.current
    val open = onOpen ?: { session.navigate(XRoute.Profile(author.username)) }

    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        XAvatar(author, size, Modifier.clickable(onClick = open))

        Column(Modifier.weight(1f).clickable(onClick = open)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "@${author.username}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RankBadge(author)
            }

            val line = sub ?: author.displayName.takeIf { it.isNotBlank() }

            if (!line.isNullOrBlank()) {
                Text(
                    line,
                    color = XS.Dim,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        right()
    }
}

// ------------------------------------------------------------------------- paging

class Page<T, C>(val items: List<T>, val next: C?)

class PagedState<T, C>(
    private val scope: CoroutineScope,
    private val fetch: suspend (C?) -> Page<T, C>
) {
    val items = mutableStateListOf<T>()

    var loading by mutableStateOf(true)
        private set

    var more by mutableStateOf(false)
        private set

    var done by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    private var cursor: C? = null
    private var gen = 0
    private var job: Job? = null

    fun reload() {
        gen++
        val g = gen

        job?.cancel()
        items.clear()
        cursor = null
        done = false
        error = null
        more = false
        loading = true

        job = scope.launch {
            try {
                val p = fetch(null)

                if (g == gen) {
                    items.addAll(p.items)
                    cursor = p.next
                    done = p.next == null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (g == gen) error = e.message ?: "Something went wrong."
            } finally {
                if (g == gen) loading = false
            }
        }
    }

    fun loadMore() {
        if (done || loading || more || error != null) return

        val c = cursor ?: return
        more = true
        val g = gen

        job = scope.launch {
            try {
                val p = fetch(c)

                if (g == gen) {
                    items.addAll(p.items)
                    cursor = p.next
                    done = p.next == null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (g == gen) error = e.message ?: "Something went wrong."
            } finally {
                if (g == gen) more = false
            }
        }
    }

    fun retry() {
        error = null
        if (items.isEmpty()) reload() else loadMore()
    }
}

@Composable
fun <T, C> rememberPaged(
    key: Any?,
    fetch: suspend (C?) -> Page<T, C>
): PagedState<T, C> {
    val scope = rememberCoroutineScope()
    val st = remember(key) { PagedState(scope, fetch) }

    LaunchedEffect(st) {
        st.reload()
    }

    return st
}

fun <T, C> LazyListScope.pagedFooter(st: PagedState<T, C>) {
    item(key = "paged-footer") {
        if (st.error != null && st.items.isNotEmpty()) {
            XError(st.error.orEmpty(), st::retry)
        } else if (!st.done && st.error == null && !st.loading) {
            LaunchedEffect(st.items.size) {
                st.loadMore()
            }
            CenterSpinner()
        }
    }
}

fun shareLink(postId: String) =
    "https://xaynie-enhancer-j13gge.v2.appdeploy.ai/#/xsocial/post/$postId"

/** Bottom space: clears the floating dock normally, or sits right above the keyboard when it is open. */
@Composable
fun dockOrImePadding(): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val ime = with(density) {
        androidx.compose.foundation.layout.WindowInsets.ime.getBottom(this).toDp()
    }

    return if (ime > 0.dp) ime else 108.dp
}

/** Shimmering placeholder shaped like a post card, shown while the feed loads. */
@Composable
fun PostSkeleton() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton")

    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )

    val block = Color.White.copy(alpha = 0.10f * a)

    Column(
        Modifier.fillMaxWidth().xsCard(26.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(block))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.width(120.dp).height(12.dp)
                        .clip(RoundedCornerShape(6.dp)).background(block)
                )

                Box(
                    Modifier.width(60.dp).height(10.dp)
                        .clip(RoundedCornerShape(5.dp)).background(block)
                )
            }
        }

        Box(
            Modifier.fillMaxWidth().height(200.dp)
                .clip(RoundedCornerShape(18.dp)).background(block)
        )

        Box(
            Modifier.fillMaxWidth(0.7f).height(12.dp)
                .clip(RoundedCornerShape(6.dp)).background(block)
        )
    }
}
