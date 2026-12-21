#!/usr/bin/env python3
"""Teste Mon Courrier avec une copie de la vraie base (faite par Mes outils > « Copier ma base pour le banc »).

Lancé seulement par le dépôt PRIVÉ banc-de-test (workflow ma-boite.yml) : la base, les journaux et les captures
contiennent de vrais mails et ne doivent jamais aller dans le dépôt public.

Lecture seule : on restaure la base, on laisse l'appli se synchroniser, puis les tests approfondis
(approfondi.py) : toutes les pièces jointes, recherche de mots vus dans la liste, lecture, catégories.

Usage : python3 tools/tests/ma_boite.py <apk> <apk visionneuse> <base .tar> <dossier de sortie>
"""
import os
import re
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import approfondi  # noqa: E402
from banc import PKG, adb, capture, ecran, ecrire_resume, info, ko, log, noeuds, ouvrir_appli, preparer, verifier  # noqa: E402

APK, VISIONNEUSE, BASE, OUT = sys.argv[1:5]
MAX_FICHIERS = 40


def attendre_demarrage():
    adb("wait-for-device", timeout=180)
    for _ in range(90):
        if adb("shell", "getprop", "sys.boot_completed").strip() == "1":
            return
        time.sleep(2)


MEMOIRE = {"max": 0, "vidage": False}


def surveiller_memoire():
    """Mesure le tas Java de l'appli ; au-delà de 120 Mo, garde un vidage mémoire pour trouver ce qui le remplit
    (l'appli a planté faute de mémoire pendant la synchronisation d'une vraie boîte, le 21 déc.)."""
    sortie = adb("shell", "dumpsys", "meminfo", PKG, timeout=60)
    m = re.search(r"Java Heap:\s+(\d+)", sortie)
    if not m:
        return
    tas = int(m.group(1))
    MEMOIRE["max"] = max(MEMOIRE["max"], tas)
    log(f"[mémoire] tas Java {tas // 1024} Mo")
    if tas > 120_000 and not MEMOIRE["vidage"]:
        MEMOIRE["vidage"] = True
        adb("shell", "am", "dumpheap", PKG, "/data/local/tmp/appli.hprof", timeout=120)
        time.sleep(25)
        adb("pull", "/data/local/tmp/appli.hprof", os.path.join(OUT, "appli.hprof"), timeout=300)
        adb("shell", "rm", "/data/local/tmp/appli.hprof")
        log(f"[mémoire] vidage pris à {tas // 1024} Mo")


def restaurer():
    adb("install", "-r", "-g", APK, check=True, timeout=300)
    adb("install", "-r", "-g", VISIONNEUSE, timeout=120)
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "am", "force-stop", PKG)
    adb("push", BASE, "/data/local/tmp/boite.tar", timeout=600)
    adb("shell", "chmod", "644", "/data/local/tmp/boite.tar")
    contenu = adb("shell", "run-as", PKG, "sh", "-c",
                  f"'cd /data/data/{PKG} && mkdir -p databases shared_prefs files no_backup && "
                  f"tar -xvf /data/local/tmp/boite.tar 2>&1; ls -la databases'", timeout=600)
    log("[restauration] " + contenu.replace("\n", " | ")[:1500])
    sortie = adb("shell", "run-as", PKG, "sh", "-c", f"'ls /data/data/{PKG}/databases | wc -l'")
    adb("shell", "rm", "/data/local/tmp/boite.tar")
    log(f"[restauration] {sortie.strip()}")
    verifier(sortie.strip().isdigit() and int(sortie.strip()) > 0, "Base restaurée sur l'émulateur", f"{sortie.strip()} fichier(s) de base")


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
    # Copie légère : la boîte est retéléchargée depuis le vrai serveur. Sans base de mails, l'appli attend
    # « Pull down to sync » : on tire la liste vers le bas, comme un humain, jusqu'à voir des mails.
    debut = time.time()
    while time.time() - debut < 420:
        adb("shell", "input", "swipe", "540", "700", "540", "1700", "500")
        for _ in range(3):
            time.sleep(10)
            surveiller_memoire()
        xml = ecran()
        if "Not synced" not in xml and "No messages" not in xml and "Aucun message" not in xml \
                and len([n for n in noeuds(xml) if (n.get("text") or "").strip()]) > 10:
            break
    log(f"[synchro] {int(time.time() - debut)} s")
    for _ in range(6):  # la synchronisation continue en arrière-plan
        time.sleep(10)
        surveiller_memoire()
    ouvrir_appli()
    xml = capture("liste")
    verifier(len([n for n in noeuds(xml) if (n.get("text") or "").strip()]) > 10, "Liste des mails affichée")
    approfondi.tout(MAX_FICHIERS)
    try:
        approfondi.pdf_du_serveur(6)  # le PDF illisible d'Alexis : on va chercher des PDF plus loin dans la boîte
    except Exception as e:
        ko("PDF du serveur", f"erreur du banc : {e!r}"[:300])
    surveiller_memoire()
    info("Tas Java maximal de l'appli", f"{MEMOIRE['max'] // 1024} Mo (limite de l'émulateur : 192 Mo)")
    echecs = ecrire_resume("Ma vraie boîte sur le banc")
    sys.exit(1 if echecs else 0)


if __name__ == "__main__":
    main()
