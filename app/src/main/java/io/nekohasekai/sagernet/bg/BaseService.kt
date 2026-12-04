package io.nekohasekai.sagernet.bg

import androidx.core.content.ContextCompat
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.*
import android.widget.Toast
import io.nekohasekai.sagernet.Action
import io.nekohasekai.sagernet.BootReceiver
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.ISagerNetServiceCallback
import io.nekohasekai.sagernet.bg.proto.ProxyInstance
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.plugin.PluginManager
import io.nekohasekai.sagernet.utils.DefaultNetworkListener
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import libcore.Libcore
import moe.matsuri.nb4a.Protocols
import moe.matsuri.nb4a.utils.Util

class BaseService {

    enum class State(
        val canStop: Boolean = false,
        val started: Boolean = false,
        val connected: Boolean = false,
    ) {
        /**
         * Idle state is only used by UI and will never be returned by BaseService.
         */
        Idle, Connecting(true, true, false), Connected(true, true, true), Stopping, Stopped,
    }

    interface ExpectedException

    class Data internal constructor(private val service: Interface) {
        @Volatile var state = State.Stopped
        @Volatile var connectedAt = 0L
            private set
        @Volatile var lastFailure: String? = null
            private set
        @Volatile var proxy: ProxyInstance? = null
        var notification: ServiceNotification? = null

        val receiver = broadcastReceiver { ctx, intent ->
            when (intent.action) {
                Intent.ACTION_SHUTDOWN -> service.persistStats()
                Action.RELOAD -> service.reload()
                // Action.SWITCH_WAKE_LOCK -> runOnDefaultDispatcher { service.switchWakeLock() }
                PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        if (SagerNet.power.isDeviceIdleMode) {
                            proxy?.box?.sleep()
                        } else {
                            proxy?.box?.wake()
                            if (DataStore.wakeResetConnections) {
                                Libcore.resetAllConnections(true)
                            }
                        }
                    }
                }

                Action.RESET_UPSTREAM_CONNECTIONS -> runOnDefaultDispatcher {
                    Libcore.resetAllConnections(true)
                    runOnMainDispatcher {
                        Util.collapseStatusBar(ctx)
                        Toast.makeText(ctx, "Reset upstream connections done", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                else -> service.stopRunner()
            }
        }
        var closeReceiverRegistered = false

        val binder = Binder(this)
        var connectingJob: Job? = null

        fun changeState(s: State, msg: String? = null) {
            if (state == s && msg == null) return
            if (state != s) {
                connectedAt = if (s.connected) android.os.SystemClock.elapsedRealtime() else 0L
            }
            if (s == State.Connecting) lastFailure = null
            if (msg != null) lastFailure = msg
            state = s
            DataStore.serviceState = s
            val context = service as Context
            val name = if (service is VpnService) "VPN" else "PROXY"
            ServiceDiagnostics.event(context, ServiceStage.State, "$name → ${s.name}")
            binder.stateChanged(s, msg)
        }
    }

    class Binder(private var data: Data? = null) : ISagerNetService.Stub(), CoroutineScope,
        AutoCloseable {
        private val callbacks = object : RemoteCallbackList<ISagerNetServiceCallback>() {
            override fun onCallbackDied(callback: ISagerNetServiceCallback?, cookie: Any?) {
                if (callback != null) callbackIdMap.remove(callback)
                super.onCallbackDied(callback, cookie)
            }
        }

        val callbackIdMap = java.util.concurrent.ConcurrentHashMap<ISagerNetServiceCallback, Int>()

        override val coroutineContext = Dispatchers.Main.immediate + SupervisorJob()

        override fun getState(): Int = (data?.state ?: State.Idle).ordinal
        override fun getConnectedAt(): Long = data?.connectedAt ?: 0L
        override fun getLastFailure(): String? = data?.lastFailure
        override fun getProfileName(): String = data?.proxy?.displayProfileName ?: "Idle"

        override fun registerCallback(cb: ISagerNetServiceCallback, id: Int) {
            if (id == SagerConnection.CONNECTION_ID_RESTART_BG) {
                Runtime.getRuntime().exit(0)
                return
            }
            if (callbackIdMap.put(cb, id) == null) callbacks.register(cb)
        }

        private val broadcastMutex = Mutex()

        suspend fun broadcast(work: (ISagerNetServiceCallback) -> Unit) {
            broadcastMutex.withLock {
                val count = callbacks.beginBroadcast()
                try {
                    repeat(count) {
                        try {
                            work(callbacks.getBroadcastItem(it))
                        } catch (_: RemoteException) {
                        } catch (_: Exception) {
                        }
                    }
                } finally {
                    callbacks.finishBroadcast()
                }
            }
        }

        override fun unregisterCallback(cb: ISagerNetServiceCallback) {
            callbackIdMap.remove(cb)
            callbacks.unregister(cb)
        }

        override fun urlTest(): Int {
            if (data?.proxy?.box == null) {
                error("core not started")
            }
            try {
                return Libcore.urlTest(
                    data!!.proxy!!.box, DataStore.connectionTestURL, 3000
                )
            } catch (e: Exception) {
                error(Protocols.genFriendlyMsg(e.readableMessage))
            }
        }

        fun stateChanged(s: State, msg: String?) = launch {
            val profileName = profileName
            broadcast { it.stateChanged(s.ordinal, profileName, msg) }
        }

        fun missingPlugin(pluginName: String) = launch {
            val profileName = profileName
            broadcast { it.missingPlugin(profileName, pluginName) }
        }

        override fun close() {
            callbacks.kill()
            cancel()
            data = null
        }
    }

