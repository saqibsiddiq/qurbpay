package server

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"net/http/httptest"
	"strings"
	"testing"

	"qurbpay/simulator/internal/bank"
)

type fakeBank struct {
	err   error
	calls int
}

func (f *fakeBank) Handle(context.Context, string) (string, error) {
	f.calls++
	return "reply", f.err
}
func (f *fakeBank) Ready(context.Context) error { return f.err }

func TestResponses(t *testing.T) {
	const good = `{"text":"x"}`
	for name, c := range map[string]struct {
		method, path, token, body string
		err                       error
		status, calls             int
	}{
		"answered":      {"POST", "/v1/messages", "secret", good, nil, 200, 1},
		"discarded":     {"POST", "/v1/messages", "secret", good, bank.ErrDiscarded, 204, 1},
		"rate limited":  {"POST", "/v1/messages", "secret", good, bank.ErrRateLimited, 429, 1},
		"database down": {"POST", "/v1/messages", "secret", good, errors.New("down"), 503, 1},
		"no token":      {"POST", "/v1/messages", "", good, nil, 401, 0},
		"wrong token":   {"POST", "/v1/messages", "secreT", good, nil, 401, 0},
		"not JSON":      {"POST", "/v1/messages", "secret", "x", nil, 400, 0},
		"too large":     {"POST", "/v1/messages", "secret", `{"text":"` + strings.Repeat("x", maxBody) + `"}`, nil, 400, 0},
		"wrong method":  {"GET", "/v1/messages", "secret", "", nil, 405, 0},
		"alive":         {"GET", "/healthz", "", "", errors.New("down"), 204, 0},
		"ready":         {"GET", "/readyz", "", "", nil, 204, 0},
		"not ready":     {"GET", "/readyz", "", "", errors.New("down"), 503, 0},
	} {
		t.Run(name, func(t *testing.T) {
			b := &fakeBank{err: c.err}
			r := httptest.NewRequest(c.method, c.path, strings.NewReader(c.body))
			if c.token != "" {
				r.Header.Set("Authorization", "Bearer "+c.token)
			}
			w := httptest.NewRecorder()
			New(b, "secret", slog.New(slog.NewTextHandler(io.Discard, nil))).ServeHTTP(w, r)
			if w.Code != c.status || b.calls != c.calls {
				t.Fatalf("status %d calls %d, want %d %d", w.Code, b.calls, c.status, c.calls)
			}
			if w.Code != 200 && w.Code != 405 && w.Body.Len() > 0 {
				t.Fatalf("leaked detail: %s", w.Body)
			}
		})
	}
}

func TestOnlyThisComputerCanConnect(t *testing.T) {
	for _, address := range []string{":0", "0.0.0.0:0", "192.168.1.2:0", "[::]:0", "localhost.example:0"} {
		if l, err := listenLocal(address); err == nil {
			l.Close()
			t.Errorf("listened on %s", address)
		}
	}
	l, err := listenLocal("127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	l.Close()
}
