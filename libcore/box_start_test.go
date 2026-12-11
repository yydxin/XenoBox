//go:build linux || darwin

package libcore

import (
	"strings"
	"syscall"
	"testing"
)

// Regression test for the 0.2.29 "core service error" outage: the config
// constructed fine but box.Start failed in the DNS transport start stage
// because ConfigBuilder emitted detour:"direct" on dns-local/dns-direct
// and sing-box 1.14 rejects a detour to an empty direct outbound.
// Construction-only tests cannot catch start-stage failures, so this
// test runs a full Start with a stub platform interface whose OpenTun
// returns one end of a socketpair as the TUN fd.

type stubPlatformInterface struct {
	fd        int
	openTunOk bool
}

func (s *stubPlatformInterface) AutoDetectInterfaceControl(fd int32) error { return nil }
func (s *stubPlatformInterface) OpenTun(singTunOptionsJson, tunPlatformOptionsJson string) (int, error) {
	s.openTunOk = true
	return s.fd, nil
}
func (s *stubPlatformInterface) UseProcFS() bool { return false }
func (s *stubPlatformInterface) FindConnectionOwner(ipProtocol int32, sourceAddress string, sourcePort int32, destinationAddress string, destinationPort int32) (int32, error) {
	return 1000, nil
}
func (s *stubPlatformInterface) PackageNameByUid(uid int32) (string, error) {
	return "android", nil
}
func (s *stubPlatformInterface) UIDByPackageName(packageName string) (int32, error) {
	return 1000, nil
}
func (s *stubPlatformInterface) WIFIState() string { return "ssid,bssid" }

func TestStartDefaultVPNConfig(t *testing.T) {
	// Only gvisor: the system/mixed stacks bind to the TUN address,
	// which exists on Android (VpnService) but not on a desktop host.
	for _, stack := range []string{"gvisor"} {
		t.Run(stack, func(t *testing.T) {
			fds, err := syscall.Socketpair(syscall.AF_UNIX, syscall.SOCK_DGRAM, 0)
			if err != nil {
				t.Fatal(err)
			}
			defer syscall.Close(fds[1])
			stub := &stubPlatformInterface{fd: fds[0]}
			intfBox = stub
			isBgProcess = true
			useProcfs = false
			config := fullConfig(
				`{"type":"vless","tag":"proxy","server":"203.0.113.10","server_port":443,"uuid":"`+testUUID+`","tls":{"enabled":true,"server_name":"example.com"},"domain_strategy":"prefer_ipv4"}`,
				"",
			)
			config = strings.Replace(config, `"stack":"mixed"`, `"stack":"`+stack+`"`, 1)
			instance, err := NewSingBoxInstance(config, nil)
			if err != nil {
				t.Fatalf("construct: %v", err)
			}
			defer instance.Close()
			if err := instance.Start(); err != nil {
				t.Fatalf("box.Start failed (stack=%s): %v", stack, err)
			}
			if !stub.openTunOk {
				t.Fatalf("OpenTun was not called (stack=%s)", stack)
			}
		})
	}
}
