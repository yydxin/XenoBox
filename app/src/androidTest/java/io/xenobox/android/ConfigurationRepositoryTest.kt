package io.xenobox.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.xenobox.android.data.ConfigurationRepository
import io.xenobox.android.data.GroupEdit
import io.xenobox.android.data.Removal
import io.xenobox.android.data.SubscriptionEdit
import io.xenobox.android.data.V2Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConfigurationRepositoryTest {
    @Test fun roomAndDataStorePreserveGroupAndNodeEdits() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = ConfigurationRepository(V2Preferences(app))
        val oldGroup = DataStore.selectedGroup
        val oldProfile = DataStore.selectedProxy
        val id = repository.saveGroup(null, "V2 temporary test group",
            GroupEdit(false, -1, -1, SubscriptionEdit()))
        try {
            repository.selectGroup(id)
            val bean = SOCKSBean().apply {
                initializeDefaultValues()
                serverAddress = "config-test.invalid"
                name = "Original test name"
            }
            assertEquals(id, repository.addProfiles(listOf(bean)))
            val profile = SagerDatabase.proxyDao.getByGroup(id).single()
            repository.selectProfile(profile.id)
            repository.renameGroup(id, "Renamed test group")
            repository.renameProfile(profile.id, "Local test alias")

            val current = withTimeout(5_000) {
                repository.observe().first { groups ->
                    groups.any { group -> group.id == id && group.name == "Renamed test group" &&
                        group.nodes.singleOrNull()?.name == "Local test alias" }
                }.single { it.id == id }
            }
            assertEquals(profile.id, current.nodes.single().id)
            assertEquals(profile.id, repository.selectedProfile())
            assertEquals("Original test name", SagerDatabase.proxyDao.getByGroup(id).single().displayName())
            assertEquals(1, repository.removalCount(id, Removal.Clear))
            assertEquals(1, repository.erase(id, Removal.Clear))
            assertFalse(SagerDatabase.proxyDao.getByGroup(id).isNotEmpty())
        } finally {
            repository.deleteGroup(id)
            DataStore.selectedGroup = oldGroup
            DataStore.selectedProxy = oldProfile
        }
    }
}
