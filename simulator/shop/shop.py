#!/usr/bin/env python3
"""Plays the shop's device in the Bluetooth demo.

A phone without any network hands over one sealed message by Bluetooth Low Energy. This program passes it to the
simulated bank on this computer and hands the sealed answer back. It has no keys, so it can lose messages but
cannot read or change them. Synthetic money only. Needs BlueZ and PyGObject.
"""
import argparse
import ipaddress
import json
import pathlib
import random
import re
import signal
import sys
import threading
import time
import urllib.parse
import urllib.request

# Also in BluetoothShop.kt.
SERVICE = "7b1d0001-5f0a-4c57-9d5e-51b2a7c0e3f4"
TO_BANK = "7b1d0002-5f0a-4c57-9d5e-51b2a7c0e3f4"
TO_PHONE = "7b1d0003-5f0a-4c57-9d5e-51b2a7c0e3f4"

MESSAGE = re.compile(rb"QPSIM1:[A-Za-z0-9_-]{1,153}")
MAX_WAITING = 4

ROOT = "/org/qurbpay/shop"
XML = """<node>
<interface name="org.freedesktop.DBus.ObjectManager">
  <method name="GetManagedObjects"><arg type="a{oa{sa{sv}}}" direction="out"/></method>
</interface>
<interface name="org.bluez.GattService1">
  <property name="UUID" type="s" access="read"/><property name="Primary" type="b" access="read"/>
</interface>
<interface name="org.bluez.GattCharacteristic1">
  <method name="WriteValue"><arg type="ay" direction="in"/><arg type="a{sv}" direction="in"/></method>
  <method name="StartNotify"/><method name="StopNotify"/>
  <property name="UUID" type="s" access="read"/><property name="Service" type="o" access="read"/>
  <property name="Flags" type="as" access="read"/><property name="Value" type="ay" access="read"/>
</interface>
<interface name="org.bluez.LEAdvertisement1">
  <method name="Release"/>
  <property name="Type" type="s" access="read"/><property name="ServiceUUIDs" type="as" access="read"/>
</interface>
</node>"""


def log(text):
    print(time.strftime("%H:%M:%S"), text, flush=True)


class Counter:
    """Carries messages between the phone and the bank, and can lose them on purpose."""

    def __init__(self, ask, reply, loss=0.0, chance=random.random):
        self.ask, self.reply, self.loss, self.chance = ask, reply, loss, chance
        self.waiting = threading.BoundedSemaphore(MAX_WAITING)

    def accept(self, data):
        """Returns False for anything that is not one whole message. Never blocks."""
        if not MESSAGE.fullmatch(data) or not self.waiting.acquire(blocking=False):
            return False
        threading.Thread(target=self._carry, args=(data.decode("ascii"),), daemon=True).start()
        return True

    def _carry(self, text):
        try:
            log(f"phone to bank: {len(text)} characters")
            if self.chance() < self.loss:
                return log("lost on purpose before the bank")
            answer = self.ask(text)
            if not answer:
                return log("the bank did not answer")
            if not MESSAGE.fullmatch(answer.encode()):
                return log("the bank's answer was not a message")
            if self.chance() < self.loss:
                return log("answer lost on purpose")
            log(f"bank to phone: {len(answer)} characters")
            self.reply(answer.encode("ascii"))
        except (OSError, ValueError, KeyError, TypeError) as error:
            log(f"no usable answer from the bank: {error}")
        finally:
            self.waiting.release()


def check_local(address):
    """Keeps the gateway token on this computer, because the connection is plain HTTP."""
    url = urllib.parse.urlsplit(address)
    try:
        local = ipaddress.ip_address(url.hostname or "").is_loopback
    except ValueError:
        local = False
    if url.scheme != "http" or url.username is not None or not local:
        raise ValueError("bank must be a local address such as http://127.0.0.1:8099")


def bank(address, token):
    check_local(address)
    # Without proxies or redirects, so that the token goes nowhere else.
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *_):
            return None

    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect)

    def ask(text):
        request = urllib.request.Request(
            address + "/v1/messages",
            json.dumps({"text": text}).encode(),
            {"Authorization": "Bearer " + token, "Content-Type": "application/json"},
        )
        with opener.open(request, timeout=5) as response:
            body = response.read(1024)
            return json.loads(body)["text"] if response.status == 200 else ""

    return ask


