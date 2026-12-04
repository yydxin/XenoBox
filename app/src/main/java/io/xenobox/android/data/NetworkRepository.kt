package io.xenobox.android.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.RemoteException
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectionStatus(
    val state: BaseService.State = BaseService.State.Idle,
    val profile: String? = null,
    val connectedAt: Long = 0L,
    val uploadRate: Long = 0L,
    val downloadRate: Long = 0L,
    val issue: String? = null,
) {
    val label: String
        get() = when (state) {
            BaseService.State.Connecting -> "正在连接"
            BaseService.State.Connected -> "已连接"
            BaseService.State.Stopping -> "正在断开"
            else -> "未连接"
        }
}

data class DeviceNetwork(val online: Boolean, val label: String)

class NetworkRepository(private val context: Context) : SagerConnection.Callback {
    private val mutable = MutableStateFlow(ConnectionStatus())
    val status = mutable.asStateFlow()
    private var lastEvent: Pair<BaseService.State, String?>? = null

    private fun record(status: ConnectionStatus) {
        val event = status.state to status.issue
        if (lastEvent == event) return
        lastEvent = event
        if (status.issue != null) DiagnosticLog.warn("网络服务", status.issue)
        else when (status.state) {
            BaseService.State.Connecting -> DiagnosticLog.info("网络服务", "启动服务并加载配置")
            BaseService.State.Connected -> DiagnosticLog.info("网络服务", "服务已连接")
            BaseService.State.Stopping, BaseService.State.Stopped -> DiagnosticLog.info("网络服务", status.label)
            BaseService.State.Idle -> Unit
        }
    }

    private val connection = SagerConnection(SagerConnection.CONNECTION_ID_XENO)
    private val consumers = mutableSetOf<Any>()
    private var mode: String? = null

    // Called by the main process on the Android main thread.
    fun acquire(consumer: Any) {
        consumers.add(consumer)
        refresh()
    }

    fun refresh() {
        val next = DataStore.serviceMode
        if (consumers.isEmpty() || mode == next) return
        if (mode != null) connection.disconnect(context)
        mode = next
        connection.connect(context, this)
    }

    fun release(consumer: Any) {
        consumers.remove(consumer)
        if (consumers.isNotEmpty() || mode == null) return
        connection.disconnect(context)
        mode = null
        mutable.value = ConnectionStatus()
    }

    fun start() {
        try {
            SagerNet.startService()
        } catch (_: IllegalStateException) {
            showIssue("系统暂时无法启动网络服务。请在应用内重试。")
        } catch (_: SecurityException) {
            showIssue("系统没有授予网络服务所需权限。")
        }
    }

    fun stop() = SagerNet.stopService()

    suspend fun testConnection(): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val boundService = checkNotNull(connection.service)
        check(status.value.state.connected)
        boundService.urlTest()
    }

    fun showIssue(message: String) {
        mutable.value = mutable.value.copy(issue = message)
        record(mutable.value)
    }

    fun clearIssue() {
        mutable.value = mutable.value.copy(issue = null)
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        val previous = mutable.value
        val issue = when {
            msg != null -> "连接失败。请检查当前配置和网络后重试。"
            state.connected -> null
            else -> previous.issue
        }
        if (state.connected) {
            mutable.value = previous.copy(
                state = state, profile = profileName, connectedAt = connectedAt(), issue = issue,
            )
        } else {
            mutable.value = ConnectionStatus(state, issue = issue)
        }
        if (previous.state != state || previous.issue != issue) record(mutable.value)
    }

    override fun missingPlugin(profileName: String, pluginName: String) {
        showIssue("当前配置需要额外的协议插件。请检查配置要求。")
    }

    override fun onServiceConnected(service: ISagerNetService) {
        try {
            val state = BaseService.State.entries.getOrNull(service.state) ?: BaseService.State.Idle
            DataStore.serviceState = state
            stateChanged(state, if (state.connected) service.profileName else null, null)
        } catch (_: RemoteException) {
            onServiceDisconnected()
        }
    }

    override fun onServiceDisconnected() {
        val previous = mutable.value
        val issue = previous.issue ?: if (previous.state.canStop) "网络服务意外断开。请重试连接。" else null
        mutable.value = ConnectionStatus(issue = issue)
        if (previous.state.canStop) record(mutable.value)
    }

    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        val previous = mutable.value
        if (!previous.state.connected) return
        mutable.value = previous.copy(uploadRate = stats.txRateProxy, downloadRate = stats.rxRateProxy)
    }

    private fun connectedAt(): Long = try {
        connection.service?.connectedAt ?: 0L
    } catch (_: RemoteException) {
        0L
    }

    fun deviceNetwork(): DeviceNetwork {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val caps = manager?.getNetworkCapabilities(manager.activeNetwork)
            ?: return DeviceNetwork(false, "离线")
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动网络"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "以太网"
            else -> "其他网络"
        }
        return DeviceNetwork(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET), transport)
    }

    fun usesVpn() = DataStore.serviceMode == Key.MODE_VPN
}
