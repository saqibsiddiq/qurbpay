package main

import (
	"bytes"
	"crypto/rand"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"qurbpay/simulator/internal/bank"
	"qurbpay/simulator/internal/message"
)

// TestKilledServerNeverChargesTwice runs the real program, kills it without warning during payments
// several times, and resends every message after each restart.
func TestKilledServerNeverChargesTwice(t *testing.T) {
	dir := t.TempDir()
	program, data, keys := filepath.Join(dir, "simulator"), filepath.Join(dir, "data"), filepath.Join(dir, "keys.json")
	if out, err := exec.Command("go", "build", "-o", program, ".").CombinedOutput(); err != nil {
		t.Fatalf("%v: %s", err, out)
	}
	cli := func(args ...string) string {
		t.Helper()
		out, err := exec.Command(program, append([]string{"-data", data}, args...)...).CombinedOutput()
		if err != nil {
			t.Fatalf("%v: %v: %s", args, err, out)
		}
		return strings.TrimSpace(string(out))
	}
	cli("open-account", "payer@sandbox", "100000")
	cli("open-account", "shop@sandbox", "0")
	if out := cli("enrol", "phone", "payer@sandbox", keys); strings.Contains(out, "Key") {
		t.Fatal("keys were printed")
	}
	var phone bank.Enrolment
	content, err := os.ReadFile(keys)
	if err != nil {
		t.Fatal(err)
	}
	if err := json.Unmarshal(content, &phone); err != nil {
		t.Fatal(err)
	}

	port, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	address := port.Addr().String()
	port.Close()
	start := func() *exec.Cmd {
		t.Helper()
		server := exec.Command(program, "-data", data, "serve", address)
		if err := server.Start(); err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { server.Process.Kill() })
		for range 100 {
			if r, err := http.Get("http://" + address + "/readyz"); err == nil {
				r.Body.Close()
				if r.StatusCode == http.StatusNoContent {
					return server
				}
			}
			time.Sleep(50 * time.Millisecond)
		}
		t.Fatal("server did not become ready")
		return nil
	}

	const payments, amount = 18, 100
	texts := make([]string, payments) // Fewer than the rate limit, which a restart resets.
	for i := range texts {
		p := message.Pay{IssuedAt: uint32(time.Now().Unix()), TTLSeconds: 600, AmountPaise: amount, Payee: "shop@sandbox"}
		rand.Read(p.Txn[:])
		if texts[i], _, err = p.Seal(phone.ToBankKey, phone.Device); err != nil {
			t.Fatal(err)
		}
	}
	var token []byte
	sendAll := func() (answered int) {
		var wg sync.WaitGroup
		var mu sync.Mutex
		for _, text := range texts {
			wg.Go(func() {
				body, _ := json.Marshal(map[string]string{"text": text})
				r, _ := http.NewRequest("POST", "http://"+address+"/v1/messages", bytes.NewReader(body))
				r.Header.Set("Authorization", "Bearer "+strings.TrimSpace(string(token)))
				if resp, err := http.DefaultClient.Do(r); err == nil {
					resp.Body.Close()
					if resp.StatusCode == http.StatusOK {
						mu.Lock()
						answered++
						mu.Unlock()
					}
				}
			})
		}
		wg.Wait()
		return answered
	}

	for delay := time.Duration(0); delay < 24*time.Millisecond; delay += 3 * time.Millisecond {
		server := start()
		if token, err = os.ReadFile(filepath.Join(data, "gateway-token")); err != nil {
			t.Fatal(err)
		}
		timer := time.AfterFunc(delay, func() { server.Process.Kill() })
		answered := sendAll()
		timer.Stop()
		server.Process.Kill()
		server.Wait()
		t.Logf("killed after %v: %d of %d answered, shop has %s", delay, answered, payments, cli("balance", "shop@sandbox"))
		cli("verify")
	}
	server := start()
	if answered := sendAll(); answered != payments {
		t.Fatalf("%d of %d answered after recovery", answered, payments)
	}
	if got, want := cli("balance", "shop@sandbox"), fmt.Sprint(payments*amount); got != want {
		t.Fatalf("shop has %s paise, want %s", got, want)
	}
	cli("verify")
	if err := server.Process.Signal(os.Interrupt); err != nil {
		t.Fatal(err)
	}
	if err := server.Wait(); err != nil {
		t.Fatalf("did not stop cleanly: %v", err)
	}
}
