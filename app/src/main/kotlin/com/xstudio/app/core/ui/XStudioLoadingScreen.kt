package com.xstudio.app.core.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.xstudio.app.core.designsystem.XLogoMark

/**
 * Minimal X Studio startup loader matching the supplied reference video:
 * pure black canvas, the new X mark (scales in, then breathes), and three animated dots.
 */
@Composable
fun XStudioLoadingScreen(modifier: Modifier = Modifier) {
    var logoFullyVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { logoFullyVisible = true }

    val logoAlpha by animateFloatAsState(
        targetValue = if (logoFullyVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "xstudio_logo_fade"
    )
    val logoEntrance by animateFloatAsState(
        targetValue = if (logoFullyVisible) 1f else 0.82f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "xstudio_logo_scale"
    )

    val dotTransition = rememberInfiniteTransition(label = "xstudio_loading_dots")
    val firstDotAlpha by dotTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(430, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "xstudio_loading_dot_1"
    )
    val secondDotAlpha by dotTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(430, delayMillis = 150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "xstudio_loading_dot_2"
    )
    val thirdDotAlpha by dotTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(430, delayMillis = 300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "xstudio_loading_dot_3"
    )
    val dotAlphas = listOf(firstDotAlpha, secondDotAlpha, thirdDotAlpha)
    // Slow breathing once the logo has arrived.
    val breathe by dotTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.045f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "xstudio_logo_breathe"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        XLogoMark(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    alpha = logoAlpha
                    scaleX = logoEntrance * breathe
                    scaleY = logoEntrance * breathe
                },
            size = 96.dp
        )

        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = maxHeight * 0.35f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            dotAlphas.forEach { alpha ->
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(com.xstudio.app.core.designsystem.XOrange.copy(alpha = alpha))
                )
            }
        }
    }
}
