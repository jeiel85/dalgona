"""Works the needle on the candy by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The candy is a picture. What happens to it is read from what the debug build writes to the log (tag "dalgona": "disc cx cy r ox oy" (the candy's middle and radius on the screen,
and where the needle's point is from the finger), "shape 2", "done 30" (hundredths of the line cut, told at every ten), "crack 1", "broken 40", "out 0 123" (cracks, tenths of a second)).
The script draws the triangle's three sides slowly (its corners are written here as in core/Candy.kt) and expects it out without a crack; then scribbles fast across another and expects it broken.
"""
import math, queue, re, subprocess, sys, threading, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.dalgona.debug"
OUT.mkdir(parents=True, exist_ok=True)
HAPPENED = ("shape", "done", "crack", "broken", "out")
HINT, RULES = "바늘 끝으로 눌린 선을", "달고나에 눌린 모양을"
# As in core/Candy.kt: the triangle's corners (in parts of the candy's radius), the circle's radius, and how many cracks break a candy.
TRIANGLE, ROUND, CRACKS = [(0, -.6), (.52, .3), (-.52, .3)], .52, 3

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

class Log:
    """What the debug build says as it happens, each word with the moment it arrived here."""
    def __init__(self):
        subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
        self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "dalgona:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.q = queue.Queue(); self.all = []; self.box = None
        threading.Thread(target=self.read, daemon=True).start()
    def read(self):
        for line in self.p.stdout: self.q.put((time.time(), line.decode("utf-8", "replace").split()))
    def take(self, wait=0.0):
        """Takes in what was said since the last call; waits up to `wait` seconds for the first of it."""
        got = []
        try:
            got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
            while True: got.append(self.q.get_nowait())
        except queue.Empty: pass
        for t, w in got:
            if not w: continue
            if w[0] == "disc" and len(w) == 6: self.box = tuple(int(v) for v in w[1:])
            elif w[0] in HAPPENED: self.all.append((t, w))
    def said(self, word, since=0.0, until=None): self.take(); return [w for t, w in self.all if w[0] == word and t >= since and (until is None or t < until)]
    def wait(self, word, seconds, since):
        """The first time `word` is said after the moment `since`, waited for up to some seconds from now; None if it is not said."""
        end = time.time() + seconds
        while True:
            x = self.said(word, since)
            if x or time.time() >= end: return x[0] if x else None
            self.take(.3)

def screen(tries=4):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the board: it is told to wait. A screen that could not be read is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
    if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
    return xml
def tap(p, rest=.15): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.4); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the log's last words:", [" ".join(w) for t, w in log.all[-25:]], flush=True)
        raise SystemExit(what)
def nodes(xml):
    out = []
    for n in re.findall(r"<node [^>]*>", xml):
        words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if words and b: out.append((words[1], tuple(int(v) for v in b.groups())))
    return out
def says(xml=None): return [w for w, b in nodes(xml or screen())]
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    b = next((b for w, b in nodes(xml or screen()) if (w.startswith(words) if starts else w == words)), None)
    return middle(b) if b else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def board(xml=None):
    """The board as the screen tells it: the shape, the cracks, the hundredths cut, and what is up. None while it cannot be read."""
    xml = xml or screen(); g = {"xml": xml, "shape": None, "cracks": None, "part": None, "panel": None}
    for w in says(xml):
        if x := re.fullmatch(r"모양 (\S+)", w): g["shape"] = x[1]
        elif x := re.fullmatch(r"금 (\d+)번", w): g["cracks"] = int(x[1])
        elif x := re.fullmatch(r"긁은 만큼 (\d+)퍼센트", w): g["part"] = int(x[1])
        elif w.endswith(" 뽑음"): g["panel"] = "out"
        elif w == "깨졌어요": g["panel"] = "broken"
        elif w.startswith(RULES): g["panel"] = "rules"
        elif w.endswith(" 고르기") and g["panel"] is None: g["panel"] = "pick"
    return g if g["shape"] is not None and g["cracks"] is not None and g["part"] is not None else None
def saved():
    """What is written down (the debug build only), or None."""
    b = re.search(r'name="best">([^<]*)<', save()); return b[1] if b else None