    interface Interface {
        val data: Data
        val tag: String
        fun createNotification(profileName: String): ServiceNotification

        fun onBind(intent: Intent): IBinder? =
            if (intent.action == Action.SERVICE) data.binder else null

        fun reload() {
            val context = this as Context
            val state = data.state
            if (state == State.Stopping) return
            try {
                val selected = DataStore.selectedProxy
                if (selected == 0L) {
                    stopRunner(msg = context.getString(R.string.profile_empty))
                    return
                }
                if (state.connected && canReloadSelector()) {
                    val proxy = checkNotNull(data.proxy)
                    proxy.config.profileTagMap[selected]?.takeIf(String::isNotBlank)?.let {
                        proxy.box.selectOutbound(it)
                        return
                    }
                }
                when {
                    state == State.Stopped -> startRunner()
                    state.canStop -> stopRunner(restart = true)
                    else -> Unit
                }
            } catch (error: Exception) {
                stopRunner(msg = ServiceDiagnostics.failure(context, ServiceStage.Reload, error))
            }
        }

        fun canReloadSelector(): Boolean {
            if ((data.proxy?.config?.selectorGroupId ?: -1L) < 0) return false
            val ent = SagerDatabase.proxyDao.getById(DataStore.selectedProxy) ?: return false
            val tmpBox = ProxyInstance(ent)
            tmpBox.buildConfigTmp()
            if (tmpBox.lastSelectorGroupId == data.proxy?.lastSelectorGroupId) {
                return true
            }
            return false
        }

        suspend fun startProcesses() {
            data.proxy!!.launch()
        }

        fun startRunner() {
            this as Context
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, javaClass))
            else startService(Intent(this, javaClass))
        }

        fun killProcesses() {
            try {
                data.proxy?.close()
            } finally {
                val heldLock = wakeLock
                wakeLock = null
                if (heldLock?.isHeld == true) heldLock.release()
            }
        }

        fun stopRunner(restart: Boolean = false, msg: String? = null) {
            this as Service
            runOnMainDispatcher {
                val session = data
                if (session.state == State.Stopping) return@runOnMainDispatcher
                session.changeState(State.Stopping)
                var issue = msg
                try {
                    session.connectingJob?.cancelAndJoin()
                    withContext(Dispatchers.IO) { killProcesses() }
                } catch (error: Exception) {
                    val cleanupIssue = ServiceDiagnostics.failure(this@Interface, ServiceStage.Cleanup, error)
                    if (issue == null) issue = cleanupIssue
                } catch (error: LinkageError) {
                    val cleanupIssue = ServiceDiagnostics.failure(this@Interface, ServiceStage.Cleanup, error)
                    if (issue == null) issue = cleanupIssue
                } finally {
                    if (DataStore.baseService === this@Interface) DataStore.baseService = null
                    if (DataStore.vpnService === this@Interface) DataStore.vpnService = null
                    session.connectingJob = null
                    session.proxy = null
                    runCatching { withTimeout(1_000) { DefaultNetworkListener.stop(this@Interface) } }.onFailure {
                        ServiceDiagnostics.failure(this@Interface, ServiceStage.Cleanup, it)
                    }
                    if (session.closeReceiverRegistered) {
                        session.closeReceiverRegistered = false
                        runCatching { unregisterReceiver(session.receiver) }.onFailure {
                            ServiceDiagnostics.failure(this@Interface, ServiceStage.Cleanup, it)
                        }
                    }
                    runCatching { session.notification?.destroy() }.onFailure {
                        ServiceDiagnostics.failure(this@Interface, ServiceStage.Cleanup, it)
                    }
                    session.notification = null
                    session.changeState(State.Stopped, issue)
                    if (restart && issue == null) {
                        try {
                            startRunner()
                        } catch (error: Exception) {
                            session.changeState(State.Stopped, ServiceDiagnostics.failure(
                                this@Interface, ServiceStage.Dispatch, error))
                            stopSelf()
                        }
                    } else stopSelf()
                }
            }
        }

        fun persistStats() {
            // TODO NEW save app stats?
        }

