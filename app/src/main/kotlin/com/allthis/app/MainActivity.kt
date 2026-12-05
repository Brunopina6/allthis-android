package com.allthis.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.app.navigation.AllThisApp
import com.allthis.app.navigation.DeepLink
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.ThemeMode
import com.allthis.core.designsystem.theme.VisualPrefs

/** FragmentActivity: necesaria para el diálogo de huella (androidx.biometric). */
class MainActivity : androidx.fragment.app.FragmentActivity() {
    private var pendingLink by mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        applyStoredTheme()
        pendingLink = DeepLink.from(intent)
        setContent {
            FollowThemePrefs()
            val prefs by AllThisData.get.prefs.prefs.collectAsStateWithLifecycle(UserPrefs())
            val security by AllThisData.get.security.prefs.collectAsStateWithLifecycle(null)
            // Ventana segura: oculta AllThis en «Recientes» y evita capturas.
            androidx.compose.runtime.LaunchedEffect(security?.secureWindow) {
                if (security?.secureWindow == true) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
            AllThisTheme(
                themeMode = runCatching { ThemeMode.valueOf(prefs.themeMode) }.getOrDefault(ThemeMode.LIGHT),
                visualPrefs = VisualPrefs(prefs.animationsEnabled, prefs.bubblesEnabled, prefs.hapticsEnabled, prefs.showSeconds),
            ) {
                AllThisApp(
                    versionName = BuildConfig.VERSION_NAME,
                    security = security,
                    deepLink = pendingLink,
                    onDeepLinkHandled = { pendingLink = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLink.from(intent)?.let { pendingLink = it }
    }
}
