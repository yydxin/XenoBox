package io.xenobox.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.internal.ChainBean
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun subscriptionDeletionRepairsReferencesAndRefreshesSelection() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = V2Preferences(app)
        val repository = ConfigurationRepository(preferences)
        val oldGroup = DataStore.selectedGroup
        val oldProfile = DataStore.selectedProxy
        val oldCurrent = DataStore.currentProfile
        repository.ensureUngrouped()
        val ungrouped = SagerDatabase.groupDao.allGroups().single { it.ungrouped }.id
        val removeEdit = SubscriptionEdit(link = "https://remove-subscription.invalid/config")
        val keepEdit = SubscriptionEdit(link = "https://keep-subscription.invalid/config")
        val removedGroup = repository.saveGroup(null, "Remove subscription", GroupEdit(false, -1, -1, removeEdit))
        var keptGroup: Long? = null
        var ruleId: Long? = null
        var emptyChainRuleId: Long? = null
        try {
            val removed = ProfileManager.createProfile(removedGroup, testBean("Remove node"))
            val keep = repository.saveGroup(null, "Keep subscription", GroupEdit(true, removed.id, removed.id, keepEdit))
            keptGroup = keep
            val kept = ProfileManager.createProfile(keep, testBean("Keep node"))
            val chain = ProfileManager.createProfile(keep, ChainBean().apply {
                name = "Dependent chain"
                proxies = listOf(removed.id, kept.id, removed.id)
            })
            val emptiedChain = ProfileManager.createProfile(keep, ChainBean().apply {
                name = "Chain needing a new node"
                proxies = listOf(removed.id)
            })
            val rule = ProfileManager.createRule(RuleEntity(name = "Dependent rule", enabled = true, outbound = removed.id))
            ruleId = rule.id
            emptyChainRuleId = ProfileManager.createRule(
                RuleEntity(name = "Use chain", domains = "test.invalid", enabled = true, outbound = emptiedChain.id)
            ).id
            repository.renameProfile(removed.id, "Removed alias")
            repository.renameProfile(kept.id, "Kept alias")
            repository.selectGroup(removedGroup)
            repository.selectProfile(removed.id)
            DataStore.currentProfile = removed.id

            val preview = repository.previewSubscriptionDeletion(removedGroup)
            assertEquals("Remove subscription", preview.name)
            assertEquals(1, preview.profileCount)
            assertEquals(listOf(1, 2, 1), listOf(preview.linkedGroups, preview.linkedChains, preview.linkedRules))
            assertNull(repository.deleteSubscription(preview))

            val observed = withTimeout(5_000) {
                repository.observe().first { groups -> groups.none { it.id == removedGroup } && groups.any { it.id == keep } }
            }
            assertEquals(ungrouped, observed.first().id)
            assertEquals(ungrouped, repository.initialGroup())
            assertEquals(0L, repository.selectedProfile())
            assertEquals(0L, DataStore.currentProfile)
            assertEquals(0L, SagerDatabase.proxyDao.countByGroup(removedGroup))
            val remaining = observed.single { it.id == keep }
            assertEquals(setOf(kept.id, chain.id, emptiedChain.id), remaining.nodes.map { it.id }.toSet())
            assertEquals(-1L, remaining.frontProxy)
            assertEquals(-1L, remaining.landingProxy)
            assertEquals(listOf(kept.id), SagerDatabase.proxyDao.getById(chain.id)?.chainBean?.proxies)
            val emptyProfile = checkNotNull(SagerDatabase.proxyDao.getById(emptiedChain.id))
            assertTrue(emptyProfile.chainBean?.proxies.orEmpty().isEmpty())
            assertFalse(emptiedChain.id in buildConfig(kept).profileTagMap)
            assertEquals(app.getString(R.string.empty_proxy_chain),
                runCatching { buildConfig(emptyProfile) }.exceptionOrNull()?.message)
            val remainingRule = checkNotNull(SagerDatabase.rulesDao.getById(rule.id))
            assertFalse(remainingRule.enabled)
            assertEquals(0L, remainingRule.outbound)
            val aliases = preferences.aliases.first()
            assertNull(aliases[removed.id])
            assertEquals("Kept alias", aliases[kept.id])
            assertTrue(runCatching { ProfileManager.createProfile(removedGroup, testBean("Stale insert")) }.isFailure)
        } finally {
            ruleId?.let { ProfileManager.deleteRule(it) }
            emptyChainRuleId?.let { ProfileManager.deleteRule(it) }
            keptGroup?.let { repository.deleteGroup(it) }
            if (SagerDatabase.groupDao.getById(removedGroup) != null) repository.deleteGroup(removedGroup)
            DataStore.selectedGroup = oldGroup
            DataStore.selectedProxy = oldProfile
            DataStore.currentProfile = oldCurrent
        }
    }

    @Test fun clearKeepsSubscriptionAndUpdatedImpactRequiresAnotherConfirmation() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = ConfigurationRepository(V2Preferences(app))
        repository.ensureUngrouped()
        val ungrouped = SagerDatabase.groupDao.allGroups().single { it.ungrouped }.id
        assertTrue(runCatching { repository.previewSubscriptionDeletion(ungrouped) }.isFailure)
        assertTrue(runCatching { repository.deleteGroup(ungrouped) }.isFailure)

        val edit = SubscriptionEdit(link = "https://clear-subscription.invalid/config")
        val id = repository.saveGroup(null, "Clear subscription", GroupEdit(false, -1, -1, edit))
        try {
            ProfileManager.createProfile(id, testBean("Before clear"))
            assertEquals(1, repository.erase(id, Removal.Clear))
            assertNotNull(SagerDatabase.groupDao.getById(id)?.subscription)
            val oldConfirmation = repository.previewSubscriptionDeletion(id)
            assertEquals(0, oldConfirmation.profileCount)

            ProfileManager.createProfile(id, testBean("Arrived after confirmation"))
            val updated = checkNotNull(repository.deleteSubscription(oldConfirmation))
            assertEquals(1, updated.profileCount)
            assertEquals(1L, SagerDatabase.proxyDao.countByGroup(id))
            assertNotNull(SagerDatabase.groupDao.getById(id)?.subscription)

            assertNull(repository.deleteSubscription(updated))
            assertNull(SagerDatabase.groupDao.getById(id))
            assertEquals(0L, SagerDatabase.proxyDao.countByGroup(id))
        } finally {
            if (SagerDatabase.groupDao.getById(id) != null) repository.deleteGroup(id)
        }
    }
}
