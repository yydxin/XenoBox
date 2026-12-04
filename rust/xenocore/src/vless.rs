//! VLESS 链接解析/导出，对齐 Kotlin 的
//! io.nekohasekai.sagernet.fmt.v2ray.parseV2Ray 中 vless 的标准格式路径
//! （StandardV2RayBean.parseDuckSoft）与 StandardV2RayBean.toUriVMessVLESSTrojan(false)。
//!
//! 注意：Kotlin parseV2Ray 对 vmess 还会先试 v2rayN / Kitsunebi 格式，
//! 但 vless:// 链接实际都落到标准格式路径，这里只实现标准格式。

use url::Url;

use crate::types::{ParseError, VlessProfile};
use crate::util::{
    form_encode, host_for_uri, percent_decode, percent_encode, port_or_default, query_map,
    unbracket_host,
};

type Params = std::collections::HashMap<String, String>;

fn param<'a>(params: &'a Params, key: &str) -> Option<&'a str> {
    params.get(key).map(|s| s.as_str())
}

fn is_blank(value: Option<&str>) -> bool {
    value.map(|v| v.trim().is_empty()).unwrap_or(true)
}

/// 解析 vless:// 链接（DuckSoft 标准格式）。
#[uniffi::export]
pub fn parse_vless(link: String) -> Result<VlessProfile, ParseError> {
    let link = link.trim();
    let rest = link
        .strip_prefix("vless://")
        .ok_or_else(|| ParseError::InvalidLink {
            message: format!("not a vless link: {link}"),
        })?;
    let url = Url::parse(&format!("https://{rest}")).map_err(|e| ParseError::InvalidLink {
        message: format!("invalid vless link {link}: {e}"),
    })?;
    let params = query_map(&url);

    let mut profile = VlessProfile {
        name: url.fragment().map(percent_decode),
        server_address: url.host_str().map(unbracket_host),
        server_port: port_or_default(&url),
        uuid: Some(percent_decode(url.username())),
        ..Default::default()
    };

    // 非 ducksoft 路径段：/seg1/seg2 -> "seg1/seg2"（对齐 OkHttp pathSegments 拼接）
    let segments: Vec<String> = url
        .path_segments()
        .map(|it| it.map(percent_decode).collect())
        .unwrap_or_default();
    if segments.len() > 1 || segments.first().map(|s| !s.is_empty()).unwrap_or(false) {
        profile.path = Some(segments.join("/"));
    }

    // type：缺省 tcp；h2 与 headerType=http 都归一成 http
    let mut network = param(&params, "type").unwrap_or("tcp").to_string();
    if network == "h2" || param(&params, "headerType") == Some("http") {
        network = "http".to_string();
    }
    profile.r#type = Some(network.clone());

    // security：vless 缺省 none（trojan 才是 tls，这里不涉及）
    let mut security = param(&params, "security").unwrap_or("").to_string();
    if security.trim().is_empty() {
        security = "none".to_string();
    }

    if security == "tls" || security == "reality" {
        security = "tls".to_string();
        if let Some(value) = param(&params, "allowInsecure") {
            profile.allow_insecure = Some(value == "1" || value == "true");
        }
        if let Some(value) = param(&params, "sni") {
            profile.sni = Some(value.to_string());
        }
        if let Some(host) = param(&params, "host") {
            if is_blank(profile.sni.as_deref()) {
                profile.sni = Some(host.to_string());
            }
        }
        if let Some(value) = param(&params, "alpn") {
            profile.alpn = Some(value.to_string());
        }
        if let Some(value) = param(&params, "cert") {
            profile.certificates = Some(value.to_string());
        }
        if let Some(value) = param(&params, "pbk") {
            profile.reality_pub_key = Some(value.to_string());
        }
        if let Some(value) = param(&params, "sid") {
            profile.reality_short_id = Some(value.to_string());
        }
    }
    profile.security = Some(security);

    match network.as_str() {
        "http" | "httpupgrade" => {
            if let Some(value) = param(&params, "host") {
                profile.host = Some(value.to_string());
            }
            if let Some(value) = param(&params, "path") {
                profile.path = Some(value.to_string());
            }
        }
        "ws" => {
            if let Some(value) = param(&params, "host") {
                profile.host = Some(value.to_string());
            }
            if let Some(value) = param(&params, "path") {
                profile.path = Some(value.to_string());
            }
            if let Some(ed) = param(&params, "ed") {
                profile.ws_max_early_data =
                    Some(ed.parse::<i32>().map_err(|_| ParseError::InvalidLink {
                        message: format!("invalid ed value: {ed}"),
                    })?);
                if let Some(eh) = param(&params, "eh") {
                    profile.early_data_header_name = Some(eh.to_string());
                }
            }
        }
        "grpc" => {
            if let Some(value) = param(&params, "serviceName") {
                profile.path = Some(value.to_string());
            }
        }
        _ => {}
    }

    if let Some(value) = param(&params, "packetEncoding") {
        profile.packet_encoding = match value {
            "packet" => Some(1),
            "xudp" => Some(2),
            _ => None,
        };
    }

    if let Some(value) = param(&params, "flow") {
        profile.flow = Some(value.strip_suffix("-udp443").unwrap_or(value).to_string());
    }

    if let Some(value) = param(&params, "fp") {
        profile.utls_fingerprint = Some(value.to_string());
    }

    Ok(profile)
}

