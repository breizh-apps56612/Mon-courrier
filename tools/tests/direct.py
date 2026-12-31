#!/usr/bin/env python3
"""Synchronisation en direct : ce qui change sur le serveur se voit dans la liste sans toucher l'écran.

Vrai compte IMAP du banc (GreenMail) déjà configuré dans l'appli. Un mail arrive, est supprimé depuis « un autre
appareil » (une connexion IMAP à part), puis arrive juste après une coupure de réseau.
Le widget n'est pas vérifié : le banc ne sait pas encore en poser un sur l'écran d'accueil.
Usage : python3 tools/tests/direct.py <dossier de sortie>
"""
import imaplib
import os
import smtplib
import sys
import time
from email.message import EmailMessage
from email.utils import formatdate

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
import banc  # noqa: E402
from banc import adb, appuyer, capture, chercher, ecran, menu_outil, ouvrir_appli, textes, verifier  # noqa: E402

HOTE, A = "127.0.0.1", "testeur@banc.test"
RAPIDE = 25  # sous les 30 s de la relève de secours : seule l'écoute en direct peut être aussi rapide


def envoyer(sujet):
    msg = EmailMessage()
    msg["From"], msg["To"], msg["Subject"] = "Camille Test <camille@exemple.test>", A, sujet
    msg["Date"] = formatdate(localtime=True)
    msg.set_content("Bonjour, petit mot pour vérifier l'arrivée en direct.")
    with smtplib.SMTP(HOTE, 3025, timeout=30) as smtp:
        smtp.send_message(msg)


def supprimer_ailleurs(sujet):
    m = imaplib.IMAP4(HOTE, 3143)
    m.login("testeur", "banc")
    m.select("INBOX")
    _, trouves = m.search(None, "SUBJECT", f'"{sujet}"')
    for numero in trouves[0].split():
        m.store(numero, "+FLAGS", "\\Deleted")
    m.expunge()
    m.logout()
    return len(trouves[0].split())


def attendre(sujet, visible, delai):
    """Secondes écoulées avant que le mail apparaisse (ou disparaisse), ou None."""
    debut = time.time()
    while time.time() - debut < delai:
        xml = ecran()
        # Un écran illisible n'est pas une disparition.
        if textes(xml) and (chercher(xml, sujet, exact=False) is not None) == visible:
            return round(time.time() - debut)
        time.sleep(1)
    return None


def verifier_etat(quand):
    """« Mes boîtes en direct » annonce l'écoute. Avant la coupure : elle relance tout et cacherait un mauvais départ."""
    if not menu_outil("Outils"):
        verifier(False, f"L'écran d'état annonce le direct {quand}", "menu Outils introuvable")
        return
    for _ in range(10):
        if appuyer("Mes boîtes en direct", exact=False):
            break
        adb("shell", "input", "swipe", "500", "1700", "500", "900", "400")
    time.sleep(3)
    xml = capture("etat-" + quand.replace(" ", "-"))
    verifier(chercher(xml, "✓ en direct", exact=False) is not None, f"L'écran d'état annonce le direct {quand}")
    appuyer("Fermer")


def main():
    ouvrir_appli()
    time.sleep(10)
    envoyer("Direct numero un")
    duree = attendre("Direct numero un", True, 150)
    capture("mail-arrive")
    verifier(duree is not None and duree <= RAPIDE, "Un mail reçu apparaît sans toucher l'écran", f"{duree} s")

    if duree is not None:
        combien = supprimer_ailleurs("Direct numero un")
        duree = attendre("Direct numero un", False, 150)
        capture("mail-supprime-ailleurs")
        verifier(combien == 1 and duree is not None and duree <= RAPIDE,
                 "Un mail supprimé sur un autre appareil disparaît", f"{duree} s, {combien} supprimé(s)")

    verifier_etat("des le depart")
    ouvrir_appli()
    time.sleep(5)

    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    time.sleep(20)
    envoyer("Direct apres coupure")
    adb("shell", "cmd", "connectivity", "airplane-mode", "disable")
    duree = attendre("Direct apres coupure", True, 240)
    capture("apres-coupure")
    verifier(duree is not None and duree <= 90, "Le direct reprend après une coupure de réseau", f"{duree} s")

    verifier_etat("apres la coupure")


if __name__ == "__main__":
    banc.preparer(sys.argv[1] if len(sys.argv) > 1 else "captures")
    try:
        main()
    finally:
        adb("shell", "cmd", "connectivity", "airplane-mode", "disable")
        echecs = banc.ecrire_resume("Synchronisation en direct")
    sys.exit(1 if echecs else 0)
