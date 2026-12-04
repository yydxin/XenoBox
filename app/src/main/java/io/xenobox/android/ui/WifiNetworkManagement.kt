package io.xenobox.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sagernet.R
import io.xenobox.android.data.AppDefaultNetwork
import io.xenobox.android.data.ObservedWifiNetwork
import io.xenobox.android.data.WifiAvailability
import io.xenobox.android.data.WifiInternetMode
import io.xenobox.android.data.WifiNetworkObserver
import io.xenobox.android.data.WifiNetworkRole
import io.xenobox.android.data.WifiNetworkState

private data class WifiPurposeTarget(val slot: Int, val networkId: Long?)

@Composable
internal fun WifiNetworkManagement(modifier: Modifier = Modifier, opacity: Float = 1f) {
    val context = LocalContext.current
    fun hasSsidPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    var canReadName by remember { mutableStateOf(hasSsidPermission()) }
    var namePermissionDenied by remember { mutableStateOf(false) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canReadName = hasSsidPermission()
        namePermissionDenied = !canReadName
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canReadName = hasSsidPermission() }
    val observer = remember(context) { WifiNetworkObserver(context) }
    val includeSsid = Build.VERSION.SDK_INT >= 31 && canReadName
    val observation = remember(observer, includeSsid) { observer.observe(includeSsid) }
    val state by observation.collectAsStateWithLifecycle(WifiNetworkState(), minActiveState = Lifecycle.State.RESUMED)
    var target by remember { mutableStateOf<WifiPurposeTarget?>(null) }
    val first = state.first?.let { if (includeSsid && state.locationEnabled) it else it.copy(ssid = null) }
    val second = state.second?.let { if (includeSsid && state.locationEnabled) it else it.copy(ssid = null) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(stringResource(R.string.xeno_wifi_heading), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WifiLinkCard(1, first, state, opacity, Modifier.weight(1f).fillMaxHeight()) {
                target = WifiPurposeTarget(1, first?.id)
            }
            WifiLinkCard(2, second, state, opacity, Modifier.weight(1f).fillMaxHeight()) {
                target = WifiPurposeTarget(2, second?.id)
            }
        }
        Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            WifiStateLine(R.string.xeno_wifi_default_route, defaultNetworkLabel(state.defaultNetwork))
            WifiStateLine(R.string.xeno_wifi_multi_internet, capabilityLabel(state.capabilities.multiInternetConcurrency))
            if (state.capabilities.multiInternetConcurrency == true) {
                val mode = when (state.capabilities.multiInternetMode) {
                    WifiInternetMode.DISABLED -> R.string.xeno_wifi_mode_disabled
                    WifiInternetMode.SAME_AP -> R.string.xeno_wifi_mode_same_ap
                    WifiInternetMode.MULTIPLE_APS -> R.string.xeno_wifi_mode_multiple_aps
                    null -> R.string.xeno_wifi_unknown
                }
                WifiStateLine(R.string.xeno_wifi_multi_internet_mode, stringResource(mode))
            }
            WifiStateLine(R.string.xeno_wifi_local_concurrency, capabilityLabel(state.capabilities.localOnlyConcurrency))
            if (Build.VERSION.SDK_INT >= 31 && (first != null || second != null)) {
                if (!canReadName) {
                    val label = if (namePermissionDenied) R.string.xeno_wifi_name_permission_denied
                    else R.string.xeno_wifi_name_permission
                    Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }) { Text(stringResource(R.string.xeno_wifi_show_name)) }
                } else if (!state.locationEnabled) {
                    Text(stringResource(R.string.xeno_wifi_location_off), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    target?.let { selection ->
        val link = listOfNotNull(first, second).firstOrNull { it.id == selection.networkId }
        WifiPurposeDialog(selection.slot, link, state, onDismiss = { target = null })
    }
}

@Composable
private fun WifiLinkCard(
    slot: Int,
    link: ObservedWifiNetwork?,
    state: WifiNetworkState,
    opacity: Float,
    modifier: Modifier,
    onPurpose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDefault = link != null && state.isAppDefault(link)
    val containerColor by animateColorAsState(when {
        isDefault -> colors.primaryContainer
        link != null -> colors.secondaryContainer
        else -> colors.surfaceContainer
    }.copy(alpha = opacity), tween(220), label = "Wi-Fi card color")
    val contentColor by animateColorAsState(when {
        isDefault -> colors.onPrimaryContainer
        link != null -> colors.onSecondaryContainer
        else -> colors.onSurface
    }, tween(220), label = "Wi-Fi card content color")
    val radius by animateDpAsState(if (link == null) 18.dp else 26.dp, tween(230), label = "Wi-Fi card corners")
    Surface(modifier, shape = ContinuousCorners(radius), color = containerColor, contentColor = contentColor) {
        Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.xeno_wifi_24), null, Modifier.size(19.dp))
                Text(stringResource(R.string.xeno_wifi_slot, slot), style = MaterialTheme.typography.titleMedium)
            }
            Text(link?.ssid ?: stringResource(R.string.xeno_wifi_unknown_name), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            AnimatedContent(connectionLabel(link, state),
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                label = "Wi-Fi connection status") { label ->
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            }
            val signal = link?.signalDbm?.let { stringResource(R.string.xeno_wifi_signal_dbm, it) }
                ?: stringResource(R.string.xeno_wifi_unknown)
            WifiStateLine(R.string.xeno_wifi_signal, signal)
            WifiStateLine(R.string.xeno_wifi_availability, availabilityLabel(link?.availability))
            WifiStateLine(R.string.xeno_wifi_current_purpose, currentPurposeLabel(link, state))
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onPurpose, modifier = Modifier.testTag("wifi-purpose-$slot"),
                shape = ContinuousCorners(16.dp)) { Text(stringResource(R.string.xeno_wifi_view_purpose)) }
        }
    }
}

