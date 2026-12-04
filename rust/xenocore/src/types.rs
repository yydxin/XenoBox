//! 中立数据结构，与 Kotlin 侧 io.xenobox.android.fmt.bridge.ParsedProfile 一一对应。
//!
//! 约定与 Kotlin 侧相同：字段全部 Option，None 表示链接中未提供，
//! 默认值由上层（Kotlin Bean.initializeDefaultValues）负责，不在这里套。
//! serde 派生是为了对拍测试时能把双实现输出序列化成 JSON 逐字段比对。

use serde::{Deserialize, Serialize};

/// 对应 Kotlin ParsedProfile.Shadowsocks / ShadowsocksBean。
#[derive(Debug, Clone, Default, PartialEq, uniffi::Record, Serialize, Deserialize)]
pub struct ShadowsocksProfile {
    pub name: Option<String>,
    pub server_address: Option<String>,
    pub server_port: Option<i32>,
    pub method: Option<String>,
    pub password: Option<String>,
    /// 完整插件串，如 "obfs-local;obfs=http"。
    pub plugin: Option<String>,
    /// ShadowsocksBean.sUoT（UniFFI 会把 s_uo_t 映射成 Kotlin 的 sUoT）。
    pub s_uo_t: Option<bool>,
}

/// 对应 Kotlin ParsedProfile.Vless / VMessBean 的 VLESS 形态（alterId == -1）。
#[derive(Debug, Clone, Default, PartialEq, uniffi::Record, Serialize, Deserialize)]
pub struct VlessProfile {
    pub name: Option<String>,
    pub server_address: Option<String>,
    pub server_port: Option<i32>,
    pub uuid: Option<String>,
    /// 对应 StandardV2RayBean.encryption（VLESS 时存 flow）。
    pub flow: Option<String>,
    /// 传输类型 tcp/ws/http/grpc/httpupgrade/quic。
    /// r#type 让 UniFFI/serde 两侧字段名都落成 "type"，与 Kotlin ParsedProfile.type 对齐。
    pub r#type: Option<String>,
    pub host: Option<String>,
    /// grpc 时为 serviceName。
    pub path: Option<String>,
    /// 已归一化：reality 在解析时改写为 "tls"，公钥/短 ID 另存 reality_* 字段。
    pub security: Option<String>,
    pub sni: Option<String>,
    pub alpn: Option<String>,
    /// 链接参数 fp。
    pub utls_fingerprint: Option<String>,
    pub allow_insecure: Option<bool>,
    /// 链接参数 pbk。
    pub reality_pub_key: Option<String>,
    /// 链接参数 sid。
    pub reality_short_id: Option<String>,
    /// 链接参数 ed。
    pub ws_max_early_data: Option<i32>,
    /// 链接参数 eh。
    pub early_data_header_name: Option<String>,
    /// 链接参数 cert。
    pub certificates: Option<String>,
    pub enable_ech: Option<bool>,
    pub ech_config: Option<String>,
    pub enable_mux: Option<bool>,
    pub mux_padding: Option<bool>,
    pub mux_type: Option<i32>,
    pub mux_concurrency: Option<i32>,
    /// 1 = packet，2 = xudp。
    pub packet_encoding: Option<i32>,
}

/// 对应 Kotlin 的 sealed interface ParsedProfile。
#[derive(Debug, Clone, PartialEq, uniffi::Enum, Serialize, Deserialize)]
pub enum ParsedProfile {
    Shadowsocks(ShadowsocksProfile),
    Vless(VlessProfile),
}

/// 解析错误。UniFFI 会把它映射成 Kotlin 侧的密封异常类。
#[derive(Debug, Clone, uniffi::Error)]
pub enum ParseError {
    /// 链接本身不合法（URL 解析失败、端口非法等）。
    InvalidLink { message: String },
    /// parse_link 收到未支持的 scheme。
    UnsupportedScheme { scheme: String },
    /// 链接中的 Base64 段解码失败。
    InvalidBase64 { message: String },
}

impl std::fmt::Display for ParseError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            ParseError::InvalidLink { message } => write!(f, "invalid link: {message}"),
            ParseError::UnsupportedScheme { scheme } => {
                write!(f, "unsupported scheme: {scheme}")
            }
            ParseError::InvalidBase64 { message } => write!(f, "invalid base64: {message}"),
        }
    }
}

impl std::error::Error for ParseError {}
