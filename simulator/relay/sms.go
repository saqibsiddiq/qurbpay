package main

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"io"
	"log"
	"os"
	"os/exec"
	"regexp"
	"strconv"
	"strings"
	"time"
)

// Real SMS with a single phone, which texts its own number. For each message the relay opens the phone's
// messaging app with the text filled in, and the user decides whether to send it. When the text comes back
// from the mobile network, the relay passes it on.

// received is a simulation text in the phone's SMS inbox.
type received struct {
	id int64
	// transit is the time from the network's timestamp to arrival. Both clocks have limited accuracy.
	transit time.Duration
	text    string
}

type outgoingState int

const (
	notInSMS outgoingState = iota // Not sent yet, or sent as RCS chat, which is stored elsewhere.
	sending
	sent
	sendFailed
)

type smsPhone interface {
	collect(ctx context.Context) ([]string, error)
	compose(ctx context.Context, number, text string) error
	receivedAfter(ctx context.Context, id int64) ([]received, error)
	// outgoing reports what the phone's SMS storage says about a text it was asked to send.
	outgoing(ctx context.Context, text string) (outgoingState, error)
	put(ctx context.Context, name string, content []byte) error
}

// hintAfter leaves the user time to read the message and tap Send.
const hintAfter = 25 * time.Second

var (
	phoneNumber = regexp.MustCompile(`^\+?[0-9]{10,13}$`)
	// safeText covers everything the protocol can produce, and nothing with a meaning in a shell.
	safeText = regexp.MustCompile(`^QPSIM1:[A-Za-z0-9_-]{1,153}$`)
	smsRow   = regexp.MustCompile(`^Row: \d+ _id=(\d+), date=(\d+), date_sent=(\d+), body=(QPSIM1:.*)$`)
)

// compose only fills in the message. Sending it is up to the user.
func (p phone) compose(ctx context.Context, number, text string) error {
	if !phoneNumber.MatchString(number) || !safeText.MatchString(text) {
		return errors.New("refusing to compose an unexpected message")
	}
	out, err := p.adb(ctx, nil, fmt.Sprintf("am start -a android.intent.action.SENDTO -d smsto:%s --es sms_body %s", number, text))
	if err == nil && strings.Contains(string(out), "Error") {
		err = errors.New("the messaging app could not be opened")
	}
	return err
}

// receivedAfter asks the phone only for texts that start with the simulation's prefix.
// Other messages are filtered out on the phone and never reach this computer.
func (p phone) receivedAfter(ctx context.Context, id int64) ([]received, error) {
	out, err := p.adb(ctx, nil, fmt.Sprintf(
		`content query --uri content://sms/inbox --projection _id:date:date_sent:body --where "body LIKE 'QPSIM1:%%' AND _id > %d" --sort "_id ASC"`, id))
	if err != nil {
		return nil, err
	}
	return parseRows(string(out))
}

func (p phone) outgoing(ctx context.Context, text string) (outgoingState, error) {
	if !safeText.MatchString(text) {
		return notInSMS, errors.New("refusing to look up an unexpected message")
	}
	out, err := p.adb(ctx, nil, fmt.Sprintf(
		`content query --uri content://sms --projection type --where "body = '%s' AND type <> 1"`, text))
	if err != nil {
		return notInSMS, err
	}
	return parseOutgoing(string(out)), nil
}

// parseOutgoing reads Android's message types: 2 sent, 4 outbox, 5 failed, 6 queued. A draft (3) is not sent.
func parseOutgoing(out string) outgoingState {
	state := notInSMS
	for line := range strings.Lines(out) {
		_, kind, _ := strings.Cut(strings.TrimSpace(line), " type=")
		switch kind {
		case "2":
			return sent
		case "4", "6":
			state = sending
		case "5":
			state = sendFailed
		}
	}
	return state
}

func parseRows(out string) ([]received, error) {
	var rows []received
	for line := range strings.Lines(out) {
		line = strings.TrimRight(line, "\r\n")
		if !strings.HasPrefix(line, "Row: ") {
			if line == "" || line == "No result found." {
				continue
			}
			return nil, errors.New("the phone did not allow or understand the SMS query")
		}
		m := smsRow.FindStringSubmatch(line)
		if m == nil {
			return nil, errors.New("unexpected SMS row format")
		}
		id, err1 := strconv.ParseInt(m[1], 10, 64)
		arrived, err2 := strconv.ParseInt(m[2], 10, 64)
		sent, err3 := strconv.ParseInt(m[3], 10, 64)
		if err := errors.Join(err1, err2, err3); err != nil {
			return nil, err
		}
		rows = append(rows, received{id, time.Duration(arrived-sent) * time.Millisecond, m[4]})
	}
	return rows, nil
}

