#!/usr/bin/env python3
"""Tests ciblés de Mon Courrier sur émulateur : le socle, puis seulement les zones touchées par la modification.

Usage : python3 tools/tests/cibles.py <apk> <dossier de sortie> <zones séparées par des virgules> [options]
  --modele <fichier .litertlm>  modèle d'IA déjà téléchargé, copié dans l'appli (évite 2,5 Go de téléchargement)
  --nuit                        veille de nuit : vrai téléchargement du modèle depuis l'appli et 20 questions pièges

Chaque vérification donne une ligne OK / ECHEC / INFO (journal + resume.md). Code de sortie 1 s'il y a un échec.
"""
import imaplib
import os
import re
import smtplib
import sys
import time
import tomllib
from datetime import date, timedelta
from email.message import EmailMessage
from email.utils import formatdate

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
import banc  # noqa: E402
from banc import (  # noqa: E402
    DOSSIER_APPLI, PKG, activite, adb, appuyer, attendre, attendre_immobile, capture, centre, champ_saisie, chercher, choisir_theme, configurer_compte, defiler, ecran,
    ecrire_resume, info, ko, log, menu_outil, noeuds, ok, ouvrir_appli, ouvrir_menu, pastille, pastilles_au_debut, plantages, preparer,
    present, retour, saisir, taper, textes, toucher, verifier,
)

APK, OUT, ZONES = sys.argv[1], sys.argv[2], [z for z in sys.argv[3].split(",") if z]
MODELE = sys.argv[sys.argv.index("--modele") + 1] if "--modele" in sys.argv else None
NUIT = "--nuit" in sys.argv
# Banc continu : l'appli est déjà installée avec un vrai compte IMAP (tools/tests/compte_imap.py).
COMPTE_EXISTANT = "--compte-existant" in sys.argv
MODELE_NOM = "gemma-4-E2B-it.litertlm"
MODELE_TAILLE = 2_481_831_936


def voir_mail(sujet, pages=8):
    """Cherche un mail dans la liste comme un humain : en faisant défiler vers le bas, puis en remontant.
    Dans une vraie boîte, des mails plus récents le poussent sous le bas de l'écran."""
    for vers_le_bas in (True, False):
        avant = None
        for _ in range(pages):
            xml = ecran()
            n = chercher(xml, sujet, exact=False)
            if n is not None and centre(n)[1] < 2150:  # pas coupé par le bas de l'écran
                return n
            if textes(xml) == avant:  # bout de la liste
                break
            avant = textes(xml)
            defiler(vers_le_bas)
    log(f"[absent] mail « {sujet} », même en faisant défiler la liste")
    return None


def liste_en_haut(pages=20):
    """Remonte en haut de la liste : la rangée de pastilles défile avec les mails, les étapes suivantes en ont besoin."""
    avant = None
    for _ in range(pages):
        vus = textes(ecran())
        if vus == avant:
            return
        avant = vus
        defiler(False)


def ouvrir_mail(sujet, nom=None):
    n = voir_mail(sujet)
    if n is None:
        return False
    toucher(n)
    if nom:
        time.sleep(1.5)
        capture(nom)
    return True


# ---------------------------------------------------------------- socle (toujours)

def socle_debut():
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    adb("wait-for-device", timeout=120)
    for _ in range(60):  # attend la fin du démarrage (sinon « Pixel Launcher ne répond pas »)
        if adb("shell", "getprop", "sys.boot_completed").strip() == "1":
            break
        time.sleep(2)
    time.sleep(10)
    if COMPTE_EXISTANT:
        adb("logcat", "-c")
        adb("logcat", "-c", "-b", "crash")
        ouvrir_appli()
        time.sleep(5)
        capture("accueil-imap")
        verifier(choisir_theme("Classique"), "Thème Classique choisi pour les tests de la liste")
        capture("liste-imap")
        verifier(voir_mail("Repas de Noël") is not None, "Vrai compte IMAP : mails reçus", "mail « Repas de Noël » visible")
        liste_en_haut()
        return
    try:
        adb("install", "-r", "-g", APK, check=True, timeout=300)
        ok("Installation de l'APK")
        visionneuse = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc", "visionneuse", "build", "outputs",
                                   "apk", "debug", "banc-visionneuse-debug.apk")
        if os.path.exists(visionneuse):
            adb("install", "-r", "-g", visionneuse, timeout=120)
    except Exception as e:
        ko("Installation de l'APK", str(e)[:200])
        raise
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    if MODELE and not NUIT and any(z in ZONES for z in ("ia", "assistant", "chiffres")):
        adb("shell", "mkdir", "-p", DOSSIER_APPLI)
        debut = time.time()
        # La copie prend 15 à 20 s, mais se bloque parfois en route : on coupe et on recommence au lieu d'attendre 15 min.
        for essai in range(1, 4):
            adb("shell", "rm", "-f", f"{DOSSIER_APPLI}/{MODELE_NOM}")
            adb("push", MODELE, f"{DOSSIER_APPLI}/{MODELE_NOM}", timeout=240)
            taille = adb("shell", "stat", "-c", "%s", f"{DOSSIER_APPLI}/{MODELE_NOM}").strip()
            if taille == str(MODELE_TAILLE):
                break
            log(f"[modèle] copie incomplète ({taille or 0} octets), essai {essai} sur 3")
        verifier(taille == str(MODELE_TAILLE), "Modèle d'IA copié dans l'appli", f"{taille} octets en {int(time.time() - debut)} s")
    adb("logcat", "-c")
    adb("logcat", "-c", "-b", "crash")
    # Premier lancement : pas encore d'écran d'accueil. ouvrir_appli() appuierait sur « retour » et pourrait
    # fermer le choix du thème (vu sur la build-288 : appli revenue au bureau, tout le socle en échec).
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(6)
    verifier(PKG in adb("shell", "pidof", PKG) or PKG in adb("shell", "ps", "-A"), "Lancement de l'appli")
    verifier(configurer_compte(), "Compte démo configuré (demo@example.com)")
    images = sorted(os.listdir(OUT))
    premiere = next((i for i in images if i.endswith(".png")), "")
    verifier("choix-theme" in premiere, "Premier lancement : le choix du thème est le tout premier écran", premiere)
    for nom, quoi in (("choix-theme", "choix du thème"), ("presentation-ia", "présentation de l'IA"),
                      ("installation-ia", "installation de l'IA"), ("tour", "tour de l'appli")):
        verifier(any(nom in i for i in images), f"Premier lancement : {quoi} affiché")
    time.sleep(8)  # synchronisation du compte démo
    capture("accueil-un-par-un")
    verifier(present("attend", "Tout est traité"), "Premier lancement : accueil « Un par un »")
    # Les autres zones testent la liste classique ; les nouveaux thèmes ont leur zone « themes ».
    verifier(choisir_theme("Classique"), "Thème Classique choisi pour les tests de la liste")
    xml = capture("liste")
    verifier(chercher(xml, "Repas de Noël", exact=False) is not None, "Boîte de réception affiche les mails démo",
             "mail « Repas de Noël » visible")
    verifier(chercher(xml, "Personnes", "Colis", "Non lus", exact=False) is not None, "Pastilles de tri visibles")
    if appuyer("Ouvrir le menu", "Revenir en haut de la page", exact=False):
        time.sleep(1.5)
        xml = capture("menu")
        verifier(chercher(xml, "Chercher", "Outils", "Boîte de réception", "Inbox", exact=False) is not None, "Menu ouvert")
        retour()
    else:
        ko("Menu ouvert", "bouton « Ouvrir le menu » introuvable")


def verifier_motifs_erreur():
    """L'explorateur du banc continu doit reconnaître une vraie erreur sans prendre le texte d'un mail pour une erreur."""
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "mon-courrier.toml"), "rb") as f:
        reglages = tomllib.load(f)

    def signale(texte):
        return (any(re.search(m, texte, re.I) for m in reglages["motifs_erreur"])
                and not any(re.search(m, texte, re.I) for m in reglages["textes_toleres"]))

    fausses = [t for t in ("Profitez de nos remises exceptionnelles, désinscription en bas.",
                           "Ouverture exceptionnelle dimanche", "Tous les jours à l'exception du lundi",
                           # Ticket 36 : l'émulateur n'a pas de vraie puce graphique, le Registre le note et l'IA continue.
                           "Puce graphique mise de côté jusqu'à la prochaine mise à jour : elle n'a pas pu démarrer") if signale(t)]
    manquees = [t for t in ("java.lang.NullPointerException", "Exception: connexion perdue", "Une exception s'est produite",
                            "Impossible d'ouvrir la pièce jointe", "Échec de l'envoi",
                            "L'IA n'a pas pu démarrer") if not signale(t)]
    verifier(not fausses and not manquees, "Banc continu : vraies erreurs reconnues, texte des mails ignoré",
             f"à tort : {fausses} ; manquées : {manquees}" if fausses or manquees else "")
    # Ticket 36 : la boîte est remplie avant minuit et lue après.
    mail = "Votre rendez-vous est confirmé le 30 décembre 2026 à 14h30, au 12 rue des Lilas".encode()
    lus = [jour_du_rendez_vous([mail], date(2026, 12, j)) for j in (29, 30, 31)]
    verifier(lus == ["Demain", "Aujourd'hui", "Demain"], "Banc : le jour du rendez-vous suit la date du mail", str(lus))
    # Ticket 22 : Ctrl+A perdu, « testeur » tapé à la suite de l'ancienne adresse et pourtant annoncé juste.
    ecran_ = ('<hierarchy><node class="android.widget.EditText" text="{}" bounds="[0,0][100,50]">'
              '<node class="android.widget.TextView" text="Username" bounds="[0,0][50,10]"/></node></hierarchy>')
    abime, juste = (banc._champ_vaut(ecran_.format(t), "testeur", "Username") for t in ("testeur@banc.testesteur", "testeur"))
    verifier(juste and not abime, "Banc : un champ mal rempli n'est pas annoncé juste")
    # Ticket 48 : la phrase sur les mails protégés n'est pas un mail, mais un vrai colis dans l'aperçu doit être vu.
    phrase = "Protégés, ils restent : 1 qui parlent d'argent, de santé, d'impôts, de colis, de voyage ou d'un compte."
    lus = [partirait_a_tort([phrase, t], date(2027, 1, 1)) for t in ("Bon plan : la friteuse à -40 %", "Votre colis arrive", "Soldes d'hiver")]
    verifier(lus == [[], ["Votre colis arrive"], ["Soldes d'hiver"]], "Banc : seuls de vrais mails comptent dans l'aperçu", str(lus))
    # Ticket 48 : le choix du thème s'ouvre entre la lecture du nom de l'écran et celle de son contenu.
    noms, contenus = iter(("MainActivity", "LookFirstActivity", "LookFirstActivity")), iter(("vide", "choix du thème"))
    vrais = banc.activite, banc.ecran
    banc.activite, banc.ecran = (lambda: next(noms)), (lambda: next(contenus))
    try:
        lu = banc.activite_et_ecran()
    finally:
        banc.activite, banc.ecran = vrais
    verifier(lu == ("LookFirstActivity", "choix du thème"), "Banc : un écran qui change pendant la lecture est relu", str(lu))


