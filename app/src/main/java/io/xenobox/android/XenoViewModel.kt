package io.xenobox.android

import android.app.Application
import android.graphics.BitmapFactory
import com.king.zxing.util.CodeUtils
import android.net.Uri
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.xenobox.android.data.ConfigImport
import io.xenobox.android.data.ConfigurationGroup
import io.xenobox.android.data.ConnectionErrorClassifier
import io.xenobox.android.data.ConfigurationRepository
import io.xenobox.android.data.ConnectionStatus
import io.xenobox.android.data.GroupEdit
import io.xenobox.android.data.Removal
import io.xenobox.android.data.SubscriptionDeletion
import io.xenobox.android.data.Preferences
import io.xenobox.android.data.V2Preferences
import io.xenobox.android.data.BlurTarget
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.xenobox.android.data.AppCategory
import io.xenobox.android.data.AppRouting
import io.xenobox.android.data.ApplicationRepository
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.DeviceNetwork
import io.xenobox.android.data.InvalidAppCategoryTitle
import io.xenobox.android.data.IpReport
import io.xenobox.android.data.IpRepository
import io.xenobox.android.data.ManagedApp
import io.xenobox.android.data.NetworkRepository
import io.xenobox.android.data.TrafficHistory
import io.xenobox.android.data.UsageSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive as scopeIsActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class XenoViewModel(application: Application) : AndroidViewModel(application) {
    private val components = XenoComponents.get(application)
    val network = components.network
    val appearance = components.appearance
    val v2Preferences = V2Preferences(application)
    private val configurations = ConfigurationRepository(v2Preferences)
    private val mutableGroups = MutableStateFlow(emptyList<ConfigurationGroup>())
    val groups = mutableGroups.asStateFlow()
    private val mutableGroup = MutableStateFlow(0L)
    val group = mutableGroup.asStateFlow()
    private val mutableSelected = MutableStateFlow(0L)
    val selected = mutableSelected.asStateFlow()
    private val mutableConfigBusy = MutableStateFlow<String?>(null)
    val configurationBusy = mutableConfigBusy.asStateFlow()
    private val mutableImport = MutableStateFlow<ConfigImport?>(null)
    val pendingImport = mutableImport.asStateFlow()
    private val mutableExport = MutableStateFlow<ConfigExport?>(null)
    val export = mutableExport.asStateFlow()
    private val mutableRemoval = MutableStateFlow<ConfigRemoval?>(null)
    val pendingRemoval = mutableRemoval.asStateFlow()
    private val mutableSubscriptionDeletion = MutableStateFlow<SubscriptionDeletion?>(null)
    val pendingSubscriptionDeletion = mutableSubscriptionDeletion.asStateFlow()
    private val mutableLatency = MutableStateFlow<Latency>(Latency.NotTested)
    val latency = mutableLatency.asStateFlow()
    private val mutableOpenConfigs = MutableStateFlow(false)
    val openConfigs = mutableOpenConfigs.asStateFlow()
    var fileExport: ConfigExport? = null
        private set

    fun requestConfiguration() { mutableOpenConfigs.value = true }
    fun dismissConfigurationRequest() { mutableOpenConfigs.value = false }
    fun stageFileExport(export: ConfigExport) { fileExport = export }
    fun takeFileExport(): ConfigExport? = fileExport.also { fileExport = null }

    private var latencyJob: Job? = null
    private var groupCollector: Job? = null
    private var operation: Job? = null

    private val history = TrafficHistory.get(application)
    private val apps = ApplicationRepository(application)
    private val ip = IpRepository()

    private val mutableUsage = MutableStateFlow<UsageSummary?>(null)
    val usage = mutableUsage.asStateFlow()
    private val mutableDevice = MutableStateFlow(DeviceNetwork(false, "正在检查"))
    val device = mutableDevice.asStateFlow()
    private val mutableApplications = MutableStateFlow<List<ManagedApp>?>(null)
    val applications = mutableApplications.asStateFlow()
    private val mutableAppCategories = MutableStateFlow(AppCategory.builtIn)
    val appCategories = mutableAppCategories.asStateFlow()
    private val mutableRouting = MutableStateFlow(AppRouting(false, false, emptySet()))
    val routing = mutableRouting.asStateFlow()
    private val mutableReport = MutableStateFlow<IpReport?>(null)
    val report = mutableReport.asStateFlow()
    private val mutableIpRunning = MutableStateFlow(false)
    val ipRunning = mutableIpRunning.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message = mutableMessage.asStateFlow()
    private val mutableWallpaperBusy = MutableStateFlow(false)
    val wallpaperBusy = mutableWallpaperBusy.asStateFlow()

    private val routingMutex = Mutex()
    private val applicationsMutex = Mutex()
    private var lookup: Job? = null
    private var poll: Job? = null

    fun start() {
        network.acquire(this)
        if (groupCollector?.isActive != true) {
            groupCollector = viewModelScope.launch {
                perform("无法加载配置分组。") {
                    io { configurations.ensureUngrouped() }
                    mutableGroup.value = io { configurations.initialGroup() }
                    mutableSelected.value = io { configurations.selectedProfile() }
                    configurations.observe().collectLatest { groups ->
                        mutableGroups.value = groups
                        if (groups.isNotEmpty() && groups.none { it.id == mutableGroup.value }) {
                            mutableGroup.value = groups.first().id
                        }
                        mutableSelected.value = io { configurations.selectedProfile() }
                    }
                }
            }
        }
        if (poll?.isActive == true) return
        poll = viewModelScope.launch {
            while (scopeIsActive) {
                mutableDevice.value = network.deviceNetwork()
                perform("无法读取流量历史。") { mutableUsage.value = io { history.read() } }
                delay(5_000)
            }
        }
    }

    fun stop() {
        network.release(this)
        poll?.cancel()
        poll = null
        lookup?.cancel()
        latencyJob?.cancel()
        if (mutableLatency.value == Latency.Running) mutableLatency.value = Latency.NotTested
    }

    fun selectProfile(id: Long) = viewModelScope.launch {
        val inUse = network.status.value.state
        if (inUse.started && !inUse.connected || id == mutableSelected.value) return@launch
        perform("无法切换配置。") {
            io { configurations.selectProfile(id) }
            mutableSelected.value = id
            mutableLatency.value = Latency.NotTested
            if (inUse.connected) SagerNet.reloadService()
        }
    }

    private var selectGroupJob: Job? = null

    fun selectGroup(id: Long) {
        // Switch the visible group immediately from the already-observed
        // group list, so the page never shows the previous group's data for
        // the new selection; persistence to DataStore follows asynchronously.
        // Cancelling the previous job keeps rapid taps from completing out of
        // order and snapping the selection back to an earlier group.
        if (mutableGroups.value.isNotEmpty() && mutableGroups.value.none { it.id == id }) return
        mutableGroup.value = id
        selectGroupJob?.cancel()
        selectGroupJob = viewModelScope.launch {
            perform("无法切换分组。") { io { configurations.selectGroup(id) } }
        }
    }

    fun testConnection() {
        if (latencyJob?.isActive == true) return
        if (!network.status.value.state.connected) {
            mutableLatency.value = Latency.Failed("请先连接")
            return
        }
        latencyJob = viewModelScope.launch {
            mutableLatency.value = Latency.Running
            try {
                val millis = withTimeoutOrNull(5_000) { network.testConnection() }
                mutableLatency.value = if (millis == null) Latency.Failed("测试超时")
                else Latency.Measured(millis)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableLatency.value = Latency.Failed(ConnectionErrorClassifier.classify(e).title)
            }
        }
    }

    private fun configurationTask(label: String, block: suspend () -> Unit) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            mutableConfigBusy.value = label
            try {
                perform("操作失败，请检查当前配置。") { io(block) }
            } finally {
                mutableConfigBusy.value = null
            }
        }
    }

    fun cancelConfigurationTask() = operation?.cancel()

    fun parseConfiguration(input: String, filename: String = "") = configurationTask("读取配置") {
        val parsed = configurations.parse(input.trim(), filename)
        if (parsed is ConfigImport.Profiles && parsed.beans.isEmpty()) {
            notify("未找到受支持的配置。")
        } else mutableImport.value = parsed
    }

    fun parseConfigurationFile(uri: Uri) = configurationTask("读取文件") {
        val resolver = getApplication<Application>().contentResolver
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        val imageOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        requireNotNull(resolver.openInputStream(uri)).use { BitmapFactory.decodeStream(it, null, imageOptions) }
        val image = imageOptions.outWidth > 0 && imageOptions.outHeight > 0
        val smallText = if (image) {
            imageOptions.inJustDecodeBounds = false
            imageOptions.inSampleSize = 1
            while (maxOf(imageOptions.outWidth, imageOptions.outHeight) / imageOptions.inSampleSize > 1600) {
                imageOptions.inSampleSize *= 2
            }
            val bitmap = requireNotNull(resolver.openInputStream(uri)).use {
                BitmapFactory.decodeStream(it, null, imageOptions)
            } ?: error("Invalid QR image")
            try {
                CodeUtils.parseCodeResult(bitmap)?.text ?: error("No QR code")
            } finally {
                bitmap.recycle()
            }
        } else requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { input ->
            val buffer = CharArray(4096)
            buildString {
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    require(length + read <= 512_000)
                    append(buffer, 0, read)
                }
            }
        }
        val parsed = configurations.parse(smallText.trim(), name)
        if (parsed is ConfigImport.Profiles && parsed.beans.isEmpty()) notify("文件中没有支持的配置。")
        else mutableImport.value = parsed
    }

    fun saveImport() {
        val item = mutableImport.value ?: return
        configurationTask("保存配置") {
            try {
                val target = when (item) {
                    is ConfigImport.Profiles -> configurations.addProfiles(item.beans)
                    is ConfigImport.Subscription -> configurations.importSubscription(item.group)
                }
                configurations.selectGroup(target)
                mutableGroup.value = target
                mutableSelected.value = configurations.selectedProfile()
                mutableImport.value = null
                notify("导入完成。")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The write is transactional, so a failure leaves existing
                // data untouched; report the actual reason (with any link
                // redacted) instead of a generic failure.
                mutableImport.value = null
                notify("导入失败：${safeErrorReason(error)}")
            }
        }
    }

    private fun safeErrorReason(error: Exception): String {
        val message = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        return message.replace(Regex("https?://\\S+"), "[链接]").take(120)
    }

    fun dismissImport() { mutableImport.value = null }

    fun saveGroup(id: Long?, name: String, edit: GroupEdit) =
        configurationTask("保存分组") {
            val saved = configurations.saveGroup(id, name.trim(), edit)
            configurations.selectGroup(saved)
            mutableGroup.value = saved
            notify("分组已保存。")
        }

    suspend fun getSubscription(id: Long) = io { configurations.subscription(id) }

    fun saveManual(protocol: io.xenobox.android.data.ManualProtocol, values: Map<String, String>, chains: List<Long>) {
        configurationTask("保存配置") {
            val target = configurations.addProfiles(listOf(protocol.make(values, chains)))
            configurations.selectGroup(target)
            mutableGroup.value = target
            mutableSelected.value = configurations.selectedProfile()
            notify("配置已保存。")
        }
    }


    fun renameGroup(id: Long, name: String) = configurationTask("更新分组") {
        configurations.renameGroup(id, name.trim())
    }

    suspend fun nodeEditor(id: Long) = io { configurations.editor(id) }

    fun saveExistingNode(id: Long, fields: Map<String, String>, chain: List<Long>) = configurationTask("保存节点参数") {
        check(!network.status.value.state.started || configurations.selectedProfile() != id)
        configurations.saveNode(id, fields, chain)
        notify("节点参数已保存。")
    }

    internal suspend fun checkConfigurationText(text: String) = configurations.checkConfigurationText(text)
    internal fun checkSavedConfiguration(id: Long) = configurations.checkSavedConfiguration(id)

    fun toggleFavorite(id: Long) = configurationTask("更新收藏") {
        configurations.toggleFavorite(id)
    }

    fun renameNode(id: Long, name: String) = configurationTask("更新名称") {
        configurations.renameProfile(id, name.trim())
    }

    fun deleteNode(id: Long) = configurationTask("删除配置") {
        check(!network.status.value.state.started || id != configurations.selectedProfile())
        configurations.deleteProfile(id)
    }

    fun deleteGroup(id: Long) = configurationTask("删除分组") {
        check(!network.status.value.state.started)
        configurations.deleteGroup(id)
    }

    fun prepareSubscriptionDeletion(id: Long) = configurationTask("核对订阅配置") {
        mutableSubscriptionDeletion.value = configurations.previewSubscriptionDeletion(id)
    }

    fun dismissSubscriptionDeletion() { mutableSubscriptionDeletion.value = null }

    fun applySubscriptionDeletion() {
        val confirmation = mutableSubscriptionDeletion.value ?: return
        configurationTask("删除订阅") {
            if (network.status.value.blocksSubscriptionDeletion || DataStore.serviceState.isConnectionActive) {
                notify("请断开当前连接后再删除订阅。")
                return@configurationTask
            }
            val selectedBefore = mutableSelected.value
            val refreshed = configurations.deleteSubscription(confirmation)
            mutableSubscriptionDeletion.value = refreshed
            if (refreshed != null) {
                notify("订阅内容已更新，请重新确认删除。")
                return@configurationTask
            }
            if (mutableGroup.value == confirmation.id) mutableGroup.value = configurations.initialGroup()
            val selectedAfter = configurations.selectedProfile()
            mutableSelected.value = selectedAfter
            if (selectedAfter != selectedBefore) mutableLatency.value = Latency.NotTested
            notify("已删除订阅及 ${confirmation.profileCount} 项配置。")
        }
    }

    fun refreshSubscription(id: Long, allowDirect: Boolean) = configurationTask("更新订阅") {
        notify(if (configurations.updateSubscription(id, allowDirect)) "订阅已更新。" else "订阅未更新。")
    }

    fun orderGroup(id: Long, order: Int) = configurationTask("调整排序") { configurations.setOrder(id, order) }
    fun clearGroupTests(id: Long) = configurationTask("清理测试结果") { configurations.clearTests(id) }
    fun clearGroupTraffic(id: Long) = configurationTask("清理分组流量") {
        check(!network.status.value.state.started)
        configurations.clearTraffic(id)
    }

    fun prepareRemoval(id: Long, removal: Removal) = configurationTask("检查配置") {
        val count = configurations.removalCount(id, removal)
        if (count == 0) notify("当前分组没有符合条件的配置。")
        else mutableRemoval.value = ConfigRemoval(id, removal, count)
    }

    fun applyRemoval() {
        val item = mutableRemoval.value ?: return
        mutableRemoval.value = null
        configurationTask("清理配置") {
            check(!network.status.value.state.started)
            notify("已移除 ${configurations.erase(item.id, item.mode)} 项配置。")
        }
    }

    fun dismissRemoval() { mutableRemoval.value = null }

    fun testGroup(id: Long, url: Boolean) = configurationTask(if (url) "URL Test" else "TCPing") {
        val label = if (url) "URL Test" else "TCPing"
        val count = configurations.testGroup(id, url) { done, total ->
            mutableConfigBusy.value = "$label · $done / $total"
        }
        notify(if (count > 0) "测试完成，共 $count 项。" else "没有可测试的配置。")
    }

    fun prepareExport(id: Long, subscription: Boolean, format: ExportFormat) = configurationTask("准备导出") {
        val text = if (subscription) configurations.shareSubscription(id) else configurations.exportNodes(id)
        if (text.isBlank()) notify("没有可导出的标准链接。")
        else mutableExport.value = ConfigExport(format, text)
    }

    fun dismissExport() { mutableExport.value = null }

    fun saveExportFile(uri: Uri, export: ConfigExport) = configurationTask("保存导出文件") {
        val resolver = getApplication<Application>().contentResolver
        requireNotNull(resolver.openOutputStream(uri)).bufferedWriter().use { it.write(export.contents) }
        notify("文件已导出。")
    }

    suspend fun reloadAfterRestore() {
        mutableGroup.value = io { configurations.initialGroup() }
        mutableSelected.value = io { configurations.selectedProfile() }
        network.refresh()
    }

    fun setBlurEnabled(enabled: Boolean) = viewModelScope.launch {
        perform("无法保存模糊设置。") { v2Preferences.setBlurEnabled(enabled) }
    }

    fun setBlurStrength(target: BlurTarget, strength: Float) = viewModelScope.launch {
        perform("无法保存模糊设置。") { v2Preferences.setBlurStrength(target, strength) }
    }

    fun setBlurOpacity(target: BlurTarget, opacity: Float) = viewModelScope.launch {
        perform("无法保存模糊设置。") { v2Preferences.setBlurOpacity(target, opacity) }
    }

    fun resetBlur() = viewModelScope.launch {
        perform("无法恢复模糊设置。") {
            v2Preferences.resetBlur()
            appearance.update { it.copy(blur = Preferences().blur, brightness = Preferences().brightness) }
        }
    }

    fun setBlur(target: BlurTarget, enabled: Boolean) = viewModelScope.launch {
        perform("无法保存模糊设置。") { v2Preferences.setBlur(target, enabled) }
    }

    fun setHideNavigationLabels(hidden: Boolean) = viewModelScope.launch {
        perform("无法保存导航栏设置。") { v2Preferences.setHideNavigationLabels(hidden) }
    }

    fun setManualColor(color: Int?) = viewModelScope.launch { v2Preferences.setManualColor(color) }

    fun loadApplications() = viewModelScope.launch {
        perform("无法读取应用路由设置。") {
            routingMutex.withLock { mutableRouting.value = io { apps.getRouting() } }
        }
        perform("无法读取应用信息。") {
            applicationsMutex.withLock {
                val (classification, entries) = io {
                    val classification = apps.classification()
                    classification to apps.list(classification)
                }
                mutableAppCategories.value = classification.categories
                mutableApplications.value = entries
            }
        }
    }

    fun categorize(packageName: String, category: AppCategory?) = categorize(setOf(packageName), category)

    fun categorize(packageNames: Set<String>, category: AppCategory?) = saveAppClassification {
        apps.categorize(packageNames, category)
    }

    fun createAppCategory(title: String) = saveAppClassification {
        apps.createCategory(title)
    }

    private fun saveAppClassification(save: () -> Unit) = viewModelScope.launch {
        perform("无法保存应用分类。") {
            applicationsMutex.withLock {
                val classification = try {
                    io {
                        save()
                        apps.classification()
                    }
                } catch (_: InvalidAppCategoryTitle) {
                    notify("请输入 1–32 个字符且未使用的分类名称。")
                    return@withLock
                }
                mutableAppCategories.value = classification.categories
                mutableApplications.update { entries ->
                    entries?.map { app ->
                        val category = classification.categoryFor(app.packageName)
                        if (category == app.category) app else app.copy(category = category)
                    }
                }
            }
        }
    }

    fun changeRouting(change: (AppRouting) -> AppRouting) {
        val next = change(mutableRouting.value)
        mutableRouting.value = next
        viewModelScope.launch {
            routingMutex.withLock {
                perform("无法保存应用路由设置。") { io { apps.setRouting(next) } }
            }
        }
    }

    fun clearHistory() = viewModelScope.launch {
        perform("无法清除流量历史。") {
            mutableUsage.value = io {
                history.clear()
                history.read()
            }
            notify("已清除 XenoBox 流量历史。")
        }
    }

    fun chooseWallpaper(uri: Uri) {
        if (mutableWallpaperBusy.value) return
        mutableWallpaperBusy.value = true
        viewModelScope.launch {
            try {
                perform("无法读取图片。请选择小于 32 MB 的可解码图片。") { appearance.importWallpaper(uri) }
            } finally {
                mutableWallpaperBusy.value = false
            }
        }
    }

    fun resetWallpaper() {
        if (mutableWallpaperBusy.value) return
        viewModelScope.launch { perform("无法恢复默认壁纸。") { appearance.resetWallpaper() } }
    }

    private val mutableSharedMedia = MutableStateFlow<String?>(null)
    val sharedMedia = mutableSharedMedia.asStateFlow()
    fun acceptSharedMedia(text: String) {
        mutableSharedMedia.value = text.trim().take(4096)
    }
    fun dismissSharedMedia() { mutableSharedMedia.value = null }

    private var reputationKey: String? = null

    fun setReputationKey(key: String?) {
        if (key != null && (key.length !in 1..128 || key.any { it.code !in 33..126 })) {
            notify("请检查 AbuseIPDB API 密钥格式。")
            return
        }
        reputationKey = key
        notify(if (key == null) "已清除本次会话的密钥" else "已在本次会话启用密钥")
    }

    fun lookupIp() {
        if (lookup?.isActive == true) return
        val key = reputationKey.takeIf { appearance.state.value.reputation }
        lookup = viewModelScope.launch {
            mutableIpRunning.value = true
            mutableReport.value = null
            try {
                val local = network.deviceNetwork()
                val next = ip.detect(local.online, local.label, key)
                mutableReport.value = next
                if (next.ipv4 is io.xenobox.android.data.Lookup.Failed && next.ipv6 is io.xenobox.android.data.Lookup.Failed) {
                    io.xenobox.android.data.DiagnosticLog.warn("IP 检测", "无法读取公网地址")
                }
            } finally {
                mutableIpRunning.value = false
            }
        }
    }

    fun cancelLookup() = lookup?.cancel()
    fun notify(message: String) { mutableMessage.value = message }
    fun dismissMessage() { mutableMessage.value = null }
    fun categoryCount() = apps.countClassified()

    private suspend fun perform(errorMessage: String, action: suspend () -> Unit) {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            notify(errorMessage)
        }
    }

    private suspend fun <T> io(action: suspend () -> T): T = withContext(Dispatchers.IO) { action() }

    override fun onCleared() {
        stop()
    }
}

enum class ExportFormat { Clipboard, QR, File }
data class ConfigExport(val format: ExportFormat, val contents: String)
data class ConfigRemoval(val id: Long, val mode: Removal, val count: Int)

internal val ConnectionStatus.blocksSubscriptionDeletion: Boolean
    get() = commandPending || state.isConnectionActive

private val BaseService.State.isConnectionActive: Boolean
    get() = started || this == BaseService.State.Stopping

sealed interface Latency {
    data object NotTested : Latency
    data object Running : Latency
    data class Measured(val millis: Int) : Latency
    data class Failed(val title: String) : Latency
}
