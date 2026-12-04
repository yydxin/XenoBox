//! Shadowsocks 链接解析/导出，逐分支对齐 Kotlin 的
//! io.nekohasekai.sagernet.fmt.shadowsocks.parseShadowsocks 与 ShadowsocksBean.toUri。

use url::Url;

use crate::types::{ParseError, ShadowsocksProfile};
use crate::util::{
    b64_decode_to_string, b64_encode_url_safe, form_encode, host_for_uri, percent_decode,
    percent_encode, port_or_default, query_map, unbracket_host,
};

/// 对齐 Kotlin ShadowsocksBean.fixPluginName()。
fn fix_plugin_name(plugin: &mut String) {
    if plugin.starts_with("simple-obfs") {
        *plugin = plugin.replacen("simple-obfs", "obfs-local", 1);
    }
}

fn parse_url(url_str: &str, original: &str) -> Result<Url, ParseError> {
    Url::parse(url_str).map_err(|e| ParseError::InvalidLink {
        message: format!("invalid ss link {original}: {e}"),
    })
}

/// 解析 ss:// 链接（SIP002 / ss-android 风格与 v2rayN 风格）。
#[uniffi::export]
pub fn parse_shadowsocks(link: String) -> Result<ShadowsocksProfile, ParseError> {
    let link = link.trim();
    // 对齐 Kotlin：url.substringBefore("#").contains("@") 区分两种风格
    let before_fragment = link.split('#').next().unwrap_or("");
    if before_fragment.contains('@') {
        parse_sip002(link)
    } else {
        parse_v2rayn(link)
    }
}

fn parse_sip002(link: &str) -> Result<ShadowsocksProfile, ParseError> {
    let rest = link.strip_prefix("ss://").unwrap_or(link);
    let mut url = parse_url(&format!("https://{rest}"), link)?;

    // fragment（备注名）取自原始链接，OkHttp 的 fragment 是已解码的，这里手动解码
    let name = link
        .split_once('#')
        .map(|(_, fragment)| percent_decode(fragment));

    let mut username_decoded = percent_decode(url.username());

    if username_decoded.is_empty() {
        // justmysocks 的畸形链接：整个主体是 Base64，解开后才是真正的 URL
        let body = rest.split('#').next().unwrap_or("");
        let decoded = b64_decode_to_string(body)?;
        url = parse_url(&format!("https://{decoded}"), link)?;
        username_decoded = percent_decode(url.username());
    }

    let mut profile = ShadowsocksProfile {
        name,
        server_address: url.host_str().map(unbracket_host),
        server_port: port_or_default(&url),
        ..Default::default()
    };

    let password_decoded = url.password().map(percent_decode).unwrap_or_default();
    let params = query_map(&url);
    let mut plugin = params.get("plugin").cloned().unwrap_or_default();

    if !password_decoded.is_empty() {
        // userinfo 是明文 method:password
        profile.method = Some(username_decoded);
        profile.password = Some(password_decoded);
    } else {
        // userinfo 是 Base64(method:password)
        let method_and_password = b64_decode_to_string(url.username())?;
        match method_and_password.split_once(':') {
            Some((method, password)) => {
                profile.method = Some(method.to_string());
                profile.password = Some(password.to_string());
            }
            None => {
                // 对齐 Kotlin substringBefore/substringAfter 在无分隔符时都返回全串
                profile.method = Some(method_and_password.clone());
                profile.password = Some(method_and_password);
            }
        }
    }

    fix_plugin_name(&mut plugin);
    profile.plugin = Some(plugin);

    Ok(profile)
}

fn parse_v2rayn(link: &str) -> Result<ShadowsocksProfile, ParseError> {
    let rest = link.strip_prefix("ss://").unwrap_or(link);
    let body = rest.split('#').next().unwrap_or("");
    let decoded = b64_decode_to_string(body)?;
    let url = parse_url(&format!("https://{decoded}"), link)?;

    let mut profile = ShadowsocksProfile {
        server_address: url.host_str().map(unbracket_host),
        server_port: port_or_default(&url),
        method: Some(percent_decode(url.username())),
        password: Some(url.password().map(percent_decode).unwrap_or_default()),
        plugin: Some(String::new()),
        ..Default::default()
    };

    // 备注名：# 后片段百分号解码，非空白才采用（对齐 Kotlin unUrlSafe + isNotBlank）
    if let Some((_, remarks_raw)) = link.split_once('#') {
        let remarks = percent_decode(remarks_raw);
        if !remarks.trim().is_empty() {
            profile.name = Some(remarks);
        }
    }

    Ok(profile)
}

/// 导出 ss:// 链接，对齐 Kotlin ShadowsocksBean.toUri（SIP002 风格）。
#[uniffi::export]
pub fn build_shadowsocks_uri(profile: ShadowsocksProfile) -> Result<String, ParseError> {
    let address = profile.server_address.clone().unwrap_or_default();
    let port = profile.server_port.unwrap_or_default();
    let userinfo = b64_encode_url_safe(
        format!(
            "{}:{}",
            profile.method.as_deref().unwrap_or_default(),
            profile.password.as_deref().unwrap_or_default()
        )
        .as_bytes(),
    );

    let mut uri = format!(
        "ss://{}@{}:{}",
        userinfo,
        host_for_uri(&address),
        port
    );

    if let Some(plugin) = &profile.plugin {
        if !plugin.is_empty() {
            uri.push_str("?plugin=");
            uri.push_str(&form_encode(plugin));
        }
    }

    if let Some(name) = &profile.name {
        if !name.is_empty() {
            uri.push('#');
            uri.push_str(&percent_encode(name));
        }
    }

    Ok(uri)
}
