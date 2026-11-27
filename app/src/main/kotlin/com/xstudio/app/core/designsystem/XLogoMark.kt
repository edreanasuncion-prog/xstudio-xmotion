package com.xstudio.app.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xstudio.app.R

/**
 * The new X Studio mark (res/drawable-nodpi/xstudio_x_logo.png: white glyph on a transparent background,
 * built from the supplied logo). Used by the loading screen and the login / sign-up screen.
 * [XStudioLogo] also draws this mark, so every screen shows the same logo.
 */
@Composable
fun XLogoMark(modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Image(
        painter = painterResource(R.drawable.xstudio_x_logo),
        contentDescription = "X Studio",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}
