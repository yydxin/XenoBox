//go:build with_naive_outbound

package libcore

import "testing"

// NaiveProxy construction check. Only compiled with the Android
// with_naive_outbound tag; on desktop the cronet prebuilt library
// cannot link, so this runs where the tag is usable (Android build).
func TestConstructNaiveConfig(t *testing.T) {
	construct(t, "naive", fullConfig(
		`{"type":"naive","tag":"proxy","server":"203.0.113.10","server_port":443,"username":"u","password":"p","tls":{"enabled":true,"server_name":"example.com"}}`,
		"",
	))
}
