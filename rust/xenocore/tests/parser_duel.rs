//! SS/VLESS 解析双实现对拍（Rust 侧）。
//!
//! 与 Kotlin 侧 app/src/test/java/io/xenobox/android/fmt/bridge/ParserDuelTest.kt
//! 读同一份夹具 tests/fixtures/links.json：逐条 parse_link 后把结果拍平成
//! 「字段名（Kotlin ParsedProfile 的 camelCase 名）-> 值」的表，与夹具里的
//! expected 精确比对（expected 只列解析器实际会设置的字段，其余字段必须为 None）。
//!
//! 共同归一化约定（两侧一致）：
//! - name 为空串视同未提供：Kotlin 经 OkHttp 解析无 fragment 的链接时 name 为 ""，
//!   Rust 为 None；下游 initializeDefaultValues 本就把 null 补成 ""，两者等价。
//!
//! 说明：本 crate 没有 serde_json 依赖（只有 serde），集成测试不能改 Cargo.toml
//! 引入 dev-dependency，因此这里自带一个够用的极小 JSON 解析器，只服务本测试。

use std::collections::BTreeMap;
use std::fs;
use std::path::PathBuf;

use xenocore::{parse_link, ParsedProfile, ShadowsocksProfile, VlessProfile};

// ---------------------------------------------------------------------------
// 极小 JSON 解析器（对象/数组/字符串/整数/浮点/布尔/null，字符串支持全部转义）
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq)]
enum Json {
    Null,
    Bool(bool),
    Int(i64),
    Float(f64),
    Str(String),
    Array(Vec<Json>),
    Object(Vec<(String, Json)>),
}

impl Json {
    fn get(&self, key: &str) -> Option<&Json> {
        match self {
            Json::Object(entries) => entries.iter().find(|(k, _)| k == key).map(|(_, v)| v),
            _ => None,
        }
    }

    fn as_str(&self) -> Option<&str> {
        match self {
            Json::Str(s) => Some(s),
            _ => None,
        }
    }

    /// 转成字段表；顺手做数值归一化（整数值的浮点转回整数）。
    fn as_field_map(&self) -> BTreeMap<String, Json> {
        let mut map = BTreeMap::new();
        if let Json::Object(entries) = self {
            for (key, value) in entries {
                let value = match value {
                    Json::Float(f) if f.fract() == 0.0 && f.is_finite() => Json::Int(*f as i64),
                    other => other.clone(),
                };
                map.insert(key.clone(), value);
            }
        }
        map
    }
}

