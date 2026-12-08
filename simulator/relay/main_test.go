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
