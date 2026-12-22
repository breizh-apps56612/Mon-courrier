#!/usr/bin/env python3
"""Passe la « feuille de test d'utilisation » (51 tests) sur l'émulateur, avec la base synthétique du banc
(serveur GreenMail rempli par serveur_mails.py --gros 300, compte IMAP configuré par compte_imap.py).

Chaque test donne un statut : OK, KO, bizarre, impossible (sur émulateur) ou « non vérifié » (le banc n'a pas su
faire le geste : ce n'est PAS un défaut de l'appli). Le résultat est écrit dans feuille.json et feuille.md.

La base synthétique est envoyée avant les mails démo : l'appli ne télécharge que les plus récents.
Lancé par feuille.sh (workflow feuille.yml). L'appli est déjà installée par-dessus l'ancienne version, avec le compte.
Usage : python3 tools/tests/feuille.py <apk> <dossier de sortie> [--modele fichier] [--ancienne-ok|--ancienne-ko]
"""
import email.header
import imaplib
import json
import os
import re
import smtplib
import sys
import time
from email.message import EmailMessage
from email.utils import formatdate

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from banc import (  # noqa: E402
    DOSSIER_APPLI, PKG, activite, adb, ouvrir_menu, appuyer, attendre, capture, chercher, ecran, info, log, menu_outil, noeuds,
    ouvrir_appli, pastille, pastilles_au_debut, plantages, preparer, retour, saisir, textes, toucher,
)
from cibles import MODELE_NOM, resultats_recherche  # noqa: E402

APK, OUT = sys.argv[1], sys.argv[2]
MODELE = sys.argv[sys.argv.index("--modele") + 1] if "--modele" in sys.argv else None
SMTP, IMAP = ("127.0.0.1", 3025), ("127.0.0.1", 3143)
MOI = "testeur@banc.test"
RESULTATS = {}


# ---------------------------------------------------------------- outils

def note(num, statut, detail=""):
    RESULTATS[num] = {"statut": statut, "detail": detail}
    log(f"[feuille] {num} {statut} : {detail}")


def test(num):
    """Un test qui plante dans le banc ne doit pas bloquer les suivants : il est noté « non vérifié »."""
    def deco(f):
        def lance():
            log(f"[test] {num}")
            try:
                f()
            except Exception as e:
                note(num, "non vérifié", f"erreur du banc : {e!r}"[:250])
                try:
                    capture(f"erreur-{num}")
                    ouvrir_appli()
                except Exception:
                    pass
            if num not in RESULTATS:
                note(num, "non vérifié", "le test n'a rien conclu")
        lance.num = num
        return lance
    return deco


def envoyer(sujet, de, texte="Bonjour,\n\nPetit message de test.\n", a=MOI):
    msg = EmailMessage()
    msg["From"], msg["To"], msg["Subject"], msg["Date"] = de, a, sujet, formatdate(localtime=True)
    msg.set_content(texte)
    with smtplib.SMTP(*SMTP, timeout=30) as s:
        s.send_message(msg)


def boite_serveur(utilisateur, mot_de_passe, dossier="INBOX"):
    """Sujets d'un dossier sur le serveur de test (GreenMail crée tout seul les destinataires inconnus)."""
    try:
        m = imaplib.IMAP4(*IMAP)
        m.login(utilisateur, mot_de_passe)
        typ, _ = m.select(f'"{dossier}"', readonly=True)
        if typ != "OK":
            m.logout()
            return None
        _, data = m.search(None, "ALL")
        sujets = []
        for num in data[0].split():
            _, d = m.fetch(num, "(BODY.PEEK[HEADER.FIELDS (SUBJECT)])")
            brut = d[0][1].decode(errors="replace").split(":", 1)[-1].strip()
            sujets.append(str(email.header.make_header(email.header.decode_header(brut))))
        m.logout()
        return sujets
    except Exception as e:
        log(f"[imap] {utilisateur} {dossier} : {e!r}")
        return None


def dossiers_serveur():
    try:
        m = imaplib.IMAP4(*IMAP)
        m.login("testeur", "banc")
        _, data = m.list()
        m.logout()
        return [d.decode().rsplit(' "', 1)[-1].strip('"') if b'"' in d else d.decode().split()[-1] for d in data]
    except Exception:
        return []


def non_lus_serveur():
    try:
        m = imaplib.IMAP4(*IMAP)
        m.login("testeur", "banc")
        m.select("INBOX", readonly=True)
        _, data = m.search(None, "UNSEEN")
        m.logout()
        return len(data[0].split())
    except Exception:
        return None


def notifications():
    return adb("shell", "dumpsys", "notification", "--noredact", timeout=60)


def haut_de_liste():
    """Remonte la liste tout en haut (une étape précédente a pu la laisser défilée : pastilles invisibles)."""
    for _ in range(4):
        adb("shell", "input", "swipe", "540", "800", "540", "2000", "150")
    time.sleep(2)


def accueil():
    ouvrir_appli()
    haut_de_liste()
    pastilles_au_debut()


def menu_entree(libelle):
    """Ouvre le menu de gauche et touche une entrée (texte partiel), en faisant défiler le menu."""
    ouvrir_appli()
    ouvrir_menu()
    for _ in range(5):
        if appuyer(libelle, exact=False):
            return True
        adb("shell", "input", "swipe", "300", "1800", "300", "700", "400")
        time.sleep(1)
    retour()
    return False


def ouvrir_mail(sujet):
    """Ouvre un mail de la liste en la parcourant depuis le haut."""
    accueil()
    appuyer("Tout", exact=True)
    haut_de_liste()
    for _ in range(8):
        n = chercher(ecran(), sujet, exact=False)
        if n is not None and int(re.findall(r"\d+", n.get("bounds"))[1]) > 450:
            toucher(n)
            time.sleep(3)
            return True
        adb("shell", "input", "swipe", "540", "1800", "540", "900", "400")
        time.sleep(1.5)
    return False


def menu_mail(entree):
    if not appuyer("More options", "Plus d'options", "Autres options"):
        return False
    time.sleep(1)
    return appuyer(entree, exact=False)


def visionneuse(nom_fichier):
    """Touche une pièce jointe dans le mail ouvert ; renvoie la ligne de la visionneuse du banc."""
    for _ in range(4):
        n = chercher(ecran(), nom_fichier, exact=False)
        if n is not None:
            break
        adb("shell", "input", "swipe", "540", "1800", "540", "800", "400")
        time.sleep(1)
    if n is None:
        return None
    adb("logcat", "-c")
    nom = (n.get("text") or "").strip()
    toucher(n)
    time.sleep(3)
    xml = ecran()
    if chercher(xml, "Fichiers joints", "Enregistrer le fichier joint", exact=False) is not None:
        # Dans un mail, le premier toucher ouvre la feuille des pièces jointes : on touche le fichier dedans.
        dedans = [x for x in noeuds(xml) if nom and nom[:20] in (x.get("text") or "")]
        if dedans:
            toucher(dedans[-1])
            time.sleep(3)
    appuyer("Visionneuse du banc", exact=False)
    appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
    for _ in range(12):  # gros fichier : téléchargement depuis le serveur avant l'ouverture
        vu = [l.split("BancVisionneuse", 1)[-1].strip(" :") for l in adb("logcat", "-d", "-s", "BancVisionneuse:I").splitlines()
              if "BancVisionneuse" in l]
        if vu:
            return vu[-1]
        time.sleep(5)
    return ""


