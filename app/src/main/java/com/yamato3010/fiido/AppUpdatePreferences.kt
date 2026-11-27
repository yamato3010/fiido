package com.yamato3010.fiido

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class AppUpdatePreferences(context: Context) {
    private val preferences = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)

    var automaticChecks by mutableStateOf(preferences.getBoolean("automatic_checks", true))
        private set
    private var skippedVersion = preferences.getLong("skipped_version", -1)

    fun updateAutomaticChecks(enabled: Boolean) {
        automaticChecks = enabled
        preferences.edit().putBoolean("automatic_checks", enabled).apply()
    }

    fun skipVersion(versionCode: Long) {
        skippedVersion = versionCode
        preferences.edit().putLong("skipped_version", versionCode).apply()
    }

    fun shouldNotify(versionCode: Long): Boolean = automaticChecks && versionCode != skippedVersion
}
