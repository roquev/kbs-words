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
# bouton Envoyer (écran 1080 x 2340), puis 5 s d'annulation possible
adb shell input tap 996 2112
sleep 2; adb exec-out screencap -p > e4.png
sleep 14
adb exec-out screencap -p > e3.png
echo "=== SMS"; adb shell content query --uri content://sms --projection address:body:type:read
echo "=== FERMETURES"; adb shell dumpsys activity exit-info $P
echo "=== JOURNAL"; adb logcat -d -b all | grep -iE "kbs|FATAL|tombstone|Fatal signal|installd.*webview|PACKAGE_(REPLACED|CHANGED).*webview" | grep -vE "am_pss|KBS-Messages.apk" | cut -c1-240 | tail -120
set +x
for i in 1 2 3 4; do convert e$i.png -resize 360x -quality 60 e$i.jpg; echo "IMG$i $(base64 -w0 e$i.jpg)"; done
adb shell pidof $P >/dev/null || { echo "L'application ne tourne plus"; exit 1; }
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$P" && exit 1
exit 0
