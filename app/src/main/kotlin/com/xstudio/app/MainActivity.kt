package com.xstudio.app

import android.os.Bundle
import android.os.Build
import android.graphics.Color
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.xstudio.app.authentication.AuthViewModel
import com.xstudio.app.core.designsystem.XStudioTheme
import com.xstudio.app.core.performance.CpuProfileOverlay
import com.xstudio.app.navigation.XStudioRoot

class MainActivity : ComponentActivity() {
    private val authViewModel: AuthViewModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        authViewModel.handleAuthDeepLink(intent)
        consumePushExtras(intent)
    }

    /** A tapped notification carries a route such as chat:<id>; hand it to the UI. */
    private fun consumePushExtras(intent: Intent?) {
        val route = intent?.getStringExtra(com.xstudio.app.push.DeepLinkBus.EXTRA_ROUTE)
        if (!route.isNullOrBlank()) {
            com.xstudio.app.push.DeepLinkBus.route.value = route
            intent.removeExtra(com.xstudio.app.push.DeepLinkBus.EXTRA_ROUTE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authViewModel.handleAuthDeepLink(intent)
        consumePushExtras(intent)
        // Draw edge-to-edge with genuinely transparent system bars.
        // Disable Android's automatic navigation-bar contrast scrim so it
        // cannot darken or obscure the app's bottom navigation/content.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.navigationBarColor = Color.TRANSPARENT
        window.statusBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.navigationBarDividerColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        val prefs = getSharedPreferences("xstudio_prefs", MODE_PRIVATE)
        val initialPageScale = prefs.getFloat("xe_page_scale", 0.85f).coerceIn(0.80f, 1.20f)
        setContent {
            var cpuOverlayEnabled by rememberSaveable { mutableStateOf(false) }
            var pageScale by rememberSaveable { mutableFloatStateOf(initialPageScale) }

            XStudioTheme(pageScale = pageScale) {
                Box(modifier = Modifier.fillMaxSize()) {
                    XStudioRoot(
                        authViewModel = authViewModel,
                        cpuOverlayEnabled = cpuOverlayEnabled,
                        onToggleCpuOverlay = { cpuOverlayEnabled = it },
                        pageScale = pageScale,
                        onChangePageScale = { next ->
                            val clamped = next.coerceIn(0.80f, 1.20f)
                            pageScale = clamped
                            prefs.edit().putFloat("xe_page_scale", clamped).apply()
                        }
                    )

                    CpuProfileOverlay(
                        enabled = cpuOverlayEnabled,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
        }
    }
}
