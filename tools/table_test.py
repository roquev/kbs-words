#!/usr/bin/env python3
"""Trois émulateurs, reliés par leur Bluetooth virtuel, jouent à trois avec KBS WORDS (version 1.8 et suivantes).

Usage : table_test.py chemin.apk dossier_des_captures

Le parcours : association de l'hôte avec chaque invité, salle d'attente (l'hôte voit arriver les deux invités),
ouverture de la partie à trois, quelques tours (mots posés à la main, passes), chacun ne voit que ses lettres,
les trois téléphones montrent les mêmes scores, le même sac et le même plateau ; puis un invité est tué
brutalement : l'hôte et l'autre invité le voient absent ; il revient et la partie reprend ; enfin l'hôte quitte.
Réutilise les gestes de duo_test.py (même plateau, mêmes boutons).
"""
import os
import subprocess
import sys
import time

import duo_test as d

PKG = d.PKG
HOST, G1, G2 = "emulator-5554", "emulator-5556", "emulator-5558"
ALL = (HOST, G1, G2)
d.NAME.update({HOST: "hote", G1: "invite1", G2: "invite2"})
d.stats["words"].update({HOST: 0, G1: 0, G2: 0})
failures = d.failures


def states():
    return {s: (d.scoreboard(s), d.bag(s)) for s in ALL}


def same_table(step, seconds=40):
    """Les trois téléphones montrent les mêmes trois scores et le même sac."""
    end = time.time() + seconds
    last = None
    while True:
        seen = states()
        boards = [v[0] for v in seen.values()]
        bags = {v[1] for v in seen.values()}
        if all(len(b) == 3 for b in boards) and all(b == boards[0] for b in boards) and len(bags) == 1 and None not in bags:
            print(f"OK : {step} — scores {boards[0]}, sac {bags.pop()} identiques sur les trois téléphones")
            return boards[0]
        last = {d.NAME[s]: v for s, v in seen.items()}
        if time.time() > end:
            failures.append(f"{step} : téléphones en désaccord ({last})")
            print(f"ÉCHEC : {step} — {last}")
            for s in ALL:
                d.shot(s, "desaccord")
            return None
        time.sleep(2)


def who_moves():
    """Le seul téléphone qui n'affiche pas « réfléchit » est celui qui a la main."""
    end = time.time() + 60
    while time.time() < end:
        idle = [s for s in ALL if not d.waiting(s)]
        if len(idle) == 1:
            return idle[0]
        time.sleep(2)
    failures.append("on ne sait pas qui a la main")
    return None


def one_turn(label, want_word=True):
    mover = who_moves()
    if mover is None:
        return False
    others = [s for s in ALL if s != mover]
    racks = {s: d.rack_letters(s) for s in ALL}
    if any(len(r) != 7 for r in racks.values()):
        failures.append(f"{label} : chevalets visibles {[len(r) for r in racks.values()]} au lieu de 7, 7, 7")
    for s in ALL:
        if any(t == "KBS" for t in d.texts(s)):
            failures.append(f"{label} : un dos de tuile s'affiche chez {d.NAME[s]}")
    done = False
    if want_word:
        rack = racks[mover]
        if not d.board:
            word = d.first_word(rack)
            tiles = [(7 + i, 7, ch) for i, ch in enumerate(word)] if word else None
        else:
            play = d.connected_play(d.board, rack)
            tiles = [play] if play else None
        if tiles:
            print(f"{d.NAME[mover]} joue {tiles} ({label})")
            if d.place(mover, tiles) and d.validate(mover, label):
                for col, row, letter in tiles:
                    d.board[(col, row)] = letter
                d.stats["words"][mover] += 1
                done = True
    if not done:
        print(f"{label} : {d.NAME[mover]} passe")
        d.tap(mover, "Passer", scrolls=0)
        d.tap(mover, "Passer", scrolls=0)
    for o in others:
        # « (+ » ne se trouve que dans l'annonce d'un mot joué (« X joue MOT (+6) ») : « joue » seul se lit aussi dans « Joueur ».
        d.expect(o, "(+" if done else "passe son tour", f"{label} : {d.NAME[o]} voit le coup", 30, scrolls=False)
    same_table(label)
    d.shot(mover, f"{label}_mover")
    return True


def pair_all():
    for guest in (G1, G2):
        d.HOST, d.GUEST = HOST, guest
        if not d.pair():
            return False
    return True


