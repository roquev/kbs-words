#!/usr/bin/env python3
"""Deux émulateurs, reliés par leur Bluetooth virtuel, jouent l'un contre l'autre avec KBS WORDS.

Usage : duo_test.py chemin.apk dossier_des_captures

Le parcours : association des deux téléphones, création et jonction de la partie, de vrais mots posés à la main
sur chaque téléphone, une passe, un échange de lettres, une coupure puis la reconnexion, un abandon, la revanche,
le départ d'un joueur. Après chaque tour, les deux téléphones doivent afficher les mêmes scores, le même sac et le
même plateau (comparé pixel par pixel quand Pillow est installé).
"""
import io
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.kbs.words"
HOST, GUEST = "emulator-5554", "emulator-5556"
NAME = {HOST: "hote", GUEST: "invite"}
failures = []
shots = 0
APK = OUT = ""

# Mots qu'on sait valides (vérifiés contre le dictionnaire du jeu) : le test n'a pas à connaître les règles.
TWO = ("AI AN AS AU ES ET EN IL IN LA LE LI LU NA NE NI NU ON OR OS OU RA RE RI RU SA SE SI SU TA TE TO TU UN US UT "
       "DA DE DO DU EU MA ME MI MU BA BE BI BU CA CE CI PI PU FA FI HA HE HI HO VA VE VU JE KA XI YA YE").split()
THREE = ("AIR AMI ARC ART BAL BAR BUS CAR COL CRI DOS EAU ETE FEE FIL FIN FOU GAZ ILE JEU LIT LOI MER MOI MOT MUR NEZ NOM "
         "NUL OIE OUI PAS PIN PRE RAT RIZ ROI RUE SAC SEL SIX SOL SUD THE TOI UNE VIE VIN VUE ZOO").split()
FOUR = ("AMIS ARTS BEAU BLEU CHAT DEUX DONC FAIT JOUR LUNE MAIN MAIS MOIS NUIT PAIN PORT ROSE SOIR TOUT VERT VOIR VOUS NOUS "
        "LIRE DIRE RIRE TIRE SOLE SALE MALE PALE BALE").split()
FIVE = "ARBRE TABLE FLEUR LIVRE PLAGE CHIEN MAISON ROUGE NUAGE PLUIE".split()
VALID = set(TWO + THREE + FOUR + FIVE)
SIZE = 15


# ---- Raisonnement sur le plateau : sans téléphone, donc vérifiable seul --------------------------------------------

def spelled(board, col, row, dx, dy):
    """Le mot formé par la case (col,row) dans la direction (dx,dy) : toute la suite de lettres qui la touche."""
    c, r = col, row
    while (c - dx, r - dy) in board:
        c, r = c - dx, r - dy
    letters = []
    while (c, r) in board:
        letters.append(board[(c, r)])
        c, r = c + dx, r + dy
    return "".join(letters)


