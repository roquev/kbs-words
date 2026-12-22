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
PKG = "com.kbs.dames"
failures = []
shots = 0


def adb(*args, binary=False):
    """Exécute une commande adb ; une commande bloquée est signalée au lieu de figer tout le parcours."""
    try:
        done = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    except subprocess.TimeoutExpired:
        failures.append(f"commande bloquée : adb {' '.join(args)}")
        print(f"DÉLAI DÉPASSÉ : adb {' '.join(args)}")
        return b"" if binary else ""
    return done.stdout if binary else done.stdout.decode("utf-8", errors="replace")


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


def swipe_down():
    # Dans la marge : sur un émulateur chargé, un balayage mal transmis ne doit rien toucher.
    x = "20"
    adb("shell", "input", "swipe", x, str(HEIGHT * 3 // 10), x, str(HEIGHT * 8 // 10), "300")
    time.sleep(0.6)


def top():
    for _ in range(4):
        swipe_down()


def shot(name):
    global shots
    shots += 1
    data = adb("exec-out", "screencap", "-p", binary=True)
    with open(os.path.join(OUT, f"{shots:02d}_{name}.png"), "wb") as f:
        f.write(data)


def alive(step):
    pid = adb("shell", "pidof", PKG).strip()
    if not pid:
        failures.append(f"application arrêtée après : {step}")
        print(f"ARRÊTÉE : {step}")
    return bool(pid)


def expect(text, step, scrolls=4):
    """Vérifie qu'un texte (sans tenir compte de la casse) est affiché."""
    for attempt in range(scrolls + 1):
        if any(text.lower() in t.lower() for t in visible()):
            print(f"OK : {step} — « {text} »")
            return True
        if attempt < scrolls:
            swipe_up()
    failures.append(f"{step} : « {text} » introuvable")
    print(f"ÉCHEC : {step} — « {text} » introuvable\n  {layout()}")
    return False


def expect_at_top(text, step, tries=3):
    """Comme expect, mais remonte la page entre deux essais (un balayage peut être mal transmis)."""
    for attempt in range(tries):
        if any(text.lower() in t.lower() for t in visible()):
            print(f"OK : {step} — « {text} »")
            return True
        top()
        time.sleep(1)
    failures.append(f"{step} : « {text} » introuvable")
    print(f"ÉCHEC : {step} — « {text} » introuvable\n  {layout()}")
    return False


def watch_for(text, seconds):
    """Vrai si le texte apparaît à un moment quelconque pendant [seconds] secondes (message éphémère)."""
    end = time.time() + seconds
    while time.time() < end:
        if any(text.lower() in t.lower() for t in visible()):
            return True
        time.sleep(0.5)
    return False


def ended_on_time():
    """Libellé d'une partie finie au temps (« Victoire … — temps écoulé »), ou None."""
    for t in visible():
        if t.startswith("Victoire") and "temps écoulé" in t:
            return t
    return None


def moves_count():
    """Nombre de coups annoncé par le bouton « Coups joués (n) », ou None s'il est introuvable."""
    for attempt in range(4):
        for t in visible():
            m = re.fullmatch(r"Coups joués \((\d+)\)", t)
            if m:
                return int(m.group(1))
        swipe_up()
    return None


def squares():
    """Cases du damier visibles : numéro -> (description, centre)."""
    out = {}
    for text, _, b in dump():
        m = re.match(r"Case (\d+), (.*)", text)
        if m and b[2] > b[0]:
            out[int(m.group(1))] = (m.group(2), ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
    return out


def press(point):
    adb("shell", "input", "tap", str(point[0]), str(point[1]))
    time.sleep(1)


def pieces(board, colour):
    return sorted(n for n, (d, _) in board.items() if colour in d)


def play_one(colour, drag=False):
    """Joue un coup légal du camp indiqué en suivant les cases signalées à l'écran. Renvoie vrai si joué."""
    board = squares()
    movable = [n for n, (d, _) in board.items() if colour in d and "jouable" in d]
    if not movable:
        print(f"aucune pièce jouable ({colour}) ; cases vues : {len(board)}")
        return False
    start = movable[0]
    before = {n: d.split(",")[0] for n, (d, _) in board.items()}
    press(board[start][1])
    for _ in range(8):
        board = squares()
        targets = [n for n, (d, _) in board.items() if "destination" in d]
        if not targets:
            break
        if drag:
            origin = squares()[start][1]
            end = board[targets[0]][1]
            adb("shell", "input", "swipe", str(origin[0]), str(origin[1]), str(end[0]), str(end[1]), "700")
            time.sleep(1.2)
        else:
            press(board[targets[0]][1])
        after = {n: d.split(",")[0] for n, (d, _) in squares().items()}
        if after != before:
            return True
    return False


def looks():
    """Choisit des décors et des pions différents, et vérifie que le choix est retenu."""
    print("--- Plateaux et pions")
    top()
    if not tap("Plateaux & pions", scrolls=3):
        return
    time.sleep(2)
    expect("Obsidienne & Or", "décor par défaut", 0)
    shot("plateaux")
    for board, pieces in (("Marbre royal", "Joyau"), ("Héritage", "Laurier"), ("Lapis-lazuli", "Grand classique")):
        top()
        if not (tap(pieces, scrolls=8) and tap(board, scrolls=8)):
            continue
        top()
        time.sleep(1.5)
        expect_at_top(f"{board} · {pieces}", "choix retenu")
        shot("plateau_" + board.split()[0].lower())
    top()
    if tap("Ivoire & Rubis", scrolls=8):
        top()
        time.sleep(1.5)
        expect_at_top("· Ivoire & Rubis", "coloris des pions retenu")
        shot("coloris_ivoire_rubis")
    launch()
    top()
    expect("Lapis-lazuli · Grand classique", "choix conservé après redémarrage", 4)
    top()
    if tap("JOUER MAINTENANT"):
        time.sleep(2)
        shot("partie_lapis")
        if tap("Décor", scrolls=0):
            tap("Sceau KBS", scrolls=8)
            top()
            tap("Ébène & érable", scrolls=8)
            tap("‹", scrolls=8, required=False) or adb("shell", "input", "keyevent", "KEYCODE_BACK")
            time.sleep(2)
            top()
            if len(squares()) == 50:
                print("OK : retour à la partie après le changement de décor")
            else:
                failures.append("décor : la partie n'est pas revenue après le changement")
            shot("partie_ebene")
    launch()


def scenario():
    looks()
    top()
    # Partie rapide contre l'IA.
    if not tap("JOUER MAINTENANT"):
        return
    time.sleep(2)
    board = squares()
    print(f"cases jouables décrites : {len(board)}")
    if len(board) != 50:
        failures.append(f"damier : {len(board)} cases au lieu de 50")
    if len(pieces(board, "pion or")) != 20 or len(pieces(board, "pion noir")) != 20:
        failures.append("damier : la position de départ n'a pas 20 pions par camp")
    shot("partie_depart")
    played = 0
    for i in range(5):
        black = pieces(squares(), "pion noir")
        if play_one("pion or", drag=(i == 1)):
            played += 1
            print(f"coup {i + 1} joué" + (" par glisser-déposer" if i == 1 else ""))
        else:
            failures.append(f"coup {i + 1} impossible à jouer" + (" (glisser-déposer)" if i == 1 else ""))
        time.sleep(3)
        if pieces(squares(), "pion noir") == black:
            failures.append(f"après le coup {i + 1}, l'IA n'a pas joué")
    print(f"{played} coups joués contre l'IA")
    shot("partie_en_cours")
    position = {n: d.split(",")[0] for n, (d, _) in squares().items()}
    if tap("Pourquoi ?", required=False, scrolls=2):
        shot("pourquoi")
    top()
    if tap("Conseil", scrolls=3):
        time.sleep(5)
        expect("Conseil :", "conseil du Grand Maître")
    top()
    if tap("Pause", scrolls=3):
        expect("Partie en pause", "pause", 0)
        tap("Reprendre")
    # Rotation puis retour.
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(3)
    shot("paysage")
    alive("rotation")
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    time.sleep(3)
    # Fermeture complète : la partie doit être retrouvée.
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    adb("shell", "am", "force-stop", PKG)
    launch()
    if tap("Reprendre la partie"):
        time.sleep(2)
        top()
        now = {n: d.split(",")[0] for n, (d, _) in squares().items()}
        if now != position:
            failures.append("reprise : la position n'est pas celle qui a été sauvegardée")
        else:
            print("OK : partie reprise à l'identique après arrêt de l'application")
    top()
    if tap("Abandon", scrolls=3):
        tap("Abandonner", scrolls=0)
        expect("abandon", "fin de partie", 3)
        shot("resultat")
        if tap("Analyser la partie", scrolls=3):
            time.sleep(2)
            if tap("Analyser la partie", scrolls=4):
                time.sleep(20)
                expect("Courbe de la partie", "analyse", 5)
                shot("analyse")
    launch()

    print("--- Duel")
    top()
    if tap("Duel"):
        if tap("Commencer"):
            time.sleep(1.5)
            if play_one("pion or") and play_one("pion noir"):
                print("OK : duel, un coup de chaque camp")
            else:
                failures.append("duel : impossible de jouer les deux camps")
            shot("duel")
    launch()

    print("--- Académie")
    top()
    if tap("Académie") and tap("La prise", scrolls=3):
        time.sleep(1.5)
        for _ in range(3):
            if squares():
                break
            swipe_up()
        board = squares()
        if 28 in board and 19 in board:
            press(board[28][1])
            press(squares()[19][1])
            expect("Réussi.", "leçon : la prise")
            shot("lecon")
        else:
            failures.append("leçon : damier introuvable")
    launch()

    print("--- Défis")
    top()
    if tap("Défis tactiques"):
        shot("defis")
        if tap("1", scrolls=3):
            solve_challenge()
    launch()

    print("--- Tournoi")
    top()
    if tap("Arène KBS") and tap("Créer un tournoi"):
        for label in ("IA 1", "IA 2"):
            tap(label, scrolls=4)
        if tap("Lancer le tournoi", scrolls=4):
            time.sleep(2)
            if tap("Simuler la rencontre", scrolls=3):
                for _ in range(40):
                    time.sleep(3)
                    if any("champion" in t.lower() or "nulle(s)" in t.lower() for t in visible()):
                        break
                    if tap("Simuler la rencontre", required=False, scrolls=0):
                        continue
                top()
                expect("Champion", "tournoi entre deux IA")
                shot("tournoi")
    launch()

    for tile, expected in (
        ("Bibliothèque", "Parties terminées"), ("Analyseur KBS", "Erreur décisive"),
        ("Panthéon", "Première partie"), ("Profil", "Statistiques"), ("Paramètres", "Contraste renforcé"),
        ("Règles", "brésiliennes"), ("À propos", "K.B.SYLVESTRE"),
    ):
        print(f"--- {tile}")
        top()
        if tap(tile, scrolls=6):
            expect(expected, tile)
            shot(tile.split()[0].lower())
        launch()

    undo_test()
    spectate()
    bluetooth()

    # En dernier : la pendule choisie reste enregistrée comme réglage.
    clock()


def shows(text):
    return any(text in t for t in visible())


def bluetooth():
    """L'écran Bluetooth s'ouvre et ne plante pas, avec ou sans radio sur l'émulateur."""
    print("--- Bluetooth")
    launch()
    top()
    if not tap("JOUER PAR BLUETOOTH", scrolls=3):
        return
    time.sleep(2)
    if shows("Autoriser le Bluetooth"):
        shot("bluetooth_autorisation")
        adb("shell", "pm", "grant", PKG, "android.permission.BLUETOOTH_CONNECT")
        time.sleep(3)
    if shows("Activer le Bluetooth"):
        shot("bluetooth_eteint")
        adb("shell", "cmd", "bluetooth_manager", "enable")
        adb("shell", "svc", "bluetooth", "enable")
        time.sleep(8)
    shot("bluetooth")
    if shows("n'a pas le Bluetooth"):
        print("OK : émulateur sans Bluetooth, l'écran le dit")
    elif tap("Créer la partie", required=False, scrolls=4):
        time.sleep(2)
        if expect("En attente de votre adversaire", "Bluetooth : attente", 1):
            shot("bluetooth_attente")
        tap("Annuler", scrolls=3)
        top()
        if tap("Rejoindre", scrolls=3):
            expect("Téléphones associés", "Bluetooth : rejoindre", 3)
            shot("bluetooth_rejoindre")
    elif shows("Activer le Bluetooth"):
        print("Bluetooth impossible à activer sur cet émulateur : attente non essayée")
    else:
        failures.append("Bluetooth : écran inattendu")
        print(f"ÉCRAN : {layout()}")
    alive("écran Bluetooth")
    launch()


def running_clocks():
    """Pendules affichées, de haut en bas, en secondes."""
    found = []
    for text, _, b in dump():
        if re.fullmatch(r"\d+:\d\d", text) and b[2] > b[0] and b[1] > HEIGHT // 30:
            minutes, seconds = text.split(":")
            found.append((b[1], int(minutes) * 60 + int(seconds)))
    return [value for _, value in sorted(found)]


def clock():
    """Temps par coup : la pendule tourne, repart après un coup, fait perdre, et l'IA la respecte."""
    print("--- Pendule")
    launch()
    top()
    if tap("Duel") and tap("30 s", scrolls=8):
        shot("pendule_choix")
        if tap("Commencer", scrolls=8):
            time.sleep(5)
            before = running_clocks()
            if before and min(before) <= 27:
                print(f"OK : la pendule tourne {before}")
            else:
                failures.append(f"pendule : elle ne tourne pas {before}")
            if not play_one("pion or"):
                failures.append("pendule : impossible de jouer")
            after = running_clocks()
            # En bas, les Or viennent de jouer : leur temps doit être revenu au maximum.
            if after and after[-1] == 30:
                print(f"OK : la pendule repart après le coup {after}")
            else:
                failures.append(f"pendule : pas de remise à 30 s après le coup {after}")
            shot("pendule_partie")
    # Temps par coup écoulé : la main passe à l'adversaire, la partie continue.
    launch()
    top()
    if tap("Duel") and tap("10 s", scrolls=8) and tap("Commencer", scrolls=8):
        if watch_for("passe son tour", 16):
            print("OK : temps par coup écoulé, la main passe à l'adversaire")
        else:
            failures.append("pendule : aucune main passée après 10 s")
        late = ended_on_time()
        if late:
            failures.append(f"pendule : la partie s'est arrêtée au temps ({late})")
        else:
            print("OK : la partie continue après le temps écoulé")
        shot("pendule_temps")
    # Très courte pendule : 2 s par coup.
    launch()
    top()
    if tap("Duel") and tap("2 s", scrolls=8) and tap("Commencer", scrolls=8):
        if watch_for("passe son tour", 8):
            print("OK : pendule de 2 s, la main passe")
        else:
            failures.append("pendule : aucune main passée avec 2 s par coup")
        if ended_on_time():
            failures.append("pendule 2 s : la partie s'est arrêtée au temps")
    # Niveau 10 avec 10 s par coup : l'IA (Or) joue à temps ; l'humain, lui, laisse passer son temps.
    launch()
    top()
    if tap("Contre l'IA") and tap("10", scrolls=8) and tap("Noir", scrolls=8) and tap("10 s", scrolls=8):
        if tap("Commencer", scrolls=8):
            if watch_for("passe son tour", 40):
                print("OK : IA niveau 10 dans les temps, l'humain passe son tour")
            else:
                failures.append("pendule IA : aucune main passée")
            late = ended_on_time()
            if late:
                failures.append(f"pendule IA : fin de partie au temps ({late})")
            shot("pendule_ia")
    launch()


def undo_test():
    """Retour en arrière contre l'IA : on annule son coup et la réponse, puis on joue autrement."""
    print("--- Retour en arrière")
    launch()
    top()
    if not tap("JOUER MAINTENANT"):
        return
    time.sleep(2)
    for i in range(3):
        if not play_one("pion or"):
            failures.append(f"retour : coup {i + 1} impossible")
        time.sleep(3)
    top()
    before = moves_count()
    top()
    if tap("◀ Arrière", prefix=True, scrolls=4):
        # Le premier retour en arrière demande confirmation (la partie sort des statistiques).
        tap("Revenir", scrolls=0, required=False)
        time.sleep(2)
        top()
        expect("Retour en arrière", "message du retour en arrière", 3)
        after = moves_count()
        if before is not None and after is not None and after == before - 2:
            print(f"OK : retour en arrière contre l'IA ({before} -> {after} coups)")
        else:
            failures.append(f"retour en arrière : {before} -> {after} coups au lieu de {before} - 2")
        shot("retour_arriere")
        top()
        if play_one("pion or"):
            time.sleep(3)
            again = moves_count()
            if again == (after or 0) + 2:
                print("OK : on rejoue autrement, l'IA répond")
            else:
                failures.append(f"retour en arrière : après un nouveau coup, {again} coups (attendu {(after or 0) + 2})")
        else:
            failures.append("retour en arrière : impossible de rejouer")
        # Retour jusqu'au premier coup : deux retours de plus.
        for _ in range(5):
            top()
            if not tap("◀ Arrière", prefix=True, scrolls=4, required=False):
                break
            time.sleep(1.5)
        top()
        last = moves_count()
        if last == 0:
            print("OK : retour possible jusqu'au premier coup")
        else:
            failures.append(f"retour en arrière : {last} coups restent après tous les retours")
    launch()


def spectate():
    """Deux Grands Maîtres jouent seuls ; pause, explication d'un coup, retour d'un coup."""
    print("--- Deux Grands Maîtres")
    launch()
    top()
    if not tap("REGARDER DEUX GRANDS MAÎTRES JOUER", scrolls=3):
        return
    if not tap("Commencer", scrolls=8):
        return
    # Allure « Normale » (par défaut) : la partie dure assez longtemps pour essayer la pause.
    time.sleep(16)
    count = moves_count()
    if count is not None and count >= 4:
        print(f"OK : les deux Grands Maîtres ont joué {count} coups seuls")
    else:
        failures.append(f"Grands Maîtres : seulement {count} coups après 16 s")
    shot("grands_maitres")
    top()
    if tap("Pause", scrolls=4):
        time.sleep(2)
        a = moves_count()
        time.sleep(6)
        b = moves_count()
        if a is not None and a == b:
            print("OK : la pause arrête les Grands Maîtres")
        else:
            failures.append(f"Grands Maîtres : {a} puis {b} coups pendant la pause")
        top()
        if tap("Pourquoi ?", scrolls=4):
            # Un coup forcé (un seul coup légal) n'a pas de calcul à montrer : l'explication le dit alors
            # (« C'était le seul coup autorisé »). Les deux textes sont des réponses correctes de l'application.
            time.sleep(1)
            seen = [t.lower() for t in visible()]
            if any("calcul : profondeur" in t for t in seen):
                print("OK : explication avec le calcul — « Calcul : profondeur »")
            elif any("seul coup autorisé" in t for t in seen):
                print("OK : explication d'un coup forcé — « seul coup autorisé » (pas de calcul pour un coup unique)")
            else:
                failures.append("explication des Grands Maîtres : ni « Calcul : profondeur » ni « seul coup autorisé »")
                print(f"ÉCHEC : explication des Grands Maîtres\n  {layout()}")
            shot("grands_maitres_pourquoi")
        top()
        if tap("Arrière", scrolls=4):
            time.sleep(1.5)
            c = moves_count()
            if a is not None and c == a - 1:
                print("OK : retour d'un coup pendant la pause")
            else:
                failures.append(f"Grands Maîtres : {a} -> {c} coups après « Arrière »")
        top()
        tap("Reprendre", scrolls=4, required=False)
    launch()


def solve_challenge():
    """Résout un défi en suivant les indices donnés par l'application elle-même."""
    time.sleep(1.5)
    for step in range(10):
        if any("Défi réussi" in t for t in visible()):
            print(f"OK : défi résolu en {step} coup(s)")
            shot("defi_reussi")
            return
        hint = None
        for _ in range(2):
            if not tap("Indice", scrolls=3):
                return
            for t in visible():
                m = re.match(r"Indice : ([0-9x-]+)\.", t)
                if m:
                    hint = m.group(1)
            if hint:
                break
        if not hint:
            failures.append("défi : indice introuvable")
            return
        print(f"indice : {hint}")
        top()
        numbers = [int(v) for v in re.split(r"[x-]", hint)]
        # La pièce est déjà sélectionnée par le premier indice : on touche les étapes.
        for target in numbers[1:]:
            board = squares()
            if not board:
                swipe_up()
                board = squares()
            selected = any("choisie" in d for d, _ in board.values())
            if not selected:
                press(board[numbers[0]][1])
                board = squares()
            press(board[target][1])
            if any("Bien joué" in t or "Défi réussi" in t for t in visible()):
                break
        time.sleep(2.5)
        swipe_up()
    expect("Défi réussi", "défi")


def launch():
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    for _ in range(20):
        time.sleep(1.5)
        if any("JOUER MAINTENANT" in t for t in visible()):
            return True
    failures.append("lancement : l'accueil ne s'affiche pas")
    print(f"ACCUEIL ABSENT : {layout()}")
    return False


def main():
    os.makedirs(OUT, exist_ok=True)
    print(adb("install", "-r", APK))
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "settings", "put", "global", "airplane_mode_on", "1")
    adb("shell", "svc", "wifi", "disable")
    adb("shell", "svc", "data", "disable")
    print("mode avion :", adb("shell", "settings", "get", "global", "airplane_mode_on").strip())
    adb("logcat", "-c")
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(1.2)
    shot("lancement")
    if launch():
        shot("accueil")
        expect("KBS DAMES", "accueil", 0)
        try:
            scenario()
        except Exception as error:  # le journal doit sortir même si le parcours s'interrompt
            failures.append(f"parcours interrompu : {error!r}")
            print(f"INTERRUPTION : {error!r}\n  {layout()}")
    log = adb("logcat", "-d", "-b", "crash")
    main_log = adb("logcat", "-d", "AndroidRuntime:E", "*:S")
    # Seuls les plantages de l'application comptent, pas ceux des outils d'adb.
    if f"Process: {PKG}" in main_log or PKG in log:
        failures.append("plantage relevé dans le journal")
        print(log[-4000:])
        print(main_log[-4000:])
    shot("fin")
    print(f"\n{shots} captures, {len(failures)} problème(s)")
    for f_ in failures:
        print(" -", f_)
    sys.exit(1 if failures else 0)


main()
