//! xenocore — XenoBox 的 Rust 辅助核心（第一期：分享链接解析）。
//!
//! 定位：叶子模块。它实现 Kotlin 侧 io.xenobox.android.fmt.bridge.LinkParser
//! 接口背后的 SS / VLESS 解析纯逻辑，经 UniFFI 生成 Kotlin 绑定后，
//! 可按 scheme 替换 ParserRegistry 中的 Kotlin 默认实现；
//! 对拍不一致时撤下替换即可回退，不影响主流程。
//!
//! 接口风格：字符串进、结构出（粗粒度调用，避免高频跨 FFI 边界）。

mod ss;
mod types;
mod util;
mod vless;

pub use ss::{build_shadowsocks_uri, parse_shadowsocks};
pub use types::{ParseError, ParsedProfile, ShadowsocksProfile, VlessProfile};
pub use vless::{build_vless_uri, parse_vless};

uniffi::setup_scaffolding!();

/// 按 scheme 路由解析一条链接，对齐 Kotlin ParserRegistry.parse 的入口语义。
#[uniffi::export]
pub fn parse_link(link: String) -> Result<ParsedProfile, ParseError> {
    let scheme = link
        .split("://")
        .next()
        .unwrap_or("")
        .to_lowercase();
    match scheme.as_str() {
        "ss" => parse_shadowsocks(link).map(ParsedProfile::Shadowsocks),
        "vless" => parse_vless(link).map(ParsedProfile::Vless),
        _ => Err(ParseError::UnsupportedScheme { scheme }),
    }
}

/// 把中立结构导出为链接，对齐 Kotlin ParserRegistry.buildUri。
#[uniffi::export]
pub fn build_uri(profile: ParsedProfile) -> Result<String, ParseError> {
    match profile {
        ParsedProfile::Shadowsocks(profile) => build_shadowsocks_uri(profile),
        ParsedProfile::Vless(profile) => build_vless_uri(profile),
    }
}
