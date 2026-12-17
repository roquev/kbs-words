#!/usr/bin/env python3
"""Deux émulateurs, reliés par leur Bluetooth virtuel, jouent l'un contre l'autre avec l'application.

Usage : duo_test.py chemin.apk dossier_des_captures
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.kbs.dames"
HOST, GUEST = "emulator-5554", "emulator-5556"
NAME = {HOST: "hote", GUEST: "invite"}
failures = []
shots = 0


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


def swipe(serial, up=True):
    # Au bord gauche, hors du damier : un balayage ne doit pas déplacer une pièce.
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


def tap(serial, label, prefix=False, scrolls=5, required=True):
    for attempt in range(scrolls + 1):
        for text, b in dump(serial):
            if text == label or (prefix and text.startswith(label)):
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


def expect(serial, needle, step, seconds=30):
    if wait_text(serial, needle, seconds):
        print(f"OK : {step} ({NAME[serial]} affiche « {needle} »)")
        return True
    failures.append(f"{step} : « {needle} » absent sur {NAME[serial]}")
    print(f"ÉCHEC : {step} ({NAME[serial]})\n  {texts(serial)}")
    return False


def shot(serial, name):
    global shots
    shots += 1
    data = adb(serial, "exec-out", "screencap", "-p", binary=True)
    with open(os.path.join(OUT, f"{shots:02d}_{name}_{NAME[serial]}.png"), "wb") as f:
        f.write(data)


def squares(serial):
    out = {}
    for text, b in dump(serial):
        m = re.match(r"Case (\d+), (.*)", text)
        if m:
            out[int(m.group(1))] = (m.group(2), center(b))
    return out


def board_of(serial):
    """Le damier entier, sans les marques de sélection ; remonte en haut de l'écran si besoin."""
    found = squares(serial)
    if len(found) != 50:
        top(serial)
        found = squares(serial)
    return {n: d.split(",")[0] for n, (d, _) in found.items()}


def same_board(step, seconds=20):
    end = time.time() + seconds
    while True:
        a, b = board_of(HOST), board_of(GUEST)
        if len(a) == 50 and a == b:
            print(f"OK : {step} — les deux damiers sont identiques")
            return a
        if time.time() > end:
            diff = sorted(n for n in set(a) | set(b) if a.get(n) != b.get(n))
            failures.append(f"{step} : damiers différents (cases {diff[:8]}, {len(a)}/{len(b)} lues)")
            print(f"ÉCHEC : {step}\n  hôte {texts(HOST)[:20]}\n  invité {texts(GUEST)[:20]}")
            return None
        time.sleep(1)


def play_one(serial, colour):
    top(serial)
    found = squares(serial)
    movable = [n for n, (d, _) in found.items() if colour in d and "jouable" in d]
    if not movable:
        print(f"aucune pièce jouable ({colour}) sur {NAME[serial]} : {len(found)} cases")
        return False
    before = {n: d.split(",")[0] for n, (d, _) in found.items()}
    press(serial, found[movable[0]][1])
    for _ in range(8):
        found = squares(serial)
        targets = [n for n, (d, _) in found.items() if "destination" in d]
        if not targets:
            break
        press(serial, found[targets[0]][1])
        if {n: d.split(",")[0] for n, (d, _) in squares(serial).items()} != before:
            return True
    return False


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
        shot(HOST, "association")
        shot(GUEST, "association")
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
                elif step == 1:
                    print(f"  écran {NAME[serial]} : {seen[:12]}")
                    shot(serial, "demande")
            if bonded(HOST) and bonded(GUEST):
                print("OK : les deux émulateurs sont associés")
                return True
            if step in (2, 5):
                adb(HOST, "shell", "cmd", "statusbar", "expand-notifications")
                time.sleep(2)
                print(f"  notifications hôte : {texts(HOST)[:30]}")
                shot(HOST, "notifications")
                tap(HOST, "Pair & connect", scrolls=0, required=False) or tap(
                    HOST, "Pairing request", prefix=True, scrolls=0, required=False)
                adb(HOST, "shell", "cmd", "statusbar", "collapse")
        print(f"essai {attempt + 1} : pas associés ; hôte {texts(HOST)[:20]} ; invité {texts(GUEST)[:20]}")
    failures.append("association Bluetooth des émulateurs impossible")
    return False


