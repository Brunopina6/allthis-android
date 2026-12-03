package com.allthis.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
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

class MainActivity : ComponentActivity() {
    private var pendingLink by mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        pendingLink = DeepLink.from(intent)
        setContent {
            val prefs by AllThisData.get.prefs.prefs.collectAsStateWithLifecycle(UserPrefs())
            AllThisTheme(
                themeMode = runCatching { ThemeMode.valueOf(prefs.themeMode) }.getOrDefault(ThemeMode.LIGHT),
                visualPrefs = VisualPrefs(prefs.animationsEnabled, prefs.bubblesEnabled, prefs.hapticsEnabled, prefs.showSeconds),
            ) {
                AllThisApp(
                    versionName = BuildConfig.VERSION_NAME,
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
