// Command simulator runs a simulated bank for testing QurbPay over SMS. It holds synthetic money only.
package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io/fs"
	"log/slog"
	"os"
	"os/signal"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"

	"qurbpay/simulator/internal/bank"
	"qurbpay/simulator/internal/message"
	"qurbpay/simulator/internal/server"
)

const usage = `Simulated bank for QurbPay. Synthetic money only.

Usage: simulator [-data DIR] COMMAND

  open-account VPA PAISE       create an account such as shop@sandbox with a balance
  enrol LABEL VPA FILE         create device keys for an account and write them to FILE
  revoke DEVICE                block a device
  reverse DEVICE TXN           return a successful payment
  balance VPA                  show a balance in paise
  verify                       recompute the books from the ledger
  serve [ADDRESS]              accept messages from a local SMS gateway (default 127.0.0.1:8099)
`

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if err := run(ctx); err != nil {
		fmt.Fprintln(os.Stderr, "error:", err)
		os.Exit(1)
	}
}

func run(ctx context.Context) error {
	flag.Usage = func() { fmt.Fprint(os.Stderr, usage) }
	data := flag.String("data", "data", "directory for the database and gateway token")
	flag.Parse()
	command, args := flag.Arg(0), flag.Args()
	if len(args) > 0 {
		args = args[1:]
	}
	wantArgs := map[string]int{"open-account": 2, "enrol": 3, "revoke": 1, "reverse": 2, "balance": 1, "verify": 0}
	if n, known := wantArgs[command]; (!known && command != "serve") || (known && len(args) != n) || len(args) > 3 {
		flag.Usage()
		return errors.New("unknown command or wrong number of arguments")
	}

	if err := os.MkdirAll(*data, 0o700); err != nil {
		return err
	}
	b, err := bank.Open(ctx, filepath.Join(*data, "simulator.db"), bank.DefaultLimits, time.Now)
	if err != nil {
		return err
	}
	defer b.Close()

	switch command {
	case "open-account":
		paise, err := strconv.ParseInt(args[1], 10, 64)
		if err != nil {
			return err
		}
		return b.OpenAccount(ctx, args[0], paise)
	case "enrol":
		return enrol(ctx, b, args[0], args[1], args[2])
	case "revoke":
		device, err := parseDevice(args[0])
		if err != nil {
			return err
		}
		return b.Revoke(ctx, device)
	case "reverse":
		device, err := parseDevice(args[0])
		if err != nil {
			return err
		}
		txn, err := hex.DecodeString(strings.ReplaceAll(args[1], "-", ""))
		if err != nil || len(txn) != len(message.TxnID{}) {
			return errors.New("transaction ID must be a UUID")
		}
		return b.Reverse(ctx, device, message.TxnID(txn))
	case "balance":
		paise, err := b.Balance(ctx, args[0])
		if err != nil {
			return err
		}
		fmt.Println(paise)
		return nil
	case "verify":
		if err := b.Verify(ctx); err != nil {
			return err
		}
		fmt.Println("ledger is consistent")
		return nil
	default:
		address := "127.0.0.1:8099"
		if len(args) > 0 {
			address = args[0]
		}
		token, err := gatewayToken(filepath.Join(*data, "gateway-token"))
		if err != nil {
			return err
		}
		log := slog.New(slog.NewJSONHandler(os.Stderr, nil))
		return server.Serve(ctx, address, server.New(b, token, log), log)
	}
}

// enrol writes the keys to a new private file so that they do not end up in terminal history.
func enrol(ctx context.Context, b *bank.Bank, label, vpa, path string) error {
	file, err := os.OpenFile(path, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o600)
	if err != nil {
		return err
	}
	e, err := b.Enrol(ctx, label, vpa)
	if err == nil {
		err = json.NewEncoder(file).Encode(e)
	}
	if err = errors.Join(err, file.Close()); err != nil {
		return errors.Join(err, os.Remove(path))
	}
	fmt.Printf("device %d enrolled, keys written to %s\n", e.Device, path)
	return nil
}

func parseDevice(text string) (message.DeviceID, error) {
	id, err := strconv.ParseUint(text, 10, 32)
	return message.DeviceID(id), err
}

// gatewayToken reads the shared secret for the SMS gateway, creating it on first use.
func gatewayToken(path string) (string, error) {
	stored, err := os.ReadFile(path)
	if err == nil {
		if token := strings.TrimSpace(string(stored)); len(token) >= 26 {
			return token, nil
		}
		return "", fmt.Errorf("%s does not contain a usable token", path)
	}
	if !errors.Is(err, fs.ErrNotExist) {
		return "", err
	}
	token := rand.Text()
	return token, os.WriteFile(path, []byte(token+"\n"), 0o600)
}