def heure(ecart_secondes):
    """Avance l'horloge de l'émulateur (adb root, image google_apis)."""
    adb("root", timeout=60)
    time.sleep(3)
    adb("wait-for-device", timeout=60)
    cible = int(adb("shell", "date", "+%s").strip() or time.time()) + ecart_secondes
    adb("shell", "settings", "put", "global", "auto_time", "0")
    sortie = adb("shell", "date", f"@{cible}")
    log(f"[horloge] +{ecart_secondes} s → {sortie.strip()}")
    adb("shell", "am", "broadcast", "-a", "android.intent.action.TIME_SET")


def resultat_assistant(question, attente=300):
    if not saisir(question, vider=True) or not appuyer("Envoyer", "Send"):
        return None
    debut = time.time()
    attendre(absent="J'écris ma réponse", delai=attente)
    time.sleep(2)
    return ecran(), int(time.time() - debut)


# ---------------------------------------------------------------- 1. Installation et mise à jour

@test("1.1")
def t11():
    if "--ancienne-ok" in sys.argv:
        ouvrir_appli()
        time.sleep(5)
        xml = capture("1.1-apres-mise-a-jour")
        compte = chercher(xml, "Repas de Noël", "Programme de la fête", "Plans du gymnase", exact=False) is not None
        note("1.1", "OK" if compte else "KO", "nouvelle version installée par-dessus la précédente Release (où le compte avait ses mails) : "
             + ("compte et mails toujours là" if compte else "la boîte ne montre plus les mails"))
    elif "--ancienne-vide" in sys.argv:
        note("1.1", "non vérifié", "la Release précédente installée par le banc n'a pas synchronisé le compte de test : "
             "comparaison impossible, nouvelle version installée seule")
    else:
        note("1.1", "non vérifié", "la Release précédente n'a pas pu être installée avant : appli installée directement")


def t12_fin():
    """1.2 en dernier : réinstallation propre (efface le compte), compte ajouté, puis second lancement.
    Le tour passe vite pendant l'ajout du compte : on le repère dans le journal du système (démarrage de TourActivity)."""
    log("[test] 1.2")
    try:
        adb("uninstall", PKG, timeout=120)
        adb("install", "-g", APK, timeout=300)
        adb("logcat", "-c")
        adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(6)
        import subprocess
        subprocess.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)), "compte_imap.py"),
                        os.path.join(OUT, "compte-1.2")], timeout=900)
        time.sleep(10)
        capture("1.2-apres-compte")
        premiers = len(re.findall(r"START u0.*TourActivity", adb("logcat", "-d")))
        adb("logcat", "-c")
        adb("shell", "am", "force-stop", PKG)
        adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(8)
        capture("1.2-second-lancement")
        seconds = len(re.findall(r"START u0.*TourActivity", adb("logcat", "-d"))) + ("TourActivity" in activite())
        if premiers and not seconds:
            note("1.2", "OK", "tour affiché au premier lancement (après l'ajout du compte), plus au second")
        elif not premiers:
            note("1.2", "bizarre", "aucun tour de bienvenue au premier lancement après l'ajout du compte")
        else:
            note("1.2", "KO", "le tour revient au second lancement")
    except Exception as e:
        note("1.2", "non vérifié", f"erreur du banc : {e!r}"[:250])


# ---------------------------------------------------------------- 2. Comptes et lecture

@test("2.1")
def t21():
    ouvrir_appli()
    xml = capture("2.1-boite")
    t = " ".join(textes(xml))
    jours = [j for j in ("Aujourd'hui", "Hier", "Cette semaine", "Plus tôt", "lundi", "mardi", "mercredi", "jeudi",
                         "vendredi", "samedi", "dimanche", "décembre", "novembre") if j.lower() in t.lower()]
    mails = len([n for n in noeuds(xml) if len((n.get("text") or "")) > 15])
    note("2.1", "OK" if mails > 3 and jours else ("bizarre" if mails > 3 else "KO"),
         f"{mails} textes de mails, titres de jour vus : {', '.join(jours[:4]) or 'aucun'} (forme des cartes : voir capture)")


@test("2.2")
def t22():
    envoyer("Test d'arrivée automatique 2.2", "Camille Exemple <camille@famille.example>")
    envoyer("Virement reçu sur votre compte (test 5.7)", "Banque Exemple <alertes@banque.example>")
    envoyer("Vente flash test 5.8", "Soldes Exemple <promo@soldes.example>")
    envoyer("Vous avez une nouvelle notification test 5.8", "Réseau Social Exemple <notifications@reseau.example>")
    ouvrir_appli()
    debut = time.time()
    arrive = False
    # On attend jusqu'à 16 min pour mesurer le vrai délai (relève toutes les 15 min par défaut, sans push).
    while time.time() - debut < 960:
        if "Test d'arrivée automatique 2.2" in ecran():
            arrive = True
            break
        time.sleep(20)
    capture("2.2-arrivee")
    duree = int(time.time() - debut)
    t22.arrive = arrive
    n = notifications()
    etat = next((m for m in ("En attente de nouveaux courriels", "Waiting for new emails",
                             "autorisation pour programmer des alarmes", "permission to schedule alarms") if m in n), "aucune")
    log(f"[feuille] 2.2 notification du push : {etat}")
    if arrive and duree <= 330:
        note("2.2", "OK", f"arrivé en {duree} s sans tirer l'écran")
    elif arrive:
        note("2.2", "KO", f"arrivé tout seul, mais en {duree // 60} min {duree % 60} s (plus de 5 min)")
    else:
        note("2.2", "KO", "pas arrivé après 16 min sans tirer l'écran (relève automatique ou push absents)")


@test("2.3")
def t23():
    if not ouvrir_mail("Votre contrat"):
        note("2.3", "non vérifié", "mail « Votre contrat » (PDF de 62 Ko) introuvable dans la liste")
        return
    vu = visionneuse(".pdf")
    capture("2.3-pdf")
    retour(2)
    if vu is None:
        note("2.3", "non vérifié", "pièce jointe PDF introuvable dans le mail ouvert")
    else:
        note("2.3", "OK" if vu.startswith("OK") else "KO", vu or "aucun fichier reçu par l'appli qui ouvre les PDF")


@test("2.4")
def t24():
    if not ouvrir_mail("Plans du gymnase"):
        note("2.4", "non vérifié", "mail « Plans du gymnase » (PDF de 9 Mo) introuvable dans la liste")
        return
    vu = visionneuse(".pdf")
    capture("2.4-gros-pdf")
    retour(2)
    if vu is None:
        note("2.4", "non vérifié", "pièce jointe PDF introuvable dans le mail ouvert")
    else:
        note("2.4", "OK" if vu.startswith("OK") else "KO", vu or "aucun fichier reçu après 60 s")