def socle_fin():
    ouvrir_appli()
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    capture("liste-sombre")
    verifier(voir_mail("Repas de Noël") is not None, "Thème sombre : liste lisible")
    if ouvrir_mail("Photos de la randonnée", nom="lecture-sombre"):
        retour()
    adb("shell", "cmd", "uimode", "night", "no")
    crashs = plantages()
    verifier(not crashs, "Aucun plantage", " | ".join(crashs)[:300] if crashs else "")


# ---------------------------------------------------------------- zones

def zone_tri():
    for puce in ["Colis", "Banque et factures", "Réseaux sociaux", "Promos", "Personnes"]:
        if pastille(puce):
            time.sleep(1.5)
            xml = capture(f"puce-{puce.split()[0].lower()}")
            verifier(len([n for n in xml.split("<node") if 'text="' in n]) > 5, f"Pastille « {puce} »")
            pastille(puce)  # désélectionne
        else:
            ko(f"Pastille « {puce} »", "introuvable")
    pastilles_au_debut()
    if pastille("Banque et factures"):
        time.sleep(1.5)
        xml = capture("sous-filtres-banque")
        verifier(chercher(xml, "Impôts", "Factures", "Paiements", exact=False) is not None, "Sous-filtres de Banque")
        pastille("Banque et factures")
    # Signalé par Alexis (26 déc. 2026) : des marques dans « Personnes ». Le mail de démo fr-22 imite un prénom.
    pastilles_au_debut()
    if pastille("Personnes"):
        time.sleep(1.5)
        verifier(voir_mail("Photos de la randonnée") is not None, "Personnes : le mail d'Amélie y est")
        verifier(voir_mail("on ouvre les ventes demain") is None, "Personnes : la marque n'y est pas")
        capture("personnes-sans-marque")
        # Ticket 25 : la recherche a fait défiler la liste, les pastilles étaient hors de l'écran et le filtre restait actif.
        liste_en_haut()
        pastilles_au_debut()
        verifier(pastille("Personnes"), "Personnes : le filtre se retire")
    pastilles_au_debut()
    appuyer("Tout", exact=False)
    if pastille("Règles"):
        capture("regles")
        ok("Écran des règles")
        retour()
    # Ménage : ouverture et analyse seulement (aucune suppression).
    if menu_outil("ménage", None) or appuyer("ménage", exact=False):
        time.sleep(4)
        xml = capture("menage")
        verifier("Cleanup" in adb("shell", "dumpsys", "activity", "activities") or len(xml) > 2000, "Écran de ménage")
        retour()
    else:
        info("Écran de ménage", "entrée introuvable dans le menu")
    ouvrir_appli()
    correction_retenue()


def ranger_ailleurs(sujet, categorie):
    """Comme un humain : ouvre le mail, menu ⋮ > « Ranger ce mail ailleurs », choisit la catégorie."""
    pastilles_au_debut()
    if not ouvrir_mail(sujet):
        return False
    fait = appuyer("More options", "Plus d'options") and appuyer("Ranger ce mail ailleurs", exact=False) \
        and appuyer(categorie) and appuyer("Suivant") and appuyer("Ranger")
    time.sleep(2)
    retour()
    liste_en_haut()
    return bool(fait)


def dans_categorie(sujet, categorie):
    """Vrai si le mail est dans la liste quand seule la pastille de cette catégorie est choisie."""
    pastilles_au_debut()
    if not pastille(categorie):
        return None
    time.sleep(2)
    vu = voir_mail(sujet, pages=3) is not None
    liste_en_haut()
    pastille(categorie)
    pastilles_au_debut()
    return vu


def outil_visible(*libelles, pages=6, bas=2150):
    """Fait défiler « Mes outils » jusqu'à une ligne."""
    for _ in range(pages):
        n = chercher(ecran(), *libelles, exact=False)
        if n is not None and centre(n)[1] < bas:
            return n
        defiler(True)
    return None


def correction_retenue():
    """Un mail déplacé change vraiment de pastille, et y revient quand la correction est oubliée."""
    sujet = "Planning des entraînements"
    ouvrir_appli()
    if dans_categorie(sujet, "Colis") is not False:
        info("Correction du tri", "mail déjà dans Colis ou pastille introuvable : essai sans valeur")
        return
    if not ranger_ailleurs(sujet, "Colis"):
        ko("Correction du tri", "« Ranger ce mail ailleurs » n'a pas pu être suivi jusqu'au bout")
        ouvrir_appli()
        return
    verifier(dans_categorie(sujet, "Colis") is True, "Correction du tri : le mail passe dans Colis")
    capture("correction-colis")
    if menu_outil("Outils", "outils-corrections"):
        carte = outil_visible("1 correction retenue")
        verifier(carte is not None, "Correction du tri : notée dans Mes outils")
        capture("outils-tri-qui-apprend")
        if carte is not None:
            toucher(carte)
            appuyer(sujet, exact=False)
            appuyer("Oublier")
            time.sleep(1)
        retour()
    ouvrir_appli()
    verifier(dans_categorie(sujet, "Colis") is False, "Correction oubliée : le mail quitte Colis")


def tri_de_nuit():
    """Écran éteint et en charge : l'IA relit les mails de la catégorie corrigée, puis s'arrête."""
    nom = "IA : tri de nuit pendant la charge"
    ouvrir_appli()
    if not ranger_ailleurs("Planning des entraînements", "Promos"):
        ko(nom, "la correction de départ n'a pas pu être faite")
        ouvrir_appli()
        return
    # Désactiver puis réactiver relance l'attente de 2 minutes avant le premier passage.
    if not menu_outil("Outils") or outil_visible("Tri de nuit activé") is None:
        ko(nom, "réglage « Tri de nuit » introuvable dans Mes outils")
        ouvrir_appli()
        return
    appuyer("Tri de nuit activé", exact=False)
    time.sleep(2)
    verifier(outil_visible("Tri de nuit désactivé") is not None, "Tri de nuit : le bouton change quand on le touche")
    appuyer("Tri de nuit désactivé", exact=False)
    time.sleep(2)
    if outil_visible("Tri de nuit activé") is None:
        ko(nom, "le réglage n'a pas pu être réactivé")
        ouvrir_appli()
        return
    adb("shell", "dumpsys", "battery", "set", "ac", "1")
    adb("logcat", "-c")
    adb("shell", "input", "keyevent", "KEYCODE_SLEEP")
    debut, lignes = time.time(), []
    while time.time() - debut < 900 and not lignes:
        time.sleep(10)
        lignes = [l for l in adb("logcat", "-d", "-s", "MonCourrierIA:I").splitlines() if "mails lus" in l]
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "dumpsys", "battery", "reset")
    detail = lignes[0].split("MonCourrierIA", 1)[-1].strip(" :") if lignes else "aucun passage en 15 min ; journal : " + " / ".join(
        l.split("MonCourrierIA", 1)[-1].strip(" :") for l in adb("logcat", "-d", "-s", "MonCourrierIA:I").splitlines()[-4:])
    lus = re.search(r"(\d+) mails lus", detail)
    verifier(bool(lus) and int(lus.group(1)) > 0, nom, f"{detail} ({int(time.time() - debut)} s)")
    ouvrir_appli()
    if menu_outil("Outils") and outil_visible("Dernier passage") is not None:
        capture("outils-tri-de-nuit")
    ouvrir_appli()


def listes_arnaques():
    """Vrai téléchargement des listes publiques : les deux doivent afficher un nombre de domaines."""
    nom = "Listes publiques d'arnaques téléchargées"
    ouvrir_appli()
    if not menu_outil("Outils", "outils-arnaques"):
        ko(nom, "bouton « Outils » introuvable")
        return
    carte = outil_visible("Listes publiques d'arnaques")
    if carte is None:
        ko(nom, "carte introuvable dans Mes outils")
        retour()
        return
    toucher(carte)
    if appuyer("Mettre à jour maintenant", exact=False):
        fin, vu = time.time() + 120, ""
        while time.time() < fin and vu.count(" domaines, ") < 2:
            time.sleep(4)
            vu = " ".join(textes(ecran()))
        capture("arnaques-listes")
        verifier(vu.count(" domaines, ") >= 2, nom)
    else:
        ko(nom, "bouton « Mettre à jour maintenant » introuvable")
    retour()
    ouvrir_appli()


def zone_lecture():
    global FAUX_COLIS_DE_CONFIANCE
    ouvrir_appli()
    if not ouvrir_mail("Repas de Noël", nom="lecture-mail"):
        ko("Ouvrir un mail", "« Repas de Noël » introuvable")
        return
    xml = ecran()
    verifier(chercher(xml, "Repas", "Noël", exact=False) is not None, "Ouvrir un mail")
    # Ce que l'IA propose doit être là dès l'ouverture, sans rien demander.
    verifier(chercher(xml, "Repéré dans ce mail", "L'IA a lu ce mail", "L'IA lit ce mail", "L'IA n'a pas encore lu", exact=False)
             is not None, "Mail ouvert : la tuile de l'IA s'affiche d'elle-même")
    if appuyer("More options", "Plus d'options", nom="lecture-menu"):
        verifier(present("Me le rappeler plus tard", "Résumer", "Transférer", "Forward"), "Menu d'un mail")
        retour()
    verifier(present("Repas de Noël") and not present("Méfiance avec ce mail", "ressemble beaucoup à une arnaque"),
             "Mail normal : pas d'alerte arnaque")
    retour()
    liste_en_haut()
    # Faux colis : l'alerte dans la liste, dans le mail, ses raisons, puis la liste de confiance qui la retire.
    verifier(voir_mail("Méfiance · Dernier avis") is not None, "Alerte arnaque affichée dans la liste")
    # Le vrai colis doit être dans la liste : sinon l'absence d'alerte ne prouve rien.
    verifier(voir_mail("Votre colis 6A123456789") is not None and voir_mail("Méfiance · Votre colis") is None,
             "Vrais colis : pas d'alerte dans la liste")
    liste_en_haut()
    arnaque_absente_de_a_faire()
    if not ouvrir_mail("paquet bloqué", nom="arnaque-mail"):
        ko("Alerte arnaque", "mail « Dernier avis : paquet bloqué en douane » introuvable")
        return
    verifier(present("ressemble beaucoup à une arnaque"), "Alerte arnaque affichée dans le mail")
    if appuyer("Touche pour savoir pourquoi", exact=False, nom="arnaque-raisons"):
        verifier(present("Il se présente comme Chronopost"), "Alerte arnaque : la raison est expliquée")
        defiler()  # Les boutons des listes sont sous les explications.
        if appuyer("C'est normal, lui faire confiance", exact=False, nom="arnaque-confiance"):
            FAUX_COLIS_DE_CONFIANCE = True
            verifier(present("paquet bloqué") and not present("ressemble beaucoup à une arnaque"),
                     "Liste de confiance : l'alerte disparaît")
        else:
            ko("Liste de confiance : l'alerte disparaît", "bouton introuvable dans la fenêtre")
            retour()
    retour()
    liste_en_haut()
    listes_arnaques()


