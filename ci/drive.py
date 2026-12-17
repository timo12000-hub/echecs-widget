"""Plays the widget shown in the app by tapping its squares, and writes a report."""
import re, subprocess, time, xml.etree.ElementTree as ET

OUT, PKG = "ci/out", "fr.echecs.widget"
report = []


def sh(*a):
    return subprocess.run(["adb", *a], capture_output=True).stdout


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(sh("exec-out", "screencap", "-p"))


def check(ok, what):
    report.append(("OK   " if ok else "ÉCHEC") + " " + what)
    print(report[-1], flush=True)


def state():
    lines = [l for l in sh("logcat", "-d", "-s", "EchecsTest:I").decode(errors="replace").splitlines() if "STATE" in l]
    if not lines:
        return {}
    return dict(re.findall(r"(\w+)=(\S+)", lines[-1]))


def dismiss_anr():
    """The test emulator is slow: close an "isn't responding" box of another app if it shows."""
    for _ in range(3):
        sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        sh("pull", "/sdcard/ui.xml", f"{OUT}/ui.xml")
        hit = None
        for node in ET.parse(f"{OUT}/ui.xml").iter("node"):
            if node.get("text") == "Wait":
                hit = node
        if hit is None:
            return
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", hit.get("bounds")))
        sh("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
        time.sleep(2)


def views():
    dismiss_anr()
    found = {}
    for node in ET.parse(f"{OUT}/ui.xml").iter("node"):
        rid = node.get("resource-id", "")
        if rid.startswith(PKG + ":id/"):
            name = rid.split("/")[-1]
            if name not in found:   # the first widget on the page: the big one
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
                found[name] = ((x1 + x2) // 2, (y1 + y2) // 2)
    return found


def tap(xy, wait=2.0):
    sh("shell", "input", "tap", str(xy[0]), str(xy[1]))
    time.sleep(wait)


def cell(v, st, sq):
    disp = 63 - sq if st.get("flip") == "true" else sq
    return v["c%d" % disp]


def solve(name):
    """Plays the solution of the puzzle in play; returns the state after it."""
    start = state().get("url")
    for i in range(12):
        st = state()
        if st.get("url") != start or "sol" not in st:
            break
        v = views()
        a, z = map(int, st["sol"].split(","))
        tap(cell(v, st, a), 1.5)
        tap(cell(v, st, z), 3)
        shot(f"{name}_{i}")
    return state()


# 1. The widget shows a puzzle.
st = {}
for _ in range(40):
    st = state()
    if st.get("url", "none") != "none" and "sol" in st:
        break
    time.sleep(3)
v = views()
shot("01_debut")
check(st.get("url", "none") != "none", "un problème Lichess est chargé (%s)" % st.get("url"))
check(len([k for k in v if re.fullmatch(r"c\d+", k)]) == 64, "les 64 cases sont présentes dans le widget")
time.sleep(10)
check(int(state().get("queue", 0)) >= 1, "des problèmes sont gardés d'avance (file : %s)" % state().get("queue"))

# 2. The hint lights up, then hides.
tap(v["pill_main"])
shot("02_indice")
check(state().get("hint") == "true", "Indice : la pièce à jouer s'éclaire")
tap(v["pill_main"])
check(state().get("hint") == "false", "Masquer : l'indice s'éteint")

# 3. A wrong move: select a piece (dots show), then a wrong square.
st = state()
if "alt" in st:
    a, z = map(int, st["alt"].split(","))
    tap(cell(v, st, a))
    shot("03_selection")
    check(state().get("sel") == str(a), "toucher une pièce la sélectionne")
    tap(cell(v, st, z))
    shot("04_erreur")
    st2 = state()
    check(st2.get("msg") == "miss" and st2.get("misses") == "1", "un mauvais coup est refusé et compté")

# 4. Solve it after the error: the next puzzle comes, the history shows red.
before = state()
after = solve("05_resolution")
shot("06_suivant_auto")
check(after.get("url") != before.get("url"), "résolu : le problème suivant arrive tout seul")
check(after.get("results", "").endswith("0"), "bilan : rouge (une erreur avant de trouver)")

# 5. Solve the next one with no error: green.
after2 = solve("07_sans_erreur")
shot("08_vert")
check(after2.get("results", "").endswith("1"), "bilan : vert (résolu sans erreur)")
check(after2.get("msg") == "solved", "message Bravo affiché")

# 6. The arrow brings another puzzle.
v = views()
u = state().get("url")
tap(v["disc_next"], 4)
shot("09_fleche")
check(state().get("url") != u, "la flèche passe à un autre problème")

with open(f"{OUT}/rapport.txt", "w") as f:
    f.write("\n".join(report) + "\n")

# 7. Difficulty: very easy, then very hard; the puzzles that come follow it.
def find_text(t):
    sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    sh("pull", "/sdcard/ui.xml", f"{OUT}/ui_diff.xml")
    for node in ET.parse(f"{OUT}/ui_diff.xml").iter("node"):
        if node.get("text") == t:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            return ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def scroll(to_bottom):
    for _ in range(3):
        if to_bottom:
            sh("shell", "input", "swipe", "540", "1900", "540", "500", "300")
        else:
            sh("shell", "input", "swipe", "540", "600", "540", "2000", "300")
        time.sleep(0.8)


def pick(label, currents=("Très facile", "Facile", "Normal", "Difficile", "Très difficile")):
    scroll(True)   # the choices sit under the widgets
    for current in currents:
        xy = find_text(current)
        if xy:
            tap(xy, 1.5)
            break
    xy = find_text(label)
    check(xy is not None, "le choix « %s » est proposé" % label)
    if xy:
        tap(xy, 2)
    scroll(False)
    time.sleep(10)


def ratings(n):
    rs, v = [], views()
    for _ in range(n):
        tap(v["disc_next"], 5)
        rs.append(int(state().get("rating", 0)))
    return rs


def fetched(part):
    log = sh("logcat", "-d", "-s", "EchecsTest:I").decode(errors="replace")
    return [l.split("FETCH ")[1] for l in log.splitlines() if "FETCH " in l and part in l]


def ratings(n):
    rs, v = [], views()
    for _ in range(n):
        tap(v["disc_next"], 5)
        rs.append(int(state().get("rating", 0)))
    return rs


time.sleep(30)
try:
    pick("Très facile")
    shot("10_tres_facile")
    easy = ratings(2)
    check(len(fetched("difficulty=easiest")) > 0, "très facile : l'appli demande difficulty=easiest à Lichess (%s)" % fetched("difficulty=easiest")[:1])
    pick("Très difficile")
    shot("11_tres_difficile")
    hard = ratings(2)
    check(len(fetched("difficulty=hardest")) > 0, "très difficile : l'appli demande difficulty=hardest à Lichess")
    ok200 = [l for l in fetched("difficulty=") if l.endswith("200")]
    report.append("info  niveaux reçus : très facile %s, très difficile %s ; réponses 200 : %d" % (easy, hard, len(ok200)))
except Exception as e:
    check(False, "test de difficulté : %r" % e)

time.sleep(75)   # past the minute Lichess may ask to wait
try:
    pick("Partie italienne", ("Toutes",))
    shot("12_italienne")
    time.sleep(5)
    check(any(l.endswith("200") for l in fetched("angle=Italian_Game")), "partie italienne : l'appli demande angle=Italian_Game à Lichess et reçoit un problème (%s)" % fetched("angle=Italian_Game")[:1])
except Exception as e:
    check(False, "test d'ouverture : %r" % e)

time.sleep(75)
try:
    pick("Noirs", ("Les deux",))
    shot("14_camp_noirs")
    time.sleep(5)
    check(len(fetched("color=black")) > 0, "camp Noirs : l'appli demande color=black à Lichess (%s)" % fetched("color=black")[:1])
    st = state()
    if st.get("url", "none") != "none" and any(l.endswith("200") for l in fetched("color=black")):
        check(st.get("flip") == "true", "camp Noirs : le problème se joue avec les noirs (échiquier retourné)")
except Exception as e:
    check(False, "test du camp : %r" % e)

busy = [l for l in fetched("") if l.endswith("429")]
report.append("info  refus « trop de demandes » de Lichess pendant le test : %d" % len(busy))
with open(f"{OUT}/rapport.txt", "w") as f:
    f.write("\n".join(report) + "\n")
print("\n".join(report[-2:]))