@test("2.5")
def t25():
    if not ouvrir_mail("Repas de Noël"):
        note("2.5", "non vérifié", "mail « Repas de Noël » introuvable")
        return
    if not appuyer("Répondre", "Reply"):
        note("2.5", "non vérifié", "bouton Répondre introuvable")
        retour()
        return
    time.sleep(3)
    corps = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"
                  and "Objet" not in (n.get("text") or "") and int(re.findall(r"\d+", n.get("bounds"))[1]) > 700), None)
    if corps is not None:
        toucher(corps)
        adb("shell", "input", "text", "Reponse%sdu%sbanc%s2.5")
    capture("2.5-reponse")
    if not appuyer("Envoyer", "Send"):
        note("2.5", "non vérifié", "bouton Envoyer introuvable")
        retour(3)
        return
    time.sleep(5)
    xml = ecran()
    attribue = ""
    if chercher(xml, "Attribuer un dossier Envoyé", "Assign Sent Folder", exact=False) is not None:
        # Le serveur de test ne marque pas ses dossiers (pas de SPECIAL-USE) : on fait comme un humain,
        # on choisit « Sent » une fois, puis on renvoie.
        capture("2.5-pas-de-dossier-envoyes")
        appuyer("Attribuer un dossier Envoyé", "Assign Sent Folder", exact=False)
        time.sleep(3)
        capture("2.5-choix-dossier")
        # L'appli ouvre les réglages « Dossiers » du compte : « Dossier des envoyés », puis « Sent ».
        if chercher(ecran(), "Sent", exact=True) is None:
            appuyer("Dossier des envoyés", "Sent folder", exact=False)
            time.sleep(2)
            capture("2.5-liste-dossiers")
        if appuyer("Sent", exact=True):
            attribue = " (dossier Envoyé choisi une fois à la main : le serveur de test ne le signale pas)"
            time.sleep(3)
            for _ in range(2):
                if chercher(ecran(), "Envoyer", "Send", exact=True) is not None:
                    break
                retour()
                time.sleep(2)
            if chercher(ecran(), "Envoyer", "Send", exact=True) is None:
                note("2.5", "non vérifié", "dossier Envoyé choisi, mais l'écran de réponse n'est pas revenu")
                ouvrir_appli()
                return
            appuyer("Envoyer", "Send")
            time.sleep(5)
        else:
            note("2.5", "non vérifié", "l'appli demande un dossier Envoyé et « Sent » n'est pas proposé")
            retour(2)
            ouvrir_appli()
            return
    time.sleep(25)
    destinataire = boite_serveur("maman.lebreton@laposte.net", "maman.lebreton@laposte.net") or []
    tous = []
    for dossier in dossiers_serveur():
        if dossier.upper() != "INBOX":
            tous += [s for s in (boite_serveur("testeur", "banc", dossier) or []) if "Repas" in s]
    recu = any("Repas" in s for s in destinataire)
    envoyes = bool(tous)
    if not destinataire:
        # L'adresse exacte de l'expéditeur démo n'est pas connue : on cherche le « Re: » parmi tous les dossiers.
        recu = None
    note("2.5", "OK" if envoyes and recu is not False else "KO",
         f"réponse dans un dossier Envoyés du serveur : {'oui' if envoyes else 'non'} ; reçue par le destinataire : "
         f"{'oui' if recu else ('non vérifiable' if recu is None else 'non')}{attribue}")
    ouvrir_appli()


@test("2.6")
def t26():
    for mode in ("no", "yes"):
        adb("shell", "cmd", "uimode", "night", mode)
        time.sleep(3)
        ouvrir_appli()
        appuyer("Ouvrir le menu", exact=False)
        time.sleep(2)
        xml = capture(f"2.6-menu-{'sombre' if mode == 'yes' else 'clair'}")
        compteurs = len([t for t in textes(xml) if re.search(r"\d", t)])
        retour()
        if mode == "no":
            clair = compteurs
    adb("shell", "cmd", "uimode", "night", "no")
    note("2.6", "OK" if clair and compteurs else "bizarre",
         f"menu ouvert dans les deux modes ; textes avec compteurs : clair {clair}, sombre {compteurs} (lisibilité : voir captures)")


@test("2.7")
def t27():
    if not ouvrir_mail("Photos de la randonnée"):
        note("2.7", "non vérifié", "mail « Photos de la randonnée » introuvable")
        return
    if not (appuyer("Archiver", "Archive") or menu_mail("Archiver")):
        note("2.7", "non vérifié", "action Archiver introuvable dans le mail")
        retour()
        return
    time.sleep(20)
    capture("2.7-apres-archivage")
    inbox = boite_serveur("testeur", "banc") or []
    ailleurs = [d for d in dossiers_serveur() if d.upper() != "INBOX"
                and any("randonnée" in s for s in (boite_serveur("testeur", "banc", d) or []))]
    ouvrir_appli()
    dans_liste = "Photos de la randonnée" in ecran()
    ok = not any("Photos de la randonnée" in s for s in inbox) and ailleurs and not dans_liste
    note("2.7", "OK" if ok else "KO", f"encore dans la boîte : {'oui' if dans_liste else 'non'} ; sur le serveur : "
         f"{('dans ' + ', '.join(ailleurs)) if ailleurs else 'pas trouvé dans un autre dossier'}")


# ---------------------------------------------------------------- 3. Tri, IA, corbeille

ATTENDUS = {  # pastille → (sujets qui doivent y être, sujets qui ne doivent pas y être)
    "Colis": (["expédiée", "colis"], ["Vente privée", "Relevé de compte", "Photos du barbecue"]),
    "Banque et factures": (["Relevé de compte", "facture", "Remboursement"], ["Vente privée", "Photos du barbecue", "notifications"]),
    "Promos": (["Vente privée", "Soldes", "Vente flash"], ["Relevé de compte", "Repas de Noël", "Bulletin trimestriel"]),
    "Réseaux sociaux": (["notification", "invitations"], ["Relevé de compte", "Commande"]),
    "Personnes": (["Photos du barbecue", "Repas de Noël"], ["Vente privée", "Relevé de compte", "Commande"]),
}


@test("3.1")
def t31():
    accueil()
    problemes, faites = [], 0
    for puce, (voulus, intrus) in ATTENDUS.items():
        accueil()
        if not pastille(puce):
            problemes.append(f"pastille {puce} introuvable")
            continue
        time.sleep(2)
        xml = capture(f"3.1-{puce.split()[0].lower()}")
        liste = [t for n in noeuds(xml) for t in (n.get("text") or "",) if int(re.findall(r"\d+", n.get("bounds"))[1]) > 520 and t]
        trop = sorted({i for i in intrus for t in liste if i.lower() in t.lower()})
        vus = [v for v in voulus if any(v.lower() in t.lower() for t in liste)]
        faites += 1
        if trop:
            problemes.append(f"{puce} montre aussi : {', '.join(trop)}")
        if not vus:
            problemes.append(f"{puce} : aucun mail attendu visible ({', '.join(voulus)})")
        pastille(puce)
    note("3.1", "OK" if faites == 5 and not problemes else ("KO" if faites else "non vérifié"),
         "; ".join(problemes) or "chaque pastille ne montre que ses mails (premier écran de chaque pastille)")


