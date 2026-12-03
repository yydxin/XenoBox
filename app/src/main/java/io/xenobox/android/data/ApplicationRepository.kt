package io.xenobox.android.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Build
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.PublicDatabase

enum class AppCategory(val title: String) {
    Unknown("未分类"), Game("游戏"), Audio("音频"), Video("视频"), Image("图像"),
    Social("社交"), News("新闻"), Maps("地图"), Productivity("效率"), Other("其他")
}

data class ManagedApp(
    val packageName: String,
    val name: String,
    val icon: Drawable,
    val category: AppCategory,
    val customCategory: Boolean,
)

data class AppRouting(val enabled: Boolean, val exclude: Boolean, val packages: Set<String>)

class ApplicationRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("xenobox_app_categories", Context.MODE_PRIVATE)

    fun list(): List<ManagedApp> {
        val manager = context.packageManager
        return manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val application = it.activityInfo.applicationInfo
                val name = application.packageName
                val custom = AppCategory.entries.find { category -> category.name == prefs.getString(name, null) }
                ManagedApp(name, it.loadLabel(manager).toString(), it.loadIcon(manager), custom ?: category(application), custom != null)
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private fun category(info: ApplicationInfo): AppCategory {
        if (Build.VERSION.SDK_INT < 26) return AppCategory.Unknown
        return when (info.category) {
            ApplicationInfo.CATEGORY_GAME -> AppCategory.Game
            ApplicationInfo.CATEGORY_AUDIO -> AppCategory.Audio
            ApplicationInfo.CATEGORY_VIDEO -> AppCategory.Video
            ApplicationInfo.CATEGORY_IMAGE -> AppCategory.Image
            ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.Social
            ApplicationInfo.CATEGORY_NEWS -> AppCategory.News
            ApplicationInfo.CATEGORY_MAPS -> AppCategory.Maps
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.Productivity
            else -> AppCategory.Unknown
        }
    }

    fun categorize(name: String, category: AppCategory?) {
        prefs.edit().putString(name, category?.name).apply()
    }

    fun countClassified(): Int = prefs.all.size

    fun getRouting() = AppRouting(
        DataStore.proxyApps,
        DataStore.bypass,
        DataStore.individual.lineSequence().filter { it.isNotBlank() }.toSet(),
    )

    fun setRouting(state: AppRouting) {
        PublicDatabase.instance.runInTransaction {
            DataStore.individual = state.packages.sorted().joinToString("\n")
            DataStore.bypass = state.exclude
            DataStore.proxyApps = state.enabled
        }
    }
}
