package io.xenobox.android

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.content.res.Configuration
import android.graphics.Color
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
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.king.zxing.util.CodeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.ServiceDiagnostics
import io.nekohasekai.sagernet.bg.ServiceStage
import io.xenobox.android.capsule.CapsuleService
import io.xenobox.android.ui.XenoApp

class XenoActivity : ComponentActivity() {
    private val model by viewModels<XenoViewModel>()

    private var permissionPending = false

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        lifecycleScope.launch {
            lifecycle.withResumed {
                try {
                    val granted = result.resultCode == Activity.RESULT_OK && VpnService.prepare(this@XenoActivity) == null
                    if (granted && model.network.usesVpn()) {
                        ServiceDiagnostics.event(this@XenoActivity, ServiceStage.Authorization, "用户已授予 VPN 权限")
                        model.network.start()
                    } else if (!granted) {
                        ServiceDiagnostics.event(this@XenoActivity, ServiceStage.Authorization, "用户未授予 VPN 权限")
                        model.network.showIssue("未授予 VPN 权限。")
                    }
                } catch (error: RuntimeException) {
                    model.network.reportFailure(ServiceStage.Authorization, error)
                } finally {
                    permissionPending = false
                }
            }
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

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) captureQrPhoto() else model.notify("未授予相机权限。可以从文件导入二维码或配置。")
    }

    private val scanPhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { image ->
        if (image != null) lifecycleScope.launch {
            val text = withContext(Dispatchers.Default) {
                runCatching { CodeUtils.parseCodeResult(image)?.text }.getOrNull()
            }
            if (text.isNullOrBlank()) model.notify("未识别到二维码。请对焦后重试。")
            else model.parseConfiguration(text)
        }
    }

    private val importDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::parseConfigurationFile)
    }

    private val exportDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val export = model.takeFileExport()
        if (uri != null && export != null) model.saveExportFile(uri, export)
        model.dismissExport()
    }

    private fun scanQr() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            captureQrPhoto()
        } else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun captureQrPhoto() {
        try {
            scanPhoto.launch(null)
        } catch (_: ActivityNotFoundException) {
            model.notify("此设备没有可用的相机。")
        } catch (_: SecurityException) {
            model.notify("相机当前不可用。请核对系统权限。")
        }
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(model::acceptSharedMedia)
            return
        }
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let { model.parseConfiguration(it) }
        if (intent.action == "io.xenobox.android.SCAN") scanQr()
        if (intent.action == "io.xenobox.android.CONFIGURATION") model.requestConfiguration()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashCapture.install(this)
        permissionPending = savedInstanceState?.getBoolean("vpn_permission_pending") == true
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        applyEdgeToEdge(dark)
        requestHighestRefreshRate()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            XenoApp(
                model = model,
                toggleConnection = ::toggleConnection,
                setCapsule = ::setCapsule,
                allowNotifications = ::allowNotifications,
                pickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                scanQr = ::scanQr,
                importFile = { importDocument.launch(arrayOf("*/*")) },
                exportFile = { export ->
                    model.stageFileExport(export)
                    exportDocument.launch("xenobox-config.txt")
                },
                openLink = ::openLink,
                openSystemPermissions = ::openSystemPermissions,
                onBarsChanged = ::applyEdgeToEdge,
            )
        }
    }

    /**
     * Ask for the panel's highest refresh rate (90/120/144 Hz) instead of
     * letting the system park the app at 60 Hz; glass animations and page
     * transitions are frame-budget bound on high-refresh screens.
     */
    private fun requestHighestRefreshRate() {
        val display = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val best = display?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate <= 60f) return
        window.attributes = window.attributes.apply {
            preferredRefreshRate = best.refreshRate
            if (Build.VERSION.SDK_INT >= 23) preferredDisplayModeId = best.modeId
        }
    }

    private fun applyEdgeToEdge(dark: Boolean) {
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        enableEdgeToEdge(bars, bars)
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("vpn_permission_pending", permissionPending)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        model.start()
    }

    override fun onResume() {
        super.onResume()
        if (model.appearance.state.value.capsule) {
            if (Settings.canDrawOverlays(this)) startCapsule()
            else {
                model.appearance.update { it.copy(capsule = false) }
                stopService(Intent(this, CapsuleService::class.java))
            }
        }
    }

    override fun onStop() {
        model.stop()
        super.onStop()
    }

    private fun toggleConnection() {
        val status = model.network.status.value
        val state = status.state
        if (permissionPending || status.commandPending || state == BaseService.State.Stopping) return
        model.network.clearIssue()
        if (state.canStop) {
            model.network.stop()
            return
        }
        if (model.groups.value.none { group -> group.nodes.any { it.id == model.selected.value } }) {
            model.notify("请先在配置页导入或选择一个配置。")
            return
        }
        try {
            val request = if (model.network.usesVpn()) VpnService.prepare(this) else null
            if (request == null) {
                model.network.start()
            } else {
                ServiceDiagnostics.event(this, ServiceStage.Authorization, "已打开 Android VPN 授权")
                permissionPending = true
                vpnPermission.launch(request)
            }
        } catch (error: RuntimeException) {
            permissionPending = false
            model.network.reportFailure(ServiceStage.Authorization, error)
        }
    }

    private fun openSystemPermissions() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            model.notify("无法打开 Android 应用设置。")
        }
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
