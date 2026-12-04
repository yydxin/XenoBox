@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.xenobox.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.AppCategory

@Composable
internal fun AppDetailsPage(model: XenoViewModel, packageName: String, vpnConnected: Boolean, opacity: Float) {
    val apps by model.applications.collectAsStateWithLifecycle()
    val categories by model.appCategories.collectAsStateWithLifecycle()
    val routing by model.routing.collectAsStateWithLifecycle()
    val app = remember(apps, packageName) { apps?.find { it.packageName == packageName } }
    var showPicker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(model, packageName) {
        if (apps == null) model.loadApplications()
    }
    ScrollPage {
        if (app == null) {
            Panel(opacity) {
                Supporting(if (apps == null) "正在读取应用…" else "系统当前未公开此应用。")
            }
        } else {
            Panel(opacity) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIcon(app, Modifier.size(52.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        Supporting(app.packageName)
                    }
                }
                Supporting(if (app.isSystem) "系统应用" else "第三方应用")
            }
            Panel(opacity) {
                Text("应用分类", style = MaterialTheme.typography.titleMedium)
                Supporting("已保存：${app.category?.title ?: "未分类"}")
                app.suggestedCategory?.takeIf { it.id != app.category?.id }?.let {
                    Supporting("分类建议：${it.title}")
                }
                FilledTonalButton(onClick = { showPicker = true }, modifier = Modifier.testTag("smart-app-edit-category")) {
                    Text("修改分类")
                }
            }
            Panel(opacity) {
                Text("应用级 VPN 名单", style = MaterialTheme.typography.titleMedium)
                SettingSwitch(
                    "加入名单",
                    when {
                        !routing.enabled -> "请先在智能应用管理中启用应用级 VPN 路由。"
                        routing.exclude -> "名单内应用使用系统网络。"
                        else -> "仅名单内应用及 XenoBox 使用 VPN。"
                    },
                    packageName in routing.packages,
                    routing.enabled,
                ) { include ->
                    model.changeRouting {
                        it.copy(packages = if (include) it.packages + packageName else it.packages - packageName)
                    }
                }
                Supporting(if (vpnConnected) "当前会话沿用建连时规则。" else "名单在下次建立 VPN 时应用。")
            }
        }
    }

    if (app != null) {
        AppCategoryPicker(showPicker, "修改分类", app.name, categories, app.category,
            onDismiss = { showPicker = false },
            onConfirm = { category ->
                model.categorize(packageName, category)
                showPicker = false
            },
        )
    }
}

@Composable
internal fun AppCategoryPicker(
    open: Boolean,
    title: String,
    subtitle: String,
    categories: List<AppCategory>,
    initialCategory: AppCategory?,
    requireSelection: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (AppCategory?) -> Unit,
) {
    SmartAppDialog(open, title, onDismiss) {
        var categoryId by rememberSaveable { mutableStateOf(initialCategory?.id) }
        var categoryChosen by rememberSaveable { mutableStateOf(!requireSelection) }
        Supporting(subtitle)
        Column(Modifier.weight(1f, fill = false).heightIn(max = 320.dp).verticalScroll(rememberScrollState())
            .selectableGroup()) {
            CategoryOption("未分类", categoryChosen && categoryId == null) {
                categoryId = null
                categoryChosen = true
            }
            categories.forEach { category ->
                CategoryOption(category.title, categoryChosen && categoryId == category.id) {
                    categoryId = category.id
                    categoryChosen = true
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, enabled = open) { Text("取消") }
            FilledTonalButton(enabled = open && categoryChosen, onClick = {
                onConfirm(categories.find { it.id == categoryId })
            }) { Text("保存分类") }
        }
    }
}

@Composable
private fun CategoryOption(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .heightIn(min = 48.dp).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun CreateAppCategoryDialog(open: Boolean, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    SmartAppDialog(open, "新建自定义分类", onDismiss) {
        var title by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = title, onValueChange = { title = it }, label = { Text("分类名称") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, enabled = open) { Text("取消") }
            FilledTonalButton(onClick = { onCreate(title.trim()) }, enabled = open && title.trim().length in 1..32) {
                Text("创建")
            }
        }
    }
}

@Composable
internal fun AppVpnListDialog(open: Boolean, selectionCount: Int, onDismiss: () -> Unit, onChange: (Boolean) -> Unit) {
    SmartAppDialog(open, "修改 VPN 应用名单", onDismiss) {
        Supporting("将修改 ${selectionCount} 个已选应用。名单在下次建立 VPN 时应用。")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onChange(false) }, enabled = open && selectionCount > 0) { Text("从名单移除") }
            FilledTonalButton(onClick = { onChange(true) }, enabled = open && selectionCount > 0) { Text("加入名单") }
        }
    }
}

@Composable
private fun SmartAppDialog(
    open: Boolean,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    LaunchedEffect(open) { visibility.targetState = open }
    if (visibility.currentState || visibility.targetState) {
        val motion = MaterialTheme.motionScheme
        val effects = motion.fastEffectsSpec<Float>()
        Dialog(onDismissRequest = onDismiss) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(effects) + scaleIn(motion.defaultSpatialSpec(), initialScale = .94f),
                exit = fadeOut(effects) + scaleOut(motion.fastEffectsSpec(), targetScale = .94f),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = ContinuousCorners(28.dp),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                        content()
                    }
                }
            }
        }
    }
}
