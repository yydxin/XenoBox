package io.xenobox.android.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal data class ReleaseApk(val name: String, val bytes: Long, val sha256: String?)
internal data class GitHubRelease(
    val tag: String,
    val date: Instant,
    val notes: String,
    val url: String,
    val preview: Boolean,
    val apks: List<ReleaseApk>,
)

internal object GitHubReleaseRepository {
    private const val Project = "https://github.com/yydxin/XenoBox"
    private const val MaxApk = 200L * 1024 * 1024
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).followRedirects(false).build()
    private val version = Regex("""v?(\d+)\.(\d+)\.(\d+)""")
    private val sha = Regex("[a-fA-F0-9]{64}")

    suspend fun latest(): GitHubRelease? = runInterruptible(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/yydxin/XenoBox/releases?per_page=10")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub HTTP ${response.code}")
            val body = checkNotNull(response.body).source()
            require(!body.request(524_289L))
            val releases = JSONArray(body.readUtf8())
            (0 until releases.length()).mapNotNull { readRelease(releases.getJSONObject(it)) }.maxByOrNull(GitHubRelease::date)
        }
    }

    fun isNewer(tag: String, installedName: String): Boolean? {
        val target = version.matchEntire(tag)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null } ?: return null
        val installed = version.matchEntire(installedName)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null } ?: return null
        return target.zip(installed).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
    }

    private fun readRelease(item: JSONObject): GitHubRelease? {
        if (item.optBoolean("draft")) return null
        val tag = item.optString("tag_name")
        if (!version.matches(tag)) return null
        val assets = item.optJSONArray("assets") ?: return null
        val apks = (0 until assets.length()).mapNotNull { index ->
            val asset = assets.getJSONObject(index)
            val name = asset.optString("name")
            val size = asset.optLong("size")
            if (!name.endsWith(".apk", ignoreCase = true) || size !in 1..MaxApk) return@mapNotNull null
            val checksum = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.substringAfter(':')
                ?.takeIf(sha::matches)?.lowercase()
            ReleaseApk(name, size, checksum)
        }
        if (apks.isEmpty()) return null
        return GitHubRelease(tag, Instant.parse(item.getString("published_at")), item.optString("body").take(12_000),
            "$Project/releases/tag/$tag", item.optBoolean("prerelease"), apks)
    }

    suspend fun verify(context: Context, uri: Uri, release: GitHubRelease): String = runInterruptible(Dispatchers.IO) {
        if (release.apks.none { it.sha256 != null }) return@runInterruptible "发布未提供文件的 SHA-256 校验值。"
        val file = File.createTempFile("xenobox-update-", ".apk", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val limit = release.apks.maxOf(ReleaseApk::bytes)
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        size += count
                        if (size > limit) return@runInterruptible "文件大小与该发布不符。"
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            val asset = release.apks.firstOrNull { it.bytes == size && it.sha256 == hex }
                ?: return@runInterruptible "文件的 SHA-256 与发布记录不符。"
            val manager = context.packageManager
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            @Suppress("DEPRECATION")
            val downloaded = manager.getPackageArchiveInfo(file.path, flags)
                ?: return@runInterruptible "Android 无法读取 APK 的包名及签名。"
            if (downloaded.packageName != context.packageName) return@runInterruptible "APK 的应用包名与当前安装不同。"
            @Suppress("DEPRECATION")
            val installed = manager.getPackageInfo(context.packageName, flags)
            val apkSignatures = signerSet(downloaded)
            val installedSignatures = signerSet(installed)
            if (apkSignatures.isEmpty() || apkSignatures != installedSignatures) {
                return@runInterruptible "SHA-256 一致，APK 签名证书与当前安装不同。"
            }
            "${asset.name} 的 SHA-256、应用包名及当前签名证书一致。"
        } finally {
            file.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun signerSet(info: PackageInfo) =
        if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        else info.signatures?.toSet().orEmpty()
}
