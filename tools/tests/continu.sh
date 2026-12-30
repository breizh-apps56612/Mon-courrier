#!/usr/bin/env bash
# Banc continu de Mon Courrier, lancé sur l'émulateur par .github/workflows/banc-continu.yml :
# vrai compte IMAP (GreenMail), puis l'explorateur utilise l'appli comme un humain.
# Usage : tools/tests/continu.sh <apk> <apk visionneuse> <dossier de sortie> <minutes>
set -u
APK=$1; VISIONNEUSE=$2; OUT=$3; MINUTES=$4
PKG=net.thunderbird.android.debug
mkdir -p "$OUT"
for _ in $(seq 60); do [ "$(timeout 10 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
timeout 60 adb shell settings put global hide_error_dialogs 1
timeout 300 adb install -r -g "$APK"
timeout 120 adb install -r -g "$VISIONNEUSE"
timeout 30 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
timeout 30 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 6
if timeout 900 python3 tools/tests/compte_imap.py "$OUT/compte"; then
  echo "[banc] OK   Compte IMAP configuré (testeur@banc.test sur le serveur de test)"
else
  echo "[banc] ECHEC Compte IMAP : configuration manuelle bloquée (voir $OUT/compte)"
fi
timeout 30 adb shell cmd locale set-app-locales $PKG --locales fr-FR
sleep 60   # première synchronisation de la boîte (plus de 300 mails)
# Synchronisation en direct : arrivée, suppression depuis un autre appareil, coupure de réseau.
timeout 1200 python3 tools/tests/direct.py "$OUT/direct"
DIRECT=$?
# Parcours écrits (recherche avec vérification des résultats, PDF, lecture…) sur le vrai compte IMAP.
timeout 2900 python3 tools/tests/cibles.py "$APK" "$OUT/scenarios" tri,lecture,outils --compte-existant
SCENARIOS=$?
# Tests approfondis sur la grosse boîte synthétique : pièces jointes de tous types, recherche de mots vus, lecture.
timeout 2400 python3 tools/tests/approfondi.py "$OUT/approfondi" 40
APPROFONDI=$?
timeout $(( MINUTES * 60 + 600 )) python3 tools/banc/explorateur.py tools/tests/mon-courrier.toml "$OUT/exploration" "$MINUTES"
CODE=$?
timeout 60 adb logcat -d -b crash > "$OUT/plantages.txt"
[ "$SCENARIOS" != 0 ] && CODE=1
[ "$APPROFONDI" != 0 ] && CODE=1
[ "$DIRECT" != 0 ] && CODE=1
exit $CODE
