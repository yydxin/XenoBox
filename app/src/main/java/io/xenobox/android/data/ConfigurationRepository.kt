package io.xenobox.android.data

import android.net.Uri
import android.os.SystemClock
import androidx.room.withTransaction
import io.nekohasekai.sagernet.GroupOrder
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.ServiceDiagnostics
import io.nekohasekai.sagernet.bg.proto.UrlTest
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.fmt.KryoConverters
import io.nekohasekai.sagernet.fmt.toUniversalLink
import io.nekohasekai.sagernet.fmt.buildConfig
import libcore.Libcore
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.group.RawUpdater
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.SubscriptionFoundException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.matsuri.nb4a.Protocols
import moe.matsuri.nb4a.utils.Util

data class ConfigurationNode(
    val id: Long,
    val groupId: Long,
    val name: String,
    val type: String,
    val status: Int,
    val delay: Int?,
)

data class ConfigurationGroup(
    val id: Long,
    val name: String,
    val order: Int,
    val quota: SubscriptionQuota?,
    val nodes: List<ConfigurationNode>,
    val defaultGroup: Boolean,
    val selector: Boolean,
    val frontProxy: Long,
    val landingProxy: Long,
    val subscriptionInfoIds: Set<Long> = emptySet(),
)

sealed interface ConfigImport {
    data class Profiles(val beans: List<AbstractBean>) : ConfigImport
    data class Subscription(val group: ProxyGroup) : ConfigImport
}

internal data class ConfigurationCheck(val status: String, val message: String)

enum class Removal { Clear, Duplicate, Failed }

data class SubscriptionDeletion(
    val id: Long,
    val name: String,
    val profileCount: Int,
    val linkedGroups: Int,
    val linkedChains: Int,
    val linkedRules: Int,
)

class ConfigurationRepository(private val preferences: V2Preferences) {
    private companion object {
        // Selection preferences live separately from the Room profile database.
        val selectionLock = Any()
    }

    private val groups get() = SagerDatabase.groupDao
    private val profiles get() = SagerDatabase.proxyDao
    private val database get() = SagerDatabase.instance

