// Package message encodes simulated payment messages so that each fits in one SMS.
//
// This is a laboratory protocol for synthetic money. It must never carry UPI PINs,
// OTPs, bank credentials or real payment instructions.
//
// On the wire: Prefix + base64url(device ID (4) | nonce (12) | AES-256-GCM ciphertext and tag).
// The prefix, direction and device ID are authenticated as additional data.
package message

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"encoding/base64"
	"encoding/binary"
	"errors"
	"fmt"
	"regexp"
	"strings"
	"time"
)

const (
	// Prefix names the simulation and protocol version in every message.
	Prefix = "QPSIM1:"
	// MaxChars is one GSM-7 SMS. Every character used here is in the basic GSM-7 alphabet.
	MaxChars = 160
	KeySize  = 32
	// MaxTTL bounds how long a delayed payment request may still take effect.
	MaxTTL = time.Hour
	// MaxPayeeLength is what remains in one SMS after the fixed fields.
	MaxPayeeLength = 55

	nonceSize  = 12
	headerSize = 4 + nonceSize
)

type (
	DeviceID uint32
	TxnID    [16]byte
	Nonce    [nonceSize]byte
)

// direction separates requests from replies in the authenticated data, on top of using different keys.
type direction byte

const (
	toBank  direction = 1
	toPhone direction = 2
)

const (
	kindPay    = 1
	kindStatus = 2
	kindResult = 3
)

type Outcome byte

const (
	Success Outcome = 1
	Failed  Outcome = 2
	// Reversed means a successful payment was returned in full.
	Reversed Outcome = 3
	// NotFound is final only if the reply was issued after the payment request expired.
	// Before that, a delayed request may still arrive and succeed.
	NotFound Outcome = 4
	// Conflict means the transaction ID already belongs to a different payment. It says nothing about either outcome.
	Conflict Outcome = 5
)

type Reason byte

const (
	NoReason            Reason = 0
	Expired             Reason = 1
	ClockAhead          Reason = 2
	InvalidPayee        Reason = 3
	InsufficientBalance Reason = 4
	LimitExceeded       Reason = 5
)

// Pay asks the simulated bank to move synthetic money once.
type Pay struct {
	Txn         TxnID
	IssuedAt    uint32 // Unix seconds
	TTLSeconds  uint16
	AmountPaise uint32
	Payee       string
}

func (p Pay) ExpiresAt() int64 { return int64(p.IssuedAt) + int64(p.TTLSeconds) }

// Status asks for the outcome of an earlier Pay and never moves money.
type Status struct {
	Txn        TxnID
	IssuedAt   uint32
	TTLSeconds uint16
}

func (s Status) ExpiresAt() int64 { return int64(s.IssuedAt) + int64(s.TTLSeconds) }

// Result answers one Pay or Status message.
type Result struct {
	Txn TxnID
	// InReplyTo is the nonce of the message being answered.
	InReplyTo   Nonce
	Outcome     Outcome
	Reason      Reason
	AmountPaise uint32
	// Version rises whenever the outcome changes, so an older reply that arrives late can be ignored.
	Version  uint32
	IssuedAt uint32
}

// ErrInvalid is deliberately uninformative: callers must not learn why a message failed to authenticate.
var ErrInvalid = errors.New("invalid message")

// base64 is strict so that each message has exactly one valid spelling.
var encoding = base64.RawURLEncoding.Strict()

var payeePattern = regexp.MustCompile(`^[a-z0-9][a-z0-9._-]*@sandbox$`)

// ValidPayee accepts only synthetic addresses.
func ValidPayee(payee string) bool {
	return len(payee) <= MaxPayeeLength && payeePattern.MatchString(payee)
}

// Sealed is a message whose sender has not been authenticated yet.
type Sealed struct {
	Device     DeviceID
	Nonce      Nonce
	ciphertext []byte
}

// Parse checks only the outer form.
func Parse(text string) (Sealed, error) {
	body, ok := strings.CutPrefix(text, Prefix)
	// Go's decoder skips line breaks even in strict mode.
	if !ok || len(text) > MaxChars || strings.ContainsAny(body, "\r\n") {
		return Sealed{}, ErrInvalid
	}
	raw, err := encoding.DecodeString(body)
	if err != nil || len(raw) <= headerSize {
		return Sealed{}, ErrInvalid
	}
	return Sealed{
		Device:     DeviceID(binary.BigEndian.Uint32(raw)),
		Nonce:      Nonce(raw[4:headerSize]),
		ciphertext: raw[headerSize:],
	}, nil
}

// OpenRequest authenticates a message to the bank and returns a Pay or Status
// together with the exact plaintext, which identifies the request's content.
func (s Sealed) OpenRequest(key []byte) (request any, plaintext []byte, err error) {
	plaintext, err = s.open(key, toBank)
	if err != nil {
		return nil, nil, err
	}
	switch {
	case len(plaintext) > 27 && plaintext[0] == kindPay:
		p := Pay{
			Txn:         TxnID(plaintext[1:17]),
			IssuedAt:    binary.BigEndian.Uint32(plaintext[17:]),
			TTLSeconds:  binary.BigEndian.Uint16(plaintext[21:]),
			AmountPaise: binary.BigEndian.Uint32(plaintext[23:]),
			Payee:       string(plaintext[27:]),
		}
		if p.validate() != nil {
			return nil, nil, ErrInvalid
		}
		return p, plaintext, nil
	case len(plaintext) == 23 && plaintext[0] == kindStatus:
		q := Status{
			Txn:        TxnID(plaintext[1:17]),
			IssuedAt:   binary.BigEndian.Uint32(plaintext[17:]),
			TTLSeconds: binary.BigEndian.Uint16(plaintext[21:]),
		}
		if !validTTL(q.TTLSeconds) {
			return nil, nil, ErrInvalid
		}
		return q, plaintext, nil
	}
	return nil, nil, ErrInvalid
}

