"""Black-box checks for disposable English-language devices. Never read assistant replies as evidence."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
from xml.etree import ElementTree

CALC = [
    ("add 7 and 6", 13), ("subtract 8 from 47", 39), ("multiply 9 by 7", 63),
    ("divide 72 by 8", 9), ("31 plus 51", 82), ("99 minus 54", 45),
    ("12 times 11", 132), ("144 divided by 12", 12),
]
FOLDERS = ["Downloads", "Pictures", "Documents", "Music", "Videos"]
FIELDS = [("City", "Hyderabad"), ("Country", "India"), ("First name", "Maya"),
          ("Last name", "Rao"), ("Company", "Maple"), ("Title", "Engineer"),
          ("Subject", "Quarterly review")]
BROWSER = ["New tab", "Previous tab", "Next tab", "Reload", "Zoom in", "Reset zoom",
           "Scroll to the bottom", "Scroll to the top", "Back"]
ANDROID = ["Open Settings", "Open Calculator", "Open Clock", "Open Wi-Fi",
           "Draft a message meet at noon", "Open Settings then scroll down",
           "Open Wi-Fi then tap Wi-Fi"]

MAIL = "Type Thanks for sharing the agenda"
FEED = "Open Feeder then scroll down"

def tasks():
    return [*("In Calculator " + q for q, _ in CALC), *("Open " + f for f in FOLDERS),
            *("Fill " + field + " with " + val for field, val in FIELDS),
            "Type Thank you for the update", "Click Edit", *BROWSER, *ANDROID, MAIL, FEED]

def wait(check, timeout=12):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value = check()
        if value:
            return value
        time.sleep(.08)
    raise AssertionError("Application state did not reach the expected value")

def measure(prompt, send, verify):
    start = time.perf_counter()
    send(prompt)
    wait(verify, 18)
    print(json.dumps(dict(task=prompt, verified=True,
          end_to_end_ms=round((time.perf_counter()-start)*1000))), flush=True)

def outlook_reply(send):
    # A disposable, disconnected Outlook profile and an already open test reply only.
    import win32com.client
    app = win32com.client.GetActiveObject("Outlook.Application")
    inspector = app.ActiveInspector()
    if not inspector:
        raise RuntimeError("Open an isolated Outlook reply first")
    draft = inspector.CurrentItem

    def check_target():
        if (not app.Session.Offline or draft.Class != 43 or draft.Sent or
                draft.Subject != "RE: SkyGlide benchmark" or draft.Recipients.Count or
                draft.Attachments.Count):
            raise RuntimeError("Require an offline, unaddressed test reply with no attachments")

    check_target()
    editor = inspector.WordEditor
    before = editor.Content.Text
    phrase = MAIL.removeprefix("Type ")
    if phrase in before or "SkyGlide test invitation" not in before:
        raise RuntimeError("Use the isolated test invitation with an empty reply")
    inspector.Activate()
    editor.Range(0, 0).Select()

    def verified():
        check_target()
        return editor.Content.Text == phrase + before

    measure(MAIL, send, verified)


def windows(mail=False):
    from pywinauto import Desktop
    from pywinauto.keyboard import send_keys
    from playwright.sync_api import sync_playwright
    desktop = Desktop(backend="uia")
    bar = desktop.window(title="SkyGlide", control_type="Window")
    bar.wait("visible")
    def send(text):
        send_keys("^+{SPACE}")
        field = wait(lambda: next((e for e in bar.descendants(control_type="Edit")
                                   if e.has_keyboard_focus()), None))
        if not field.has_keyboard_focus():
            raise RuntimeError("Command field lost focus")
        field.type_keys("^a" + text + "{ENTER}", with_spaces=True, pause=.025)
    if mail:
        return outlook_reply(send)
    def display():
        for app in desktop.windows(title="Calculator"):
            for value in app.descendants(auto_id="CalculatorResults"):
                match = re.search(r"(\d+)$", value.window_text().strip())
                if match:
                    return int(match.group())
        return None
    for q, expected in CALC:
        assert display() != expected, "Reset Calculator to zero before starting"
        measure("In Calculator " + q, send, lambda: display() == expected)
    for folder in FOLDERS:
        def opened():
            return any(w.window_text() == folder for w in desktop.windows(class_name="CabinetWClass"))
        assert not opened(), "Close Explorer windows before starting"
        measure("Open " + folder, send, opened)
    with tempfile.TemporaryDirectory() as directory, sync_playwright() as api:
        file = Path(directory) / "bench.html"
        file.write_text('<title>SkyGlide practice form</title><style>input,textarea,button{display:block;margin:8px;height:30px}</style>' +
                        ''.join('<input aria-label="'+label+'">' for label, _ in FIELDS) +
                        '<textarea aria-label="Reply"></textarea><button onclick="this.textContent=\'Editing\'">Edit</button>'
                        '<div style="height:3000px"></div>', encoding="utf-8")
        browser = api.chromium.launch(channel="chrome", headless=False,
                                     args=["--force-renderer-accessibility"])
        context = browser.new_context(no_viewport=True)
        tab = context.new_page()
        tab.goto(file.as_uri())
        tab.bring_to_front()
        for name, expected in FIELDS:
            field = tab.get_by_label(name, exact=True)
            assert field.input_value() == ""
            measure("Fill " + name + " with " + expected, send, lambda: field.input_value() == expected)
        reply = tab.get_by_label("Reply")
        reply.focus()
        measure("Type Thank you for the update", send, lambda: reply.input_value() == "Thank you for the update")
        measure("Click Edit", send, lambda: tab.locator("button").inner_text() == "Editing")
        assert not tab.locator("input").evaluate_all("els=>els.some(e=>!e.value)")
        active = lambda page: page.evaluate("document.visibilityState==='visible'")
        measure(BROWSER[0], send, lambda: len(context.pages) == 2)
        second = context.pages[1]
        second.goto(file.as_uri()+"?second")
        assert active(second)
        measure(BROWSER[1], send, lambda: active(tab) and not active(second))
        measure(BROWSER[2], send, lambda: active(second) and not active(tab))
        old = second.evaluate("performance.timeOrigin")
        def reloaded():
            try:
                return second.evaluate("performance.timeOrigin") > old
            except Exception:
                return False
        measure(BROWSER[3], send, reloaded)
        ratio = second.evaluate("devicePixelRatio")
        measure(BROWSER[4], send, lambda: second.evaluate("devicePixelRatio") > ratio)
        measure(BROWSER[5], send, lambda: second.evaluate("devicePixelRatio") == ratio)
        measure(BROWSER[6], send, lambda: second.evaluate("scrollY>0 && scrollY+innerHeight>=document.body.scrollHeight-2"))
        measure(BROWSER[7], send, lambda: second.evaluate("scrollY===0"))
        second.evaluate("location.hash='anchor'")
        wait(lambda: second.url.endswith("#anchor"))
        measure(BROWSER[8], send, lambda: second.url == file.as_uri()+"?second")
        browser.close()

def feed_moved(before, after):
    # Retained article labels must move up together. A refresh, a blank screen
    # or a changed toolbar alone cannot count as a scroll.
    deltas = [before[name] - after[name] for name in before.keys() & after.keys()
              if before[name] - after[name] > 24]
    return any(sum(abs(d - other) < 8 for other in deltas) >= 2 for d in deltas)


def android(serial, feed=False):
    if not re.fullmatch(r"emulator-\d+", serial):
        raise SystemExit("Use an isolated Android emulator")
    def shell(*args):
        return subprocess.check_output(["adb","-s",serial,"shell",*args],timeout=12,text=True)
    def tree():
        shell("uiautomator","dump","/data/local/tmp/sg-bench.xml")
        try:
            return list(ElementTree.fromstring(shell("cat","/data/local/tmp/sg-bench.xml")).iter("node"))
        finally:
            shell("rm","-f","/data/local/tmp/sg-bench.xml")
    def find(nodes, name):
        return next((n for n in nodes if n.get("package")=="dev.glidecue" and
                     name in (n.get("class"),n.get("text"),n.get("content-desc"))), None)
    def tap(node):
        assert node is not None
        x,y,r,b = map(int,re.findall(r"\d+",node.get("bounds")))
        shell("input","tap",str((x+r)//2),str((y+b)//2))
    def send(prompt):
        shell("am","start","-W","-n","dev.glidecue/.Main")
        field=wait(lambda:find(tree(),"android.widget.EditText"))
        tap(field)
        shell("input","keyevent","KEYCODE_MOVE_END")
        if field.get("text"):
            shell("input","keyevent",*(["KEYCODE_DEL"] * min(200,len(field.get("text")))))
        shell("input","text",prompt.replace(" ","%s"))
        def ready():
            nodes = tree()
            return find(nodes, "Run") if find(nodes, prompt) is not None else None
        tap(wait(ready))
        if prompt.startswith("Draft"):
            tap(wait(lambda:find(tree(),"Confirm")))
    def visible(pattern):
        return any(re.fullmatch(pattern,n.get("package","")) for n in tree())
    if feed:
        def articles():
            labels = {}
            for node in tree():
                if node.get("package") != "com.nononsenseapps.feeder":
                    continue
                name = node.get("text", "").strip()
                if len(name) < 16:
                    continue
                _, y, _, _ = map(int, re.findall(r"-?\d+", node.get("bounds", "")))
                labels[name] = y if name not in labels else None
            return {k:v for k,v in labels.items() if v is not None}
        send("Open Feeder")
        def ready_feed():
            rows = articles()
            return rows if len(rows) >= 5 else None
        initial = wait(ready_feed)
        wait(lambda: articles() == initial)
        return measure(FEED, send, lambda:feed_moved(initial, articles()))

    for prompt, package in zip(ANDROID[:3], [r"com\.android\.settings",r"com\.(google\.android\.calculator|android\.calculator2)",r"com\.(google\.android|android)\.deskclock"]):
        measure(prompt,send,lambda:visible(package))
    measure(ANDROID[3],send,lambda:any(n.get("package")=="com.android.settings" and
            re.search("wi.?fi|internet",n.get("text",""),re.I) for n in tree()))
    measure(ANDROID[4],send,lambda:any("messag" in n.get("package","") and n.get("text","").lower()=="meet at noon" for n in tree()))
    send("Open Settings")
    wait(lambda:visible(r"com\.android\.settings"))
    def rows():
        return {n.get("text") for n in tree() if n.get("package")=="com.android.settings" and n.get("text")}
    initial=rows()
    def scrolled():
        now=rows()
        return len(now)>3 and len(now-initial)>=2 and len(initial-now)>=2
    measure(ANDROID[5],send,scrolled)
    wifi=lambda:shell("settings","get","global","wifi_on").strip()
    initial_wifi=wifi()
    assert initial_wifi in ("0","1")
    try:
        measure(ANDROID[6],send,lambda:wifi()==("1" if initial_wifi=="0" else "0"))
    finally:
        if wifi()!=initial_wifi:
            shell("svc","wifi","enable" if initial_wifi=="1" else "disable")
            wait(lambda:wifi()==initial_wifi)

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("suite",choices=["list","windows","android","outlook","feed"])
    parser.add_argument("--serial",default="")
    options=parser.parse_args()
    assert len(set(tasks()))==len(tasks())>=30
    if options.suite=="list":
        print(*tasks(),sep="\n")
    elif os.environ.get("SKYGLIDE_DISPOSABLE")!="yes":
        raise SystemExit("Use a disposable test profile and set SKYGLIDE_DISPOSABLE=yes")
    elif not __debug__:
        raise SystemExit("Assertions must be enabled for device checks")
    elif options.suite in ("windows", "outlook"):
        windows(mail=options.suite == "outlook")
    else:
        android(options.serial, feed=options.suite == "feed")