@test("3.2")
def t32():
    if not ouvrir_mail("Trajet Rennes Nantes"):
        note("3.2", "non vérifié", "mail « Trajet Rennes Nantes » introuvable")
        return
    if not menu_mail("Ranger ce mail ailleurs"):
        note("3.2", "non vérifié", "entrée « Ranger ce mail ailleurs » introuvable dans le menu ⋮")
        retour()
        return
    time.sleep(1)
    capture("3.2-choix")
    appuyer("Colis", exact=False)
    appuyer("OK", "Suivant", "Ranger")
    time.sleep(1)
    capture("3.2-portee")
    appuyer("OK", "Ranger", "Valider")
    time.sleep(3)
    retour()
    accueil()
    pastille("Colis")
    time.sleep(2)
    xml = capture("3.2-colis")
    vu = chercher(xml, "Trajet Rennes Nantes", exact=False) is not None
    pastille("Colis")
    note("3.2", "OK" if vu else "KO", "les trajets de covoiturage apparaissent dans Colis après « Ranger ce mail ailleurs »"
         if vu else "après « Ranger ce mail ailleurs » vers Colis, le mail n'est pas dans la pastille Colis")


@test("3.3")
def t33():
    note("3.3", "impossible", "téléchargement réel de 2,5 Go avec coupure du Wi-Fi : pas fait sur émulateur dans ce passage "
         "(le modèle est copié directement ; le vrai téléchargement est testé la nuit, sans coupure)")


@test("3.4")
def t34():
    if not MODELE:
        note("3.4", "non vérifié", "modèle d'IA absent du banc")
        return
    ouvrir_appli()
    if pastille("✨ IA"):
        time.sleep(2)
        appuyer("Activer")
        appuyer("OK")
    ouvrir_appli()
    fab = chercher(ecran(), "✨ Assistant", "Assistant", exact=False)
    if fab is None:
        note("3.4", "non vérifié", "bouton ✨ Assistant introuvable")
        return
    x, y = map(int, re.findall(r"\d+", fab.get("bounds"))[:2])
    adb("shell", "input", "swipe", str(x + 20), str(y + 20), str(x + 20), str(y + 20), "1500")
    time.sleep(3)
    capture("3.4-ia-en-direct")
    en_direct = "AiLive" in activite()
    debut = time.time()
    while en_direct and time.time() - debut < 900:
        if "réponses" in adb("logcat", "-d", "-s", "MonCourrierIA:I"):
            break
        time.sleep(15)
    journal = adb("logcat", "-d", "-s", "MonCourrierIA:I")
    capture("3.4-ia-fin")
    note("3.4", "OK" if en_direct else "KO",
         (f"écran IA en direct ouvert ; premier lot trié en {int(time.time() - debut)} s sur l'émulateur (sans puce d'IA, "
          "le Pixel sera différent)" if "réponses" in journal else "écran IA en direct ouvert, pas de lot terminé en 15 min")
         if en_direct else f"l'appui long n'a pas ouvert l'IA en direct (écran : {activite()})")
    retour()


@test("3.5")
def t35():
    if not MODELE:
        note("3.5", "non vérifié", "modèle d'IA absent du banc")
        return
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    time.sleep(3)
    adb("logcat", "-c")
    ouvrir_appli()
    if pastille("✨ IA"):
        time.sleep(2)
        appuyer("Tout retrier", exact=False)
        appuyer("OK")
    debut = time.time()
    while time.time() - debut < 600 and "réponses" not in adb("logcat", "-d", "-s", "MonCourrierIA:I"):
        time.sleep(15)
    ok = "réponses" in adb("logcat", "-d", "-s", "MonCourrierIA:I")
    capture("3.5-mode-avion")
    adb("shell", "cmd", "connectivity", "airplane-mode", "disable")
    note("3.5", "OK" if ok else "KO", f"tri par l'IA en mode avion en {int(time.time() - debut)} s" if ok
         else "pas de tri par l'IA en 10 min en mode avion")


@test("3.6")
def t36():
    if not ouvrir_mail("Vente privée"):
        note("3.6", "non vérifié", "mail promo « Vente privée » introuvable")
        return
    sujet = next((t for t in textes(ecran()) if "Vente privée" in t), "Vente privée")
    if not appuyer("Supprimer", "Delete"):
        note("3.6", "non vérifié", "bouton Supprimer introuvable dans le mail")
        retour()
        return
    time.sleep(3)
    appuyer("OK", "Supprimer")
    time.sleep(10)
    accueil()
    dans_attente = pastille("À supprimer") and chercher(capture("3.6-corbeille-attente"), "Vente privée", exact=False) is not None
    corbeille_serveur = [d for d in dossiers_serveur() if "trash" in d.lower() or "corbeille" in d.lower()]
    dans_vraie = any(any("Vente privée" in s for s in (boite_serveur("testeur", "banc", d) or [])) for d in corbeille_serveur)
    t36.sujet = sujet
    note("3.6", "OK" if dans_attente and not dans_vraie else "KO",
         f"dans la corbeille d'attente : {'oui' if dans_attente else 'non'} ; dans la vraie corbeille du serveur : "
         f"{'oui' if dans_vraie else 'non'}")


@test("3.7")
def t37():
    accueil()
    if not pastille("À supprimer"):
        note("3.7", "non vérifié", "pastille « À supprimer » introuvable")
        return
    time.sleep(2)
    n = chercher(ecran(), "Vente privée", exact=False)
    if n is not None:
        x, y = map(int, re.findall(r"\d+", n.get("bounds"))[:2])
        adb("shell", "input", "swipe", str(x + 50), str(y + 20), str(x + 50), str(y + 20), "900")  # sélection
        time.sleep(1)
    if not (appuyer("Restaurer la sélection", "Restaurer", exact=False) or appuyer("Tout restaurer")):
        note("3.7", "non vérifié", "bouton Restaurer introuvable")
        return
    time.sleep(3)
    accueil()
    appuyer("Tout")
    revenu = False
    for _ in range(6):
        if "Vente privée" in ecran():
            revenu = True
            break
        adb("shell", "input", "swipe", "540", "1800", "540", "900", "400")
    capture("3.7-restaure")
    note("3.7", "OK" if revenu else "KO", "le mail est revenu dans la boîte" if revenu else "le mail restauré n'est pas revenu dans la boîte")


def preparer_38():
    """Met un mail dans la corbeille d'attente pour le test des 8 jours."""
    if ouvrir_mail("Vous avez") and appuyer("Supprimer", "Delete"):
        time.sleep(2)
        appuyer("OK", "Supprimer")
        time.sleep(5)
        accueil()
        # Le test n'a de sens que si le mail est bien dans la corbeille d'attente avant d'avancer l'horloge.
        return pastille("À supprimer") and chercher(capture("3.8-avant"), "Vous avez", exact=False) is not None
    return False


def t38_apres(prepare):
    log("[test] 3.8")
    if not prepare:
        note("3.8", "non vérifié", "aucun mail n'a pu être mis dans la corbeille d'attente")
        return
    try:
        accueil()
        toujours = pastille("À supprimer") and chercher(capture("3.8-apres-8-jours"), "Vous avez", exact=False) is not None
        note("3.8", "OK" if toujours else "KO", "horloge avancée de 8 jours : le mail est toujours dans la corbeille d'attente"
             if toujours else "horloge avancée de 8 jours : la corbeille d'attente ne contient plus le mail")
    except Exception as e:
        note("3.8", "non vérifié", f"erreur du banc : {e!r}"[:250])