/// 有序参数表的小工具，对齐 OkHttp HttpUrl.Builder 的 add/set 语义。
struct ParamList(Vec<(String, String)>);

impl ParamList {
    fn new() -> Self {
        ParamList(Vec::new())
    }
    fn add(&mut self, key: &str, value: &str) {
        self.0.push((key.to_string(), value.to_string()));
    }
    fn set(&mut self, key: &str, value: &str) {
        self.0.retain(|(k, _)| k != key);
        self.add(key, value);
    }
    fn render(&self) -> String {
        self.0
            .iter()
            .map(|(k, v)| format!("{}={}", form_encode(k), form_encode(v)))
            .collect::<Vec<_>>()
            .join("&")
    }
}

fn non_blank(value: &Option<String>) -> Option<&str> {
    value.as_deref().filter(|v| !v.is_empty())
}

/// 导出 vless:// 链接，对齐 Kotlin toUriVMessVLESSTrojan(isTrojan = false)。
#[uniffi::export]
pub fn build_vless_uri(profile: VlessProfile) -> Result<String, ParseError> {
    let address = profile.server_address.clone().unwrap_or_default();
    let port = profile.server_port.unwrap_or_default();
    let network = profile.r#type.clone().unwrap_or_else(|| "tcp".to_string());
    let security = profile.security.clone().unwrap_or_default();

    let mut params = ParamList::new();
    params.add("type", &network);

    // VLESS 固定 encryption=none；flow 即 Bean.encryption，"auto" 时不写
    params.add("encryption", "none");
    if let Some(flow) = &profile.flow {
        if flow != "auto" {
            params.add("flow", flow);
        }
    }

    match network.as_str() {
        "ws" | "http" | "httpupgrade" => {
            if let Some(host) = non_blank(&profile.host) {
                params.add("host", host);
            }
            if let Some(path) = non_blank(&profile.path) {
                params.add("path", path);
            }
            if network == "ws" {
                if let Some(ed) = profile.ws_max_early_data {
                    if ed > 0 {
                        params.add("ed", &ed.to_string());
                        if let Some(eh) = non_blank(&profile.early_data_header_name) {
                            params.add("eh", eh);
                        }
                    }
                }
            } else if network == "http" && security != "tls" {
                // 对齐 Kotlin：http 且非 TLS 时导出成 tcp + headerType=http
                params.set("type", "tcp");
                params.add("headerType", "http");
            }
        }
        "grpc" => {
            if let Some(path) = non_blank(&profile.path) {
                params.set("serviceName", path);
            }
        }
        _ => {}
    }

    if !security.is_empty() && security != "none" {
        params.add("security", &security);
        if security == "tls" {
            if let Some(sni) = non_blank(&profile.sni) {
                params.add("sni", sni);
            }
            if let Some(alpn) = non_blank(&profile.alpn) {
                params.add("alpn", &alpn.replace('\n', ","));
            }
            if let Some(cert) = non_blank(&profile.certificates) {
                params.add("cert", cert);
            }
            if profile.allow_insecure == Some(true) {
                params.add("allowInsecure", "1");
            }
            if let Some(fp) = non_blank(&profile.utls_fingerprint) {
                params.add("fp", fp);
            }
            if let Some(pbk) = non_blank(&profile.reality_pub_key) {
                params.set("security", "reality");
                params.add("pbk", pbk);
                params.add(
                    "sid",
                    profile.reality_short_id.as_deref().unwrap_or_default(),
                );
            }
        }
    }

    match profile.packet_encoding {
        Some(1) => params.add("packetEncoding", "packetaddr"),
        Some(2) => params.add("packetEncoding", "xudp"),
        _ => {}
    }

    let mut uri = format!(
        "vless://{}@{}:{}?{}",
        percent_encode(profile.uuid.as_deref().unwrap_or_default()),
        host_for_uri(&address),
        port,
        params.render()
    );

    if let Some(name) = non_blank(&profile.name) {
        uri.push('#');
        uri.push_str(&percent_encode(name));
    }

    Ok(uri)
}
