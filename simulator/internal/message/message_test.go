package message

import (
	"bytes"
	"encoding/hex"
	"encoding/json"
	"flag"
	"os"
	"strings"
	"testing"
)

var (
	bankKey  = bytes.Repeat([]byte{1}, KeySize)
	phoneKey = bytes.Repeat([]byte{2}, KeySize)
	pay      = Pay{Txn: TxnID{1, 2, 3}, IssuedAt: 1_800_000_000, TTLSeconds: 600, AmountPaise: 1050, Payee: "shop@sandbox"}
)

func mustOpen(t *testing.T, text string) any {
	t.Helper()
	sealed, err := Parse(text)
	if err != nil {
		t.Fatal(err)
	}
	request, _, err := sealed.OpenRequest(bankKey)
	if err != nil {
		t.Fatal(err)
	}
	return request
}

func TestRoundTrip(t *testing.T) {
	text, _, err := pay.Seal(bankKey, 7)
	if err != nil {
		t.Fatal(err)
	}
	if got := mustOpen(t, text); got != pay {
		t.Fatalf("got %+v", got)
	}
	status := Status{Txn: pay.Txn, IssuedAt: 5, TTLSeconds: 60}
	text, nonce, err := status.Seal(bankKey, 7)
	if err != nil {
		t.Fatal(err)
	}
	if got := mustOpen(t, text); got != status {
		t.Fatalf("got %+v", got)
	}
	result := Result{Txn: pay.Txn, InReplyTo: nonce, Outcome: Failed, Reason: Expired, AmountPaise: 9, Version: 3, IssuedAt: 8}
	text, err = result.Seal(phoneKey, 7)
	if err != nil {
		t.Fatal(err)
	}
	sealed, err := Parse(text)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := sealed.OpenResult(phoneKey); err != nil || got != result {
		t.Fatalf("got %+v, %v", got, err)
	}
}

func TestLongestMessageFitsOneSMS(t *testing.T) {
	p := pay
	p.Payee = strings.Repeat("a", MaxPayeeLength-len("@sandbox")) + "@sandbox"
	text, _, err := p.Seal(bankKey, 1<<32-1)
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("longest payment: %d characters", len(text))
	if len(text) > MaxChars || strings.Trim(text, "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_:") != "" {
		t.Fatalf("%d characters: %s", len(text), text)
	}
	p.Payee = "a" + p.Payee
	if _, _, err := p.Seal(bankKey, 1); err == nil {
		t.Fatal("overlong payee accepted")
	}
}

func TestEveryAlteredCharacterIsRejected(t *testing.T) {
	text, _, err := pay.Seal(bankKey, 7)
	if err != nil {
		t.Fatal(err)
	}
	const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_:=+/ \n"
	for i := range text {
		for _, c := range alphabet {
			if byte(c) == text[i] {
				continue
			}
			altered := text[:i] + string(c) + text[i+1:]
			if sealed, err := Parse(altered); err == nil {
				if _, _, err := sealed.OpenRequest(bankKey); err == nil {
					t.Fatalf("accepted change at %d to %q", i, c)
				}
			}
		}
		if sealed, err := Parse(text[:i]); err == nil {
			if _, _, err := sealed.OpenRequest(bankKey); err == nil {
				t.Fatalf("accepted message cut at %d", i)
			}
		}
	}
	for _, altered := range []string{text + "A", text + "\n", text + "=", " " + text, text[:20] + "\n" + text[20:]} {
		if sealed, err := Parse(altered); err == nil {
			if _, _, err := sealed.OpenRequest(bankKey); err == nil {
				t.Fatalf("accepted %q", altered)
			}
		}
	}
}

func TestMessageCannotBeReflectedOrReadWithAnotherKey(t *testing.T) {
	text, _, _ := pay.Seal(bankKey, 7)
	sealed, _ := Parse(text)
	if _, _, err := sealed.OpenRequest(phoneKey); err == nil {
		t.Fatal("opened with the wrong key")
	}
	// Even if both directions shared a key by mistake, a reply is not a request.
	reply, _ := Result{Outcome: Success}.Seal(bankKey, 7)
	sealed, _ = Parse(reply)
	if _, _, err := sealed.OpenRequest(bankKey); err == nil {
		t.Fatal("reply accepted as request")
	}
}