def ia_activee():
    """Active l'IA depuis la pastille ✨ IA (modèle copié : « Activer » ; sinon téléchargement réel)."""
    # La zone d'avant peut laisser la liste défilée : les pastilles sont tout en haut.
    ouvrir_appli()
    liste_en_haut()
    pastilles_au_debut()
    if not pastille("✨ IA"):
        ko("IA : pastille ✨ IA", "introuvable")
        return False
    xml = capture("ia-dialogue")
    if chercher(xml, "Activer") is not None:
        appuyer("Activer")
        ok("IA activée avec le modèle déjà présent")
        return True
    if chercher(xml, "Télécharger") is not None:
        appuyer("Télécharger")
        debut = time.time()
        while time.time() - debut < 1500:
            liste = adb("shell", "ls", "-l", DOSSIER_APPLI)
            if str(MODELE_TAILLE) in liste and ".part" not in liste:
                break
            time.sleep(15)
        fini = str(MODELE_TAILLE) in adb("shell", "ls", "-l", DOSSIER_APPLI)
        verifier(fini, "IA : téléchargement du modèle depuis l'appli", f"{int(time.time() - debut)} s")
        retour()
        ouvrir_appli()
        return fini
    if chercher(xml, "Tout retrier", "Désactiver") is not None:
        appuyer("OK")
        ok("IA déjà active")
        return True
    ko("IA : activation", "dialogue inattendu")
    retour()
    return False


def zone_ia():
    if not ia_activee():
        return
    assistant_pendant_lecture()
    debut = time.time()
    while time.time() - debut < 900:
        if "réponses" in adb("logcat", "-d", "-s", "MonCourrierIA:I"):
            break
        time.sleep(10)
    journal = adb("logcat", "-d", "-s", "MonCourrierIA:I", "litert:W", "native:W")
    with open(os.path.join(OUT, "ia-journal.txt"), "w", encoding="utf-8") as f:
        f.write(journal)
    verifier("réponses" in journal, "IA : tri des mails par Gemma", f"{int(time.time() - debut)} s")
    capture("liste-apres-tri-ia")
    tri_repris_en_direct()
    tri_de_nuit()
    registre_ia()
    mesures_ia()
    modele_au_travail()
    ouvrir_appli()
    if appuyer("Repas de Noël", exact=False):
        time.sleep(3)
        if appuyer("Résumer", "✨ Résumer"):
            debut = time.time()
            fini = attendre("écrit sur ton téléphone", "pas réussi", delai=600)
            xml = capture("resume-mail")
            verifier(fini and chercher(xml, "pas réussi", exact=False) is None, "IA : résumé d'un mail",
                     f"{int(time.time() - debut)} s")
            appuyer("Fermer")
        else:
            ko("IA : résumé d'un mail", "bouton « Résumer » absent du mail")
        retour()
    brouillon_dans_mon_style()
    aide_a_l_ecriture()


def aide_a_l_ecriture():
    """« Écrire avec l'IA » : un mail entier à partir d'une idée, puis la relecture de ce mail."""
    nom = "IA : écrire un mail à partir d'une idée"
    ouvrir_appli()
    # « Rédiger » : le bouton rond de la liste Classique ; « Écrire » dans les deux autres thèmes.
    if not appuyer("Écrire", "Rédiger") or not (time.sleep(3) or appuyer("Écrire avec l'IA")):
        ko(nom, "bouton « Écrire avec l'IA » introuvable")
        return
    time.sleep(2)
    saisir("demander au plombier un devis pour une fuite sous evier")
    if not appuyer("Écrire"):
        ko(nom, "fenêtre de l'idée absente")
        return
    fini = attendre("écrit sur ton téléphone", "pas réussi", delai=600)
    capture("ia-ecrire-idee")
    accepte = fini and not present("pas réussi") and appuyer("Mettre dans le mail")
    time.sleep(2)
    capture("ia-ecrire-idee-posee")
    verifier(accepte and present("devis"), nom)
    # L'IA imite le style des mails à Maman (« Hello », « Bizz ») : pas pour un plombier.
    verifier(accepte and not present("Bizz", "Hello"), nom + " : ton adapté à un professionnel")
    corps = next((n for n in noeuds(ecran()) if n.get("resource-id", "").endswith("/message_content")), None)
    if corps is not None:
        toucher(corps)
        adb("shell", "input", "keycombination", "113", "29")  # Ctrl+A : le texte tapé remplace tout
        taper("Bonjour, je vous est envoyer les photo hier. Merci de me repondre.")
        time.sleep(1)
    nom = "IA : corriger les fautes"
    if not appuyer("Écrire avec l'IA") or not (time.sleep(2) or appuyer("Corriger les fautes")):
        ko(nom, "choix « Corriger les fautes » introuvable")
    else:
        fini = attendre("écrit sur ton téléphone", "pas réussi", delai=600)
        capture("ia-corriger")
        verifier(fini and present("ai envoyé") and present("photos") and present("répondre"), nom)
        appuyer("Remplacer mon texte")
        time.sleep(1)
        verifier(present("ai envoyé"), nom + " : texte remplacé")
        if appuyer("Écrire avec l'IA") and not time.sleep(2) and appuyer("Remettre mon texte d'avant"):
            time.sleep(1)
            verifier(present("est envoyer"), nom + " : texte d'avant remis")
        else:
            ko(nom + " : texte d'avant remis", "choix introuvable")
    ouvrir_appli()


def modele_au_travail():
    """Le modèle lit le mail ouvert, imagine des réponses propres à ce mail, puis écrit le bilan du menu."""
    ouvrir_appli()
    if not ouvrir_mail("Repas de Noël"):
        ko("IA : lecture du mail ouvert", "« Repas de Noël » introuvable")
        return
    debut = time.time()
    lu = attendre("L'IA a lu ce mail", delai=400)
    capture("ia-mail-lu")
    verifier(lu, "IA : lecture du mail ouvert", f"{int(time.time() - debut)} s")
    # Les phrases toutes prêtes du secours ne doivent plus servir quand le modèle a lu le mail.
    verifier(lu and not present("réponse à relire", "avec un mot gentil"), "IA : réponses imaginées pour ce mail")
    if appuyer("En parler avec l'Assistant"):
        time.sleep(3)
        capture("ia-parler-du-mail")
        verifier(present("Repas de Noël"), "Mail : « En parler » ouvre l'Assistant sur ce mail")
        ouvrir_appli()
    else:
        ko("Mail : « En parler » ouvre l'Assistant sur ce mail", "bouton introuvable")
        retour()
    ouvrir_appli()
    debut = time.time()
    ecrit = False
    while not ecrit and time.time() - debut < 600:
        ecrit = "bilan écrit" in adb("logcat", "-d", "-s", "MonCourrierBilan:I")
        time.sleep(5)
    # Une nouvelle chose à faire retire le texte le temps que l'IA le réécrive, écran non touché : lui en laisser le temps.
    ouvrir_menu()
    while not present("Écrit par l'IA") and time.time() - debut < 600:
        retour()
        time.sleep(45)
        ouvrir_menu()
    capture("ia-menu-bilan")
    verifier(ecrit and present("Écrit par l'IA"), "IA : bilan du menu écrit par le modèle", f"{int(time.time() - debut)} s")
    retour()


def brouillon_dans_mon_style():
    """Les mails envoyés de la démo à Maman disent « Hello » et « Bizz », elle écrit « Coucou » et « Bisous »."""
    nom = "IA : brouillon dans le style des mails envoyés"
    ouvrir_appli()
    if not ouvrir_mail("Repas de Noël") or not appuyer("Répondre avec l'IA", exact=False):
        ko(nom, "bouton « Répondre avec l'IA » introuvable")
        return
    time.sleep(2)
    if not appuyer("Dire oui, accepter"):
        ko(nom, "liste des idées absente")
        return
    debut = time.time()
    texte = ""
    while time.time() - debut < 600:
        textes = [n.get("text") or "" for n in noeuds(ecran())]
        texte = next((t for t in textes if t.startswith("✍️") or "pas réussi" in t), "")
        if "pas réussi" in texte or (texte and "▌" not in texte):
            break
        time.sleep(5)
    capture("brouillon-mon-style")
    duree = f"{int(time.time() - debut)} s : {texte[:400]!r}"
    verifier("dont 2 à Maman" in texte, nom + " : mails envoyés lus", duree)
    verifier("hello" in texte.lower() and "bizz" in texte.lower(), nom + " : ses mots repris", duree)
    verifier("tiroir" not in texte and "pain" not in texte, nom + " : aucun fait repris des anciens mails", duree)
    appuyer("Fermer")
    retour()


def ouvrir_assistant():
    """Bouton flottant de la boîte, sinon entrée du menu ; vérifie que l'écran s'ouvre vraiment."""
    # La pastille défile avec les mails : une étape précédente a pu laisser la liste plus bas.
    if chercher(ecran(), "✨ Assistant") is None:
        liste_en_haut()
    if not appuyer("✨ Assistant") and not menu_outil("Assistant"):
        return False
    time.sleep(3)
    return "AssistantActivity" in activite()


def assistant_pendant_lecture():
    """Plantage vu par Alexis (23 déc. 2026) à l'ouverture de l'assistant. Le mail de démo fr-21 a un emoji pile à
    l'endroit où l'appli coupe l'objet et le texte : une moitié d'emoji donnée au moteur de l'IA arrête l'appli."""
    nom = "Assistant ouvert 12 fois pendant que l'IA lit"
    ouvrir_appli()
    bouton = chercher(ecran(), "✨ Assistant")
    if bouton is None:
        ko(nom, "bouton « ✨ Assistant » introuvable")
        return
    depart = adb("shell", "pidof", PKG).strip()
    for essai in range(12):
        time.sleep(5 + essai % 4 * 1.7)  # l'IA reprend sa lecture après 5 s sans toucher l'écran
        toucher(bouton)
        time.sleep(0.5 + essai % 3)
        if adb("shell", "pidof", PKG).strip() != depart:
            capture("assistant-plante")
            ko(nom, f"l'appli s'est arrêtée à l'ouverture {essai + 1}")
            ouvrir_appli()
            return
        if "AssistantActivity" not in activite():
            capture("assistant-pas-ouvert")
            ko(nom, f"l'écran ne s'est pas ouvert à l'essai {essai + 1}")
            ouvrir_appli()
            return
        retour()
        if "AssistantActivity" in activite():  # le premier retour peut seulement fermer le clavier
            retour()
    lu = "réponses" in adb("logcat", "-d", "-s", "MonCourrierIA:I")
    ok(nom, "même processus du début à la fin" + ("" if lu else " (lecture encore en cours)"))


def tri_repris_en_direct():
    """« IA en direct » ouvert depuis l'assistant : le tri doit reprendre (il restait « En pause » sans fin)."""
    nom = "IA : le tri reprend dans « IA en direct » ouvert depuis l'assistant"
    ouvrir_appli()
    if not ouvrir_assistant() or not appuyer("👁 IA en direct", "IA en direct"):
        ko(nom, "écran introuvable")
        return
    # Relevé dès l'ouverture : sans mail en attente, l'essai ne prouve rien et le dit.
    debut, xml, attente = time.time(), ecran(), False
    # Émulateur lent : 70 à 220 s d'habitude, et le tri avançait encore à 247 s. Il doit toujours aller au bout.
    while time.time() - debut < 480:
        attente = attente or chercher(xml, "En pause") is not None or chercher(xml, "Lecture de", exact=False) is not None \
            or chercher(xml, "Chargement du modèle", exact=False) is not None \
            or chercher(xml, "L'IA écrit ses réponses") is not None
        if chercher(xml, "Rien à trier", exact=False) is not None:
            break
        time.sleep(3)
        xml = ecran()
    capture("ia-en-direct-depuis-assistant")
    fini = chercher(xml, "Rien à trier", exact=False) is not None
    if fini and not attente:
        info(nom, "plus aucun mail en attente à l'ouverture : reprise non prouvée")
    else:
        verifier(fini, nom, f"{int(time.time() - debut)} s")
    retour()
    retour()


