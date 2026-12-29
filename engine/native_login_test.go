package engine

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"testing"

	"go.mau.fi/util/l10n"
	"maunium.net/go/mautrix/bridgev2"
	"maunium.net/go/mautrix/event"

	"go.mau.fi/mautrix-meta/pkg/messagix/bloks"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/loginerrors"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

func decodeNativeStep(t *testing.T, raw string) nativeStep {
	t.Helper()
	var step nativeStep
	if err := json.Unmarshal([]byte(raw), &step); err != nil {
		t.Fatalf("invalid step json %q: %v", raw, err)
	}
	return step
}

func TestNativeLoginStartReturnsCredentialsStep(t *testing.T) {
	login := NewNativeLogin()
	defer login.Close()
	step := decodeNativeStep(t, login.Start())
	if step.Kind != "input" {
		t.Fatalf("expected input step, got %+v", step)
	}
	if len(step.Fields) != 2 || step.Fields[0].ID != "username" || step.Fields[1].ID != "password" {
		t.Fatalf("unexpected fields: %+v", step.Fields)
	}
	if step.Fields[0].Type != "username" || step.Fields[1].Type != "password" {
		t.Fatalf("unexpected field types: %+v", step.Fields)
	}
}

func TestConvertLoginStepAllKinds(t *testing.T) {
	pngBytes := []byte{0x89, 'P', 'N', 'G'}
	selectStep := convertLoginStep(&bridgev2.LoginStep{
		Type:         bridgev2.LoginStepTypeUserInput,
		StepID:       "mfa_type",
		Instructions: l10n.Unlocalized("Choose a method"),
		UserInputParams: &bridgev2.LoginUserInputParams{
			CanCancel: true,
			Attachments: []*bridgev2.LoginUserInputAttachment{
				{Type: event.MsgImage, Content: pngBytes},
			},
			Fields: []bridgev2.LoginInputDataField{{
				ID:           "mfatype",
				Name:         l10n.Unlocalized("Method"),
				Type:         bridgev2.LoginInputFieldTypeSelect,
				DefaultValue: "Authenticator app",
				Options:      bridgev2.UnlocalizedOptions("Authenticator app", "SMS"),
			}},
		},
	})
	if selectStep.Kind != "input" || !selectStep.CanCancel || selectStep.Instructions != "Choose a method" {
		t.Fatalf("unexpected select step: %+v", selectStep)
	}
	if selectStep.Image != base64.StdEncoding.EncodeToString(pngBytes) {
		t.Fatalf("expected base64 captcha image, got %q", selectStep.Image)
	}
	if len(selectStep.Fields) != 1 || len(selectStep.Fields[0].Options) != 2 || selectStep.Fields[0].Default != "Authenticator app" {
		t.Fatalf("unexpected select field: %+v", selectStep.Fields)
	}

	waitStep := convertLoginStep(&bridgev2.LoginStep{
		Type:         bridgev2.LoginStepTypeDisplayAndWait,
		StepID:       "afad_wait",
		Instructions: l10n.Unlocalized("Check your notifications"),
		DisplayAndWaitParams: &bridgev2.LoginDisplayAndWaitParams{
			Type:      bridgev2.LoginDisplayTypeNothing,
			CanCancel: true,
		},
	})
	if waitStep.Kind != "wait" || !waitStep.CanCancel || waitStep.Instructions != "Check your notifications" {
		t.Fatalf("unexpected wait step: %+v", waitStep)
	}

	cookieStep := convertLoginStep(&bridgev2.LoginStep{
		Type:         bridgev2.LoginStepTypeCookies,
		StepID:       "recaptcha",
		Instructions: l10n.Unlocalized("Verify"),
	})
	if cookieStep.Kind != "browser" {
		t.Fatalf("expected browser fallback for cookie step, got %+v", cookieStep)
	}
}

func TestConvertLoginErrorClassification(t *testing.T) {
	if got := convertLoginError(loginerrors.PhoneNumber); got.Kind != "browser" {
		t.Fatalf("phone number error should offer browser fallback: %+v", got)
	}
	if got := convertLoginError(bloks.CheckpointError{}); got.Kind != "browser" {
		t.Fatalf("checkpoint error should offer browser fallback: %+v", got)
	}
	if got := convertLoginError(loginerrors.InvalidUsername); got.Kind != "error" || got.Error == "" {
		t.Fatalf("invalid username should be error with message: %+v", got)
	}
	if got := convertLoginError(errors.New("boom https://secret.example/123456789")); got.Kind != "error" || got.Error == "" || got.Error == "boom https://secret.example/123456789" {
		t.Fatalf("generic error must be redacted: %+v", got)
	}
}

func TestFinishNativeLoginCookiesValidation(t *testing.T) {
	good := &cookies.Cookies{Platform: types.MessengerLiteAndroid}
	good.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser:  "1000123",
		cookies.FBCookieXS:     "42%3Asecret",
		cookies.MetaCookieDatr: "datrval",
	})
	done := finishNativeLogin(good)
	if done.Kind != "done" || done.UserID != "1000123" || done.Cookies == "" {
		t.Fatalf("expected done step, got %+v", done)
	}
	var parsed map[string]string
	if err := json.Unmarshal([]byte(done.Cookies), &parsed); err != nil || parsed["xs"] != "42%3Asecret" {
		t.Fatalf("unexpected cookies json: %q (%v)", done.Cookies, err)
	}

	incomplete := &cookies.Cookies{Platform: types.MessengerLiteAndroid}
	incomplete.UpdateValues(map[cookies.MetaCookieName]string{
		cookies.FBCookieCUser: "1000123",
		cookies.FBCookieXS:    "42%3Asecret",
	})
	if fail := finishNativeLogin(incomplete); fail.Kind != "error" {
		t.Fatalf("expected error when datr missing, got %+v", fail)
	}
}

func TestNativeLoginSubmitRejectsInvalidJSON(t *testing.T) {
	login := NewNativeLogin()
	defer login.Close()
	step := decodeNativeStep(t, login.Submit("{bad"))
	if step.Kind != "error" || step.Error == "" {
		t.Fatalf("expected error for invalid json, got %+v", step)
	}
}