func TestUnsafePaymentsCannotBeSealedOrOpened(t *testing.T) {
	for name, change := range map[string]func(*Pay){
		"zero amount":  func(p *Pay) { p.AmountPaise = 0 },
		"no lifetime":  func(p *Pay) { p.TTLSeconds = 0 },
		"too long":     func(p *Pay) { p.TTLSeconds = 3601 },
		"real address": func(p *Pay) { p.Payee = "someone@realbank" },
		"upper case":   func(p *Pay) { p.Payee = "Shop@sandbox" },
		"line break":   func(p *Pay) { p.Payee = "shop@sandbox\n" },
	} {
		p := pay
		change(&p)
		if _, _, err := p.Seal(bankKey, 7); err == nil {
			t.Errorf("%s: sealed", name)
		}
		// Build the same bytes by hand, as a faulty or hostile enrolled phone could.
		good, _ := pay.encode()
		raw := append([]byte{}, good[:17]...)
		raw = append(raw, good[17:21]...)
		raw = append(raw, byte(p.TTLSeconds>>8), byte(p.TTLSeconds), 0, 0, byte(p.AmountPaise>>8), byte(p.AmountPaise))
		raw = append(raw, p.Payee...)
		text, _, err := seal(bankKey, toBank, 7, Nonce{}, raw)
		if err != nil {
			t.Fatal(err)
		}
		sealed, _ := Parse(text)
		if _, _, err := sealed.OpenRequest(bankKey); err == nil {
			t.Errorf("%s: opened", name)
		}
	}
}

func FuzzParse(f *testing.F) {
	text, _, _ := pay.Seal(bankKey, 7)
	f.Add(text)
	f.Add(Prefix)
	f.Fuzz(func(t *testing.T, text string) {
		sealed, err := Parse(text)
		if err != nil {
			return
		}
		sealed.OpenRequest(bankKey)
		sealed.OpenResult(phoneKey)
	})
}

// FuzzPlaintext covers authenticated content, which an enrolled phone controls completely.
func FuzzPlaintext(f *testing.F) {
	good, _ := pay.encode()
	f.Add(good)
	f.Fuzz(func(t *testing.T, plaintext []byte) {
		text, _, err := seal(bankKey, toBank, 7, Nonce{}, plaintext)
		if err != nil {
			return
		}
		sealed, err := Parse(text)
		if err != nil {
			return
		}
		request, _, err := sealed.OpenRequest(bankKey)
		if p, ok := request.(Pay); err == nil && ok {
			if again, err := p.encode(); err != nil || !bytes.Equal(again, plaintext) {
				t.Fatalf("two encodings for one payment: %x", plaintext)
			}
		}
	})
}

var update = flag.Bool("update", false, "rewrite testdata/vectors.json")

// TestVectors pins the wire format. The Android client must reproduce the same file.
func TestVectors(t *testing.T) {
	type vector struct{ Name, Key, Nonce, Plaintext, Text string }
	nonce := Nonce{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}
	payBytes, _ := pay.encode()
	statusBytes, _ := Status{Txn: pay.Txn, IssuedAt: pay.IssuedAt, TTLSeconds: 60}.encode()
	resultBytes := Result{
		Txn: pay.Txn, InReplyTo: nonce, Outcome: Success, AmountPaise: 1050, Version: 1, IssuedAt: pay.IssuedAt + 5,
	}.encode()
	var vectors []vector
	for _, v := range []struct {
		name      string
		key       []byte
		dir       direction
		plaintext []byte
	}{{"pay", bankKey, toBank, payBytes}, {"status", bankKey, toBank, statusBytes}, {"result", phoneKey, toPhone, resultBytes}} {
		text, _, err := seal(v.key, v.dir, 7, nonce, v.plaintext)
		if err != nil {
			t.Fatal(err)
		}
		vectors = append(vectors, vector{
			v.name, hex.EncodeToString(v.key), hex.EncodeToString(nonce[:]), hex.EncodeToString(v.plaintext), text,
		})
	}
	got, _ := json.MarshalIndent(vectors, "", "  ")
	got = append(got, '\n')
	if *update {
		if err := os.WriteFile("testdata/vectors.json", got, 0o644); err != nil {
			t.Fatal(err)
		}
	}
	want, err := os.ReadFile("testdata/vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, want) {
		t.Fatal("wire format changed: existing phones could no longer talk to the bank")
	}
}
