package com.yamato3010.fiido

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Stable
internal class AppUpdateState(context: Context) {
    val preferences = AppUpdatePreferences(context)
    private val installed = AppUpdates.installedPackage(context)
    val versionName: String = installed.versionName.orEmpty()
    private val versionCode = PackageInfoCompat.getLongVersionCode(installed)
    var update by mutableStateOf<AppUpdate?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var showPrompt by mutableStateOf(false)
    private var apk: File? = null

    suspend fun check(automatic: Boolean = false) {
        if (busy || BuildConfig.DEBUG) return
        if (automatic && !preferences.automaticChecks) return
        busy = true
        message = "更新を確認中…"
        try {
            apk = null
            update = null
            update = AppUpdates.check(versionCode)
            message = update?.let { "バージョン ${it.versionName} をインストールできます。" }
                ?: "最新版を使用しています。"
            showPrompt = automatic && update?.let { preferences.shouldNotify(it.versionCode) } == true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            message = (failure as? AppUpdateException)?.message ?: "更新を確認できませんでした。"
        } finally {
            busy = false
        }
    }

    fun skipVersion() {
        update?.let { preferences.skipVersion(it.versionCode) }
        showPrompt = false
    }

    suspend fun install(context: Context) {
        val available = update ?: return
        if (busy) return
        busy = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !AppUpdates.canInstall(context)) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".toUri()))
                message = "fiidoからのインストールを許可し、戻ってもう一度インストールを押してください。"
                return
            }
            val downloaded = apk?.takeIf { it.isFile } ?: run {
                message = "バージョン ${available.versionName} をダウンロード中…"
                AppUpdates.download(context.applicationContext, available).also { apk = it }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", downloaded)
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            message = "Androidの画面でインストールを確認してください。"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            message = (failure as? AppUpdateException)?.message
                ?: "更新を準備できませんでした。もう一度お試しください。"
        } finally {
            busy = false
        }
    }
}

@Composable
internal fun rememberAppUpdateState(): AppUpdateState {
    val context = LocalContext.current
    return remember(context) { AppUpdateState(context) }
}

@Composable
internal fun AppUpdateSettings(state: AppUpdateState) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("アプリの更新", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("現在のバージョン ${state.versionName}", style = MaterialTheme.typography.bodyMedium)
                if (BuildConfig.DEBUG) {
                    Text("アプリ内更新を利用するには、GitHub Releasesの配布版をインストールしてください。",
                        style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = state.preferences.automaticChecks, role = Role.Switch,
                                onValueChange = {
                                    haptic.toggleFeedback(it)
                                    state.preferences.updateAutomaticChecks(it)
                                })
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("自動で更新を確認", style = MaterialTheme.typography.titleSmall)
                            Text("起動時に新しいバージョンを確認して通知します。",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = state.preferences.automaticChecks, onCheckedChange = null)
                    }
                    state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(enabled = !state.busy, onClick = { scope.launch { state.check() } }) {
                        Text("更新を確認")
                    }
                    if (state.update != null) {
                        Button(enabled = !state.busy, onClick = { scope.launch { state.install(context) } }) {
                            Text("ダウンロードしてインストール")
                        }
                    }
                }
            }
        }
    }
}