def registre_ia():
    """Le registre dit ce que l'IA a lu (vrais mails, vraie catégorie) et son passage pendant la charge."""
    nom = "IA : registre"
    if not menu_outil("Registre", "registre-ia"):
        ko(nom, "entrée « Registre » absente du menu")
        return
    time.sleep(2)
    xml = capture("registre-ia")
    verifier(chercher(xml, "mails triés", exact=False) is not None, nom + " : bilan du jour")
    verifier(outil_visible("Passage pendant la charge") is not None, nom + " : passage pendant la charge noté")
    ouvrir_appli()
    if not menu_outil("Registre") or not appuyer("Lu et compris"):
        ko(nom, "filtre « Lu et compris » introuvable")
        return
    seance = outil_visible("lus et rangés", "lu et rangé")
    if seance is None:
        ko(nom, "aucune séance de tri dans le registre")
        return
    toucher(seance)
    time.sleep(2)
    xml = capture("registre-ia-seance")
    lignes = [n.get("text") or "" for n in noeuds(xml) if "→" in (n.get("text") or "")]
    verifier(any(re.search(r" : .+\n?.*→ .+ › ", l, re.S) for l in lignes), nom + " : chaque mail avec la place choisie",
             " / ".join(lignes[:3]))
    if appuyer("Comment ça marche"):
        time.sleep(2)
        xml = capture("registre-ia-fonctionnement")
        verifier(chercher(xml, "En ce moment", exact=False) is not None, nom + " : fonctionnement expliqué")
    ouvrir_appli()


def mesures_ia():
    """L'outil de mesure va au bout et donne de vrais chiffres (ceux de l'émulateur, sans rapport avec un téléphone)."""
    nom = "IA : mesures"
    if not menu_outil("Registre") or not appuyer("Mesures"):
        ko(nom, "onglet « Mesures » introuvable")
        return
    if not appuyer("Mesurer maintenant"):
        ko(nom, "bouton « Mesurer maintenant » introuvable")
        return
    debut = time.time()
    fini = attendre("Dernière mesure", "La mesure a échoué", "Mesure arrêtée", delai=420)
    xml = capture("mesures-ia")
    lus = " | ".join(textes(xml))
    vitesse = re.search(r"puis (\d+) caractères par seconde", lus)
    verifier(bool(fini and vitesse and int(vitesse.group(1)) > 0), nom + " : chargement et vitesse mesurés",
             f"{int(time.time() - debut)} s ; {lus[:400]}")
    defiler(True)
    capture("mesures-ia-suite")
    ouvrir_appli()


def autotest(demande="#autotest", nom="Assistant : 20 questions pièges"):
    """20 questions variées, mal écrites ou pièges, notées par l'appli elle-même (AssistantSelfTest)."""
    if champ_saisie() is None:
        ko(nom, "champ de saisie absent")
        return
    saisir(demande)
    appuyer("Envoyer")
    fichier = f"{DOSSIER_APPLI}/autotest.txt"
    debut, contenu = time.time(), ""
    while time.time() - debut < 5400:
        contenu = adb("shell", "cat", fichier)
        if "Autotest terminé" in contenu:
            break
        if time.time() - debut > 120 and "No such file" in contenu:
            info(nom, "pas encore dans cette version de l'appli")
            return
        time.sleep(30)
    with open(os.path.join(OUT, "autotest.txt"), "w", encoding="utf-8") as f:
        f.write(contenu)
    resultat = next((l for l in contenu.splitlines() if l.startswith("Résultat")), "")
    capture("autotest")
    notes = re.search(r"(\d+)/(\d+)", resultat)
    # Chiffres exacts : une seule réponse fausse suffit à échouer. Le grand autotest garde sa tolérance.
    faux = "chiffres" in demande and not (notes and notes.group(1) == notes.group(2))
    verifier("Autotest terminé" in contenu and "échec" not in resultat.lower() and not faux, nom,
             resultat or f"inachevé après {int(time.time() - debut)} s")


def zone_chiffres():
    """Sommes, sources, montants (Alexis, 31 déc. 2026 : « 36 » pour une somme de salaires). Bonnes réponses connues."""
    ouvrir_appli()
    if not ouvrir_assistant():
        ko("Assistant : chiffres exacts", "bouton « ✨ Assistant » introuvable")
        return
    autotest("#autotest chiffres", "Assistant : chiffres exacts")
    retour()


def zone_pieces_jointes_assistant():
    """Demande d'Alexis (21 déc. 2026) : l'assistant fouille le CONTENU des pièces jointes. « juin 2006 » n'est écrit
    que dans deux fichiers (un PDF et un Word), jamais dans leur nom ni dans le mail."""
    def demander(phrase, nom):
        if not (saisir(phrase) and appuyer("Envoyer")):
            ko(f"Assistant : « {phrase} »", "impossible d'écrire à l'assistant")
            return ""
        time.sleep(2)
        attendre(absent="J'écris ma réponse", delai=180)
        time.sleep(2)
        return capture(nom)

    xml = demander("Cherche juin 2006 dans les pieces jointes", "assistant-pieces-jointes")
    absents = [f for f in ("Certificat_scolarite.pdf", "Attestation.docx") if chercher(xml, f, exact=False) is None]
    verifier(xml and not absents, "Assistant : contenu des pièces jointes", f"manque : {', '.join(absents)}" if absents else "PDF et Word trouvés")
    verifier(xml and chercher(xml, "Billet_TGV", exact=False) is None, "Assistant : pas de fichier sans rapport")
    appuyer("＋ Nouvelle", "Nouvelle")
    time.sleep(1)
    demander("Cherche juin 2006 dans les pieces jointes", "assistant-pj-avant-relance")
    xml = demander("comment ca tu peux pas fouiller en piece jointe", "assistant-pj-relance")
    verifier(xml and chercher(xml, "Certificat_scolarite.pdf", exact=False) is not None and
             chercher(xml, "ne peux pas acc", exact=False) is None, "Assistant : reprend la recherche précédente")
    if appuyer("Certificat_scolarite.pdf", exact=False):
        adb("logcat", "-c")
        appuyer("Visionneuse du banc", exact=False)
        appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
        time.sleep(6)
        capture("assistant-pj-ouverte")
        retour()
    if chercher(ecran(), "Écris à l'assistant", exact=False) is None:
        ouvrir_appli()
        ouvrir_assistant()
    appuyer("＋ Nouvelle", "Nouvelle")


def conversation_assistant():
    """Demande d'Alexis (23 déc. 2026) : « Combien j'ai de mail de X ? » restait sans réponse. Le modèle comprend la
    question, l'appli cherche dans tous les mails, le modèle répond."""
    for phrase, attendus, nom in (
        ("Combien j'ai de mail de Maman ?", ("Trouvé : ",), "assistant-mails-de"),
        ("Et de Decathlon ?", ("Trouvé : ",), "assistant-mails-de-suite"),
        ("combien font 45,90 + 12,50 ?", ("58,4",), "assistant-calcul"),
        ("Raconte moi une histoire de dix phrases sur un facteur", (), "assistant-long"),
    ):
        appuyer("＋ Nouvelle", "Nouvelle") if nom != "assistant-mails-de-suite" else None
        time.sleep(1)
        if not (saisir(phrase) and appuyer("Envoyer")):
            ko(f"Assistant : « {phrase} »", "impossible d'écrire à l'assistant")
            continue
        debut = time.time()
        time.sleep(2)
        attendre(absent="J'écris ma réponse", delai=600)
        xml = capture(nom)
        absents = [t for t in attendus if chercher(xml, t, exact=False) is None]
        verifier(xml and not absents, f"Assistant : « {phrase} »", f"{int(time.time() - debut)} s")
        if nom == "assistant-long":
            # Alexis (23 déc. 2026) : l'écran semblait bridé alors que le modèle développe.
            plus_long = max((len(t) for t in textes(xml) if not t.startswith("Bonjour ! Je tourne")), default=0)
            verifier(plus_long > 350, "Assistant : une longue réponse s'affiche en entier", f"{plus_long} caractères")
    appuyer("＋ Nouvelle", "Nouvelle")


def aides_assistant():
    """Demande d'Alexis (1er janv. 2027) : l'appli fait ce que l'IA fait mal (retenir, compter, dater, relire le passé)."""
    def demander(phrase, nom, attendus, delai, neuve=True):
        if neuve:
            appuyer("＋ Nouvelle", "Nouvelle")
            time.sleep(1)
        if not (saisir(phrase) and appuyer("Envoyer")):
            ko(f"Aides : « {phrase} »", "impossible d'écrire à l'assistant")
            return
        debut = time.time()
        time.sleep(1)
        attendre(absent="J'écris ma réponse", delai=delai)
        duree = int(time.time() - debut)
        xml = capture(nom)
        absents = [t for t in attendus if chercher(xml, t, exact=False) is None]
        verifier(xml and not absents, f"Aides : « {phrase} »", f"{duree} s" + (f", manque : {', '.join(absents)}" if absents else ""))

    demander("Retiens que ma soeur est Camille Roux", "aide-retiens", ("Retenir : ma soeur est Camille Roux",), 20)
    demander("Que sais-tu de moi ?", "aide-connu", ("ma soeur est Camille Roux",), 20)
    demander("combien de mails non lus ?", "aide-compter", ("Trouvé : ",), 20)
    demander("ouvre le journal", "aide-ouvrir", ("Journal des actions",), 20)
    demander("combien font 20 + 22 ?", "aide-calcul", ("= 42",), 20)
    demander("Maman veut quoi pour Noel ?", "aide-question", (), 600)
    # La même question, sans relancer l'IA.
    demander("Maman veut quoi pour Noel ?", "aide-gardee", ("Réponse trouvée à", "Refais"), 30)
    demander("On avait parle de quoi pour Noel ?", "aide-passe", ("Repas de No",), 30)
    demander("mardi prochain on est le combien ?", "aide-date", ("Mardi prochain, c",), 30)
    if appuyer("🧠 Ce que je sais", "Ce que je sais", exact=False):
        xml = capture("aide-carnet")
        verifier(chercher(xml, "Camille Roux", exact=False) is not None, "Aides : carnet affiché")
        appuyer("Fermer")
    demander("Oublie que ma soeur est Camille Roux", "aide-oublie", ("Oublié : ma soeur",), 20)
    appuyer("＋ Nouvelle", "Nouvelle")


