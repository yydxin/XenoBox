package io.xenobox.android.data

import android.app.DownloadManager
import android.content.Context
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class MediaSource(val url: String, val mime: String, val proposedName: String, val bytes: Long?)
internal data class MediaTask(val id: Long, val name: String, val state: Int, val reason: Int, val bytes: Long, val total: Long) {
    val finished get() = state == DownloadManager.STATUS_SUCCESSFUL
    val failed get() = state == DownloadManager.STATUS_FAILED
}

internal class MediaInspectionException(message: String) : IOException(message)

internal class MediaDownloads(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val saved = context.getSharedPreferences("xeno_downloads", Context.MODE_PRIVATE)
    private val probe = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(14, TimeUnit.SECONDS).build()

    suspend fun inspect(text: String): MediaSource = runInterruptible(Dispatchers.IO) {
        val url = text.trim().toHttpUrlOrNull()
            ?: throw MediaInspectionException("请输入有效的 HTTPS 链接。")
        if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) {
            throw MediaInspectionException("请使用不含登录信息或片段的 HTTPS 媒体直链。")
        }
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        // Some origins only accept GET or omit headers in HEAD. Inspect headers and close without reading the file.
        val head = probe.newCall(request.head().build()).execute().use { response ->
            when {
                response.isSuccessful -> response.mediaMime()?.let {
                    it to response.header("Content-Length")?.toLongOrNull()?.takeIf { bytes -> bytes >= 0 }
                }
                response.code == 405 || response.code == 501 -> null
                else -> throw MediaInspectionException("文件服务器返回 HTTP ${response.code}。")
            }
        }
        val (mime, bytes) = head ?: probe.newCall(request.get().header("Range", "bytes=0-0").build()).execute()
            .use { response ->
                if (!response.isSuccessful) throw MediaInspectionException("文件服务器返回 HTTP ${response.code}。")
                val format = response.mediaMime()
                    ?: throw MediaInspectionException("链接未返回受支持的音频、视频或图片。")
                val length = if (response.code == 206) response.header("Content-Range")?.substringAfterLast('/')
                    else response.header("Content-Length")
                format to length?.toLongOrNull()?.takeIf { it >= 0 }
            }
        val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty()
        val shortName = sanitize(url.pathSegments.lastOrNull().orEmpty()).ifBlank { "xenobox-media" }
        val hasExtension = '.' in shortName && shortName.substringAfterLast('.').length in 2..5
        val name = if (hasExtension || extension.isEmpty()) shortName else "$shortName.$extension"
        MediaSource(url.toString(), mime, name, bytes)
    }

    private fun Response.mediaMime(): String? =
        header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()?.takeIf {
            it.startsWith("video/") || it.startsWith("audio/") || it.startsWith("image/") && it != "image/svg+xml"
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
        val descriptor = manager.openDownloadedFile(id)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            checkNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { output -> input.copyTo(output) }
        }
    }

    @RequiresApi(29)
    fun saveToMediaLibrary(task: MediaTask) {
        check(task.finished)
        val mime = manager.getMimeTypeForDownloadedFile(task.id).orEmpty()
        val (collection, directory) = when (mime.substringBefore('/')) {
            "video" -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MOVIES
            "audio" -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MUSIC
            "image" -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_PICTURES
            else -> throw IOException("Unsupported media format")
        }
        val resolver = context.contentResolver
        val uri = checkNotNull(resolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, task.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/XenoBox")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            export(task.id, uri)
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1)
        } catch (failure: Exception) {
            resolver.delete(uri, null, null)
            throw failure
        }
    }

    private fun sanitize(name: String) = name.replace(Regex("""[^\p{L}\p{N} _.()\-]"""), "_")
        .trim(' ', '.').take(100)
}
