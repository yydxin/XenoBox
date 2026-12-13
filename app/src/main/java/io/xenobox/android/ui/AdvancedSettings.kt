package io.xenobox.android.ui

import android.content.Context
import android.content.res.XmlResourceParser
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.ConfigurationGroup
import io.xenobox.android.data.ConfigurationNode
import io.xenobox.android.data.GroupEdit
import io.xenobox.android.data.NodeEditor
import io.xenobox.android.data.SubscriptionEdit
import io.xenobox.android.ui.form.FormSchemas
import io.xenobox.android.ui.form.SchemaFormDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

private data class Setting(
    val key: String,
    val category: String,
    val title: String,
    val summary: String?,
    val boolean: Boolean,
    val default: String,
    val entries: List<Pair<String, String>>,
) {
    fun read(): String = if (boolean) {
        DataStore.configurationStore.getBoolean(key, default.toBoolean()).toString()
    } else {
        DataStore.configurationStore.getString(key) ?: when (key) {
            "mixedPort" -> DataStore.mixedPort.toString()
            "speedInterval" -> DataStore.speedInterval.toString()
            else -> default
        }
    }

    fun write(value: String) {
        if (boolean) DataStore.configurationStore.putBoolean(key, value.toBooleanStrict())
        else DataStore.configurationStore.putString(key, value)
    }

    fun valid(value: String): Boolean = when (key) {
        "mixedPort" -> value.toIntOrNull() in 1024..65535
        "mtu" -> value.toIntOrNull() in 1280..9000
        "connectionTestURL" -> Uri.parse(value).run { scheme in setOf("http", "https") && !host.isNullOrBlank() }
        "globalCustomConfig" -> value.isBlank() || runCatching { JSONObject(value) }.isSuccess
        else -> value.isNotBlank() || key == "globalCustomConfig"
    }
}

private fun readSettings(context: Context): List<Setting> = buildList {
    val app = "http://schemas.android.com/apk/res-auto"
    val android = "http://schemas.android.com/apk/res/android"
    context.resources.getXml(R.xml.global_preferences).use { parser ->
        fun XmlResourceParser.res(name: String) =
            getAttributeResourceValue(app, name, getAttributeResourceValue(android, name, 0))
        fun XmlResourceParser.label(name: String) =
            res(name).takeIf { it != 0 }?.let(context::getString) ?: getAttributeValue(app, name)
        var category = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name == "PreferenceCategory") category = parser.label("title").orEmpty()
            val key = parser.getAttributeValue(app, "key") ?: continue
            if (key in setOf("appTheme", "nightTheme", "showBottomBar", "proxyApps")) continue
            val labels = parser.res("entries").takeIf { it != 0 }?.let(context.resources::getStringArray)
            val values = parser.res("entryValues").takeIf { it != 0 }?.let(context.resources::getStringArray)
            add(Setting(key, category, parser.label("title") ?: key, parser.label("summary"),
                parser.name == "SwitchPreference", parser.label("defaultValue").orEmpty(),
                if (labels == null || values == null) emptyList() else labels.zip(values)))
        }
    }
}

