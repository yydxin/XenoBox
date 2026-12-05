package io.xenobox.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import java.util.UUID
import org.json.JSONObject

data class AppRouting(val enabled: Boolean, val exclude: Boolean, val packages: Set<String>)

internal class InvalidAppCategoryTitle : IllegalArgumentException()

class ApplicationRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("xenobox_app_categories", Context.MODE_PRIVATE)

    // The overview and filters intentionally use the packages visible to this app.
    @SuppressLint("QueryPermissionsNeeded")
    @Suppress("DEPRECATION")
    internal fun list(classification: AppClassification): List<ManagedApp> {
        val manager = context.packageManager
        val installed = if (Build.VERSION.SDK_INT >= 33) {
            manager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else manager.getInstalledApplications(0)
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP

        return installed.filter { it.packageName != context.packageName }.map { app ->
            ManagedApp(
                packageName = app.packageName,
                name = app.loadLabel(manager).toString(),
                icon = app.loadIcon(manager),
                category = classification.categoryFor(app.packageName),
                suggestedCategory = suggestedAppCategory(app.packageName, systemCategory(app)),
                isSystem = app.flags and systemFlags != 0,
            )
        }
    }

    private fun systemCategory(info: ApplicationInfo): AppCategory? {
        if (Build.VERSION.SDK_INT < 26) return null
        return when (info.category) {
            ApplicationInfo.CATEGORY_GAME -> AppCategory.Game
            ApplicationInfo.CATEGORY_AUDIO -> AppCategory.Audio
            ApplicationInfo.CATEGORY_VIDEO -> AppCategory.Video
            ApplicationInfo.CATEGORY_IMAGE -> AppCategory.Image
            ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.Social
            ApplicationInfo.CATEGORY_NEWS -> AppCategory.News
            ApplicationInfo.CATEGORY_MAPS -> AppCategory.Maps
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.Productivity
            else -> null
        }
    }

    internal fun classification() = synchronized(categoryLock) { AppClassification(prefs.all) }

    fun categorize(packageNames: Set<String>, category: AppCategory?) = synchronized(categoryLock) {
        if (packageNames.isEmpty()) return@synchronized
        require(category == null || classification().contains(category.id))
        persistCategories(packageNames.associateWith { category?.id })
    }

    fun createCategory(input: String) = synchronized(categoryLock) {
        val title = classification().newCategoryTitle(input) ?: throw InvalidAppCategoryTitle()
        val id = AppClassification.CUSTOM_PREFIX + UUID.randomUUID()
        persistCategories(mapOf(id to title))
    }

    private fun persistCategories(changes: Map<String, String?>) {
        val previous = prefs.all
        val edit = prefs.edit()
        changes.forEach { (key, value) -> edit.putString(key, value) }
        if (edit.commit()) return

        // SharedPreferences applies edits to memory even if the write to disk fails.
        prefs.edit {
            changes.keys.forEach { key -> putString(key, previous[key] as? String) }
        }
        error("Unable to write app categories")
    }

    internal fun exportCategories(): JSONObject = synchronized(categoryLock) {
        JSONObject(prefs.all.filterValues { it is String })
    }

    internal fun validateCategories(snapshot: JSONObject): Map<String, String> {
        require(snapshot.length() <= 10_000)
        val entries = snapshot.keys().asSequence().associateWith { snapshot.getString(it) }
        val classifications = AppClassification(entries)
        for ((key, value) in entries) {
            if (key.startsWith(AppClassification.CUSTOM_PREFIX)) {
                UUID.fromString(key.removePrefix(AppClassification.CUSTOM_PREFIX))
                require(value.length in 1..32 && value.none(Char::isISOControl))
            } else {
                require(key.length in 1..255 && key.all { it.isLetterOrDigit() || it == '.' || it == '_' })
                require(classifications.categoryFor(key) != null)
            }
        }
        return entries
    }

    internal fun restoreCategories(entries: Map<String, String>) = synchronized(categoryLock) {
        persistCategories(prefs.all.keys.associateWith { entries[it] } + entries)
    }

    fun countClassified(): Int = classification().countClassified()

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

    private companion object {
        val categoryLock = Any()
    }
}