def launch(serial):
    adb(serial, "shell", "am", "force-stop", PKG)
    adb(serial, "shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    return wait_text(serial, "JOUER PAR BLUETOOTH", 60, scrolls=False)


def scenario():
    for serial in (HOST, GUEST):
        print(adb(serial, "install", "-r", APK).strip())
        adb(serial, "shell", "pm", "grant", PKG, "android.permission.BLUETOOTH_CONNECT")
        adb(serial, "shell", "svc", "wifi", "disable")
        adb(serial, "shell", "svc", "data", "disable")
        adb(serial, "logcat", "-c")
    name = adb(HOST, "shell", "settings", "get", "secure", "bluetooth_name").strip()
    for serial in (HOST, GUEST):
        if not launch(serial):
            failures.append(f"{NAME[serial]} : accueil absent : {texts(serial)[:20]}")
            return
    shot(HOST, "accueil")

    print("--- Créer et rejoindre")
    tap(HOST, "JOUER PAR BLUETOOTH")
    tap(HOST, "Créer la partie")
    if not expect(HOST, "En attente de votre adversaire", "l'hôte attend"):
        return
    shot(HOST, "attente")
    tap(GUEST, "JOUER PAR BLUETOOTH")
    tap(GUEST, "Rejoindre")
    shot(GUEST, "rejoindre")
    if not tap(GUEST, name):
        return
    if not expect(GUEST, "Case 1,", "l'invité voit le damier", 45):
        shot(GUEST, "echec_connexion")
        shot(HOST, "echec_connexion")
        return
    expect(HOST, "Case 1,", "l'hôte voit le damier", 20)
    time.sleep(2)
    same_board("départ")
    shot(HOST, "depart")
    shot(GUEST, "depart")

    print("--- Coups à tour de rôle")
    for i in range(6):
        mover, colour = (HOST, "pion or") if i % 2 == 0 else (GUEST, "pion noir")
        other = GUEST if mover == HOST else HOST
        top(other)
        if any("jouable" in d for d, _ in squares(other).values()):
            failures.append(f"coup {i + 1} : {NAME[other]} peut jouer alors que ce n'est pas son tour")
        if not play_one(mover, colour):
            failures.append(f"coup {i + 1} impossible sur {NAME[mover]}")
            return
        if same_board(f"coup {i + 1}") is None:
            return
    shot(HOST, "apres6")
    shot(GUEST, "apres6")

    print("--- Nulle refusée")
    top(HOST)
    tap(HOST, "Nulle")
    tap(HOST, "Oui", scrolls=0)
    if expect(GUEST, "propose la nulle", "proposition reçue"):
        shot(GUEST, "nulle")
        tap(GUEST, "Refuser", scrolls=0)
        expect(HOST, "refuse la nulle", "refus transmis")

    print("--- Coupure et reconnexion")
    before = same_board("avant coupure")
    adb(GUEST, "shell", "svc", "bluetooth", "disable")
    top(HOST)
    top(GUEST)
    expect(HOST, "Connexion perdue", "coupure vue par l'hôte", 40)
    expect(GUEST, "Connexion perdue", "coupure vue par l'invité", 40)
    shot(HOST, "coupure")
    bluetooth_on(GUEST)
    top(HOST)
    tap(HOST, "Reconnecter", scrolls=2)
    time.sleep(2)
    top(GUEST)
    tap(GUEST, "Reconnecter", scrolls=2)
    time.sleep(6)
    after = same_board("après reconnexion", 40)
    if before and after and before != after:
        failures.append("reconnexion : la position a changé")
    shot(GUEST, "reconnecte")
    if play_one(HOST, "pion or"):
        same_board("coup après reconnexion")
    else:
        failures.append("après reconnexion : l'hôte ne peut pas jouer")

    print("--- Abandon et revanche")
    top(GUEST)
    tap(GUEST, "Abandon")
    tap(GUEST, "Abandonner", scrolls=0)
    expect(HOST, "abandon", "abandon reçu")
    expect(GUEST, "abandon", "abandon affiché")
    shot(HOST, "resultat")
    tap(HOST, "Revanche")
    if expect(GUEST, "propose une revanche", "revanche proposée"):
        shot(GUEST, "revanche_proposee")
        tap(GUEST, "Accepter la revanche")
        time.sleep(3)
        top(HOST)
        top(GUEST)
        start = same_board("revanche")
        if start and sum("pion" in d for d in start.values()) != 40:
            failures.append("revanche : la partie n'est pas repartie du début")
        if play_one(GUEST, "pion or"):
            print("OK : revanche, les couleurs sont échangées")
            same_board("premier coup de la revanche")
        else:
            failures.append("revanche : l'invité (Or) ne peut pas commencer")
        shot(HOST, "revanche")
        shot(GUEST, "revanche")

    print("--- Quitter")
    top(HOST)
    tap(HOST, "‹", scrolls=0)
    tap(HOST, "Quitter", scrolls=0)
    expect(GUEST, "a quitté la partie", "départ signalé")
    shot(GUEST, "depart_adversaire")


def main():
    os.makedirs(OUT, exist_ok=True)
    try:
        if pair():
            for serial in (HOST, GUEST):
                adb(serial, "shell", "input", "keyevent", "KEYCODE_HOME")
            scenario()
    except Exception as error:
        failures.append(f"essai interrompu : {error!r}")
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


main()
