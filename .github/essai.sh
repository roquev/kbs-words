#!/bin/bash
# Essai sur téléphone virtuel : installation, rôle SMS, réception, affichage, envoi.
P=ci.kbs.messages
set -x
adb install -r KBS-Messages.apk || exit 1
for i in 1 2 3 4 5 6; do adb shell cmd role add-role-holder android.app.role.SMS $P && break; sleep 15; done
for p in READ_CONTACTS READ_PHONE_STATE POST_NOTIFICATIONS; do adb shell pm grant $P android.permission.$p; done
adb shell cmd role get-role-holders android.app.role.SMS
adb logcat -c
adb emu sms send 0700000001 "Bonjour Sylvestre"
sleep 10
adb shell content query --uri content://sms --projection address:body:type:read
adb shell am start -W -n $P/.MainActivity
sleep 14
adb exec-out screencap -p > e1.png
adb shell am start -W -a android.intent.action.SENDTO -d "smsto:0700000001?body=Bien%20recu"
sleep 7
adb exec-out screencap -p > e2.png
# bouton Envoyer : en bas à droite, au-dessus de la barre de navigation
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > u.xml
B=$(grep -oE 'text="Envoyer"[^>]*bounds="[^"]*"|content-desc="Envoyer"[^>]*bounds="[^"]*"' u.xml | head -1 | grep -oE '[0-9]+' | tail -4 | xargs)
echo "BOUTON $B"
if [ -n "$B" ]; then set -- $B; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); fi
sleep 12
adb exec-out screencap -p > e3.png
echo "=== SMS"; adb shell content query --uri content://sms --projection address:body:type:read
echo "=== PLANTAGES"; adb logcat -d -b all | grep -E "KBS +:|FATAL|E AndroidRuntime|chromium|libc +:|F DEBUG|cr_|am_(crash|kill|proc_died)|Process ci.kbs|Killing.*kbs|has died|lowmemory" | grep -vE "gms|vending" | cut -c1-260 | tail -90
set +x
for i in 1 2 3; do convert e$i.png -resize 360x -quality 60 e$i.jpg; echo "IMG$i $(base64 -w0 e$i.jpg)"; done
adb shell pidof $P >/dev/null || { echo "L'application ne tourne plus"; exit 1; }
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$P" && exit 1
exit 0
