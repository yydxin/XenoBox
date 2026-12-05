package io.xenobox.android.data

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * 连接失败的大类。每类带一条简短的用户文案（[title]）和一条建议动作（[suggestion]）。
 */
enum class ConnectionErrorCategory(val title: String, val suggestion: String) {
    Dns("DNS 解析失败", "请检查节点地址是否正确，或切换网络后重试"),
    Tls("证书校验失败", "请检查节点的证书设置，并确认设备时间准确"),
    Unreachable("节点无法连接", "请检查节点地址与端口，或切换网络后重试"),
    Timeout("连接超时", "请切换网络或更换节点后重试"),
    Auth("认证失败", "请检查节点的密码、UUID 等凭据是否正确"),
    Config("配置格式有误", "请检查节点配置，或重新导入订阅"),
    Required("缺少必要字段", "请检查配置是否包含所用协议的必填项"),
    Protocol("不支持的协议或选项", "请核对当前核心与外部插件的支持范围"),
    Offline("没有可用网络", "请检查当前网络连接"),
    Permission("系统权限问题", "请检查 VPN 授权和 Android 系统权限"),
    Core("核心服务异常", "请重启应用，或查看运行日志确认原因"),
    Unknown("连接失败 · 原因未知", "请切换网络或更换节点后重试"),
}

/**
 * 分类结果。[display] 是给用户看的文案；[raw] 保留原始错误文本，
 * 供调用方分析。诊断页与日志在导出前使用结构化脱敏详情。
 */
data class ClassifiedConnectionError(
    val category: ConnectionErrorCategory,
    val title: String,
    val suggestion: String,
    val raw: String?,
) {
    val display: String get() = "$title。$suggestion。"
}

/**
 * 把底层错误（libcore / sing-box 的英文错误串、Java 异常、ServiceDiagnostics 的
 * 「阶段失败 · 异常类型」摘要）归类为 [ConnectionErrorCategory]。
 *
 * 规则按特异性从高到低排列：先匹配内容关键词（DNS/TLS/认证/超时/不可达），
 * 再匹配配置类与核心类关键词，最后按 ServiceDiagnostics 的阶段摘要兜底为 Core，
 * 仍无法判断时为 Unknown。匹配在小写化文本上做子串包含判断。
 */
object ConnectionErrorClassifier {

    private data class Rule(
        val category: ConnectionErrorCategory,
        val keywords: List<String>,
        val title: String? = null,
        val suggestion: String? = null,
    )

