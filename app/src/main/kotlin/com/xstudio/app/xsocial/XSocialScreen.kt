package com.xstudio.app.xsocial

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import com.xstudio.app.core.designsystem.xClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.xstudio.app.core.designsystem.XOrange
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.core.ui.DynamicIslandBadgePopup
import com.xstudio.app.data.model.SocialAccount
import com.xstudio.app.data.model.UserProfile
import com.xstudio.app.data.model.UserRole
import com.xstudio.app.network.SocialApi
import com.xstudio.app.network.SupabaseModule
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface Boot {
    data object Loading : Boot
    data object NotSetup : Boot
    data class Failed(val message: String) : Boot
    data class Ready(val account: SocialAccount) : Boot
}

/**
 * X Social, reproducing the website's social section on Android.
 *
 * It only reads and writes the existing Supabase backend
 * through the signed-in user's session. RLS remains enabled.
 */
@Composable
fun XSocialScreen(currentUser: UserProfile?, onBack: () -> Unit) {
    var boot by remember { mutableStateOf<Boot>(Boot.Loading) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick) {
        boot = Boot.Loading

        boot = try {
            if (SupabaseModule.ensureInitialized() == null) {
                throw SocialApi.SocialException(
                    "The app backend is not configured.",
                    "config"
                )
            }

            var acc = SocialApi.rpcOrNull<SocialAccount>("social_my_account")

            if (acc?.profile == null) {
                SocialApi.rpcRaw("social_ensure_profile")
                acc = SocialApi.rpcOrNull<SocialAccount>("social_my_account")
            }

            if (acc == null) {
                Boot.Failed("Could not load your X Social account.")
            } else {
                Boot.Ready(acc)
            }

        } catch (e: SocialApi.SocialException) {
            if (e.code == "not_setup") {
                Boot.NotSetup
            } else {
                Boot.Failed(e.message ?: "Could not open X Social.")
            }

        } catch (e: Exception) {
            Boot.Failed(e.message ?: "Could not open X Social.")
        }
    }

    when (val b = boot) {
        Boot.Loading -> {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                XSpinner(30.dp)
            }
        }

        Boot.NotSetup -> {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                XEmpty(
                    "X Social is not set up yet",
                    "The social database setup has not been run for this project. Once it is, this screen will work."
                ) {
                    XButton("Back", onBack)
                }
            }
        }

        is Boot.Failed -> {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                XError(b.message) {
                    tick++
                }
            }
        }

        is Boot.Ready -> {
            SocialHost(b.account, onBack)
        }
    }
}

private fun push(stack: MutableList<XRoute>, r: XRoute) {
    when (r) {
        XRoute.Feed,
        XRoute.Explore,
        XRoute.New,
        XRoute.Activity,
        XRoute.Messages,
        XRoute.Me -> {
            stack.clear()
            stack.add(r)
        }

        else -> {
            if (stack.lastOrNull() != r) {
                stack.add(r)
            }

            while (stack.size > 30) {
                stack.removeAt(1)
            }
        }
    }
}

