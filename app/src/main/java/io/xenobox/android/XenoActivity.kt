package io.xenobox.android

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.ui.MainActivity
import io.xenobox.android.capsule.CapsuleService
import io.xenobox.android.ui.XenoApp

class XenoActivity : ComponentActivity() {
    private val model by viewModels<XenoViewModel>()

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK && VpnService.prepare(this) == null) {
            model.network.start()
        } else {
            model.network.showIssue("未授权 VPN。XenoBox 保持断开。")
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) model.notify("通知权限未开启。VPN 状态仍可在应用及系统 VPN 设置中查看。")
    }

    private val overlayPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(this)) {
            model.appearance.update { it.copy(capsule = true) }
            startCapsule()
        } else {
            model.appearance.update { it.copy(capsule = false) }
            model.notify("未授予悬浮窗权限。灵动胶囊保持关闭。")
        }
    }

    private val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        it?.let(model::chooseWallpaper)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            XenoApp(
                model = model,
                toggleConnection = ::toggleConnection,
                setCapsule = ::setCapsule,
                allowNotifications = ::allowNotifications,
                pickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                openAdvanced = { startActivity(Intent(this, MainActivity::class.java)) },
                openLink = ::openLink,
                onBarsChanged = { dark ->
                    val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(bars, bars)
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        model.start()
    }

    override fun onResume() {
        super.onResume()
        if (model.appearance.state.value.capsule && Settings.canDrawOverlays(this)) startCapsule()
    }

    override fun onStop() {
        model.stop()
        super.onStop()
    }

    private fun toggleConnection() {
        val state = model.network.status.value.state
        if (state == BaseService.State.Stopping) return
        model.network.clearIssue()
        if (state.canStop) {
            model.network.stop()
            return
        }
        if (model.profiles.value?.none { it.selected } != false) {
            model.notify("请先在配置页导入或选择一个配置。")
            return
        }
        val request = if (model.network.usesVpn()) VpnService.prepare(this) else null
        if (request == null) model.network.start() else vpnPermission.launch(request)
    }

    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                model.notify("通知权限已经开启。")
            }
        } else {
            model.notify("可在系统应用设置中管理通知。")
        }
    }

    private fun setCapsule(enabled: Boolean) {
        if (!enabled) {
            model.appearance.update { it.copy(capsule = false) }
            stopService(Intent(this, CapsuleService::class.java))
        } else if (Settings.canDrawOverlays(this)) {
            model.appearance.update { it.copy(capsule = true) }
            startCapsule()
        } else {
            try {
                overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: ActivityNotFoundException) {
                model.notify("此设备没有可用的悬浮窗权限设置。")
            }
        }
    }

    private fun startCapsule() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, CapsuleService::class.java))
        } catch (_: RuntimeException) {
            model.appearance.update { it.copy(capsule = false) }
            model.notify("系统现在无法启动灵动胶囊。")
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            model.notify("此设备没有可打开链接的应用。")
        }
    }
}
