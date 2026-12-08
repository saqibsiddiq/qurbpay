package main

import (
	"sync"
	"sync/atomic"
	"testing"
)

func TestNetworkFaults(t *testing.T) {
	for name, c := range map[string]struct {
		network network
		want    int32
	}{
		"reliable":        {network{}, 1},
		"losing":          {network{loss: 1}, 0},
		"duplicating":     {network{duplicate: 1}, 2},
		"loss goes first": {network{loss: 1, duplicate: 1}, 0},
	} {
		var wg sync.WaitGroup
		var delivered atomic.Int32
		copies := c.network.carry(t.Context(), &wg, func() { delivered.Add(1) })
		wg.Wait()
		if delivered.Load() != c.want || int32(copies) != c.want {
			t.Errorf("%s: delivered %d, reported %d, want %d", name, delivered.Load(), copies, c.want)
		}
	}
}

func TestTokenStaysOnThisComputer(t *testing.T) {
	for address, ok := range map[string]bool{
		"http://127.0.0.1:8099":             true,
		"http://[::1]:8099":                 true,
		"http://192.168.1.9:8099":           false,
		"http://example.invalid":            false,
		"http://127.0.0.1@example.invalid/": false,
		"http://127.0.0.1.example.invalid":  false,
		"file:///etc/passwd":                false,
	} {
		if err := checkLocal(address); (err == nil) != ok {
			t.Errorf("%s: got %v", address, err)
		}
	}
}

func TestFolderNamesCannotLeaveTheAppFiles(t *testing.T) {
	for _, name := range []string{"..", ".", "../databases", "a/b", "a b", "a;b", ""} {
		if safeName.MatchString(name) {
			t.Errorf("accepted %q", name)
		}
	}
}

func TestOnePhoneListedTwiceIsChosenByName(t *testing.T) {
	const address, name = "192.0.2.1:40259", "adb-TEST-abc._adb-tls-connect._tcp"
	list := "List of devices attached\n" + address + "\tdevice\n" + name + "\tdevice\nother\tunauthorized\nthird\toffline\n\n"
	serials := connected(list)
	if len(serials) != 2 {
		t.Fatalf("usable devices: %q", serials)
	}
	same := func(string) (string, error) { return "TEST", nil }
	for _, order := range [][]string{{address, name}, {name, address}} {
		if got, err := choose(order, same); err != nil || got != name {
			t.Errorf("chose %q, %v", got, err)
		}
	}
	if got, err := choose([]string{address}, nil); err != nil || got != address {
		t.Errorf("single device: %q, %v", got, err)
	}
}

func TestRelayNeverGuessesBetweenPhones(t *testing.T) {
	for what, identity := range map[string]func(string) (string, error){
		"different phones": func(s string) (string, error) { return s, nil },
		"unknown identity": func(string) (string, error) { return "", nil },
	} {
		if got, err := choose([]string{"a", "b"}, identity); err == nil {
			t.Errorf("%s: chose %q", what, got)
		}
	}
	if _, err := choose(nil, nil); err == nil {
		t.Error("no phone was accepted")
	}
}
