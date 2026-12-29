package engine

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"sync"
	"time"

	"github.com/rs/zerolog"
	"go.mau.fi/util/exhttp"
	"maunium.net/go/mautrix/bridgev2"
	"maunium.net/go/mautrix/event"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/bloks"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/loginerrors"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

type nativeStep struct {
	Kind         string        `json:"kind"` // "input", "wait", "done", "error", "browser"
	StepID       string        `json:"stepId,omitempty"`
	Instructions string        `json:"instructions,omitempty"`
	CanCancel    bool          `json:"canCancel,omitempty"`
	Fields       []nativeField `json:"fields,omitempty"`
	Image        string        `json:"image,omitempty"`
	Error        string        `json:"error,omitempty"`
	UserID       string        `json:"userId,omitempty"`
	Cookies      string        `json:"cookies,omitempty"`
}

type nativeField struct {
	ID          string         `json:"id"`
	Name        string         `json:"name"`
	Type        string         `json:"type"`
	Placeholder string         `json:"placeholder,omitempty"`
	Default     string         `json:"default,omitempty"`
	Options     []nativeOption `json:"options,omitempty"`
}

type nativeOption struct {
	Value string `json:"value"`
	Label string `json:"label"`
}

// NativeLogin drives Messenger's native Android Bloks sign-in flow without a WebView.
// Credentials are sent directly to Meta and never written to disk or logs.
type NativeLogin struct {
	opMu     sync.Mutex
	client   *messagix.Client
	cancelMu sync.Mutex
	cancel   context.CancelCauseFunc
	closed   bool
}

// NewNativeLogin prepares a fresh native Messenger sign-in session.
func NewNativeLogin() *NativeLogin {
	jar := &cookies.Cookies{Platform: types.MessengerLiteAndroid}
	client := messagix.NewClient(jar, zerolog.Nop(), &messagix.Config{ClientSettings: exhttp.SensibleClientSettings})
	return &NativeLogin{client: client}
}

// Start returns the initial username/password step as JSON without making a network call.
func (n *NativeLogin) Start() string {
	return toJSON(convertLoginStep(bloks.CredentialsStep(types.MessengerLiteAndroid)))
}

// Submit sends one step's user input (a JSON object of field ID to value) and returns the next step as JSON.
func (n *NativeLogin) Submit(inputJSON string) string {
	var input map[string]string
	if err := json.Unmarshal([]byte(inputJSON), &input); err != nil {
		return toJSON(nativeStep{Kind: "error", Error: "Unreadable login input"})
	}
	if input == nil {
		input = map[string]string{}
	}
	return toJSON(n.runStep(60*time.Second, input))
}

// Poll waits for an approval-on-another-device step until Meta confirms it or Back/Close cancels it.
func (n *NativeLogin) Poll() string {
	return toJSON(n.runStep(3*time.Minute, nil))
}

// Back cancels the current 2FA step ("Try another way") and returns the next step as JSON.
func (n *NativeLogin) Back() (out string) {
	defer func() {
		if recover() != nil {
			out = toJSON(nativeStep{Kind: "error", Error: "Something went wrong while switching methods"})
		}
	}()
	n.cancelActive(bridgev2.ErrLoginStepCancelled)
	n.opMu.Lock()
	defer n.opMu.Unlock()
	ctx, done := n.begin(45 * time.Second)
	if ctx == nil {
		return toJSON(nativeStep{Kind: "error", Error: "Login closed"})
	}
	defer done()
	if err := n.client.MessengerLite.CancelLoginStep(ctx); err != nil {
		return toJSON(convertLoginError(err))
	}
	step, newCookies, err := n.client.MessengerLite.DoLoginSteps(ctx, nil)
	if err != nil {
		return toJSON(convertLoginError(err))
	}
	if step != nil {
		return toJSON(convertLoginStep(step))
	}
	return toJSON(finishNativeLogin(newCookies))
}

// Close aborts any in-flight login request or approval poll.
func (n *NativeLogin) Close() {
	n.cancelMu.Lock()
	n.closed = true
	cancel := n.cancel
	n.cancel = nil
	n.cancelMu.Unlock()
	if cancel != nil {
		cancel(context.Canceled)
	}
}

func (n *NativeLogin) cancelActive(cause error) {
	n.cancelMu.Lock()
	cancel := n.cancel
	n.cancel = nil
	n.cancelMu.Unlock()
	if cancel != nil {
		cancel(cause)
	}
}

func (n *NativeLogin) begin(limit time.Duration) (context.Context, func()) {
	n.cancelMu.Lock()
	defer n.cancelMu.Unlock()
	if n.closed {
		return nil, func() {}
	}
	base, cancel := context.WithCancelCause(zerolog.Nop().WithContext(context.Background()))
	ctx, timeout := context.WithTimeout(base, limit)
	n.cancel = cancel
	return ctx, func() {
		timeout()
		cancel(nil)
		n.cancelMu.Lock()
		n.cancel = nil
		n.cancelMu.Unlock()
	}
}

