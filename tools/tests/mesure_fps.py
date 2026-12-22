#!/usr/bin/env python3
"""Mesure la fluidité du défilement de la liste (dumpsys gfxinfo), au repos puis pendant l'arrivée de mails.

Usage : python3 tools/tests/mesure_fps.py <nom> <dossier de sortie>
"""
import os
import re
import smtplib
import sys
import threading
import time
from email.message import EmailMessage

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
import banc  # noqa: E402
from banc import PKG, adb, capture, log, ouvrir_appli  # noqa: E402


def defiler(tours):
    for _ in range(tours):
        for sens in ((1700, 700), (1700, 700), (1700, 700), (700, 1700), (700, 1700), (700, 1700)):
            adb("shell", "input", "swipe", "540", str(sens[0]), "540", str(sens[1]), "120")
            time.sleep(0.5)


def arrivee(nombre):
    with smtplib.SMTP("127.0.0.1", 3025, timeout=30) as smtp:
        for i in range(nombre):
            msg = EmailMessage()
            msg["From"], msg["To"] = f"Mesure {i} <mesure{i}@banc.test>", "testeur@banc.test"
            msg["Subject"] = f"Mesure de fluidité {i}"
            msg.set_content("Bonjour, ceci est un mail inventé.")
            smtp.send_message(msg)
            time.sleep(1)


def mesurer(nom, tours=5):
    adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
    defiler(tours)
    texte = adb("shell", "dumpsys", "gfxinfo", PKG)
    garde = [l.strip() for l in texte.splitlines()
             if re.match(r"\s*(Total frames|Janky frames|\d+th percentile|Number Missed Vsync|Number Slow UI)", l)]
    log(f"[fps] {nom} | " + " | ".join(garde[:9]))


nom, dossier = sys.argv[1], sys.argv[2]
banc.preparer(dossier)
ouvrir_appli()
time.sleep(20)
capture(f"{nom}-liste")
log("[fps] debuggable : " + str("DEBUGGABLE" in adb("shell", "dumpsys", "package", PKG)))
for passage in range(3):
    mesurer(f"{nom} repos {passage + 1}")
for passage in range(2):
    fil = threading.Thread(target=arrivee, args=(20,))
    fil.start()
    mesurer(f"{nom} arrivée de mails {passage + 1}")
    fil.join()
capture(f"{nom}-fin")
log("[fps] plantages : " + (adb("logcat", "-d", "-b", "crash")[-1500:].strip() or "aucun"))