type smsRelay struct {
	phone  smsPhone
	ask    func(ctx context.Context, text string) (string, error)
	number string
	now    func() time.Time
	// patience is how long to wait for a text before offering the next one.
	patience time.Duration

	lastID  int64
	queue   []string
	waiting string // The text on offer or in transit.
	since   time.Time
	state   outgoingState
	hinted  bool
}

// start skips simulation texts left from earlier sessions.
func (r *smsRelay) start(ctx context.Context) error {
	old, err := r.phone.receivedAfter(ctx, 0)
	for _, row := range old {
		r.lastID = max(r.lastID, row.id)
	}
	return err
}

func (r *smsRelay) step(ctx context.Context) error {
	texts, err := r.phone.collect(ctx)
	r.queue = append(r.queue, texts...)
	if err != nil {
		return err
	}
	rows, err := r.phone.receivedAfter(ctx, r.lastID)
	if err != nil {
		return err
	}
	for _, row := range rows {
		r.lastID = row.id
		if row.text == r.waiting {
			r.waiting = ""
			log.Printf("SMS arrived unchanged: %d characters, %v in the network, %v since it was shown",
				len(row.text), row.transit, r.now().Sub(r.since).Round(time.Second))
		} else {
			log.Printf("another simulation SMS arrived: %d characters, late, repeated or changed on the way", len(row.text))
		}
		if err := r.passOn(ctx, row.text); err != nil {
			return err
		}
	}
	if r.waiting != "" {
		if err := r.reportProgress(ctx); err != nil {
			return err
		}
	}
	if r.waiting != "" && r.now().Sub(r.since) > r.patience {
		log.Printf("SMS not seen for %v, treating it as lost", r.patience)
		r.waiting = ""
	}
	if r.waiting == "" && len(r.queue) > 0 {
		next := r.queue[0]
		r.queue = r.queue[1:]
		if err := r.phone.compose(ctx, r.number, next); err != nil {
			return err
		}
		r.waiting, r.since, r.state, r.hinted = next, r.now(), notInSMS, false
		log.Printf("message shown on the phone, tap Send there (%d more waiting)", len(r.queue))
	}
	return nil
}

// reportProgress tells the user what is holding up the current text.
func (r *smsRelay) reportProgress(ctx context.Context) error {
	state, err := r.phone.outgoing(ctx, r.waiting)
	if err != nil {
		return err
	}
	if state != r.state {
		r.state = state
		switch state {
		case sending:
			log.Print("the phone is sending it")
		case sent:
			log.Print("sent as SMS, waiting for it to come back")
		case sendFailed:
			log.Print("the phone could not send it, check signal and balance")
		}
	}
	if state == notInSMS && !r.hinted && r.now().Sub(r.since) > hintAfter {
		r.hinted = true
		log.Print("NOT SENT AS SMS YET. If you have not tapped Send, do it now. " +
			"If you have, Messages used RCS chat: turn off Wi-Fi and mobile data, or turn off RCS chats in Messages settings")
	}
	return nil
}

// passOn offers each text to the bank first. Both directions arrive from the same number, but the encryption
// tells them apart: the bank stays silent unless the text is a request, and the phone accepts only replies.
func (r *smsRelay) passOn(ctx context.Context, text string) error {
	reply, err := r.ask(ctx, text)
	if err != nil {
		return fmt.Errorf("message lost: %w", err)
	}
	if reply != "" {
		r.queue = append(r.queue, reply)
		return nil
	}
	return r.phone.put(ctx, "inbox/"+newName(), []byte(text))
}

// hideTyping turns off terminal echo and returns a function that restores it. It does nothing outside a terminal.
func hideTyping() func() {
	stty := func(mode string) error {
		cmd := exec.Command("stty", mode)
		cmd.Stdin = os.Stdin
		return cmd.Run()
	}
	if stty("-echo") != nil {
		return func() {}
	}
	return func() { stty("echo"); fmt.Println() }
}

// askNumber keeps the phone number out of the shell history and the log.
func askNumber(in io.Reader) (string, error) {
	fmt.Println(`Real SMS mode, with fake money.
Each payment needs about 2 texts from this phone to itself, which your operator may charge for.
The relay reads only texts that start with QPSIM1: and you tap Send for each one.
Type this phone's own number and press Enter. It stays hidden while you type:`)
	line, err := bufio.NewReader(in).ReadString('\n')
	if err != nil {
		return "", err
	}
	number := strings.ReplaceAll(strings.TrimSpace(line), " ", "")
	if !phoneNumber.MatchString(number) {
		return "", errors.New("that does not look like a phone number")
	}
	return number, nil
}

func (r *smsRelay) run(ctx context.Context) error {
	if err := r.start(ctx); err != nil {
		return err
	}
	log.Print("ready, send a fake payment in QurbPay Demo; press Ctrl+C here to stop")
	var problems changes
	for {
		if err := r.step(ctx); ctx.Err() == nil {
			problems.report(err)
		}
		select {
		case <-time.After(time.Second):
		case <-ctx.Done():
			return ctx.Err()
		}
	}
}
