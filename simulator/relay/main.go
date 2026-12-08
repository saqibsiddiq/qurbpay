// Command relay stands in for the SMS network during lab tests. It carries encrypted messages between the
// debug build of QurbPay and the simulated bank over ADB, and can lose, duplicate and delay them.
// With -sms the messages cross the real mobile network instead; see sms.go.
package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"log"
	"math/rand/v2"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"time"
)

// network decides what happens to each message.
type network struct {
	loss, duplicate float64
	maxDelay        time.Duration
}

// carry calls deliver zero, one or two times, each after its own delay, without blocking.
func (n network) carry(ctx context.Context, wg *sync.WaitGroup, deliver func()) (copies int) {
	copies = 1
	if rand.Float64() < n.loss {
		copies = 0
	} else if rand.Float64() < n.duplicate {
		copies = 2
	}
	for range copies {
		delay := time.Duration(0)
		if n.maxDelay > 0 {
			delay = rand.N(n.maxDelay)
		}
		wg.Go(func() {
			select {
			case <-time.After(delay):
				deliver()
			case <-ctx.Done():
			}
		})
	}
	return copies
}

// phone reaches the app's private files. Android permits this for debug builds only.
type phone struct {
	serial, app, dir string
}

var (
	safeName    = regexp.MustCompile(`^[a-zA-Z0-9][a-zA-Z0-9._-]*$`)
	messageName = regexp.MustCompile(`^[0-9a-f-]{36}\.sms$`)
)

// run executes a shell script as the app. Scripts are built only from names checked against the patterns above.
func (p phone) run(ctx context.Context, stdin []byte, script string) ([]byte, error) {
	return p.adb(ctx, stdin, fmt.Sprintf("run-as %s sh -c 'umask 077; %s'", p.app, script))
}

// adb executes a command as the phone's shell user.
func (p phone) adb(ctx context.Context, stdin []byte, command string) ([]byte, error) {
	args := []string{"exec-out"}
	if stdin != nil {
		args = []string{"shell", "-T"}
	}
	if p.serial != "" {
		args = append([]string{"-s", p.serial}, args...)
	}
	cmd := exec.CommandContext(ctx, "adb", append(args, command)...)
	cmd.Stdin = bytes.NewReader(stdin)
	var stderr bytes.Buffer
	cmd.Stderr = &stderr
	out, err := cmd.Output()
	if err != nil {
		return nil, fmt.Errorf("adb: %w: %s", err, strings.TrimSpace(stderr.String()))
	}
	return out, nil
}

// connected returns the serials of usable devices in the output of "adb devices".
func connected(list string) []string {
	var serials []string
	for line := range strings.Lines(list) {
		if f := strings.Fields(line); len(f) == 2 && f[1] == "device" {
			serials = append(serials, f[0])
		}
	}
	return serials
}

// choose picks a connection. One phone can be listed twice over wireless debugging, by address and by name.
// The name is preferred, because the port in the address changes. Different phones are never chosen between.
func choose(serials []string, identity func(serial string) (string, error)) (string, error) {
	if len(serials) == 0 {
		return "", errors.New("no phone is connected; check wireless debugging and \"adb devices\"")
	}
	best := serials[0]
	if len(serials) == 1 {
		return best, nil
	}
	var first string
	for i, serial := range serials {
		id, err := identity(serial)
		if err != nil {
			return "", err
		}
		if i == 0 {
			first = id
		}
		if id == "" || id != first {
			return "", fmt.Errorf("several phones are connected; add -serial with one of: %s", strings.Join(serials, ", "))
		}
		if _, _, err := net.SplitHostPort(serial); err != nil {
			best = serial
		}
	}
	return best, nil
}

func findPhone(ctx context.Context) (string, error) {
	list, err := exec.CommandContext(ctx, "adb", "devices").Output()
	if err != nil {
		return "", fmt.Errorf("adb: %w", err)
	}
	return choose(connected(string(list)), func(serial string) (string, error) {
		out, err := phone{serial: serial}.adb(ctx, nil, "getprop ro.serialno")
		return strings.TrimSpace(string(out)), err
	})
}

// changes logs an error only when it differs from the one before, and says when it is over.
type changes struct{ last string }

func (c *changes) report(err error) {
	text := ""
	if err != nil {
		text = err.Error()
	}
	if text == c.last {
		return
	}
	c.last = text
	if err != nil {
		log.Printf("%v; still trying", err)
	} else {
		log.Print("working again")
	}
}

// collect removes and returns waiting messages, oldest first. Like an SMS, a message is lost if the relay stops right after this.
func (p phone) collect(ctx context.Context) ([]string, error) {
	list, err := p.run(ctx, nil, fmt.Sprintf("mkdir -p files/%s/outbox files/%s/inbox && ls -tr files/%s/outbox", p.dir, p.dir, p.dir))
	if err != nil {
		return nil, err
	}
	var texts []string
	for _, name := range strings.Fields(string(list)) {
		if !messageName.MatchString(name) {
			continue
		}
		path := fmt.Sprintf("files/%s/outbox/%s", p.dir, name)
		text, err := p.run(ctx, nil, fmt.Sprintf("cat %s && rm %s", path, path))
		if err != nil {
			return texts, err
		}
		texts = append(texts, string(text))
	}
	return texts, nil
}

