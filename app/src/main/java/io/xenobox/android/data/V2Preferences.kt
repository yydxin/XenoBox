package io.xenobox.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.v2Preferences by preferencesDataStore("xenobox_v2")

data class BlurSettings(val wallpaper: Boolean = true, val navigation: Boolean = true, val toolbar: Boolean = true)

enum class BlurTarget(val label: String) {
    Wallpaper("壁纸背景模糊"), Navigation("底部悬浮导航栏背景模糊"), Toolbar("顶部悬浮栏背景模糊");
}

class V2Preferences(context: Context) {
    private val store = context.applicationContext.v2Preferences
    private val manualColorKey = intPreferencesKey("manual_color")

    val manualColor = store.data.map { it[manualColorKey] }
    private val blurKeys = BlurTarget.entries.associateWith { booleanPreferencesKey("blur_${it.name.lowercase()}") }
    private val hideNavigationLabelsKey = booleanPreferencesKey("hide_navigation_labels")
    val hideNavigationLabels = store.data.map { it[hideNavigationLabelsKey] ?: false }

    suspend fun setHideNavigationLabels(hidden: Boolean) {
        store.edit { it[hideNavigationLabelsKey] = hidden }
    }

    private val stunKey = stringPreferencesKey("stun_address")

    val blur = store.data.map {
        BlurSettings(it[blurKeys.getValue(BlurTarget.Wallpaper)] ?: true,
            it[blurKeys.getValue(BlurTarget.Navigation)] ?: true,
            it[blurKeys.getValue(BlurTarget.Toolbar)] ?: true)
    }
    val stunAddress = store.data.map { it[stunKey].orEmpty() }

    suspend fun setBlur(target: BlurTarget, enabled: Boolean) {
        store.edit { it[blurKeys.getValue(target)] = enabled }
    }

    suspend fun setStunAddress(address: String) {
        store.edit { it[stunKey] = address }
    }

    val aliases = store.data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            val id = key.name.takeIf { it.startsWith("profile_name_") }?.substringAfterLast('_')?.toLongOrNull()
            if (id != null && value is String) id to value else null
        }.toMap()
    }

    suspend fun setManualColor(value: Int?) {
        store.edit { prefs ->
            if (value == null) prefs.remove(manualColorKey) else prefs[manualColorKey] = value
        }
    }

    // RawUpdater keeps a profile's Room ID when its upstream display name still matches.
    suspend fun setAlias(profileId: Long, value: String) {
        val key = stringPreferencesKey("profile_name_$profileId")
        store.edit { prefs ->
            if (value.isBlank()) prefs.remove(key) else prefs[key] = value
        }
    }

    suspend fun removeAliases(profileIds: Set<Long>) {
        if (profileIds.isEmpty()) return
        store.edit { prefs ->
            profileIds.forEach { prefs.remove(stringPreferencesKey("profile_name_$it")) }
        }
    }

    suspend fun clearAliases() {
        store.edit { values ->
            values.asMap().keys.filter { it.name.startsWith("profile_name_") }.forEach { values.remove(it) }
        }
    }
}