func (n *NativeLogin) runStep(limit time.Duration, input map[string]string) (res nativeStep) {
	defer func() {
		if recover() != nil {
			res = nativeStep{Kind: "error", Error: "Something went wrong during login"}
		}
	}()
	n.opMu.Lock()
	defer n.opMu.Unlock()
	ctx, done := n.begin(limit)
	if ctx == nil {
		return nativeStep{Kind: "error", Error: "Login closed"}
	}
	defer done()
	step, newCookies, err := n.client.MessengerLite.DoLoginSteps(ctx, input)
	if err != nil {
		return convertLoginError(err)
	}
	if step != nil {
		return convertLoginStep(step)
	}
	return finishNativeLogin(newCookies)
}

func convertLoginStep(step *bridgev2.LoginStep) nativeStep {
	if step == nil {
		return nativeStep{Kind: "error", Error: "Empty login step"}
	}
	switch step.Type {
	case bridgev2.LoginStepTypeUserInput:
		res := nativeStep{
			Kind:         "input",
			StepID:       step.StepID,
			Instructions: strings.TrimSpace(step.Instructions.Text),
		}
		if p := step.UserInputParams; p != nil {
			res.CanCancel = p.CanCancel
			for _, att := range p.Attachments {
				if att != nil && att.Type == event.MsgImage && len(att.Content) > 0 {
					res.Image = base64.StdEncoding.EncodeToString(att.Content)
					break
				}
			}
			for _, f := range p.Fields {
				field := nativeField{
					ID:          f.ID,
					Name:        strings.TrimSpace(f.Name.Text),
					Type:        string(f.Type),
					Placeholder: strings.TrimSpace(f.Placeholder.Text),
					Default:     f.DefaultValue,
				}
				for _, opt := range f.Options {
					label := strings.TrimSpace(opt.Label.Text)
					if label == "" {
						label = opt.Value
					}
					field.Options = append(field.Options, nativeOption{Value: opt.Value, Label: label})
				}
				res.Fields = append(res.Fields, field)
			}
		}
		return res
	case bridgev2.LoginStepTypeDisplayAndWait:
		res := nativeStep{
			Kind:         "wait",
			StepID:       step.StepID,
			Instructions: strings.TrimSpace(step.Instructions.Text),
		}
		if p := step.DisplayAndWaitParams; p != nil {
			res.CanCancel = p.CanCancel
		}
		return res
	case bridgev2.LoginStepTypeCookies:
		msg := strings.TrimSpace(step.Instructions.Text)
		if msg == "" {
			msg = "Facebook requested a browser verification step. Use Browser or Cookies instead."
		}
		return nativeStep{Kind: "browser", StepID: step.StepID, Instructions: msg, Error: msg}
	default:
		return nativeStep{Kind: "error", StepID: step.StepID, Error: fmt.Sprintf("Unsupported login step: %s", step.Type)}
	}
}

func convertLoginError(err error) nativeStep {
	if err == nil {
		return nativeStep{Kind: "error", Error: "Unknown login error"}
	}
	var checkpoint bloks.CheckpointError
	var respErr bridgev2.RespError
	switch {
	case errors.Is(err, loginerrors.PhoneNumber):
		return nativeStep{Kind: "browser", Error: "Logging in with a phone number needs Facebook's web page. Try your email or username, or use Browser."}
	case errors.As(err, &checkpoint):
		return nativeStep{Kind: "browser", Error: "Facebook wants a security check. Complete it in the official app or Browser, then try again."}
	case bloks.IsRateLimitError(err):
		return nativeStep{Kind: "error", Error: "Too many login attempts. Wait a while before trying again."}
	case errors.Is(err, bridgev2.ErrLoginStepCancelled):
		return nativeStep{Kind: "error", Error: "Cancelled"}
	case errors.As(err, &respErr) && strings.TrimSpace(respErr.Err) != "":
		return nativeStep{Kind: "error", Error: strings.TrimSpace(respErr.Err)}
	default:
		return nativeStep{Kind: "error", Error: plain(err)}
	}
}

func finishNativeLogin(jar *cookies.Cookies) nativeStep {
	if jar == nil {
		return nativeStep{Kind: "error", Error: "Facebook did not return session cookies"}
	}
	if missing := jar.GetMissingCookieNames(); len(missing) > 0 {
		return nativeStep{Kind: "error", Error: fmt.Sprintf("Facebook login was incomplete (missing %v)", missing)}
	}
	uid := jar.Get(cookies.FBCookieCUser)
	if uid == "" {
		return nativeStep{Kind: "error", Error: "Facebook did not return an account ID"}
	}
	return nativeStep{Kind: "done", UserID: uid, Cookies: toJSON(jar)}
}
