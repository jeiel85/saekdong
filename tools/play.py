"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The steps taken are read back from the app's own save, so a touch that only looks right does not pass.
What lies on every place of the floor, and what the waiting piles hold, is read from what the game tells a screen reader.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.saekdong.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="floor" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "하나 놓아 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="floor" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.saekdong.ui.MainActivity"); began = time.time()
    while "번째 마루" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
start()

COLOURS = "빨강|노랑|파랑|초록|분홍"
def heap(words): return [] if "빈 자리" in words else [(m[1], int(m[2])) for m in re.finditer(rf'({COLOURS}) (\d+)장', words)]
def floor(xml=None):
    """The places of the floor as number -> (middle, what lies there from the top as (colour, how many), width of its box), and the waiting piles alike by slot."""
    xml = xml or screen()
    def boxes(start): return {int(m[1]) - 1: (((int(m[3]) + int(m[5])) / 2, (int(m[4]) + int(m[6])) / 2), heap(m[2]), int(m[5]) - int(m[3]))
                              for m in re.finditer(start + r'([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)}
    places = boxes(r'content-desc="(\d+)번 자리, '); waiting = boxes(r'content-desc="(\d)번째 방석 더미, ')
    if not places: check(False, "the floor tells a screen reader what lies where")
    return places, waiting
def carried(xml=None): m = re.search(r'text="방석 (\d+)/(\d+)', xml or screen()); return (int(m[1]), int(m[2])) if m else (0, 0)
def count(places): return sum(n for _, h, _ in places.values() for _, n in h)
def beside(places, a, b):
    """Two places lie beside each other when their middles are one place apart (a box is 1.4 corners wide, and neighbours 1.73 corners apart)."""
    (ax, ay), (bx, by) = places[a][0], places[b][0]; return a != b and ((ax - bx) ** 2 + (ay - by) ** 2) ** .5 < places[a][2] / 1.4 * 1.9
def shows(places, p): return places[p][1][0][0] if places[p][1] else None
def rested(places): return not any(shows(places, a) and shows(places, a) == shows(places, b) for a in places for b in places if beside(places, a, b))

shot("1-start")
places, waiting = floor()
check(len(places) == 19 and len(waiting) == 3 and places[0][2] > 100, f"the first floor has {len(places)} places, {places[0][2]} wide each, and three piles wait")
check(sum(len([q for q in places if beside(places, p, q)]) for p in places) == 84, "every place knows the places beside it")
check(rested(places), "no two piles beside each other show the same colour")
c = places[0][2] / 1.4
alone = [p for p in places if not places[p][1] and all(not places[q][1] for q in places if beside(places, p, q))]
# A tap on a waiting pile chooses it; a tap on a place then sets it down there.
press(waiting[0][0], lambda: "고름" in screen(), "a tap on a waiting pile chose it")
spot = alone[0]
press(places[spot][0], lambda: steps() == [f"0@{spot}"], f"a tap on place {spot + 1} set it down there")
def came(): now, left = floor(); return now[spot][1] == waiting[0][1] and 0 not in left
check(came, "and the place tells of the pile that came")
press(again, lambda: steps() == [], "the button took it back")
check(lambda: len(floor()[1]) == 3, "and three piles wait again")
# A pile dragged onto the floor lies down on the free place under it: it is held a little above the finger.
spot = alone[-1]; x, y = places[spot][0]
drag(waiting[1][0], (x, y + 1.2 * c), 700)
check(lambda: steps() == [f"1@{spot}"], f"a pile dragged to place {spot + 1} lies there")
drag(wait(lambda: floor()[1].get(0))[0], (W / 2, top + 20 * D), 500); time.sleep(1); check(steps() == [f"1@{spot}"], "a pile let go beside the floor went back")
start(); check(lambda: steps() == [f"1@{spot}"] and len(floor()[1]) == 2, "the floor is as it was after a restart")
# Eight piles by touch, each beside its own colour where that can be: the cushions gather, none is lost, and the floor comes to rest every time.
met = 0
for turn in range(8):
    xml = screen()
    if "다음 마루로" in xml: break
    places, waiting = floor(xml); got, goal = carried(xml); before = count(places) + got
    free = [p for p in places if not places[p][1]]
    if not free: tap(bulb); check(lambda: any(not h for _, h, _ in floor()[0].values()), "help took the highest pile off a full floor"); continue
    def meets(s, p): return any(beside(places, p, q) and shows(places, q) == waiting[s][1][0][0] for q in places)
    slot, spot = next(((s, p) for s in sorted(waiting) for p in free if meets(s, p)), (min(waiting), free[0]))
    size = sum(n for _, n in waiting[slot][1]); met += meets(slot, spot)
    press(waiting[slot][0], lambda: f'{slot + 1}번째 방석 더미, ' in screen() and "고름" in screen(), f"pile {slot + 1} was chosen")
    press(places[spot][0], lambda: steps()[-1:] == [f"{slot}@{spot}"], f"pile {slot + 1} went to place {spot + 1}")
    # What the floor tells is read until it has caught up with the move: nothing lost, and at rest.
    def kept():
        xml = screen()
        if "다음 마루로" in xml or "번 자리" not in xml: return "done"
        now = floor(xml)[0]; got = carried(xml)[0]
        return (got >= goal or count(now) + got == before + size) and rested(now)
    how = wait(kept, 8)
    if how == "done": break
    check(bool(how), f"none of its {size} cushions was lost, and no two piles beside each other show the same colour")
    if turn == 4: shot("2-piled")
check(met > 0, f"{met} piles were set down beside their own colour")
for _ in range(60):
    if "다음 마루로" in screen(): break
    for _ in range(3): tap(bulb)   # help sets a pile down, or takes the highest away when the floor is full
check(lambda: "다음 마루로" in screen() and "방석 30장" in screen(), "help set piles down until thirty cushions were carried off")
time.sleep(3); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next floor came")

for n in (2, 7, 12, 16, 22, 26):
    start(n)
    for _ in range(9): tap(bulb)
    check(lambda: len(steps()) == 9 or "다음 마루로" in screen(), f"nine presses of help were nine steps on floor {n} ({','.join(steps())})")
    time.sleep(2); shot(f"floor-{n:02d}")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Saekdong:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.saekdong/.ui.MainActivity")
check(lambda: "com.jeiel85.saekdong/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(3); shot("5-release")
