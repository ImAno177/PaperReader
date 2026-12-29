#!/usr/bin/env python3
"""Drive an Android emulator through adb and uiautomator, using only the standard library."""

import argparse
import os
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

DUMP_PATH = "/sdcard/ui-dump.xml"
BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def sdk_tool(env_name, folder, name):
    explicit = os.environ.get(env_name) or shutil.which(name)
    if explicit:
        return explicit
    roots = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    if os.environ.get("LOCALAPPDATA"):
        roots.append(os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk"))
    roots.append(os.path.join(os.path.expanduser("~"), "Android", "Sdk"))
    for root in filter(None, roots):
        for exe in (name + ".exe", name):
            path = os.path.join(root, folder, exe)
            if os.path.isfile(path):
                return path
    sys.exit(f"{name} not found: put it on PATH, set {env_name}, or set ANDROID_HOME")


def adb(*args, binary=False, check=True):
    serial = os.environ.get("ANDROID_SERIAL")
    base = [sdk_tool("ADB", "platform-tools", "adb")] + (["-s", serial] if serial else [])
    result = subprocess.run(base + list(args), stdin=subprocess.DEVNULL, capture_output=True)
    if check and result.returncode != 0:
        sys.exit(f"adb {' '.join(args)} failed: {result.stderr.decode(errors='replace').strip()}")
    return result.stdout if binary else result.stdout.decode("utf-8", errors="replace")


def nodes():
    adb("shell", "uiautomator", "dump", DUMP_PATH)
    xml = adb("exec-out", "cat", DUMP_PATH, binary=True)
    start = xml.find(b"<?xml")
    if start < 0:
        sys.exit("uiautomator returned no hierarchy; the screen may be animating, try again")
    found = []
    for node in ET.fromstring(xml[start:]).iter("node"):
        label = node.get("text") or node.get("content-desc") or ""
        match = BOUNDS.match(node.get("bounds", ""))
        if not label or not match:
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        if x2 > x1 and y2 > y1:
            found.append((label, (x1 + x2) // 2, (y1 + y2) // 2, node.get("clickable") == "true"))
    return found


def matches(found, query):
    if query.startswith("="):
        return [n for n in found if n[0] == query[1:]]
    return [n for n in found if query.casefold() in n[0].casefold()]


def cmd_screen(args):
    for i, (label, x, y, clickable) in enumerate(nodes(), 1):
        print(f"{i:3}{'*' if clickable else ' '} {x:5},{y:<5} {label}")


def cmd_tap(args):
    hits = matches(nodes(), args.text)
    if len(hits) < args.index:
        sys.exit(f"no match {args.index} for {args.text!r}; matches: {[h[0] for h in hits]}")
    label, x, y, _ = hits[args.index - 1]
    adb("shell", "input", "tap", str(x), str(y))
    print(f"tapped {label!r} at {x},{y}")
    time.sleep(args.wait)


def cmd_wait(args):
    deadline = time.monotonic() + args.timeout
    while time.monotonic() < deadline:
        if matches(nodes(), args.text):
            print(f"found {args.text!r}")
            return
        time.sleep(0.5)
    sys.exit(f"timed out after {args.timeout}s waiting for {args.text!r}")


def cmd_type(args):
    if not args.text.isascii():
        sys.exit("adb input text accepts ASCII only")
    escaped = re.sub(r"([\\\"'`$&|;<>()*?#~!])", r"\\\1", args.text).replace(" ", "%s")
    adb("shell", "input", "text", escaped)


def cmd_key(args):
    code = args.name.upper()
    adb("shell", "input", "keyevent", code if code.isdigit() or code.startswith("KEYCODE_") else "KEYCODE_" + code)


def cmd_swipe(args):
    size = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
    width, height = (int(size.group(1)), int(size.group(2))) if size else (1080, 2400)
    top, bottom = height * 3 // 10, height * 7 // 10
    start, end = (bottom, top) if args.direction == "up" else (top, bottom)
    adb("shell", "input", "swipe", str(width // 2), str(start), str(width // 2), str(end), "300")


def cmd_shot(args):
    png = adb("exec-out", "screencap", "-p", binary=True)
    if not png.startswith(b"\x89PNG"):
        sys.exit("screencap did not return a PNG")
    with open(args.path, "wb") as out:
        out.write(png)
    print(args.path)


def cmd_boot(args):
    flags = ["-avd", args.avd, "-no-boot-anim", "-no-audio", "-no-snapshot-save"]
    if args.port:
        flags += ["-port", str(args.port)]
        os.environ["ANDROID_SERIAL"] = f"emulator-{args.port}"
    if not args.window:
        flags.append("-no-window")
    detach = {"creationflags": 0x00000208} if os.name == "nt" else {"start_new_session": True}
    subprocess.Popen([sdk_tool("EMULATOR", "emulator", "emulator")] + flags, stdin=subprocess.DEVNULL,
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, **detach)
    adb("wait-for-device")
    deadline = time.monotonic() + args.timeout
    while time.monotonic() < deadline:
        if adb("shell", "getprop", "sys.boot_completed", check=False).strip() == "1":
            print(f"booted {args.avd}")
            return
        time.sleep(2)
    sys.exit(f"{args.avd} did not finish booting in {args.timeout}s")


def parser():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="command", required=True)
    sub.add_parser("screen", help="list labelled nodes; * marks clickable").set_defaults(run=cmd_screen)
    s = sub.add_parser("tap", help="tap the Nth node whose text or description contains TEXT; =TEXT is exact")
    s.add_argument("text")
    s.add_argument("index", nargs="?", type=int, default=1)
    s.add_argument("--wait", type=float, default=0.8)
    s.set_defaults(run=cmd_tap)
    s = sub.add_parser("wait", help="wait until a node matches")
    s.add_argument("text")
    s.add_argument("--timeout", type=float, default=15)
    s.set_defaults(run=cmd_wait)
    s = sub.add_parser("type", help="type ASCII text into the focused field")
    s.add_argument("text")
    s.set_defaults(run=cmd_type)
    s = sub.add_parser("key", help="send a key, such as BACK, ENTER, or 66")
    s.add_argument("name")
    s.set_defaults(run=cmd_key)
    s = sub.add_parser("swipe", help="scroll the content up or down")
    s.add_argument("direction", choices=["up", "down"])
    s.set_defaults(run=cmd_swipe)
    s = sub.add_parser("shot", help="save a PNG screenshot on the host")
    s.add_argument("path")
    s.set_defaults(run=cmd_shot)
    s = sub.add_parser("boot", help="start an AVD, headless unless --window, and wait for boot")
    s.add_argument("avd")
    s.add_argument("--port", type=int)
    s.add_argument("--window", action="store_true")
    s.add_argument("--timeout", type=float, default=240)
    s.set_defaults(run=cmd_boot)
    return p


if __name__ == "__main__":
    parsed = parser().parse_args()
    parsed.run(parsed)
