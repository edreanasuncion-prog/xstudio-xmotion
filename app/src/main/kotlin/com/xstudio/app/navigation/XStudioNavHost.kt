package com.xstudio.app.navigation

import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Animation
import com.xstudio.app.core.designsystem.XChipFill
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.ui.ComingSoonDialog
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.runtime.collectAsState
import com.xstudio.app.announcements.AnnouncementHost
import com.xstudio.app.announcements.AnnouncementPublishScreen
import com.xstudio.app.core.designsystem.PageReveal
import com.xstudio.app.permissions.PermissionsScreen
import com.xstudio.app.permissions.markPermissionsPromptShown
import com.xstudio.app.permissions.permissionsPromptShown
import com.xstudio.app.push.DeepLinkBus
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.xstudio.app.core.designsystem.xAppear
import com.xstudio.app.core.designsystem.xClickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import com.xstudio.app.core.designsystem.XFeatureTile
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XTextInput
import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.AutoFixOff
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import com.xstudio.app.authentication.AuthScreen
import com.xstudio.app.authentication.AuthViewModel
import com.xstudio.app.chatbot.AskXScreen
import com.xstudio.app.core.designsystem.HeroXArtwork
import com.xstudio.app.core.designsystem.IcoChat
import com.xstudio.app.core.designsystem.IcoClap
import com.xstudio.app.core.designsystem.IcoPhoto
import com.xstudio.app.core.designsystem.IcoVideo
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XMotionIcon
import com.xstudio.app.core.designsystem.XStatusOnline
import com.xstudio.app.core.designsystem.XStudioLogo
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.core.designsystem.liquidGlass
import com.xstudio.app.core.ui.XStudioLoadingScreen
import com.xstudio.app.core.designsystem.qaGlass
import com.xstudio.app.core.designsystem.squircleTile
import com.xstudio.app.data.model.SocialPost
import com.xstudio.app.data.model.UserProfile
import com.xstudio.app.downloads.DownloadCenterScreen
import com.xstudio.app.network.SupabaseModule
import com.xstudio.app.photoenhancer.PhotoEnhancerScreen
import com.xstudio.app.profile.HistoryListScreen
import com.xstudio.app.profile.ProfileScreen
import com.xstudio.app.tools.AmFinderScreen
import com.xstudio.app.tools.PhotoLabScreen
import com.xstudio.app.tools.QuickToolsScreen
import com.xstudio.app.tools.TikTokExporterScreen
import com.xstudio.app.tools.UpdateNoticeDialog
import com.xstudio.app.tools.ZipToVideoScreen
import com.xstudio.app.videoenhancer.VideoEnhancerScreen
import com.xstudio.app.xmotion.XMotionScreen
import com.xstudio.app.xsocial.PostThumb
import com.xstudio.app.xsocial.XSocialScreen
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonNull
import kotlinx.coroutines.delay

/** X Motion is enabled and opens the native multi-layer video & motion graphics studio. */
const val XMOTION_COMING_SOON = false

data class XToolItem(
    val id: String,
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val soon: Boolean = false,
    /** Compact label for Home tiles. */
    val short: String = title
)

val AllXStudioTools = listOf(
    XToolItem("enhance", "photo_enhancer", "Photo Enhance", "Upscale and sharpen on-device (8K when memory allows)", Icons.Default.AutoAwesome, short = "Photo Enhance"),
    XToolItem("video", "video_enhancer", "Video Enhance", "Scale and adjust clips up to 150 MB, export MP4", Icons.Default.Videocam, short = "Video Enhance"),
    XToolItem("lab", "photo_lab", "Photo Lab", "Adjust, rotate, flip, export", Icons.Default.Tune, short = "Photo Lab"),
    XToolItem("download", "downloads", "Download Center", "Save media from public links", Icons.Default.Download, short = "Downloads"),
    XToolItem("quick", "quick_tools", "Quick Tools", "Compress, convert, pick colors", Icons.Default.Bolt, short = "Quick Tools"),
    XToolItem("am", "am_finder", "AM Project Finder", "Alight Motion links and XML", Icons.Default.Theaters, short = "AM Finder"),
    XToolItem("zipvideo", "zip_video", "ZIP to Video", "Inspect Lottie or image-sequence ZIPs (video rendering not available yet)", Icons.Default.FilePresent, short = "ZIP to Video"),
    XToolItem("tiktok", "tiktok_exporter", "TikTok Video Exporter", "Customize FPS, resolution, and quality before uploading to TikTok.", Icons.Default.Movie, short = "TikTok"),
    XToolItem("batch", "photo_enhancer", "Batch Enhance", "Up to 5 photos, shared settings", Icons.Default.Layers, short = "Batch"),
    XToolItem("askx", "ask_x", "Ask X", "Your AI assistant for edits and ideas", Icons.Default.ChatBubble, short = "Ask X"),
    XToolItem("xmotion", "xmotion", "X Motion", "Motion graphics and Alight Motion tools", Icons.Default.Animation, soon = XMOTION_COMING_SOON, short = "X Motion"),
    XToolItem("bg", "search", "Remove Background", "One-tap cutouts with clean edges", Icons.Default.AutoFixOff, soon = true, short = "Remove BG"),
    XToolItem("vlab", "search", "Video Lab", "Trim, merge and add music to clips", Icons.Default.Videocam, soon = true, short = "Video Lab"),
    XToolItem("collage", "search", "Photo Collage", "Grids and layouts for your photos", Icons.Default.GridView, soon = true, short = "Collage"),
    XToolItem("retouch", "search", "Face Retouch", "Smooth skin and brighten eyes naturally", Icons.Default.Face, soon = true, short = "Retouch"),
    XToolItem("audio", "search", "Audio Enhancer", "Clean up voices and boost clarity", Icons.Default.GraphicEq, soon = true, short = "Audio"),
    XToolItem("captions", "search", "Auto Captions", "Subtitles for your videos in seconds", Icons.Default.ClosedCaption, soon = true, short = "Captions"),
    XToolItem("aiimg", "search", "AI Image Studio", "Generate and edit images from a prompt", Icons.Default.Brush, soon = true, short = "AI Images"),
    XToolItem("sticker", "search", "Sticker Maker", "Turn any photo into a sticker pack", Icons.Default.EmojiEmotions, soon = true, short = "Stickers")
)