def legal_single(board, col, row, letter):
    """Une seule lettre posée contre le plateau : elle doit toucher une lettre et ne former que des mots connus."""
    if not (0 <= col < SIZE and 0 <= row < SIZE) or (col, row) in board:
        return False
    if not any((col + dx, row + dy) in board for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
        return False
    after = dict(board)
    after[(col, row)] = letter
    for dx, dy in ((1, 0), (0, 1)):
        word = spelled(after, col, row, dx, dy)
        if len(word) > 1 and word not in VALID:
            return False
    return True


def connected_play(board, rack):
    """Une lettre du chevalet posée contre le plateau : (colonne, ligne, lettre), ou None."""
    for (col, row) in sorted(board):
        for dx, dy in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            for letter in sorted(set(rack)):
                if letter != "?" and legal_single(board, col + dx, row + dy, letter):
                    return col + dx, row + dy, letter
    return None


def first_word(rack):
    """Le plus long mot connu qu'on peut former avec ces lettres, ou None."""
    best = None
    for word in sorted(VALID, key=lambda w: (-len(w), w)):
        pool = list(rack)
        if all(ch in pool and not pool.remove(ch) for ch in word):
            best = word
            break
    return best


def selftest():
    assert first_word(list("CHIENXX")) == "CHIEN"
    assert first_word(list("QQQQQQQ")) is None
    board = {(7, 7): "L", (8, 7): "A"}
    play = connected_play(board, list("UXXQQQQ"))
    assert play is not None and spelled({**board, (play[0], play[1]): play[2]}, play[0], play[1], 0, 1) in VALID, play
    assert connected_play(board, list("QQQQQQQ")) is None
    assert not legal_single(board, 7, 7, "A") and not legal_single(board, 0, 0, "A")
    assert legal_single(board, 8, 8, "S") and not legal_single(board, 8, 8, "Q")  # « AS » en colonne, mais pas « AQ »
    assert spelled(board, 7, 7, 1, 0) == "LA" and spelled(board, 8, 7, 1, 0) == "LA" and spelled(board, 7, 7, 0, 1) == "L"
    assert all(len(w) >= 2 for w in VALID)
    print("auto-test du raisonnement : OK")


# ---- Téléphone ------------------------------------------------------------------------------------------------------

def adb(serial, *args, binary=False):
    try:
        done = subprocess.run(["adb", "-s", serial, *args], capture_output=True, timeout=120)
    except subprocess.TimeoutExpired:
        print(f"DÉLAI DÉPASSÉ : {NAME[serial]} {' '.join(args)}")
        return b"" if binary else ""
    return done.stdout if binary else (done.stdout + done.stderr).decode("utf-8", errors="replace")


def dump(serial):
    adb(serial, "shell", "rm", "-f", "/sdcard/ui.xml")
    for _ in range(3):
        adb(serial, "shell", "uiautomator", "dump", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(adb(serial, "exec-out", "cat", "/sdcard/ui.xml"))
            break
        except ET.ParseError:
            time.sleep(1)
    else:
        return []
    out = []
    for n in root.iter("node"):
        b = [int(v) for v in re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))]
        text = n.get("text") or n.get("content-desc") or ""
        if text and b[2] > b[0] and b[3] > b[1]:
            out.append((text, b))
    return out


def texts(serial):
    return [t for t, _ in dump(serial)]


def size(serial):
    found = re.findall(r"(\d+)x(\d+)", adb(serial, "shell", "wm", "size"))
    return (int(found[-1][0]), int(found[-1][1])) if found else (1080, 2340)


def density(serial):
    values = re.findall(r"density: (\d+)", adb(serial, "shell", "wm", "density"))
    return int(values[-1]) / 160 if values else 2.75


