package com.lumatech.notivo

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.lumatech.notivo.di.ServiceLocator
import com.lumatech.notivo.domain.model.ThemeMode

/**
 * Application entry point holding the [ServiceLocator] and applying saved theme preferences.
 */
class NotivoApplication : Application() {

    lateinit var serviceLocator: ServiceLocator
        private set

    override fun onCreate() {
        super.onCreate()
        serviceLocator = ServiceLocator(this)
        val prefs = serviceLocator.preferencesRepository.getCurrentPreferences()
        applyThemeMode(this, prefs.themeMode)
    }

    companion object {
        fun applyThemeMode(context: Context, mode: ThemeMode) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Keep platform per-app night mode unlocked (MODE_NIGHT_AUTO) so AppCompatDelegate
                // manages SYSTEM/LIGHT/DARK cleanly with a single Activity recreate and no OS double-relaunch.
                context.getSystemService(UiModeManager::class.java)?.let { uiModeManager ->
                    runCatching { uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO) }
                }
            }
            applyThemeMode(mode)
        }

        fun applyThemeMode(mode: ThemeMode) {
            val delegateMode = when (mode) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
            AppCompatDelegate.setDefaultNightMode(delegateMode)
        }
    }
}