@Composable
private fun WifiPurposeDialog(slot: Int, link: ObservedWifiNetwork?, state: WifiNetworkState, onDismiss: () -> Unit) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close: () -> Unit = { visible.targetState = false }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState) onDismiss()
    }
    Dialog(onDismissRequest = close) {
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = .94f, animationSpec = tween(200)),
            exit = fadeOut(tween(130)) + scaleOut(targetScale = .96f, animationSpec = tween(160))) {
            Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = ContinuousCorners(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(horizontal = 22.dp, vertical = 16.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.xeno_wifi_purpose_title, slot), style = MaterialTheme.typography.headlineSmall)
                        link?.ssid?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        WifiStateLine(R.string.xeno_wifi_connection, stringResource(connectionLabel(link, state)))
                        WifiStateLine(R.string.xeno_wifi_current_purpose, currentPurposeLabel(link, state))
                        val purpose = state.purposeConfiguration
                        WifiStateLine(R.string.xeno_wifi_user_choice, purposeLabel(purpose.selected))
                        WifiStateLine(R.string.xeno_wifi_saved_configuration, purposeLabel(purpose.saved))
                        WifiStateLine(R.string.xeno_wifi_configuration_effect,
                            purposeLabel(purpose.applied, emptyLabel = R.string.xeno_wifi_no_effect))
                        Text(stringResource(R.string.xeno_wifi_no_control), style = MaterialTheme.typography.bodySmall)
                        Column {
                            WifiPurposeOption(R.string.xeno_wifi_system_managed, systemManaged = true)
                            WifiPurposeOption(R.string.xeno_wifi_primary, modifier = Modifier.testTag("wifi-purpose-primary"))
                            WifiPurposeOption(R.string.xeno_wifi_secondary)
                        }
                    }
                    TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.xeno_wifi_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiPurposeOption(@StringRes label: Int, modifier: Modifier = Modifier, systemManaged: Boolean = false) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) {
        role = Role.RadioButton
        selected = systemManaged
        if (!systemManaged) disabled()
    }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = systemManaged, onClick = null, enabled = systemManaged)
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium,
            color = if (systemManaged) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WifiStateLine(@StringRes label: Int, value: String) {
    Text(stringResource(R.string.xeno_wifi_status_line, stringResource(label), value),
        style = MaterialTheme.typography.bodySmall)
}

@StringRes
private fun connectionLabel(link: ObservedWifiNetwork?, state: WifiNetworkState): Int = when {
    link != null -> R.string.xeno_wifi_connected
    state.capabilities.wifiEnabled == false -> R.string.xeno_wifi_off
    state.observingWifi -> R.string.xeno_wifi_unobserved
    else -> R.string.xeno_wifi_unknown
}

@Composable
private fun currentPurposeLabel(link: ObservedWifiNetwork?, state: WifiNetworkState): String = stringResource(when {
    link == null -> R.string.xeno_wifi_unknown
    state.isAppDefault(link) -> R.string.xeno_wifi_app_default
    else -> R.string.xeno_wifi_system_managed
})

@Composable
private fun availabilityLabel(availability: WifiAvailability?): String = stringResource(when (availability) {
    WifiAvailability.BLOCKED -> R.string.xeno_wifi_blocked
    WifiAvailability.CAPTIVE_PORTAL -> R.string.xeno_wifi_sign_in_required
    WifiAvailability.VALIDATED -> R.string.xeno_wifi_validated
    WifiAvailability.UNVALIDATED -> R.string.xeno_wifi_unvalidated
    WifiAvailability.LOCAL_ONLY -> R.string.xeno_wifi_local_only
    WifiAvailability.UNKNOWN, null -> R.string.xeno_wifi_unknown
})

@Composable
private fun defaultNetworkLabel(route: AppDefaultNetwork): String = stringResource(when (route) {
    AppDefaultNetwork.WIFI -> R.string.xeno_wifi_default_physical_wifi
    AppDefaultNetwork.VPN -> R.string.xeno_wifi_default_vpn
    AppDefaultNetwork.OTHER -> R.string.xeno_wifi_default_other
    AppDefaultNetwork.NONE -> R.string.xeno_wifi_no_default
    AppDefaultNetwork.UNKNOWN -> R.string.xeno_wifi_unknown
})

@Composable
private fun purposeLabel(role: WifiNetworkRole?, @StringRes emptyLabel: Int = R.string.xeno_wifi_no_configuration): String =
    stringResource(when (role) {
        WifiNetworkRole.PRIMARY -> R.string.xeno_wifi_primary
        WifiNetworkRole.SECONDARY -> R.string.xeno_wifi_secondary
        null -> emptyLabel
    })

@Composable
private fun capabilityLabel(supported: Boolean?): String = stringResource(when (supported) {
    true -> R.string.xeno_wifi_supported
    false -> R.string.xeno_wifi_unsupported
    null -> R.string.xeno_wifi_unknown
})