// put writes a file under a temporary name first, so that the app never sees half of it.
func (p phone) put(ctx context.Context, name string, content []byte) error {
	path := fmt.Sprintf("files/%s/%s", p.dir, name)
	_, err := p.run(ctx, content, fmt.Sprintf("mkdir -p files/%s/inbox && cat > %s.tmp && mv %s.tmp %s", p.dir, path, path, path))
	return err
}

type bankClient struct {
	url, token string
}

// checkLocal keeps the gateway token on this computer, because the connection is plain HTTP.
func checkLocal(address string) error {
	u, err := url.Parse(address)
	if err != nil {
		return err
	}
	if ip := net.ParseIP(u.Hostname()); u.Scheme != "http" || u.User != nil || ip == nil || !ip.IsLoopback() {
		return errors.New("bank must be a local address such as http://127.0.0.1:8099")
	}
	return nil
}

// ask returns an empty reply if the bank chose not to answer.
func (b bankClient) ask(ctx context.Context, text string) (string, error) {
	body, err := json.Marshal(map[string]string{"text": text})
	if err != nil {
		return "", err
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodPost, b.url+"/v1/messages", bytes.NewReader(body))
	if err != nil {
		return "", err
	}
	request.Header.Set("Authorization", "Bearer "+b.token)
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		return "", err
	}
	defer response.Body.Close()
	switch response.StatusCode {
	case http.StatusOK:
		var reply struct{ Text string }
		err := json.NewDecoder(response.Body).Decode(&reply)
		return reply.Text, err
	case http.StatusNoContent:
		return "", nil
	default:
		return "", fmt.Errorf("bank answered %s", response.Status)
	}
}

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt)
	defer stop()
	if err := run(ctx); err != nil && !errors.Is(err, context.Canceled) {
		log.Fatal(err)
	}
}

func run(ctx context.Context) error {
	var p phone
	var n network
	flag.StringVar(&p.serial, "serial", "", "ADB device, needed if several phones are connected")
	flag.StringVar(&p.app, "app", "org.qurbpay.app.debug", "application ID of the debug build")
	flag.StringVar(&p.dir, "dir", "simulation", "folder inside the app's files")
	flag.Float64Var(&n.loss, "loss", 0, "share of messages to lose, from 0 to 1")
	flag.Float64Var(&n.duplicate, "duplicate", 0, "share of messages to deliver twice, from 0 to 1")
	flag.DurationVar(&n.maxDelay, "delay", 0, "longest random delay for each message, such as 5s")
	sms := flag.Bool("sms", false, "send messages by real SMS from this phone to itself; asks for the number")
	data := flag.String("data", "data", "the simulated bank's data directory")
	address := flag.String("bank", "http://127.0.0.1:8099", "address of the simulated bank")
	enrolment := flag.String("enrol", "", "enrolment file to install on the phone; erases its fake payments")
	flag.Parse()
	if !safeName.MatchString(p.app) || !safeName.MatchString(p.dir) {
		return errors.New("app and dir may contain only letters, digits, dots, dashes and underscores")
	}
	if err := checkLocal(*address); err != nil {
		return err
	}
	if *sms && n != (network{}) {
		return errors.New("with -sms the real network decides about loss, duplicates and delay")
	}
	token, err := os.ReadFile(filepath.Join(*data, "gateway-token"))
	if err != nil {
		return fmt.Errorf("start the simulated bank first: %w", err)
	}
	if p.serial == "" {
		if p.serial, err = findPhone(ctx); err != nil {
			return err
		}
	}
	b := bankClient{*address, strings.TrimSpace(string(token))}
	var number string
	if *sms {
		restore := hideTyping()
		answered := make(chan struct{})
		go func() {
			number, err = askNumber(os.Stdin)
			close(answered)
		}()
		// Ctrl+C must also restore the terminal.
		select {
		case <-answered:
			restore()
		case <-ctx.Done():
			restore()
			return ctx.Err()
		}
		if err != nil {
			return err
		}
	}
	if *enrolment != "" {
		content, err := os.ReadFile(*enrolment)
		if err != nil {
			return err
		}
		if err := p.put(ctx, "enrolment.json", content); err != nil {
			return err
		}
		log.Print("enrolment file installed")
	}
	if *sms {
		r := smsRelay{phone: p, ask: b.ask, number: number, now: time.Now, patience: 3 * time.Minute}
		return r.run(ctx)
	}
	log.Print("relaying fake payments, press Ctrl+C to stop")
	return relay(ctx, p, b, n)
}

func relay(ctx context.Context, p phone, b bankClient, n network) error {
	var wg sync.WaitGroup
	defer wg.Wait()
	var problems changes
	for {
		texts, err := p.collect(ctx)
		if ctx.Err() != nil {
			return ctx.Err()
		}
		problems.report(err)
		for _, text := range texts {
			copies := n.carry(ctx, &wg, func() {
				reply, err := b.ask(ctx, text)
				if err != nil || reply == "" {
					log.Printf("no reply from bank: %v", err)
					return
				}
				copies := n.carry(ctx, &wg, func() {
					if err := p.put(ctx, "inbox/"+newName(), []byte(reply)); err != nil {
						log.Print(err)
					}
				})
				log.Printf("bank to phone: %d characters, delivered %d times", len(reply), copies)
			})
			log.Printf("phone to bank: %d characters, delivered %d times", len(text), copies)
		}
		select {
		case <-time.After(500 * time.Millisecond):
		case <-ctx.Done():
			return ctx.Err()
		}
	}
}

func newName() string {
	return fmt.Sprintf("%016x%016x.sms", rand.Uint64(), rand.Uint64())
}
