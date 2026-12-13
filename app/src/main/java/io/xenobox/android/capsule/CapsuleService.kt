package io.xenobox.android.capsule

import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.R
import io.xenobox.android.XenoActivity
import io.xenobox.android.XenoComponents
import io.xenobox.android.ui.formatRate
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CapsuleService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val components by lazy { XenoComponents.get(application) }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val appOps by lazy { getSystemService(AppOpsManager::class.java) }
    private var overlay: TextView? = null
    private var running = false
    private val interactive = MutableStateFlow(true)
    private val screenState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            interactive.value = context.getSystemService(PowerManager::class.java).isInteractive
        }
    }

    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch {
            if (!Settings.canDrawOverlays(this@CapsuleService)) stopSelf()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            components.appearance.update { it.copy(capsule = false) }
            removeOverlay()
            stopSelf()
        } else if (!Settings.canDrawOverlays(this) || !components.appearance.state.value.capsule) {
            stopSelf()
        } else if (!running) {
            startCapsule()
        }
        return START_NOT_STICKY
    }

    private fun startCapsule() {
        val notification = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            notification.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.xeno_capsule_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = Intent(this, XenoActivity::class.java)
        val content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, CapsuleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            ServiceCompat.startForeground(
                this, 570, NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_service_active)
                    .setContentTitle(getString(R.string.xeno_capsule_channel))
                    .setContentText("点击打开网络状态")
                    .setContentIntent(content)
                    .addAction(0, "关闭胶囊", stop)
                    .setOngoing(true)
                    .setShowWhen(false)
                    .build(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (_: RuntimeException) {
            components.network.showIssue("Android 当前不允许启动灵动胶囊。")
            components.appearance.update { it.copy(capsule = false) }
            stopSelf()
            return
        }

        running = true
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        interactive.value = getSystemService(PowerManager::class.java).isInteractive
        ContextCompat.registerReceiver(this, screenState, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            val appVisible = combine(components.visible, interactive) { visible, screenOn -> visible || !screenOn }
            val enabled = components.appearance.state.map { it.capsule }.distinctUntilChanged()
            combine(appVisible, enabled, components.network.status) { hidden, capsuleEnabled, status ->
                Triple(hidden, capsuleEnabled, status)
            }.distinctUntilChanged().collectLatest { (hidden, capsuleEnabled, status) ->
                if (!capsuleEnabled || !Settings.canDrawOverlays(this@CapsuleService)) {
                    removeOverlay()
                    stopSelf()
                    return@collectLatest
                }
                if (hidden) {
                    components.network.release(this@CapsuleService)
                    removeOverlay(animate = interactive.value)
                    return@collectLatest
                }
                components.network.acquire(this@CapsuleService)
                val view = overlay ?: showOverlay() ?: return@collectLatest
                if (view.alpha < 1f) {
                    view.animate().withEndAction(null).alpha(1f).scaleX(1f).scaleY(1f).setDuration(360).start()
                }
                do {
                    val seconds = ((SystemClock.elapsedRealtime() - status.connectedAt) / 1000)
                        .coerceAtLeast(0L).takeIf { status.connectedAt != 0L } ?: 0L
                    val duration = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                    val text = if (status.connectedAt == 0L) status.label
                    else "${status.label}  ·  ↑ ${formatRate(components.network.rates.value.upload)}  ↓ ${formatRate(components.network.rates.value.download)}  ·  $duration"
                    if (!android.text.TextUtils.equals(view.text, text)) view.text = text
                    if (status.connectedAt == 0L) break
                    delay(1000)
                } while (true)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun showOverlay(): TextView? {
        val view = TextView(this).apply {
            minHeight = dp(48)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            gravity = Gravity.CENTER
            setTextColor(0xFFF1F9F1.toInt())
            textSize = 12f
            background = GradientDrawable().apply {
                setColor(0xFF16362C.toInt())
                cornerRadius = dp(24).toFloat()
            }
            tooltipTextCompat()
            setOnClickListener {
                startActivity(Intent(this@CapsuleService, XenoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(76)
        }
        return try {
            view.alpha = 0f
            view.scaleX = .88f
            view.scaleY = .88f
            windows.addView(view, params)
            overlay = view
            view
        } catch (_: RuntimeException) {
            components.network.showIssue("系统无法显示灵动胶囊。")
            components.appearance.update { it.copy(capsule = false) }
            stopSelf()
            null
        }
    }

    private fun TextView.tooltipTextCompat() {
        if (Build.VERSION.SDK_INT >= 26) tooltipText = getString(R.string.xeno_open_app)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun removeOverlay(animate: Boolean = false) {
        val view = overlay ?: return
        fun detach() {
            if (overlay !== view) return
            overlay = null
            try {
                windows.removeViewImmediate(view)
            } catch (_: IllegalArgumentException) {
                // Android already removed the window.
            }
        }
        view.animate().withEndAction(null).cancel()
        if (animate) {
            view.animate().alpha(0f).scaleX(.88f).scaleY(.88f).setDuration(240).withEndAction(::detach).start()
        } else detach()
    }

    override fun onDestroy() {
        scope.cancel()
        removeOverlay()
        if (running) {
            unregisterReceiver(screenState)
            appOps.stopWatchingMode(permissionListener)
            components.network.release(this)
        }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "xeno-capsule"
        private const val ACTION_STOP = "io.xenobox.android.STOP_CAPSULE"
    }
}