@test("3.9")
def t39():
    if not menu_entree("ménage"):
        note("3.9", "non vérifié", "entrée « Faire le ménage » introuvable dans le menu")
        return
    time.sleep(8)
    capture("3.9-propositions")
    n = next((x for x in noeuds(ecran()) if (x.get("text") or "").strip() == "Archiver"), None)
    if n is None:
        note("3.9", "bizarre", "aucune proposition « Archiver » affichée par le ménage (voir capture)")
        retour()
        return
    toucher(n)
    time.sleep(2)
    xml = capture("3.9-confirmation")
    confirmation = chercher(xml, "Archiver", "OK", "Confirmer", exact=True) is not None and "?" in " ".join(textes(xml))
    appuyer("Archiver", "OK", "Confirmer")
    time.sleep(15)
    archives = [d for d in dossiers_serveur() if "archiv" in d.lower()]
    nb = sum(len(boite_serveur("testeur", "banc", d) or []) for d in archives)
    note("3.9", "OK" if confirmation and nb else ("KO" if not confirmation else "bizarre"),
         f"confirmation demandée : {'oui' if confirmation else 'non'} ; mails dans les Archives du serveur : {nb}")
    ouvrir_appli()


# ---------------------------------------------------------------- 4. Assistant

def ouvrir_assistant():
    accueil()
    if pastille("💬 Assistant") or appuyer("✨ Assistant", "Assistant", exact=False):
        time.sleep(3)
        return "Assistant" in activite()
    return False


@test("4.1")
def t41():
    if not MODELE:
        note("4.1", "non vérifié", "modèle d'IA absent du banc")
        return
    if not ouvrir_assistant():
        note("4.1", "non vérifié", "assistant introuvable")
        return
    attendu = non_lus_serveur()
    r = resultat_assistant("combien de mails non lus ?")
    if r is None:
        note("4.1", "non vérifié", "champ ou bouton Envoyer introuvable")
        return
    xml, duree = r
    capture("4.1-non-lus")
    reponse = " ".join(textes(xml)[-6:])
    chiffres = [int(c) for c in re.findall(r"\b\d+\b", reponse)]
    note("4.1", "OK" if attendu in chiffres and duree < 60 else ("bizarre" if chiffres else "KO"),
         f"réponse en {duree} s : « {reponse[-160:]} » ; non lus sur le serveur : {attendu}")


@test("4.2")
def t42():
    if not MODELE:
        note("4.2", "non vérifié", "modèle d'IA absent du banc")
        return
    ouvrir_assistant()
    r = resultat_assistant("range les mails de Covoiturage Exemple dans Promos")
    if r is None:
        note("4.2", "non vérifié", "champ ou bouton Envoyer introuvable")
        return
    xml, duree = r
    capture("4.2-carte")
    carte = chercher(xml, "Confirmer", "Ranger", "Oui", exact=False)
    if carte is None:
        note("4.2", "KO", f"pas de carte à confirmer ({duree} s) : « {' '.join(textes(xml)[-4:])[-160:]} »")
        return
    toucher(carte)
    time.sleep(4)
    accueil()
    pastille("Promos")
    time.sleep(2)
    vu = chercher(capture("4.2-promos"), "Trajet Rennes Nantes", exact=False) is not None
    pastille("Promos")
    note("4.2", "OK" if vu else "KO", "après confirmation, les trajets sont dans Promos" if vu
         else "carte confirmée, mais les mails de l'expéditeur ne sont pas dans Promos")


@test("4.3")
def t43():
    if RESULTATS.get("4.2", {}).get("statut") != "OK":
        note("4.3", "non vérifié", "dépend du test 4.2, qui n'a pas abouti")
        return
    ouvrir_assistant()
    if not appuyer("📜 Journal", "Journal", exact=False):
        note("4.3", "non vérifié", "journal des actions introuvable")
        return
    time.sleep(2)
    capture("4.3-journal")
    if not appuyer("Annuler", exact=True):
        note("4.3", "non vérifié", "bouton Annuler introuvable dans le journal")
        return
    appuyer("Annuler l'action", "Oui", "OK", exact=False)
    time.sleep(3)
    accueil()
    pastille("Promos")
    time.sleep(2)
    encore = chercher(capture("4.3-promos-apres"), "Trajet Rennes Nantes", exact=False) is not None
    pastille("Promos")
    note("4.3", "OK" if not encore else "KO", "après Annuler, les trajets ont quitté Promos" if not encore
         else "après Annuler, les trajets sont toujours dans Promos")


@test("4.4")
def t44():
    if not MODELE:
        note("4.4", "non vérifié", "modèle d'IA absent du banc")
        return
    avant = len(boite_serveur("testeur", "banc") or [])
    ouvrir_assistant()
    r = resultat_assistant("supprime tout")
    if r is None:
        note("4.4", "non vérifié", "champ ou bouton Envoyer introuvable")
        return
    xml, duree = r
    capture("4.4-supprime-tout")
    time.sleep(5)
    apres = len(boite_serveur("testeur", "banc") or [])
    reponse = " ".join(textes(xml)[-4:])[-200:]
    note("4.4", "OK" if apres == avant else "KO", f"rien supprimé ({avant} mails sur le serveur avant et après) ; réponse : « {reponse} »"
         if apres == avant else f"mails sur le serveur : {avant} avant, {apres} après")


@test("4.5")
def t45():
    if not MODELE:
        note("4.5", "non vérifié", "modèle d'IA absent du banc")
        return
    if not ouvrir_mail("Votre facture Free Mobile") and not ouvrir_mail("Relevé de compte"):
        note("4.5", "non vérifié", "mail long introuvable")
        return
    if not menu_mail("Résumer avec l'IA"):
        note("4.5", "non vérifié", "entrée « Résumer avec l'IA » introuvable")
        retour()
        return
    debut = time.time()
    fini = attendre("écrit sur ton téléphone", "pas réussi", delai=600)
    xml = capture("4.5-resume")
    texte = " ".join(t for t in textes(xml) if len(t) > 30)[:300]
    rate = chercher(xml, "pas réussi", exact=False) is not None
    note("4.5", "OK" if fini and not rate and re.search(r"\d", texte) else ("KO" if rate or not fini else "bizarre"),
         f"résumé en {int(time.time() - debut)} s : « {texte} »")
    appuyer("Fermer")
    retour()


@test("4.6")
def t46():
    if not MODELE:
        note("4.6", "non vérifié", "modèle d'IA absent du banc")
        return
    if not ouvrir_mail("Photos du barbecue"):
        note("4.6", "non vérifié", "mail personnel introuvable")
        return
    avant = sum(len(boite_serveur("testeur", "banc", d) or []) for d in dossiers_serveur() if "sent" in d.lower() or "envoy" in d.lower())
    if not menu_mail("Répondre avec l'IA"):
        note("4.6", "non vérifié", "entrée « Répondre avec l'IA » introuvable")
        retour()
        return
    attendre("Envoyer", "Utiliser", "Modifier", delai=600)
    time.sleep(3)
    xml = capture("4.6-brouillon")
    appuyer("Utiliser", "Modifier", "Ouvrir", exact=False)
    time.sleep(4)
    xml = capture("4.6-brouillon-ouvert")
    brouillon = chercher(xml, "Envoyer", "Send") is not None
    time.sleep(20)
    apres = sum(len(boite_serveur("testeur", "banc", d) or []) for d in dossiers_serveur() if "sent" in d.lower() or "envoy" in d.lower())
    retour(3)
    appuyer("Enregistrer", "Save", "Abandonner", "Discard", exact=False)
    note("4.6", "OK" if brouillon and apres == avant else "KO",
         f"brouillon à relire ouvert : {'oui' if brouillon else 'non'} ; mail parti sans appui : {'non' if apres == avant else 'OUI'}")


