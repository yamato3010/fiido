package com.yamato3010.fiido

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class AppUpdate(
    val versionName: String,
    val versionCode: Long,
    val url: String,
    val size: Long,
    val sha256: String,
)

internal class AppUpdateException(message: String) : IOException(message)

internal object AppUpdates {
    private val client = OkHttpClient.Builder()
        .followSslRedirects(false)
        .callTimeout(5, TimeUnit.MINUTES)
        .build()
    private val apkName = Regex("""fiido-([1-9][0-9]{0,9})\.apk""")
    private val sha256 = Regex("sha256:[0-9a-f]{64}")
    private val releaseTag = Regex("""v[0-9]+\.[0-9]+\.[0-9]+""")

    suspend fun check(installedVersion: Long): AppUpdate? = runInterruptible(Dispatchers.IO) {
        val repository = BuildConfig.RELEASE_REPOSITORY
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repository/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()

        client.newCall(request).execute().use { response ->
            if (response.code == 404) throw AppUpdateException("公開済みのリリースが見つかりません。")
            if (!response.isSuccessful) throw AppUpdateException("GitHubに接続できませんでした（HTTP ${response.code}）。")
            parseRelease(JSONObject(response.body?.string() ?: throw IOException()), installedVersion, repository)
        }
    }

    internal fun parseRelease(release: JSONObject, installedVersion: Long, repository: String): AppUpdate? {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) {
            throw AppUpdateException("正式版のリリースではありません。")
        }
        val tag = release.getString("tag_name")
        if (!releaseTag.matches(tag)) throw AppUpdateException("リリースのバージョン形式が無効です。")
        val assets = release.getJSONArray("assets")
        val candidates = (0 until assets.length()).map { assets.getJSONObject(it) }
            .mapNotNull { asset ->
                if (asset.optString("state") != "uploaded") return@mapNotNull null
                val match = apkName.matchEntire(asset.optString("name")) ?: return@mapNotNull null
                asset to match.groupValues[1].toLong()
            }
        val (asset, code) = candidates.singleOrNull() ?: throw AppUpdateException("更新用APKが見つかりません。")
        if (code > 2100000000L) throw AppUpdateException("更新用APKのバージョンが無効です。")
        if (code <= installedVersion) return null
        val size = asset.optLong("size")
        val digest = asset.optString("digest")
        val url = asset.optString("browser_download_url").toHttpUrlOrNull()
        val expectedPath = "/$repository/releases/download/$tag/${asset.getString("name")}"
        if (size <= 0 || !sha256.matches(digest) || url == null || !url.isHttps ||
            url.host != "github.com" || url.port != 443 || url.username.isNotEmpty() ||
            url.password.isNotEmpty() || url.query != null || url.fragment != null ||
            url.encodedPath != expectedPath
        ) {
            throw AppUpdateException("更新用APKの情報が無効です。")
        }
        return AppUpdate(tag.removePrefix("v"), code, url.toString(), size, digest.removePrefix("sha256:"))
    }

    suspend fun download(context: Context, update: AppUpdate): File = runInterruptible(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException()
        directory.listFiles()?.filter { it.name.endsWith(".apk") }?.forEach { it.delete() }
        val temporary = File.createTempFile("fiido-", ".apk", directory)
        try {
            val request = Request.Builder().url(update.url).build()
            client.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw IOException()
                body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        copyVerifiedApk(input, output, update.size, update.sha256)
                    }
                }
            }

            val archive = context.packageManager.getPackageArchiveInfo(temporary.path, 0)
            if (archive == null || archive.packageName != context.packageName ||
                PackageInfoCompat.getLongVersionCode(archive) != update.versionCode ||
                archive.versionName != update.versionName ||
                PackageInfoCompat.getLongVersionCode(installedPackage(context)) >= update.versionCode
            ) {
                throw AppUpdateException("APKのアプリIDまたはバージョンが一致しません。")
            }

            File(directory, "fiido-${update.versionCode}.apk").also { apk ->
                if (!temporary.renameTo(apk)) throw IOException()
            }
        } finally {
            temporary.delete()
        }
    }

    @Suppress("DEPRECATION")
    fun installedPackage(context: Context) =
        context.packageManager.getPackageInfo(context.packageName, 0)

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
}

/** Check the entire download before the file can be handed to Android's installer. */
internal fun copyVerifiedApk(input: InputStream, output: OutputStream, size: Long, sha256: String) {
    val digest = MessageDigest.getInstance("SHA-256")
    var received = 0L
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
        val count = input.read(buffer)
        if (count < 0) break
        received += count
        if (received > size) throw AppUpdateException("APKのサイズが一致しません。")
        digest.update(buffer, 0, count)
        output.write(buffer, 0, count)
    }
    val actualDigest = digest.digest().joinToString("") { "%02x".format(it) }
    if (received != size || actualDigest != sha256) {
        throw AppUpdateException("APKのダウンロード内容を確認できませんでした。")
    }
}
