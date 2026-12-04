package io.xenobox.android.fmt.bridge

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SS/VLESS 解析双实现对拍（Kotlin 侧）。
 *
 * 与 Rust 侧 rust/xenocore/tests/parser_duel.rs 读同一份夹具
 * （rust/xenocore/tests/fixtures/links.json）：逐条用 [ParserRegistry.default]
 * 解析，把结果拍平成字段表与夹具的 expected 精确比对。expected 只列解析器
 * 实际会设置的字段，其余字段必须为 null——这样任何一侧多设/漏设字段都会红。
 *
 * 夹具定位：Gradle 的 :app:testOssDebugUnitTest 工作目录是 app/ 模块目录，
 * 因此从 user.dir 起逐级向上查找仓库根下的夹具文件（IDE 里直接跑同样适用）；
 * 也可用系统属性 xenobox.fixtures 显式指定路径。
 *
 * 两侧共同的归一化约定：name 为空串视同未提供——OkHttp 解析无 fragment 的
 * 链接时 fragment 为 ""，Rust 侧为 None；下游 initializeDefaultValues 本就
 * 把 null 补成 ""，两者等价。
 *
 * 为什么测试源集里有 android.util.Base64 与 libcore.Libcore 两个桩：
 * 本地 JVM 单测用的是 mockable android.jar（Base64 等方法直接抛 Stub!），
 * 且 Logs 最终调用 Go 原生方法 nekoLogPrintln，桌面 JVM 上跑不了；
 * parseV2Ray 的 Kitsunebi 试探分支对标准 vless 链接必然失败并走 Logs，
 * SS 的 decodeBase64UrlSafe 则依赖 Base64。两个桩只存在于 src/test，
 * 让真实解析代码能在 JVM 上原样跑通，语义见各自文件头注释。
 */
class ParserDuelTest {

    private data class Fixture(
        val id: String,
        val link: String,
        val expected: Map<String, Any?>,
    )

    private fun fixturesFile(): File {
        System.getProperty("xenobox.fixtures")?.takeIf { it.isNotBlank() }?.let { path ->
            val file = File(path)
            if (file.isFile) return file
        }
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var hops = 0
        while (dir != null && hops < 8) {
            val candidate = File(dir, "rust/xenocore/tests/fixtures/links.json")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
            hops++
        }
        throw AssertionError(
            "shared fixtures links.json not found from user.dir=${System.getProperty("user.dir")}"
        )
    }

    private fun loadFixtures(): List<Fixture> {
        val root = JsonParser.parseString(fixturesFile().readText(Charsets.UTF_8)).asJsonObject
        return root.getAsJsonArray("fixtures").map { element ->
            val obj = element.asJsonObject
            Fixture(
                id = obj.get("id").asString,
                link = obj.get("link").asString,
                expected = obj.getAsJsonObject("expected").entrySet()
                    .associate { (key, value) -> key to gsonValue(value) },
            )
        }
    }

    /** 夹具 JSON 的数值统一成 Long（整数时），与 actualMap 的表示对齐。 */
    private fun gsonValue(element: JsonElement): Any? = when {
        element.isJsonNull -> null
        element.isJsonPrimitive && element.asJsonPrimitive.isString -> element.asString
        element.isJsonPrimitive && element.asJsonPrimitive.isBoolean -> element.asBoolean
        element.isJsonPrimitive && element.asJsonPrimitive.isNumber -> {
            val double = element.asDouble
            if (double == Math.floor(double) && !double.isInfinite()) double.toLong() else double
        }
        else -> throw AssertionError("unsupported fixture value: $element")
    }

    private fun actualMap(profile: ParsedProfile): Map<String, Any?> = when (profile) {
        is ParsedProfile.Shadowsocks -> mapOf(
            "name" to profile.name,
            "serverAddress" to profile.serverAddress,
            "serverPort" to profile.serverPort?.toLong(),
            "method" to profile.method,
            "password" to profile.password,
            "plugin" to profile.plugin,
            "sUoT" to profile.sUoT,
        )
        is ParsedProfile.Vless -> mapOf(
            "name" to profile.name,
            "serverAddress" to profile.serverAddress,
            "serverPort" to profile.serverPort?.toLong(),
            "uuid" to profile.uuid,
            "flow" to profile.flow,
            "type" to profile.type,
            "host" to profile.host,
            "path" to profile.path,
            "security" to profile.security,
            "sni" to profile.sni,
            "alpn" to profile.alpn,
            "utlsFingerprint" to profile.utlsFingerprint,
            "allowInsecure" to profile.allowInsecure,
            "realityPubKey" to profile.realityPubKey,
            "realityShortId" to profile.realityShortId,
            "wsMaxEarlyData" to profile.wsMaxEarlyData?.toLong(),
            "earlyDataHeaderName" to profile.earlyDataHeaderName,
            "certificates" to profile.certificates,
            "enableECH" to profile.enableECH,
            "echConfig" to profile.echConfig,
            "enableMux" to profile.enableMux,
            "muxPadding" to profile.muxPadding,
            "muxType" to profile.muxType?.toLong(),
            "muxConcurrency" to profile.muxConcurrency?.toLong(),
            "packetEncoding" to profile.packetEncoding?.toLong(),
        )
    }

    /** 两侧共同的归一化：丢掉 null；name 为空串视同未提供。 */
    private fun normalize(map: Map<String, Any?>): Map<String, Any?> {
        val out = map.filterValues { it != null }.toMutableMap()
        if (out["name"] == "") out.remove("name")
        return out
    }

    @Test
    fun fixturesAreWellFormed() {
        val fixtures = loadFixtures()
        assertTrue("expected at least 14 fixtures, got ${fixtures.size}", fixtures.size >= 14)
        assertEquals(
            "fixture ids must be unique",
            fixtures.size,
            fixtures.map { it.id }.toSet().size,
        )
    }

    @Test
    fun kotlinParserMatchesSharedFixtures() {
        val registry = ParserRegistry.default()
        for (fixture in loadFixtures()) {
            val profile = registry.parse(fixture.link)
            assertEquals(
                "fixture ${fixture.id}: scheme",
                fixture.link.substringBefore("://"),
                profile.scheme,
            )
            assertEquals(
                "fixture ${fixture.id} mismatch for link ${fixture.link}",
                normalize(fixture.expected),
                normalize(actualMap(profile)),
            )
        }
    }
}
