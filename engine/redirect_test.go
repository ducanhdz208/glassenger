package engine

import (
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"

	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

func TestFacebookRedirectPreservesCookiesAcrossSubdomains(t *testing.T) {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser:  "1000123",
		cookies.FBCookieXS:     "42%3Asecret",
		cookies.MetaCookieDatr: "datrval",
	})

	origReq, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/messages", nil)
	origReq.Header.Set("Cookie", jar.String())

	nextReq, _ := http.NewRequest(http.MethodGet, "https://web.facebook.com/messages", nil)
	nextReq.Response = &http.Response{
		StatusCode: http.StatusFound,
		Header: http.Header{
			"Set-Cookie": []string{"wd=1200x800; Path=/; Domain=.facebook.com"},
		},
	}

	check := wrapFacebookRedirect(func(*http.Request, []*http.Request) error { return nil }, jar)
	if err := check(nextReq, []*http.Request{origReq}); err != nil {
		t.Fatalf("expected redirect to succeed, got %v", err)
	}
	got := nextReq.Header.Get("Cookie")
	if !strings.Contains(got, "c_user=1000123") || !strings.Contains(got, "xs=42%3Asecret") || !strings.Contains(got, "wd=1200x800") {
		t.Fatalf("expected preserved + updated cookies, got %q", got)
	}
}

func TestFacebookRedirectNeverLeaksCookiesOffFacebookOrHTTP(t *testing.T) {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser:  "1000123",
		cookies.FBCookieXS:     "42%3Asecret",
		cookies.MetaCookieDatr: "datrval",
	})

	origReq, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/messages", nil)
	origReq.Header.Set("Cookie", jar.String())

	for _, target := range []string{
		"https://evilfacebook.com/messages",
		"https://example.com/facebook.com",
		"http://web.facebook.com/messages",
	} {
		nextReq, _ := http.NewRequest(http.MethodGet, target, nil)
		check := wrapFacebookRedirect(func(*http.Request, []*http.Request) error { return nil }, jar)
		if err := check(nextReq, []*http.Request{origReq}); err != http.ErrUseLastResponse {
			t.Fatalf("%s must not be followed: %v", target, err)
		}
		if got := nextReq.Header.Get("Cookie"); got != "" {
			t.Fatalf("cookies leaked to %s: %q", target, got)
		}
	}
}

func TestFacebookRedirectDoesNotAddCookiesToUnauthenticatedRequest(t *testing.T) {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser:  "1000123",
		cookies.FBCookieXS:     "42%3Asecret",
		cookies.MetaCookieDatr: "datrval",
	})

	origReq, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/public", nil)
	nextReq, _ := http.NewRequest(http.MethodGet, "https://web.facebook.com/public", nil)

	check := wrapFacebookRedirect(func(*http.Request, []*http.Request) error { return nil }, jar)
	if err := check(nextReq, []*http.Request{origReq}); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if got := nextReq.Header.Get("Cookie"); got != "" {
		t.Fatalf("unexpected cookie added to cookie-free request: %q", got)
	}
}

func TestFacebookRedirectRunsBaseCheckFirst(t *testing.T) {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser:  "1000123",
		cookies.FBCookieXS:     "42%3Asecret",
		cookies.MetaCookieDatr: "datrval",
	})
	origReq, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/messages", nil)
	origReq.Header.Set("Cookie", jar.String())
	nextReq, _ := http.NewRequest(http.MethodGet, "https://web.facebook.com/login.php", nil)

	want := http.ErrUseLastResponse
	check := wrapFacebookRedirect(func(*http.Request, []*http.Request) error { return want }, jar)
	if err := check(nextReq, []*http.Request{origReq}); err != want {
		t.Fatalf("expected base error %v, got %v", want, err)
	}
	if got := nextReq.Header.Get("Cookie"); got != "" {
		t.Fatalf("cookies must not be copied when base check refuses: %q", got)
	}
}

func TestIsFacebookHost(t *testing.T) {
	for host, want := range map[string]bool{
		"facebook.com":      true,
		"www.facebook.com":  true,
		"web.facebook.com":  true,
		"M.FACEBOOK.COM":    true,
		"www.facebook.com.": true,
		"notfacebook.com":   false,
		"facebook.com.evil": false,
		"www.messenger.com": false,
		"":                  false,
	} {
		if got := isFacebookHost(host); got != want {
			t.Errorf("isFacebookHost(%q) = %v, want %v", host, got, want)
		}
	}
}

func TestDetourTargetAllowsFacebookSiblingRedirect(t *testing.T) {
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	defer ts.Close()
	u, _ := url.Parse("https://web.facebook.com/messaging/lightspeed/media_fallback/?id=1")
	if !isFacebookDetourRedirect(u) {
		t.Fatal("expected sibling facebook detour redirect to be allowed")
	}
	bad, _ := url.Parse("https://web.facebook.com/login.php")
	if isFacebookDetourRedirect(bad) {
		t.Fatal("login redirect must not be followed as a detour")
	}
}
