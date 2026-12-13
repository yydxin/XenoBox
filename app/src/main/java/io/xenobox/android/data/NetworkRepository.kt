package io.xenobox.android.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.RemoteException
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.bg.ServiceDiagnostics
import io.nekohasekai.sagernet.bg.ServiceStage
import io.nekohasekai.sagernet.database.DataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectionStatus(
    val state: BaseService.State = BaseService.State.Idle,
    val profile: String? = null,
    val connectedAt: Long = 0L,
    val uploadRate: Long = 0L,
    val downloadRate: Long = 0L,
    /** Classified, user-facing failure text produced by [ConnectionErrorClassifier]. */
    val issue: String? = null,
    /** Structural details from the service error, with credentials and addresses removed. */
    val issueDetail: String? = null,
    val commandPending: Boolean = false,
    val issueAt: Long? = null,
    val issueSource: String? = null,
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

/**
 * Live traffic rates, kept in their own flow: they tick every 1-2 s while
 * connected, and folding them into [ConnectionStatus] made every tick
 * recompose every collector of the status (the whole UI tree, glass
 * surfaces included). Only the rate readouts collect this.
 */
data class TrafficRates(val upload: Long = 0L, val download: Long = 0L)

class NetworkRepository(private val context: Context) : SagerConnection.Callback {

    private companion object {
        const val TAG = "XenoConnection"
    }

    private val mutable = MutableStateFlow(ConnectionStatus())
    val status = mutable.asStateFlow()
    private val mutableRates = MutableStateFlow(TrafficRates())
    val rates = mutableRates.asStateFlow()
    private var connection = SagerConnection(SagerConnection.CONNECTION_ID_XENO)
    private val consumers = mutableSetOf<Any>()
    private var mode: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val commandTimeout = Runnable {
        if (mutable.value.commandPending) {
            completeCommand()
            val error = java.util.concurrent.TimeoutException("Service state callback timeout")
            reportFailure(ServiceStage.Binder, error)
        }
    }

    // Called by the main process on the Android main thread.
    fun acquire(consumer: Any) {
        consumers.add(consumer)
        refresh()
    }

    fun refresh() {
        val next = DataStore.serviceMode
        if (consumers.isEmpty() || mode == next) return
        if (mode != null) connection.disconnect(context)
        val fresh = SagerConnection(SagerConnection.CONNECTION_ID_XENO)
        connection = fresh
        try {
            fresh.connect(context, this)
            mode = next
        } catch (error: RuntimeException) {
            mode = null
            reportFailure(ServiceStage.Binder, error)
        }
    }

    fun release(consumer: Any) {
        consumers.remove(consumer)
        if (consumers.isNotEmpty() || mode == null) return
        connection.disconnect(context)
        mode = null
        mutableRates.value = TrafficRates()
        completeCommand()
        mutable.value = ConnectionStatus(
            issue = mutable.value.issue,
            issueDetail = mutable.value.issueDetail,
            issueAt = mutable.value.issueAt,
            issueSource = mutable.value.issueSource,
        )
    }

    fun start() {
        val current = mutable.value
        if (current.commandPending || current.state.canStop || current.state == BaseService.State.Stopping) return
        refresh()
        sendCommand(ServiceStage.Dispatch) { checkNotNull(SagerNet.startService()) }
    }

    fun stop() {
        if (mutable.value.state.canStop) sendCommand(ServiceStage.Cleanup) { SagerNet.stopService() }
    }

    private fun sendCommand(stage: ServiceStage, command: () -> Unit) {
        if (mutable.value.commandPending) return
        mutable.value = mutable.value.copy(commandPending = true, issue = null)
        handler.postDelayed(commandTimeout, 10_000)
        ServiceDiagnostics.event(context, stage, "应用已提交请求")
        try {
            command()
        } catch (error: RuntimeException) {
            completeCommand()
            reportFailure(stage, error)
        }
    }

    private fun completeCommand() {
        handler.removeCallbacks(commandTimeout)
        if (mutable.value.commandPending) mutable.value = mutable.value.copy(commandPending = false)
    }

    internal fun reportFailure(stage: ServiceStage, error: Throwable) {
        val summary = ServiceDiagnostics.failure(context, stage, error)
        val category = ConnectionErrorClassifier.classify(error)
        val report = if (category.category == ConnectionErrorCategory.Unknown) ConnectionErrorClassifier.classify(summary) else category
        publishIssue(report.display, ServiceDiagnostics.safeCoreDetails(error.message.orEmpty()), stage.label)
    }

    suspend fun testConnection(): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val boundService = checkNotNull(connection.service)
        check(status.value.state.connected)
        boundService.urlTest()
    }

    fun showIssue(message: String) {
        val (display, details) = classifiedIssue(message)
        publishIssue(display, details, "XenoBox")
    }

    private fun publishIssue(display: String, details: String, source: String) {
        mutable.value = mutable.value.copy(issue = display, issueDetail = details, issueAt = System.currentTimeMillis(), issueSource = source)
    }

    private fun classifiedIssue(raw: String): Pair<String, String> {
        val classified = ConnectionErrorClassifier.classify(raw)
        val detail = ServiceDiagnostics.safeCoreDetails(raw)
        Log.w(TAG, "Connection issue [${classified.category.name}] $detail")
        return classified.display to detail
    }

    fun clearIssue() {
        mutable.value = mutable.value.copy(issue = null, issueDetail = null, issueAt = null, issueSource = null)
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        completeCommand()
        publishState(state, profileName, msg)
    }

    private fun publishState(state: BaseService.State, profileName: String?, message: String?) {
        val previous = mutable.value
        val classified = message?.take(240)?.let(::classifiedIssue)
        val retainIssue = !state.connected && state != BaseService.State.Connecting
        val issue = classified?.first ?: previous.issue.takeIf { retainIssue }
        val issueDetail = classified?.second ?: previous.issueDetail.takeIf { retainIssue }
        val issueAt = if (classified != null) System.currentTimeMillis() else previous.issueAt.takeIf { retainIssue }
        val source = if (classified != null) "网络服务" else previous.issueSource.takeIf { retainIssue }
        if (!state.connected) mutableRates.value = TrafficRates()
        mutable.value = if (state.connected) {
            previous.copy(
                state = state, profile = profileName, connectedAt = connectedAt(),
                issue = issue, issueDetail = issueDetail, issueAt = issueAt, issueSource = source,
            )
        } else {
            ConnectionStatus(
                state, issue = issue, issueDetail = issueDetail, issueAt = issueAt, issueSource = source,
                commandPending = previous.commandPending,
            )
        }
    }

    override fun missingPlugin(profileName: String, pluginName: String) {
        showIssue("当前配置需要额外的协议插件。请查看运行日志。")
    }

    override fun onServiceConnected(service: ISagerNetService) {
        try {
            val state = BaseService.State.entries.getOrNull(service.state) ?: BaseService.State.Idle
            val failure = service.lastFailure
            if (state != BaseService.State.Stopped) completeCommand()
            DataStore.serviceState = state
            publishState(state, if (state.connected) service.profileName else null, failure.takeIf {
                state == BaseService.State.Stopped && !mutable.value.commandPending
            })
        } catch (error: RemoteException) {
            reportFailure(ServiceStage.Binder, error)
            onServiceDisconnected()
        }
    }

    override fun onServiceDisconnected() {
        val previous = mutable.value
        completeCommand()
        val interrupted = previous.state.canStop || previous.commandPending
        if (interrupted) ServiceDiagnostics.event(context, ServiceStage.Binder, "启动或连接期间，服务进程断开")
        val fallback = if (interrupted && previous.issue == null) {
            classifiedIssue("网络服务进程意外断开。请查看运行日志。")
        } else {
            null
        }
        mutable.value = ConnectionStatus(
            issue = previous.issue ?: fallback?.first,
            issueDetail = previous.issueDetail ?: fallback?.second,
            issueAt = previous.issueAt ?: fallback?.let { System.currentTimeMillis() },
            issueSource = previous.issueSource ?: fallback?.let { ServiceStage.Binder.label },
        )
    }

    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        if (!mutable.value.state.connected) return
        mutableRates.value = TrafficRates(stats.txRateProxy, stats.rxRateProxy)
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
