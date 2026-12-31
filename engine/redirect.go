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

// isFacebooks reports whether an address is sealed and on one of Facebook's own domains.
func isFacebooks(to *url.URL) bool {
	if to.Scheme != "https" {
		return false
	}
	host := strings.ToLower(strings.TrimSuffix(to.Hostname(), "."))
	for _, own := range []string{"facebook.com", "messenger.com", "fbcdn.net", "fbsbx.com"} {
		if host == own || strings.HasSuffix(host, "."+own) {
			return true
		}
	}
	return false
}

// wrapFacebookRedirect keeps session cookies attached across sibling HTTPS facebook.com redirects
// (for example www.facebook.com -> web.facebook.com on Asian/mobile networks), where Go's net/http
// otherwise strips the Cookie header because web.facebook.com is not a subdomain of www.facebook.com.
// The library's base CheckRedirect always runs first so login/checkpoint/deleted-cookie refusals abort immediately.
// A request with the login is not followed to anybody else: what they answer would be taken into the login.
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
		if !isFacebooks(req.URL) {
			req.Header.Del("Cookie") // Go keeps it on the way from https to http
			return http.ErrUseLastResponse
		}
		for _, hop := range via {
			if !isFacebooks(hop.URL) {
				return nil
			}
		}
		if !isFacebookHost(via[0].URL.Hostname()) || !isFacebookHost(req.URL.Hostname()) {
			return nil
		}
		if jar != nil {
			if req.Response != nil && isFacebookHost(via[len(via)-1].URL.Hostname()) {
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
	return to != nil && to.Scheme == "https" && isFacebookHost(to.Hostname()) && isDetour(to)
}

// checkPage is the address of the check that Facebook wants passed, for the app to open. Any other address is left out.
func checkPage(address string) string {
	to, err := url.Parse(address)
	if err != nil || !isFacebooks(to) {
		return ""
	}
	return address
}
