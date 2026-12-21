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
if [ "$OPTION" = --ancienne-ok ]; then
  timeout 300 adb install -r -g "$APK" || OPTION=--ancienne-ko
  timeout 30 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
  sleep 20
fi
timeout 6000 python3 tools/tests/feuille.py "$APK" "$OUT/feuille" $OPTION "$@"
timeout 60 adb logcat -d -b crash > "$OUT/plantages.txt"
exit 0
