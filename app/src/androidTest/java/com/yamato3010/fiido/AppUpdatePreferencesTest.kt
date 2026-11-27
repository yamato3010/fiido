package com.yamato3010.fiido

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppUpdatePreferencesTest {
    @Test
    fun updateChoicesPersistAndOnlySuppressTheSelectedVersion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        val original = storage.all
        try {
            storage.edit().clear().commit()
            val initial = AppUpdatePreferences(context)
            assertTrue(initial.automaticChecks)
            assertTrue(initial.shouldNotify(2))

            initial.skipVersion(2)
            val afterRestart = AppUpdatePreferences(context)
            assertFalse(afterRestart.shouldNotify(2))
            assertTrue(afterRestart.shouldNotify(3))

            afterRestart.updateAutomaticChecks(false)
            val disabled = AppUpdatePreferences(context)
            assertFalse(disabled.automaticChecks)
            assertFalse(disabled.shouldNotify(3))

            disabled.updateAutomaticChecks(true)
            val enabled = AppUpdatePreferences(context)
            assertTrue(enabled.automaticChecks)
            assertFalse(enabled.shouldNotify(2))
            assertTrue(enabled.shouldNotify(3))
        } finally {
            storage.edit().apply {
                clear()
                original["automatic_checks"]?.let { putBoolean("automatic_checks", it as Boolean) }
                original["skipped_version"]?.let { putLong("skipped_version", it as Long) }
            }.commit()
        }
    }
}
