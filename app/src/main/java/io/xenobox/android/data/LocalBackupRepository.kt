package io.xenobox.android.data

import android.os.Parcel
import android.os.Parcelable
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ParcelizeBridge
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import moe.matsuri.nb4a.utils.Util
import org.json.JSONArray
import org.json.JSONObject

data class BackupSelection(
    val configurations: Boolean = true,
    val rules: Boolean = true,
    val settings: Boolean = true,
    val visuals: Boolean = false,
) {
    val any get() = configurations || rules || settings || visuals
}

object LocalBackupRepository {
    const val MaxFile = 16 * 1024 * 1024

    fun export(selection: BackupSelection): String = exportDocument(selection).toString(2)

    fun exportDocument(selection: BackupSelection): JSONObject {
        require(selection.any)
        val output = JSONObject().put("version", 1).put("createdAt", System.currentTimeMillis())
        SagerDatabase.instance.runInTransaction {
            if (selection.configurations) {
                output.put("profiles", encode(SagerDatabase.proxyDao.getAll()))
                output.put("groups", encode(SagerDatabase.groupDao.allGroups()))
            }
            if (selection.rules) output.put("rules", encode(SagerDatabase.rulesDao.allRules()))
        }
        if (selection.settings) output.put("settings", encode(PublicDatabase.kvPairDao.all()))
        return output
    }

    fun sections(backup: JSONObject): BackupSelection {
        require(backup.optInt("version") == 1)
        return BackupSelection(backup.optJSONArray("profiles") != null && backup.optJSONArray("groups") != null,
            backup.optJSONArray("rules") != null, backup.optJSONArray("settings") != null,
            backup.optJSONObject("xenoVisuals") != null).also { require(it.any) }
    }

    fun restore(backup: JSONObject, selection: BackupSelection) {
        val available = sections(backup)
        val profiles = if (selection.configurations && available.configurations) decode(
            backup.getJSONArray("profiles"), ProxyEntity.CREATOR::createFromParcel) else null
        val groups = if (profiles != null) decode(backup.getJSONArray("groups"), ProxyGroup.CREATOR::createFromParcel) else null
        val rules = if (selection.rules && available.rules) decode(backup.getJSONArray("rules"), ParcelizeBridge::createRule) else null
        val settings = if (selection.settings && available.settings) decode(
            backup.getJSONArray("settings"), KeyValuePair.CREATOR::createFromParcel) else null
        if (profiles != null && groups != null) {
            val groupIds = groups.mapTo(HashSet()) { it.id }
            require(groupIds.size == groups.size && groups.count { it.ungrouped } <= 1)
            require(groupIds.all { it > 0 })
            require(profiles.all { it.id > 0 && it.groupId in groupIds })
            require(profiles.mapTo(HashSet()) { it.id }.size == profiles.size)
            profiles.forEach { it.requireBean() }
        }
        if (rules != null) require(rules.mapTo(HashSet()) { it.id }.size == rules.size)
        if (settings != null) require(settings.mapTo(HashSet()) { it.key }.size == settings.size)
        val previousSettings = settings?.let { PublicDatabase.kvPairDao.all() }
        var publicCommitted = false
        try {
            SagerDatabase.instance.runInTransaction {
                if (profiles != null && groups != null) {
                    SagerDatabase.proxyDao.reset()
                    SagerDatabase.groupDao.reset()
                    SagerDatabase.groupDao.insert(groups)
                    SagerDatabase.proxyDao.insert(profiles)
                }
                if (rules != null) {
                    SagerDatabase.rulesDao.reset()
                    SagerDatabase.rulesDao.insert(rules)
                }
                if (settings != null) {
                    replaceSettings(settings)
                    publicCommitted = true
                }
            }
        } catch (error: Exception) {
            if (publicCommitted && previousSettings != null) {
                try {
                    replaceSettings(previousSettings)
                } catch (rollback: Exception) {
                    error.addSuppressed(rollback)
                }
            }
            throw error
        }
        if (profiles != null || settings != null) {
            if (SagerDatabase.proxyDao.getById(DataStore.selectedProxy) == null) DataStore.selectedProxy = 0L
            DataStore.initGlobal()
        }
    }

    private fun replaceSettings(settings: List<KeyValuePair>) {
        PublicDatabase.instance.runInTransaction {
            PublicDatabase.kvPairDao.reset()
            PublicDatabase.kvPairDao.insert(settings)
        }
    }

    private fun encode(items: List<Parcelable>) = JSONArray().apply {
        items.forEach { item ->
            val parcel = Parcel.obtain()
            try {
                item.writeToParcel(parcel, 0)
                put(Util.b64EncodeUrlSafe(parcel.marshall()))
            } finally {
                parcel.recycle()
            }
        }
    }

    private fun <T> decode(items: JSONArray, create: (Parcel) -> T): List<T> = List(items.length()) { index ->
        val bytes = Util.b64Decode(items.getString(index))
        val parcel = Parcel.obtain()
        try {
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            create(parcel)
        } finally {
            parcel.recycle()
        }
    }
}
