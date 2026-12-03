package io.xenobox.android

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.xenobox.android.data.AppCategory
import io.xenobox.android.data.AppRouting
import io.xenobox.android.data.ApplicationRepository
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.DeviceNetwork
import io.xenobox.android.data.IpReport
import io.xenobox.android.data.IpRepository
import io.xenobox.android.data.ManagedApp
import io.xenobox.android.data.NetworkRepository
import io.xenobox.android.data.ProfileRepository
import io.xenobox.android.data.ProfileSummary
import io.xenobox.android.data.TrafficHistory
import io.xenobox.android.data.UsageSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class XenoViewModel(application: Application) : AndroidViewModel(application) {
    private val components = XenoComponents.get(application)
    val network = components.network
    val appearance = components.appearance
    private val history = TrafficHistory.get(application)
    private val profileRepository = ProfileRepository()
    private val apps = ApplicationRepository(application)
    private val ip = IpRepository()

    private val mutableProfiles = MutableStateFlow<List<ProfileSummary>?>(null)
    val profiles = mutableProfiles.asStateFlow()
    private val mutableUsage = MutableStateFlow<UsageSummary?>(null)
    val usage = mutableUsage.asStateFlow()
    private val mutableDevice = MutableStateFlow(DeviceNetwork(false, "正在检查"))
    val device = mutableDevice.asStateFlow()
    private val mutableApplications = MutableStateFlow<List<ManagedApp>?>(null)
    val applications = mutableApplications.asStateFlow()
    private val mutableRouting = MutableStateFlow(AppRouting(false, false, emptySet()))
    val routing = mutableRouting.asStateFlow()
    private val mutableReport = MutableStateFlow<IpReport?>(null)
    val report = mutableReport.asStateFlow()
    private val mutableIpRunning = MutableStateFlow(false)
    val ipRunning = mutableIpRunning.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message = mutableMessage.asStateFlow()
    private val mutableImporting = MutableStateFlow(false)
    val importing = mutableImporting.asStateFlow()
    private val mutableWallpaperBusy = MutableStateFlow(false)
    val wallpaperBusy = mutableWallpaperBusy.asStateFlow()

    private val routingMutex = Mutex()
    private var lookup: Job? = null
    private var poll: Job? = null

    fun start() {
        network.acquire(this)
        if (poll?.isActive == true) return
        poll = viewModelScope.launch {
            perform("无法读取本地配置。") {
                mutableProfiles.value = io { profileRepository.list() }
            }
            while (isActive) {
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
    }

    fun selectProfile(id: Long) = viewModelScope.launch {
        if (network.status.value.state.started) return@launch
        perform("无法切换配置。") {
            mutableProfiles.value = io {
                profileRepository.select(id)
                profileRepository.list()
            }
        }
    }

    fun importProfiles(value: String) {
        if (mutableImporting.value) return
        mutableImporting.value = true
        viewModelScope.launch {
            try {
                perform("导入失败，请检查配置内容。") {
                    val (count, profiles) = io { profileRepository.import(value) to profileRepository.list() }
                    mutableProfiles.value = profiles
                    notify(if (count > 0) "已导入 ${count} 个配置。" else "未找到受支持的配置。")
                }
            } finally {
                mutableImporting.value = false
            }
        }
    }

    fun loadApplications() = viewModelScope.launch {
        perform("无法读取应用信息。") {
            routingMutex.withLock { mutableRouting.value = io { apps.getRouting() } }
            mutableApplications.value = io { apps.list() }
        }
    }

    fun categorize(packageName: String, category: AppCategory?) {
        apps.categorize(packageName, category)
        loadApplications()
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

    fun lookupIp(key: String?) {
        if (lookup?.isActive == true) return
        if (key != null && (key.length !in 1..128 || key.any { it.code !in 33..126 })) {
            notify("请检查 AbuseIPDB API 密钥格式。")
            return
        }
        lookup = viewModelScope.launch {
            mutableIpRunning.value = true
            mutableReport.value = null
            try {
                val local = network.deviceNetwork()
                mutableReport.value = ip.detect(local.online, local.label, key)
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
