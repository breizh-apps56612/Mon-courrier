#!/usr/bin/env python3
"""Teste Mon Courrier avec une copie de la vraie base (faite par Mes outils > « Copier ma base pour le banc »).

Lancé seulement par le dépôt PRIVÉ banc-de-test (workflow ma-boite.yml) : la base, les journaux et les captures
contiennent de vrais mails et ne doivent jamais aller dans le dépôt public.

Lecture seule : on restaure la base, on laisse l'appli se synchroniser, puis on ouvre des pièces jointes
depuis l'écran « Pièces jointes », comme Alexis. La visionneuse du banc vérifie chaque fichier reçu.

Usage : python3 tools/tests/ma_boite.py <apk> <apk visionneuse> <base .tar> <dossier de sortie>
"""
import os
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
from banc import (  # noqa: E402
    PKG, adb, appuyer, attendre, capture, ecran, ecrire_resume, info, ko, log, menu_outil, noeuds, ouvrir_appli,
    plantages, preparer, retour, toucher, verifier,
)

APK, VISIONNEUSE, BASE, OUT = sys.argv[1:5]
MAX_FICHIERS = 8


def attendre_demarrage():
    adb("wait-for-device", timeout=180)
    for _ in range(90):
        if adb("shell", "getprop", "sys.boot_completed").strip() == "1":
            return
        time.sleep(2)


def restaurer():
    adb("install", "-r", "-g", APK, check=True, timeout=300)
    adb("install", "-r", "-g", VISIONNEUSE, timeout=120)
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "am", "force-stop", PKG)
    adb("push", BASE, "/data/local/tmp/boite.tar", timeout=600)
    adb("shell", "chmod", "644", "/data/local/tmp/boite.tar")
    sortie = adb("shell", "run-as", PKG, "sh", "-c",
                 f"'cd /data/data/{PKG} && tar -xf /data/local/tmp/boite.tar && ls databases | wc -l'", timeout=600)
    adb("shell", "rm", "/data/local/tmp/boite.tar")
    log(f"[restauration] {sortie.strip()}")
    verifier(sortie.strip().isdigit() and int(sortie.strip()) > 0, "Base restaurée sur l'émulateur", f"{sortie.strip()} fichier(s) de base")


def pieces_jointes():
    if not menu_outil("Fichiers", None):
        ko("Écran Pièces jointes", "bouton « Fichiers » introuvable dans le menu")
        return
    attendre("Tout", "Aucune pièce jointe", delai=90)
    time.sleep(3)
    vus = set()
    ouverts = 0
    for _ in range(6):  # quelques écrans de liste
        xml = capture("pieces-jointes")
        lignes = [n for n in noeuds(xml) if (n.get("text") or "").lower().endswith((".pdf", ".jpg", ".png", ".jpeg", ".docx"))]
        nouvelles = [n for n in lignes if n.get("text") not in vus]
        if not nouvelles:
            break
        for n in nouvelles:
            if ouverts >= MAX_FICHIERS:
                return
            nom = n.get("text")
            vus.add(nom)
            adb("logcat", "-c")
            toucher(n)
            appuyer("Visionneuse du banc", exact=False)
            appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
            time.sleep(8)
            capture(f"ouverture-{ouverts + 1}")
            recu = [l.split("BancVisionneuse", 1)[-1].strip(" :") for l in adb("logcat", "-d", "-s", "BancVisionneuse:I").splitlines()
                    if "BancVisionneuse" in l]
            ouverts += 1
            verifier(bool(recu) and recu[-1].startswith("OK"), f"Ouvrir « {nom} »", recu[-1] if recu else "aucun fichier reçu par la visionneuse")
            retour()
            time.sleep(2)
            if "Pièces jointes" not in ecran():
                menu_outil("Fichiers", None)
                time.sleep(3)
        adb("shell", "input", "swipe", "540", "1700", "540", "800", "400")
        time.sleep(1)
    info("Pièces jointes ouvertes", str(ouverts))


def main():
    preparer(OUT)
    attendre_demarrage()
    time.sleep(10)
    try:
        restaurer()
    except Exception as e:
        ko("Restauration de la base", repr(e)[:300])
        ecrire_resume("Ma vraie boîte")
        sys.exit(1)
    adb("logcat", "-c")
    adb("logcat", "-c", "-b", "crash")
    ouvrir_appli()
    time.sleep(180)  # copie légère : la boîte est retéléchargée depuis le vrai serveur
    ouvrir_appli()
    xml = capture("liste")
    verifier(len([n for n in noeuds(xml) if (n.get("text") or "").strip()]) > 10, "Liste des mails affichée")
    try:
        pieces_jointes()
    except Exception as e:
        ko("Pièces jointes", f"erreur du banc : {e!r}"[:300])
    crashs = plantages()
    verifier(not crashs, "Aucun plantage", " | ".join(crashs)[:300] if crashs else "")
    echecs = ecrire_resume("Ma vraie boîte sur le banc")
    sys.exit(1 if echecs else 0)


if __name__ == "__main__":
    main()
