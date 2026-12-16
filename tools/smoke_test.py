#!/usr/bin/env python3
"""Parcourt l'application sur un émulateur, réseau coupé, et signale tout arrêt ou élément absent.

Usage : smoke_test.py chemin.apk dossier_des_captures
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.kbs.words"
failures = []
shots = 0


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, text=True, errors="replace").stdout


def dump():
    adb("shell", "rm", "-f", "/sdcard/ui.xml")
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml"))
            break
        except ET.ParseError:
            time.sleep(1)
    else:
        return []
    nodes = []
    for n in root.iter("node"):
        bounds = [int(v) for v in re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))]
        nodes.append((n.get("text") or n.get("content-desc") or "", n.get("class") or "", bounds))
    return nodes


size = re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
WIDTH, HEIGHT = (int(v) for v in size[-1]) if size else (1080, 2340)


def swipe_up():
    x = str(WIDTH // 2)
    adb("shell", "input", "swipe", x, str(HEIGHT * 7 // 10), x, str(HEIGHT * 3 // 10), "400")
    time.sleep(1)


def layout():
    """Position de chaque texte, pour comprendre un élément introuvable ou hors écran."""
    return " | ".join(f"{t[:24]}@{b[0]},{b[1]}-{b[2]},{b[3]}" for t, _, b in dump() if t)[:2500]


def find(label, prefix=False, scrolls=5):
    for attempt in range(scrolls + 1):
        for text, _, b in dump():
            hit = text.startswith(label) if prefix else text == label
            if hit and b[2] > b[0] and b[3] > b[1]:
                return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
        if attempt < scrolls:
            swipe_up()
    return None


def tap(label, prefix=False, scrolls=5, required=True):
    point = find(label, prefix, scrolls)
    if point is None:
        if required:
            failures.append(f"élément absent : {label}")
            print(f"ABSENT : {label}")
            print(f"  positions : {layout()}")
        return False
    adb("shell", "input", "tap", str(point[0]), str(point[1]))
    time.sleep(1.5)
    return True


def visible():
    return [text for text, _, _ in dump() if text]


def density():
    values = re.findall(r"density: (\d+)", adb("shell", "wm", "density"))
    return int(values[-1]) / 160 if values else 2.75


def game_button(label, column, opens):
    """Touche un bouton de la seconde rangée de l'écran de jeu et vérifie ce qu'il ouvre.

    Sur certaines versions d'Android, uiautomator ne donne aucune position pour les éléments situés
    tout en bas de l'écran. Le bouton est alors touché d'après la première rangée, et seule
    l'ouverture de la boîte de dialogue attendue prouve qu'il est bien là.
    """
    point = find(label, scrolls=0)
    how = "par son libellé"
    if point is None:
        anchor = find("Reprendre", scrolls=0)
        if anchor is None:
            failures.append(f"bouton {label} : écran de jeu introuvable")
            return False
        d = density()
        margin, gap = 6 * d, 6 * d
        unit = (WIDTH - 2 * margin - 3 * gap) / 3.8
        x = margin + column * (unit + gap) + unit * (0.4 if column == 3 else 0.5)
        point, how = (int(x), int(anchor[1] + 54 * d)), "par sa position"
    adb("shell", "input", "tap", str(point[0]), str(point[1]))
    time.sleep(2)
    opened = any(opens in t for t in visible())
    print(f"BOUTON {label} touché {how} en {point} : {'ouvre' if opened else 'N OUVRE PAS'} « {opens} »")
    if not opened:
        failures.append(f"bouton {label} : « {opens} » ne s'ouvre pas")
    return opened


def report(name, wait=2.0, expect=()):
    """Capture l'écran, écrit ses textes dans le journal et vérifie que l'application tourne."""
    global shots
    time.sleep(wait)
    shots += 1
    with open(os.path.join(OUT, f"{shots:02d}_{name}.png"), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    texts = visible()
    print(f"ÉCRAN {name} : " + " | ".join(texts)[:1800])
    if not adb("shell", "pidof", PKG).strip():
        failures.append(f"arrêt de l'application : {name}")
        print(f"ARRÊT : {name}")
    for wanted in expect:
        if not any(wanted.lower() in t.lower() for t in texts):
            failures.append(f"{name} : « {wanted} » introuvable")
            print(f"MANQUE {name} : {wanted}")
    return texts


def restart():
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(5)


def wait_for(prefix, seconds):
    end = time.time() + seconds
    while time.time() < end:
        if any(t.startswith(prefix) for t in visible()):
            return True
        time.sleep(2)
    return False


def game():
    restart()
    report("accueil", expect=["L'EMPIRE DES MOTS", "JOUER MAINTENANT"])
    if not tap("JOUER MAINTENANT"):
        return
    if not wait_for("Sac", 60):
        failures.append("la partie ne s'ouvre pas")
    report("partie", wait=8, expect=["Sac"])
    if game_button("Génie", 2, "Solution complète"):
        tap("Solution complète", scrolls=0)
        report("genie", wait=8, expect=["Génie KBS"])
        tap("Compris", scrolls=0)
    if game_button("Passer", 1, "Passer votre tour"):
        tap("Passer", scrolls=0)
        report("apres_passe", wait=12)
    if game_button("Plus", 3, "Lettres restantes"):
        report("menu_partie", expect=["Lettres restantes"])
        tap("Fermer", scrolls=0)
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    report("paysage", wait=5, expect=["Sac"])
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    time.sleep(3)
    restart()
    report("accueil_reprise", expect=["Reprendre la partie"])
    if tap("Reprendre la partie", scrolls=0):
        report("partie_reprise", wait=6, expect=["Sac"])


def dictionary():
    restart()
    if not tap("Dictionnaire"):
        return
    if not tap("Mot", scrolls=0):
        return
    adb("shell", "input", "text", "chat")
    time.sleep(1)
    tap("Rechercher", scrolls=0)
    wait_for("✓ Mot accepté", 90)
    report("dictionnaire", expect=["CHAT", "✓ Mot accepté"])
    memory = adb("shell", "dumpsys", "meminfo", PKG)
    total = re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", memory)
    print(f"MÉMOIRE après dictionnaire : {total.group(1) if total else '?'} Ko")


def menus():
    screens = [
        ("Solo IA", ["Niveau de l'IA", "Commencer"]),
        ("Duel même appareil", ["Joueur 1"]),
        ("Multijoueur local", ["Nombre de joueurs"]),
        ("Entraînement", ["Anagrammes"]),
        ("Génie KBS", ["Trois forces d'indice"]),
        ("Mémoire des mots", ["mémorisé"]),
        ("Règles", ["But"]),
        ("Profil et statistiques", ["Parties"]),
        ("Panthéon KBS", ["trophée"]),
        ("Historique", []),
        ("À propos", ["KBS WORDS", "K.B.SYLVESTRE"]),
    ]
    for label, expected in screens:
        restart()
        if tap(label):
            report(label.replace(" ", "_"), expect=expected)


def duel():
    restart()
    if tap("Duel même appareil") and tap("Commencer"):
        wait_for("Passez", 60)
        report("relais", expect=["Passez l'appareil à"])
        if tap("Montrer mes lettres", scrolls=0):
            report("duel", expect=["Sac"])


def training():
    restart()
    if tap("Entraînement") and tap("Anagrammes", scrolls=0):
        report("anagrammes", wait=8, expect=["Proposer"])


def challenges():
    restart()
    if tap("Défis quotidiens"):
        wait_for("Mot long", 120)
        report("defis", expect=["Mot long"])
        if tap("Relever le défi"):
            report("puzzle", wait=4, expect=["Vérifier"])


def tournament():
    restart()
    if not (tap("Championnat") and tap("Nouveau championnat")):
        return
    for _ in range(2):
        tap("Ajouter l'IA", prefix=True)
    if not tap("Tirer au sort et commencer"):
        return
    report("championnat", expect=["Prochain match"])
    if tap("Simuler le match"):
        wait_for("♛ Champion", 120)
        report("champion", expect=["Champion"])


def settings():
    restart()
    if not tap("Paramètres"):
        return
    report("parametres", expect=["Or royal"])
    # Le thème ivoire est le plus différent : la capture permet de vérifier le contraste.
    for _ in range(4):
        x, y = str(WIDTH * 4 // 5), find("Or royal", scrolls=0)
        if y is None:
            break
        adb("shell", "input", "swipe", x, str(y[1]), str(WIDTH // 8), str(y[1]), "300")
        time.sleep(0.5)
    if tap("Mode ivoire", scrolls=0, required=False):
        report("theme_ivoire")
        restart()
        report("accueil_ivoire")


def main():
    os.makedirs(OUT, exist_ok=True)
    install = adb("install", "-r", APK)
    if "Success" not in install:
        print("Installation impossible :", install)
        return 1
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    print("Mode avion :", adb("shell", "settings", "get", "global", "airplane_mode_on").strip())
    print(f"Écran : {WIDTH}x{HEIGHT}", adb("shell", "wm", "density").strip())
    adb("logcat", "-c")
    for step in (game, dictionary, menus, duel, training, challenges, tournament, settings):
        print(f"--- {step.__name__}")
        try:
            step()
        except Exception as error:  # le parcours continue pour tout signaler d'un coup
            failures.append(f"{step.__name__} : {error}")
    log = adb("logcat", "-d")
    with open(os.path.join(OUT, "logcat.txt"), "w", encoding="utf-8") as f:
        f.write(log)
    lines = log.splitlines()
    crashes = [i for i, line in enumerate(lines) if "FATAL EXCEPTION" in line or f"ANR in {PKG}" in line]
    for i in crashes[:3]:
        print("\n".join(lines[i:i + 40]))
    if crashes:
        failures.append(f"{len(crashes)} arrêt(s) ou blocage(s) dans le journal système")
    print(f"BILAN : {shots} captures, {len(failures)} problème(s)")
    for failure in failures:
        print(" -", failure)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
