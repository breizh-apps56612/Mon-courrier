#!/usr/bin/env python3
"""Visite des nouveaux outils de Mon Courrier sur émulateur (tour, recherche, pièces jointes, plus tard,
notifications, sauvegarde, nettoyage Thunderbird). Réutilise les fonctions de visite.py.

Usage : python3 tools/emulateur/visite_outils.py <apk> <dossier de sortie>
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from visite import (  # noqa: E402
    PKG, APK, OUT, adb, appuyer, attendre, capture, chercher, configurer_compte, ecran, log, noeuds, toucher, activite,
)


def retour(n=1):
    for _ in range(n):
        adb("shell", "input", "keyevent", "4")
        time.sleep(1.5)


def ouvrir_appli():
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)


def menu_outil(libelle, nom):
    ouvrir_appli()
    appuyer("Ouvrir le menu", "Revenir en haut de la page", exact=False)
    time.sleep(1.5)
    return appuyer(libelle, nom=nom)


def saisir(texte):
    champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
    if champ is None:
        log("[absent] champ de saisie")
        return False
    toucher(champ)
    adb("shell", "input", "text", texte.replace(" ", "%s"))
    time.sleep(2)
    adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    return True


def tour():
    log("[test] tour du propriétaire")
    for _ in range(10):
        if "TourActivity" in activite():
            break
        time.sleep(2)
    if "TourActivity" not in activite():
        log("[absent] le tour ne s'est pas ouvert tout seul")
        return
    for page in range(1, 10):
        capture(f"tour-{page}")
        if not appuyer("Suivant"):
            break
    appuyer("Terminer")
    time.sleep(2)


def recherche():
    log("[test] recherche avec ses mots")
    if not menu_outil("Chercher", "recherche-vide"):
        return
    time.sleep(3)
    capture("recherche-exemples")
    for phrase, nom in [
        ("la facture free de novembre", "recherche-facture"),
        ("colis", "recherche-colis"),
        ("pdf", "recherche-pdf"),
        ("mails de maman", "recherche-maman"),
        ("le pere noel", "recherche-pere-noel"),
    ]:
        champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
        if champ is not None:
            toucher(champ)
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
            for _ in range(40):
                adb("shell", "input", "keyevent", "67")
        saisir(phrase)
        capture(nom)
    retour(2)


def pieces_jointes():
    log("[test] pièces jointes")
    if not menu_outil("Fichiers", None):
        return
    attendre("Factures", "Aucune pièce jointe", "Tout", delai=60)
    time.sleep(2)
    capture("pieces-jointes")
    if appuyer("Billets", exact=False, nom="pieces-jointes-billets"):
        appuyer("Billet_TGV", exact=False, nom="pieces-jointes-ouverture")
        retour()
    retour()


def plus_tard_mail():
    log("[test] me le rappeler plus tard")
    ouvrir_appli()
    if not appuyer("Repas de Noël", exact=False, nom="mail-a-reporter"):
        return
    appuyer("More options", "Plus d'options", nom="mail-menu")
    if appuyer("Me le rappeler plus tard", exact=False, nom="plus-tard-choix"):
        appuyer("Dans 3 heures", exact=False)
        time.sleep(1)
        capture("plus-tard-confirme")
    retour()
    time.sleep(2)
    capture("liste-sans-le-mail")


def envoi_programme():
    log("[test] envoyer plus tard")
    adb("shell", "am", "start", "-a", "android.intent.action.SENDTO", "-d", "mailto:paul@example.com", "-p", PKG)
    time.sleep(4)
    capture("ecrire")
    champs = [n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"]
    log(f"[ecrire] {len(champs)} champs")
    sujet = next((n for n in champs if "bjet" in (n.get("text") or "") + (n.get("hint") or "")), None)
    if sujet is not None:
        toucher(sujet)
        adb("shell", "input", "text", "Test%sdu%sbanc")
    corps = next((n for n in champs if "essage" in (n.get("text") or "") + (n.get("hint") or "")), None)
    if corps is not None:
        toucher(corps)
        adb("shell", "input", "text", "Bonjour%sPaul")
    adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    appuyer("More options", "Plus d'options", nom="ecrire-menu")
    if appuyer("Envoyer plus tard", exact=False, nom="envoi-choix"):
        appuyer("Demain matin", exact=False)
        time.sleep(3)
        capture("envoi-programme")


def outils():
    log("[test] mes outils")
    if not menu_outil("Outils", "outils"):
        return
    time.sleep(2)
    adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
    time.sleep(1)
    capture("outils-bas")
    if appuyer("Promos", exact=False):
        capture("outils-notif-promos")
        appuyer("Promos", exact=False)
    adb("shell", "input", "swipe", "540", "1700", "540", "500", "400")
    time.sleep(1)
    capture("outils-fin")
    adb("shell", "input", "swipe", "540", "500", "540", "1900", "400")
    adb("shell", "input", "swipe", "540", "500", "540", "1900", "400")
    time.sleep(1)
    if appuyer("Test du banc", exact=False, nom="outils-programme"):
        appuyer("Envoyer maintenant", nom="outils-envoye")
        time.sleep(10)
        capture("outils-apres-envoi")
    if appuyer("Repas de Noël", exact=False, nom="outils-reporte"):
        appuyer("Le remettre maintenant", nom="outils-remis")
    if appuyer("Sauvegarder mes réglages", exact=False, nom="sauvegarde-fichier"):
        appuyer("Save", "Enregistrer", "ENREGISTRER", "SAVE", exact=False)
        time.sleep(3)
        capture("sauvegarde-resultat")
        appuyer("OK")
    retour()
    ouvrir_appli()
    capture("liste-mail-revenu")


def reglages():
    log("[test] réglages et à propos")
    if not menu_outil("Outils", None):
        return
    adb("shell", "input", "swipe", "540", "1700", "540", "500", "400")
    time.sleep(1)
    appuyer("Comptes et mots de passe", exact=False)
    time.sleep(3)
    capture("reglages")
    if appuyer("À propos", exact=False, nom="a-propos"):
        adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
        time.sleep(1)
        capture("a-propos-bas")
        retour()
    retour()


def main():
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    time.sleep(45)
    adb("install", "-r", "-g", APK, check=True, timeout=300)
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("logcat", "-c")
    ouvrir_appli()
    time.sleep(4)
    ok = configurer_compte()
    log(f"[compte] {'configuré' if ok else 'ÉCHEC'}")
    for etape in (tour, ):
        try:
            etape()
        except Exception as e:
            log(f"[erreur {etape.__name__}] {e!r}")
    time.sleep(8)
    ouvrir_appli()
    capture("liste")
    appuyer("Ouvrir le menu", "Revenir en haut de la page", exact=False, nom="menu")
    retour()
    for etape in (recherche, pieces_jointes, plus_tard_mail, envoi_programme, outils, reglages):
        try:
            etape()
        except Exception as e:
            log(f"[erreur {etape.__name__}] {e!r}")
    adb("shell", "cmd", "uimode", "night", "yes")
    try:
        menu_outil("Outils", "outils-sombre")
        retour()
        menu_outil("Chercher", None)
        saisir("colis")
        capture("recherche-sombre")
    except Exception as e:
        log(f"[erreur sombre] {e!r}")
    adb("shell", "cmd", "notification", "list")
    with open(os.path.join(OUT, "notifications.txt"), "w", encoding="utf-8") as f:
        f.write(adb("shell", "dumpsys", "notification", "--noredact"))
    with open(os.path.join(OUT, "plantages.txt"), "w", encoding="utf-8") as f:
        f.write(adb("logcat", "-d", "-b", "crash"))
        f.write(adb("logcat", "-d", "AndroidRuntime:E", "*:S"))
    log("[fin]")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        log(f"[erreur] {e!r}")
        try:
            capture("erreur")
        except Exception:
            pass