@Composable
internal fun AdvancedSettingsPage(
    model: XenoViewModel,
    opacity: Float,
    openApps: () -> Unit,
    openGroups: () -> Unit,
    openNodes: () -> Unit,
    openRules: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember(context) { readSettings(context) }
    SettingsGroup("配置与路由", listOf(
        SettingsItem("分组管理", R.drawable.baseline_widgets_24, action = openGroups),
        SettingsItem("节点参数编辑", R.drawable.ic_action_settings, action = openNodes),
        SettingsItem("路由规则", R.drawable.ic_action_dns, action = openRules),
        SettingsItem("应用分流", R.drawable.ic_navigation_apps, action = openApps),
    ), opacity)
    for ((category, items) in settings.groupBy { it.category }) {
        Panel(opacity) {
            Text(category, style = MaterialTheme.typography.titleMedium)
            items.forEach { setting ->
                SettingRow(setting) { value ->
                    if (setting.key == "serviceMode" && model.network.status.value.state.canStop) {
                        model.notify("请先断开网络服务，再更改服务模式。")
                        false
                    } else try {
                        withContext(Dispatchers.IO) { setting.write(value) }
                        if (setting.key == "serviceMode") model.network.refresh()
                        if (model.network.status.value.state.canStop) model.notify("部分设置在下次连接时生效。")
                        true
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        model.notify("设置保存失败，请重试。")
                        false
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(setting: Setting, write: suspend (String) -> Boolean) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var version by remember(setting.key) { mutableStateOf(0) }
    val value by produceState<String?>(null, setting.key, version) {
        value = withContext(Dispatchers.IO) { setting.read() }
    }
    val current = value ?: return
    var edit by remember(setting.key) { mutableStateOf(false) }
    var draft by remember(setting.key, edit) { mutableStateOf(current) }
    var invalid by remember(setting.key, edit) { mutableStateOf(false) }
    fun save(value: String) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                if (write(value)) version++
            } finally {
                saving = false
            }
        }
    }
    if (setting.boolean) {
        SettingSwitch(setting.title, setting.summary, current.toBoolean(), enabled = !saving) { save(it.toString()) }
    } else {
        val summary = setting.entries.find { it.second == current }?.first ?: current.takeUnless {
            it.isBlank() || setting.key == "globalCustomConfig"
        }
        ActionRow(setting.title, summary, 1f, sampling = false) { edit = true }
    }
    if (edit) AlertDialog(
        onDismissRequest = { edit = false }, shape = ContinuousCorners(24.dp), title = { Text(setting.title) },
        text = {
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                if (setting.entries.isNotEmpty()) InlineMenu(setting.entries.map { (label, entry) ->
                    (if (entry == current) "✓ $label" else label) to { save(entry); edit = false }
                })
                if (setting.entries.isEmpty() || setting.key in setOf("mtu", "connectionTestURL")) {
                    OutlinedTextField(draft, { draft = it; invalid = false }, Modifier.fillMaxWidth(),
                        isError = invalid, singleLine = setting.key != "globalCustomConfig",
                        supportingText = { if (invalid) Text("请输入有效值。") })
                }
            }
        },
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = { edit = false }) { Text("关闭") } },
        confirmButton = {
            if (setting.entries.isEmpty() || setting.key in setOf("mtu", "connectionTestURL")) {
                TextButton(shape = ContinuousCorners(18.dp), onClick = {
                    if (setting.valid(draft.trim())) {
                        save(draft.trim())
                        edit = false
                    } else invalid = true
                }) { Text("保存") }
            }
        },
    )
}

@Composable
internal fun GroupSettings(model: XenoViewModel, opacity: Float) {
    val groups by model.groups.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ConfigurationGroup?>(null) }
    var deletion by remember { mutableStateOf<ConfigurationGroup?>(null) }
    ActionRow("新建分组", "支持本地分组及订阅分组", opacity) { target = null; editor = true }
    for (group in groups) RowPanel(opacity) {
        Text(group.name, style = MaterialTheme.typography.titleMedium)
        Supporting("${group.nodes.size} 个配置 · ${if (group.quota == null) "本地分组" else "订阅分组"}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(shape = ContinuousCorners(18.dp), onClick = { target = group; editor = true }) { Text("编辑") }
            if (!group.defaultGroup) TextButton(shape = ContinuousCorners(18.dp), onClick = { deletion = group }) { Text("删除") }
        }
    }
    deletion?.let { group ->
        Confirm("删除分组", "删除「${group.name}」及其中的 ${group.nodes.size} 个配置？",
            { deletion = null }) { model.deleteGroup(group.id) }
    }
    if (editor) {
        val group = target
        val subscription by produceState<SubscriptionEdit?>(null, group?.id) {
            value = group?.let { model.getSubscription(it.id) }
        }
        if (group?.quota == null || subscription != null) GroupDialog(group, subscription,
            groups.filter { it.id != group?.id }.flatMap(ConfigurationGroup::nodes), { editor = false }) { name, edit ->
            model.saveGroup(group?.id, name, edit)
            editor = false
        }
    }
}