    fun observe() = combine(groups.observeAll(), profiles.observeAll(), preferences.aliases) { allGroups, allProfiles, aliases ->
        val profilesByGroup = allProfiles.groupBy { it.groupId }
        val activeProfile = DataStore.selectedProxy
        // The ungrouped group is the fixed first tab, regardless of the
        // userOrder values stored by older versions or restored backups.
        // Remaining groups keep their stored order with id as a stable tiebreak.
        val orderedGroups = allGroups.sortedWith(
            compareBy<ProxyGroup> { !it.ungrouped }.thenBy { it.userOrder }.thenBy { it.id }
        )
        orderedGroups.map { group ->
            val nodes = profilesByGroup[group.id].orEmpty().mapNotNull { entity ->
                runCatching {
                    ConfigurationNode(entity.id, group.id, aliases[entity.id] ?: entity.displayName(),
                        entity.displayType(), entity.status, entity.ping.takeIf { entity.status == 1 })
                }.getOrNull()
            }
            val sorted = when (group.order) {
                GroupOrder.BY_NAME -> nodes.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                GroupOrder.BY_DELAY -> nodes.sortedBy { it.delay ?: Int.MAX_VALUE }
                else -> nodes
            }
            val information = if (group.subscription == null) emptyList() else profilesByGroup[group.id].orEmpty()
                .mapNotNull { node ->
                    val name = runCatching { node.displayName() }.getOrNull() ?: return@mapNotNull null
                    if (node.id != activeProfile && SubscriptionQuota.isInformationName(name)) node.id to name
                    else null
                }
            val quota = group.subscription?.let {
                SubscriptionQuota.withInformation(SubscriptionQuota.fromHeader(it.subscriptionUserinfo), information.map { item -> item.second })
            }
            ConfigurationGroup(group.id, group.displayName(), group.order, quota, sorted, group.ungrouped,
                group.isSelector, group.frontProxy, group.landingProxy, information.mapTo(HashSet()) { it.first })
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Guarantees exactly one ungrouped group exists. If legacy data or a
     * restored backup contains duplicates, profiles of the extra groups are
     * moved into the oldest ungrouped group (never deleted) and the empty
     * duplicate group rows are removed, all in one transaction.
     */
    fun ensureUngrouped() {
        database.runInTransaction {
            val all = groups.allGroups()
            val ungrouped = all.filter { it.ungrouped }.sortedBy { it.id }
            if (ungrouped.isEmpty()) {
                groups.createGroup(ProxyGroup(ungrouped = true))
                return@runInTransaction
            }
            val primary = ungrouped.first()
            for (extra in ungrouped.drop(1)) {
                for (profile in profiles.getByGroup(extra.id)) {
                    profile.groupId = primary.id
                    profiles.updateProxy(profile)
                }
                groups.deleteGroup(extra)
            }
        }
    }

    fun initialGroup() = synchronized(selectionLock) { DataStore.currentGroup().id }

    fun selectedProfile() = synchronized(selectionLock) {
        val id = DataStore.selectedProxy
        if (id != 0L && !profiles.exists(id)) {
            DataStore.selectedProxy = 0L
            0L
        } else id
    }

    fun selectGroup(id: Long) = synchronized(selectionLock) {
        requireNotNull(groups.getById(id))
        DataStore.selectedGroup = id
    }

    fun selectProfile(id: Long) = synchronized(selectionLock) {
        requireNotNull(profiles.getById(id))
        DataStore.selectedProxy = id
    }

    suspend fun parse(text: String, filename: String = ""): ConfigImport {
        require(text.isNotBlank() && text.length <= 512_000)
        return try {
            if (text.startsWith("sn://subscription?") || text.startsWith("clash://install-config?")) {
                ConfigImport.Subscription(subscriptionLink(Uri.parse(text)))
            } else {
                ConfigImport.Profiles(RawUpdater.parseRaw(text, filename).orEmpty())
            }
        } catch (e: SubscriptionFoundException) {
            ConfigImport.Subscription(subscriptionLink(Uri.parse(e.link)))
        }
    }

    internal suspend fun checkConfigurationText(text: String): ConfigurationCheck {
        val imported = try {
            parse(text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return ConfigurationCheck("配置无效", "导入器无法识别此文本或订阅格式。")
        }
        return when (imported) {
            is ConfigImport.Subscription ->
                ConfigurationCheck("存在警告", "订阅链接格式有效。订阅内容需要在正常更新时检查。")
            is ConfigImport.Profiles -> {
                val beans = imported.beans
                if (beans.isEmpty()) return ConfigurationCheck("配置无效", "导入器未识别出可用节点。")
                val unique = beans.toSet().size
                if (beans.size > 100) {
                    return ConfigurationCheck("存在警告", "已解析 ${beans.size} 个节点，其中重复 ${beans.size - unique} 个。批量核心检查上限为 100 个。")
                }
                val results = beans.map { bean -> checkProfile(ProxyEntity().apply { putBean(bean) }) }
                val invalid = results.count { it.status == "配置无效" }
                val unverified = results.count { it.status == "无法判断" }
                val duplicates = beans.size - unique
                val status = when {
                    invalid > 0 -> "配置无效"
                    unverified > 0 || duplicates > 0 -> "存在警告"
                    else -> "检查通过"
                }
                ConfigurationCheck(status, "已解析 ${beans.size} 个节点 · 无效 $invalid · 无法判断 $unverified · 重复 $duplicates。")
            }
        }
    }

    internal fun checkSavedConfiguration(id: Long): ConfigurationCheck =
        profiles.getById(id)?.let(::checkProfile) ?: ConfigurationCheck("无法判断", "找不到当前配置。")

    private fun checkProfile(profile: ProxyEntity): ConfigurationCheck {
        return try {
            val generated = buildConfig(profile, forTest = true)
            Libcore.validateConfiguration(generated.config)
            if (generated.externalIndex.any { it.chain.isNotEmpty() }) {
                ConfigurationCheck("无法判断", "核心配置可解析。此节点依赖外部协议插件。")
            } else {
                ConfigurationCheck("检查通过", "当前核心可解析生成的配置。")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val details = ServiceDiagnostics.safeCoreDetails(failure.message.orEmpty()).ifBlank { failure.javaClass.simpleName }
            ConfigurationCheck("配置无效", details)
        } catch (_: LinkageError) {
            ConfigurationCheck("无法判断", "核心验证接口不可用。")
        }
    }

    private fun subscriptionLink(uri: Uri): ProxyGroup {
        val link = uri.getQueryParameter("url").orEmpty()
        val group = if (link.isNotBlank()) {
            ProxyGroup(type = GroupType.SUBSCRIPTION, name = uri.getQueryParameter("name"),
                subscription = SubscriptionBean().apply { this.link = link })
        } else {
            val encoded = requireNotNull(uri.encodedQuery)
            require(encoded.length <= 64_000)
            KryoConverters.deserialize(
                ProxyGroup().apply { export = true }, Util.zlibDecompress(Util.b64Decode(encoded))
            ).apply { export = false }
        }
        require(group.type == GroupType.SUBSCRIPTION && group.subscription?.link?.let(::validSubscription) == true)
        if (group.name.isNullOrBlank()) group.name = "Subscription #${System.currentTimeMillis()}"
        return group
    }

    private fun validSubscription(url: String): Boolean {
        val address = Uri.parse(url)
        return address.scheme in listOf("http", "https") && address.host?.isNotBlank() == true
    }

    suspend fun addProfiles(beans: List<AbstractBean>): Long {
        require(beans.isNotEmpty())
        val target = DataStore.selectedGroupForImport()
        // All profiles are written in a single transaction: if any bean fails
        // to save, nothing is imported and existing data is left untouched.
        // The UI observes the database, so it only refreshes after this
        // transaction has actually committed.
        val created = database.withTransaction {
            beans.map { bean -> ProfileManager.createProfile(target, bean) }
        }
        if (DataStore.selectedProxy == 0L) created.firstOrNull()?.let { selectProfile(it.id) }
        return target
    }

    fun subscription(id: Long): SubscriptionEdit? = groups.getById(id)?.subscription?.let {
        SubscriptionEdit(it.link.orEmpty(), it.autoUpdate == true, it.autoUpdateDelay ?: 1440,
            it.forceResolve == true, it.deduplication == true, it.updateWhenConnectedOnly == true, it.customUserAgent.orEmpty())
    }

    suspend fun saveGroup(id: Long?, name: String, edit: GroupEdit): Long {
        require(name.isNotBlank() && name.length <= 100)
        val group = id?.let { requireNotNull(groups.getById(it)) } ?: ProxyGroup()
        group.name = name
        group.isSelector = edit.selector
        group.frontProxy = edit.frontProxy
        group.landingProxy = edit.landingProxy
        val settings = edit.subscription
        val url = settings.link.trim()
        if (url.isNotBlank()) {
            require(!group.ungrouped)
            require(validSubscription(url) || group.subscription?.link == url && url.startsWith("content://"))
            require(settings.minutes >= 15)
            group.type = GroupType.SUBSCRIPTION
            val subscription = group.subscription ?: SubscriptionBean()
            if (subscription.link != url) subscription.subscriptionUserinfo = null
            subscription.link = url
            subscription.autoUpdate = settings.autoUpdate
            subscription.autoUpdateDelay = settings.minutes
            subscription.forceResolve = settings.forceResolve
            subscription.deduplication = settings.deduplicate
            subscription.updateWhenConnectedOnly = settings.onlyWhenConnected
            subscription.customUserAgent = settings.userAgent
            group.subscription = subscription
        } else {
            require(group.subscription == null)
        }
        if (id == null) GroupManager.createGroup(group) else GroupManager.updateGroup(group)
        return group.id
    }

    suspend fun importSubscription(group: ProxyGroup): Long {
        // Re-importing a subscription link that already exists selects the
        // existing subscription group instead of creating a duplicate; its
        // update flow stays on that group.
        val link = group.subscription?.link
        if (!link.isNullOrBlank()) {
            groups.allGroups().firstOrNull { it.subscription?.link == link }?.let { return it.id }
        }
        return GroupManager.createGroup(group).id
    }

    suspend fun renameGroup(id: Long, name: String) {
        require(name.isNotBlank())
        val group = requireNotNull(groups.getById(id))
        group.name = name
        GroupManager.updateGroup(group)
    }

    fun editor(id: Long): NodeEditor? {
        val bean = profiles.getById(id)?.requireBean() ?: return null
        val protocol = ManualProtocol.of(bean) ?: return null
        return NodeEditor(protocol, protocol.form(bean), (bean as? ChainBean)?.proxies.orEmpty())
    }

    suspend fun saveNode(id: Long, values: Map<String, String>, chain: List<Long>) {
        val entity = requireNotNull(profiles.getById(id))
        val bean = entity.requireBean()
        val protocol = requireNotNull(ManualProtocol.of(bean))
        if (bean is ChainBean) {
            val seen = hashSetOf(id)
            fun visit(child: Long) {
                require(seen.add(child))
                val linked = requireNotNull(profiles.getById(child)).requireBean()
                if (linked is ChainBean) linked.proxies.orEmpty().forEach(::visit)
                seen.remove(child)
            }
            chain.forEach(::visit)
        }
        entity.putBean(protocol.make(values, chain, bean))
        entity.ping = 0
        entity.status = 0
        entity.error = null
        ProfileManager.updateProfile(entity)
    }

    suspend fun toggleFavorite(id: Long) {
        requireNotNull(profiles.getById(id))
        preferences.toggleFavorite(id)
    }

    suspend fun renameProfile(id: Long, name: String) {
        require(name.length <= 120)
        requireNotNull(profiles.getById(id))
        preferences.setAlias(id, name)
    }

    suspend fun updateSubscription(id: Long, approveDirect: Boolean): Boolean {
        val group = requireNotNull(groups.getById(id))
        require(group.subscription != null)
        val confirmed = object : GroupManager.Interface {
            override suspend fun confirm(message: String) = approveDirect
            override suspend fun alert(message: String) = Unit
            override suspend fun onUpdateSuccess(group: ProxyGroup, changed: Int, added: List<String>,
                updated: Map<String, String>, deleted: List<String>, duplicate: List<String>, byUser: Boolean) = Unit
            override suspend fun onUpdateFailure(group: ProxyGroup, message: String) = Unit
        }
        return GroupUpdater.executeUpdate(group, true, confirmed)
    }

    fun shareSubscription(id: Long): String = requireNotNull(groups.getById(id)).also {
        require(it.subscription != null)
    }.toUniversalLink()

    fun exportNodes(id: Long): String = profiles.getByGroup(id)
        .filter { it.haveStandardLink() }
        .joinToString("\n") { it.toStdLink(compact = true) }

    suspend fun deleteGroup(id: Long) {
        removeGroup(id)
    }

    fun previewSubscriptionDeletion(id: Long): SubscriptionDeletion = database.runInTransaction(Callable {
        deletionImpact(id, subscriptionOnly = true).preview
    })

    /** Returns a fresh confirmation when a subscription changed while its dialog was open. */
    suspend fun deleteSubscription(confirmation: SubscriptionDeletion): SubscriptionDeletion? =
        removeGroup(confirmation.id, confirmation)

    private suspend fun removeGroup(id: Long, confirmation: SubscriptionDeletion? = null): SubscriptionDeletion? {
        val deleted = synchronized(selectionLock) {
            val impact = database.runInTransaction(Callable {
                val snapshot = deletionImpact(id, subscriptionOnly = confirmation != null)
                if (confirmation == null || snapshot.preview == confirmation) {
                    snapshot.linkedGroups.forEach { linked ->
                        if (linked.frontProxy in snapshot.profileIds) linked.frontProxy = -1L
                        if (linked.landingProxy in snapshot.profileIds) linked.landingProxy = -1L
                        groups.updateGroup(linked)
                    }
                    snapshot.linkedChains.forEach { linked ->
                        val bean = requireNotNull(linked.chainBean)
                        bean.proxies = bean.proxies.orEmpty().filterNot(snapshot.profileIds::contains)
                        linked.ping = 0
                        linked.status = 0
                        linked.error = null
                        profiles.updateProxy(linked)
                    }
                    SagerDatabase.rulesDao.updateRules(snapshot.linkedRules.map {
                        it.copy(enabled = false, outbound = 0L)
                    })
                    profiles.deleteByGroup(id)
                    check(groups.deleteById(id) == 1)
                }
                snapshot
            })
            if (confirmation != null && impact.preview != confirmation) return impact.preview
            if (DataStore.selectedProxy in impact.profileIds) DataStore.selectedProxy = 0L
            if (DataStore.currentProfile in impact.profileIds) DataStore.currentProfile = 0L
            if (DataStore.selectedGroup == id) DataStore.currentGroup()
            impact
        }
        withContext(NonCancellable) {
            try {
                preferences.removeProfilePreferences(deleted.profileIds)
            } catch (error: IOException) {
                Logs.w("Could not clear aliases for deleted group (${error.javaClass.simpleName})")
            }
            try {
                GroupManager.postRemoval(id)
            } catch (error: Exception) {
                Logs.w("Could not notify listeners or reschedule subscriptions (${error.javaClass.simpleName})")
            }
        }
        return null
    }

    private fun deletionImpact(id: Long, subscriptionOnly: Boolean): GroupDeletionImpact {
        val group = requireNotNull(groups.getById(id))
        require(!group.ungrouped)
        if (subscriptionOnly) require(group.type == GroupType.SUBSCRIPTION && group.subscription != null)
        val profileIds = profiles.getIdsByGroup(id).toSet()
        val linkedGroups = groups.allGroups().filter {
            it.id != id && (it.frontProxy in profileIds || it.landingProxy in profileIds)
        }
        val linkedChains = profiles.getChainsOutside(id).filter {
            it.chainBean?.proxies.orEmpty().any(profileIds::contains)
        }
        val linkedRules = SagerDatabase.rulesDao.allRules().filter { it.outbound in profileIds }
        return GroupDeletionImpact(
            SubscriptionDeletion(id, group.displayName(), profileIds.size, linkedGroups.size,
                linkedChains.size, linkedRules.size),
            profileIds, linkedGroups, linkedChains, linkedRules,
        )
    }

    suspend fun deleteProfile(id: Long) {
        val profile = requireNotNull(profiles.getById(id))
        ProfileManager.deleteProfile(profile.groupId, id)
        preferences.removeProfilePreferences(setOf(id))
    }

    suspend fun setOrder(id: Long, order: Int) {
        require(order in GroupOrder.ORIGIN..GroupOrder.BY_DELAY)
        val group = requireNotNull(groups.getById(id))
        GroupManager.updateGroup(group.copy(order = order))
    }

    fun clearTraffic(id: Long) = profiles.clearTraffic(id)
    fun clearTests(id: Long) = profiles.clearTests(id)

    fun removalCount(id: Long, removal: Removal): Int = removals(id, removal).size

    suspend fun erase(id: Long, removal: Removal): Int {
        val candidates = removals(id, removal)
        val ids = candidates.map { it.id }
        database.runInTransaction {
            if (ids.isNotEmpty()) for (candidate in ids) profiles.deleteById(candidate)
        }
        if (DataStore.selectedProxy in ids) DataStore.selectedProxy = 0L
        preferences.removeProfilePreferences(ids.toSet())
        GroupManager.postReload(id)
        return ids.size
    }

    private fun removals(id: Long, removal: Removal): List<ProxyEntity> {
        val list = profiles.getByGroup(id)
        return when (removal) {
            Removal.Clear -> list
            Removal.Failed -> list.filter { it.status != 0 && it.status != 1 }
            Removal.Duplicate -> {
                val found = HashSet<Protocols.Deduplication>()
                list.sortedBy { it.id != DataStore.selectedProxy }
                    .filter { !found.add(Protocols.Deduplication(it.requireBean(), it.displayType())) }
            }
        }
    }

    suspend fun testGroup(groupId: Long, url: Boolean, progress: (Int, Int) -> Unit) = coroutineScope {
        val list = profiles.getByGroup(groupId).filter { url || it.requireBean().canTCPing() }
        val next = AtomicInteger()
        val completed = AtomicInteger()
        progress(0, list.size)
        List(minOf(list.size, DataStore.connectionTestConcurrent.coerceIn(1, 12))) {
            async(Dispatchers.IO) {
                val tester = UrlTest()
                while (true) {
                    ensureActive()
                    val item = list.getOrNull(next.getAndIncrement()) ?: break
                    val result = try {
                        Triple(1, if (url) tester.doTest(item) else tcpDelay(item.requireBean()), null)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: SocketTimeoutException) {
                        Triple(2, 0, "连接超时")
                    } catch (_: Exception) {
                        Triple(3, 0, "连接失败")
                    }
                    ensureActive()
                    profiles.updateTest(item.id, result.first, result.second, result.third)
                    progress(completed.incrementAndGet(), list.size)
                }
            }
        }.awaitAll()
        list.size
    }

    private fun tcpDelay(bean: AbstractBean): Int {
        val network = SagerNet.underlyingNetwork
        val address = network?.getAllByName(bean.serverAddress)?.firstOrNull()
        val target = address?.let { InetSocketAddress(it, bean.serverPort) }
            ?: InetSocketAddress(bean.serverAddress, bean.serverPort)
        val start = SystemClock.elapsedRealtime()
        (network?.socketFactory?.createSocket() ?: Socket()).use { it.connect(target, 3_000) }
        return (SystemClock.elapsedRealtime() - start).toInt()
    }
}

private data class GroupDeletionImpact(
    val preview: SubscriptionDeletion,
    val profileIds: Set<Long>,
    val linkedGroups: List<ProxyGroup>,
    val linkedChains: List<ProxyEntity>,
    val linkedRules: List<RuleEntity>,
)

data class SubscriptionEdit(
    val link: String = "",
    val autoUpdate: Boolean = false,
    val minutes: Int = 1440,
    val forceResolve: Boolean = false,
    val deduplicate: Boolean = false,
    val onlyWhenConnected: Boolean = false,
    val userAgent: String = "",
)

data class GroupEdit(
    val selector: Boolean,
    val frontProxy: Long,
    val landingProxy: Long,
    val subscription: SubscriptionEdit,
)

data class NodeEditor(val protocol: ManualProtocol, val fields: List<ManualField>, val chain: List<Long>)
