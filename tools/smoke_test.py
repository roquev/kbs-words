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


def adb(*args, binary=False):
    """Exécute une commande adb ; une commande bloquée est signalée au lieu de figer tout le parcours."""
    try:
        done = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    except subprocess.TimeoutExpired:
        failures.append(f"commande bloquée : adb {' '.join(args)}")
        print(f"DÉLAI DÉPASSÉ : adb {' '.join(args)}")
        return b"" if binary else ""
    return done.stdout if binary else done.stdout.decode("utf-8", errors="replace")


def dump(retries=3):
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
    # Sur un émulateur lent, un service du système (lanceur, interface) peut afficher « ne répond pas »
    # par-dessus tout : on le fait patienter. Un blocage de l'application, lui, reste signalé.
    title = next((t for t, _, _ in nodes if re.search(r"isn.t responding", t)), None)
    wait = next((b for t, _, b in nodes if t == "Wait"), None)
    if title and wait and "KBS" not in title and retries > 0:
        print(f"DIALOGUE SYSTÈME écarté : {title}")
        adb("shell", "input", "tap", str((wait[0] + wait[2]) // 2), str((wait[1] + wait[3]) // 2))
        time.sleep(5)
        return dump(retries - 1)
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


def rack_count():
    return sum(1 for t, _, b in dump() if t.startswith("Lettre ") and b[2] > b[0])


def place_word(word, column, row, vertical):
    """Pose les lettres d'un mot : la première en la glissant, les suivantes en les touchant."""
    board = next((b for t, _, b in dump() if t == "Plateau de jeu 15 par 15"), None)
    if board is None:
        failures.append("pose : plateau introuvable")
        return
    cell = (board[2] - board[0]) / 15
    lift = 56 * density()  # la tuile glissée est tenue au-dessus du doigt
    dragged = False
    for i, letter in enumerate(word):
        x = int(board[0] + (column + (0 if vertical else i) + 0.5) * cell)
        y = int(board[1] + (row + (i if vertical else 0) + 0.5) * cell)
        tile = find(f"Lettre {letter},", prefix=True, scrolls=0) or find("Lettre joker", scrolls=0)
        if tile is None:
            continue  # lettre déjà sur le plateau
        before = rack_count()
        if not dragged:
            adb("shell", "input", "swipe", str(tile[0]), str(tile[1]), str(x), str(int(y + lift)), "800")
            time.sleep(1.5)
            if "Lettre du joker" in visible():
                tap(letter, scrolls=0)
            if rack_count() < before:
                dragged = True
                print(f"POSE {letter} par glisser-déposer")
                continue
        adb("shell", "input", "tap", str(tile[0]), str(tile[1]))
        time.sleep(0.7)
        adb("shell", "input", "tap", str(x), str(y))
        time.sleep(1)
        if "Lettre du joker" in visible():
            tap(letter, scrolls=0)
        if rack_count() < before:
            print(f"POSE {letter} au toucher")
        else:
            adb("shell", "input", "tap", str(tile[0]), str(tile[1]))  # case occupée : désélectionner
    if not dragged:
        failures.append("glisser-déposer : aucune lettre posée en glissant")


def rack():
    """Lettres du chevalet de gauche à droite : (lettre, centre, hauteur de la case)."""
    found = []
    for t, _, b in dump():
        if t.startswith("Lettre ") and b[2] > b[0]:
            found.append((b[0], t.split(",")[0][7:], ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2), b[3] - b[1]))
    return [(letter, centre, height) for _, letter, centre, height in sorted(found)]


def arrange_rack():
    """Range les lettres sans les poser : glisser sur la rangée, glisser plus bas, toucher deux lettres."""
    tiles = rack()
    if len(tiles) != 7:
        failures.append(f"chevalet : {len(tiles)} lettres visibles au lieu de 7")
        return
    letters = [t[0] for t in tiles]
    centres = [t[1] for t in tiles]
    height = tiles[0][2]

    def check(expected, how):
        nonlocal letters
        time.sleep(1.2)
        now = [t[0] for t in rack()]
        print(f"CHEVALET {how} : {''.join(letters)} -> {''.join(now)}")
        if now != expected:
            failures.append(f"chevalet {how} : {now} au lieu de {expected}")
        letters = now

    def swipe(start, end):
        adb("shell", "input", "swipe", str(start[0]), str(start[1]), str(end[0]), str(end[1]), "700")

    expected = letters[1:4] + letters[:1] + letters[4:]
    swipe(centres[0], centres[3])
    check(expected, "glisser sur la rangée")
    # Le doigt finit sous le chevalet : c'est là qu'il se trouve quand on vise avec la tuile tenue au-dessus.
    below = (centres[0][0], int(centres[0][1] + min(height, 56 * density())))
    expected = letters[6:] + letters[:6]
    swipe(centres[6], below)
    check(expected, "glisser sous la rangée")
    expected = list(letters)
    expected[1], expected[4] = expected[4], expected[1]
    for i in (1, 4):
        adb("shell", "input", "tap", str(centres[i][0]), str(centres[i][1]))
        time.sleep(0.8)
    check(expected, "toucher deux lettres")


def hinted_solution():
    """Demande la solution au Génie et la lit : mot, colonne, ligne, sens, points."""
    if not game_button("Génie", 2, "Solution complète"):
        return None
    tap("Solution complète", scrolls=0)
    report("genie", wait=8, expect=["Génie KBS"])
    pattern = r"([A-Z]+) en ([A-O])(\d+), (horizontalement|verticalement)\. (\d+) points"
    hint = next((m for m in (re.match(pattern, t) for t in visible()) if m), None)
    tap("Compris", scrolls=0)
    if hint is None:
        failures.append("solution du Génie illisible")
        return None
    word, column, row, direction, points = hint.groups()
    print(f"COUP proposé : {word} en {column}{row}, {direction}, {points} points")
    return word, column, row, direction, int(points)


def is_great(solution):
    """Sur un plateau vide, toutes les lettres du mot viennent du chevalet."""
    return solution[4] >= 30 or len(solution[0]) >= 7


def tap_continue():
    """Touche « Continuer ». Tout en bas de l'écran, certaines versions d'Android n'en donnent pas la
    position : le bouton est alors visé d'après l'élément placé juste au-dessus."""
    if tap("Continuer", scrolls=0, required=False):
        return True
    if "Continuer" not in visible():
        return False
    d = density()
    share = find("Partager la capture", scrolls=0)
    if share:
        y = share[1] + 54 * d
    else:
        status = next((b for t, _, b in dump() if t.startswith("Bravo") and b[3] > b[1]), None)
        if status is None:
            return False
        y = status[1] + 64 * d
    adb("shell", "input", "tap", str(WIDTH // 2), str(int(y)))
    time.sleep(1.5)
    return "Continuer" not in visible() or share is not None


def close_panels():
    """Ferme la fête puis le conseil, selon ce qui s'affiche après le mot."""
    closed = 0
    for _ in range(3):
        if not tap_continue():
            break
        closed += 1
        time.sleep(4)
    return closed


def play_solution(solution):
    """Pose le mot à la main, vérifie le score, la fête d'un beau coup et le conseil."""
    word, column, row, direction, points = solution
    place_word(word, ord(column) - ord("A"), int(row) - 1, direction == "verticalement")
    report("mot_pose", expect=[f"{points} pts ✓"])
    if not tap("Valider", scrolls=0):
        return
    great = is_great(solution)
    texts = report("mot_valide", wait=2, expect=["Partager la capture"] if great else [])
    score = texts[texts.index("Joueur") + 1] if "Joueur" in texts else "?"
    print(f"SCORE du joueur après validation : {score} (attendu {points})")
    if score != str(points):
        failures.append(f"validation : score {score} au lieu de {points}")
    if great:
        share_capture()
    # Le Génie donne son avis sur le mot ; l'adversaire attend qu'on ferme.
    if not close_panels():
        failures.append("validation : aucun écran après le mot")
    report("apres_conseil", wait=12, expect=["Sac"])


def share_capture():
    """La capture est prête, le partage propose des applications, l'image est dans les photos."""
    if not wait_for("Capture enregistrée", 40) and not wait_for("Capture prête", 1):
        failures.append("capture : jamais prête")
        return
    report("fete", wait=4, expect=["Partager la capture", "Continuer"])
    if not tap("Partager la capture", scrolls=0):
        return
    time.sleep(5)
    activities = adb("shell", "dumpsys", "activity", "activities")
    opened = "ChooserActivity" in activities or "ResolverActivity" in activities
    print(f"PARTAGE : choix des applications {'ouvert' if opened else 'NON OUVERT'}")
    report("partage", wait=3)
    if not opened:
        failures.append("partage : le choix des applications ne s'ouvre pas")
    else:
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    if int(adb("shell", "getprop", "ro.build.version.sdk").strip()) >= 29:
        listing = adb("shell", "ls '/sdcard/Pictures/KBS WORDS'")
        names = [n.strip() for n in listing.splitlines() if n.strip().endswith(".png")]
        print(f"PHOTOS : {names}")
        if not names:
            failures.append("capture : rien dans les photos")
        else:
            adb("pull", f"/sdcard/Pictures/KBS WORDS/{names[-1]}", os.path.join(OUT, "capture_partagee.png"))


def play_hinted_word():
    """Demande la solution au Génie, pose le mot à la main et vérifie le score obtenu."""
    solution = hinted_solution()
    if solution:
        play_solution(solution)


def new_game():
    restart()
    if not tap("JOUER MAINTENANT"):
        return False
    tap("Nouvelle partie", scrolls=0, required=False)
    if not wait_for("Sac", 60):
        failures.append("la partie ne s'ouvre pas")
        return False
    time.sleep(6)
    return True


def feat():
    """Cherche un tirage riche, joue le beau coup, puis vérifie les étincelles, la capture et le partage."""
    for attempt in range(5):
        if not new_game():
            return
        solution = hinted_solution()
        if solution and is_great(solution):
            play_solution(solution)
            return
    print("FÊTE : aucun tirage assez riche en cinq parties, non vérifiée sur cet émulateur")


def report(name, wait=2.0, expect=()):
    """Capture l'écran, écrit ses textes dans le journal et vérifie que l'application tourne."""
    global shots
    time.sleep(wait)
    shots += 1
    with open(os.path.join(OUT, f"{shots:02d}_{name}.png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))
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
    arrange_rack()
    report("chevalet_range")
    play_hinted_word()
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


# Mots de deux lettres, les moins payants d'abord : en jouer un laisse presque toujours mieux à faire.
SHORT_WORDS = (
    "AI AN AS AU ES ET EN IL IN LA LE LI LU NA NE NI NU ON OR OS OU RA RE RI RU SA SE SI SU TA TE TO TU UN US UT "
    "DA DE DO DU EU MA ME MI MU BA BE BI BU CA CE CI PI PU FA FI HA HE HI HO VA VE VU JE KA XI YA YE ZA"
).split()


def advice():
    """Joue exprès un mot de deux lettres et vérifie que le Génie montre mieux sur le plateau."""
    for _ in range(6):
        if not new_game():
            return
        # Si l'IA a ouvert la partie, le centre est déjà pris : le mot faible serait collé à ses lettres.
        if any(" joue " in t for t in visible()):
            continue
        letters = [t[0] for t in rack()]
        word = next((w for w in SHORT_WORDS if w[0] in letters and w[1] in letters), None)
        if word is not None:
            break
    else:
        failures.append("conseil : aucune partie où le joueur ouvre avec un mot de deux lettres en six parties")
        return
    print(f"CONSEIL : mot volontairement faible « {word} »")
    place_word(word, 7, 7, False)
    report("mot_faible", expect=["pts ✓"])
    if not tap("Valider", scrolls=0):
        return
    wait_for("Il y avait mieux", 60)
    report("conseil", expect=["Il y avait mieux", "Le plateau montre ce coup", "Continuer", "Ne plus proposer"])
    if tap("Continuer", scrolls=0):
        texts = report("conseil_ferme", wait=12, expect=["Sac"])
        if "Continuer" in texts:
            failures.append("conseil : la proposition reste affichée après « Continuer »")


def dictionary():
    restart()
    if not tap("Dictionnaire"):
        return
    if not tap("Mot", scrolls=0):
        return
    adb("shell", "input", "text", "chat")
    time.sleep(1)
    tap("Rechercher", scrolls=0)
    wait_for("✓ Mot accepté", 180)
    report("dictionnaire", expect=["CHAT", "✓ Mot accepté"])
    # Un mot rare venu du Wiktionnaire, puis l'ajout d'un mot inconnu à « mes mots ».
    if search_again("ewe"):
        wait_for("✓ Mot accepté", 60)
        report("dictionnaire_ewe", expect=["✓ Mot accepté"])
        swipe_up()  # la définition est sous le clavier
        swipe_up()
        report("dictionnaire_ewe_definition", expect=["éwé"])
    if search_again("kbsoux"):
        wait_for("✗ Mot non accepté", 30)
        report("mot_inconnu", expect=["✗ Mot non accepté"])
        if tap("Ajouter à mes mots", scrolls=2):
            wait_for("✓ Mot accepté", 30)
            report("mot_ajoute", expect=["✓ Mot accepté", "Retirer de mes mots"])
    memory = adb("shell", "dumpsys", "meminfo", PKG)
    total = re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", memory)
    print(f"MÉMOIRE après dictionnaire : {total.group(1) if total else '?'} Ko")


def search_again(word):
    """Remplace le mot du champ de recherche du dictionnaire et relance la recherche."""
    for _ in range(3):
        swipe_down()
    field = next((b for _, c, b in dump() if c.endswith("EditText") and b[2] > b[0]), None)
    if field is None:
        failures.append(f"dictionnaire : champ de recherche introuvable pour {word}")
        return False
    adb("shell", "input", "tap", str((field[0] + field[2]) // 2), str((field[1] + field[3]) // 2))
    time.sleep(1)
    adb("shell", "input", "keyevent", "123", *["67"] * 20)  # fin de ligne puis effacement
    adb("shell", "input", "text", word)
    time.sleep(1)
    return tap("Rechercher", scrolls=0)


def menus():
    screens = [
        ("Solo IA", ["Niveau de l'IA", "Commencer"]),
        ("Duel même appareil", ["Joueur 1"]),
        ("Regarder deux Grands Maîtres", ["Niveau des deux ordinateurs"]),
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


def bluetooth_screen():
    """L'écran Bluetooth s'ouvre sans l'autre téléphone, quel que soit l'état de la radio de l'émulateur.
    La vraie partie à deux est jouée par tools/duo_test.py, avec deux émulateurs reliés."""
    restart()
    if tap("Jouer par Bluetooth"):
        texts = report("bluetooth", wait=3)
        possible = ["Ce téléphone n'a pas le Bluetooth", "Autoriser le Bluetooth", "Le Bluetooth est éteint", "Créer une partie"]
        if not any(wanted in t for wanted in possible for t in texts):
            failures.append(f"écran Bluetooth : aucun des états prévus ne s'affiche : {texts[:15]}")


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


def swipe_down():
    x = str(WIDTH // 2)
    adb("shell", "input", "swipe", x, str(HEIGHT * 3 // 10), x, str(HEIGHT * 8 // 10), "300")
    time.sleep(0.6)


def looks():
    """Choisit des plateaux et des tuiles différents, vérifie que le choix est retenu puis joue dessus."""
    restart()
    if not tap("Plateaux & lettres"):
        return
    report("plateaux", expect=["Encre & Or · Or brossé"])
    for board, tiles in (
        ("Marbre des lettres", "Onyx"), ("Nuit étoilée", "Nacre"), ("Salon émeraude", "Rubis"),
        ("Cuir de bibliothèque", "Argent"), ("Héritage", "Ivoire"),
    ):
        for _ in range(5):
            swipe_down()
        if not (tap(tiles, scrolls=8) and tap(board, scrolls=8)):
            continue
        for _ in range(5):
            swipe_down()
        report("plateau_" + board.split()[0].lower(), expect=[f"{board} · {tiles}"])
    restart()
    if tap("Plateaux & lettres"):
        report("plateau_conserve", expect=["Héritage · Ivoire"])
    restart()
    if tap("JOUER MAINTENANT"):
        if "Nouvelle partie" in visible():
            tap("Nouvelle partie", scrolls=0)
        report("partie_heritage", wait=6, expect=["Plateau de jeu 15 par 15"])


def moves_seen():
    """Annonces de coups lisibles à l'écran : « X joue MOT (+12) »."""
    return {t for t in visible() if " joue " in t and "(+" in t}


def short_clock():
    """Temps par tour de 2 s : le tour est passé, l'adversaire joue, et la partie continue (aucune défaite)."""
    restart()
    if not tap("Solo IA"):
        return
    if not tap("2 s", scrolls=3):
        return
    report("solo_2s", expect=["Quand le temps par tour s'écoule"])
    if not tap("Commencer"):
        return
    if not wait_for("Sac", 60):
        failures.append("la partie à 2 s ne s'ouvre pas")
        return
    time.sleep(8)
    # Un instantané peut tomber entre deux annonces : on regarde pendant une dizaine de secondes.
    texts = []
    for _ in range(8):
        texts = visible()
        if any("Temps écoulé" in t for t in texts):
            break
        time.sleep(1.5)
    report("partie_2s", wait=0)
    if any("Temps écoulé" in t for t in texts):
        print("OK : temps de 2 s écoulé, le tour est passé")
    else:
        failures.append("temps de 2 s : aucune annonce « Temps écoulé »")
    texts = visible()
    if any(t.startswith("Fin de partie") or "l'emporte" in t for t in texts):
        failures.append("temps de 2 s : la partie s'est arrêtée au lieu de passer la main")
    elif any(t.startswith("Sac") for t in texts):
        print("OK : la partie continue après le temps écoulé")
    if any(re.search(r"Sac : \d+ · [0-2] s", t) for t in texts):
        print("OK : compte à rebours en secondes affiché")


def spectate():
    """Deux ordinateurs Grand Maître jouent seuls : coups, pause, explication, allure, fin et relecture."""
    restart()
    if not tap("Regarder deux Grands Maîtres"):
        return
    report("grands_maitres_choix", expect=["Niveau des deux ordinateurs", "Commencer"])
    if not tap("Commencer"):
        return
    if not wait_for("Sac", 60):
        failures.append("la partie des deux Grands Maîtres ne s'ouvre pas")
        return
    seen = set()
    end = time.time() + 75
    while time.time() < end and len(seen) < 3:
        seen |= moves_seen()
        time.sleep(3)
    if len(seen) >= 3:
        print(f"OK : les deux Grands Maîtres ont joué seuls ({len(seen)} coups vus)")
    else:
        failures.append(f"Grands Maîtres : seulement {len(seen)} coups vus en 75 s")
    report("grands_maitres", wait=1, expect=["Pause", "Allure"])
    if tap("Pause", scrolls=0):
        # Pendant la pause, l'écran n'annonce plus de coup : les scores, eux, ne doivent plus bouger.
        def scores():
            return sorted(t for t in visible() if t.isdigit())
        time.sleep(2)
        before = scores()
        time.sleep(9)
        after = scores()
        if before == after and len(before) >= 2:
            print(f"OK : la pause arrête les Grands Maîtres (scores {before})")
        else:
            failures.append(f"Grands Maîtres : les scores changent pendant la pause ({before} -> {after})")
        report("grands_maitres_pause", wait=1, expect=["En pause", "Reprendre"])
        if tap("Pourquoi ?", scrolls=0):
            texts = report("grands_maitres_pourquoi", wait=1)
            if any("Coups légaux examinés" in t for t in texts) and any(" et marque " in t for t in texts):
                print("OK : l'explication du coup indique le mot, les points et le calcul")
            else:
                failures.append("Grands Maîtres : l'explication du coup est incomplète")
            tap("Compris", scrolls=0, required=False)
            tap("Fermer", scrolls=0, required=False)
        tap("Reprendre", scrolls=0)
    # La rangée « Lent / Normal / Rapide » est tout en bas : sur certains Android, uiautomator n'en donne pas la
    # position. Elle est alors touchée d'après la rangée « Pause », qui la précède de 71 dp.
    if tap("Rapide", scrolls=0, required=False):
        print("OK : allure rapide choisie par son libellé")
    else:
        anchor = find("Pause", scrolls=0) or find("Reprendre", scrolls=0)
        if anchor is None:
            print("Allure rapide non touchée : ni le bouton ni la rangée Pause n'ont de position")
        else:
            point = (int(WIDTH * 0.83), int(anchor[1] + 71 * density()))
            adb("shell", "input", "tap", str(point[0]), str(point[1]))
            time.sleep(1.5)
            print(f"Allure rapide touchée par sa position {point}")
    # Partie jusqu'au bout : l'écran de fin permet de la revoir avec les chevalets.
    ended = wait_for("Fin de partie", 300)
    if not ended:
        failures.append("Grands Maîtres : la partie n'est pas arrivée à sa fin en 5 minutes")
        return
    report("grands_maitres_fin", wait=1, expect=["Revoir la partie"])
    if tap("Revoir la partie", scrolls=3):
        report("grands_maitres_relecture_debut", wait=1, expect=["Début de partie"])
        if tap("Suivant", scrolls=0):
            report("grands_maitres_relecture", wait=1, expect=["Chevalet avant ce tour"])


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
    api = int(adb("shell", "getprop", "ro.build.version.sdk").strip() or 0)
    if api >= 30:
        adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    else:  # commande absente avant Android 11
        adb("root")
        time.sleep(3)
        adb("wait-for-device")
        adb("shell", "settings", "put", "global", "airplane_mode_on", "1")
        adb("shell", "am", "broadcast", "-a", "android.intent.action.AIRPLANE_MODE", "--ez", "state", "true")
        adb("shell", "svc", "wifi", "disable")
        adb("shell", "svc", "data", "disable")
    print(f"Android API {api}, mode avion :", adb("shell", "settings", "get", "global", "airplane_mode_on").strip())
    print(f"Écran : {WIDTH}x{HEIGHT}", adb("shell", "wm", "density").strip())
    if api >= 35:
        # Le lanceur de cet émulateur se bloque souvent et sa fenêtre masque tout. Les dialogues sont
        # masqués ; un blocage de l'application reste détecté dans le journal (« ANR in »).
        adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
        # L'émulateur Android 15 s'arrête parfois à l'écran du dictionnaire, champ de saisie actif.
        # Le clavier virtuel est retiré ; la saisie passe par adb.
        keyboard = adb("shell", "settings", "get", "secure", "default_input_method").strip()
        print("CLAVIER virtuel désactivé :", keyboard, adb("shell", "ime", "disable", keyboard).strip())
    time.sleep(20)  # le système finit de démarrer avant le parcours
    adb("logcat", "-c")
    # Journal enregistré au fil de l'eau : il reste lisible même si l'émulateur s'arrête en route.
    live = open(os.path.join(OUT, "logcat_direct.txt"), "wb")
    follower = subprocess.Popen(["adb", "logcat"], stdout=live, stderr=subprocess.STDOUT)
    for step in (game, advice, feat, dictionary, menus, duel, bluetooth_screen, training, challenges, tournament, settings, looks, short_clock, spectate):
        print(f"--- {step.__name__}")
        try:
            step()
        except Exception as error:  # le parcours continue pour tout signaler d'un coup
            failures.append(f"{step.__name__} : {error}")
    follower.kill()
    live.close()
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
