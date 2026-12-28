package engine

import (
	"go.mau.fi/mautrix-meta/pkg/messagix/useragent"
)

// Browser is what the login page has to call itself, so that the login and the connection look like
// one and the same browser to Facebook. Two different ones would look like a stolen login.
func Browser() string { return useragent.UserAgent }