def serve(ask, loss):
    import gi

    gi.require_version("Gio", "2.0")
    from gi.repository import Gio, GLib

    bus = Gio.bus_get_sync(Gio.BusType.SYSTEM)
    loop = GLib.MainLoop()
    paths = {"service": ROOT + "/service", "to_bank": ROOT + "/service/in", "to_phone": ROOT + "/service/out"}
    text, texts = (lambda v: GLib.Variant("s", v)), (lambda v: GLib.Variant("as", v))

    def characteristic(uuid, flags):
        return {"org.bluez.GattCharacteristic1": {
            "UUID": text(uuid), "Service": GLib.Variant("o", paths["service"]),
            "Flags": texts(flags), "Value": GLib.Variant("ay", b""),
        }}

    objects = {
        paths["service"]: {"org.bluez.GattService1": {"UUID": text(SERVICE), "Primary": GLib.Variant("b", True)}},
        paths["to_bank"]: characteristic(TO_BANK, ["write"]),
        paths["to_phone"]: characteristic(TO_PHONE, ["notify"]),
    }
    advert = {"org.bluez.LEAdvertisement1": {"Type": text("peripheral"), "ServiceUUIDs": texts([SERVICE])}}

    def send(data):
        def emit():
            changed = GLib.Variant("(sa{sv}as)", ("org.bluez.GattCharacteristic1", {"Value": GLib.Variant("ay", data)}, []))
            bus.emit_signal(None, paths["to_phone"], "org.freedesktop.DBus.Properties", "PropertiesChanged", changed)
            return False

        GLib.idle_add(emit)

    counter = Counter(ask, send, loss)

    def on_call(_bus, _sender, path, _interface, method, arguments, call):
        if method == "GetManagedObjects":
            call.return_value(GLib.Variant("(a{oa{sa{sv}}})", (objects,)))
        elif method == "WriteValue" and path == paths["to_bank"]:
            value, options = arguments.unpack()
            if options.get("offset", 0) == 0 and counter.accept(bytes(value)):
                call.return_value(None)
            else:
                call.return_dbus_error("org.bluez.Error.Failed", "not accepted")
        elif method in ("StartNotify", "StopNotify"):
            log("a phone connected" if method == "StartNotify" else "the phone left")
            call.return_value(None)
        else:
            call.return_value(None)

    def register(path, properties):
        for interface in Gio.DBusNodeInfo.new_for_xml(XML).interfaces:
            if interface.name in properties:
                bus.register_object(path, interface, on_call, lambda _b, _s, _p, i, name: properties[i][name], None)

    register(ROOT, {"org.freedesktop.DBus.ObjectManager": {}})
    for path, properties in objects.items():
        register(path, properties)
    register(ROOT + "/advert", advert)

    managed = bus.call_sync(
        "org.bluez", "/", "org.freedesktop.DBus.ObjectManager", "GetManagedObjects", None, None, 0, 5000, None
    ).unpack()[0]
    adapter = next((p for p, i in managed.items() if "org.bluez.LEAdvertisingManager1" in i), None)
    if adapter is None or not managed[adapter]["org.bluez.Adapter1"]["Powered"]:
        sys.exit("Turn on Bluetooth on this computer first.")

    failures = []

    def registered(_bus, result, what):
        try:
            bus.call_finish(result)
            log(f"{what} ready")
        except GLib.Error as error:
            failures.append(f"{what} could not start: {error.message}")
            loop.quit()

    for manager, method, path, what in (
        ("GattManager1", "RegisterApplication", ROOT, "service"),
        ("LEAdvertisingManager1", "RegisterAdvertisement", ROOT + "/advert", "advertisement"),
    ):
        bus.call("org.bluez", adapter, "org.bluez." + manager, method,
                 GLib.Variant("(oa{sv})", (path, {})), None, 0, 10000, None, registered, what)
    try:
        from gi.repository import GLibUnix

        on_signal = GLibUnix.signal_add
    except ImportError:
        on_signal = GLib.unix_signal_add
    for number in (signal.SIGINT, signal.SIGTERM):
        on_signal(GLib.PRIORITY_DEFAULT, number, loop.quit)
    log("demo shop open, fake money only, press Ctrl+C to stop")
    # BlueZ removes the service and the advertisement when this program leaves the bus.
    loop.run()
    if failures:
        sys.exit(failures[0])


def main():
    parser = argparse.ArgumentParser(description="The shop's device in the Bluetooth demo. Fake money only.")
    here = pathlib.Path(__file__).resolve().parent.parent
    parser.add_argument("--data", type=pathlib.Path, default=here / "data", help="the simulated bank's data directory")
    parser.add_argument("--bank", default="http://127.0.0.1:8099", help="address of the simulated bank")
    parser.add_argument("--loss", type=float, default=0.0, help="share of messages to lose in each direction, from 0 to 1")
    options = parser.parse_args()
    if not 0 <= options.loss <= 1:
        parser.error("loss must be from 0 to 1")
    try:
        token = (options.data / "gateway-token").read_text().strip()
        ask = bank(options.bank, token)
    except FileNotFoundError:
        sys.exit("Start the simulated bank first.")
    except ValueError as error:
        sys.exit(str(error))
    serve(ask, options.loss)


if __name__ == "__main__":
    main()
