package io.xenobox.android.data

data class AppCategory(
    val id: String,
    val title: String,
    val isCustom: Boolean = false,
) {
    companion object {
        internal val Game = AppCategory("Game", "游戏")
        internal val Audio = AppCategory("Audio", "音频")
        internal val Video = AppCategory("Video", "视频")
        internal val Image = AppCategory("Image", "图像")
        internal val Social = AppCategory("Social", "社交")
        internal val News = AppCategory("News", "新闻")
        internal val Maps = AppCategory("Maps", "地图")
        internal val Productivity = AppCategory("Productivity", "效率")

        val builtIn: List<AppCategory> = listOf(
            Game, Audio, Video, Image, Social, News, Maps, Productivity, AppCategory("Other", "其他"),
        )
    }
}

/** 0.2.5 stored category IDs directly under each package name. Custom definitions use a reserved prefix. */
internal class AppClassification(private val entries: Map<String, *>) {
    val categories: List<AppCategory> = AppCategory.builtIn + entries.mapNotNull { (key, value) ->
        val title = value as? String
        if (key.startsWith(CUSTOM_PREFIX) && !title.isNullOrBlank()) {
            AppCategory(key, title, isCustom = true)
        } else null
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

    private val categoriesById = categories.associateBy { it.id }

    fun categoryFor(packageName: String): AppCategory? = categoriesById[entries[packageName] as? String]

    fun countClassified(): Int = entries.keys.count { !it.startsWith(CUSTOM_PREFIX) && categoryFor(it) != null }

    fun contains(categoryId: String): Boolean = categoryId in categoriesById

    fun newCategoryTitle(input: String): String? = input.trim().takeIf { title ->
        title.length in 1..32 && title.none(Char::isISOControl) &&
            title != "未分类" && categories.none { it.title.equals(title, ignoreCase = true) }
    }

    companion object {
        const val CUSTOM_PREFIX = "custom:"
    }
}

// Exact package rules suggest a category when Android has no recognized category metadata.
private val localCategoryRules = mapOf(
    "com.google.android.apps.maps" to AppCategory.Maps,
    "com.google.android.apps.photos" to AppCategory.Image,
    "com.google.android.apps.youtube.music" to AppCategory.Audio,
    "com.google.android.youtube" to AppCategory.Video,
)

internal fun suggestedAppCategory(packageName: String, systemCategory: AppCategory?): AppCategory? =
    systemCategory ?: localCategoryRules[packageName]
