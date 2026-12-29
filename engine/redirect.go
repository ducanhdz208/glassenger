package engine

import (
	"net/http"
	"net/url"
	"strings"

	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
)

// isFacebookHost reports whether host is facebook.com or one of its subdomains (such as www.facebook.com or web.facebook.com).
func isFacebookHost(host string) bool {
	h := strings.ToLower(strings.TrimSuffix(strings.TrimSpace(host), "."))
	return h == "facebook.com" || strings.HasSuffix(h, ".facebook.com")
}

// wrapFacebookRedirect keeps session cookies attached across sibling HTTPS facebook.com redirects
// (for example www.facebook.com -> web.facebook.com on Asian/mobile networks), where Go's net/http
// otherwise strips the Cookie header because web.facebook.com is not a subdomain of www.facebook.com.
// The library's base CheckRedirect always runs first so login/checkpoint/deleted-cookie refusals abort immediately.
func wrapFacebookRedirect(base func(*http.Request, []*http.Request) error, jar *cookies.Cookies) func(*http.Request, []*http.Request) error {
	return func(req *http.Request, via []*http.Request) error {
		if base != nil {
			if err := base(req, via); err != nil {
				return err
			}
		}
		if len(via) == 0 || via[0].Header.Get("Cookie") == "" {
			return nil
		}
		if via[0].URL.Scheme != "https" || req.URL.Scheme != "https" {
			return nil
		}
		if !isFacebookHost(via[0].URL.Hostname()) || !isFacebookHost(req.URL.Hostname()) {
			return nil
		}
		if jar != nil {
			if req.Response != nil {
				jar.UpdateFromResponse(req.Response)
			}
			if header := jar.String(); header != "" {
				req.Header.Set("Cookie", header)
			}
		} else {
			req.Header.Set("Cookie", via[0].Header.Get("Cookie"))
		}
		return nil
	}
}

// isFacebookDetourRedirect reports whether a detour redirect stays on Facebook's own media fallback path.
func isFacebookDetourRedirect(to *url.URL) bool {
	return to != nil && to.Scheme == "https" && isFacebookHost(to.Hostname()) && strings.HasPrefix(to.Path, detourPath)
}