@Composable
private fun GroupDialog(group: ConfigurationGroup?, subscription: SubscriptionEdit?, nodes: List<ConfigurationNode>,
    dismiss: () -> Unit, save: (String, GroupEdit) -> Unit) {
    var name by remember { mutableStateOf(group?.name.orEmpty()) }
    var link by remember { mutableStateOf(subscription?.link.orEmpty()) }
    var settings by remember { mutableStateOf(subscription ?: SubscriptionEdit()) }
    var selector by remember { mutableStateOf(group?.selector == true) }
    var front by remember { mutableStateOf(group?.frontProxy ?: -1L) }
    var landing by remember { mutableStateOf(group?.landingProxy ?: -1L) }
    var outbound by remember { mutableStateOf<String?>(null) }
    var interval by remember { mutableStateOf((subscription?.minutes ?: 1440).toString()) }
    val canSave = name.isNotBlank() && name.length <= 100 &&
        (link.isBlank() && subscription == null || link.isNotBlank() && interval.toIntOrNull() in 15..Int.MAX_VALUE)
    AlertDialog(onDismissRequest = dismiss, shape = ContinuousCorners(24.dp),
        title = { Text(if (group == null) "新建分组" else "编辑分组") },
        text = {
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("分组名称") }, singleLine = true)
                SettingSwitch("选择器分组", null, selector) { selector = it }
                val outboundOptions = listOf(-1L to "未指定") + nodes.map { it.id to it.name }
                for ((label, id) in listOf("前置代理" to front, "落地代理" to landing)) {
                    ContinuousButton(onClick = { outbound = if (outbound == label) null else label }) {
                        Text("$label · ${outboundOptions.firstOrNull { it.first == id }?.second ?: "当前配置 $id"}")
                    }
                    if (outbound == label) InlineMenu(outboundOptions.map { (target, name) ->
                        name to {
                            if (label == "前置代理") front = target else landing = target
                            outbound = null
                        }
                    })
                }
                if (group?.defaultGroup != true) {
                    OutlinedTextField(link, { link = it }, label = { Text("订阅地址（本地分组可留空）") }, singleLine = true)
                    if (link.isNotBlank()) {
                        SettingSwitch("订阅去重", null, settings.deduplicate) { settings = settings.copy(deduplicate = it) }
                        SettingSwitch("强制解析服务器地址", null, settings.forceResolve) { settings = settings.copy(forceResolve = it) }
                        SettingSwitch("仅在连接时更新", null, settings.onlyWhenConnected) { settings = settings.copy(onlyWhenConnected = it) }
                        OutlinedTextField(settings.userAgent, { settings = settings.copy(userAgent = it) },
                            label = { Text("订阅 User-Agent") }, singleLine = true)
                        OutlinedTextField(settings.customHeaders, { settings = settings.copy(customHeaders = it) },
                            label = { Text("自定义请求头（每行一个 Key: Value）") }, singleLine = false, minLines = 2)
                        SettingSwitch("自动更新", null, settings.autoUpdate) { settings = settings.copy(autoUpdate = it) }
                        SettingSwitch("更新后测速清理", "更新完成后自动测速，删除失效节点并按延迟排序", settings.postUpdatePipeline) {
                            settings = settings.copy(postUpdatePipeline = it)
                        }
                        OutlinedTextField(interval, { interval = it }, label = { Text("更新间隔（分钟）") }, singleLine = true)
                    }
                }
            }
        },
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") } },
        confirmButton = { TextButton(shape = ContinuousCorners(18.dp), enabled = canSave, onClick = { save(name, GroupEdit(selector, front, landing, settings.copy(link = link,
            minutes = interval.toIntOrNull() ?: 1440))) }) { Text("保存") } })
}

@Composable
internal fun RuleSettings(model: XenoViewModel, opacity: Float, assets: () -> Unit) {
    val scope = rememberCoroutineScope()
    var revision by remember { mutableStateOf(0) }
    val rules by produceState(emptyList<RuleEntity>(), revision) {
        value = withContext(Dispatchers.IO) { ProfileManager.getRules() }
    }
    val groups by model.groups.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<RuleEntity?>(null) }
    var deletion by remember { mutableStateOf<RuleEntity?>(null) }
    var reset by remember { mutableStateOf(false) }

    fun update(action: suspend () -> Unit) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                revision++
                if (model.network.status.value.state.canStop) model.notify("路由规则在下次连接时生效。")
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                model.notify("路由规则操作失败。")
            }
        }
    }
    ActionRow("规则资产", "导入或更新规则数据库", opacity, action = assets)
    ActionRow("添加路由规则", null, opacity) { editor = RuleEntity(enabled = true) }
    ActionRow("恢复默认路由规则", "替换现有路由规则", opacity) { reset = true }
    rules.forEachIndexed { index, rule ->
        RowPanel(opacity) {
            SettingSwitch(rule.displayName(), rule.mkSummary().takeIf { it.isNotBlank() }, rule.enabled) {
                update { ProfileManager.updateRule(rule.copy(enabled = it)) }
            }
            Row {
                TextButton(shape = ContinuousCorners(18.dp), onClick = { editor = rule }) { Text("编辑") }
                TextButton(shape = ContinuousCorners(18.dp), onClick = { deletion = rule }) { Text("删除") }
            }
            Row {
                fun move(offset: Int) {
                    val adjacent = rules[index + offset]
                    update { ProfileManager.swapRules(rule.id, adjacent.id) }
                }
                TextButton(shape = ContinuousCorners(18.dp), onClick = { move(-1) }, enabled = index > 0) { Text("上移") }
                TextButton(shape = ContinuousCorners(18.dp), onClick = { move(1) }, enabled = index < rules.lastIndex) { Text("下移") }
            }
        }
    }
    if (reset) Confirm("恢复默认路由规则", "将删除本地路由规则并重新生成上游默认规则。", { reset = false }) {
        update {
            SagerDatabase.rulesDao.reset()
            DataStore.rulesFirstCreate = false
            ProfileManager.getRules()
        }
    }
    editor?.let { rule ->
        val names = listOf(0L to "代理", -1L to "直连", -2L to "阻止") +
            groups.flatMap(ConfigurationGroup::nodes).map { it.id to it.name }
        RuleDialog(rule, names, { editor = null }) { changed ->
            editor = null
            update {
                if (changed.id == 0L) ProfileManager.createRule(changed)
                else ProfileManager.updateRule(changed)
            }
        }
    }
    deletion?.let { rule ->
        Confirm("删除路由规则", "删除「${rule.displayName()}」？", { deletion = null }) {
            update { ProfileManager.deleteRule(rule.id) }
        }
    }
}

