//! 与 Kotlin 侧工具函数对齐的小工具：宽松 Base64、百分号编解码、URL 查询参数。

use std::collections::HashMap;

use base64::{engine::general_purpose, Engine};
use percent_encoding::{utf8_percent_encode, AsciiSet, NON_ALPHANUMERIC};
use url::Url;

use crate::types::ParseError;

/// 只放行 unreserved 字符（A-Za-z0-9-_.~），其余全部百分号编码。
/// 用于手动拼 URI 时的 userinfo 与 fragment。
pub const UNRESERVED_SET: &AsciiSet = &NON_ALPHANUMERIC
    .remove(b'-')
    .remove(b'_')
    .remove(b'.')
    .remove(b'~');

/// url crate 的 host_str() 对 IPv6 返回带方括号形式（如 [2001:db8::1]），
/// 而 Kotlin/OkHttp 侧返回不带方括号的地址；对拍对齐：去掉首尾方括号。
pub fn unbracket_host(host: &str) -> String {
    host.strip_prefix('[')
        .and_then(|h| h.strip_suffix(']'))
        .unwrap_or(host)
        .to_string()
}

pub fn percent_encode(value: &str) -> String {
    utf8_percent_encode(value, UNRESERVED_SET).to_string()
}

pub fn percent_decode(value: &str) -> String {
    percent_encoding::percent_decode_str(value)
        .decode_utf8_lossy()
        .into_owned()
}

/// 对齐 Kotlin Util.b64Decode 的宽松行为：
/// 忽略空白、容忍缺失 padding、URL-safe 与标准字母表都接受。
pub fn b64_decode_flex(input: &str) -> Result<Vec<u8>, ParseError> {
    let cleaned: String = input.chars().filter(|c| !c.is_whitespace()).collect();
    let unpadded = cleaned.trim_end_matches('=');
    if let Ok(bytes) = general_purpose::URL_SAFE_NO_PAD.decode(unpadded) {
        return Ok(bytes);
    }
    // 换回标准字母表再试一次
    let standard: String = unpadded
        .chars()
        .map(|c| match c {
            '-' => '+',
            '_' => '/',
            other => other,
        })
        .collect();
    general_purpose::STANDARD_NO_PAD
        .decode(standard)
        .map_err(|e| ParseError::InvalidBase64 {
            message: e.to_string(),
        })
}

pub fn b64_decode_to_string(input: &str) -> Result<String, ParseError> {
    let bytes = b64_decode_flex(input)?;
    String::from_utf8(bytes).map_err(|e| ParseError::InvalidBase64 {
        message: e.to_string(),
    })
}

/// SIP002 导出用的 URL-safe Base64（无 padding），对齐 Util.b64EncodeUrlSafe 的用途。
pub fn b64_encode_url_safe(data: &[u8]) -> String {
    general_purpose::URL_SAFE_NO_PAD.encode(data)
}

/// 把 Url 的查询参数收成表（值已百分号解码；同名参数取第一个，
/// 对齐 OkHttp HttpUrl.queryParameter 的行为）。
pub fn query_map(url: &Url) -> HashMap<String, String> {
    let mut map = HashMap::new();
    for (key, value) in url.query_pairs() {
        map.entry(key.into_owned()).or_insert(value.into_owned());
    }
    map
}

/// OkHttp 的 port 语义：未写端口时返回 scheme 默认端口（https = 443）。
/// 手工实现已知 scheme 默认端口，不依赖 url crate 的 port_or_known_port
/// （该方法在当前解析到的 url 版本中不存在）。
pub fn port_or_default(url: &Url) -> Option<i32> {
    if let Some(port) = url.port() {
        return Some(port as i32);
    }
    match url.scheme() {
        "http" | "ws" => Some(80),
        "https" | "wss" => Some(443),
        "ftp" => Some(21),
        "gopher" => Some(70),
        _ => None,
    }
}

/// 拼 URI 时的主机部分：IPv6 字面量补方括号。
pub fn host_for_uri(address: &str) -> String {
    if address.contains(':') && !address.starts_with('[') {
        format!("[{address}]")
    } else {
        address.to_string()
    }
}

/// 表单编码一个查询参数值（application/x-www-form-urlencoded）。
pub fn form_encode(value: &str) -> String {
    url::form_urlencoded::byte_serialize(value.as_bytes()).collect()
}