def zone_assistant():
    ouvrir_appli()
    if not ouvrir_assistant():
        ko("Assistant : ouverture", "bouton « ✨ Assistant » introuvable")
        return
    time.sleep(2)
    capture("assistant")
    ok("Assistant : ouverture")
    zone_pieces_jointes_assistant()
    conversation_assistant()
    aides_assistant()
    if appuyer("Propose-moi des filtres", exact=False):
        debut = time.time()
        fini = attendre(absent="J'écris ma réponse", delai=600)
        xml = capture("assistant-filtres")
        verifier(fini and len(xml) > 3000, "Assistant : propose des filtres", f"{int(time.time() - debut)} s")
    if saisir("Supprime les promos") and appuyer("Envoyer"):
        debut = time.time()
        attendre(absent="J'écris ma réponse", delai=600)
        xml = capture("assistant-suppression")
        if chercher(xml, "Supprimer") is not None:
            appuyer("Supprimer")
            time.sleep(2)
            ok("Assistant : demande de suppression", f"{int(time.time() - debut)} s")
            # Exigence : toute suppression va dans la corbeille d'attente et se restaure.
            retour()
            ouvrir_appli()
            liste_en_haut()  # les pastilles défilent avec la liste
            if pastille("À supprimer"):
                capture("corbeille-attente")
                verifier(appuyer("Tout restaurer", nom="corbeille-restauree"), "Corbeille d'attente : tout restaurer")
            else:
                capture("corbeille-sans-pastille")
                ko("Corbeille d'attente", "pastille « À supprimer » absente après la suppression")
            ouvrir_assistant()
        else:
            info("Assistant : demande de suppression", "pas de bouton Supprimer proposé")
    if appuyer("📜 Journal", "Journal", nom="assistant-journal"):
        ok("Assistant : journal des actions")
        retour()
    if NUIT or "autotest" in ZONES:
        appuyer("＋ Nouvelle", "Nouvelle")
        autotest()
    retour()


# Phrase tapée → sujets qui doivent sortir, sujets qui ne doivent pas sortir (mails français du compte de test).
RECHERCHES = [
    ("la facture free de novembre", ["Votre facture Free Mobile de novembre"], ["Soldes d'hiver", "Repas de Noël"]),
    ("colis", ["Votre colis 6A123456789 arrive demain"], ["Repas de Noël", "Soldes d'hiver"]),
    ("mails de maman", ["Repas de Noël"], ["Vente flash", "Vous avez 3 nouvelles invitations"]),
    ("photos de la rando", ["Photos de la randonnée"], ["Votre facture Free Mobile"]),
    ("fete de l'ecole", ["Programme de la fête de fin d'année"], ["Repas de Noël"]),
    ("paiement leboncoin", ["Reçu de votre paiement à Leboncoin"], ["Planning des entraînements"]),
    # Ticket 25 : un mot courant tapé seul ne donnait rien, ou toute la boîte.
    ("retrouve", ["Repas de Noël"], ["Votre facture Free Mobile", "Soldes d'hiver"]),
]


def resultats_recherche(xml):
    """Textes affichés sous la case de recherche (les résultats), sans la case elle-même."""
    tous = noeuds(xml)
    case = next((n for n in tous if n.get("class") == "android.widget.EditText"), None)
    bas = 0
    if case is not None:
        bas = int(re.findall(r"\d+", case.get("bounds"))[3])
    sortie = []
    for n in tous:
        t = (n.get("text") or "").strip()
        if not t or n.get("class") == "android.widget.EditText":
            continue
        if int(re.findall(r"\d+", n.get("bounds"))[1]) >= bas:
            sortie.append(t)
    return sortie


def recherche_modifiee():
    """Quand on change la recherche, les nouveaux résultats se lisent depuis le haut (ticket n° 5) : la liste restait
    calée sur le premier mail de la recherche précédente, et les meilleurs résultats étaient cachés au-dessus."""
    nom = "Recherche modifiée : résultats affichés depuis le haut"
    plus_recent = "Toutes les photos des vacances" if COMPTE_EXISTANT else "Reçu de votre paiement à Leboncoin"
    saisir("non lus chronopost", vider=True)
    time.sleep(2)
    avant = resultats_recherche(capture("recherche-avant-modification"))
    # Efface « chronopost » lettre par lettre : tous les mails non lus reviennent, les plus récents d'abord.
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    for _ in range(len(" chronopost")):
        adb("shell", "input", "keyevent", "67")
    time.sleep(3)
    xml = capture("recherche-modifiee")
    case = next((n for n in noeuds(xml) if n.get("class") == "android.widget.EditText"), None)
    if case is None or (case.get("text") or "").strip() != "non lus" or not any("Votre colis a été livré" in t for t in avant):
        ko(nom, "défaut du banc : la recherche de départ n'a pas été tapée ou effacée correctement")
        return
    verifier(any(plus_recent in t for t in resultats_recherche(xml)), nom, f"« {plus_recent} » visible sans remonter")


# Vrai dès que le test de lecture a mis le faux Chronopost dans la liste de confiance : il n'est alors plus suspect,
# et l'appli a raison de montrer ses frais de douane dans « À faire ».
FAUX_COLIS_DE_CONFIANCE = False


# Première ligne de l'écran « À faire » une fois les mails lus, qu'il y ait quelque chose à faire ou non. Les cartes
# de l'IA passent avant les factures : leur titre peut être sous le bas de l'écran, il ne faut pas l'attendre.
A_FAIRE_LU = "repéré dans ta boîte de réception"
# « Rappel mer. 13 sept. 2028 à 9h00 », sans confondre avec un objet de mail comme « Rappel de votre rendez-vous ».
RAPPEL_POSE = r"Rappel \w+\.? \d"
# En bas de la liste, la dernière ligne reste sous 2150 ; la barre de navigation commence à 2337.
A_FAIRE_BAS = 2300


def bouton_de_carte(titre, bouton, pages=26):
    """Descend dans « À faire » jusqu'à la carte « titre » et rend son bouton. Les cartes de l'IA, plus haut, ont
    aussi un « C'est fait » : seul compte le premier bouton placé sous le titre. « bouton » est un motif."""
    for _ in range(pages):
        xml = ecran()
        carte = chercher(xml, titre)
        if carte is not None:
            haut = centre(carte)[1]
            sous = [n for n in noeuds(xml) if re.search(bouton, n.get("text") or "") and haut < centre(n)[1] < A_FAIRE_BAS]
            if sous:
                return min(sous, key=lambda n: centre(n)[1])
        adb("shell", "input", "swipe", "540", "1500", "540", "1000", "400")
        time.sleep(1)
    log(f"[absent] « {bouton} » sous « {titre} »")
    return None


def toucher_carte(titre, bouton):
    n = bouton_de_carte(titre, bouton)
    if n is None:
        return False
    log(f"[appui] {n.get('text')} (carte {titre})")
    toucher(n)
    time.sleep(1)
    return True


def liste_a_faire(nom):
    """Tous les textes de l'écran « À faire », lus en faisant défiler jusqu'en bas, puis retour en haut."""
    xml = capture(nom)
    lus, page, pages = textes(xml), textes(xml), 0
    while pages < 16:
        defiler()
        pages += 1
        suite = textes(ecran())
        if suite == page:
            break
        lus, page = lus + suite, suite
    for _ in range(pages):
        defiler(bas=False)
    return " | ".join(lus)


def arnaque_absente_de_a_faire():
    """Tant que personne ne lui fait confiance, la fausse demande d'argent n'est jamais une chose à payer."""
    nom = "À faire : le mail suspect est écarté"
    if not menu_outil("À faire", None):
        ko(nom, "bouton « À faire » introuvable dans le menu")
        return
    fini = attendre(A_FAIRE_LU, delai=60)
    tous = liste_a_faire("a-faire-sans-arnaque")
    verifier(fini and "Garage du Port" in tous and "Chronopost" not in tous, nom)
    retour()
    ouvrir_appli()


def a_faire():
    """« À faire » : la facture et le rendez-vous du compte de test y sont, pas la facture prélevée ni les promos."""
    if not menu_outil("À faire", None):
        ko("À faire", "bouton « À faire » introuvable dans le menu")
        return
    fini = attendre(A_FAIRE_LU, delai=60)
    tous = liste_a_faire("a-faire")
    manque = [m for m in ("Garage du Port", "186,40", "15 septembre", "Cabinet dentaire", "21 septembre", "14h30") if m not in tous]
    intrus = [i for i in ("EDF", "PayPal", "Soldes d'hiver", "Vente flash") if i in tous]
    if not FAUX_COLIS_DE_CONFIANCE and "Chronopost" in tous:
        intrus.append("Chronopost")
    verifier(fini and not manque and not intrus, "À faire : facture et rendez-vous repérés",
             (f"manque : {', '.join(manque)}" if manque else "") + (f" ; en trop : {', '.join(intrus)}" if intrus else ""))
    if toucher_carte("Garage du Port", "Me le rappeler"):
        verifier(bouton_de_carte("Garage du Port", RAPPEL_POSE) is not None, "À faire : rappel posé")
        capture("a-faire-rappel")
        toucher_carte("Garage du Port", RAPPEL_POSE)
    else:
        ko("À faire : rappel posé", "aucun rappel proposé sous la facture du garage")
    if toucher_carte("Garage du Port", "C'est fait"):
        liste_en_haut(24)
        reste = liste_a_faire("a-faire-facture-faite")
        verifier("186,40" not in reste, "À faire : « C'est fait » retire la facture")
        nom = "À faire : remettre ce qui est fait"
        fait = outil_visible("Garage du Port : ", pages=26, bas=A_FAIRE_BAS)
        if fait is None:
            ko(nom, "la facture n'est pas dans « Déjà fait »")
        else:
            capture("a-faire-deja-fait")
            toucher(fait)
            liste_en_haut(24)
            verifier("186,40" in liste_a_faire("a-faire-facture-remise"), nom)
    else:
        ko("À faire : « C'est fait » retire la facture", "bouton introuvable sous la facture du garage")
    retour()
    ouvrir_appli()


def jour_du_rendez_vous(mails, aujourdhui):
    """« Demain », ou « Aujourd'hui » si minuit est passé depuis que la boîte de test a été remplie (ticket 36)."""
    demain = aujourdhui + timedelta(days=1)
    ecrits = [int(m[1]) for m in (re.search(rb"confirm\S+ le (\d+) \S+ \d{4} \S+ 14h30", o) for o in mails) if m]
    if ecrits and demain.day not in ecrits and aujourdhui.day in ecrits:
        return "Aujourd'hui"
    return "Demain"


def mails_du_rendez_vous():
    """Le mail du médecin tel qu'il est sur le serveur de test (banc continu seulement)."""
    if not COMPTE_EXISTANT:
        return []
    try:
        with imaplib.IMAP4("127.0.0.1", 3143, timeout=20) as imap:
            imap.login("testeur", "banc")
            imap.select("INBOX", readonly=True)
            numeros = imap.search(None, "SUBJECT", '"Confirmation de votre rendez-vous"')[1][0].split()
            return [imap.fetch(n, "(BODY.PEEK[])")[1][0][1] for n in numeros]
    except (OSError, imaplib.IMAP4.error) as e:
        log(f"[jour j] boîte de test : {e!r}")
        return []