@Composable
private fun SocialHost(
    acc: SocialAccount,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()

    val stack = remember {
        mutableStateListOf<XRoute>(XRoute.Feed)
    }

    val toast = remember { ToastState() }
    val confirm = remember { ConfirmState() }

    var badge by remember {
        mutableStateOf<UserRole?>(null)
    }

    val session = remember {
        SocialSession(
            acc,
            navigate = { r ->
                push(stack, r)
            },
            back = {
                if (stack.size > 1) {
                    stack.removeAt(stack.lastIndex)
                } else {
                    stack[0] = XRoute.Feed
                }
            }
        )
    }

    remember(session) {
        session.refreshCounts = {
            scope.launch {
                runCatching {
                    val (n, m) = SocialApi.unreadCounts()
                    session.notifCount = n
                    session.msgCount = m
                }
            }
            Unit
        }

        session.refreshMe = {
            scope.launch {
                runCatching {
                    SocialApi.rpcOrNull<SocialAccount>(
                        "social_my_account"
                    )?.let {
                        session.me = it
                    }
                }
            }
            Unit
        }

        true
    }

    DisposableEffect(acc.userId) {
        val rt = SocialApi.Realtime(acc.userId) { ev ->
            session.events.tryEmit(ev)
            session.refreshCounts()
        }

        rt.start()

        val job = scope.launch {
            rt.live.collect {
                session.live = it
            }
        }

        onDispose {
            job.cancel()
            rt.stop()
        }
    }

    LaunchedEffect(Unit) {
        // A tapped push notification can open a chat, post, or profile.
        com.xstudio.app.push.DeepLinkBus.route.collect { r ->
            if (r != null) {
                val target: XRoute? = when {
                    r.startsWith("chat:") ->
                        XRoute.Chat(r.removePrefix("chat:"))

                    r.startsWith("post:") ->
                        XRoute.Post(r.removePrefix("post:"))

                    r.startsWith("profile:") ->
                        XRoute.Profile(r.removePrefix("profile:"))

                    r == "activity" ->
                        XRoute.Activity

                    r == "messages" ->
                        XRoute.Messages

                    r == "me" ->
                        XRoute.Me

                    r == "settings" ->
                        XRoute.Settings

                    r == "new_post" ->
                        XRoute.New

                    else -> null
                }

                if (target != null) {
                    session.navigate(target)
                }

                com.xstudio.app.push.DeepLinkBus.route.value = null
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            SocialApi.removeFiles(
                SocialApi.B_MEDIA,
                SocialApi.rpcList<String>("social_story_cleanup")
            )
        }

        while (true) {
            session.refreshCounts()
            delay(60_000)
        }
    }

    BackHandler(
        enabled = stack.size > 1 || stack[0] != XRoute.Feed
    ) {
        session.back()
    }

    val route = stack.last()
    val root = stack.first()

    CompositionLocalProvider(
        LocalSession provides session,
        LocalToast provides toast,
        LocalConfirm provides confirm,
        LocalBadgePopup provides { r: UserRole ->
            badge = r
        }
    ) {
        Box(Modifier.fillMaxSize()) {

            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                NavPill(root, session)

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = route,
                        transitionSpec = {
                            (
                                fadeIn(
                                    tween(
                                        260,
                                        delayMillis = 40
                                    )
                                ) +
                                    slideInVertically(
                                        tween(
                                            320,
                                            easing = FastOutSlowInEasing
                                        )
                                    ) { it / 28 }
                                ) togetherWith fadeOut(
                                tween(130)
                            )
                        },
                        label = "socialRoute"
                    ) { r ->

                        when (r) {
                            XRoute.Feed -> FeedScreen()
                            XRoute.Explore -> ExploreScreen()
                            XRoute.New -> ComposePostScreen()
                            XRoute.Activity -> ActivityScreen()
                            XRoute.Messages -> InboxScreen()
                            XRoute.Me -> MeScreen()
                            XRoute.Saved -> SavedScreen()
                            XRoute.Settings -> SettingsScreen()
                            XRoute.StoryNew -> StoryComposeScreen()

                            is XRoute.Chat ->
                                ChatScreen(r.id)

                            is XRoute.Profile ->
                                ProfileScreen(r.username)

                            is XRoute.Post ->
                                PostDetailScreen(
                                    r.id,
                                    r.recordView
                                )
                        }
                    }
                }
            }

            toast.message?.let { m ->

                LaunchedEffect(m) {
                    delay(2600)

                    if (toast.message == m) {
                        toast.message = null
                    }
                }

                Text(
                    m,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = 118.dp,
                            start = 24.dp,
                            end = 24.dp
                        )
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (toast.isError) {
                                Color(0xF2A12A3A)
                            } else {
                                Color(0xF2202026)
                            }
                        )
                        .border(
                            1.dp,
                            Color(0x40FFFFFF),
                            RoundedCornerShape(99.dp)
                        )
                        .padding(
                            horizontal = 18.dp,
                            vertical = 11.dp
                        )
                )
            }
        }

        confirm.request?.let { r ->

            AlertDialog(
                onDismissRequest = {
                    confirm.request = null
                },

                containerColor = Color(0xFF1C1C1C),
                titleContentColor = Color.White,
                textContentColor = XS.Dim,

                title = {
                    Text(
                        r.title,
                        fontWeight = FontWeight.ExtraBold
                    )
                },

                text = {
                    r.body?.let {
                        Text(it)
                    }
                },

                confirmButton = {
                    TextButton(
                        {
                            confirm.request = null
                            r.onOk()
                        }
                    ) {
                        Text(
                            r.ok,
                            color = if (r.danger) {
                                XS.Danger
                            } else {
                                Color.White
                            },
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                },

                dismissButton = {
                    TextButton(
                        {
                            confirm.request = null
                        }
                    ) {
                        Text(
                            "Cancel",
                            color = Color.White
                        )
                    }
                }
            )
        }

        DynamicIslandBadgePopup(
            selectedRole = badge,
            onDismiss = {
                badge = null
            }
        )
    }
}

/**
 * Flat tab strip for X Social sections.
 * New posts are started from the orange + in the bottom dock.
 */
@Composable
private fun NavPill(
    root: XRoute,
    session: SocialSession
) {
    data class Tab(
        val route: XRoute,
        val icon: ImageVector,
        val label: String,
        val pip: Int
    )

    val tabs = listOf(
        Tab(
            XRoute.Feed,
            Icons.Outlined.Home,
            "Home",
            0
        ),
        Tab(
            XRoute.Explore,
            Icons.Outlined.Explore,
            "Explore",
            0
        ),
        Tab(
            XRoute.Activity,
            Icons.Outlined.Notifications,
            "Activity",
            session.notifCount
        ),
        Tab(
            XRoute.Messages,
            Icons.Outlined.ChatBubbleOutline,
            "Messages",
            session.msgCount
        ),
        Tab(
            XRoute.Me,
            Icons.Outlined.Person,
            "Profile",
            0
        )
    )

    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(Color(0xFF1C1C1C))
            .padding(horizontal = 6.dp)
    ) {

        tabs.forEach { t ->

            val on = root == t.route

            val tint by animateColorAsState(
                if (on) XOrange else Color(0xFF9A9A9A),
                tween(200),
                label = "tabTint"
            )

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .xClickable {
                        session.navigate(t.route)
                    },
                contentAlignment = Alignment.Center
            ) {

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {

                    Icon(
                        t.icon,
                        t.label,
                        tint = tint,
                        modifier = Modifier.size(24.dp)
                    )

                    Spacer(Modifier.height(3.dp))

                    Box(
                        Modifier
                            .width(16.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (on) XOrange else Color.Transparent
                            )
                    )
                }

                if (t.pip > 0) {
                    Text(
                        if (t.pip > 9) "9+" else "${t.pip}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = 4.dp,
                                end = 10.dp
                            )
                            .clip(RoundedCornerShape(99.dp))
                            .background(XS.Like)
                            .padding(horizontal = 5.dp)
                    )
                }
            }
        }
    }
}