struct JsonParser<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> JsonParser<'a> {
    fn new(text: &'a str) -> Self {
        JsonParser {
            bytes: text.as_bytes(),
            pos: 0,
        }
    }

    fn parse(&mut self) -> Json {
        let value = self.parse_value();
        self.skip_ws();
        assert_eq!(self.pos, self.bytes.len(), "trailing characters in JSON");
        value
    }

    fn skip_ws(&mut self) {
        while self.pos < self.bytes.len()
            && matches!(self.bytes[self.pos], b' ' | b'\t' | b'\n' | b'\r')
        {
            self.pos += 1;
        }
    }

    fn peek(&mut self) -> u8 {
        self.skip_ws();
        *self.bytes.get(self.pos).expect("unexpected end of JSON")
    }

    fn expect(&mut self, byte: u8) {
        assert_eq!(self.peek(), byte, "expected '{}' in JSON", byte as char);
        self.pos += 1;
    }

    fn parse_value(&mut self) -> Json {
        match self.peek() {
            b'{' => self.parse_object(),
            b'[' => self.parse_array(),
            b'"' => Json::Str(self.parse_string()),
            b't' => {
                self.parse_literal("true");
                Json::Bool(true)
            }
            b'f' => {
                self.parse_literal("false");
                Json::Bool(false)
            }
            b'n' => {
                self.parse_literal("null");
                Json::Null
            }
            _ => self.parse_number(),
        }
    }

    fn parse_literal(&mut self, literal: &str) {
        self.skip_ws();
        assert!(
            self.bytes[self.pos..].starts_with(literal.as_bytes()),
            "invalid JSON literal at {}",
            self.pos
        );
        self.pos += literal.len();
    }

    fn parse_object(&mut self) -> Json {
        self.expect(b'{');
        let mut entries = Vec::new();
        if self.peek() == b'}' {
            self.pos += 1;
            return Json::Object(entries);
        }
        loop {
            let key = self.parse_string();
            self.expect(b':');
            let value = self.parse_value();
            entries.push((key, value));
            match self.peek() {
                b',' => self.pos += 1,
                b'}' => {
                    self.pos += 1;
                    return Json::Object(entries);
                }
                other => panic!("expected ',' or '}}' in object, got '{}'", other as char),
            }
        }
    }

    fn parse_array(&mut self) -> Json {
        self.expect(b'[');
        let mut items = Vec::new();
        if self.peek() == b']' {
            self.pos += 1;
            return Json::Array(items);
        }
        loop {
            items.push(self.parse_value());
            match self.peek() {
                b',' => self.pos += 1,
                b']' => {
                    self.pos += 1;
                    return Json::Array(items);
                }
                other => panic!("expected ',' or ']' in array, got '{}'", other as char),
            }
        }
    }

    fn parse_string(&mut self) -> String {
        self.expect(b'"');
        let mut out = String::new();
        loop {
            let byte = *self.bytes.get(self.pos).expect("unterminated string");
            self.pos += 1;
            match byte {
                b'"' => return out,
                b'\\' => {
                    let esc = *self.bytes.get(self.pos).expect("unterminated escape");
                    self.pos += 1;
                    match esc {
                        b'"' => out.push('"'),
                        b'\\' => out.push('\\'),
                        b'/' => out.push('/'),
                        b'b' => out.push('\u{0008}'),
                        b'f' => out.push('\u{000C}'),
                        b'n' => out.push('\n'),
                        b'r' => out.push('\r'),
                        b't' => out.push('\t'),
                        b'u' => {
                            let hi = self.parse_hex4();
                            if (0xD800..0xDC00).contains(&hi) {
                                // 高位代理项：期望紧跟一个低位代理项转义
                                assert_eq!(self.bytes[self.pos], b'\\');
                                assert_eq!(self.bytes[self.pos + 1], b'u');
                                self.pos += 2;
                                let lo = self.parse_hex4();
                                let c = 0x10000 + ((hi - 0xD800) << 10) + (lo - 0xDC00);
                                out.push(char::from_u32(c).expect("invalid surrogate pair"));
                            } else {
                                out.push(char::from_u32(hi).expect("invalid \\u escape"));
                            }
                        }
                        other => panic!("invalid escape '\\{}'", other as char),
                    }
                }
                _ => {
                    // 多字节 UTF-8：把本字节所属的完整序列一起拷贝
                    let start = self.pos - 1;
                    let len = utf8_len(byte);
                    let end = start + len;
                    out.push_str(
                        std::str::from_utf8(&self.bytes[start..end])
                            .expect("invalid UTF-8 in string"),
                    );
                    self.pos = end;
                }
            }
        }
    }

    fn parse_hex4(&mut self) -> u32 {
        let text = std::str::from_utf8(&self.bytes[self.pos..self.pos + 4]).expect("bad \\u");
        self.pos += 4;
        u32::from_str_radix(text, 16).expect("bad \\u hex")
    }

    fn parse_number(&mut self) -> Json {
        self.skip_ws();
        let start = self.pos;
        while self.pos < self.bytes.len()
            && matches!(self.bytes[self.pos], b'0'..=b'9' | b'-' | b'+' | b'.' | b'e' | b'E')
        {
            self.pos += 1;
        }
        let text = std::str::from_utf8(&self.bytes[start..self.pos]).expect("bad number");
        if let Ok(int) = text.parse::<i64>() {
            Json::Int(int)
        } else {
            Json::Float(text.parse::<f64>().expect("bad number"))
        }
    }
}

fn utf8_len(first: u8) -> usize {
    if first < 0x80 {
        1
    } else if first >> 5 == 0b110 {
        2
    } else if first >> 4 == 0b1110 {
        3
    } else {
        4
    }
}

// ---------------------------------------------------------------------------
// 解析结果拍平（字段名用 Kotlin ParsedProfile 的 camelCase 名）
// ---------------------------------------------------------------------------

fn put_str(map: &mut BTreeMap<String, Json>, key: &str, value: &Option<String>) {
    if let Some(value) = value {
        map.insert(key.to_string(), Json::Str(value.clone()));
    }
}

fn put_int(map: &mut BTreeMap<String, Json>, key: &str, value: &Option<i32>) {
    if let Some(value) = value {
        map.insert(key.to_string(), Json::Int(*value as i64));
    }
}

fn put_bool(map: &mut BTreeMap<String, Json>, key: &str, value: &Option<bool>) {
    if let Some(value) = value {
        map.insert(key.to_string(), Json::Bool(*value));
    }
}

fn ss_fields(profile: &ShadowsocksProfile) -> BTreeMap<String, Json> {
    let mut map = BTreeMap::new();
    put_str(&mut map, "name", &profile.name);
    put_str(&mut map, "serverAddress", &profile.server_address);
    put_int(&mut map, "serverPort", &profile.server_port);
    put_str(&mut map, "method", &profile.method);
    put_str(&mut map, "password", &profile.password);
    put_str(&mut map, "plugin", &profile.plugin);
    put_bool(&mut map, "sUoT", &profile.s_uo_t);
    map
}

