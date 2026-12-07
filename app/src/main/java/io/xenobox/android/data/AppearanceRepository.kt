package io.xenobox.android.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.palette.graphics.Palette
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class ThemeMode(val title: String) {
    System("跟随系统"), Light("浅色"), Dark("深色")
}

enum class UiStyle(val title: String) {
    Material("默认"), Miuix("MIUI"), LiquidMiuix("液态玻璃 + MIUI"), Glasmio("iOS（液态玻璃）")
}

data class Preferences(
    val uiStyle: UiStyle = UiStyle.Material,
    val theme: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val wallpaperColor: Boolean = false,
    val wallpaper: String? = null,
    val wallpaperAccent: Int? = null,
    val blur: Float = 0f,
    val brightness: Float = 0.68f,
    val opacity: Float = 0.94f,
    val capsule: Boolean = false,
    val reputation: Boolean = false,
)

class AppearanceRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("xenobox_preferences", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "wallpaper")
    private val wallpaperMutex = Mutex()
    private val mutable = MutableStateFlow(
        Preferences(
            uiStyle = UiStyle.entries.find { it.name == prefs.getString("ui_style", null) }
                ?: UiStyle.Material,
            theme = ThemeMode.entries.find { it.name == prefs.getString("theme", null) }
                ?: ThemeMode.System,
            dynamicColor = prefs.getBoolean("dynamic", true),
            wallpaperColor = prefs.getBoolean("wallpaper_color", false),
            wallpaper = prefs.getString("wallpaper", null)?.takeIf { wallpaperFile(it).isFile },
            wallpaperAccent = prefs.getInt("accent", 0).takeUnless { it == 0 },
            blur = prefs.getFloat("blur", 0f),
            brightness = prefs.getFloat("brightness", 0.68f),
            opacity = prefs.getFloat("opacity", 0.94f),
            capsule = prefs.getBoolean("capsule", false),
            reputation = prefs.getBoolean("reputation", false),
        )
    )
    val state = mutable.asStateFlow()

    internal fun exportSettings() = mutable.value.let { current ->
        JSONObject().put("uiStyle", current.uiStyle.name)
            .put("theme", current.theme.name).put("dynamic", current.dynamicColor)
            .put("wallpaperColor", current.wallpaperColor).put("brightness", current.brightness.toDouble())
            .put("opacity", current.opacity.toDouble()).put("blur", current.blur.toDouble())
    }

    internal fun restoreSettings(settings: JSONObject) = update { current ->
        current.copy(
            uiStyle = UiStyle.entries.find { it.name == settings.optString("uiStyle") } ?: current.uiStyle,
            theme = ThemeMode.entries.find { it.name == settings.optString("theme") } ?: current.theme,
            dynamicColor = settings.optBoolean("dynamic", current.dynamicColor),
            wallpaperColor = settings.optBoolean("wallpaperColor", current.wallpaperColor),
            brightness = settings.optDouble("brightness", current.brightness.toDouble()).toFloat().coerceIn(.2f, 1f),
            opacity = settings.optDouble("opacity", current.opacity.toDouble()).toFloat().coerceIn(.78f, 1f),
            blur = settings.optDouble("blur", current.blur.toDouble()).toFloat().coerceIn(0f, 1f),
        )
    }

    @Synchronized
    fun update(transform: (Preferences) -> Preferences) {
        val next = transform(mutable.value)
        prefs.edit()
            .putString("ui_style", next.uiStyle.name)
            .putString("theme", next.theme.name)
            .putBoolean("dynamic", next.dynamicColor)
            .putBoolean("wallpaper_color", next.wallpaperColor)
            .putString("wallpaper", next.wallpaper)
            .putInt("accent", next.wallpaperAccent ?: 0)
            .putFloat("blur", next.blur)
            .putFloat("brightness", next.brightness)
            .putFloat("opacity", next.opacity)
            .putBoolean("capsule", next.capsule)
            .putBoolean("reputation", next.reputation)
            .apply()
        mutable.value = next
    }

    fun wallpaperFile(name: String) = File(directory, name)

    suspend fun importWallpaper(uri: Uri) = wallpaperMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!directory.exists() && !directory.mkdirs()) throw IOException()
            val image = File.createTempFile("image-", ".img", directory)
            try {
                val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
                stream.use { input ->
                    image.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val length = input.read(buffer)
                            if (length < 0) break
                            total += length
                            if (total > 32L * 1024 * 1024) throw IOException("Image too large")
                            output.write(buffer, 0, length)
                        }
                    }
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(image.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
                val options = BitmapFactory.Options().apply {
                    inSampleSize = Integer.highestOneBit(
                        (maxOf(bounds.outWidth, bounds.outHeight) / 240).coerceAtLeast(1)
                    )
                }
                val sample = BitmapFactory.decodeFile(image.path, options) ?: throw IOException()
                val accent = try {
                    val palette = Palette.from(sample).generate()
                    (palette.vibrantSwatch ?: palette.dominantSwatch)?.rgb
                } finally {
                    sample.recycle()
                }
                val previous = state.value.wallpaper
                update { it.copy(wallpaper = image.name, wallpaperAccent = accent) }
                previous?.let { wallpaperFile(it).delete() }
            } catch (error: Exception) {
                image.delete()
                throw error
            }
        }
    }

    suspend fun resetWallpaper() = wallpaperMutex.withLock {
        withContext(Dispatchers.IO) {
            val previous = state.value.wallpaper
            update { current ->
                current.copy(
                    wallpaper = null, wallpaperAccent = null, wallpaperColor = false,
                    blur = 0f, brightness = 0.68f, opacity = 0.94f,
                )
            }
            previous?.let { wallpaperFile(it).delete() }
        }
    }
}
