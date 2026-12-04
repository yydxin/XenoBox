package io.xenobox.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.xenobox.android.data.ConfigurationRepository
import io.xenobox.android.data.GroupEdit
import io.xenobox.android.data.SubscriptionEdit
import io.xenobox.android.data.V2Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConfigurationRepositoryTest {
    private fun testBean(name: String) = SOCKSBean().apply {
        initializeDefaultValues()
        serverAddress = "config-test.invalid"
        this.name = name
    }

    @Test fun roomAndDataStorePreserveGroupAndNodeEdits() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = ConfigurationRepository(V2Preferences(app))
        val oldGroup = DataStore.selectedGroup
        val oldProfile = DataStore.selectedProxy
        val id = repository.saveGroup(null, "V2 temporary test group",
            GroupEdit(false, -1, -1, SubscriptionEdit()))
        var importedProfile: Long? = null
        try {
            repository.selectGroup(id)
            repository.renameGroup(id, "Renamed test group")

            // Standalone imports always land in the fixed ungrouped group,
            // even while a named local group is selected.
            repository.ensureUngrouped()
            val ungroupedId = SagerDatabase.groupDao.allGroups().single { it.ungrouped }.id
            val target = repository.addProfiles(listOf(testBean("Original test name")))
            assertEquals(ungroupedId, target)
            val profile = SagerDatabase.proxyDao.getByGroup(ungroupedId)
                .single { it.displayName() == "Original test name" }
            importedProfile = profile.id
            repository.selectProfile(profile.id)
            repository.renameProfile(profile.id, "Local test alias")

            val current = withTimeout(5_000) {
                repository.observe().first { groups ->
                    groups.any { group -> group.id == ungroupedId &&
                        group.nodes.any { it.id == profile.id && it.name == "Local test alias" } }
                }
            }
            // The ungrouped group is always the first tab.
            assertEquals(ungroupedId, current.first().id)
            assertEquals(true, current.first().defaultGroup)
            val renamed = withTimeout(5_000) {
                repository.observe().first { groups ->
                    groups.any { it.id == id && it.name == "Renamed test group" }
                }
            }
            assertEquals("Renamed test group", renamed.single { it.id == id }.name)
            assertEquals(profile.id, repository.selectedProfile())
            assertEquals("Original test name", SagerDatabase.proxyDao.getById(profile.id)?.displayName())
        } finally {
            importedProfile?.let { repository.deleteProfile(it) }
            repository.deleteGroup(id)
            DataStore.selectedGroup = oldGroup
            DataStore.selectedProxy = oldProfile
        }
    }

    @Test fun duplicateUngroupedGroupsAreMergedWithoutLosingProfiles() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = ConfigurationRepository(V2Preferences(app))
        val oldGroup = DataStore.selectedGroup
        val oldProfile = DataStore.selectedProxy
        repository.ensureUngrouped()
        val primary = SagerDatabase.groupDao.allGroups().single { it.ungrouped }.id
        val extra = SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
        var movedProfile: Long? = null
        try {
            val profile = ProfileManager.createProfile(extra, testBean("Merge test node"))
            movedProfile = profile.id
            repository.ensureUngrouped()
            val ungrouped = SagerDatabase.groupDao.allGroups().filter { it.ungrouped }
            assertEquals(listOf(primary), ungrouped.map { it.id })
            assertEquals(primary, SagerDatabase.proxyDao.getById(profile.id)?.groupId)
            assertEquals(null, SagerDatabase.groupDao.getById(extra))
        } finally {
            movedProfile?.let { repository.deleteProfile(it) }
            SagerDatabase.groupDao.getById(extra)?.let { SagerDatabase.groupDao.deleteGroup(it) }
            DataStore.selectedGroup = oldGroup
            DataStore.selectedProxy = oldProfile
        }
    }
}