// OpenResult authenticates a message from the bank.
func (s Sealed) OpenResult(key []byte) (Result, error) {
	b, err := s.open(key, toPhone)
	if err != nil {
		return Result{}, err
	}
	if len(b) != 43 || b[0] != kindResult {
		return Result{}, ErrInvalid
	}
	r := Result{
		Txn:         TxnID(b[1:17]),
		InReplyTo:   Nonce(b[17:29]),
		Outcome:     Outcome(b[29]),
		Reason:      Reason(b[30]),
		AmountPaise: binary.BigEndian.Uint32(b[31:]),
		Version:     binary.BigEndian.Uint32(b[35:]),
		IssuedAt:    binary.BigEndian.Uint32(b[39:]),
	}
	if r.Outcome < Success || r.Outcome > Conflict || r.Reason > LimitExceeded {
		return Result{}, ErrInvalid
	}
	return r, nil
}

func (p Pay) Seal(key []byte, device DeviceID) (string, Nonce, error) {
	plaintext, err := p.encode()
	if err != nil {
		return "", Nonce{}, err
	}
	return seal(key, toBank, device, randomNonce(), plaintext)
}

func (s Status) Seal(key []byte, device DeviceID) (string, Nonce, error) {
	plaintext, err := s.encode()
	if err != nil {
		return "", Nonce{}, err
	}
	return seal(key, toBank, device, randomNonce(), plaintext)
}

func (r Result) Seal(key []byte, device DeviceID) (string, error) {
	text, _, err := seal(key, toPhone, device, randomNonce(), r.encode())
	return text, err
}

func (p Pay) validate() error {
	if p.AmountPaise == 0 || !validTTL(p.TTLSeconds) || !ValidPayee(p.Payee) {
		return errors.New("payment needs a positive amount, a valid lifetime and a sandbox payee")
	}
	return nil
}

func validTTL(seconds uint16) bool {
	return seconds > 0 && time.Duration(seconds)*time.Second <= MaxTTL
}

func (p Pay) encode() ([]byte, error) {
	if err := p.validate(); err != nil {
		return nil, err
	}
	b := append([]byte{kindPay}, p.Txn[:]...)
	b = binary.BigEndian.AppendUint32(b, p.IssuedAt)
	b = binary.BigEndian.AppendUint16(b, p.TTLSeconds)
	b = binary.BigEndian.AppendUint32(b, p.AmountPaise)
	return append(b, p.Payee...), nil
}

func (s Status) encode() ([]byte, error) {
	if !validTTL(s.TTLSeconds) {
		return nil, errors.New("status request needs a valid lifetime")
	}
	b := append([]byte{kindStatus}, s.Txn[:]...)
	b = binary.BigEndian.AppendUint32(b, s.IssuedAt)
	return binary.BigEndian.AppendUint16(b, s.TTLSeconds), nil
}

func (r Result) encode() []byte {
	b := append([]byte{kindResult}, r.Txn[:]...)
	b = append(b, r.InReplyTo[:]...)
	b = append(b, byte(r.Outcome), byte(r.Reason))
	b = binary.BigEndian.AppendUint32(b, r.AmountPaise)
	b = binary.BigEndian.AppendUint32(b, r.Version)
	return binary.BigEndian.AppendUint32(b, r.IssuedAt)
}

// randomNonce is safe for far more messages per key than SMS could carry (about 2^32).
func randomNonce() Nonce {
	var n Nonce
	rand.Read(n[:]) // Never fails: Go aborts the program if the system has no randomness.
	return n
}

func seal(key []byte, dir direction, device DeviceID, nonce Nonce, plaintext []byte) (string, Nonce, error) {
	aead, err := newAEAD(key)
	if err != nil {
		return "", Nonce{}, err
	}
	raw := binary.BigEndian.AppendUint32(nil, uint32(device))
	raw = append(raw, nonce[:]...)
	raw = aead.Seal(raw, nonce[:], plaintext, additionalData(dir, device))
	text := Prefix + encoding.EncodeToString(raw)
	if len(text) > MaxChars {
		return "", Nonce{}, fmt.Errorf("message needs %d characters, limit is %d", len(text), MaxChars)
	}
	return text, nonce, nil
}

func (s Sealed) open(key []byte, dir direction) ([]byte, error) {
	aead, err := newAEAD(key)
	if err != nil {
		return nil, err
	}
	plaintext, err := aead.Open(nil, s.Nonce[:], s.ciphertext, additionalData(dir, s.Device))
	if err != nil {
		return nil, ErrInvalid
	}
	return plaintext, nil
}

func additionalData(dir direction, device DeviceID) []byte {
	return binary.BigEndian.AppendUint32(append([]byte(Prefix), byte(dir)), uint32(device))
}

func newAEAD(key []byte) (cipher.AEAD, error) {
	if len(key) != KeySize {
		return nil, fmt.Errorf("key must be %d bytes", KeySize)
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	return cipher.NewGCM(block)
}
