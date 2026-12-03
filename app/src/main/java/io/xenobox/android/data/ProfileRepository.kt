package io.xenobox.android.data

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.parseProxies

data class ProfileSummary(val id: Long, val name: String, val type: String, val selected: Boolean)

class ProfileRepository {
    fun list() = SagerDatabase.proxyDao.getAll().sortedWith(compareBy({ it.groupId }, { it.userOrder })).map {
        ProfileSummary(it.id, it.displayName(), it.displayType(), it.id == DataStore.selectedProxy)
    }

    fun select(id: Long) {
        if (SagerDatabase.proxyDao.getById(id) == null) return
        DataStore.selectedProxy = id
    }

    suspend fun import(input: String): Int {
        require(input.length <= 256_000)
        val beans = parseProxies(input.trim())
        if (beans.isEmpty()) return 0
        val group = DataStore.selectedGroupForImport()
        var selected = DataStore.selectedProxy
        for (bean in beans) {
            val profile = ProfileManager.createProfile(group, bean)
            if (selected == 0L) {
                select(profile.id)
                selected = profile.id
            }
        }
        return beans.size
    }
}