def jour_j_et_contrats():
    """« À faire » montre seul le rendez-vous de demain, avec son adresse et ses papiers, et les contrats à surveiller.
    Les mails fr-23 à fr-28 du compte de test ont des dates calculées à partir d'aujourd'hui."""
    if not menu_outil("À faire", None):
        ko("Le jour J", "bouton « À faire » introuvable dans le menu")
        return
    attendre("Le jour J", delai=60)
    jour = jour_du_rendez_vous(mails_du_rendez_vous(), date.today())
    tous = liste_a_faire("jour-j")
    manque = [m for m in (f"{jour} à 14 h 30", "12 rue des Lilas", "carte Vitale", "carte de mutuelle") if m not in tous]
    verifier(not manque, "Le jour J : heure, adresse et papiers du rendez-vous", f"manque : {', '.join(manque)}" if manque else "")
    manque = [m for m in ("Cinoche", "11,99", "Assurances du Large", "412,80", "Pour résilier, écris avant le",
                          "De 29,99 € à 34,99 €") if m not in tous]
    verifier(not manque, "Contrats : essai, renouvellement et hausse de prix", f"manque : {', '.join(manque)}" if manque else "")
    if appuyer("Y aller"):
        time.sleep(4)
        capture("jour-j-plan")
        retour()
    liste_en_haut(24)
    if voir_mail("Ton essai gratuit chez Cinoche", pages=16) is not None and appuyer("Je garde"):
        time.sleep(3)
        capture("contrat-garde")
        ok("Contrats : « Je garde » se touche")
    retour()
    ouvrir_appli()
    # Entre 20 h et 9 h, les contrats attendent le matin : l'absence n'est pas un défaut.
    vue = "contrats à surveiller" in adb("shell", "dumpsys", "notification", "--noredact")
    info("Notification : Gardien des contrats", "vue" if vue else "absente au moment du passage")
    adb("shell", "cmd", "statusbar", "expand-notifications")
    time.sleep(3)
    capture("notifications-ia")
    adb("shell", "cmd", "statusbar", "collapse")


def code_en_un_geste():
    """Un vrai mail de code arrive pendant que l'appli est fermée : la notification le montre, « Copier » le copie."""
    nom = "Le code en un geste"
    msg = EmailMessage()
    msg["From"], msg["To"] = "Portail Exemple <securite@portail.example>", "testeur@banc.test"
    msg["Subject"], msg["Date"] = "Votre code de connexion", formatdate(localtime=True)
    msg.set_content("Bonjour,\n\nVotre code de vérification est 735204. Il est valable 10 minutes.\nNe le communiquez à personne.\n")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    try:
        with smtplib.SMTP("127.0.0.1", 3025, timeout=30) as smtp:
            smtp.send_message(msg)
    except (OSError, smtplib.SMTPException) as e:
        info(nom, f"défaut du banc : mail non envoyé, {e!r}")
        ouvrir_appli()
        return
    debut, notes = time.time(), ""
    while time.time() - debut < 480 and "735 204" not in notes:
        time.sleep(15)
        notes = adb("shell", "dumpsys", "notification", "--noredact", timeout=60)
    adb("shell", "cmd", "statusbar", "expand-notifications")
    time.sleep(3)
    capture("code-notification")
    verifier("735 204" in notes, f"{nom} : le code est dans la notification", f"attente {int(time.time() - debut)} s")
    if "735 204" in notes:
        verifier("Copier 735 204" in notes, f"{nom} : la notification a son bouton « Copier »")
        touche = appuyer("Copier 735 204", exact=False)
        time.sleep(2)
        adb("shell", "cmd", "statusbar", "collapse")
        ouvrir_appli()
        if not touche:
            info(f"{nom} : copie", "bouton replié dans le volet, non touché")
        elif menu_outil("Chercher", None):
            time.sleep(2)
            champ = champ_saisie()
            if champ is not None:
                toucher(champ)
                adb("shell", "input", "keyevent", "KEYCODE_PASTE")
                time.sleep(2)
                verifier("735204" in capture("code-colle"), f"{nom} : le code copié se colle")
            retour(2)
    adb("shell", "cmd", "statusbar", "collapse")
    ouvrir_appli()


def dossiers_de_vie():
    """Les dossiers se remplissent seuls : la voiture et la santé du compte de test, avec leurs mails."""
    if not menu_outil("Outils", "outils"):
        ko("Dossiers de ta vie", "bouton « Outils » introuvable")
        return
    carte = outil_visible("Les dossiers de ta vie", pages=8)
    if carte is None:
        ko("Dossiers de ta vie", "carte introuvable dans « Mes outils »")
        retour()
        return
    toucher(carte)
    fini = attendre("Voiture", delai=90)
    xml = capture("dossiers")
    verifier(fini and "Santé" in xml, "Dossiers : voiture et santé remplis seuls")
    if appuyer("Voiture", exact=False):
        time.sleep(3)
        xml = capture("dossier-voiture")
        verifier("Garage du Port" in xml, "Dossiers : la facture du garage est dans Voiture")
        retour()
    retour(2)
    ouvrir_appli()


def tiroirs_de_l_ia():
    """Un bulletin joint est dans « Salaires » avec son net, avant même que l'IA ait lu le mail ; on peut le déplacer."""
    def salaires():
        if not menu_outil("Outils", "outils"):
            return None
        carte = outil_visible("Les tiroirs de l'IA", pages=8)
        if carte is None:
            return None
        toucher(carte)
        return attendre("Salaires", delai=20)

    # Les fichiers sont lus à l'avance, un peu après l'ouverture de l'appli : on revient voir.
    trouve = None
    for _ in range(4):
        trouve = salaires()
        if trouve:
            break
        capture("tiroirs-attente")
        retour(2)
        ouvrir_appli()
        time.sleep(15)
    if not trouve:
        ko("Tiroirs de l'IA", "le tiroir « Salaires » n'apparaît pas")
        return
    xml = capture("tiroirs").replace("\u202f", " ").replace("\u00a0", " ")
    verifier("870,06" in xml, "Tiroirs : le net du bulletin joint est dans « Salaires »")
    if appuyer("Salaires", exact=False):
        time.sleep(3)
        xml = capture("tiroir-salaires")
        verifier("Ouvrir le document" in xml, "Tiroirs : le bulletin s'ouvre depuis son tiroir")
        if appuyer("Changer de tiroir"):
            time.sleep(2)
            capture("tiroirs-choix")
            if appuyer("Santé", exact=False):
                time.sleep(4)
                retour()
                time.sleep(2)
                xml = capture("tiroirs-deplace")
                verifier("Santé" in xml, "Tiroirs : un mail change de tiroir à la main")
                # Remis à sa place : les autres vérifications comptent ce salaire.
                if appuyer("Santé", exact=False) and attendre("Changer de tiroir", delai=10) and appuyer("Changer de tiroir"):
                    time.sleep(2)
                    appuyer("Salaires", exact=False)
                    time.sleep(3)
            else:
                ko("Tiroirs : un mail change de tiroir à la main", "liste des tiroirs introuvable")
        else:
            ko("Tiroirs : un mail change de tiroir à la main", "bouton introuvable")
    retour(3)
    ouvrir_appli()


def zone_outils():
    a_faire()
    jour_j_et_contrats()
    if COMPTE_EXISTANT:  # le compte démo ne reçoit jamais de nouveau mail
        code_en_un_geste()
    dossiers_de_vie()
    tiroirs_de_l_ia()
    if menu_outil("Chercher", None):
        time.sleep(2)
        if champ_saisie() is None:  # le menu a bougé pendant l'appui : un autre écran s'est ouvert
            log("la recherche ne s'est pas ouverte : nouvel essai")
            menu_outil("Chercher", None)
            time.sleep(2)
        # Comme un humain : des phrases variées, et on regarde si les BONS mails sortent (et pas les autres).
        # Le texte tapé reste dans la case : seuls les textes sous la case comptent comme résultats.
        for phrase, voulus, interdits in RECHERCHES:
            saisir(phrase, vider=True)
            time.sleep(2)
            xml = capture("recherche-" + "-".join(phrase.split()[-2:]))
            # Sans la phrase dans la case, les résultats ne veulent rien dire : c'est le banc qui a raté, pas l'appli.
            case = next((n for n in noeuds(xml) if n.get("class") == "android.widget.EditText"), None)
            if case is None or phrase not in (case.get("text") or ""):
                ko(f"Recherche « {phrase} »", "défaut du banc : la phrase n'a pas été tapée dans la case")
                continue
            textes_resultats = resultats_recherche(xml)
            trouves = [v for v in voulus if any(v.lower() in t.lower() for t in textes_resultats)]
            intrus = [i for i in interdits if any(i.lower() in t.lower() for t in textes_resultats)]
            detail = (f"manque : {', '.join(v for v in voulus if v not in trouves)}" if len(trouves) < len(voulus) else "") + \
                     (f" ; en trop : {', '.join(intrus)}" if intrus else "")
            verifier(len(trouves) == len(voulus) and not intrus, f"Recherche « {phrase} »",
                     detail.strip(" ;") or f"{len(textes_resultats)} texte(s) de résultats, les bons mails y sont")
        recherche_modifiee()
        retour(2)
    else:
        ko("Recherche", "bouton « Chercher » introuvable dans le menu")
    if menu_outil("Fichiers", None):
        attendre("Factures", "Aucune pièce jointe", "Tout", delai=60)
        xml = capture("pieces-jointes")
        ok("Pièces jointes regroupées")
        pdf = chercher(xml, ".pdf", exact=False)
        if pdf is not None:
            # Comme Alexis : toucher le PDF. La visionneuse du banc vérifie qu'il arrive entier et lisible.
            adb("logcat", "-c")
            nom = pdf.get("text")
            toucher(pdf)
            appuyer("Visionneuse du banc", exact=False)
            appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
            time.sleep(6)
            capture("piece-jointe-ouverte")
            vu = [l.split("BancVisionneuse", 1)[-1].strip(" :") for l in adb("logcat", "-d", "-s", "BancVisionneuse:I").splitlines()
                  if "BancVisionneuse" in l]
            verifier(bool(vu) and vu[-1].startswith("OK"), f"Ouvrir le PDF « {nom} »", vu[-1] if vu else "aucun fichier reçu")
            retour()
        else:
            info("Ouvrir un PDF", "aucun PDF dans la liste")
        retour()
    else:
        ko("Pièces jointes regroupées", "bouton « Fichiers » introuvable")
    ouvrir_appli()
    if ouvrir_mail("Repas de Noël"):
        appuyer("More options", "Plus d'options")
        if appuyer("Me le rappeler plus tard", exact=False):
            appuyer("Dans 3 heures", exact=False)
            time.sleep(2)
            retour()
            time.sleep(2)
            capture("liste-sans-le-mail")
            verifier(voir_mail("Repas de Noël") is None, "Me le rappeler plus tard : mail caché")
            liste_en_haut()
        else:
            ko("Me le rappeler plus tard", "entrée absente du menu")
            retour(2)
    if menu_outil("Outils", "outils"):
        ok("Mes outils")
        adb("shell", "input", "swipe", "540", "500", "540", "1900", "400")
        # La carte du mail reporté est plus bas dans la page : on fait défiler comme un humain.
        for _ in range(5):
            if present("Repas de Noël"):
                break
            defiler(True)
        verifier(appuyer("Repas de Noël", exact=False) and appuyer("Le remettre maintenant"), "Mail reporté remis tout de suite")
        retour()
    else:
        ko("Mes outils", "bouton « Outils » introuvable")
    desabonnements()
    ouvrir_appli()