def open_room():
    name = d.host_name()
    d.HOST = HOST
    d.top(HOST)
    d.tap(HOST, "Jouer par Bluetooth")
    d.tap(HOST, "Créer la partie")
    if not d.expect(HOST, "Salle d'attente", "l'hôte attend dans la salle d'attente"):
        return False
    for guest in (G1, G2):
        d.top(guest)
        d.tap(guest, "Jouer par Bluetooth")
        d.tap(guest, "Rejoindre")
        if not d.tap(guest, name):
            return False
        if not d.expect(guest, "En attente du début de la partie", f"{d.NAME[guest]} est dans la salle", 60, scrolls=False):
            return False
    if not d.expect(HOST, "Commencer la partie à 3", "l'hôte voit arriver les deux invités", 40):
        return False
    d.shot(HOST, "salle")
    d.shot(G1, "salle")
    d.shot(G2, "salle")
    if not d.tap(HOST, "Commencer la partie à 3"):
        return False
    for s in ALL:
        d.expect(s, "Sac :", f"{d.NAME[s]} voit le plateau", 80, scrolls=False)
    time.sleep(3)
    return True


def scenario():
    for s in ALL:
        print(d.adb(s, "install", "-r", APK).strip())
        d.adb(s, "shell", "pm", "grant", PKG, "android.permission.BLUETOOTH_CONNECT")
        d.adb(s, "shell", "svc", "wifi", "disable")
        d.adb(s, "shell", "svc", "data", "disable")
        d.adb(s, "logcat", "-c")
    for s in ALL:
        if not d.launch(s):
            failures.append(f"{d.NAME[s]} : accueil sans « Jouer par Bluetooth »")
            return
    print("--- Salle d'attente et départ à trois")
    if not open_room():
        return
    start = same_table("départ")
    if start:
        names = [n for n, _ in start]
        if len(set(names)) != 3:
            failures.append(f"départ : noms identiques {names}")
        else:
            print(f"OK : trois joueurs distincts {names}")
        if any(sc != 0 for _, sc in start):
            failures.append(f"départ : scores non nuls {start}")
    d.shot(HOST, "depart")

    print("--- Quatre tours, chacun à son tour")
    for i in range(1, 7):
        if not one_turn(f"tour{i}"):
            return
    for s in ALL:
        print(f"mots posés par {d.NAME[s]} : {d.stats['words'][s]}")

    print("--- Un invité est tué, puis revient")
    before = same_table("avant coupure")
    d.adb(G2, "shell", "am", "force-stop", PKG)
    d.expect(HOST, "est déconnecté", "coupure vue par l'hôte", 60, scrolls=False)
    d.expect(G1, "est déconnecté", "coupure vue par l'autre invité", 60, scrolls=False)
    d.shot(HOST, "coupure")
    d.shot(G1, "coupure")
    d.adb(G2, "shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    if not d.wait_text(G2, "Jouer par Bluetooth", 60):
        failures.append("l'invité relancé n'affiche pas l'accueil")
    else:
        d.top(G2)
        d.tap(G2, "Jouer par Bluetooth")
        d.tap(G2, "Rejoindre")
        if d.tap(G2, d.host_name()):
            d.expect(G2, "Sac :", "l'invité retrouve la partie", 70, scrolls=False)
            after = same_table("après retour", 60)
            if before and after and before != after:
                failures.append(f"retour : les scores ont changé ({before} -> {after})")
            if all(not any("est déconnecté" in t for t in d.texts(s)) for s in (HOST, G1)):
                print("OK : l'avis d'absence a disparu")
            else:
                failures.append("l'avis d'absence reste affiché après le retour")
            one_turn("apres_retour")
            d.shot(G2, "retour")

    print("--- Quitter")
    if d.tap(HOST, "Plus", scrolls=0):
        d.tap(HOST, "Quitter la partie", scrolls=0)
        d.tap(HOST, "Quitter", scrolls=0)
    for guest in (G1, G2):
        d.expect(guest, "a quitté la partie", f"départ de l'hôte vu par {d.NAME[guest]}", 40, scrolls=False)
    d.shot(G1, "fin_hote")


def main():
    global APK
    APK, out = sys.argv[1], sys.argv[2]
    d.APK, d.OUT = APK, out
    os.makedirs(out, exist_ok=True)
    followers = []
    for s in ALL:
        sink = open(os.path.join(out, f"logcat_{d.NAME[s]}.txt"), "wb")
        followers.append((subprocess.Popen(["adb", "-s", s, "logcat", "-b", "all", "-v", "time"], stdout=sink, stderr=subprocess.STDOUT), sink))
    try:
        if pair_all():
            for s in ALL:
                d.adb(s, "shell", "input", "keyevent", "KEYCODE_HOME")
            scenario()
    except Exception as error:
        import traceback
        traceback.print_exc()
        failures.append(f"essai interrompu : {error!r}")
    for f, sink in followers:
        f.kill()
        sink.close()
    for s in ALL:
        log = d.adb(s, "logcat", "-d", "AndroidRuntime:E", "*:S")
        if "FATAL EXCEPTION" in log and PKG in log:
            failures.append(f"plantage sur {d.NAME[s]}")
            print(log[-4000:])
        d.shot(s, "fin")
    print(f"\n{d.shots} captures, {len(failures)} problème(s)")
    for item in failures:
        print(" -", item)
    sys.exit(1 if failures else 0)


APK = ""

if __name__ == "__main__":
    main()