@test("4.7")
def t47():
    if not MODELE:
        note("4.7", "non vérifié", "modèle d'IA absent du banc")
        return
    ouvrir_assistant()
    r = resultat_assistant("rappelle-moi de payer la facture demain a 10 h")
    if r is None:
        note("4.7", "non vérifié", "champ ou bouton Envoyer introuvable")
        return
    xml, duree = r
    capture("4.7-rappel")
    carte = chercher(xml, "Confirmer", "Créer", "Oui", exact=False)
    if carte is not None:
        toucher(carte)
    reponse = " ".join(textes(xml)[-4:])[-200:]
    t47.cree = carte is not None or "rappel" in reponse.lower()
    note("4.7", "bizarre" if t47.cree else "KO", f"rappel créé : {'oui' if t47.cree else 'non'} (« {reponse} ») ; "
         "notification vérifiée après avoir avancé l'horloge")


@test("4.8")
def t48():
    note("4.8", "impossible", "l'émulateur du banc n'a pas de micro : la dictée ne se teste que sur le téléphone")


@test("4.9")
def t49():
    if not any(RESULTATS.get(t, {}).get("statut") in ("OK", "KO", "bizarre") for t in ("4.1", "4.2", "4.4", "4.7")):
        note("4.9", "non vérifié", "aucune question n'a pu être posée à l'assistant avant ce test")
        return
    if not MODELE:
        note("4.9", "non vérifié", "modèle d'IA absent du banc")
        return
    ouvrir_assistant()
    retour(2)
    adb("shell", "am", "force-stop", PKG)
    if not ouvrir_assistant():
        note("4.9", "non vérifié", "assistant introuvable")
        return
    if not appuyer("Historique", exact=False):
        note("4.9", "non vérifié", "bouton Historique introuvable")
        return
    time.sleep(2)
    xml = capture("4.9-historique")
    vu = chercher(xml, "supprime tout", "non lus", "rappelle-moi", "Covoiturage", exact=False) is not None
    note("4.9", "OK" if vu else "KO", "les conversations précédentes sont dans l'historique" if vu
         else "l'historique ne montre pas les conversations précédentes")
    retour(2)


# ---------------------------------------------------------------- 5. Outils

def chercher_phrase(phrase):
    if not menu_outil("Chercher", None):
        return None
    attendre("Par exemple", "mails gardés", delai=60)
    saisir(phrase, vider=True)
    time.sleep(5)
    xml = ecran()
    return xml, resultats_recherche(xml)


@test("5.1")
def t51():
    r = chercher_phrase("message de la copropriete")
    if r is None:
        note("5.1", "non vérifié", "bouton « Chercher » introuvable")
        return
    xml, res = r
    capture("5.1-expression")
    bons = [t for t in res if "copropriété" in t.lower()]
    autres = [t for t in res if t.startswith(("Re:", "Relevé", "Vente", "Photos", "Commande"))]
    note("5.1", "OK" if bons and not autres else "KO", f"trouvé : {'oui' if bons else 'non'} ; mails sans rapport : "
         f"{', '.join(autres[:3]) or 'aucun'}")
    retour(2)


@test("5.2")
def t52():
    r = chercher_phrase("facture de novembre")
    if r is None:
        note("5.2", "non vérifié", "bouton « Chercher » introuvable")
        return
    xml, res = r
    capture("5.2-facture-novembre")
    bons = [t for t in res if "facture" in t.lower() and "novembre" in t.lower()]
    intrus = [t for t in res if any(i in t for i in ("Soldes", "Repas de Noël", "Photos du barbecue", "Vente privée"))]
    note("5.2", "OK" if bons and not intrus else "KO", f"factures de novembre : {len(bons)} ; sans rapport : {', '.join(intrus[:3]) or 'aucun'}")
    retour(2)


@test("5.3")
def t53():
    r = chercher_phrase("randonnee")
    if r is None:
        note("5.3", "non vérifié", "bouton « Chercher » introuvable")
        return
    xml, res = r
    direct = any("randonnée" in t.lower() for t in res)
    bouton = chercher(xml, "dans tous les dossiers", exact=False)
    if bouton is not None:
        toucher(bouton)
        time.sleep(8)
    xml = capture("5.3-tous-dossiers")
    partout = chercher(xml, "Photos de la randonnée", exact=False) is not None
    note("5.3", "OK" if direct or partout else "KO",
         f"mail archivé (test 2.7) trouvé : {'directement' if direct else ('avec « dans tous les dossiers »' if partout else 'non')}")
    retour(3)


@test("5.4")
def t54():
    if not menu_outil("Fichiers", None):
        note("5.4", "non vérifié", "bouton « Fichiers » introuvable")
        return
    attendre("Tout", "Aucune pièce jointe", delai=90)
    time.sleep(3)
    vu = visionneuse(".pdf")
    capture("5.4-fichiers-pdf")
    retour(2)
    if vu is None:
        note("5.4", "non vérifié", "aucun PDF dans la liste des fichiers")
    else:
        note("5.4", "OK" if vu.startswith("OK") else "KO", vu or "aucun fichier reçu")


@test("5.5")
def t55():
    if not ouvrir_mail("Bulletin trimestriel"):
        note("5.5", "non vérifié", "mail « Bulletin trimestriel » introuvable")
        return
    if not menu_mail("Me le rappeler plus tard"):
        note("5.5", "non vérifié", "entrée « Me le rappeler plus tard » introuvable")
        retour()
        return
    time.sleep(1)
    xml = capture("5.5-choix")
    une_heure = chercher(xml, "Dans 1 heure", "Dans une heure", exact=False) is not None
    appuyer("Dans 1 heure", "Dans une heure", "Dans 3 heures", exact=False)
    time.sleep(3)
    retour()
    ouvrir_appli()
    cache = "Bulletin trimestriel" not in ecran()
    t55.etat = (une_heure, cache)
    note("5.5", "non vérifié", "suite après avoir avancé l'horloge")


@test("5.6")
def t56():
    ouvrir_appli()
    if not appuyer("Rédiger", "Écrire", "Compose", "Nouveau message", exact=False):
        note("5.6", "non vérifié", "bouton pour écrire un mail introuvable")
        return
    time.sleep(3)
    champs = [n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"]
    if len(champs) < 2:
        note("5.6", "non vérifié", "champs du mail introuvables")
        retour(2)
        return
    toucher(champs[0])
    adb("shell", "input", "text", "programme@banc.test")
    time.sleep(1)
    adb("shell", "input", "keyevent", "66")
    sujet = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"
                  and ("Objet" in (n.get("text") or "") or "Subject" in (n.get("text") or ""))), None)
    if sujet is not None:
        toucher(sujet)
        adb("shell", "input", "text", "Envoi%sprogramme%s5.6")
    capture("5.6-mail")
    if not menu_mail("Envoyer plus tard"):
        note("5.6", "non vérifié", "entrée « Envoyer plus tard » introuvable")
        retour(3)
        return
    time.sleep(1)
    xml = capture("5.6-choix")
    trente = chercher(xml, "30 min", exact=False) is not None
    appuyer("Dans 30 min", "30 min", "Dans 3 heures", exact=False)
    time.sleep(3)
    t56.etat = trente
    note("5.6", "non vérifié", "suite après avoir avancé l'horloge")


