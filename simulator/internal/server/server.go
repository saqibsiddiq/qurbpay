// Package server lets an SMS gateway on this computer pass messages to the simulated bank.
package server

import (
	"context"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"strings"
	"time"

	"qurbpay/simulator/internal/bank"
)

const maxBody = 1024

// Bank is the part of the simulated bank that the gateway may reach.
type Bank interface {
	Handle(ctx context.Context, text string) (string, error)
	Ready(ctx context.Context) error
}

type envelope struct {
	Text string `json:"text"`
}

// New returns the HTTP handler. The gateway sees only encrypted text, and phone numbers never reach the bank.
func New(b Bank, gatewayToken string, log *slog.Logger) http.Handler {
	want := sha256.Sum256([]byte("Bearer " + gatewayToken))
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusNoContent)
	})
	mux.HandleFunc("GET /readyz", func(w http.ResponseWriter, r *http.Request) {
		if err := b.Ready(r.Context()); err != nil {
			log.Error("not ready", "error", err)
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	})
	mux.HandleFunc("POST /v1/messages", func(w http.ResponseWriter, r *http.Request) {
		got := sha256.Sum256([]byte(r.Header.Get("Authorization")))
		if subtle.ConstantTimeCompare(got[:], want[:]) != 1 {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		var in envelope
		decoder := json.NewDecoder(http.MaxBytesReader(w, r.Body, maxBody))
		decoder.DisallowUnknownFields()
		if err := decoder.Decode(&in); err != nil {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		reply, err := b.Handle(r.Context(), in.Text)
		switch {
		case errors.Is(err, bank.ErrDiscarded):
			// 204 tells the gateway to send nothing. The reason is withheld from whoever sent the SMS.
			log.Warn("message discarded")
			w.WriteHeader(http.StatusNoContent)
		case errors.Is(err, bank.ErrRateLimited):
			log.Warn("device rate limited")
			w.WriteHeader(http.StatusTooManyRequests)
		case err != nil:
			log.Error("message failed", "error", err)
			w.WriteHeader(http.StatusServiceUnavailable)
		default:
			log.Info("message answered")
			w.Header().Set("Content-Type", "application/json")
			if err := json.NewEncoder(w).Encode(envelope{Text: reply}); err != nil {
				log.Warn("reply not delivered to gateway", "error", err)
			}
		}
	})
	return mux
}

// Serve runs until the context ends, then lets requests in progress finish.
func Serve(ctx context.Context, address string, handler http.Handler, log *slog.Logger) error {
	listener, err := listenLocal(address)
	if err != nil {
		return err
	}
	server := &http.Server{
		Handler:           handler,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       time.Minute,
		MaxHeaderBytes:    8 << 10,
	}
	log.Info("simulated bank listening, synthetic money only", "address", listener.Addr().String())
	stopped := make(chan error, 1)
	go func() {
		<-ctx.Done()
		deadline, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		stopped <- server.Shutdown(deadline)
	}()
	if err := server.Serve(listener); !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return <-stopped
}

// listenLocal refuses addresses that other machines could reach, because traffic to this server is plain HTTP.
func listenLocal(address string) (net.Listener, error) {
	host, _, err := net.SplitHostPort(address)
	if err != nil {
		return nil, err
	}
	if ip := net.ParseIP(strings.Trim(host, "[]")); ip == nil || !ip.IsLoopback() {
		return nil, fmt.Errorf("%q is not a loopback address such as 127.0.0.1", host)
	}
	return net.Listen("tcp", address)
}
