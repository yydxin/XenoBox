package io.xenobox.android

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.ThemeMode
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XenoStateTest {
    @Test fun savesAppearanceAndCapsulePreferencesAcrossRepositoryInstances() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString()
        val dir = File(base.cacheDir, token).apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getFilesDir(): File = dir
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                base.getSharedPreferences("$name-$token", mode)
        }
        try {
            val repository = AppearanceRepository(context)
            assertFalse(repository.state.value.capsule)

            val image = File(dir, "test.png")
            val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(0xFF287659.toInt())
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            repository.importWallpaper(Uri.fromFile(image))
            repository.update { it.copy(theme = ThemeMode.Dark, brightness = 0.5f, wallpaperColor = true, capsule = true) }

            val restored = AppearanceRepository(context).state.value
            assertEquals(ThemeMode.Dark, restored.theme)
            assertTrue(restored.capsule)
            assertEquals(0.5f, restored.brightness, 0f)
            assertNotNull(restored.wallpaperAccent)
            assertTrue(repository.wallpaperFile(checkNotNull(restored.wallpaper)).isFile)

            repository.resetWallpaper()
            assertFalse(repository.wallpaperFile(checkNotNull(restored.wallpaper)).exists())
        } finally {
            context.getSharedPreferences("xenobox_preferences", Context.MODE_PRIVATE).edit().clear().commit()
            dir.deleteRecursively()
        }
    }
}
