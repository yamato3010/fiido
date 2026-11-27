package com.yamato3010.fiido.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

internal enum class ThemeMode(val title: String) {
    System("システム"), Light("ライト"), Dark("ダーク");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}

@Stable
internal class ThemePreferences(context: Context) {
    private val preferences = context.getSharedPreferences("app_theme", Context.MODE_PRIVATE)
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var mode by mutableStateOf(ThemeMode.entries.firstOrNull {
        it.name == preferences.getString("mode", null)
    } ?: ThemeMode.System)
        private set
    var dynamicColor by mutableStateOf(supportsDynamicColor && preferences.getBoolean("dynamic_color", true))
        private set

    fun updateMode(value: ThemeMode) {
        mode = value
        preferences.edit().putString("mode", value.name).apply()
    }

    fun updateDynamicColor(value: Boolean) {
        dynamicColor = value && supportsDynamicColor
        preferences.edit().putBoolean("dynamic_color", dynamicColor).apply()
    }
}

internal val LocalThemePreferences = staticCompositionLocalOf<ThemePreferences> {
    error("Theme preferences must be provided by FiidoTheme")
}
