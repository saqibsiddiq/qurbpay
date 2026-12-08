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
