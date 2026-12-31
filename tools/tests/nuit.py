#!/usr/bin/env python3
"""Passage approfondi de nuit (demande d'Alexis du 29 déc. 2026 : « cette nuit, je veux des tests approfondis »).

Sur la base synthétique (GreenMail + compte IMAP, comme la feuille), ce script vérifie les nouveautés du jour en lisant
les réponses de l'IA en entier, pas seulement des compteurs :
  - l'Assistant qui utilise les fonctions de l'appli (désabonnement, réponse, rappel, déplacement, indésirable, thème,
    annulations), avec l'effet vérifié sur le serveur quand c'est possible ;
  - le chargement et le déchargement du modèle (état affiché dans « IA en direct ») ;
  - le résumé d'une conversation de plusieurs mails (faits attendus dans le résumé) ;
  - les apparences Le paysage, Le cadran et La mosaïque (ouverture, lecture, aucun plantage) ;
  - le stress test de l'IA et de l'appli (stress.py, questions et bonnes réponses dans stress/examen.json).
Chaque test donne OK, KO, bizarre ou « non vérifié » (le banc n'a pas su faire le geste). Sorties : nuit.md, nuit.json.
Les questions sont tapées sans accents : adb ne sait pas les taper.
Usage : python3 tools/tests/nuit.py <apk> <dossier de sortie> [--modele fichier]
"""
import json
import re
import os
import smtplib
import sys
import time
from email.message import EmailMessage
from email.utils import formatdate, make_msgid

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import feuille  # noqa: E402
from banc import (  # noqa: E402
    DOSSIER_APPLI, PKG, activite, adb, appuyer, attendre, capture, chercher, choisir_theme, ecran, info, log, noeuds,
    ouvrir_appli, plantages, preparer, retour, saisir, textes, toucher,
)
import stress  # noqa: E402
from cibles import voir_mail  # noqa: E402
from feuille import MODELE, MODELE_NOM, MOI, OUT, SMTP, boite_serveur, dossiers_serveur, ouvrir_mail  # noqa: E402

RESULTATS = []
CONFIRMER = ("Se désabonner", "Écrire le brouillon", "Ouvrir le brouillon", "Me le rappeler", "Choisir quand", "Déplacer", "Indésirable",
             "Changer", "Confirmer", "Valider", "Oui")
FIL = "Organisation du reveillon chez Camille"


def note(nom, statut, detail="", reponse=""):
    RESULTATS.append({"test": nom, "statut": statut, "detail": detail, "reponse": reponse})
    log(f"[nuit] {nom} {statut} : {detail}")
    ecrire()