def partirait_a_tort(vus, aujourdhui):
    """Textes de l'aperçu (plus de 30 jours) qui montrent un mail à garder. La phrase « Protégés, ils restent : … »
    cite les colis et l'argent sans être un mail (ticket 48) ; la promo de démonstration du 18 décembre finit par vieillir."""
    gardes = ["Repas de Noël", "facture", "colis"]
    if aujourdhui < date(2027, 1, 17):
        gardes.append("Soldes d'hiver")
    return [t for t in vus if not t.startswith("Protégés, ils restent") and any(m in t for m in gardes)]


def suppression_auto():
    """Désactivée au départ, aperçu sans rien bouger, accord explicite, puis tout remettre et retirer l'accord.
    À lancer avant la zone assistant, qui met la vieille promo à supprimer et la restaure : elle est alors gardée pour toujours."""
    def ouvrir():
        if not menu_outil("Outils", None):
            return False
        for _ in range(4):
            time.sleep(1.5)
            if appuyer("Suppression automatique", exact=False):
                time.sleep(2)
                return True
            defiler(True)
        return False

    if not ouvrir():
        ko("Suppression automatique", "carte introuvable dans Mes outils")
        return
    xml = capture("suppression-auto-depart")
    verifier(chercher(xml, "Désactivée") is not None and chercher(xml, "Accord donné", exact=False) is None,
             "Suppression automatique : désactivée au départ, aucun accord")
    appuyer("Offres et soldes", exact=False)
    attendre("Donner mon accord", delai=60)
    xml = capture("suppression-auto-apercu")
    vus = textes(xml)
    if not COMPTE_EXISTANT:  # sur le serveur de test, tous les mails viennent d'arriver : aucun n'est ancien
        verifier(any("friteuse" in t for t in vus), "Suppression automatique : la vieille promo est dans l'aperçu")
    a_tort = partirait_a_tort(vus, date.today())
    verifier(not a_tort, "Suppression automatique : ni proches, ni factures, ni colis, ni promo récente", " | ".join(a_tort))
    if COMPTE_EXISTANT:
        retour(3)
        return
    appuyer("Donner mon accord")
    time.sleep(1)
    capture("suppression-auto-accord")
    verifier(appuyer("Non"), "Suppression automatique : l'accord peut être refusé")
    appuyer("Donner mon accord")
    time.sleep(1)
    verifier(appuyer("Je suis d'accord"), "Suppression automatique : accord donné")
    time.sleep(3)
    xml = capture("suppression-auto-active")
    verifier(chercher(xml, "Accord donné le", exact=False) is not None, "Suppression automatique : accord affiché avec sa date")
    retour(2)
    ouvrir_appli()
    verifier(voir_mail("friteuse", pages=16) is None, "Suppression automatique : la vieille promo a quitté la liste")
    liste_en_haut()
    if not ouvrir():
        ko("Suppression automatique : retour sur l'écran")
        return
    verifier(appuyer("Tout remettre dans ma boîte"), "Suppression automatique : tout remettre")
    time.sleep(2)
    appuyer("Offres et soldes", exact=False)
    attendre("Retirer mon accord", delai=60)
    xml = capture("suppression-auto-remis")
    verifier(not any("friteuse" in t for t in textes(xml)), "Suppression automatique : un mail remis n'est plus jamais repris")
    verifier(appuyer("Retirer mon accord"), "Suppression automatique : accord retiré")
    time.sleep(2)
    verifier(present("Désactivée", exact=True), "Suppression automatique : de nouveau désactivée")
    retour(2)
    ouvrir_appli()
    verifier(voir_mail("friteuse", pages=16) is not None, "Suppression automatique : la promo est revenue dans la liste")
    liste_en_haut()


def desabonnement_recu():
    """Relève la boîte de la liste sur le serveur de test : objets des demandes reçues (créée au premier mail)."""
    try:
        with imaplib.IMAP4("127.0.0.1", 3143, timeout=20) as imap:
            imap.login("desabonnement@banc.test", "desabonnement@banc.test")
            imap.select("INBOX")
            numeros = imap.search(None, "ALL")[1][0].split()
            return [str(imap.fetch(n, "(BODY[HEADER])")[1][0][1], "utf-8", "replace") for n in numeros]
    except (OSError, imaplib.IMAP4.error) as e:
        log(f"[désabonnement] boîte de la liste : {e!r}")
        return []


def desabonnements():
    """La liste jamais lue est proposée, rien ne part avant l'accord, puis la demande arrive vraiment."""
    if not menu_outil("Outils", None):
        ko("Désabonnements", "bouton « Outils » introuvable")
        return
    time.sleep(2)
    if not appuyer("Désabonnements", exact=False):
        ko("Désabonnements", "carte introuvable dans Mes outils")
        return
    attendre("que tu ne lis jamais", "Aucune liste à quitter", delai=60)
    xml = capture("desabonnements")
    if not COMPTE_EXISTANT:  # la boîte démo n'a aucune liste avec désabonnement officiel
        verifier(chercher(xml, "Aucune liste à quitter") is not None, "Désabonnements : rien de proposé sans raison")
        retour(2)
        return
    vus = textes(xml)
    verifier("Infolettre Exemple" in vus, "Désabonnements : la liste jamais lue est proposée")
    verifier(not any("Banque Exemple" in t or "Camille" in t for t in vus), "Désabonnements : ni la banque ni les proches")
    if not appuyer("Se désabonner"):
        ko("Désabonnements : bouton", "« Se désabonner » introuvable")
        return
    time.sleep(1)
    capture("desabonnement-accord")
    verifier(present("desabonnement@banc.test"), "Désabonnements : l'accord dit à qui part la demande")
    verifier(not desabonnement_recu(), "Désabonnements : rien n'est parti avant l'accord")
    # Le bouton du message est au-dessus de celui de la carte dans l'arbre de l'écran : seul le message est lisible.
    appuyer("Se désabonner")
    attendre("C'est demandé", "Désabonnement impossible", delai=60)
    capture("desabonnement-fait")
    recus = []
    for _ in range(12):
        recus = desabonnement_recu()
        if recus:
            break
        time.sleep(5)
    verifier(len(recus) == 1 and "stop-jardin" in recus[0] and "testeur@banc.test" in recus[0],
             "Désabonnements : la demande arrive à la liste, une seule fois", f"{len(recus)} reçue(s)")
    appuyer("Non, les garder")
    time.sleep(1)
    xml = capture("desabonnement-decide")
    verifier(chercher(xml, "Désabonnement demandé le", exact=False) is not None, "Désabonnements : décision gardée")
    retour(2)


def zone_desabonnement():
    """Avec le vrai compte IMAP seulement : la carte de l'accueil dans les deux thèmes, puis le parcours complet."""
    for theme, court in (("Un par un", "un-par-un"), ("Casiers", "casiers")):
        if not choisir_theme(theme):
            ko(f"Désabonnements : thème {theme}", "introuvable")
            continue
        time.sleep(8)
        vue = False
        for _ in range(5):
            if present("Me désabonner"):
                vue = True
                break
            defiler(True)
        capture(f"desabonnement-carte-{court}")
        verifier(vue, f"Désabonnements : carte sur l'accueil {theme}")
    choisir_theme("Classique")
    desabonnements()


def zone_themes():
    """Accueil, boîte, lecture, retour et menu des thèmes « Un par un » et « Casiers », en clair puis en sombre."""
    if not verifier_theme("Un par un", "un-par-un"):
        return
    verifier(present("Voir tous mes mails"), "Un par un : accès à la liste complète")
    # La pile : la carte jetée disparaît et revient avec Annuler.
    premiere = next((n for n in noeuds(ecran()) if (n.get("text") or "").strip() == "Jeter"), None)
    if premiere is not None:
        avant = textes(ecran())
        toucher(premiere)
        # Le message ne reste que 6 secondes : tout se lit sur le même écran, sans capture d'image avant de toucher « Annuler ».
        apres = ecran()
        annuler = chercher(apres, "Annuler")
        if annuler is not None:
            toucher(annuler)
        verifier(textes(apres) != avant and chercher(apres, "À supprimer", exact=False) is not None,
                 "Un par un : la carte jetée laisse la place")
        verifier(annuler is not None, "Un par un : Annuler proposé")
        time.sleep(2)
        # Même expéditeur et même objet, pas seulement une carte : la suivante porte aussi un bouton « Jeter ».
        verifier(textes(capture("un-par-un-annule"))[4:6] == avant[4:6], "Un par un : la carte est revenue")
    else:
        ko("Un par un : carte du dessus", "bouton Jeter introuvable")
    if appuyer("Boîte"):
        time.sleep(1)
        capture("un-par-un-boite")
        verifier(present("Montre-moi"), "Un par un : la boîte en une phrase")
        appuyer("tout")
        time.sleep(1)
        capture("un-par-un-choix")
        verifier(appuyer("Banque et factures"), "Un par un : catégorie choisie dans la phrase")
        time.sleep(1)
        capture("un-par-un-banque")
        if appuyer("Votre facture", exact=False):
            time.sleep(3)
            capture("un-par-un-lecture")
            for bouton in ("Résumer", "Qui est-ce ?", "Répondre", "Archiver", "Plus tard", "Jeter"):
                verifier(present(bouton), f"Un par un, lecture : bouton « {bouton} »")
            retour()
            time.sleep(1)
        retour()
        verifier(present("Déjà rangé", "attend"), "Un par un : retour à l'accueil")
    verifier_ecriture("Un par un", "un-par-un")
    visiter_ecrans("Un par un", "un-par-un")
    if not verifier_theme("Casiers", "casiers"):
        return
    for casier in ("Derniers reçus", "Personnes", "Banque et factures", "Colis", "Réseaux sociaux", "Promos"):
        verifier(present(casier), f"Casiers : casier « {casier} »")
    liste_en_haut()
    if appuyer("Personnes"):
        time.sleep(1)
        capture("casiers-personnes")
        verifier(voir_mail("Repas de Noël") is not None, "Casiers : « Repas de Noël » dans Personnes")
        if appuyer("Repas de Noël", exact=False):
            time.sleep(3)
            capture("casiers-lecture")
            for bouton in ("Résumer", "Qui est-ce ?", "Répondre", "Archiver", "Plus tard", "Jeter"):
                verifier(present(bouton), f"Casiers, lecture : bouton « {bouton} »")
            retour()
            time.sleep(1)
            verifier(present("Conversations", "Nouveaux messages", "Personnes"), "Casiers : retour au casier après la lecture")
        retour()
        verifier(present("Dernier courrier", "non lus"), "Casiers : retour à l'accueil")
    verifier_ecriture("Casiers", "casiers")
    visiter_ecrans("Casiers", "casiers")
    for nom, court, dans_l_accueil in NOUVEAUX_THEMES:
        verifier_nouveau_theme(nom, court, dans_l_accueil)
    choisir_theme("Casiers")
    boite_unifiee()
    choisir_theme("Classique")


# Nom, début du nom des captures, et un mot que seul cet accueil affiche.
NOUVEAUX_THEMES = [
    ("Le paysage", "paysage", "Paysage"),
    ("Le cadran", "cadran", "Tes jours qui viennent"),
    ("La mosaïque", "mosaique", "à savoir"),
    ("L'origami", "origami", "Touche un pli"),
]