@Composable
private fun RuleDialog(initial: RuleEntity, outbounds: List<Pair<Long, String>>, dismiss: () -> Unit, save: (RuleEntity) -> Unit) {
    var rule by remember { mutableStateOf(initial) }
    var outbound by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, shape = ContinuousCorners(24.dp), title = { Text("编辑路由规则") },
        text = {
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val fields = listOf(
                    Triple("名称", rule.name) { s: String -> rule.copy(name = s) },
                    Triple("域名", rule.domains) { s: String -> rule.copy(domains = s) },
                    Triple("目标地址", rule.ip) { s: String -> rule.copy(ip = s) },
                    Triple("目标端口", rule.port) { s: String -> rule.copy(port = s) },
                    Triple("来源地址", rule.source) { s: String -> rule.copy(source = s) },
                    Triple("来源端口", rule.sourcePort) { s: String -> rule.copy(sourcePort = s) },
                    Triple("网络", rule.network) { s: String -> rule.copy(network = s) },
                    Triple("协议", rule.protocol) { s: String -> rule.copy(protocol = s) },
                    Triple("应用包名（每行一个）", rule.packages.sorted().joinToString("\n")) { s: String ->
                        rule.copy(packages = s.lineSequence().map(String::trim).filter(String::isNotBlank).toSet())
                    },
                    Triple("自定义配置 JSON", rule.config) { s: String -> rule.copy(config = s) },
                )
                fields.forEach { (title, value, change) ->
                    OutlinedTextField(value, { rule = change(it) }, label = { Text(title) }, modifier = Modifier.fillMaxWidth())
                }
                ContinuousButton(onClick = { outbound = !outbound }) {
                    Text("出站 · ${outbounds.find { it.first == rule.outbound }?.second ?: rule.outbound}")
                }
                if (outbound) InlineMenu(outbounds.map { (id, label) ->
                    label to { rule = rule.copy(outbound = id); outbound = false }
                })
            }
        },
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") } },
        confirmButton = {
            TextButton(shape = ContinuousCorners(18.dp), enabled = rule.config.isBlank() || runCatching { JSONObject(rule.config) }.isSuccess,
                onClick = { save(rule) }) { Text("保存") }
        })
}

@Composable
internal fun NodeSettings(model: XenoViewModel, opacity: Float) {
    val groups by model.groups.collectAsStateWithLifecycle()
    val status by model.network.status.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var groupId by remember { mutableStateOf<Long?>(null) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Pair<ConfigurationNode, NodeEditor>?>(null) }
    var loading by remember { mutableStateOf(false) }
    val group = groups.firstOrNull { it.id == groupId }
    if (group == null) {
        groups.forEach { item ->
            ActionRow(item.name, "${item.nodes.size} 个配置", opacity, sampling = false) { groupId = item.id }
        }
    } else {
        ActionRow(group.name, "返回分组列表", opacity) { groupId = null; query = "" }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("搜索节点") }, singleLine = true)
        val matches = group.nodes.filter { it.name.contains(query, ignoreCase = true) }
        if (matches.isEmpty()) Supporting("没有匹配的配置。")
        matches.take(40).forEach { node ->
            ActionRow(node.name, node.type, opacity, sampling = false) {
                if (loading) return@ActionRow
                if (status.state.started && node.id == selected) {
                    model.notify("请先断开当前连接，再编辑正在使用的节点。")
                    return@ActionRow
                }
                loading = true
                scope.launch {
                    try {
                        val editor = model.nodeEditor(node.id)
                        if (editor == null) model.notify("该节点需要原插件提供专用参数编辑器。")
                        else editing = node to editor
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        model.notify("无法读取节点参数。")
                    } finally {
                        loading = false
                    }
                }
            }
        }
        if (matches.size > 40) Supporting("当前显示前 40 条。可继续搜索目标节点。")
    }
    editing?.let { (node, editor) ->
        val schema = FormSchemas.forProtocol(editor.protocol)
        if (schema != null) {
            SchemaFormDialog(schema, schema.editValues(editor.fields), { editing = null },
                stateKey = node.id) { values ->
                model.saveExistingNode(node.id, values, editor.chain)
            }
        } else {
            ManualDialog(editor.protocol, groups.flatMap(ConfigurationGroup::nodes).filter { it.id != node.id },
                { editing = null }, editor.fields, editor.chain) { fields, chain ->
                model.saveExistingNode(node.id, fields, chain)
            }
        }
    }
}
