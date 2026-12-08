"""Run with: python3 -m unittest discover simulator/shop"""
import http.server
import threading
import time
import unittest

import shop

GOOD = b"QPSIM1:" + b"a" * 100


class CounterTest(unittest.TestCase):
    def run_one(self, data=GOOD, answer="QPSIM1:reply", loss=0.0, chances=()):
        asked, replies, left = [], [], list(chances)

        def ask(text):
            asked.append(text)
            if isinstance(answer, Exception):
                raise answer
            return answer

        counter = shop.Counter(ask, replies.append, loss, lambda: left.pop(0) if left else 1.0)
        accepted = counter.accept(data)
        for thread in threading.enumerate():
            if thread is not threading.current_thread():
                thread.join(2)
        return accepted, asked, replies

    def test_message_and_answer_pass_unchanged(self):
        self.assertEqual(self.run_one(), (True, [GOOD.decode()], [b"QPSIM1:reply"]))

    def test_anything_else_never_reaches_the_bank(self):
        for data in (b"", b"hello", GOOD + b"\n", b"QPSIM1:" + b"a" * 154, b"QPSIM1:\xff", b"QPSIM1:a b", b"x" + GOOD):
            self.assertEqual(self.run_one(data), (False, [], []), data)

    def test_loss_in_each_direction(self):
        self.assertEqual(self.run_one(loss=0.5, chances=[0.1]), (True, [], []))
        self.assertEqual(self.run_one(loss=0.5, chances=[0.9, 0.1]), (True, [GOOD.decode()], []))

    def test_silence_errors_and_odd_answers_reach_nobody(self):
        for answer in ("", "<html>", OSError("down")):
            self.assertEqual(self.run_one(answer=answer), (True, [GOOD.decode()], []), answer)

    def test_a_flood_is_refused(self):
        gate = threading.Event()
        counter = shop.Counter(lambda _: gate.wait(5) and "", lambda _: None)
        self.assertEqual([counter.accept(GOOD) for _ in range(6)], [True] * 4 + [False] * 2)
        gate.set()
        deadline = time.time() + 2
        while not counter.accept(GOOD) and time.time() < deadline:
            time.sleep(0.01)
        self.assertLess(time.time(), deadline)


class BankTest(unittest.TestCase):
    def test_token_stays_on_this_computer(self):
        for address in ("http://192.0.2.1:8099", "https://127.0.0.1", "http://localhost:8099", "http://a@127.0.0.1", "127.0.0.1", "http://127.0.0.1.example"):
            with self.assertRaises(ValueError, msg=address):
                shop.check_local(address)
        shop.check_local("http://127.0.0.1:8099")
        shop.check_local("http://[::1]:8099")

    def test_asks_with_token_and_follows_no_redirect(self):
        seen = []

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_POST(self):
                seen.append((self.path, self.headers["Authorization"], self.rfile.read(int(self.headers["Content-Length"]))))
                redirect = b"move" in seen[-1][2]
                self.send_response(302 if redirect else 200)
                if redirect:
                    self.send_header("Location", "/elsewhere")
                self.end_headers()
                self.wfile.write(b'{"text":"QPSIM1:x"}')

            def log_message(self, *_):
                pass

        with http.server.HTTPServer(("127.0.0.1", 0), Handler) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            ask = shop.bank(f"http://127.0.0.1:{server.server_port}", "secret")
            self.assertEqual(ask("hello"), "QPSIM1:x")
            self.assertEqual(seen, [("/v1/messages", "Bearer secret", b'{"text": "hello"}')])
            with self.assertRaises(OSError):
                ask("move")
            self.assertEqual(len(seen), 2)
            server.shutdown()


if __name__ == "__main__":
    unittest.main()