    private val rules = listOf(
        Rule(
            ConnectionErrorCategory.Config,
            listOf("proxy chain has no available nodes", "代理链没有可用节点"),
            title = "代理链没有可用节点",
            suggestion = "请编辑代理链或选择其他配置",
        ),
        // 插件缺失：配置依赖的外部插件未安装，沿用配置类并给出专属文案。
        Rule(
            ConnectionErrorCategory.Config,
            listOf("协议插件未安装", "需要额外的协议插件", "pluginnotfoundexception", "plugin not found"),
            title = "所需的协议插件未安装",
            suggestion = "请安装对应插件，或更换节点配置",
        ),
        // TUN 接口缺失：归入核心类，但文案指向重新授权 VPN。
        Rule(
            ConnectionErrorCategory.Core,
            listOf("tun 接口", "missing tun", "missingvpninterface", "establish() returned null", "tun setup failed"),
            title = "VPN 隧道建立失败",
            suggestion = "请重新授权 VPN 后重试",
        ),
        // 未选择配置（R.string.profile_empty 等）。
        Rule(
            ConnectionErrorCategory.Config,
            listOf("select a profile", "profile_empty", "未选择配置", "没有选择配置"),
            title = "尚未选择节点配置",
            suggestion = "请先在配置页选择一个节点",
        ),
        Rule(ConnectionErrorCategory.Permission, listOf(
            "permission denied", "securityexception", "operation not permitted", "vpn 授权失败",
        )),
        Rule(ConnectionErrorCategory.Required, listOf(
            "missing required field", "required field", "missing field", "缺少必要字段",
        )),
        Rule(ConnectionErrorCategory.Protocol, listOf(
            "unsupported protocol", "unknown outbound type", "unknown inbound type", "unknown endpoint type",
        )),
        Rule(ConnectionErrorCategory.Offline, listOf(
            "network is unreachable", "network unavailable", "no network", "设备离线", "网络不可用",
        )),
        Rule(
            ConnectionErrorCategory.Dns,
            listOf(
                "no such host", "unknownhost", "unknown host", "未能解析",
                "failed to resolve", "name or service not known", "nodename nor servname",
                "temporary failure in name resolution", "server misbehaving",
                "dns resolution", "dns lookup failed",
            ),
        ),
        Rule(
            ConnectionErrorCategory.Tls,
            listOf("tls", "ssl", "x509", "certificate", "certpath", "handshake", "证书"),
        ),
        Rule(
            ConnectionErrorCategory.Auth,
            listOf(
                "authentication failed", "auth failed", "auth failure", "unauthorized",
                "invalid user", "invalid password", "bad credentials", "wrong password",
                "认证失败", "身份验证失败",
            ),
        ),
        Rule(
            ConnectionErrorCategory.Timeout,
            listOf("timeout", "timed out", "deadline exceeded", "etimedout", "超时"),
        ),
        Rule(
            ConnectionErrorCategory.Unreachable,
            listOf(
                "connection refused", "econnrefused", "connection reset", "econnreset",
                "reset by peer", "broken pipe", "closed pipe", "connection abort",
                "network is unreachable", "no route to host", "noroutetohost",
                "ehostunreach", "enetunreach", "unreachable", "refused", "connectexception",
                "无法连接", "连接被拒", "拒绝连接",
            ),
        ),
        Rule(
            ConnectionErrorCategory.Config,
            listOf(
                "decode config", "failed to decode", "unknown field", "unknown outbound",
                "unknown inbound", "invalid character", "invalid config", "unmarshal",
                "failed to parse", "parse config", "unsupported",
                "address already in use", "eaddrinuse",
                "生成核心配置失败", "读取所选配置失败", "核心读取配置失败", "初始化协议插件失败",
                "配置为空", "配置文件损坏",
            ),
        ),
        Rule(
            ConnectionErrorCategory.Core,
            listOf(
                "加载 go 核心失败", "启动 go 核心失败", "建立 android vpn 隧道失败",
                "连接服务进程失败", "发送服务启动请求失败", "清理服务资源失败",
                "监听底层网络失败", "注册前台通知失败", "注册服务事件失败", "配置唤醒锁失败",
                "重载连接失败", "服务进程断开", "进程意外断开",
                "core not started", "panic", "fatal error", "libcore",
            ),
        ),
    )

    fun classify(raw: String?): ClassifiedConnectionError {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return result(ConnectionErrorCategory.Unknown, raw)
        return match(text.lowercase(Locale.ROOT), raw)
    }

    fun classify(error: Throwable): ClassifiedConnectionError {
        val raw = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        var current: Throwable? = error
        val seen = HashSet<Throwable>()
        val parts = mutableListOf<String>()
        while (current != null && seen.add(current)) {
            when (current) {
                is UnknownHostException ->
                    return result(ConnectionErrorCategory.Dns, raw)

                is SSLException, is CertificateException ->
                    return result(ConnectionErrorCategory.Tls, raw)

                is SocketTimeoutException, is java.util.concurrent.TimeoutException ->
                    return result(ConnectionErrorCategory.Timeout, raw)

                is SecurityException -> return result(ConnectionErrorCategory.Permission, raw)

                is ConnectException, is NoRouteToHostException ->
                    return result(ConnectionErrorCategory.Unreachable, raw)
            }
            parts += current.javaClass.simpleName
            current.message?.takeIf { it.isNotBlank() }?.let { parts += it }
            current = current.cause
        }
        return match(parts.joinToString(" | ").lowercase(Locale.ROOT), raw)
    }

    private fun match(lower: String, raw: String?): ClassifiedConnectionError {
        for (rule in rules) {
            if (rule.keywords.any { it in lower }) {
                return ClassifiedConnectionError(
                    category = rule.category,
                    title = rule.title ?: rule.category.title,
                    suggestion = rule.suggestion ?: rule.category.suggestion,
                    raw = raw,
                )
            }
        }
        // ServiceDiagnostics 的摘要形如「<阶段>失败 · <异常类型>」，内容关键词都没命中时
        // 说明是服务内部阶段性失败，兜底归入核心类。
        if ("失败 ·" in lower) return result(ConnectionErrorCategory.Core, raw)
        return result(ConnectionErrorCategory.Unknown, raw)
    }

    private fun result(category: ConnectionErrorCategory, raw: String?) =
        ClassifiedConnectionError(category, category.title, category.suggestion, raw)
}