fn vless_fields(profile: &VlessProfile) -> BTreeMap<String, Json> {
    let mut map = BTreeMap::new();
    put_str(&mut map, "name", &profile.name);
    put_str(&mut map, "serverAddress", &profile.server_address);
    put_int(&mut map, "serverPort", &profile.server_port);
    put_str(&mut map, "uuid", &profile.uuid);
    put_str(&mut map, "flow", &profile.flow);
    put_str(&mut map, "type", &profile.r#type);
    put_str(&mut map, "host", &profile.host);
    put_str(&mut map, "path", &profile.path);
    put_str(&mut map, "security", &profile.security);
    put_str(&mut map, "sni", &profile.sni);
    put_str(&mut map, "alpn", &profile.alpn);
    put_str(&mut map, "utlsFingerprint", &profile.utls_fingerprint);
    put_bool(&mut map, "allowInsecure", &profile.allow_insecure);
    put_str(&mut map, "realityPubKey", &profile.reality_pub_key);
    put_str(&mut map, "realityShortId", &profile.reality_short_id);
    put_int(&mut map, "wsMaxEarlyData", &profile.ws_max_early_data);
    put_str(&mut map, "earlyDataHeaderName", &profile.early_data_header_name);
    put_str(&mut map, "certificates", &profile.certificates);
    put_bool(&mut map, "enableECH", &profile.enable_ech);
    put_str(&mut map, "echConfig", &profile.ech_config);
    put_bool(&mut map, "enableMux", &profile.enable_mux);
    put_bool(&mut map, "muxPadding", &profile.mux_padding);
    put_int(&mut map, "muxType", &profile.mux_type);
    put_int(&mut map, "muxConcurrency", &profile.mux_concurrency);
    put_int(&mut map, "packetEncoding", &profile.packet_encoding);
    map
}

/// 两侧共同的归一化：丢掉 null；name 为空串视同未提供。
fn normalize(mut map: BTreeMap<String, Json>) -> BTreeMap<String, Json> {
    map.retain(|_, value| *value != Json::Null);
    if matches!(map.get("name"), Some(Json::Str(name)) if name.is_empty()) {
        map.remove("name");
    }
    map
}

// ---------------------------------------------------------------------------
// 测试本体
// ---------------------------------------------------------------------------

fn load_fixtures() -> Vec<(String, String, BTreeMap<String, Json>)> {
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("tests")
        .join("fixtures")
        .join("links.json");
    let text = fs::read_to_string(&path)
        .unwrap_or_else(|e| panic!("cannot read fixtures {}: {e}", path.display()));
    let root = JsonParser::new(&text).parse();
    let fixtures = match root.get("fixtures") {
        Some(Json::Array(items)) => items,
        _ => panic!("fixtures file has no 'fixtures' array"),
    };
    fixtures
        .iter()
        .map(|fixture| {
            let id = fixture
                .get("id")
                .and_then(Json::as_str)
                .expect("fixture without id")
                .to_string();
            let link = fixture
                .get("link")
                .and_then(Json::as_str)
                .expect("fixture without link")
                .to_string();
            let expected = fixture
                .get("expected")
                .expect("fixture without expected")
                .as_field_map();
            (id, link, expected)
        })
        .collect()
}

#[test]
fn fixtures_are_well_formed() {
    let fixtures = load_fixtures();
    assert!(
        fixtures.len() >= 14,
        "expected at least 14 fixtures, got {}",
        fixtures.len()
    );
    let mut ids: Vec<&String> = fixtures.iter().map(|(id, _, _)| id).collect();
    ids.sort();
    ids.dedup();
    assert_eq!(ids.len(), fixtures.len(), "fixture ids must be unique");
}

#[test]
fn rust_parser_matches_shared_fixtures() {
    for (id, link, expected) in load_fixtures() {
        let profile = parse_link(link.clone())
            .unwrap_or_else(|e| panic!("fixture {id}: parse_link failed: {e}"));
        let actual = match &profile {
            ParsedProfile::Shadowsocks(profile) => {
                assert!(
                    link.starts_with("ss://"),
                    "fixture {id}: parsed as Shadowsocks but link is not ss"
                );
                ss_fields(profile)
            }
            ParsedProfile::Vless(profile) => {
                assert!(
                    link.starts_with("vless://"),
                    "fixture {id}: parsed as Vless but link is not vless"
                );
                vless_fields(profile)
            }
        };
        assert_eq!(
            normalize(actual),
            normalize(expected),
            "fixture {id} mismatch for link {link}"
        );
    }
}
