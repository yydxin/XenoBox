package libcore

import "testing"

func TestValidateConfiguration(t *testing.T) {
	for _, test := range []struct {
		name  string
		input string
		valid bool
	}{
		{"registered outbound", `{"outbounds":[{"type":"direct","tag":"direct"}]}`, true},
		{"invalid JSON", `{"outbounds":`, false},
		{"unregistered outbound", `{"outbounds":[{"type":"unregistered","tag":"example"}]}`, false},
		{"registered naive outbound", `{"outbounds":[{"type":"naive","tag":"naive-out","server":"example.com","server_port":443,"username":"u","password":"p","tls":{"enabled":true,"server_name":"example.com"}}]}`, true},
		{"registered snell outbound", `{"outbounds":[{"type":"snell","tag":"snell-out","server":"example.com","server_port":443,"version":4,"psk":"secret"}]}`, true},
		{"typed DNS servers", `{"dns":{"servers":[{"type":"local","tag":"dns-local"},{"type":"https","tag":"dns-direct","server":"223.5.5.5","path":"/dns-query","domain_resolver":{"server":"dns-local"}},{"type":"fakeip","tag":"dns-fake","inet4_range":"198.18.0.0/15","inet6_range":"fc00::/18"}],"rules":[{"action":"predefined","rcode":"NOERROR"}],"final":"dns-direct"}}`, true},
		{"legacy DNS server rejected", `{"dns":{"servers":[{"tag":"dns-direct","address":"https://223.5.5.5/dns-query"}]}}`, false},
		{"legacy DNS fakeip block rejected", `{"dns":{"servers":[{"type":"local","tag":"dns-local"}],"fakeip":{"enabled":true,"inet4_range":"198.18.0.0/15"}}}`, false},
		{"sniff and resolve route actions", `{"inbounds":[{"type":"mixed","tag":"mixed-in","listen":"127.0.0.1","listen_port":2080}],"route":{"rules":[{"inbound":["mixed-in"],"action":"resolve","strategy":"prefer_ipv4"},{"inbound":["mixed-in"],"action":"sniff"}]}}`, true},
		{"legacy inbound sniff rejected", `{"inbounds":[{"type":"mixed","tag":"mixed-in","listen":"127.0.0.1","listen_port":2080,"sniff":true}]}`, false},
	} {
		t.Run(test.name, func(t *testing.T) {
			err := ValidateConfiguration(test.input)
			if test.valid && err != nil {
				t.Fatalf("registered configuration was rejected: %v", err)
			}
			if !test.valid && err == nil {
				t.Fatalf("invalid configuration was accepted")
			}
		})
	}
}