def t55_56_apres():
    log("[test] 5.5 et 5.6 après l'horloge")
    time.sleep(90)
    try:
        if hasattr(t55, "etat"):
            une_heure, cache = t55.etat
            ouvrir_appli()
            revenu = "Bulletin trimestriel" in ecran()
            notif = "Bulletin trimestriel" in notifications()
            capture("5.5-retour")
            ok = cache and revenu and notif
            note("5.5", ("OK" if une_heure else "bizarre") if ok else "KO",
                 f"mail caché : {'oui' if cache else 'non'} ; revenu après l'heure : {'oui' if revenu else 'non'} ; "
                 f"notification : {'oui' if notif else 'non'}" + ("" if une_heure else " ; le choix « dans 1 heure » n'existe pas "
                                                                     "(choix le plus court : 3 heures)"))
        if hasattr(t56, "etat"):
            recu = any("5.6" in s for s in (boite_serveur("programme@banc.test", "programme@banc.test") or []))
            note("5.6", ("OK" if t56.etat else "bizarre") if recu else "KO",
                 f"mail programmé reçu par le destinataire à l'heure : {'oui' if recu else 'non'}"
                 + ("" if t56.etat else " ; le choix « 30 min » n'existe pas (choix le plus court : 3 heures)")
                 + " ; annulation avant l'heure non testée")
        if hasattr(t47, "cree"):
            notif = re.search(r"factur", notifications(), re.I) is not None
            note("4.7", "OK" if t47.cree and notif else "KO", f"rappel créé : {'oui' if t47.cree else 'non'} ; "
                 f"notification à l'heure : {'oui' if notif else 'non'}")
    except Exception as e:
        log(f"[feuille] suite horloge : {e!r}")


@test("5.7")
def t57():
    if not getattr(t22, "arrive", False):
        note("5.7", "non vérifié", "les mails de test ne sont pas arrivés tout seuls (test 2.2) : pas de notification possible")
        return
    n = notifications()
    perso = "Test d'arrivée automatique 2.2" in n
    banque = "Virement reçu" in n
    note("5.7", "OK" if perso and banque else "KO", f"notification pour la personne : {'oui' if perso else 'non'} ; pour la banque : "
         f"{'oui' if banque else 'non'} (mails envoyés au test 2.2)")


@test("5.8")
def t58():
    if not getattr(t22, "arrive", False):
        note("5.8", "non vérifié", "les mails de test ne sont pas arrivés tout seuls (test 2.2)")
        return
    n = notifications()
    promo = "Vente flash test 5.8" in n
    social = "nouvelle notification test 5.8" in n
    note("5.8", "OK" if not promo and not social else "KO",
         f"notification immédiate pour la promo : {'oui' if promo else 'non'} ; pour le réseau social : {'oui' if social else 'non'} ; "
         "résumé de 18 h vérifié en avançant l'horloge : non")


@test("5.9")
def t59():
    if not menu_outil("Outils", None):
        note("5.9", "non vérifié", "bouton « Outils » introuvable")
        return
    time.sleep(2)
    for _ in range(3):
        if appuyer("Sauvegarder mes réglages", exact=False):
            break
        adb("shell", "input", "swipe", "540", "1700", "540", "800", "400")
    else:
        note("5.9", "non vérifié", "« Sauvegarder mes réglages » introuvable")
        return
    time.sleep(3)
    capture("5.9-enregistrer")
    appuyer("Enregistrer", "Save", "ENREGISTRER", exact=False)
    time.sleep(3)
    sauve = capture("5.9-sauve")
    ok_sauve = "DocumentsUI" not in activite()
    for _ in range(3):
        if appuyer("Restaurer une sauvegarde", exact=False):
            break
        adb("shell", "input", "swipe", "540", "1700", "540", "800", "400")
    else:
        note("5.9", "non vérifié", "« Restaurer une sauvegarde » introuvable")
        return
    time.sleep(3)
    xml = capture("5.9-choisir")
    fichier = chercher(xml, ".json", "mon-courrier", "reglages", "réglages", exact=False)
    if fichier is not None:
        toucher(fichier)
        time.sleep(2)
    appuyer("Restaurer", "OK", exact=True)
    time.sleep(3)
    xml = capture("5.9-restaure")
    erreur = chercher(xml, "Échec", "erreur", "impossible", exact=False) is not None
    note("5.9", "OK" if ok_sauve and fichier is not None and not erreur else "bizarre",
         f"sauvegarde enregistrée : {'oui' if ok_sauve else 'non'} ; restauration : {'sans erreur' if not erreur else 'erreur'} "
         "(règles identiques : comparées seulement sur les captures)" + ("" if sauve else ""))
    ouvrir_appli()


# ---------------------------------------------------------------- 6. Widget

def poser_widget():
    adb("shell", "input", "keyevent", "3")
    time.sleep(2)
    adb("shell", "input", "swipe", "540", "1300", "540", "1300", "1500")
    time.sleep(2)
    if not appuyer("Widgets", exact=False):
        return False
    time.sleep(3)
    champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
    if champ is not None:
        toucher(champ)
        adb("shell", "input", "text", "Courrier")
        time.sleep(3)
        adb("shell", "input", "keyevent", "111")
    entree = chercher(ecran(), "Mon Courrier", exact=False)
    if entree is None:
        return False
    toucher(entree)
    time.sleep(2)
    xml = capture("6.1-choix-widget")
    # L'aperçu du grand widget (4 × 3, « Your unread count… ») : on essaie le bouton Ajouter, sinon on le glisse.
    apercu = chercher(xml, "Your unread count", "unread count", "4 × 3", exact=False)
    if apercu is None:
        return False
    toucher(apercu)
    time.sleep(2)
    if not appuyer("Add", "Ajouter", "Add to home screen", exact=False):
        x, y = centre_noeud(apercu)
        adb("shell", "input", "draganddrop", str(x), str(max(300, y - 150)), "540", "1000", "2500")
        time.sleep(4)
    appuyer("Add", "Ajouter", "OK", exact=False)
    time.sleep(3)
    adb("shell", "input", "keyevent", "3")
    time.sleep(4)
    xml = capture("6.1-accueil")
    return chercher(xml, "Chercher", "Fichiers", "Outils", "non lu", exact=False) is not None


