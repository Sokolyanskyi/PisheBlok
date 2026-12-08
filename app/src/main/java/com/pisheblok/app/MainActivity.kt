package com.pisheblok.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import com.pisheblok.app.ui.nav.RootApp
import com.pisheblok.app.ui.theme.LocalSchemeState
import com.pisheblok.app.ui.theme.LocalThemeMode
import com.pisheblok.app.ui.theme.PisheBlokTheme
import com.pisheblok.app.ui.theme.ThemeMode
import com.pisheblok.app.ui.theme.ThemePrefs
import com.pisheblok.app.ui.theme.ThemeScheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scheme = mutableStateOf(ThemePrefs.load(this))
        val mode = mutableStateOf(ThemePrefs.loadMode(this))
        setContent {
            CompositionLocalProvider(
                LocalSchemeState provides scheme,
                LocalThemeMode provides mode,
            ) {
                // Режим светлоты выбирается пользователем: система/светлая/тёмная.
                val darkTheme = when (mode.value) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
                // Иконки системных баров следуют ФАКТИЧЕСКОЙ теме приложения,
                // а не системной ночи: при «система тёмная + тема светлая»
                // белые иконки сливались бы со светлым фоном.
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }
                PisheBlokTheme(scheme = scheme.value, darkTheme = darkTheme) {
                    RootApp()
                }
            }
        }
    }
}