@Composable
fun XStudioRoot(
    authViewModel: AuthViewModel,
    cpuOverlayEnabled: Boolean,
    onToggleCpuOverlay: (Boolean) -> Unit,
    pageScale: Float,
    onChangePageScale: (Float) -> Unit
) {
    val authState by authViewModel.uiState.collectAsState()
    var minimumSplashTimeElapsed by remember { mutableStateOf(false) }
    var startupReady by remember { mutableStateOf(false) }

    // Keep the branded loader visible while Supabase restores the saved session,
    // and for a short minimum duration so it does not flash on fast launches.
    LaunchedEffect(Unit) {
        delay(1_250L)
        minimumSplashTimeElapsed = true
    }
    LaunchedEffect(authState.isLoading, minimumSplashTimeElapsed) {
        if (!authState.isLoading && minimumSplashTimeElapsed) {
            startupReady = true
        }
    }

    if (!startupReady) {
        XStudioLoadingScreen()
        return
    }

    // Authentication is never bypassed: if Supabase could not be initialized, AuthScreen
    // shows a configuration error (with Retry) instead of letting the user into the app.
    if (!authState.isAuthenticated) {
        AuthScreen(viewModel = authViewModel)
        return
    }

    UpdateNoticeDialog()
    AnnouncementHost()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "home"
    val showMainDock = !currentRoute.startsWith("xmotion") && currentRoute != "ask_x"

    // A tapped push notification (chat / post / profile / activity) opens X Social, which then consumes the route.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val pendingRoute by DeepLinkBus.route.collectAsState()
    LaunchedEffect(pendingRoute) {
        val r = pendingRoute ?: return@LaunchedEffect
        val social = r.startsWith("chat:") || r.startsWith("post:") || r.startsWith("profile:") || r == "activity" || r == "messages" || r == "me" || r == "settings" || r == "new_post"
        if (social) {
            if (currentRoute != "xsocial") navController.navigate("xsocial") { launchSingleTop = true }
        } else {
            DeepLinkBus.route.value = null
        }
    }
    // First launch after sign-in: explain and request notifications / photos / videos / audio / usage access.
    LaunchedEffect(Unit) {
        if (!permissionsPromptShown(appContext)) {
            markPermissionsPromptShown(appContext)
            navController.navigate("permissions")
        }
    }

    // Never crash on a route the graph does not have (for example a "coming soon" tool that has no screen yet).
    // Features that are not finished show a notice first instead of opening.
    var comingSoon by remember { mutableStateOf<String?>(null) }
    val openTool: (String) -> Unit = { route ->
        if (route == "xmotion" && XMOTION_COMING_SOON) {
            comingSoon = "X Motion"
        } else if (navController.graph.findNode(route) != null) {
            navController.navigate(route)
        }
    }
    val openToolItem: (XToolItem) -> Unit = { tool ->
        if (tool.soon) comingSoon = tool.title else openTool(tool.route)
    }
    val hazeState = remember { HazeState() }

    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().hazeSource(state = hazeState).background(XDarkBg)) {
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(tween(280)) + slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 20 } },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(240)) },
            popExitTransition = { fadeOut(tween(200)) + slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it / 20 } }
        ) {
            composable("home") {
                XHomeScreen(
                    userProfile = authState.userProfile,
                    onOpenTool = openToolItem,
                    onOpenSearch = {
                        navController.navigate("search") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onOpenNotifications = { DeepLinkBus.route.value = "activity" },
                    onOpenProfile = {
                        navController.navigate("profile") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onOpenHistory = { navController.navigate("history") },
                    onOpenMotionProject = { projectId ->
                        if (projectId == null) navController.navigate("xmotion")
                        else navController.navigate("xmotion/$projectId")
                    },
                    onOpenPost = { id -> DeepLinkBus.route.value = "post:$id" }
                )
            }
            composable("search") {
                PageReveal { SearchScreen(onOpenTool = openToolItem) }
            }
            composable("permissions") {
                PermissionsScreen(onBack = { navController.popBackStack() })
            }
            composable("publish_announcement") {
                AnnouncementPublishScreen(onBack = { navController.popBackStack() })
            }
            composable("profile") {
                ProfileScreen(
                    userProfile = authState.userProfile,
                    cpuOverlayEnabled = cpuOverlayEnabled,
                    onToggleCpuOverlay = onToggleCpuOverlay,
                    pageScale = pageScale,
                    onChangePageScale = onChangePageScale,
                    onOpenHistory = { navController.navigate("history") },
                    onOpenFavorites = { navController.navigate("favorites") },
                    onOpenDownloads = { navController.navigate("downloads") },
                    onOpenSocialProfile = { DeepLinkBus.route.value = "me" },
                    onOpenSocialSettings = { DeepLinkBus.route.value = "settings" },
                    onOpenPermissions = { navController.navigate("permissions") },
                    onOpenPublish = { navController.navigate("publish_announcement") },
                    onOpenEnhancer = { navController.navigate("photo_enhancer") },
                    onLogout = { authViewModel.signOut() }
                )
            }
            composable("photo_enhancer") {
                PhotoEnhancerScreen(onBack = { navController.popBackStack() })
            }
            composable("video_enhancer") {
                VideoEnhancerScreen(onBack = { navController.popBackStack() })
            }
            composable("photo_lab") {
                PhotoLabScreen(onBack = { navController.popBackStack() })
            }
            composable("quick_tools") {
                QuickToolsScreen(onBack = { navController.popBackStack() })
            }
            composable("am_finder") {
                AmFinderScreen(onBack = { navController.popBackStack() })
            }
            composable("tiktok_exporter") {
                TikTokExporterScreen(onBack = { navController.popBackStack() })
            }
            composable("zip_video") {
                ZipToVideoScreen(onBack = { navController.popBackStack() })
            }
            composable("xsocial") {
                XSocialScreen(
                    currentUser = authState.userProfile,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("ask_x") {
                AskXScreen(onBack = { navController.popBackStack() })
            }
            composable("xmotion") {
                XMotionScreen(onBack = { navController.popBackStack() })
            }
            composable("xmotion/{projectId}") { backStackEntry ->
                val projectId = backStackEntry.arguments?.getString("projectId")
                XMotionScreen(
                    onBack = { navController.popBackStack() },
                    initialProjectId = projectId
                )
            }
            composable("history") {
                HistoryListScreen(
                    title = "Enhancement History",
                    favoritesOnly = false,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("favorites") {
                HistoryListScreen(
                    title = "Favorite History",
                    favoritesOnly = true,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("downloads") {
                DownloadCenterScreen(onBack = { navController.popBackStack() })
            }
        }
      }

        if (showMainDock) {
            XGlassDock(
                currentRoute = currentRoute,
                hazeState = hazeState,
                onNavigate = { target ->
                    navController.navigate(target) {
                        popUpTo("home") { inclusive = false }
                        launchSingleTop = true
                    }
                },
                // The + button starts a new X Social post (XSocialScreen opens its composer for this route).
                onPost = { DeepLinkBus.route.value = "new_post" },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        comingSoon?.let { name -> ComingSoonDialog(featureName = name, onDismiss = { comingSoon = null }) }
    }
}

@Composable
fun SearchScreen(onOpenTool: (XToolItem) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("xstudio_prefs", Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf("") }
    val favIds = remember {
        mutableStateListOf<String>().apply {
            addAll(prefs.getStringSet("xe_favs", emptySet()).orEmpty())
        }
    }

    val filtered = remember(query) {
        if (query.isBlank()) AllXStudioTools
        else AllXStudioTools.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.subtitle.contains(query, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text("Search", color = Color(0xFFEDEDED), fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
        XTextInput(
            value = query,
            onChange = { query = it },
            placeholder = "Search tools and features",
            leadingIcon = Icons.Default.Search,
            singleLine = true
        )

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 130.dp)
        ) {
            items(filtered, key = { it.id }) { tool ->
                val isFav = favIds.contains(tool.id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .xClickable { onOpenTool(tool) }
                        .clip(RoundedCornerShape(24.dp))
                        .background(XChipFill)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (tool.soon) Color(0x1FFFFFFF) else Color(0x33F08A3C)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(tool.icon, contentDescription = tool.title, tint = if (tool.soon) XWhiteMuted else XOrange, modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tool.title, color = XWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            if (tool.soon) Text(
                                "SOON", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(XOrange).padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(tool.subtitle, color = XKit.Dim, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    IconButton(
                        onClick = {
                            if (isFav) favIds.remove(tool.id) else favIds.add(tool.id)
                            prefs.edit().putStringSet("xe_favs", favIds.toSet()).apply()
                        }
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Favorite",
                            tint = if (isFav) XOrange else XKit.Dim
                        )
                    }
                }
            }
        }
    }
}
