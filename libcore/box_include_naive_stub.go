//go:build !with_naive_outbound

package libcore

import (
	"github.com/sagernet/sing-box/adapter/outbound"
)

// Without the with_naive_outbound build tag the naive protocol package is
// not compiled in (it pulls in cronet); registration is a no-op then.
func registerNaiveOutbound(registry *outbound.Registry) {
}
