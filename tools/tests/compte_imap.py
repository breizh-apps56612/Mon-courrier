#!/usr/bin/env python3
"""Ajoute dans Mon Courrier un vrai compte IMAP (serveur GreenMail du banc, vu depuis l'émulateur en 10.0.2.2),
en passant par l'écran de configuration manuelle comme le ferait un humain.

À lancer avant de passer l'appli en français : les libellés sont cherchés en anglais puis en français.
Usage : python3 tools/tests/compte_imap.py <dossier de sortie>
"""
import os
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
import banc  # noqa: E402
from banc import activite, adb, appuyer, capture, champs, chercher, defiler, ecran, log, remplir, toucher  # noqa: E402

ADRESSE, IDENTIFIANT, MOT_DE_PASSE, SERVEUR = "testeur@banc.test", "testeur", "banc", "10.0.2.2"
ENTRANT = ("Incoming server settings", "Paramètres du serveur entrant", "Serveur entrant")
SORTANT = ("Outgoing server settings", "Paramètres du serveur sortant", "Serveur sortant")
SUIVANT = ["Next", "Suivant", "Continue", "Continuer", "Finish", "Terminer", "Terminé", "Done", "OK",
           "Get started", "Commencer", "Démarrer", "Add email account", "Ajouter un compte de courriel",
           "Configure manually", "Configurer manuellement", "Edit configuration", "Modifier la configuration",
           "Skip", "Passer", "Allow", "Autoriser"]


def choisir(champ_actuel, choix):
    """Ouvre une liste déroulante (repérée par sa valeur actuelle) et choisit une valeur."""
    for valeur in champ_actuel:
        n = chercher(ecran(), valeur)
        if n is not None:
            toucher(n)
            time.sleep(1)
            if appuyer(*choix):
                return True
            banc.retour()
    return False


def remplir_partout(texte, *libelles):
    for essai in range(3):
        if remplir(texte, *libelles):
            return True
        defiler(True)
    for _ in range(3):
        defiler(False)
    return False


def serveur(port, sortant=False):
    capture("serveur-sortant" if sortant else "serveur-entrant")
    remplir(SERVEUR, "Server", "Serveur")
    choisir(["SSL/TLS", "StartTLS"], ["None", "Aucune", "Aucun"])
    remplir_partout(str(port), "Port")
    if sortant:
        choisir(["Normal password", "Mot de passe normal"], ["None", "Aucune", "Aucun"])
    else:
        remplir_partout(IDENTIFIANT, "Username", "Nom d'utilisateur", "Identifiant")
        remplir_partout(MOT_DE_PASSE, "Password", "Mot de passe")
    for _ in range(3):
        defiler(True)
    capture("serveur-rempli")
    appuyer(*SUIVANT)
    time.sleep(6)  # vérification du serveur


def configurer():
    for etape in range(45):
        act = activite()
        xml = ecran()
        log(f"[compte imap {etape}] {act}")
        if "launcher/" in act:  # un retour de trop a quitté l'appli : on la relance, comme un humain
            log("[compte imap] appli quittée : relancée")
            adb("shell", "monkey", "-p", banc.PKG, "-c", "android.intent.category.LAUNCHER", "1")
            time.sleep(6)
            continue
        if ("MessageList" in act or "MessageHome" in act) and chercher(xml, "Get started", "Commencer") is None:
            return True
        # Premier démarrage lent : attendre la préparation de la base, un retour fermerait l'appli.
        if "UpgradeDatabaseActivity" in act:
            time.sleep(4)
            continue
        if "LookFirstActivity" in act or chercher(xml, "Prendre Un par un") is not None:
            if not appuyer("Prendre Un par un"):
                adb("shell", "input", "keyevent", "4")
            continue
        if "AiIntroActivity" in act:
            for _ in range(2):
                appuyer("Suivant")
                time.sleep(1)
            if not appuyer("Plus tard"):
                adb("shell", "input", "keyevent", "4")
            time.sleep(2)
            continue
        if "TourActivity" in act:
            for _ in range(10):
                if not appuyer("Next", "Suivant"):
                    break
            appuyer("Finish", "Terminer", "Skip", "Passer", exact=False)
            continue
        # Serveur refusé : son titre contient aussi « incoming server settings », mais il n'y a aucun champ à remplir.
        if chercher(xml, "Retry", "Réessayer") is not None:
            capture("serveur-refuse")
            log("[compte imap] serveur refusé : retour aux réglages")
            if not appuyer("Back", "Retour"):
                banc.retour()
            time.sleep(3)
            continue
        if chercher(xml, *ENTRANT, exact=False) is not None:
            serveur(3143)
            continue
        if chercher(xml, *SORTANT, exact=False) is not None:
            serveur(3025, sortant=True)
            continue
        if etape % 4 == 0:
            capture(f"compte-imap-{etape}")
        vides = [n for n in champs(xml) if not (n.get("text") or "").strip() or n.get("text") == n.get("hint")]
        if vides:
            n = vides[0]
            if n.get("password") == "true":
                texte = MOT_DE_PASSE
            elif not any("@" in (c.get("text") or "") for c in champs(xml)):
                texte = ADRESSE
            else:
                texte = "Testeur"
            toucher(n)
            adb("shell", "input", "text", texte)
            adb("shell", "input", "keyevent", "111")
            log(f"[compte imap] saisie {texte if texte != MOT_DE_PASSE else '***'}")
            time.sleep(1)
            continue
        if not appuyer(*SUIVANT):
            defiler(True)
            if not appuyer(*SUIVANT):
                log("[compte imap] bloqué : retour")
                banc.retour()
        time.sleep(3)
    return False


if __name__ == "__main__":
    banc.preparer(sys.argv[1] if len(sys.argv) > 1 else "captures")
    reussi = configurer()
    if reussi:  # les parcours écrits connaissent la liste classique
        banc.choisir_theme("Classique")
    sys.exit(0 if reussi else 1)
