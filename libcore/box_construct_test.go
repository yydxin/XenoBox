package libcore

import (
	"fmt"
	"strings"
	"testing"
)

// Regression tests for the 0.2.28 "configuration format error" outage:
// ValidateConfiguration only unmarshals options, which does not catch
// legacy fields that box.New rejects during construction (e.g. the
// removed tun inet4_address/inet6_address fields). These tests build
// full configs shaped like ConfigBuilder's real output and run them
// through box.New via NewSingBoxInstance (construction only, no Start).

const constructDNS = `"dns":{
	"servers":[
		{"type":"local","tag":"dns-local","detour":"direct"},
		{"type":"https","tag":"dns-direct","server":"223.5.5.5","path":"/dns-query","domain_resolver":{"server":"dns-local"},"detour":"direct"},
		{"type":"https","tag":"dns-remote","server":"8.8.8.8","path":"/dns-query","domain_resolver":{"server":"dns-direct"}}
	],
	"rules":[
		{"outbound":["any"],"server":"dns-direct","strategy":"prefer_ipv4"}
	],
	"final":"dns-remote",
	"strategy":"prefer_ipv4"
}`

const constructInbounds = `"inbounds":[
	{"type":"tun","tag":"tun-in","stack":"mixed","mtu":9000,"address":["172.19.0.1/28","fdfe:dcba:9876::1/126"]},
	{"type":"mixed","tag":"mixed-in","listen":"127.0.0.1","listen_port":2080}
]`

const constructRoute = `"route":{
	"auto_detect_interface":true,
	"final":"proxy",
	"rules":[
		{"port":[53],"action":"hijack-dns"},
		{"protocol":["dns"],"action":"hijack-dns"},
		{"inbound":["tun-in","mixed-in"],"action":"resolve","strategy":"prefer_ipv4"},
		{"inbound":["tun-in","mixed-in"],"action":"sniff"},
		{"ip_cidr":["224.0.0.0/3","ff00::/8"],"source_ip_cidr":["224.0.0.0/3","ff00::/8"],"action":"reject"}
	]
}`

const constructDirectOutbounds = `{"type":"direct","tag":"direct"},{"type":"direct","tag":"bypass"}`

// fullConfig wraps a proxy outbound (and optional endpoints) in the
// common sections ConfigBuilder emits for a default VPN profile.
func fullConfig(proxyOutbound string, endpoints string) string {
	parts := []string{
		`"log":{"level":"warn"}`,
		constructDNS,
		constructInbounds,
	}
	if proxyOutbound != "" {
		parts = append(parts, `"outbounds":[`+proxyOutbound+`,`+constructDirectOutbounds+`]`)
	} else {
		parts = append(parts, `"outbounds":[`+constructDirectOutbounds+`]`)
	}
	if endpoints != "" {
		parts = append(parts, `"endpoints":[`+endpoints+`]`)
	}
	parts = append(parts, constructRoute)
	return "{" + strings.Join(parts, ",") + "}"
}

func construct(t *testing.T, name string, config string) {
	t.Helper()
	instance, err := NewSingBoxInstance(config, nil)
	if err != nil {
		t.Fatalf("%s: box.New rejected config: %v", name, err)
	}
	instance.Close()
}

const testUUID = "11111111-2222-3333-4444-555555555555"

// WireGuard test keys (generated for tests only, not real credentials).
const (
	wgPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
	wgPublicKey  = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
)

func wgEndpoint(tag string, detour string) string {
	detourField := ""
	if detour != "" {
		detourField = fmt.Sprintf(`,"detour":%q`, detour)
	}
	return fmt.Sprintf(`{"type":"wireguard","tag":%q,"mtu":1420,"address":["172.16.0.2/32"],"private_key":%q,"peers":[{"address":"203.0.113.10","port":51820,"public_key":%q,"allowed_ips":["0.0.0.0/0","::/0"]}],"domain_strategy":"prefer_ipv4"%s}`,
		tag, wgPrivateKey, wgPublicKey, detourField)
}

func TestConstructDefaultVPNConfig(t *testing.T) {
	construct(t, "default vless", fullConfig(
		`{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"`+testUUID+`","flow":"xtls-rprx-vision","tls":{"enabled":true,"server_name":"example.com","utls":{"enabled":true,"fingerprint":"chrome"},"reality":{"enabled":true,"public_key":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA","short_id":"0123abcd"}},"domain_strategy":"prefer_ipv4"}`,
		"",
	))
}

func TestConstructBlockRuleConfig(t *testing.T) {
	// User block rule: DNS predefined rule + route reject action.
	config := strings.Replace(fullConfig(
		`{"type":"trojan","tag":"proxy","server":"203.0.113.10","server_port":443,"password":"secret","tls":{"enabled":true,"server_name":"example.com"}}`,
		"",
	), `"final":"dns-remote"`,
		`"rules_extra":[],"final":"dns-remote"`, 1)
	// Insert the predefined DNS rule and a reject route rule.
	config = strings.Replace(config,
		`{"outbound":["any"],"server":"dns-direct","strategy":"prefer_ipv4"}`,
		`{"domain":["ads.example.com"],"action":"predefined","rcode":"NOERROR"},{"outbound":["any"],"server":"dns-direct","strategy":"prefer_ipv4"}`, 1)
	config = strings.Replace(config,
		`{"ip_cidr":["224.0.0.0/3","ff00::/8"],"source_ip_cidr":["224.0.0.0/3","ff00::/8"],"action":"reject"}`,
		`{"domain":["ads.example.com"],"action":"reject"},{"ip_cidr":["224.0.0.0/3","ff00::/8"],"source_ip_cidr":["224.0.0.0/3","ff00::/8"],"action":"reject"}`, 1)
	config = strings.Replace(config, `"rules_extra":[],`, ``, 1)
	construct(t, "block rule", config)
}