        // networks
        var upstreamInterfaceName: String?

        suspend fun preInit() {
            DefaultNetworkListener.start(this) {
                try {
                    SagerNet.underlyingNetwork = it
                    DataStore.vpnService?.updateUnderlyingNetwork()
                    val oldName = upstreamInterfaceName
                    upstreamInterfaceName = it?.let(SagerNet.connectivity::getLinkProperties)?.interfaceName
                    if (oldName != null && upstreamInterfaceName != null && oldName != upstreamInterfaceName) {
                        Logs.d("Network changed: $oldName -> $upstreamInterfaceName")
                        if (DataStore.networkChangeResetConnections) {
                            Libcore.resetAllConnections(true)
                        }
                    }
                } catch (error: RuntimeException) {
                    ServiceDiagnostics.failure(this as Context, ServiceStage.Network, error)
                }
            }
        }

        var wakeLock: PowerManager.WakeLock?
        fun acquireWakeLock()

        suspend fun lateInit() {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null

            if (DataStore.acquireWakeLock) {
                acquireWakeLock()
                data.notification?.postNotificationWakeLockStatus(true)
            } else {
                data.notification?.postNotificationWakeLockStatus(false)
            }
        }

        fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
            this as Service
            val session = data
            if (session.state != State.Stopped || session.connectingJob?.isActive == true) {
                return Service.START_NOT_STICKY
            }

            DataStore.baseService = this
            val startup = session.binder.launch(start = CoroutineStart.LAZY) {
                var phase = ServiceStage.Notification
                fun stage(next: ServiceStage) {
                    phase = next
                    ServiceDiagnostics.event(this@Interface, next, "开始")
                }
                try {
                    stage(ServiceStage.Notification)
                    // Android requires foreground promotion shortly after startForegroundService.
                    // Do this before loading profiles, plugins, or the Go configuration.
                    SagerNet.updateNotificationChannels()
                    session.notification = createNotification(getString(R.string.app_name))

                    stage(ServiceStage.Receivers)
                    if (!session.closeReceiverRegistered) {
                        val filter = IntentFilter().apply {
                            addAction(Action.RELOAD)
                            addAction(Intent.ACTION_SHUTDOWN)
                            addAction(Action.CLOSE)
                            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
                            addAction(Action.RESET_UPSTREAM_CONNECTIONS)
                        }
                        ContextCompat.registerReceiver(
                            this@Interface, session.receiver, filter, "$packageName.SERVICE",
                            null, ContextCompat.RECEIVER_EXPORTED
                        )
                        session.closeReceiverRegistered = true
                    }
                    // The UI exposes cancel as soon as Connecting arrives.
                    session.changeState(State.Connecting)

                    stage(ServiceStage.NativeInit)
                    SagerNet.application.coreInitFailure?.let { throw it }

                    stage(ServiceStage.Profile)
                    val proxy = withContext(Dispatchers.IO) {
                        val profile = SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
                            ?: throw NoSuchElementException("Selected profile is unavailable")
                        ProxyInstance(profile, this@Interface)
                    }
                    session.proxy = proxy
                    try {
                        session.notification?.postNotificationTitle(proxy.displayProfileName)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        ServiceDiagnostics.failure(this@Interface, ServiceStage.Notification, error)
                    }
                    BootReceiver.enabled = DataStore.persistAcrossReboot

                    withContext(Dispatchers.IO) {
                        stage(ServiceStage.Network)
                        Executable.killAll()
                        preInit()
                        proxy.init(::stage)
                        DataStore.currentProfile = proxy.profile.id

                        proxy.processes = GuardedProcessPool { error ->
                            if (session.proxy === proxy && session.state.canStop) {
                                stopRunner(msg = ServiceDiagnostics.failure(this@Interface, ServiceStage.Plugin, error))
                            }
                        }
                        stage(ServiceStage.CoreStart)
                        startProcesses()
                    }

                    stage(ServiceStage.WakeLock)
                    try {
                        lateInit()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        ServiceDiagnostics.failure(this@Interface, phase, error)
                    }
                    session.changeState(State.Connected)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (error is PluginManager.PluginNotFoundException) session.binder.missingPlugin(error.plugin)
                    val diagnosticStage = if (error is VpnService.MissingVpnInterfaceException) ServiceStage.Tun else phase
                    val summary = ServiceDiagnostics.failure(this@Interface, diagnosticStage, error)
                    val issue = when {
                        phase == ServiceStage.Profile && error is NoSuchElementException -> getString(R.string.profile_empty)
                        error is VpnService.MissingVpnInterfaceException -> "VPN 未收到 TUN 接口。请查看运行日志。"
                        else -> summary
                    }
                    stopRunner(msg = issue)
                } finally {
                    session.connectingJob = null
                }
            }
            session.connectingJob = startup
            startup.start()
            return Service.START_NOT_STICKY
        }
    }
}