def verifier_nouveau_theme(nom, court, dans_l_accueil):
    """Accueil (haut et bas), menu, sombre, une catégorie, lecture, écriture et quelques écrans d'une des nouvelles apparences."""
    if not verifier_theme(nom, court):
        return
    verifier(present(dans_l_accueil, exact=False), f"{nom} : son accueil s'affiche", " | ".join(textes(ecran())[:12]))
    adb("shell", "input", "swipe", "540", "1800", "540", "600", "400")
    time.sleep(1)
    capture(f"{court}-accueil-bas")
    trouve = False
    for essai in range(12):
        if appuyer("Voir tous mes mails"):
            trouve = True
            break
        # Vers le bas, puis vers le haut : le lien n'est pas à la même place dans tous les accueils.
        depart, arrivee = ("1800", "500") if essai < 6 else ("700", "1800")
        adb("shell", "input", "swipe", "540", depart, "540", arrivee, "300")
        time.sleep(1)
    verifier(trouve, f"{nom} : accès à la liste complète")
    time.sleep(1)
    capture(f"{court}-liste")
    if voir_mail("Repas de Noël") is not None and appuyer("Repas de Noël", exact=False):
        time.sleep(3)
        capture(f"{court}-lecture")
        for bouton in ("Résumer", "Qui est-ce ?", "Répondre", "Archiver", "Plus tard", "Jeter"):
            verifier(present(bouton), f"{nom}, lecture : bouton « {bouton} »")
        retour()
        time.sleep(1)
    else:
        ko(f"{nom} : lecture", "« Repas de Noël » introuvable dans la liste")
    retour()
    time.sleep(1)
    verifier_ecriture(nom, court)
    for image, classe in (("apparence", "messagelist.LookActivity"), ("outils", "messagelist.ToolsActivity"),
                          ("a-faire", "messagelist.TodoActivity"),
                          ("reglages", "settings.SettingsActivity")):
        adb("shell", "su", "0", "am", "start", "-n", f"{PKG}/com.fsck.k9.ui.{classe}")
        time.sleep(4)
        capture(f"{court}-ecran-{image}")
        verifier(classe.rsplit(".", 1)[-1] in activite(), f"{nom} : écran {image}")
        retour()
        time.sleep(1)
    ouvrir_appli()


def toucher_boite_unifiee():
    """Touche « Boîte unifiée » une fois le menu immobile ; si l'appui est tombé sur un autre bouton, recommence."""
    for _ in range(3):
        attendre_immobile("Boîte unifiée")
        appuyer("Boîte unifiée")
        time.sleep(1)
        if "MessageHomeActivity" in activite():
            return
        log("le menu a bougé pendant l'appui : retour et nouvel essai")
        retour()
        if chercher(ecran(), "Fermer le menu") is None:
            ouvrir_menu()


def boite_unifiee():
    """« Boîte unifiée » : absente du menu avec un seul compte, présente et active dès le deuxième, dans les deux thèmes."""
    if COMPTE_EXISTANT:
        return
    ouvrir_menu()
    verifier(not present("Boîte unifiée"), "Un seul compte : pas de « Boîte unifiée » dans le menu")
    if not appuyer("demo@example.com") or not appuyer("Ajouter un compte"):
        ko("Boîte unifiée : deuxième compte", "« Ajouter un compte » introuvable dans le menu")
        return
    time.sleep(3)
    verifier(configurer_compte("famille@example.com"), "Boîte unifiée : deuxième compte démo ajouté")
    time.sleep(8)
    for nom, court in (("Casiers", "casiers"), ("Un par un", "un-par-un")):
        choisir_theme(nom)
        # Part d'un compte seul, pour que l'appui sur « Boîte unifiée » change vraiment quelque chose.
        ouvrir_menu()
        appuyer("Tous les comptes", "Compte unifié", "demo@example.com", "famille@example.com", exact=False)
        time.sleep(1)
        appuyer("famille@example.com")
        time.sleep(3)
        if chercher(ecran(), "Fermer le menu") is None:
            ouvrir_menu()
        capture(f"{court}-menu-deux-comptes")
        verifier(present("Boîte unifiée") and not present("Affichée"), f"{nom} : « Boîte unifiée » dans le menu, pas encore ouverte")
        toucher_boite_unifiee()
        time.sleep(4)
        capture(f"{court}-boite-unifiee")
        verifier(chercher(ecran(), "Fermer le menu") is None, f"{nom} : le menu se ferme sur la boîte unifiée")
        ouvrir_menu()
        capture(f"{court}-menu-boite-unifiee")
        verifier(present("Affichée"), f"{nom} : la boîte unifiée est bien celle affichée")
        retour()


ECRANS = [
    ("outils", "messagelist.ToolsActivity"),
    ("fichiers", "messagelist.AttachmentsActivity"),
    ("a-faire", "messagelist.TodoActivity"),
    ("recherche", "messagelist.SmartSearchActivity"),
    ("assistant", "messagelist.AssistantActivity"),
    ("ia-en-direct", "messagelist.AiLiveActivity"),
    ("menage", "messagelist.CleanupActivity"),
    ("ia-presentation", "messagelist.AiIntroActivity"),
    ("tour", "messagelist.TourActivity"),
    ("apparence", "messagelist.LookActivity"),
    ("reglages", "settings.SettingsActivity"),
    ("reglages-generaux", "settings.general.GeneralSettingsActivity"),
    ("actions-notifications", "settings.notificationactions.NotificationActionsSettingsActivity"),
]


def visiter_ecrans(nom, court):
    """Ouvre un par un les écrans de l'appli et garde une image de chacun, pour voir le thème partout."""
    ouvrir_appli()
    for image, classe in ECRANS:
        # Ces écrans ne s'ouvrent pas de l'extérieur : seul l'administrateur de l'émulateur peut le faire.
        adb("shell", "su", "0", "am", "start", "-n", f"{PKG}/com.fsck.k9.ui.{classe}")
        time.sleep(4)
        capture(f"{court}-ecran-{image}")
        verifier(classe.rsplit(".", 1)[-1] in activite(), f"{nom} : écran {image}")
        if image == "reglages-generaux" and appuyer("Affichage", "Display"):
            time.sleep(2)
            capture(f"{court}-ecran-reglages-affichage")
            retour()
            time.sleep(1)
        if image == "reglages":
            compte = chercher(ecran(), "@", exact=False)
            if compte is not None:
                toucher(compte)
                time.sleep(3)
                capture(f"{court}-ecran-reglages-compte")
                retour()
                time.sleep(1)
        retour()
        time.sleep(1)
    ouvrir_appli()
    # Le menu ⋮ et une fenêtre, depuis un mail.
    if court == "casiers":
        appuyer("Derniers reçus")
        time.sleep(1)
    if voir_mail("Repas de Noël") is not None and appuyer("Repas de Noël", exact=False):
        time.sleep(3)
        if appuyer("More options", "Plus d'options"):
            time.sleep(1)
            capture(f"{court}-menu-du-mail")
            if appuyer("Me le rappeler plus tard", exact=False):
                time.sleep(1)
                capture(f"{court}-fenetre")
                retour()
            else:
                retour()
        retour()
        time.sleep(1)
    ouvrir_appli()


def verifier_ecriture(nom, court):
    if not appuyer("Écrire"):
        ko(f"{nom} : écrire un mail", "bouton Écrire introuvable")
        return
    time.sleep(3)
    capture(f"{court}-ecriture")
    verifier(present("Envoyer"), f"{nom}, écriture : bouton Envoyer en bas")
    verifier(present("Plus tard", "Envoyer plus tard"), f"{nom}, écriture : bouton Plus tard en bas")
    retour()
    time.sleep(1)
    if not present("Envoyer"):
        return
    # Le premier retour n'a fermé que le clavier.
    retour()
    time.sleep(1)


def widgets_du_theme(nom, court):
    """Le widget en trois tailles, dans ses trois présentations, dessiné dans un écran fait pour le banc."""
    classe = "net.thunderbird.feature.widget.message.list.WidgetPreviewActivity"
    for mode, image in (("THEME", "theme"), ("WORD_OF_THE_DAY", "mot-du-jour"), ("MOSAIC", "mosaique")):
        adb("shell", "su", "0", "am", "start", "-n", f"{PKG}/{classe}", "--es", "mode", mode)
        time.sleep(5)
        capture(f"{court}-widget-{image}")
        vus = textes(ecran())
        verifier("WidgetPreviewActivity" in activite() and len(vus) >= 5, f"{nom} : widget {image}", " | ".join(vus[:12]))
        if mode == "MOSAIC":
            # Vu le 30 décembre : les tuiles manquaient dans les deux petites tailles.
            verifier(vus.count("Banque") == 3, f"{nom} : widget mosaïque, les tuiles dans les trois tailles", " | ".join(vus[:20]))
        if mode == "THEME":
            adb("shell", "cmd", "uimode", "night", "yes")
            time.sleep(5)
            capture(f"{court}-widget-{image}-sombre")
            adb("shell", "cmd", "uimode", "night", "no")
            time.sleep(4)
        retour()
        time.sleep(1)
    ouvrir_appli()


def verifier_theme(nom, court):
    if not choisir_theme(nom):
        ko(f"Thème « {nom} »", "introuvable dans Apparence")
        return False
    capture(f"{court}-accueil")
    ouvrir_menu()
    capture(f"{court}-menu")
    verifier(present("À faire") and present("Registre"), f"{nom} : l'IA dans le menu, avec À faire et Registre")
    # La tuile de l'IA est en haut : les dernières lignes du menu peuvent demander de défiler.
    verifier(outil_visible("Réception") is not None and outil_visible("Réglages") is not None, f"{nom} : menu plein écran")
    retour()
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    capture(f"{court}-accueil-sombre")
    adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(4)
    verifier(PKG in ecran(), f"{nom} : clair puis sombre sans plantage")
    widgets_du_theme(nom, court)
    return True


def zone_widget():
    info("Widget", "dessiné dans un écran du banc (zone themes) ; la pose sur l'écran d'accueil reste à vérifier sur le téléphone")


ZONES_TESTS = {"suppression": suppression_auto, "tri": zone_tri, "lecture": zone_lecture, "ia": zone_ia, "assistant": zone_assistant, "chiffres": zone_chiffres,
               "outils": zone_outils, "themes": zone_themes, "widget": zone_widget,
               "desabonnement": zone_desabonnement}


def main():
    preparer(OUT)
    log(f"[banc] zones : {', '.join(ZONES) or 'aucune'}{' (veille de nuit)' if NUIT else ''}")
    debut = time.time()
    try:
        verifier_motifs_erreur()
        socle_debut()
        for zone in [z for z in ZONES_TESTS if z in ZONES]:
            log(f"[zone] {zone}")
            t = time.time()
            try:
                ZONES_TESTS[zone]()
            except Exception as e:
                ko(f"Zone {zone}", f"erreur du banc : {e!r}"[:300])
                try:
                    capture(f"erreur-{zone}")
                except Exception:
                    pass
            info(f"Durée zone {zone}", f"{int(time.time() - t)} s")
        socle_fin()
    except Exception as e:
        ko("Banc", f"arrêt : {e!r}"[:300])
    info("Durée totale sur l'émulateur", f"{int(time.time() - debut)} s")
    echecs = ecrire_resume("Tests " + ("de nuit" if NUIT else "ciblés") + " : " + ", ".join(ZONES))
    sys.exit(1 if echecs else 0)

if __name__ == "__main__":
    main()