def start(fresh=False, shape=1):
    """Opens the game on a shape, `fresh` with nothing written down at all (the debug build only). Gives the board as it came up."""
    sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.dalgona.ui.MainActivity --ei shape {shape}"); began = time.time(); g = board()
    while not g:
        if time.time() - began > 40: check(False, "the board came up")
        time.sleep(1); g = board()
    return g
def finger(x, y):
    """Where the finger has to be for the needle's point to be at a place of the candy."""
    cx, cy, r, ox, oy = log.box; return int(cx + x * r - ox), int(cy + y * r - oy)
def draw(a, b, ms):
    """The needle drawn straight from one place of the candy to another, in so long."""
    (x0, y0), (x1, y1) = finger(*a), finger(*b); sh(f"input swipe {x0} {y0} {x1} {y1} {ms}")
def side(k, ms=2600):
    """One side of the triangle, slowly (about four tenths of the candy's radius a second: the needle skids at fifteen)."""
    draw(TRIANGLE[k], TRIANGLE[(k + 1) % 3], ms)

adb("install", "-r", DEBUG); log = Log(); WIDE, HIGH = (int(v) for v in re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
t0 = time.time(); g = start(fresh=True); shot("1-start"); log.take()
check(g["shape"] == "세모" and g["cracks"] == 0 and g["part"] == 0 and g["panel"] is None and named(HINT, g["xml"], starts=True), "the triangle waits, untouched")
b = log.box; check(b is not None and b[2] > 100 and b[0] - b[2] >= 0 and b[0] + b[2] <= WIDE and b[1] - b[2] > 0 and b[1] + b[2] < HIGH and b[3] < 0 and b[4] < 0 and saved() is None, f"the candy is on the screen, the needle's point up and to the left of the finger ({b}), and nothing is written down yet")
tap(find("놀이 방법", g["xml"])); check(lambda: (board() or {}).get("panel") == "rules", "the rules open"); shot("2-rules"); sh("input keyevent 4"); check(lambda: (lambda s: s is not None and s["panel"] is None)(board()), "back closes them")
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off"); g = start(); check(named("소리 켜기", g["xml"]), "and stays off"); tap(find("소리 켜기")); check(lambda: named("소리 끄기"), "and on again")
# Another shape is chosen, and the triangle again.
t = time.time(); tap(find("모양 세모")); check(lambda: (board() or {}).get("panel") == "pick", "the shapes open"); shot("3-shapes"); tap(find("동그라미 고르기")); w = log.wait("shape", 4, t); check(w == ["shape", "0"], f"the circle is chosen: {w}")
check(lambda: (lambda s: s is not None and s["shape"] == "동그라미" and s["panel"] is None)(board()), "and lies there")
t = time.time(); tap(find("모양 동그라미")); check(lambda: (board() or {}).get("panel") == "pick", "the shapes open again"); tap(find("세모 고르기")); check(log.wait("shape", 4, t) == ["shape", "1"], "the triangle is chosen again")

# Dabbing at the line cuts nothing.
t = time.time()
for k in range(4): tap(finger(TRIANGLE[0][0] + (TRIANGLE[1][0] - TRIANGLE[0][0]) * k / 4, TRIANGLE[0][1] + (TRIANGLE[1][1] - TRIANGLE[0][1]) * k / 4))
check((board() or {}).get("part") == 0 and not log.said("done", t), "dabbing at the line cuts nothing")
# The triangle: one side, the needle lifted, then the other two. Out without a crack.
t0 = time.time(); side(0); check(lambda: (lambda s: s is not None and 25 <= s["part"] <= 42 and s["cracks"] == 0)(board()), f"one side drawn is about a third cut: {(board() or {}).get('part')}")
check(log.said("done", t0) and not log.said("crack", t0) and not named(HINT, starts=True), f"told as it is cut, and the hint is gone: {log.said('done', t0)}"); shot("4-one-side")
side(1); side(2); out = log.wait("out", 5, t0); check(out is not None and out[1] == "0" and 60 <= int(out[2]) <= 150, f"the triangle is out without a crack, the needle at work some eight seconds: {out}")
check(lambda: (board() or {}).get("panel") == "out", "and says so"); g = board(); shot("5-out"); T = int(out[2])
check(named("세모 뽑음", g["xml"]) and named(f"금 0번 · {T // 10}.{T % 10}초", g["xml"]) and g["part"] == 100 and not named("새 기록", g["xml"]), "the card says how it went; a first time beats nothing")
check(lambda: saved() == f"1;-;0,{T};-;-;-;-", f"written down: {saved()}")
t = time.time(); side(0, 1200); time.sleep(.5); check(not [w for w in HAPPENED if log.said(w, t)], "out, the needle does nothing more")
# The next shape from the card, and from there the triangle again by "다시" after it is broken.
t = time.time(); tap(find("다음 모양", g["xml"], starts=True)); check(log.wait("shape", 4, t) == ["shape", "2"], "the next shape is the star"); check(lambda: (lambda s: s is not None and s["shape"] == "별" and s["part"] == 0 and s["panel"] is None)(board()), "and lies there untouched")
# Scribbled across fast, the candy cracks and at the third crack breaks.
t0 = time.time()
for n in range(8):
    if log.said("broken", t0): break
    draw((-.45, .05 * (n % 3)), (.45, -.05 * (n % 3)), 250); log.take(.4)  # (a quarter of a second for nine tenths of the radius: well over the skidding speed, and long enough for the emulator to tell of the way between)
cracks = [w[1] for w in log.said("crack", t0)]; check(cracks == ["1", "2", "3"] and len(log.said("broken", t0)) == 1 and not log.said("out", t0), f"three cracks, and it is broken: {cracks}")
check(lambda: (board() or {}).get("panel") == "broken", "and says so"); g = board(); shot("6-broken"); check(g["cracks"] == CRACKS and named("깨졌어요", g["xml"]) and saved() == f"1;-;0,{T};-;-;-;-", "three cracks shown, and nothing new written down")
t = time.time(); draw((0, -.3), (.2, -.1), 900); time.sleep(.5); check(not [w for w in HAPPENED if log.said(w, t)], "broken, the needle does nothing more")
t = time.time(); tap(find("다시", g["xml"])); check(log.wait("shape", 4, t) == ["shape", "2"], "again: a new star"); check(lambda: (lambda s: s is not None and s["cracks"] == 0 and s["part"] == 0 and s["panel"] is None)(board()), "untouched")

# Other shapes of screen: opened anew in each, the candy is on the screen and a side drawn is cut.
def whole(what, wide, high):
    global WIDE, HIGH
    log.take(); log.box = None; g = start(); log.take(); b = log.box; WIDE, HIGH = wide, high
    shot(what.replace(" ", "-")); check(b is not None and b[2] > 60 and b[0] - b[2] >= 0 and b[0] + b[2] <= wide and b[1] - b[2] > 0 and b[1] + b[2] < high and g["panel"] is None and g["part"] == 0, f"{what}: the candy is on the screen ({b})")
    t = time.time(); side(0); check(lambda: (lambda s: s is not None and 25 <= s["part"] <= 42 and s["cracks"] == 0)(board()), f"{what}: a side drawn is about a third cut"); check(bool(log.said("done", t)), f"{what}: and told")
W0, H0 = WIDE, HIGH
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 720, 1280)
sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", H0, W0)
sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", W0, H0)
sh("settings put system font_scale 1.0"); time.sleep(1); start(); log.take(); BOX = log.box; WIDE, HIGH = W0, H0

# The release build says nothing to the log: it opens on the first shape, and a short stroke along the top of the circle cuts some of it, as the screen tells.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.dalgona"
sh("input keyevent 3"); time.sleep(.6); sh(f"am start -W -n {PKG}/com.jeiel85.dalgona.ui.MainActivity"); check(lambda: (lambda s: s is not None and s["shape"] == "동그라미" and s["part"] == 0)(board()), "the release build opens on the circle", 30)
log.box = BOX; t = time.time(); draw((-.1, -ROUND), (.1, -ROUND), 700); check(lambda: (lambda s: s is not None and 8 <= s["part"] <= 20 and s["cracks"] == 0)(board()), "a stroke along the line cuts it in the release build (putting the needle down alone cuts nothing)", 12); shot("9-release")
check(not [w for w in HAPPENED if log.said(w, t)], "the release build writes nothing to the log")
# (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.dalgona" in l]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)
