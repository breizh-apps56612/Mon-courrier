#!/usr/bin/env bash
# Feuille de test d'utilisation sur l'émulateur (workflow feuille.yml), avec la base synthétique du banc.
# 1.1 : la Release précédente est installée d'abord avec le compte, puis la nouvelle version par-dessus.
# Usage : tools/tests/feuille.sh <apk> <apk visionneuse> <apk ancienne Release ou ""> <dossier de sortie> [--modele fichier]
set -u
APK=$1; VISIONNEUSE=$2; ANCIENNE=$3; OUT=$4; shift 4
PKG=net.thunderbird.android.debug
mkdir -p "$OUT"
for _ in $(seq 60); do [ "$(timeout 10 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
timeout 60 adb shell settings put global hide_error_dialogs 1
timeout 120 adb install -r -g "$VISIONNEUSE"
OPTION=--ancienne-ko
if [ -n "$ANCIENNE" ] && [ -f "$ANCIENNE" ] && timeout 300 adb install -g "$ANCIENNE"; then
  echo "[banc] Release précédente installée"
  OPTION=--ancienne-ok
else
  timeout 300 adb install -r -g "$APK"
fi
timeout 30 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
timeout 30 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 6
timeout 900 python3 tools/tests/compte_imap.py "$OUT/compte" || echo "[banc] ECHEC Compte IMAP"
timeout 30 adb shell cmd locale set-app-locales $PKG --locales fr-FR
sleep 60   # première synchronisation (plus de 300 mails)
# La boîte doit montrer les mails du compte AVANT la mise à jour, sinon le test 1.1 ne veut rien dire.
a_des_mails() {
  timeout 30 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null
  sleep 5
  timeout 20 adb shell input swipe 540 800 540 1900 300   # tirer la liste pour synchroniser
  sleep 40
  timeout 40 adb shell uiautomator dump /sdcard/ui.xml > /dev/null
  timeout 20 adb shell cat /sdcard/ui.xml | grep -q -E "Repas de No|Plans du gymnase|Programme de la f"
}
if [ "$OPTION" = --ancienne-ok ]; then
  if a_des_mails; then
    echo "[banc] Release précédente : le compte a ses mails"
    timeout 300 adb install -r -g "$APK" || OPTION=--ancienne-ko
    timeout 30 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
    sleep 20
  else
    echo "[banc] Release précédente : compte sans mails, nouvelle version installée seule"
    OPTION=--ancienne-vide
    timeout 120 adb uninstall $PKG
    timeout 300 adb install -g "$APK"
    timeout 30 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
    timeout 30 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
    sleep 6
    timeout 900 python3 tools/tests/compte_imap.py "$OUT/compte-nouvelle" || echo "[banc] ECHEC Compte IMAP"
    timeout 30 adb shell cmd locale set-app-locales $PKG --locales fr-FR
    sleep 60
  fi
fi
SCRIPT=${FEUILLE_SCRIPT:-tools/tests/feuille.py}   # nuit.py pour le passage approfondi de nuit
timeout 6000 python3 "$SCRIPT" "$APK" "$OUT/$(basename "$SCRIPT" .py)" $OPTION "$@"
timeout 60 adb logcat -d -b crash > "$OUT/plantages.txt"
exit 0
