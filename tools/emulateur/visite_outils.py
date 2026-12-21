#!/usr/bin/env python3
"""Visite des nouveaux outils de Mon Courrier sur émulateur (tour, recherche, pièces jointes, plus tard,
notifications, sauvegarde, nettoyage Thunderbird). Réutilise les fonctions de visite.py.

Usage : python3 tools/emulateur/visite_outils.py <apk> <dossier de sortie>
"""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from visite import (  # noqa: E402
    PKG, APK, OUT, adb, appuyer, attendre, capture, chercher, configurer_compte, ecran, log, noeuds, textes, toucher, activite,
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


# Chaque phrase : sujets qui DOIVENT apparaître dans les résultats, sujets qui ne doivent PAS apparaître.
# On lit les résultats sous la case, jamais la case elle-même (sinon le mot tapé donne un faux vert).
RECHERCHES = [
    ("repas de noel", ["Repas de No"], ["Programme de la f", "Soldes d"]),
    ("le pere noel", ["Programme de la f"], ["Repas de No", "Soldes d"]),
    ("la facture free de novembre", ["Votre facture Free Mobile"], ["Repas de No", "Votre colis"]),
    ("mails de maman", ["Repas de No"], ["Votre colis", "Programme de la f"]),
    ("colis", ["Votre colis 6A123456789", "Votre colis a "], ["Repas de No"]),
    ("noel", ["Repas de No", "Programme de la f"], ["Votre colis"]),
    ("zzqx introuvable", ["dans tous les dossiers"], ["Repas de No"]),
]


def resultats_affiches():
    """Textes de l'écran de recherche, sans la case de saisie. Attend la fin du calcul."""
    for _ in range(20):
        xml = ecran()
        vus = [t for n in noeuds(xml) if n.get("class") != "android.widget.EditText"
               for t in ((n.get("text") or n.get("content-desc") or "").strip(),) if t]
        if any("compris" in t for t in vus) and not any(t.startswith("Je cherche") for t in vus):
            return vus
        time.sleep(1)
    return vus


def densite():
    m = re.search(r"(\d+)\s*$", adb("shell", "wm", "density").strip())
    return int(m.group(1)) / 160 if m else 2.625


def controle_affichage(nom, attendus=()):
    """Contrôle visuel, clavier ouvert : un champ de saisie écrasé (moins de 44 dp de haut) ou des textes attendus
    absents de l'écran = échec. C'est ce que le banc ratait en fermant le clavier avant chaque capture."""
    xml = ecran()
    capture(nom)
    d = densite()
    soucis = []
    for n in noeuds(xml):
        if n.get("class") == "android.widget.EditText":
            a, b, c, e = map(int, re.findall(r"\d+", n.get("bounds")))
            if (e - b) < 44 * d:
                soucis.append(f"champ écrasé ({round((e - b) / d)} dp de haut)")
    vus = " ".join(textes(xml)).lower()
    soucis += [f"« {t} » invisible" for t in attendus if t.lower() not in vus]
    log(f"[ÉCHEC affichage] {nom} : {', '.join(soucis)}" if soucis else f"[OK affichage] {nom}")


def recherche():
    log("[test] recherche avec ses mots")
    if not menu_outil("Chercher", "recherche-vide"):
        log("[ÉCHEC recherche] écran de recherche introuvable")
        return
    time.sleep(3)
    capture("recherche-exemples")
    champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
    if champ is not None:
        toucher(champ)  # le clavier s'ouvre, comme sur le téléphone
        time.sleep(2)
        controle_affichage("recherche-clavier", attendus=["Par exemple"])
    bilan = []
    for i, (phrase, voulus, intrus) in enumerate(RECHERCHES, 1):
        champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
        if champ is not None:
            toucher(champ)
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
            for _ in range(40):
                adb("shell", "input", "keyevent", "67")
        saisir(phrase)
        vus = resultats_affiches()
        capture(f"recherche-{i}")
        manquants = [v for v in voulus if not any(v.lower() in t.lower() for t in vus)]
        en_trop = [x for x in intrus if any(x.lower() in t.lower() for t in vus)]
        if manquants or en_trop:
            ligne = f"[ÉCHEC recherche] « {phrase} » : manque {manquants}, en trop {en_trop}"
        else:
            ligne = f"[OK recherche] « {phrase} »"
        log(ligne)
        bilan.append(ligne + "\n    écran : " + " | ".join(vus[:14]))
    with open(os.path.join(OUT, "recherche.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(bilan) + "\n")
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