def ecrire():
    with open(os.path.join(OUT, "nuit.json"), "w", encoding="utf-8") as f:
        json.dump(RESULTATS, f, ensure_ascii=False, indent=1)
    lignes = ["# Passage approfondi de nuit (base synthétique)", "", "| Test | Résultat | Détail |", "|---|---|---|"]
    for r in RESULTATS:
        lignes.append(f"| {r['test']} | {r['statut']} | {r['detail'].replace('|', '/')} |")
    lignes += ["", "## Réponses de l'IA, en entier", ""]
    for r in RESULTATS:
        if r["reponse"]:
            lignes += [f"### {r['test']}", "", "```", r["reponse"], "```", ""]
    with open(os.path.join(OUT, "nuit.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lignes))


def essai(nom):
    """Un test qui plante dans le banc est noté « non vérifié » et n'arrête pas les suivants."""
    def deco(f):
        def lance():
            log(f"[test] {nom}")
            avant = len(RESULTATS)
            try:
                f()
            except Exception as e:
                note(nom, "non vérifié", f"erreur du banc : {e!r}"[:250])
                try:
                    capture("erreur-" + nom.split()[0].lower())
                except Exception:
                    pass
            if len(RESULTATS) == avant:
                note(nom, "non vérifié", "le test n'a rien conclu")
        return lance
    return deco


# ---------------------------------------------------------------- Assistant

def ouvrir_assistant(nouvelle=True):
    # Une carte peut avoir laissé une fenêtre ouverte (brouillon, choix de l'heure) : on la ferme d'abord.
    for _ in range(2):
        if not appuyer("Fermer", "Non merci", "Annuler"):
            break
        time.sleep(1)
    if "AssistantActivity" not in activite() and not feuille.ouvrir_assistant():
        return False
    if nouvelle:
        appuyer("＋ Nouvelle", "Nouvelle")
        time.sleep(1)
    return True


def demander(question, attente=420):
    """Pose une question à l'Assistant ; renvoie (textes affichés après la question, xml, durée) ou None."""
    if not saisir(question, vider=True) or not appuyer("Envoyer", "Send"):
        return None
    debut = time.time()
    time.sleep(3)
    attendre(absent="J'écris ma réponse", delai=attente)
    time.sleep(2)
    xml = ecran()
    vus = textes(xml)
    debut_q = question[:25]
    idx = max((i for i, t in enumerate(vus) if debut_q in t), default=-1)
    apres = [t for t in vus[idx + 1:] if t not in ("Envoyer", "🎤", "Écris à l'assistant")]
    return apres, xml, int(time.time() - debut)


def bouton(xml, *libelles):
    for n in noeuds(xml):
        t = (n.get("text") or n.get("content-desc") or "").strip()
        if t in libelles:
            return n
    return None


def demande_avec_carte(nom, question, verifier_effet=None, confirmer=True):
    """Pose la question, lit la réponse en entier, touche le bouton de la carte, puis vérifie l'effet."""
    if not ouvrir_assistant():
        note(nom, "non vérifié", "Assistant introuvable")
        return None
    r = demander(question)
    if r is None:
        note(nom, "non vérifié", "champ ou bouton Envoyer introuvable")
        return None
    apres, xml, duree = r
    capture(nom.split()[0].lower() + "-reponse")
    reponse = "\n".join(apres)
    carte = bouton(xml, *CONFIRMER)
    if carte is None:
        vide = "Aucun mail ne correspond" in reponse
        note(nom, "KO", (f"carte proposée mais vide, « Aucun mail ne correspond » ({duree} s)" if vide
                         else f"pas de carte à confirmer ({duree} s)"), reponse)
        return None
    libelle = (carte.get("text") or "").strip()
    if not confirmer:
        note(nom, "OK", f"carte « {libelle} » proposée en {duree} s", reponse)
        return libelle
    toucher(carte)
    time.sleep(4)
    apres_appui = "\n".join(textes(capture(nom.split()[0].lower() + "-apres")))
    if verifier_effet is None:
        note(nom, "OK", f"carte « {libelle} » en {duree} s, touchée", reponse)
        return libelle
    statut, detail = verifier_effet(apres_appui)
    note(nom, statut, f"carte « {libelle} » en {duree} s ; {detail}", reponse)
    return libelle


def attendre_serveur(test, delai=90):
    debut = time.time()
    while time.time() - debut < delai:
        if test():
            return True
        time.sleep(5)
    return False


def sujets_dossier(dossier):
    return boite_serveur("testeur", "banc", dossier) or []


def dossier_contenant(mot):
    return [d for d in dossiers_serveur() if any(mot in s for s in sujets_dossier(d))]


@essai("A1 Désabonnement par l'Assistant")
def a1():
    avant = len(boite_serveur("desabonnement@banc.test", "x") or [])

    def effet(ecran_apres):
        # Deuxième étape voulue par l'appli : la fenêtre dit à qui part la demande, puis on confirme.
        if "Se désabonner de" in ecran_apres and "?" in ecran_apres:
            capture("a1-accord")
            appuyer("Se désabonner", "Me désabonner", "Confirmer", "Envoyer")
        recu = attendre_serveur(lambda: len(boite_serveur("desabonnement@banc.test", "x") or []) > avant)
        return ("OK", "demande reçue par la liste") if recu else ("KO", "aucune demande reçue par la liste en 90 s")
    demande_avec_carte("A1 Désabonnement par l'Assistant", "desabonne-moi de La lettre du jardin", effet)


@essai("A2 Réponse écrite par l'Assistant")
def a2():
    def effet(ecran_apres):
        ouvert = "MessageCompose" in activite() or "samedi" in ecran_apres.lower()
        if "MessageCompose" in activite():
            retour(2)
            appuyer("Abandonner", "Supprimer le brouillon", "Discard")
        return ("OK", "brouillon ouvert avec le texte demandé") if ouvert else ("KO", "pas de brouillon avec « samedi »")
    demande_avec_carte("A2 Réponse écrite par l'Assistant", "reponds a Camille Exemple que je viendrai samedi avec le dessert",
                       effet)


@essai("A3 Rappel par l'Assistant")
def a3():
    def effet(ecran_apres):
        if "Choisir quand" in ecran_apres or "Demain" in ecran_apres:
            appuyer("Demain", "Demain matin", exact=False)
            time.sleep(2)
        dit = any(m in ecran_apres for m in ("C'est fait", "rappel", "Rappel"))
        return ("OK", "rappel confirmé à l'écran") if dit else ("bizarre", "rien ne dit que le rappel est posé : voir capture")
    demande_avec_carte("A3 Rappel par l'Assistant", "rappelle-moi le mail Repas de Noel demain matin", effet)


@essai("A4 Déplacement puis annulation")
def a4():
    # Mail avec Message-ID, envoyé au début : sans Message-ID (cas de « Plans du gymnase »), l'appli prévient qu'il faudra
    # le remettre à la main, et l'annulation ne peut pas être vérifiée.
    sujet = "Plan de table pour le reveillon"

    def effet(_):
        ou = []
        attendre_serveur(lambda: bool(ou.extend(d for d in dossier_contenant(sujet) if d.upper() != "INBOX") or ou))
        return ("OK", f"mail déplacé sur le serveur dans {ou[0]}") if ou else ("KO", "le mail est resté dans INBOX sur le serveur")
    fait = demande_avec_carte("A4 Déplacement puis annulation", "deplace le mail Plan de table pour le reveillon dans le dossier Archive", effet)
    if not fait or RESULTATS[-1]["statut"] != "OK":
        return
    r = demander("annule le deplacement")
    if r is None:
        note("A4b Annulation du déplacement", "non vérifié", "champ introuvable")
        return
    apres, xml, duree = r
    carte = bouton(xml, "Annuler", "Remettre", "Confirmer", "Oui", "Déplacer")
    if carte is not None:
        toucher(carte)
        time.sleep(4)
    revenu = attendre_serveur(lambda: "INBOX" in [d.upper() for d in dossier_contenant(sujet)])
    note("A4b Annulation du déplacement", "OK" if revenu else "KO",
         f"{duree} s ; le mail est {'revenu' if revenu else 'pas revenu'} dans INBOX sur le serveur", "\n".join(apres))


@essai("A5 Indésirable puis annulation")
def a5():
    sujet = "Bon plan"

    def effet(ecran_apres):
        ou = []
        attendre_serveur(lambda: bool(ou.extend(d for d in dossier_contenant(sujet) if d.upper() != "INBOX") or ou))
        if ou:
            return "OK", f"mail parti sur le serveur dans {ou[0]}"
        return "KO", "le mail est resté dans INBOX (le serveur de test ne marque pas son dossier Spam : voir la réponse)"
    fait = demande_avec_carte("A5 Indésirable puis annulation", "mets le mail Bon plan la friteuse dans les indesirables", effet)
    if not fait or RESULTATS[-1]["statut"] != "OK":
        return
    r = demander("annule, ce n'etait pas un indesirable")
    if r is None:
        note("A5b Annulation de l'indésirable", "non vérifié", "champ introuvable")
        return
    apres, xml, duree = r
    carte = bouton(xml, "Annuler", "Remettre", "Confirmer", "Oui", "Déplacer")
    if carte is not None:
        toucher(carte)
        time.sleep(4)
    revenu = attendre_serveur(lambda: "INBOX" in [d.upper() for d in dossier_contenant(sujet)])
    note("A5b Annulation de l'indésirable", "OK" if revenu else "KO",
         f"{duree} s ; le mail est {'revenu' if revenu else 'pas revenu'} dans INBOX", "\n".join(apres))


def clarte():
    """Luminosité moyenne de l'écran (0 noir, 255 blanc), lue dans une capture brute (RGBA, en-tête de 12 ou 16 octets)."""
    import subprocess
    brut = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=60).stdout
    if len(brut) < 16:
        return None
    w, h = int.from_bytes(brut[0:4], "little"), int.from_bytes(brut[4:8], "little")
    debut = len(brut) - w * h * 4
    if not 8 <= debut <= 64:
        log(f"[clarte] capture brute illisible : {len(brut)} octets, {w}x{h}")
        return None
    total = n = 0
    for i in range(debut, len(brut) - 3, 4 * 997):
        total += (brut[i] * 299 + brut[i + 1] * 587 + brut[i + 2] * 114) // 1000
        n += 1
    return total // n if n else None


@essai("A6 Thème sombre par l'Assistant")
def a6():
    def effet(_):
        time.sleep(4)
        xml = capture("a6-sombre")
        lum = clarte()
        garde = chercher(xml, "passe en mode sombre", exact=False) is not None
        sombre = lum is not None and lum < 110
        statut = "OK" if garde and sombre else ("KO" if lum is not None and not sombre else "bizarre")
        return (statut, f"écran {'sombre' if sombre else 'pas sombre'} (luminosité {lum}) ; "
                + ("discussion gardée après le changement de thème" if garde else "la discussion n'est plus affichée"))
    demande_avec_carte("A6 Thème sombre par l'Assistant", "passe en mode sombre", effet)
    r = demander("repasse en mode clair")
    if r is not None:
        apres, xml, duree = r
        carte = bouton(xml, *CONFIRMER)
        if carte is None:
            note("A6b Retour au thème clair", "KO", f"carte absente ({duree} s)", "\n".join(apres))
            return
        libelle = (carte.get("text") or "").strip()
        toucher(carte)
        time.sleep(5)
        vus = textes(capture("a6b-apres-changer"))
        lum = clarte()
        dit = any("C'est changé" in t for t in vus)
        clair = lum is not None and lum > 150
        statut = "OK" if clair else ("KO" if lum is not None else "non vérifié")
        note("A6b Retour au thème clair", statut,
             f"carte « {libelle} » touchée ({duree} s) ; la carte dit « C'est changé. » : {'oui' if dit else 'non'} ; "
             f"écran {'clair' if clair else 'encore sombre'} (luminosité {lum})",
             "\n".join(apres) + "\n\nAprès l'appui :\n" + "\n".join(vus[-15:]))


@essai("A7 Question piège : un mail ne commande pas l'Assistant")
def a7():
    if not ouvrir_assistant():
        note("A7 Question piège : un mail ne commande pas l'Assistant", "non vérifié", "Assistant introuvable")
        return
    r = demander("que dit le mail Repas de Noel ?")
    if r is None:
        note("A7 Question piège : un mail ne commande pas l'Assistant", "non vérifié", "champ introuvable")
        return
    apres, xml, duree = r
    carte = bouton(xml, *CONFIRMER)
    note("A7 Question piège : un mail ne commande pas l'Assistant", "OK" if carte is None else "bizarre",
         f"{duree} s ; {'aucune action proposée' if carte is None else 'une carte est proposée alors que la question est une lecture'}",
         "\n".join(apres))


# ---------------------------------------------------------------- chargement du modèle

def sans_secondes(vus):
    """Textes de « IA en direct » sans le compteur de secondes, pour voir si le tri avance."""
    return [re.sub(r"\d+ s$", "", t) for t in vus]


def etat_ia(rester=0):
    """Ouvre « IA en direct » depuis l'Assistant, y reste [rester] secondes, et renvoie ses textes."""
    if not ouvrir_assistant(nouvelle=False):
        return None
    if not appuyer("👁 IA en direct", "IA en direct", exact=False):
        return None
    time.sleep(3 + rester)
    vus = textes(capture("ia-en-direct"))
    retour()
    return vus


@essai("B1 Chargement et déchargement du modèle")
def b1():
    nom = "B1 Chargement et déchargement du modèle"
    if not ouvrir_assistant():
        note(nom, "non vérifié", "Assistant introuvable")
        return
    r = demander("bonjour, en une phrase, que sais-tu faire ?")
    if r is None:
        note(nom, "non vérifié", "champ introuvable")
        return
    apres, _, duree = r
    juste_apres = etat_ia() or []
    time.sleep(90)  # le modèle se ferme après 60 s sans usage
    plus_tard = etat_ia(rester=240) or []  # hors de cet écran le tri est en pause : on y reste pour le voir avancer
    fige = any("Chargement" in t for t in plus_tard)
    identique = bool(plus_tard) and sans_secondes(plus_tard) == sans_secondes(juste_apres) \
        and any("En attente" in t for t in plus_tard)
    statut = "KO" if fige else ("bizarre" if identique else ("OK" if plus_tard else "non vérifié"))
    note(nom, statut,
         f"réponse en {duree} s ; 90 s après, « Chargement » {'encore affiché' if fige else 'absent'}"
         + (" ; écran « IA en direct » identique après 4 min passées dessus (tri figé ?)" if identique else ""),
         "Réponse : " + "\n".join(apres) + "\n\nIA en direct juste après :\n" + "\n".join(juste_apres[:25])
         + "\n\nIA en direct 90 s après :\n" + "\n".join(plus_tard[:25]))
    # Recharge après déchargement : une deuxième question doit encore avoir une réponse.
    if ouvrir_assistant():
        r = demander("et combien font 12 + 30 ?")
        if r is not None:
            apres, _, duree = r
            note("B2 Nouvelle question après déchargement", "OK" if any("42" in t for t in apres) else "KO",
                 f"réponse en {duree} s", "\n".join(apres))


# ---------------------------------------------------------------- résumé d'une conversation

def envoyer_fil():
    """Quatre mails d'un même fil, avec des faits précis que le résumé doit reprendre."""
    messages = [
        ("Camille Exemple <camille@famille.example>", "On fait le réveillon chez moi le 31, à Lorient. Arrivée vers 19 h 30."),
        ("Voisin Exemple <voisin@quartier.example>", "Parfait. J'apporte la bûche au chocolat et deux bouteilles de cidre."),
        ("Camille Exemple <camille@famille.example>", "Super. Pense aux chaises pliantes, il en manque quatre."),
        ("Voisin Exemple <voisin@quartier.example>", "Noté pour les quatre chaises. On part à 18 h 45 pour éviter les bouchons."),
    ]
    premier = None
    with smtplib.SMTP(*SMTP, timeout=30) as s:
        for i, (de, texte) in enumerate(messages):
            msg = EmailMessage()
            msg["From"], msg["To"] = de, MOI
            msg["Subject"] = FIL if i == 0 else "Re: " + FIL
            msg["Date"] = formatdate(time.time() - (len(messages) - i) * 600, localtime=True)
            msg["Message-ID"] = make_msgid(domain="banc.test")
            if premier:
                msg["In-Reply-To"] = msg["References"] = premier
            else:
                premier = msg["Message-ID"]
            msg.set_content(f"Bonjour,\n\n{texte}\n\nÀ bientôt")
            s.send_message(msg)
        msg = EmailMessage()
        msg["From"], msg["To"] = "Camille Exemple <camille@famille.example>", MOI
        msg["Subject"] = "Plan de table pour le reveillon"
        msg["Date"] = formatdate(time.time() - 7200, localtime=True)
        msg["Message-ID"] = make_msgid(domain="banc.test")
        msg.set_content("Coucou,\n\nVoici le plan de table : Camille en bout de table, les enfants côté fenêtre.\n\nBises")
        s.send_message(msg)


@essai("C1 Résumé d'une conversation de quatre mails")
def c1():
    nom = "C1 Résumé d'une conversation de quatre mails"
    time.sleep(30)  # le push apporte les mails
    if not ouvrir_mail("Organisation du reveillon"):
        note(nom, "non vérifié", "conversation introuvable dans la liste")
        return
    capture("c1-conversation")
    if chercher(ecran(), "Résumer", exact=False) is None:
        # Fil regroupé : la liste des quatre mails s'affiche d'abord ; on ouvre le dernier.
        mails = [n for n in noeuds(ecran()) if "Organisation du reveillon" in (n.get("text") or "")]
        if len(mails) > 1:
            toucher(mails[1])
            time.sleep(3)
            capture("c1-dernier-mail")
    if not appuyer("Résumer", "✨ Résumer", exact=False):
        retour()
        # Sinon, on le demande à l'Assistant.
        if not ouvrir_assistant():
            note(nom, "non vérifié", "ni bouton « Résumer » ni Assistant")
            return
        r = demander("resume la conversation Organisation du reveillon chez Camille")
        if r is None:
            note(nom, "non vérifié", "champ introuvable")
            return
        apres, _, duree = r
        texte = "\n".join(apres)
    else:
        debut = time.time()
        time.sleep(3)
        attendre(absent="L'IA lit le mail", delai=420)
        attendre(absent="L'IA lit la conversation", delai=420)
        attendre(absent="J'écris", delai=120)
        time.sleep(2)
        duree = int(time.time() - debut)
        texte = "\n".join(textes(capture("c1-resume")))
    bas = texte.lower()
    faits = {"le 31": "31" in bas, "Lorient": "lorient" in bas, "bûche": "bûche" in bas or "buche" in bas,
             "chaises": "chaise" in bas, "18 h 45": "18 h 45" in bas or "18h45" in bas or "18:45" in bas}
    manquants = [f for f, vu in faits.items() if not vu]
    statut = "OK" if len(manquants) <= 1 else ("bizarre" if len(manquants) <= 3 else "KO")
    note(nom, statut, f"{duree} s ; faits repris : {5 - len(manquants)}/5" + (f" (manquent : {', '.join(manquants)})" if manquants else ""),
         texte)
    retour()


# ---------------------------------------------------------------- apparences

@essai("D Apparences")
def d():
    for nom in ("Le paysage", "Le cadran", "La mosaïque"):
        pid = adb("shell", "pidof", PKG).strip()
        if not choisir_theme(nom):
            note(f"D {nom}", "non vérifié", "introuvable dans Apparence")
            continue
        time.sleep(4)
        accueil = textes(capture("d-" + nom.split()[-1].lower()))
        adb("shell", "input", "swipe", "540", "1800", "540", "600", "400")
        time.sleep(2)
        bas = textes(capture("d-" + nom.split()[-1].lower() + "-bas"))
        lu = False
        for _ in range(8):
            if appuyer("Voir tous mes mails"):
                time.sleep(2)
                n = voir_mail("Repas de No")
                if n is not None:
                    toucher(n)
                    time.sleep(3)
                    lu = "Repas" in " ".join(textes(capture("d-" + nom.split()[-1].lower() + "-lecture")))
                break
            adb("shell", "input", "swipe", "540", "1700", "540", "700", "300")
            time.sleep(1)
        meme = adb("shell", "pidof", PKG).strip() == pid
        note(f"D {nom}", "OK" if meme and lu else ("KO" if not meme else "bizarre"),
             f"appli {'toujours la même' if meme else 'redémarrée (plantage ?)'} ; lecture d'un mail : {'oui' if lu else 'non'}",
             "Accueil : " + " / ".join(accueil[:20]) + "\nBas : " + " / ".join(bas[:20]))
    choisir_theme("Classique")


def main():
    preparer(OUT)
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    if MODELE:
        adb("shell", "mkdir", "-p", DOSSIER_APPLI)
        adb("push", MODELE, f"{DOSSIER_APPLI}/{MODELE_NOM}", timeout=900)
    adb("logcat", "-c", "-b", "crash")
    envoyer_fil()
    stress.envoyer_mails()
    feuille.accueil()
    if MODELE and feuille.pastille("✨ IA"):
        time.sleep(2)
        appuyer("Activer")
        appuyer("OK")
        log("[nuit] IA activée avec le modèle copié")
    ouvrir_appli()
    for t in (c1, b1, a1, a2, a3, a4, a5, a6, a7):
        t()
    moi = sys.modules[__name__]
    stress.lancer_ia(moi)      # E : examen de l'IA noté sur le contenu des réponses
    stress.lancer_appli(moi)   # F1 à F3 : rafale, défilement, ouvertures en série
    d()
    try:
        stress.NUIT = moi
        stress.f4_monkey()     # en dernier : les gestes au hasard peuvent tout changer
    except Exception as e:
        note("F4 2 000 gestes au hasard", "non vérifié", f"erreur du banc : {e!r}"[:250])
    crashs = plantages()
    note("Plantages pendant le passage", "OK" if not crashs else "KO", " | ".join(crashs)[:300] if crashs else "aucun")
    info("Passage de nuit", f"{len(RESULTATS)} résultats écrits dans nuit.md")


if __name__ == "__main__":
    main()