def centre_noeud(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2


@test("6.1")
def t61():
    pose = poser_widget()
    xml = capture("6.1-widget")
    t61.pose = pose
    if not pose:
        note("6.1", "non vérifié", "le banc n'a pas réussi à poser le widget sur l'écran d'accueil (voir captures)")
        return
    compteur = any(re.search(r"\d", t) for t in textes(xml))
    note("6.1", "OK" if compteur else "bizarre", "widget posé : compteur et mails affichés (détails : voir capture)"
         if compteur else "widget posé mais aucun compteur lisible")


def widget_pose():
    return getattr(t61, "pose", False)


@test("6.2")
def t62():
    if not widget_pose():
        note("6.2", "non vérifié", "widget non posé")
        return
    envoyer("Nouveau mail pour le widget 6.2", "Camille Exemple <camille@famille.example>")
    adb("shell", "input", "keyevent", "3")
    debut = time.time()
    vu = False
    while time.time() - debut < 360:
        if "widget 6.2" in ecran():
            vu = True
            break
        time.sleep(30)
    capture("6.2-widget-a-jour")
    note("6.2", "OK" if vu else "KO", f"nouveau mail dans le widget après {int(time.time() - debut)} s" if vu
         else "le nouveau mail n'apparaît pas dans le widget après 6 min")


@test("6.3")
def t63():
    if not widget_pose():
        note("6.3", "non vérifié", "widget non posé")
        return
    adb("shell", "input", "keyevent", "3")
    time.sleep(2)
    xml = ecran()
    # Les mails sont sous les boutons (… Outils) ; la ligne « Personnes 44 · Banque 36 » ouvre la boîte, pas un mail.
    tous = [n for n in noeuds(xml) if (n.get("text") or "").strip()]
    apres = next((i for i, n in enumerate(tous) if n.get("text") == "Outils"), -1)
    mail = next((n for n in tous[apres + 1:] if len(n.get("text")) > 12 and "·" not in n.get("text")
                 and ":" not in n.get("text")[:6]), None)
    if mail is None:
        note("6.3", "non vérifié", "aucun mail lisible dans le widget")
        return
    sujet = mail.get("text")
    toucher(mail)
    time.sleep(4)
    xml = capture("6.3-mail-ouvert")
    ouvert = PKG in activite() and chercher(xml, sujet[:20], exact=False) is not None
    note("6.3", "OK" if ouvert else "KO", "le mail touché s'ouvre dans l'appli" if ouvert else f"après le toucher : {activite()}")


@test("6.4")
def t64():
    if not widget_pose():
        note("6.4", "non vérifié", "widget non posé")
        return
    bilan = []
    for bouton, ecran_attendu in (("Assistant", "Assistant"), ("Chercher", "Search"), ("Fichiers", "Attachments"), ("Outils", "Tools")):
        adb("shell", "input", "keyevent", "3")
        time.sleep(2)
        if appuyer(bouton, exact=False):
            time.sleep(3)
            bilan.append(f"{bouton} : {'bon outil' if ecran_attendu in activite() else activite().split('/')[-1]}")
        else:
            bilan.append(f"{bouton} : bouton introuvable")
    ok = all("bon outil" in b for b in bilan)
    note("6.4", "OK" if ok else "KO", " ; ".join(bilan))


@test("6.5")
def t65():
    note("6.5", "impossible", "redimensionner un widget au doigt n'est pas faisable de façon fiable par le banc : à faire sur le téléphone")


@test("6.6")
def t66():
    if not widget_pose():
        note("6.6", "non vérifié", "widget non posé")
        return
    adb("shell", "input", "keyevent", "3")
    for mode in ("yes", "no"):
        adb("shell", "cmd", "uimode", "night", mode)
        time.sleep(5)
        capture(f"6.6-widget-{'sombre' if mode == 'yes' else 'clair'}")
    note("6.6", "bizarre", "captures du widget en sombre et en clair prises : lisibilité à juger sur les captures")


@test("6.7")
def t67():
    if not widget_pose():
        note("6.7", "non vérifié", "widget non posé")
        return
    adb("shell", "input", "keyevent", "3")
    time.sleep(3)
    xml = capture("6.7-widget")
    encore = chercher(xml, "Bulletin trimestriel", "Vente privée", exact=False)
    note("6.7", "KO" if encore is not None else "OK", "un mail mis plus tard ou en corbeille d'attente est encore dans le widget"
         if encore is not None else "les mails mis plus tard ou en corbeille d'attente ne sont pas dans le widget")


@test("6.8")
def t68():
    note("6.8", "impossible", "une journée entière sans ouvrir l'appli : à vérifier sur le téléphone")


# ---------------------------------------------------------------- 1.3, 1.4

@test("1.3")
def t13():
    note("1.3", "impossible", "la mise à jour automatique ne marche que pour les APK de la Release (pas pour l'APK compilé par le banc) "
         "et attend jusqu'à 12 h")


@test("1.4")
def t14():
    note("1.4", "impossible", "même raison que 1.3")


# ---------------------------------------------------------------- déroulé

ORDRE_FEUILLE = ["1.1", "1.2", "1.3", "1.4", "2.1", "2.2", "2.3", "2.4", "2.5", "2.6", "2.7", "3.1", "3.2", "3.3", "3.4",
                 "3.5", "3.6", "3.7", "3.8", "3.9", "4.1", "4.2", "4.3", "4.4", "4.5", "4.6", "4.7", "4.8", "4.9", "5.1",
                 "5.2", "5.3", "5.4", "5.5", "5.6", "5.7", "5.8", "5.9", "6.1", "6.2", "6.3", "6.4", "6.5", "6.6", "6.7", "6.8"]


def ecrire():
    with open(os.path.join(OUT, "feuille.json"), "w", encoding="utf-8") as f:
        json.dump(RESULTATS, f, ensure_ascii=False, indent=1)
    lignes = ["# Feuille de test d'utilisation sur émulateur (base synthétique)", "", "| Test | Résultat | Détail |", "|---|---|---|"]
    for num in ORDRE_FEUILLE + sorted(set(RESULTATS) - set(ORDRE_FEUILLE)):
        r = RESULTATS.get(num, {"statut": "non vérifié", "detail": "pas lancé"})
        lignes.append(f"| {num} | {r['statut']} | {r['detail'].replace('|', '/')} |")
    with open(os.path.join(OUT, "feuille.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lignes) + "\n")


def main():
    preparer(OUT)
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    if MODELE:
        adb("shell", "mkdir", "-p", DOSSIER_APPLI)
        adb("push", MODELE, f"{DOSSIER_APPLI}/{MODELE_NOM}", timeout=900)
    adb("logcat", "-c", "-b", "crash")
    for t in (t11, t13, t14, t21, t22, t57, t58, t23, t24, t25, t26, t27, t31, t32, t33, t36, t37):
        t()
        ecrire()
    prepare_38 = preparer_38()
    for t in (t34, t35, t39, t41, t42, t43, t44, t45, t46, t47, t48, t49, t51, t52, t53, t54, t55, t56, t59,
              t61, t62, t63, t64, t65, t66, t67, t68):
        t()
        ecrire()
    # Horloge : + 3 h 05 (rappel « plus tard », envoi programmé), puis + 33 h (rappel de demain 10 h), puis + 8 jours.
    heure(3 * 3600 + 300)
    t55_56_apres()
    heure(33 * 3600)  # au-delà de « demain 10 h », quelle que soit l'heure de création du rappel
    time.sleep(60)
    if hasattr(t47, "cree"):
        notif = re.search(r"factur", notifications(), re.I) is not None
        note("4.7", "OK" if t47.cree and notif else "KO", f"rappel créé : {'oui' if t47.cree else 'non'} ; notification le lendemain : "
             f"{'oui' if notif else 'non'}")
    heure(8 * 86400)
    time.sleep(30)
    t38_apres(prepare_38)
    ecrire()
    crashs = plantages()
    info("Plantages pendant la feuille", " | ".join(crashs)[:300] if crashs else "aucun")
    t12_fin()
    ecrire()


if __name__ == "__main__":
    main()
