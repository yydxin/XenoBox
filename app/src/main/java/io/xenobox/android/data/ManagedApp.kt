package io.xenobox.android.data

import android.graphics.drawable.Drawable

data class ManagedApp(
    val packageName: String,
    val name: String,
    val icon: Drawable,
    val category: AppCategory?,
    val suggestedCategory: AppCategory?,
    val isSystem: Boolean,
)

enum class AppFilter { All, Classified, Unclassified, System, ThirdParty }

enum class AppSort { Name, PackageName, Category }

fun filterManagedApps(
    apps: List<ManagedApp>,
    query: String,
    filter: AppFilter,
    categoryId: String?,
    sort: AppSort,
): List<ManagedApp> {
    val search = query.trim()
    val byName = compareBy<ManagedApp, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
    val comparator = when (sort) {
        AppSort.Name -> byName
        AppSort.PackageName -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.packageName }
        AppSort.Category -> compareBy<ManagedApp> { it.category == null }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.category?.title.orEmpty() }
            .then(byName)
    }.thenBy { it.packageName }

    return apps.asSequence().filter { app ->
        val matchesFilter = when (filter) {
            AppFilter.All -> true
            AppFilter.Classified -> app.category != null
            AppFilter.Unclassified -> app.category == null
            AppFilter.System -> app.isSystem
            AppFilter.ThirdParty -> !app.isSystem
        }
        matchesFilter && (categoryId == null || app.category?.id == categoryId) &&
            (app.name.contains(search, ignoreCase = true) || app.packageName.contains(search, ignoreCase = true))
    }.sortedWith(comparator).toList()
}
