#!/usr/bin/env bash
# Usage : mesure_fps.sh <nom> <apk ancien> <apk mesuré> <sortie>. Le compte est créé avec l'ancien, puis mise à jour.
set -u
PKG=net.thunderbird.android.debug
mkdir -p "$4"
for _ in $(seq 60); do [ "$(timeout 10 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
timeout 60 adb shell settings put global hide_error_dialogs 1
timeout 300 adb install -r -g "$2"
timeout 30 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 6
timeout 900 python3 tools/tests/compte_imap.py "$4/compte" > "$4/compte.log" 2>&1 && echo "[fps] compte OK" || echo "[fps] compte ECHEC"
timeout 30 adb shell cmd locale set-app-locales $PKG --locales fr-FR
sleep 60
echo "[fps] mise à jour : $(timeout 300 adb install -r -g "$3" 2>&1 | tail -1)"
sleep 10
timeout 900 python3 tools/tests/mesure_fps.py "$1" "$4/$1"
