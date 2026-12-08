package main

import (
	"context"
	"log"
	"os"
	"strings"
	"testing"
	"time"
)

// fakePhone is a phone whose texts come back from the network only when the test says so.
type fakePhone struct {
	outbox, composed, delivered []string
	inbox                       []received
	state                       outgoingState
	lookups                     []string
}

func (f *fakePhone) collect(context.Context) ([]string, error) {
	texts := f.outbox
	f.outbox = nil
	return texts, nil
}

func (f *fakePhone) compose(_ context.Context, _, text string) error {
	f.composed = append(f.composed, text)
	return nil
}

func (f *fakePhone) receivedAfter(_ context.Context, id int64) (rows []received, err error) {
	for _, row := range f.inbox {
		if row.id > id {
			rows = append(rows, row)
		}
	}
	return rows, nil
}

func (f *fakePhone) outgoing(_ context.Context, text string) (outgoingState, error) {
	f.lookups = append(f.lookups, text)
	return f.state, nil
}

func (f *fakePhone) put(_ context.Context, _ string, content []byte) error {
	f.delivered = append(f.delivered, string(content))
	return nil
}

func (f *fakePhone) arrive(text string) {
	f.inbox = append(f.inbox, received{id: int64(len(f.inbox) + 1), text: text})
}

func newTestRelay(t *testing.T, f *fakePhone) (*smsRelay, *time.Time, func()) {
	clock := time.Unix(0, 0)
	r := &smsRelay{
		phone: f, number: "0000000000", patience: time.Minute, now: func() time.Time { return clock },
		// This bank answers requests only, as the real one does.
		ask: func(_ context.Context, text string) (string, error) {
			if rest, ok := strings.CutPrefix(text, "request"); ok {
				return "reply" + rest, nil
			}
			return "", nil
		},
	}
	if err := r.start(t.Context()); err != nil {
		t.Fatal(err)
	}
	return r, &clock, func() {
		t.Helper()
		if err := r.step(t.Context()); err != nil {
			t.Fatal(err)
		}
	}
}

func expect(t *testing.T, what string, got []string, want ...string) {
	t.Helper()
	if strings.Join(got, ",") != strings.Join(want, ",") {
		t.Fatalf("%s: got %v, want %v", what, got, want)
	}
}

func TestBothDirectionsCrossTheNetwork(t *testing.T) {
	f := &fakePhone{}
	f.arrive("request-old") // Left from an earlier session.
	_, _, step := newTestRelay(t, f)
	f.outbox = []string{"request1", "request2"}
	step()
	step()
	expect(t, "one at a time", f.composed, "request1")
	expect(t, "nothing skips the network", f.delivered)
	f.arrive("request1")
	step()
	f.arrive("request2")
	step()
	expect(t, "in order", f.composed, "request1", "request2", "reply1")
	f.arrive("reply1")
	step()
	expect(t, "reply reaches the app", f.delivered, "reply1")
}

func TestUnsentMessageDoesNotBlockTheNext(t *testing.T) {
	f := &fakePhone{outbox: []string{"request1", "request2"}}
	_, clock, step := newTestRelay(t, f)
	step()
	*clock = clock.Add(61 * time.Second)
	step()
	expect(t, "moved on", f.composed, "request1", "request2")
	f.arrive("request1") // Late after all.
	f.arrive("request2")
	step()
	step()
	expect(t, "late text still counts", f.composed, "request1", "request2", "reply1")
}

func TestUserIsToldWhenNothingWasSentAsSMS(t *testing.T) {
	var out strings.Builder
	log.SetOutput(&out)
	defer log.SetOutput(os.Stderr)
	f := &fakePhone{outbox: []string{"request1"}}
	_, clock, step := newTestRelay(t, f)
	step()
	step()
	if strings.Contains(out.String(), "NOT SENT") {
		t.Fatal("hint came before the user could react")
	}
	*clock = clock.Add(hintAfter + time.Second)
	step()
	step()
	if strings.Count(out.String(), "NOT SENT AS SMS") != 1 {
		t.Fatalf("want one hint, got: %s", out.String())
	}
	f.state = sent
	step()
	if !strings.Contains(out.String(), "sent as SMS, waiting") {
		t.Fatalf("progress not reported: %s", out.String())
	}
}

func TestParseOutgoing(t *testing.T) {
	for out, want := range map[string]outgoingState{
		"No result found.\n":             notInSMS,
		"Row: 0 type=3\n":                notInSMS,
		"Row: 0 type=6\r\n":              sending,
		"Row: 0 type=5\n":                sendFailed,
		"Row: 0 type=5\nRow: 1 type=2\n": sent,
	} {
		if got := parseOutgoing(out); got != want {
			t.Errorf("%q: got %d, want %d", out, got, want)
		}
	}
}

func TestParseRows(t *testing.T) {
	rows, err := parseRows("Row: 0 _id=7, date=5000, date_sent=2000, body=QPSIM1:a_-B\r\nRow: 1 _id=9, date=1, date_sent=1, body=QPSIM1:b, c\n")
	if err != nil || len(rows) != 2 || rows[0] != (received{7, 3 * time.Second, "QPSIM1:a_-B"}) || rows[1].text != "QPSIM1:b, c" {
		t.Fatalf("got %v, %v", rows, err)
	}
	if rows, err := parseRows("No result found.\n"); err != nil || rows != nil {
		t.Fatalf("got %v, %v", rows, err)
	}
	for _, bad := range []string{"Error while accessing provider:sms\n", "Row: 0 _id=7, date=5, date_sent=2, body=private\n"} {
		if rows, err := parseRows(bad); err == nil || rows != nil || strings.Contains(err.Error(), "private") {
			t.Fatalf("%q: got %v, %v", bad, rows, err)
		}
	}
}

func TestOnlyExpectedTextCanReachTheShell(t *testing.T) {
	for number, text := range map[string]string{
		"0000000000; reboot": "QPSIM1:abc",
		"0000000000":         "QPSIM1:abc; reboot",
		"+910000000000":      "hello",
		"12345":              "QPSIM1:abc",
	} {
		if err := (phone{}).compose(t.Context(), number, text); err == nil || !strings.Contains(err.Error(), "refusing") {
			t.Errorf("%q %q: got %v", number, text, err)
		}
	}
	if _, err := askNumber(strings.NewReader("not a number\n")); err == nil {
		t.Error("accepted a bad number")
	}
	if n, err := askNumber(strings.NewReader("+91 00000 00000\n")); err != nil || n != "+910000000000" {
		t.Errorf("got %q, %v", n, err)
	}
}
