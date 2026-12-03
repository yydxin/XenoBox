package io.xenobox.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.v2Preferences by preferencesDataStore("xenobox_v2")

class V2Preferences(context: Context) {
    private val store = context.applicationContext.v2Preferences
    private val manualColorKey = intPreferencesKey("manual_color")

    val manualColor = store.data.map { it[manualColorKey] }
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

    suspend fun clearAliases() {
        store.edit { values ->
            values.asMap().keys.filter { it.name.startsWith("profile_name_") }.forEach { values.remove(it) }
        }
    }
}