func TestConstructDHCPDNSConfig(t *testing.T) {
	config := strings.Replace(fullConfig(
		`{"type":"socks","tag":"proxy","server":"203.0.113.10","server_port":1080}`,
		"",
	), `{"type":"https","tag":"dns-direct","server":"223.5.5.5","path":"/dns-query","domain_resolver":{"server":"dns-local"},"detour":"direct"}`,
		`{"type":"dhcp","tag":"dns-direct","detour":"direct"}`, 1)
	construct(t, "dhcp dns", config)
}

func TestConstructProtocolMatrix(t *testing.T) {
	tls := `"tls":{"enabled":true,"server_name":"example.com"}`
	cases := []struct {
		name      string
		outbound  string
		endpoints string
	}{
		{"socks", `{"type":"socks","tag":"proxy","server":"203.0.113.10","server_port":1080,"username":"u","password":"p"}`, ""},
		{"http", `{"type":"http","tag":"proxy","server":"203.0.113.10","server_port":8080,"username":"u","password":"p"}`, ""},
		{"shadowsocks", `{"type":"shadowsocks","tag":"proxy","server":"203.0.113.10","server_port":8388,"method":"aes-256-gcm","password":"secret"}`, ""},
		{"vmess", `{"type":"vmess","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"` + testUUID + `","security":"auto","transport":{"type":"ws","path":"/ws","headers":{"Host":"example.com"}},` + tls + `}`, ""},
		{"vless", `{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"` + testUUID + `","flow":"xtls-rprx-vision",` + tls + `}`, ""},
		{"trojan", `{"type":"trojan","tag":"proxy","server":"203.0.113.10","server_port":443,"password":"secret",` + tls + `}`, ""},
		// Trojan-Go and Mieru run as external plugins; in the sing-box
		// config they appear as a socks outbound to the local plugin.
		{"trojan-go (external socks)", `{"type":"socks","tag":"proxy","server":"127.0.0.1","server_port":18080}`, ""},
		{"mieru (external socks)", `{"type":"socks","tag":"proxy","server":"127.0.0.1","server_port":18081}`, ""},
		{"hysteria", `{"type":"hysteria","tag":"proxy","server":"203.0.113.10","server_port":443,"up_mbps":100,"down_mbps":100,"auth_str":"secret",` + tls + `}`, ""},
		{"hysteria2", `{"type":"hysteria2","tag":"proxy","server":"203.0.113.10","server_port":443,"password":"secret","obfs":{"type":"salamander","password":"obfs-secret"},` + tls + `}`, ""},
		{"hysteria2 gecko", `{"type":"hysteria2","tag":"proxy","server":"203.0.113.10","server_port":443,"password":"secret","obfs":{"type":"gecko","password":"obfs-secret","min_packet_size":512,"max_packet_size":1200},` + tls + `}`, ""},
		{"tuic", `{"type":"tuic","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"` + testUUID + `","password":"secret","congestion_control":"bbr",` + tls + `}`, ""},
		{"ssh", `{"type":"ssh","tag":"proxy","server":"203.0.113.10","server_port":22,"user":"root","password":"secret"}`, ""},
		{"shadowtls", `{"type":"shadowtls","tag":"proxy","server":"203.0.113.10","server_port":443,"version":3,"password":"secret",` + tls + `,"detour":"shadowtls-detour"},{"type":"shadowsocks","tag":"shadowtls-detour","server":"203.0.113.10","server_port":8388,"method":"aes-256-gcm","password":"secret"}`, ""},
		{"anytls", `{"type":"anytls","tag":"proxy","server":"203.0.113.10","server_port":443,"password":"secret",` + tls + `}`, ""},
		{"wireguard endpoint", "", wgEndpoint("proxy", "")},
		{"custom config (raw sing-box outbound)", `{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"` + testUUID + `",` + tls + `}`, ""},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			construct(t, tc.name, fullConfig(tc.outbound, tc.endpoints))
		})
	}
}

func TestConstructChainConfigs(t *testing.T) {
	// Plain chain: exit outbound detours through the landing outbound.
	construct(t, "chain vless->socks", fullConfig(
		`{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"`+testUUID+`","tls":{"enabled":true,"server_name":"example.com"},"detour":"g-2"},`+
			`{"type":"socks","tag":"g-2","server":"203.0.113.20","server_port":1080}`,
		"",
	))
	// WireGuard as chain exit: route.final points at the endpoint,
	// the endpoint detours through the landing outbound.
	construct(t, "chain wireguard->socks", fullConfig(
		`{"type":"socks","tag":"g-2","server":"203.0.113.20","server_port":1080}`,
		wgEndpoint("proxy", "g-2"),
	))
	// WireGuard as landing: exit outbound detours into the endpoint.
	construct(t, "chain vless->wireguard", fullConfig(
		`{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"`+testUUID+`","tls":{"enabled":true,"server_name":"example.com"},"detour":"g-2"}`,
		wgEndpoint("g-2", ""),
	))
	// Selector containing a WireGuard endpoint (group selector mode).
	selectorConfig := strings.Replace(fullConfig(
		`{"type":"selector","tag":"proxy","default":"wg-node","outbounds":["wg-node","ss-node"]},`+
			`{"type":"shadowsocks","tag":"ss-node","server":"203.0.113.10","server_port":8388,"method":"aes-256-gcm","password":"secret"}`,
		wgEndpoint("wg-node", ""),
	), `"final":"proxy"`, `"final":"proxy"`, 1)
	construct(t, "selector with wireguard endpoint", selectorConfig)
}
