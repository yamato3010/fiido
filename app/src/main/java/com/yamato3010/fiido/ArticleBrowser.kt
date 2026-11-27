package com.yamato3010.fiido

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

internal fun Uri.isWebPage(): Boolean = (scheme == "https" || scheme == "http") && !host.isNullOrBlank()

internal fun openArticleBrowser(context: Context, page: Uri) {
    // Resolve a generic URL so an app link for this particular article cannot select a different app.
    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    val manager = context.packageManager
    val flags = PackageManager.MATCH_DEFAULT_ONLY
    val resolved = manager.resolveActivity(browserIntent, flags)?.activityInfo?.packageName
    val browserPackage = resolved?.takeIf { name ->
        manager.queryIntentActivities(browserIntent, flags).any { it.activityInfo.packageName == name }
    }
    val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
    tab.intent.addCategory(Intent.CATEGORY_BROWSABLE)
    tab.intent.setPackage(browserPackage)
    tab.launchUrl(context, page)
}