def swipe(serial, up=True):
    # Au bord gauche, hors du plateau : un balayage ne doit pas déplacer une lettre.
    _, height = size(serial)
    a, b = (height * 7 // 10, height * 3 // 10) if up else (height * 3 // 10, height * 8 // 10)
    adb(serial, "shell", "input", "swipe", "20", str(a), "20", str(b), "300")
    time.sleep(0.8)


def top(serial):
    for _ in range(3):
        swipe(serial, up=False)


def center(b):
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def press(serial, point):
    adb(serial, "shell", "input", "tap", str(point[0]), str(point[1]))
    time.sleep(1)


def tap(serial, label, prefix=False, scrolls=5, required=True, contains=False):
    for attempt in range(scrolls + 1):
        for text, b in dump(serial):
            if text == label or (prefix and text.startswith(label)) or (contains and label in text):
                press(serial, center(b))
                return True
        if attempt < scrolls:
            swipe(serial)
    if required:
        failures.append(f"{NAME[serial]} : élément absent « {label} »")
        print(f"ABSENT ({NAME[serial]}) : {label}\n  {texts(serial)}")
    return False


def wait_text(serial, needle, seconds=30, scrolls=True):
    end = time.time() + seconds
    turn = 0
    while time.time() < end:
        if any(needle.lower() in t.lower() for t in texts(serial)):
            return True
        turn += 1
        if scrolls and turn % 3 == 0:
            swipe(serial, up=(turn % 6 == 0))
        time.sleep(1)
    return False


def expect(serial, needle, step, seconds=30, scrolls=True):
    if wait_text(serial, needle, seconds, scrolls):
        print(f"OK : {step} ({NAME[serial]} affiche « {needle} »)")
        return True
    failures.append(f"{step} : « {needle} » absent sur {NAME[serial]}")
    print(f"ÉCHEC : {step} ({NAME[serial]})\n  {texts(serial)}")
    return False


def screencap(serial):
    return adb(serial, "exec-out", "screencap", "-p", binary=True)


def shot(serial, name):
    global shots
    shots += 1
    with open(os.path.join(OUT, f"{shots:02d}_{name}_{NAME[serial]}.png"), "wb") as f:
        f.write(screencap(serial))


# ---- Ce que montre l'écran de jeu -----------------------------------------------------------------------------------

def board_box(serial):
    return next((b for t, b in dump(serial) if t == "Plateau de jeu 15 par 15"), None)


def rack_tiles(serial):
    """Les lettres du chevalet, de gauche à droite : (lettre, centre)."""
    found = []
    for t, b in dump(serial):
        if t.startswith("Lettre "):
            letter = "?" if t.startswith("Lettre joker") else t.split(",")[0][7:]
            found.append((b[0], letter, center(b)))
    return [(letter, point) for _, letter, point in sorted(found)]


def rack_letters(serial):
    return [letter for letter, _ in rack_tiles(serial)]


def bag(serial):
    for t in texts(serial):
        m = re.match(r"Sac : (\d+)", t)
        if m:
            return int(m.group(1))
    return None


def scoreboard(serial):
    """((nom, score), …) dans l'ordre d'affichage : le nom est suivi de son score."""
    ts = texts(serial)
    out = []
    for i in range(len(ts) - 1):
        if re.fullmatch(r"-?\d+", ts[i + 1]) and ts[i].startswith("Joueur"):
            out.append((ts[i], int(ts[i + 1])))
    return out


def waiting(serial):
    return any("réfléchit" in t for t in texts(serial))


def board_crop(serial, box):
    try:
        from PIL import Image
    except ImportError:
        return None
    image = Image.open(io.BytesIO(screencap(serial))).convert("RGB")
    return image.crop(tuple(box))


def boards_match(box_a, box_b):
    """Plateau identique sur les deux écrans, à quelques pixels d'animation près ; None si Pillow manque."""
    a, b = board_crop(HOST, box_a), board_crop(GUEST, box_b)
    if a is None or b is None or a.size != b.size:
        return None
    from PIL import ImageChops
    diff = ImageChops.difference(a, b).convert("L")
    different = sum(1 for p in diff.getdata() if p > 48)
    return different / (a.size[0] * a.size[1])


def same_state(step, seconds=30):
    """Les deux téléphones montrent les mêmes scores, le même sac et le même plateau."""
    end = time.time() + seconds
    last = None
    while True:
        a, b = scoreboard(HOST), scoreboard(GUEST)
        bags = (bag(HOST), bag(GUEST))
        if len(a) == 2 and a == b and bags[0] is not None and bags[0] == bags[1]:
            time.sleep(2.5)  # les dernières lettres finissent leur petit rebond
            box_a, box_b = board_box(HOST), board_box(GUEST)
            share = boards_match(box_a, box_b) if box_a and box_b else None
            if share is None:
                print(f"OK : {step} — scores {a} et sac {bags[0]} identiques (plateau non comparé : Pillow absent)")
                return a
            if share < 0.003:
                print(f"OK : {step} — scores {a}, sac {bags[0]}, plateaux identiques ({share:.4%} de pixels différents)")
                return a
            last = f"plateaux différents : {share:.2%} de pixels"
        else:
            last = f"scores {a} / {b}, sacs {bags}"
        if time.time() > end:
            failures.append(f"{step} : téléphones en désaccord ({last})")
            print(f"ÉCHEC : {step} — {last}")
            shot(HOST, "desaccord")
            shot(GUEST, "desaccord")
            return None
        time.sleep(1.5)


def place(serial, tiles):
    """Pose des lettres sur le plateau : la première en la glissant, les suivantes en les touchant."""
    box = board_box(serial)
    if box is None:
        failures.append(f"{NAME[serial]} : plateau introuvable")
        return False
    cell = (box[2] - box[0]) / SIZE
    lift = 56 * density(serial)  # la tuile glissée est tenue au-dessus du doigt
    dragged = False
    for col, row, letter in tiles:
        x = int(box[0] + (col + 0.5) * cell)
        y = int(box[1] + (row + 0.5) * cell)
        tile = next((p for l, p in rack_tiles(serial) if l == letter), None)
        if tile is None:
            failures.append(f"{NAME[serial]} : la lettre {letter} n'est pas au chevalet")
            return False
        before = len(rack_tiles(serial))
        if not dragged:
            adb(serial, "shell", "input", "swipe", str(tile[0]), str(tile[1]), str(x), str(int(y + lift)), "800")
            time.sleep(1.5)
            if len(rack_tiles(serial)) < before:
                dragged = True
                continue
        adb(serial, "shell", "input", "tap", str(tile[0]), str(tile[1]))
        time.sleep(0.7)
        adb(serial, "shell", "input", "tap", str(x), str(y))
        time.sleep(1)
        if len(rack_tiles(serial)) >= before:
            adb(serial, "shell", "input", "tap", str(tile[0]), str(tile[1]))  # désélectionner
            failures.append(f"{NAME[serial]} : la lettre {letter} ne se pose pas en ({col},{row})")
            return False
    return True


def validate(serial, label):
    """Touche « Valider » et ferme la fête d'un beau coup si elle s'ouvre."""
    if not tap(serial, "Valider", scrolls=0):
        return False
    time.sleep(2.5)
    for _ in range(2):
        if "Continuer" in texts(serial):
            print(f"{NAME[serial]} : beau coup, fête fermée ({label})")
            tap(serial, "Continuer", scrolls=0, required=False)
            time.sleep(1.5)
    return True


# ---- Les tours --------------------------------------------------------------------------------------------------------

board = {}     # cases posées : (colonne, ligne) -> lettre
stats = {"words": {HOST: 0, GUEST: 0}}


def mover_and_other():
    """Celui des deux qui a la main ; attend que l'un des deux seulement soit en train d'attendre."""
    end = time.time() + 45
    while time.time() < end:
        h, g = waiting(HOST), waiting(GUEST)
        if h != g:
            return (GUEST, HOST) if h else (HOST, GUEST)
        time.sleep(1.5)
    failures.append("on ne sait pas lequel des deux a la main")
    return None, None


def hidden_rack(mover, other):
    """Chacun ne voit que ses lettres : 7 chez celui qui joue, 7 chez l'autre, et jamais celles de l'adversaire."""
    mine, theirs = rack_letters(mover), rack_letters(other)
    if len(mine) != 7 or len(theirs) != 7:
        failures.append(f"chevalets : {len(mine)} et {len(theirs)} lettres visibles au lieu de 7 et 7")
    for serial in (mover, other):
        if any("KBS" == t for t in texts(serial)):
            failures.append(f"{NAME[serial]} : un dos de tuile « KBS » s'affiche à la place de ses lettres")


def play_word(mover, other, label):
    """Pose un vrai mot : le premier traverse l'étoile centrale, les suivants touchent le plateau."""
    rack = rack_letters(mover)
    before = scoreboard(mover)
    if not board:
        word = first_word(rack)
        if word is None:
            return False
        tiles = [(7 + i, 7, ch) for i, ch in enumerate(word)]
        shown = word
    else:
        play = connected_play(board, rack)
        if play is None:
            return False
        tiles = [play]
        shown = None
    print(f"{NAME[mover]} joue {tiles} avec {''.join(rack)} ({label})")
    if not place(mover, tiles):
        return False
    if shown and not wait_text(mover, f"{shown} ·", 6, scrolls=False):
        failures.append(f"{label} : l'aperçu du mot {shown} est absent sur {NAME[mover]} : {texts(mover)[:25]}")
    shot(mover, f"{label}_pose")
    if not validate(mover, label):
        return False
    for col, row, letter in tiles:
        board[(col, row)] = letter
    stats["words"][mover] += 1
    after = same_state(label)
    if after and before and sum(s for _, s in after) <= sum(s for _, s in before):
        failures.append(f"{label} : aucun point marqué ({before} -> {after})")
    expect(other, "joue", f"{label} : l'adversaire voit le coup", 20, scrolls=False)
    shot(mover, f"{label}_mover")
    shot(other, f"{label}_autre")
    return True


def play_pass(mover, other, label):
    if not tap(mover, "Passer", scrolls=0):
        return False
    tap(mover, "Passer", scrolls=0)
    expect(other, "passe son tour", f"{label} : la passe est vue", 25, scrolls=False)
    same_state(label)
    return True


def play_exchange(mover, other, label):
    before = rack_letters(mover)
    if not tap(mover, "Échanger", scrolls=0):
        return False
    time.sleep(1)
    letters = [(t, b) for t, b in dump(mover) if len(t) == 1 and t.isalpha() and t.isupper()]
    for _, b in letters[:2]:
        press(mover, center(b))
    if not tap(mover, "Échanger 2", scrolls=0):
        return False
    expect(other, "échange 2 lettre", f"{label} : l'échange est vu", 25, scrolls=False)
    time.sleep(2)
    after = rack_letters(mover)
    print(f"{NAME[mover]} : chevalet avant {''.join(before)}, après {''.join(after)}")
    if len(after) != 7:
        failures.append(f"{label} : chevalet de {len(after)} lettres après l'échange")
    same_state(label)
    return True


def one_turn(label, wanted):
    """Un tour : le mot voulu si c'est possible, sinon une passe pour que la partie continue."""
    mover, other = mover_and_other()
    if mover is None:
        return False
    hidden_rack(mover, other)
    done = False
    if wanted == "word":
        done = play_word(mover, other, label)
        if not done:
            print(f"{label} : aucun mot possible avec {''.join(rack_letters(mover))}, passe")
    elif wanted == "exchange":
        done = play_exchange(mover, other, label)
    if not done:
        done = play_pass(mover, other, label + "_passe")
    return done


# ---- Association et connexion -----------------------------------------------------------------------------------------

def bluetooth_on(serial):
    adb(serial, "shell", "svc", "bluetooth", "enable")
    for _ in range(20):
        if adb(serial, "shell", "settings", "get", "global", "bluetooth_on").strip() == "1":
            time.sleep(4)
            return True
        time.sleep(1)
    return False


def bonded(serial):
    dumpsys = adb(serial, "shell", "dumpsys", "bluetooth_manager")
    block = re.search(r"Bonded devices:(.*?)(\n\s*\n|\Z)", dumpsys, re.S)
    return bool(block and re.search(r"[0-9A-FX]{2}:[0-9A-FX]{2}", block.group(1)))


def found_devices(serial):
    """Appareils détectés : ce qui est listé sous « Available devices » (pas le nom du téléphone)."""
    nodes = dump(serial)
    limit = next((b[3] for t, b in nodes if t == "Available devices"), None)
    if limit is None:
        return []
    return [(t, b) for t, b in nodes if b[1] >= limit and "Bluetooth address" not in t]


def open_pairing(serial):
    adb(serial, "shell", "am", "force-stop", "com.android.settings")
    adb(serial, "shell", "am", "start", "-a", "android.settings.BLUETOOTH_SETTINGS")
    time.sleep(5)
    tap(serial, "Pair new device", scrolls=2, required=False)
    time.sleep(3)


def pair():
    """Associe les deux émulateurs, comme le ferait une personne dans les réglages."""
    for serial in (HOST, GUEST):
        if not bluetooth_on(serial):
            failures.append(f"{NAME[serial]} : Bluetooth impossible à activer")
            return False
        print(NAME[serial], "Bluetooth activé", flush=True)
    for attempt in range(3):
        # L'écran « Pair new device » rend aussi le téléphone visible.
        open_pairing(HOST)
        open_pairing(GUEST)
        devices = []
        for _ in range(8):
            devices = found_devices(GUEST)
            if devices:
                break
            time.sleep(2)
        print(f"essai {attempt + 1} : appareils vus par l'invité : {[t for t, _ in devices]}")
        if not devices:
            print(f"  hôte {texts(HOST)[:20]}\n  invité {texts(GUEST)[:20]}")
            continue
        press(GUEST, center(devices[0][1]))
        for step in range(8):
            for serial in (HOST, GUEST):
                nodes = dump(serial)
                seen = [t for t, _ in nodes]
                button = next((b for t, b in nodes if t.lower() in ("pair", "pair & connect", "ok")), None)
                if button:
                    print(f"  demande d'association sur {NAME[serial]} : {seen[:12]}")
                    press(serial, center(button))
            if bonded(HOST) and bonded(GUEST):
                print("OK : les deux émulateurs sont associés")
                return True
            if step in (2, 5):
                adb(HOST, "shell", "cmd", "statusbar", "expand-notifications")
                time.sleep(2)
                print(f"  notifications hôte : {texts(HOST)[:30]}")
                tap(HOST, "Pair & connect", scrolls=0, required=False) or tap(
                    HOST, "Pairing request", prefix=True, scrolls=0, required=False)
                adb(HOST, "shell", "cmd", "statusbar", "collapse")
        print(f"essai {attempt + 1} : pas associés ; hôte {texts(HOST)[:20]} ; invité {texts(GUEST)[:20]}")
    failures.append("association Bluetooth des émulateurs impossible")
    return False


def launch(serial):
    adb(serial, "shell", "am", "force-stop", PKG)
    adb(serial, "shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    return wait_text(serial, "Jouer par Bluetooth", 60)


def host_name():
    return adb(HOST, "shell", "settings", "get", "secure", "bluetooth_name").strip()


def rejoin():
    """L'invité (relancé) retrouve la partie de l'hôte par l'écran Bluetooth."""
    top(GUEST)
    tap(GUEST, "Jouer par Bluetooth")
    tap(GUEST, "Rejoindre")
    return tap(GUEST, host_name())


def open_game():
    """L'hôte crée la partie, l'invité la rejoint : les deux arrivent sur le plateau."""
    name = host_name()
    top(HOST)
    tap(HOST, "Jouer par Bluetooth")
    tap(HOST, "Créer la partie")
    if not expect(HOST, "Salle d'attente", "l'hôte attend dans la salle d'attente"):
        return False
    shot(HOST, "attente")
    top(GUEST)
    tap(GUEST, "Jouer par Bluetooth")
    tap(GUEST, "Rejoindre")
    shot(GUEST, "rejoindre")
    if not tap(GUEST, name):
        return False
    # Depuis la 1.8 l'hôte ouvre la partie lui-même quand les joueurs sont là.
    if not expect(GUEST, "En attente du début de la partie", "l'invité est dans la salle d'attente", 60, scrolls=False):
        shot(GUEST, "echec_connexion")
        shot(HOST, "echec_connexion")
        return False
    if not expect(HOST, "Commencer la partie à 2", "l'hôte voit arriver l'invité", 40):
        return False
    shot(HOST, "salle")
    shot(GUEST, "salle")
    if not tap(HOST, "Commencer la partie à 2"):
        return False
    if not expect(GUEST, "Sac :", "l'invité voit le plateau", 60, scrolls=False):
        shot(GUEST, "echec_connexion")
        shot(HOST, "echec_connexion")
        return False
    expect(HOST, "Sac :", "l'hôte voit le plateau", 30, scrolls=False)
    time.sleep(3)
    return True


def scenario():
    for serial in (HOST, GUEST):
        print(adb(serial, "install", "-r", APK).strip())
        adb(serial, "shell", "pm", "grant", PKG, "android.permission.BLUETOOTH_CONNECT")
        adb(serial, "shell", "svc", "wifi", "disable")
        adb(serial, "shell", "svc", "data", "disable")
        adb(serial, "logcat", "-c")
    for serial in (HOST, GUEST):
        if not launch(serial):
            failures.append(f"{NAME[serial]} : accueil sans « Jouer par Bluetooth » : {texts(serial)[:25]}")
            return
    shot(HOST, "accueil")

    print("--- Créer et rejoindre")
    if not open_game():
        return
    start = same_state("départ")
    shot(HOST, "depart")
    shot(GUEST, "depart")
    if start and any(s != 0 for _, s in start):
        failures.append(f"départ : scores non nuls {start}")
    names = [n for n, _ in (start or [])]
    if names and len(set(names)) != 2:
        failures.append(f"départ : deux joueurs de même nom {names}")
    else:
        print(f"OK : noms des joueurs {names}")

    print("--- Tours à tour de rôle")
    plan = ["word", "word", "pass", "exchange"]
    for i, wanted in enumerate(plan):
        if not one_turn(f"tour{i + 1}_{wanted}", "word" if wanted == "word" else wanted):
            return
    extra = 0
    while (stats["words"][HOST] == 0 or stats["words"][GUEST] == 0) and extra < 8:
        extra += 1
        if not one_turn(f"tour{len(plan) + extra}_mot", "word"):
            return
    for serial in (HOST, GUEST):
        if stats["words"][serial] == 0:
            failures.append(f"{NAME[serial]} n'a posé aucun mot pendant l'essai")
    print(f"mots posés : hôte {stats['words'][HOST]}, invité {stats['words'][GUEST]}")

    # DUO_CUT : « kill » ferme brutalement l'appli de l'invité puis la rouvre (téléphone éteint, appli tuée) ;
    # « host » ou « guest » éteint la radio Bluetooth d'un téléphone (l'émulateur s'arrête alors des deux côtés,
    # voir docs/RAPPORT_DE_TESTS.md) ; « none » saute l'essai.
    cut = os.environ.get("DUO_CUT", "kill")
    if cut == "kill":
        print("--- Coupure par arrêt brutal de l'appli de l'invité, puis retour")
        before = same_state("avant coupure")
        adb(GUEST, "shell", "am", "force-stop", PKG)
        # Depuis la 1.8 l'hôte garde la porte ouverte : il signale l'absent et le laisse revenir sans rien toucher.
        expect(HOST, "est déconnecté", "coupure vue par l'hôte", 40, scrolls=False)
        shot(HOST, "coupure")
        adb(GUEST, "shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        if not wait_text(GUEST, "Jouer par Bluetooth", 60):
            failures.append("l'invité relancé n'affiche pas l'accueil")
        elif rejoin():
            expect(GUEST, "Sac :", "l'invité retrouve la partie", 60, scrolls=False)
            expect(HOST, "Sac :", "l'hôte reprend la partie", 40, scrolls=False)
            after = same_state("après reconnexion", 45)
            if before and after and before != after:
                failures.append(f"reconnexion : les scores ont changé ({before} -> {after})")
            shot(GUEST, "reconnecte")
            shot(HOST, "reconnecte")
            if not stats["words"][HOST] or not stats["words"][GUEST]:
                print("(un joueur n'avait encore posé aucun mot)")
            one_turn("apres_reconnexion", "word")
    elif cut != "none":
        print(f"--- Coupure et reconnexion (Bluetooth éteint sur {cut})")
        cutter = HOST if cut == "host" else GUEST
        before = same_state("avant coupure")
        adb(cutter, "shell", "svc", "bluetooth", "disable")
        for second in (3, 10, 25):
            time.sleep(second if second == 3 else second - (3 if second == 10 else 10))
            state = subprocess.run(["adb", "-s", cutter, "get-state"], capture_output=True, text=True, timeout=30)
            qemu = subprocess.run(["pgrep", "-fc", f"qemu.*-port {cutter[-4:]}"], capture_output=True, text=True).stdout.strip()
            print(f"{second:>3} s après la coupure : {NAME[cutter]} état={state.stdout.strip() or state.stderr.strip()} processus qemu={qemu}", flush=True)
        other = GUEST if cutter == HOST else HOST
        # Hôte coupé : tout le monde perd la liaison. Invité coupé : l'hôte voit seulement l'absent.
        expect(other, "Connexion perdue" if cutter == HOST else "est déconnecté", f"coupure vue par {NAME[other]}", 40, scrolls=False)
        expect(cutter, "Connexion perdue", f"coupure vue par {NAME[cutter]}", 40, scrolls=False)
        bluetooth_on(cutter)
        tap(HOST, "Reconnecter", scrolls=0, required=(cutter == HOST))
        time.sleep(2)
        tap(GUEST, "Reconnecter", scrolls=0)
        time.sleep(8)
        after = same_state("après reconnexion", 45)
        if before and after and before != after:
            failures.append(f"reconnexion : les scores ont changé ({before} -> {after})")
        one_turn("apres_reconnexion", "word")
    else:
        print("--- Coupure sautée (DUO_CUT=none)")

    print("--- Abandon et revanche")
    mover, other = mover_and_other()
    if mover is None:
        return
    if tap(mover, "Plus", scrolls=0):
        tap(mover, "Abandonner", scrolls=0)
        tap(mover, "Abandonner", scrolls=0)
    expect(other, "l'emporte", "résultat affiché chez l'adversaire", 40, scrolls=False)
    expect(mover, "Fin de partie", "résultat affiché chez celui qui abandonne", 40, scrolls=False)
    shot(HOST, "resultat")
    shot(GUEST, "resultat")
    asker = other
    third = mover
    if tap(asker, "Proposer la revanche"):
        if expect(third, "propose la revanche", "revanche proposée", 30):
            tap(third, "propose la revanche", contains=True)
            time.sleep(4)
            expect(HOST, "Sac :", "revanche : l'hôte rejoue", 40, scrolls=False)
            expect(GUEST, "Sac :", "revanche : l'invité rejoue", 40, scrolls=False)
            board.clear()
            fresh = same_state("revanche")
            if fresh and any(s != 0 for _, s in fresh):
                failures.append(f"revanche : scores non nuls {fresh}")
            one_turn("revanche_mot", "word")
            shot(HOST, "revanche")
            shot(GUEST, "revanche")

    print("--- Quitter")
    if tap(HOST, "Plus", scrolls=0):
        tap(HOST, "Quitter la partie", scrolls=0)
        tap(HOST, "Quitter", scrolls=0)
    expect(GUEST, "a quitté la partie", "départ signalé", 30, scrolls=False)
    shot(GUEST, "depart_adversaire")


def main():
    global APK, OUT
    APK, OUT = sys.argv[1], sys.argv[2]
    os.makedirs(OUT, exist_ok=True)
    # Journal système de chaque téléphone enregistré au fil de l'eau : il garde les dernières lignes même si le
    # téléphone virtuel s'arrête brusquement.
    followers = []
    for serial in (HOST, GUEST):
        sink = open(os.path.join(OUT, f"logcat_{NAME[serial]}.txt"), "wb")
        followers.append((subprocess.Popen(["adb", "-s", serial, "logcat", "-b", "all", "-v", "time"], stdout=sink,
                                           stderr=subprocess.STDOUT), sink))
    try:
        if pair():
            for serial in (HOST, GUEST):
                adb(serial, "shell", "input", "keyevent", "KEYCODE_HOME")
            scenario()
    except Exception as error:
        import traceback
        traceback.print_exc()
        failures.append(f"essai interrompu : {error!r}")
    for follower, sink in followers:
        follower.kill()
        sink.close()
    for serial in (HOST, GUEST):
        log = adb(serial, "logcat", "-d", "AndroidRuntime:E", "*:S")
        if "FATAL EXCEPTION" in log and PKG in log:
            failures.append(f"plantage sur {NAME[serial]}")
            print(log[-4000:])
        shot(serial, "fin")
    print(f"\n{shots} captures, {len(failures)} problème(s)")
    for f_ in failures:
        print(" -", f_)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    if sys.argv[1:] == ["--selftest"]:
        selftest()
    else:
        main()
