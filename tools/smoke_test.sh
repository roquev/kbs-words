#!/usr/bin/env bash
# Installe l'APK sur un émulateur, coupe le réseau, lance l'application et vérifie qu'elle tient.
# Usage : smoke_test.sh chemin.apk dossier_des_captures
set -u
apk="$1"
out="$2"
mkdir -p "$out"
package=com.kbs.words

adb install -r "$apk" || exit 1
adb shell cmd connectivity airplane-mode enable
adb logcat -c

shot() {
  adb exec-out screencap -p > "$out/$1.png"
}

# Touche le premier élément dont le texte est exactement $1.
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$out/ui.xml" > /dev/null 2>&1
  coords=$(python3 -I - "$out/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for node in ET.parse(sys.argv[1]).iter("node"):
    if node.get("text") == sys.argv[2]:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  [ -n "$coords" ] || { echo "ABSENT : $1"; return 1; }
  adb shell input tap $coords
}

status=0
check_alive() {
  if ! adb shell pidof "$package" > /dev/null; then
    echo "L'application s'est arrêtée après : $1"
    status=1
  fi
}

adb shell am start -W -n "$package/.MainActivity"
sleep 1; shot 01_lancement
sleep 8; shot 02_accueil; check_alive "le lancement"

if tap_text "JOUER MAINTENANT"; then
  sleep 12; shot 03_partie; check_alive "Jouer maintenant"
  adb shell input keyevent KEYCODE_BACK; sleep 3
else
  status=1
fi

if tap_text "Dictionnaire"; then
  sleep 4; shot 04_dictionnaire; check_alive "Dictionnaire"
  adb shell input keyevent KEYCODE_BACK; sleep 3
else
  status=1
fi

adb logcat -d > "$out/logcat.txt"
if grep -E "FATAL EXCEPTION" -A 25 "$out/logcat.txt"; then
  status=1
fi
exit $status
