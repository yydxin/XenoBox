package io.xenobox.android.fmt.bridge

/**
 * 分享链接解析器的统一接口。
 *
 * 设计意图：接口先行，实现可换。
 * - 默认实现是 [KotlinLinkParser] 家族，包装现有
 *   io.nekohasekai.sagernet.fmt 下的解析函数，行为与现状完全一致；
 * - 未来的 Rust 实现（rust/xenocore，UniFFI 生成绑定）只需实现本接口，
 *   通过 [ParserRegistry.replacing] 按 scheme 替换进来；
 * - Rust 实现若对拍不一致或出问题，撤下替换即回到 Kotlin 实现，
 *   现有调用路径（parseProxies 等）不受影响。
 *
 * 实现要求：
 * - [parse] 输入是单条完整链接（已按行/空格切分好），失败时抛异常
 *   （IllegalStateException / IllegalArgumentException 均可），
 *   与现有解析函数抛 error(...) 的习惯一致，由调用方 runCatching 兜底；
 * - [parse] 返回的 [ParsedProfile] 只填链接中实际出现的内容，
 *   缺省项留 null，不要在这里套 Bean 的默认值；
 * - [buildUri] 是 [parse] 的逆操作，输出应能被 [parse] 重新解析。
 */
interface LinkParser {

    /** 本解析器负责的 scheme 集合（小写，不带 "://"），如 setOf("ss")。 */
    val schemes: Set<String>

    /** 解析一条链接。失败抛异常。 */
    fun parse(link: String): ParsedProfile

    /** 把中立结构导出为链接。[profile] 的类型必须与本解析器对应。 */
    fun buildUri(profile: ParsedProfile): String

    /** 本解析器是否处理该链接（默认按 scheme 前缀判断）。 */
    fun supports(link: String): Boolean {
        val scheme = link.substringBefore("://", missingDelimiterValue = "")
        return scheme.isNotEmpty() && scheme.lowercase() in schemes
    }
}
