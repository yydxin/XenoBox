package io.xenobox.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.v2Preferences by preferencesDataStore("xenobox_v2")

data class BlurSettings(val enabled: Boolean = true, val areas: Map<BlurTarget, BlurArea> = emptyMap()) {
    operator fun get(target: BlurTarget) = areas[target] ?: target.defaults
}

data class BlurArea(val enabled: Boolean, val strength: Float?, val opacity: Float)

enum class BlurTarget(val label: String, val defaults: BlurArea) {
    Wallpaper("全屏壁纸", BlurArea(true, null, 1f)),
    Title("顶部标题胶囊", BlurArea(true, 1f, .65f)),
    Actions("顶部操作胶囊", BlurArea(true, 1f, .65f)),
    Navigation("底部导航胶囊", BlurArea(true, 1f, .66f)),
    Card("普通卡片", BlurArea(false, .7f, .80f)),
    Settings("设置卡片", BlurArea(false, .8f, .82f)),
    Menu("应用内菜单与确认弹窗", BlurArea(true, .85f, .88f)),
    Other("其他区域 · 消息提示", BlurArea(false, .75f, .88f)),
}

class V2Preferences(context: Context) {
    private val store = context.applicationContext.v2Preferences
    private val manualColorKey = intPreferencesKey("manual_color")

    val manualColor = store.data.map { it[manualColorKey] }
    private val blurEnabledKey = booleanPreferencesKey("blur_enabled")
    private val legacyToolbarKey = booleanPreferencesKey("blur_toolbar")
    private val blurKeys = BlurTarget.entries.associateWith { booleanPreferencesKey("blur_${it.name.lowercase()}") }
    private val blurStrengths = BlurTarget.entries.associateWith { floatPreferencesKey("blur_strength_${it.name.lowercase()}") }
    private val blurOpacities = BlurTarget.entries.associateWith { floatPreferencesKey("blur_opacity_${it.name.lowercase()}") }
    private val hideNavigationLabelsKey = booleanPreferencesKey("hide_navigation_labels")
    val hideNavigationLabels = store.data.map { it[hideNavigationLabelsKey] ?: false }

    suspend fun setHideNavigationLabels(hidden: Boolean) {
        store.edit { it[hideNavigationLabelsKey] = hidden }
    }

    private val stunKey = stringPreferencesKey("stun_address")

    val blur = store.data.map { values ->
        val areas = BlurTarget.entries.associateWith { target ->
            val defaults = target.defaults
            val legacy = if (target == BlurTarget.Title || target == BlurTarget.Actions) values[legacyToolbarKey] else null
            BlurArea(
                values[blurKeys.getValue(target)] ?: legacy ?: defaults.enabled,
                values[blurStrengths.getValue(target)]?.coerceIn(0f, 1f) ?: defaults.strength,
                values[blurOpacities.getValue(target)]?.coerceIn(.55f, 1f) ?: defaults.opacity,
            )
        }
        BlurSettings(values[blurEnabledKey] ?: true, areas)
    }
    val stunAddress = store.data.map { it[stunKey].orEmpty() }

    suspend fun setBlurEnabled(enabled: Boolean) {
        store.edit { it[blurEnabledKey] = enabled }
    }

    suspend fun setBlur(target: BlurTarget, enabled: Boolean) {
        store.edit { it[blurKeys.getValue(target)] = enabled }
    }

    suspend fun setBlurStrength(target: BlurTarget, strength: Float) {
        store.edit { it[blurStrengths.getValue(target)] = strength.coerceIn(0f, 1f) }
    }

    suspend fun setBlurOpacity(target: BlurTarget, opacity: Float) {
        store.edit { it[blurOpacities.getValue(target)] = opacity.coerceIn(.55f, 1f) }
    }

    suspend fun resetBlur() {
        store.edit { values ->
            values.remove(blurEnabledKey)
            values.remove(legacyToolbarKey)
            blurKeys.values.forEach { values.remove(it) }
            blurStrengths.values.forEach { values.remove(it) }
            blurOpacities.values.forEach { values.remove(it) }
        }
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
