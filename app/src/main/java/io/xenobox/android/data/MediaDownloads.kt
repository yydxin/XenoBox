package io.xenobox.android.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.core.net.toUri
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class MediaSource(val url: String, val mime: String, val proposedName: String, val bytes: Long?)
internal data class MediaTask(val id: Long, val name: String, val state: Int, val reason: Int, val bytes: Long, val total: Long) {
    val finished get() = state == DownloadManager.STATUS_SUCCESSFUL
    val failed get() = state == DownloadManager.STATUS_FAILED
}

internal class MediaDownloads(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val saved = context.getSharedPreferences("xeno_downloads", Context.MODE_PRIVATE)
    private val probe = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(14, TimeUnit.SECONDS).build()

    suspend fun inspect(text: String): MediaSource = runInterruptible(Dispatchers.IO) {
        val url = text.trim().toHttpUrlOrNull() ?: throw IOException("Invalid URL")
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
        val request = Request.Builder().url(url).head().build()
        probe.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val mime = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            require(mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/") && mime != "image/svg+xml")
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty()
            val shortName = sanitize(url.pathSegments.lastOrNull().orEmpty()).ifBlank { "xenobox-media" }
            val name = if (shortName.substringAfterLast('.').length in 2..5 && '.' in shortName || extension.isEmpty())
                shortName else "$shortName.$extension"
            MediaSource(url.toString(), mime, name, response.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0L })
        }
    }

    fun queue(source: MediaSource, requestedName: String): Long {
        val name = sanitize(requestedName).ifBlank { source.proposedName }
        val location = "${UUID.randomUUID()}/$name"
        val id = manager.enqueue(DownloadManager.Request(source.url.toUri()).apply {
            setTitle(name)
            setMimeType(source.mime)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, location)
        })
        saved.edit().putString(id.toString(), name).apply()
        return id
    }

    fun rows(): List<MediaTask> {
        val ids = saved.all.keys.mapNotNull(String::toLongOrNull)
        if (ids.isEmpty()) return emptyList()
        return manager.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    fun column(name: String) = cursor.getColumnIndexOrThrow(name)
                    val id = cursor.getLong(column(DownloadManager.COLUMN_ID))
                    add(MediaTask(id, saved.getString(id.toString(), null) ?: "媒体文件",
                        cursor.getInt(column(DownloadManager.COLUMN_STATUS)), cursor.getInt(column(DownloadManager.COLUMN_REASON)),
                        cursor.getLong(column(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        cursor.getLong(column(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))))
                }
            }.sortedByDescending(MediaTask::id)
        }.orEmpty()
    }

    fun retryLink(id: Long): String? =
        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_URI))
            else null
        }

    fun cancel(id: Long) {
        manager.remove(id)
        saved.edit().remove(id.toString()).apply()
    }

    fun export(id: Long, destination: Uri) {
        manager.openDownloadedFile(id).use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(android.os.ParcelFileDescriptor.dup(descriptor.fileDescriptor)).use { input ->
                checkNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { output -> input.copyTo(output) }
            }
        }
    }

    private fun sanitize(name: String) = name.replace(Regex("""[^\p{L}\p{N} _.()\-]"""), "_")
        .trim(' ', '.').take(100)
}
