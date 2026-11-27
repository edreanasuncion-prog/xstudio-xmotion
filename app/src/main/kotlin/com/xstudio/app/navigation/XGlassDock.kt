package com.xstudio.app.navigation

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XOrangeBrush
import com.xstudio.app.core.designsystem.xClickable
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect

private data class DockItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val DockItems = listOf(
    DockItem("home", "Home", Icons.Rounded.Home),
    DockItem("search", "Search", Icons.Rounded.Search),
    DockItem("xsocial", "Social", Icons.Rounded.Groups),
    DockItem("xmotion", "Motion", Icons.Rounded.Animation),
    DockItem("profile", "Profile", Icons.Rounded.Person)
)

private val ProfileRoutes = setOf(
    "profile",
    "history",
    "favorites",
    "permissions",
    "publish_announcement"
)

/**
 * Bottom navigation: Home, Search, X Social, Profile, and a separate orange "+" that starts a new X Social post.
 *
 * The pill is real backdrop-blur glass: [hazeState] must be the same state that the page content behind the dock
 * registers with `Modifier.hazeSource(hazeState)` (see XStudioRoot). On Android 12+ the content is blurred through
 * the pill; on older devices the pill falls back to a more opaque tint because RenderEffect blur is unavailable.
 */
@Composable
fun XGlassDock(
    currentRoute: String,
    hazeState: HazeState,
    onNavigate: (String) -> Unit,
    onPost: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = when {
        currentRoute == "search" -> 1
        currentRoute == "xsocial" -> 2
        currentRoute.startsWith("xmotion") -> 3
        currentRoute in ProfileRoutes -> 4
        else -> 0
    }

    val slot by animateFloatAsState(
        targetValue = selected.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.74f,
            stiffness = 420f
        ),
        label = "dock_slot"
    )

    val blurSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }

    val pillShape = RoundedCornerShape(38.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        // ---- Glass navigation pill ------------------------------------------------

        Box(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 460.dp)
                .height(72.dp)
                .clip(pillShape)
                .hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = Color.Black,
                        tint = null,
                        blurRadius = 26.dp,
                        noiseFactor = 0.03f
                    )
                )
                .background(
                    Brush.verticalGradient(
                        if (blurSupported) {
                            listOf(
                                Color(0x66525252),
                                Color(0x66323232)
                            )
                        } else {
                            listOf(
                                Color(0xF0343434),
                                Color(0xF0262626)
                            )
                        }
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color(0x8CFFFFFF),
                            Color(0x1AFFFFFF),
                            Color(0x40FFFFFF)
                        )
                    ),
                    pillShape
                )
        ) {

            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            ) {

                val slotWidth = maxWidth / DockItems.size

                // Sliding selected capsule
                Box(
                    modifier = Modifier
                        .offset(x = slotWidth * slot)
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(32.dp))
                        .background(Color(0xB8101010))
                        .border(
                            1.dp,
                            Color(0x1FFFFFFF),
                            RoundedCornerShape(32.dp)
                        )
                )

                Row(
                    Modifier.fillMaxSize()
                ) {

                    DockItems.forEachIndexed { index, item ->

                        val active = index == selected

                        val tint by animateColorAsState(
                            targetValue = if (active) {
                                XOrange
                            } else {
                                Color(0xFFE2E2E2)
                            },
                            animationSpec = tween(200),
                            label = "dock_tint"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .xClickable {
                                    onNavigate(item.route)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {

                            Icon(
                                item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )

                            Spacer(
                                Modifier.height(2.dp)
                            )

                            Text(
                                text = item.label,
                                color = tint,
                                fontSize = 10.sp,
                                fontWeight = if (active) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.SemiBold
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // ---- "+" post button -------------------------------------------------------

        Box(
            modifier = Modifier
                .size(58.dp)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color(0x59F08A3C),
                                Color.Transparent
                            )
                        ),
                        radius = size.minDimension * 0.82f
                    )
                }
                .xClickable(onClick = onPost)
                .clip(CircleShape)
                .background(XOrangeBrush)
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x59FFFFFF),
                        0.55f to Color.Transparent
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color(0x99FFFFFF),
                            Color(0x1AFFFFFF)
                        )
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {

            Icon(
                Icons.Rounded.Add,
                contentDescription = "New X Social post",
                tint = Color.White,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}
