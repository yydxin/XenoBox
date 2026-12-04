package io.xenobox.android.fmt.bridge

/**
 * 按 scheme 路由的解析器注册表。
 *
 * 不可变：构造时传入解析器列表，后注册的同 scheme 解析器覆盖先注册的；
 * [replacing] 返回新注册表，不改动原表——这是将来接入 Rust 实现的切换点：
 *
 * ```
 * val registry = ParserRegistry.default()
 *     .replacing(RustShadowsocksParser())   // 对拍通过后逐个 scheme 替换
 * ```
 *
 * 注意：本注册表目前只覆盖 ss 与 vless（Rust 迁移的第一批）。
 * 现有 io.nekohasekai.sagernet.ktx.parseProxies 的分发逻辑保持不变，
 * 其他协议仍走原路径；后续阶段再决定是否把调用点切到注册表。
 */
class ParserRegistry(parsers: List<LinkParser>) {

    private val byScheme: Map<String, LinkParser> = buildMap {
        for (parser in parsers) {
            for (scheme in parser.schemes) {
                put(scheme.lowercase(), parser)
            }
        }
    }

    /** 已注册的全部 scheme。 */
    val schemes: Set<String> get() = byScheme.keys

    fun supports(link: String): Boolean = parserFor(link) != null

    /** 找到处理该链接的解析器，没有返回 null。 */
    fun parserFor(link: String): LinkParser? {
        val scheme = link.substringBefore("://", missingDelimiterValue = "")
        if (scheme.isEmpty()) return null
        return byScheme[scheme.lowercase()]
    }

    /**
     * 解析一条链接。
     * @throws IllegalArgumentException 没有解析器认领该 scheme
     * @throws Exception 解析器自身的解析失败原样抛出
     */
    fun parse(link: String): ParsedProfile {
        val parser = parserFor(link)
            ?: throw IllegalArgumentException("no parser registered for link: $link")
        return parser.parse(link)
    }

    /** 解析一条链接，不支持或失败返回 null（对齐 parseProxies 里 runCatching 吞错的用法）。 */
    fun parseOrNull(link: String): ParsedProfile? =
        runCatching { parse(link) }.getOrNull()

    /** 按 [ParsedProfile.scheme] 路由导出链接。 */
    fun buildUri(profile: ParsedProfile): String {
        val parser = byScheme[profile.scheme.lowercase()]
            ?: throw IllegalArgumentException("no parser registered for scheme: ${profile.scheme}")
        return parser.buildUri(profile)
    }

    /** 返回一个把 [parser] 所辖 scheme 替换（或新增）后的新注册表。 */
    fun replacing(parser: LinkParser): ParserRegistry {
        val kept = byScheme.values.distinct().filter { existing ->
            existing.schemes.none { it.lowercase() in parser.schemes.map(String::lowercase) }
        }
        return ParserRegistry(kept + parser)
    }

    companion object {
        /** 默认注册表：全部走 Kotlin 现有实现。 */
        fun default(): ParserRegistry = ParserRegistry(
            listOf(
                ShadowsocksKotlinParser(),
                VlessKotlinParser(),
            )
        )
    }
}
